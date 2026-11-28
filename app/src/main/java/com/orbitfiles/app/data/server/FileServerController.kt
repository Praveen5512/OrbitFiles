package com.orbitfiles.app.data.server

import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.orbitfiles.app.data.local.preferences.SettingsRepository
import com.orbitfiles.app.domain.model.DiscoveredServer
import com.orbitfiles.app.domain.model.FileServerState
import com.orbitfiles.app.domain.model.ServerMode
import com.orbitfiles.app.domain.model.SharedFolder
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class FileServerController(
    private val context: Context,
    private val settingsRepository: SettingsRepository
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val cachedShares = MutableStateFlow<List<SharedFolder>>(emptyList())
    private val cachedServerName = MutableStateFlow("OrbitFiles")
    private val cachedTmdbApiKey = MutableStateFlow("")
    private val cachedServerMode = MutableStateFlow(ServerMode.FILE_SERVER)
    private val cachedMaxProfiles = MutableStateFlow(4)

    private val shareDataSource = AndroidShareDataSource(
        context = context,
        sharesProvider = { cachedShares.value }
    )

    private val subtitleProvider = AndroidSubtitleProvider(
        context = context,
        dataSource = shareDataSource
    )

    val tmdbProvider = AndroidTmdbMetadataProvider(
        context = context,
        apiKeyProvider = { cachedTmdbApiKey.value }
    )

    private val profileStore = FileServerProfileStore(
        storageFile = File(context.filesDir, "orbit_server_profiles.json"),
        maxProfilesProvider = { cachedMaxProfiles.value }
    )

    private val audioMetadataProvider = AndroidAudioMetadataProvider(
        context = context,
        dataSource = shareDataSource
    )

    private val cachedWebHtmlByAsset = ConcurrentHashMap<String, String>()

    private fun loadWebAsset(assetPath: String): String =
        cachedWebHtmlByAsset.getOrPut(assetPath) {
            runCatching {
                context.assets.open(assetPath).bufferedReader(Charsets.UTF_8).use { it.readText() }
            }.getOrDefault("")
        }

    private val resolvedDeviceName: String by lazy {
        val settingName = runCatching {
            Settings.Global.getString(context.contentResolver, Settings.Global.DEVICE_NAME)?.trim()
        }.getOrNull()?.takeIf { it.isNotBlank() }
        if (settingName != null) {
            settingName
        } else {
            val manufacturer = Build.MANUFACTURER.orEmpty().trim()
            val model = Build.MODEL.orEmpty().trim()
            val combined = when {
                model.isBlank() -> manufacturer
                manufacturer.isBlank() || model.startsWith(manufacturer, ignoreCase = true) -> model
                else -> "${manufacturer.replaceFirstChar { it.uppercase() }} $model"
            }
            combined.ifBlank { "Android Device" }
        }
    }

    private val httpServer = Http206FileServer(
        dataSource = shareDataSource,
        serverNameProvider = { cachedServerName.value },
        webClientHtmlProvider = {
            loadWebAsset(cachedServerMode.value.assetPath).ifBlank {
                "<html><body><h3>Orbit Files</h3><p>Web interface asset missing (${cachedServerMode.value.assetPath}).</p></body></html>"
            }
        },
        deviceNameProvider = { resolvedDeviceName },
        subtitleProvider = subtitleProvider,
        tmdbProvider = tmdbProvider,
        serverModeProvider = { cachedServerMode.value.name },
        profileProvider = profileStore,
        audioMetadataProvider = audioMetadataProvider
    )

    val nsdManager = NsdDiscoveryManager(context)

    private val _serverState = MutableStateFlow(FileServerState())
    val serverState: StateFlow<FileServerState> = _serverState.asStateFlow()

    val discoveredServers: StateFlow<List<DiscoveredServer>> = nsdManager.discoveredServers

    init {
        scope.launch {
            settingsRepository.sharedFoldersFlow.collect { shares ->
                cachedShares.value = shares
            }
        }
        scope.launch {
            settingsRepository.serverNameFlow.collect { name ->
                cachedServerName.value = name
                _serverState.update { it.copy(serverName = name) }
            }
        }
        scope.launch {
            settingsRepository.serverPortFlow.collect { port ->
                _serverState.update { if (!it.isRunning) it.copy(port = port) else it }
            }
        }
        scope.launch {
            settingsRepository.tmdbApiKeyFlow.collect { key ->
                cachedTmdbApiKey.value = key
            }
        }
        scope.launch {
            settingsRepository.serverModeFlow.collect { mode ->
                cachedServerMode.value = mode
            }
        }
        scope.launch {
            settingsRepository.maxServerProfilesFlow.collect { max ->
                cachedMaxProfiles.value = max
            }
        }
    }

    fun clearTmdbCache() {
        tmdbProvider.clearCache()
    }

    fun startServer() {
        val intent = Intent(context, FileServerService::class.java).apply {
            action = FileServerService.ACTION_START
        }
        ContextCompat.startForegroundService(context, intent)
    }

    fun stopServer() {
        stopServerInternal()
        runCatching {
            context.stopService(Intent(context, FileServerService::class.java))
        }
    }

    fun startServerInternal(serverName: String, port: Int): Boolean {
        return runCatching {
            cachedServerName.value = serverName
            httpServer.start(port)
            val boundPort = httpServer.actualPort
            nsdManager.registerService(serverName, boundPort)
            val addresses = NetworkAddressProvider.getNetworkAddresses(boundPort)
            _serverState.value = FileServerState(
                isRunning = true,
                serverName = serverName,
                port = boundPort,
                addresses = addresses,
                nsdRegistered = true,
                mdnsActive = nsdManager.isMdnsActive.value,
                errorMessage = null
            )
            true
        }.getOrElse { err ->
            stopServerInternal()
            _serverState.update {
                it.copy(
                    isRunning = false,
                    errorMessage = err.message ?: "Could not bind port $port"
                )
            }
            false
        }
    }

    fun stopServerInternal() {
        nsdManager.unregisterService()
        httpServer.stop()
        _serverState.update {
            it.copy(
                isRunning = false,
                addresses = emptyList(),
                nsdRegistered = false,
                mdnsActive = false
            )
        }
    }

    fun refreshAddresses() {
        if (!_serverState.value.isRunning) return
        val port = httpServer.actualPort.takeIf { it > 0 } ?: _serverState.value.port
        _serverState.update {
            it.copy(addresses = NetworkAddressProvider.getNetworkAddresses(port))
        }
    }

    fun startLanDiscovery() {
        nsdManager.startDiscovery()
    }

    fun stopLanDiscovery() {
        nsdManager.stopDiscovery()
    }
}
