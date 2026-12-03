package com.orbitfiles.app

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.orbitfiles.app.data.server.FileServerService
import com.orbitfiles.app.data.server.TvWifiHelper
import com.orbitfiles.app.domain.engine.FormatUtils
import com.orbitfiles.app.domain.model.AppSettings
import com.orbitfiles.app.domain.model.ThemeMode
import com.orbitfiles.app.ui.components.FolderPickerSheet
import com.orbitfiles.app.ui.components.OrbitBottomNavBar
import com.orbitfiles.app.ui.components.OrbitNavigationRail
import com.orbitfiles.app.ui.components.OrbitTopBar
import com.orbitfiles.app.ui.components.SettingsSheet
import com.orbitfiles.app.ui.components.rememberIsTv
import com.orbitfiles.app.ui.components.rememberIsWideLayout
import com.orbitfiles.app.ui.files.FilesScreen
import com.orbitfiles.app.ui.files.FilesViewModel
import com.orbitfiles.app.ui.navigation.OrbitTab
import com.orbitfiles.app.ui.network.NetworkScreen
import com.orbitfiles.app.ui.network.NetworkViewModel
import com.orbitfiles.app.ui.share.ShareScreen
import com.orbitfiles.app.ui.share.ShareViewModel
import com.orbitfiles.app.ui.theme.OrbitColors
import com.orbitfiles.app.ui.theme.OrbitFilesTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private var pendingOpenTab by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleLaunchIntent(intent)

        val container = (application as OrbitFilesApplication).container

        setContent {
            val settings by container.settingsRepository.settingsFlow.collectAsState(initial = AppSettings())
            OrbitFilesTheme(themeMode = settings.themeMode) {
                OrbitMainScreen(
                    container = container,
                    appSettings = settings,
                    pendingOpenTab = pendingOpenTab,
                    onConsumeOpenTab = { pendingOpenTab = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleLaunchIntent(intent)
    }

    private fun handleLaunchIntent(intent: Intent?) {
        val tab = intent?.getStringExtra(FileServerService.EXTRA_OPEN_TAB)
        if (!tab.isNullOrBlank()) {
            pendingOpenTab = tab
        }
    }
}

@Composable
private fun OrbitMainScreen(
    container: AppContainer,
    appSettings: AppSettings,
    pendingOpenTab: String?,
    onConsumeOpenTab: () -> Unit
) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    val isTv = rememberIsTv()
    val isWideLayout = rememberIsWideLayout()

    val isDarkActive = when (appSettings.themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    val filesViewModel: FilesViewModel = viewModel(
        factory = FilesViewModel.Factory(
            fileRepo = container.fileManagerRepository,
            tmdbProvider = container.fileServerController.tmdbProvider
        )
    )
    val shareViewModel: ShareViewModel = viewModel(
        factory = ShareViewModel.Factory(
            context = context.applicationContext,
            settingsRepository = container.settingsRepository,
            controller = container.fileServerController
        )
    )
    val networkViewModel: NetworkViewModel = viewModel(
        factory = NetworkViewModel.Factory(
            controller = container.fileServerController,
            remoteClient = container.remoteServerClient
        )
    )

    val filesState by filesViewModel.uiState.collectAsState()
    val shareState by shareViewModel.uiState.collectAsState()
    val networkState by networkViewModel.uiState.collectAsState()
    val tmdbApiKey by container.settingsRepository.tmdbApiKeyFlow.collectAsState(initial = "")
    val clipboardManager = LocalClipboardManager.current

    var showSettingsSheet by remember { mutableStateOf(false) }
    var showShareFolderPicker by remember { mutableStateOf(false) }
    var pendingSafSharePicker by remember { mutableStateOf(false) }
    var pendingStartServerAfterNotificationPrompt by remember { mutableStateOf(false) }
    var pendingWifiSwitchReturn by remember { mutableStateOf(false) }
    var isBatteryOptimizationIgnored by remember {
        mutableStateOf(
            (context.getSystemService(Context.POWER_SERVICE) as? PowerManager)
                ?.isIgnoringBatteryOptimizations(context.packageName) ?: true
        )
    }

    val tvWifiStatusState = remember(context, isTv) {
        if (isTv) TvWifiHelper.observeTvWifiStatus(context) else kotlinx.coroutines.flow.flowOf(null)
    }
    val tvWifiStatus by tvWifiStatusState.collectAsState(
        initial = if (isTv) TvWifiHelper.readCurrentTvWifiStatus(context) else null
    )

    val launchTvWifiSwitcher: () -> Unit = {
        if (isTv) {
            pendingWifiSwitchReturn = true
            if (!TvWifiHelper.openTvWifiSettings(context)) {
                pendingWifiSwitchReturn = false
                coroutineScope.launch {
                    snackbarHostState.showSnackbar("Unable to open Android TV Wi-Fi settings on this device")
                }
            }
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, isTv) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                filesViewModel.refreshAll()
                isBatteryOptimizationIgnored =
                    (context.getSystemService(Context.POWER_SERVICE) as? PowerManager)
                        ?.isIgnoringBatteryOptimizations(context.packageName) ?: true
                if (isTv && pendingWifiSwitchReturn) {
                    pendingWifiSwitchReturn = false
                    container.fileServerController.refreshAddresses()
                    if (networkViewModel.uiState.value.activeServer == null) {
                        networkViewModel.refreshDiscovery()
                    }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var lastObservedNetworkKey by remember(isTv) { mutableStateOf<String?>(null) }
    LaunchedEffect(isTv, tvWifiStatus) {
        if (!isTv) return@LaunchedEffect
        val status = tvWifiStatus ?: return@LaunchedEffect
        val currentKey = "${status.type}|${status.ipAddress}|${status.ssid}"
        val previousKey = lastObservedNetworkKey
        lastObservedNetworkKey = currentKey
        if (previousKey != null && previousKey != currentKey) {
            container.fileServerController.refreshAddresses()
            if (networkViewModel.uiState.value.activeServer == null) {
                networkViewModel.refreshDiscovery()
            }
            val message = if (status.isConnected) {
                "Network updated: ${TvWifiHelper.formatTvNetworkSummary(status)}"
            } else {
                "Wi-Fi disconnected"
            }
            snackbarHostState.showSnackbar(message)
        }
    }

    val handlePickedShareFolderUri: (Uri) -> Unit = { uri ->
        if (uri.scheme.equals("content", ignoreCase = true)) {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, flags)
            }
        }
        shareViewModel.addSharedFolder(uri)
    }

    val openDocumentTreeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        val pending = pendingSafSharePicker
        pendingSafSharePicker = false
        if (uri != null && pending) {
            handlePickedShareFolderUri(uri)
        }
    }

    val launchSafPickerSafely: () -> Unit = {
        pendingSafSharePicker = true
        runCatching {
            openDocumentTreeLauncher.launch(null)
        }.onFailure {
            pendingSafSharePicker = false
            coroutineScope.launch {
                snackbarHostState.showSnackbar("System SAF picker is unavailable on this device. Use the built-in folder picker.")
            }
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        val shouldStart = pendingStartServerAfterNotificationPrompt
        pendingStartServerAfterNotificationPrompt = false
        if (shouldStart) {
            if (!shareState.serverState.isRunning) {
                shareViewModel.toggleServer()
            }
            if (!granted) {
                coroutineScope.launch {
                    snackbarHostState.showSnackbar("Server started — enable Notifications in Settings to see the status bar controls")
                }
            }
        } else {
            coroutineScope.launch {
                snackbarHostState.showSnackbar(
                    if (granted) "Notification permission granted" else "Notifications denied"
                )
            }
        }
    }

    val startOrStopServer: () -> Unit = {
        if (shareState.serverState.isRunning) {
            shareViewModel.toggleServer()
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            pendingStartServerAfterNotificationPrompt = true
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            shareViewModel.toggleServer()
        }
    }

    val requestIgnoreBatteryOptimizations: () -> Unit = {
        val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
            data = Uri.parse("package:${context.packageName}")
        }
        val launched = runCatching { context.startActivity(intent) }.isSuccess
        if (!launched) {
            runCatching {
                context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            }.onFailure {
                coroutineScope.launch {
                    snackbarHostState.showSnackbar("Open Android Battery settings to allow unrestricted background running.")
                }
            }
        }
    }

    val legacyStorageLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        filesViewModel.refreshAll()
    }

    val requestStorageAccess: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                data = Uri.parse("package:${context.packageName}")
            }
            val started = runCatching { context.startActivity(intent) }.isSuccess
            if (!started) {
                val fallback = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.parse("package:${context.packageName}")
                }
                runCatching { context.startActivity(fallback) }.onFailure {
                    coroutineScope.launch {
                        snackbarHostState.showSnackbar("Open Android Settings → Apps → Orbit Files → Permissions to allow storage access.")
                    }
                }
            }
        } else {
            legacyStorageLauncher.launch(
                arrayOf(
                    Manifest.permission.READ_EXTERNAL_STORAGE,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE
                )
            )
        }
    }

    val requestNotificationAccess: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            coroutineScope.launch {
                snackbarHostState.showSnackbar("Notifications are already enabled on this Android version")
            }
        }
    }

    val toggleQuickTheme: () -> Unit = {
        val next = if (isDarkActive) ThemeMode.LIGHT else ThemeMode.DARK
        coroutineScope.launch { container.settingsRepository.setThemeMode(next) }
    }

    LaunchedEffect(tmdbApiKey) {
        filesViewModel.refreshTmdb(clearMemory = false)
    }

    LaunchedEffect(filesState.statusMessage) {
        filesState.statusMessage?.let {
            snackbarHostState.showSnackbar(it)
            filesViewModel.clearStatusMessage()
        }
    }
    LaunchedEffect(shareState.statusMessage) {
        shareState.statusMessage?.let {
            snackbarHostState.showSnackbar(it)
            shareViewModel.clearStatusMessage()
        }
    }
    LaunchedEffect(networkState.statusMessage) {
        networkState.statusMessage?.let {
            snackbarHostState.showSnackbar(it)
            networkViewModel.clearStatusMessage()
        }
    }

    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: OrbitTab.FILES.route
    val currentTab = OrbitTab.entries.firstOrNull { it.route == currentRoute } ?: OrbitTab.FILES

    BackHandler(enabled = currentTab == OrbitTab.FILES && filesState.canNavigateUp) {
        filesViewModel.navigateUp()
    }
    BackHandler(enabled = currentTab == OrbitTab.NETWORK && networkState.canNavigateUp) {
        networkViewModel.navigateUp()
    }

    val navigateToTab: (OrbitTab) -> Unit = { tab ->
        navController.navigate(tab.route) {
            popUpTo(navController.graph.startDestinationId) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    LaunchedEffect(pendingOpenTab) {
        if (pendingOpenTab == OrbitTab.SHARE.route) {
            navigateToTab(OrbitTab.SHARE)
            onConsumeOpenTab()
        } else if (pendingOpenTab != null) {
            onConsumeOpenTab()
        }
    }

    val storageSummary = filesState.activeVolume?.let {
        "${FormatUtils.formatBytes(it.freeBytes)} free"
    }.orEmpty()

    val isFullscreenNetworkMedia = currentTab == OrbitTab.NETWORK &&
        (networkState.activeVideoPlayback != null || networkState.showFullAudioPlayer)

    Scaffold(
        containerColor = OrbitColors.Surface,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            if (!isWideLayout && !isFullscreenNetworkMedia) {
                OrbitTopBar(
                    subtitle = currentTab.label,
                    storageSummary = storageSummary,
                    isDarkActive = isDarkActive,
                    onToggleTheme = toggleQuickTheme,
                    onSettingsClick = { showSettingsSheet = true }
                )
            }
        },
        bottomBar = {
            if (!isWideLayout && !isFullscreenNetworkMedia) {
                OrbitBottomNavBar(
                    currentTab = currentTab,
                    onSelectTab = navigateToTab
                )
            }
        }
    ) { innerPadding ->
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(
                    horizontal = if (isTv && !isFullscreenNetworkMedia) 20.dp else 0.dp,
                    vertical = if (isTv && !isFullscreenNetworkMedia) 12.dp else 0.dp
                )
        ) {
            if (isWideLayout && !isFullscreenNetworkMedia) {
                OrbitNavigationRail(
                    currentTab = currentTab,
                    isDarkActive = isDarkActive,
                    onSelectTab = navigateToTab,
                    onToggleTheme = toggleQuickTheme,
                    onSettingsClick = { showSettingsSheet = true },
                    showWifiAction = isTv,
                    isWifiConnected = tvWifiStatus?.isConnected ?: true,
                    onWifiClick = launchTvWifiSwitcher
                )
            }

            Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                NavHost(
                    navController = navController,
                    startDestination = if (isTv) OrbitTab.NETWORK.route else OrbitTab.FILES.route
                ) {
                    composable(OrbitTab.FILES.route) {
                        FilesScreen(
                            state = filesState,
                            focusSearchTrigger = 0,
                            onSelectVolume = filesViewModel::selectVolume,
                            onOpenDirectory = filesViewModel::openDirectory,
                            onNavigateUp = { filesViewModel.navigateUp() },
                            onSelectBucket = filesViewModel::selectQuickBucket,
                            onSearchChange = filesViewModel::updateSearchQuery,
                            onSortChange = filesViewModel::setSorting,
                            onToggleViewMode = filesViewModel::toggleViewMode,
                            onToggleSelect = filesViewModel::toggleSelect,
                            onToggleSelectAll = filesViewModel::toggleSelectAll,
                            onClearSelection = filesViewModel::clearSelection,
                            onCreateFolder = filesViewModel::createFolder,
                            onRenameItem = filesViewModel::renameItem,
                            onDeletePaths = filesViewModel::deletePaths,
                            onStageClipboard = filesViewModel::stageClipboard,
                            onPasteClipboard = filesViewModel::pasteClipboardHere,
                            onClearClipboard = filesViewModel::clearClipboard,
                            onOpenItem = { item ->
                                runCatching { context.startActivity(filesViewModel.buildOpenIntent(item)) }
                                    .onFailure {
                                        coroutineScope.launch {
                                            snackbarHostState.showSnackbar("No app found to open ${item.name}")
                                        }
                                    }
                            },
                            onShareItems = { items ->
                                val intent = filesViewModel.buildShareIntent(items)
                                runCatching {
                                    context.startActivity(Intent.createChooser(intent, "Share via"))
                                }.onFailure {
                                    coroutineScope.launch {
                                        snackbarHostState.showSnackbar("No share handler available")
                                    }
                                }
                            },
                            onRequestAllFilesAccess = requestStorageAccess,
                            onLoadArtwork = filesViewModel::loadArtworkBitmap,
                            onSearchTmdb = filesViewModel::searchTmdb,
                            onApplyTmdbMatch = filesViewModel::applyManualTmdbMatch,
                            onResetTmdbMatch = filesViewModel::resetTmdbMatch
                        )
                    }

                    composable(OrbitTab.SHARE.route) {
                        ShareScreen(
                            state = shareState,
                            isBatteryOptimizationIgnored = isBatteryOptimizationIgnored,
                            onToggleServer = startOrStopServer,
                            onAddSharedFolder = {
                                showShareFolderPicker = true
                            },
                            onRemoveSharedFolder = shareViewModel::removeSharedFolder,
                            onUpdateServerConfig = shareViewModel::updateServerConfig,
                            onRequestIgnoreBatteryOptimizations = requestIgnoreBatteryOptimizations,
                            onCopyUrl = { url ->
                                clipboardManager.setText(AnnotatedString(url))
                                coroutineScope.launch {
                                    snackbarHostState.showSnackbar("Copied $url")
                                }
                            }
                        )
                    }

                    composable(OrbitTab.NETWORK.route) {
                        NetworkScreen(
                            state = networkState,
                            onStartDiscovery = networkViewModel::startDiscovery,
                            onStopDiscovery = networkViewModel::stopDiscovery,
                            onRefreshDiscovery = networkViewModel::refreshDiscovery,
                            onConnectByAddress = networkViewModel::connectByAddress,
                            onOpenServer = networkViewModel::openServer,
                            onOpenShare = { share -> networkViewModel.openDirectory(share, "") },
                            onOpenDirectory = networkViewModel::openDirectory,
                            onShowSharesList = networkViewModel::showSharesList,
                            onNavigateUp = { networkViewModel.navigateUp() },
                            onRetry = networkViewModel::retryCurrent,
                            onCloseServer = networkViewModel::closeServer,
                            onPlayOrOpenRemoteFile = { streamUrl, entry ->
                                val intent = Intent(Intent.ACTION_VIEW).apply {
                                    setDataAndType(Uri.parse(streamUrl), entry.mimeType.ifBlank { "*/*" })
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                runCatching { context.startActivity(intent) }.onFailure {
                                    coroutineScope.launch {
                                        snackbarHostState.showSnackbar("No player app found for ${entry.name}")
                                    }
                                }
                            },
                            onOpenInBrowser = { url ->
                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                                runCatching { context.startActivity(intent) }.onFailure {
                                    coroutineScope.launch {
                                        snackbarHostState.showSnackbar("No browser app found")
                                    }
                                }
                            },
                            onSelectProfile = networkViewModel::selectProfile,
                            onSetVideoFilter = networkViewModel::setVideoFilter,
                            onOpenTvShow = networkViewModel::openTvShow,
                            onSelectShowSeason = networkViewModel::selectShowSeason,
                            onCloseTvShow = networkViewModel::closeTvShow,
                            onPlayRemoteVideo = networkViewModel::openRemoteVideo,
                            onOpenRemoteFileVideo = networkViewModel::openRemoteFileAsVideo,
                            nextEpisodeForVideo = networkViewModel::computeNextEpisode,
                            onLoadSubtitles = networkViewModel::fetchRemoteSubtitles,
                            onLoadSubtitleText = networkViewModel::fetchRemoteSubtitleText,
                            onReportVideoProgress = networkViewModel::reportRemoteVideoProgress,
                            onCloseRemoteVideo = networkViewModel::closeRemoteVideo,
                            onSetMusicTab = networkViewModel::setMusicTab,
                            onOpenMusicGroup = networkViewModel::openMusicGroup,
                            onCloseMusicGroup = networkViewModel::closeMusicGroup,
                            onPlayAudioTrack = networkViewModel::playAudioTrack,
                            onToggleAudioPlayPause = networkViewModel::toggleAudioPlayPause,
                            onNextAudioTrack = networkViewModel::playNextAudio,
                            onPrevAudioTrack = networkViewModel::playPrevAudio,
                            onSeekAudioTo = networkViewModel::seekAudioTo,
                            onToggleAudioLike = networkViewModel::toggleAudioLike,
                            onToggleAudioShuffle = networkViewModel::toggleAudioShuffle,
                            onToggleAudioRepeat = networkViewModel::toggleAudioRepeat,
                            onSetShowFullAudioPlayer = networkViewModel::setShowFullAudioPlayer,
                            onLoadRemoteImage = networkViewModel::loadRemoteImageBitmap,
                            tvWifiStatus = if (isTv) tvWifiStatus else null,
                            onSwitchWifi = if (isTv) launchTvWifiSwitcher else null
                        )
                    }
                }
            }
        }
    }

    if (showSettingsSheet) {
        SettingsSheet(
            settings = appSettings,
            hasAllFilesAccess = filesState.hasAllFilesAccess,
            tmdbApiKey = tmdbApiKey,
            onDismiss = { showSettingsSheet = false },
            onThemeModeChange = { mode ->
                coroutineScope.launch { container.settingsRepository.setThemeMode(mode) }
            },
            onServerModeChange = { mode ->
                coroutineScope.launch {
                    container.settingsRepository.setServerMode(mode)
                    snackbarHostState.showSnackbar("Web portal set to ${mode.label}")
                }
            },
            onMaxServerProfilesChange = { limit ->
                coroutineScope.launch {
                    container.settingsRepository.setMaxServerProfiles(limit)
                }
            },
            onRequestAllFilesAccess = requestStorageAccess,
            onRequestNotifications = requestNotificationAccess,
            onSaveTmdbApiKey = { newKey ->
                coroutineScope.launch {
                    container.settingsRepository.setTmdbApiKey(newKey)
                    filesViewModel.refreshTmdb(clearMemory = newKey.isBlank())
                    snackbarHostState.showSnackbar(
                        if (newKey.isBlank()) "TMDB API key removed" else "TMDB API key saved on device"
                    )
                }
            },
            onClearTmdbCache = {
                container.fileServerController.clearTmdbCache()
                filesViewModel.refreshTmdb(clearMemory = true)
                coroutineScope.launch {
                    snackbarHostState.showSnackbar("Cleared cached TMDB posters & metadata")
                }
            },
            isTv = isTv,
            tvWifiStatus = if (isTv) tvWifiStatus else null,
            onSwitchWifi = if (isTv) {
                {
                    showSettingsSheet = false
                    launchTvWifiSwitcher()
                }
            } else null
        )
    }

    if (showShareFolderPicker) {
        FolderPickerSheet(
            title = "Select Folder to Share",
            fileRepo = container.fileManagerRepository,
            hasAllFilesAccess = filesState.hasAllFilesAccess,
            disallowStorageRoot = false,
            initialPath = filesState.currentPath.takeIf { it.isNotBlank() },
            onSelectUri = { uri ->
                showShareFolderPicker = false
                handlePickedShareFolderUri(uri)
            },
            onUseSystemSafPicker = {
                showShareFolderPicker = false
                launchSafPickerSafely()
            },
            onRequestAllFilesAccess = requestStorageAccess,
            onDismiss = { showShareFolderPicker = false }
        )
    }
}
