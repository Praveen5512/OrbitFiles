package com.orbitfiles.app.data.server

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import com.orbitfiles.app.domain.model.DiscoveredServer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.net.Inet4Address
import java.net.InetAddress
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import kotlin.coroutines.resume

/**
 * Dual-engine Zeroconf / Auto-NSD manager:
 *  1) Registers `_http._tcp.` via Android NsdManager + pure Kotlin MdnsResponder (UDP 5353).
 *  2) Discovers nearby `_http._tcp.` file/media servers automatically on the LAN.
 */
class NsdDiscoveryManager(private val context: Context) {

    private val nsdManager: NsdManager? by lazy {
        context.getSystemService(Context.NSD_SERVICE) as? NsdManager
    }
    private val mdnsResponder = MdnsResponder()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val resolveMutex = Mutex()
    private val resolveExecutor by lazy { Executors.newSingleThreadExecutor() }

    private var registrationListener: NsdManager.RegistrationListener? = null
    private var discoveryListener: NsdManager.DiscoveryListener? = null
    private val activeInfoCallbacks = ConcurrentHashMap.newKeySet<Any>()

    // Keyed strictly by normalized endpoint ("host:port") so duplicate NSD + mDNS entries never collide
    private val discoveredByEndpoint = ConcurrentHashMap<String, DiscoveredServer>()
    private val serviceNameToEndpoint = ConcurrentHashMap<String, String>()

    private val _discoveredServers = MutableStateFlow<List<DiscoveredServer>>(emptyList())
    val discoveredServers: StateFlow<List<DiscoveredServer>> = _discoveredServers.asStateFlow()

    private val _isNsdRegistered = MutableStateFlow(false)
    val isNsdRegistered: StateFlow<Boolean> = _isNsdRegistered.asStateFlow()

    private val _isMdnsActive = MutableStateFlow(false)
    val isMdnsActive: StateFlow<Boolean> = _isMdnsActive.asStateFlow()

    private var localServerPort: Int = -1

    fun registerService(serverName: String, port: Int) {
        unregisterService()
        localServerPort = port

        val cleanName = MdnsPacket.sanitizeLabel(serverName)
        val txtAttrs = mapOf(
            "path" to "/api/shares",
            "version" to "1.0",
            "name" to serverName,
            "serverName" to serverName,
            "mode" to "SERVER",
            "streaming" to "false"
        )

        // Engine 1: Android Native NsdManager
        val serviceInfo = NsdServiceInfo().apply {
            serviceName = cleanName
            serviceType = SERVICE_TYPE
            setPort(port)
            txtAttrs.forEach { (k, v) -> setAttribute(k, v) }
        }

        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(info: NsdServiceInfo) {
                _isNsdRegistered.value = true
            }

            override fun onRegistrationFailed(info: NsdServiceInfo, errorCode: Int) {
                _isNsdRegistered.value = false
            }

            override fun onServiceUnregistered(info: NsdServiceInfo) {
                _isNsdRegistered.value = false
            }

            override fun onUnregistrationFailed(info: NsdServiceInfo, errorCode: Int) {
                _isNsdRegistered.value = false
            }
        }
        registrationListener = listener
        runCatching {
            nsdManager?.registerService(serviceInfo, NsdManager.PROTOCOL_DNS_SD, listener)
        }

        // Engine 2: Pure Kotlin UDP 5353 responder (for SoftAP hotspots & multicast-restricted kernels)
        mdnsResponder.start(cleanName, port, txtAttrs)
        _isMdnsActive.value = mdnsResponder.isActive
    }

    fun unregisterService() {
        localServerPort = -1
        registrationListener?.let { listener ->
            runCatching { nsdManager?.unregisterService(listener) }
        }
        registrationListener = null
        _isNsdRegistered.value = false
        mdnsResponder.stop()
        _isMdnsActive.value = false
    }

    fun startDiscovery() {
        stopDiscovery()
        discoveredByEndpoint.clear()
        serviceNameToEndpoint.clear()
        _discoveredServers.value = emptyList()

        val manager = nsdManager ?: return
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(regType: String) = Unit

            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                runCatching {
                    val type = serviceInfo.serviceType ?: return@runCatching
                    if (!type.contains("_http._tcp")) return@runCatching
                    scope.launch {
                        resolveQueued(serviceInfo)
                    }
                }
            }

            override fun onServiceLost(serviceInfo: NsdServiceInfo) {
                runCatching {
                    val name = serviceInfo.serviceName ?: return@runCatching
                    val endpoint = serviceNameToEndpoint.remove(name)
                    if (endpoint != null && endpoint !in serviceNameToEndpoint.values) {
                        discoveredByEndpoint.remove(endpoint)
                        publishDiscovered()
                    }
                }
            }

            override fun onDiscoveryStopped(serviceType: String) = Unit

            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                runCatching { manager.stopServiceDiscovery(this) }
            }

            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {
                runCatching { manager.stopServiceDiscovery(this) }
            }
        }
        discoveryListener = listener
        runCatching {
            manager.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
        }
    }

    fun stopDiscovery() {
        discoveryListener?.let { listener ->
            runCatching { nsdManager?.stopServiceDiscovery(listener) }
        }
        discoveryListener = null

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val manager = nsdManager
            activeInfoCallbacks.forEach { cb ->
                val typed = cb as? NsdManager.ServiceInfoCallback
                if (typed != null && manager != null) {
                    runCatching { manager.unregisterServiceInfoCallback(typed) }
                }
            }
        }
        activeInfoCallbacks.clear()
    }

    private suspend fun resolveQueued(serviceInfo: NsdServiceInfo) {
        val manager = nsdManager ?: return
        resolveMutex.withLock {
            runCatching {
                @Suppress("DEPRECATION")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    val cb = object : NsdManager.ServiceInfoCallback {
                        override fun onServiceInfoCallbackRegistrationFailed(errorCode: Int) {
                            activeInfoCallbacks.remove(this)
                        }

                        override fun onServiceUpdated(updated: NsdServiceInfo) {
                            runCatching { handleResolved(updated) }
                            activeInfoCallbacks.remove(this)
                            runCatching { manager.unregisterServiceInfoCallback(this) }
                        }

                        override fun onServiceLost() = Unit

                        override fun onServiceInfoCallbackUnregistered() {
                            activeInfoCallbacks.remove(this)
                        }
                    }
                    activeInfoCallbacks.add(cb)
                    manager.registerServiceInfoCallback(serviceInfo, resolveExecutor, cb)
                } else {
                    withTimeoutOrNull(4_000L) {
                        suspendCancellableCoroutine { cont ->
                            manager.resolveService(
                                serviceInfo,
                                object : NsdManager.ResolveListener {
                                    override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) {
                                        if (cont.isActive) cont.resume(Unit)
                                    }

                                    override fun onServiceResolved(resolved: NsdServiceInfo) {
                                        runCatching { handleResolved(resolved) }
                                        if (cont.isActive) cont.resume(Unit)
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun handleResolved(resolved: NsdServiceInfo) {
        val candidates: List<InetAddress> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            resolved.hostAddresses + listOfNotNull(resolved.host)
        } else {
            listOfNotNull(resolved.host)
        }
        val chosenAddress = candidates.firstOrNull { it is Inet4Address && !it.isLoopbackAddress }
            ?: candidates.firstOrNull { !it.isLoopbackAddress && !it.isLinkLocalAddress }
            ?: return

        val rawHost = chosenAddress.hostAddress?.substringBefore('%')?.trim() ?: return
        if (rawHost.isEmpty()) return
        val formattedHost = if (rawHost.contains(':') && !rawHost.startsWith("[")) "[$rawHost]" else rawHost

        val port = resolved.port
        if (port <= 0) return

        // Exclude self if listening on same IP & port
        val localIps = NetworkAddressProvider.getActiveIpv4Interfaces().mapNotNull { it.second.hostAddress }.toSet()
        if (localServerPort == port && rawHost in localIps) return

        val attrs = runCatching { resolved.attributes }.getOrNull().orEmpty()
        val rawServiceName = resolved.serviceName?.takeIf { it.isNotBlank() } ?: formattedHost
        val displayName = attrs["serverName"]?.toUtf8String()
            ?: attrs["name"]?.toUtf8String()
            ?: rawServiceName
        val mode = attrs["mode"]?.toUtf8String() ?: "SERVER"
        val path = attrs["path"]?.toUtf8String() ?: "/api/shares"

        val endpointKey = "$formattedHost:$port"
        serviceNameToEndpoint[rawServiceName] = endpointKey
        discoveredByEndpoint[endpointKey] = DiscoveredServer(
            serviceName = displayName,
            host = formattedHost,
            port = port,
            mode = mode,
            path = path,
            url = "http://$formattedHost:$port"
        )
        publishDiscovered()
    }

    private fun ByteArray.toUtf8String(): String? =
        runCatching { String(this, Charsets.UTF_8).trim().takeIf { it.isNotEmpty() } }.getOrNull()

    private fun publishDiscovered() {
        _discoveredServers.update {
            deduplicateServers(discoveredByEndpoint.values.toList())
        }
    }

    companion object {
        const val SERVICE_TYPE = "_http._tcp."

        fun deduplicateServers(servers: List<DiscoveredServer>): List<DiscoveredServer> {
            return servers
                .distinctBy { "${it.host}:${it.port}" }
                .sortedBy { it.serviceName.lowercase() }
        }
    }
}
