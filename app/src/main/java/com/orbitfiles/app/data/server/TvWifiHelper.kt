package com.orbitfiles.app.data.server

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.provider.Settings
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged

enum class TvNetworkType {
    WIFI,
    ETHERNET,
    OTHER,
    DISCONNECTED
}

data class TvWifiStatus(
    val type: TvNetworkType = TvNetworkType.DISCONNECTED,
    val ssid: String? = null,
    val ipAddress: String? = null,
    val bandLabel: String? = null,
    val signalBars: Int? = null
) {
    val isConnected: Boolean
        get() = type != TvNetworkType.DISCONNECTED

    val isWifi: Boolean
        get() = type == TvNetworkType.WIFI
}

object TvWifiHelper {

    fun cleanSsid(rawSsid: String?): String? {
        val trimmed = rawSsid?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        val unquoted = if (trimmed.length >= 2 && trimmed.startsWith('"') && trimmed.endsWith('"')) {
            trimmed.substring(1, trimmed.length - 1).trim()
        } else {
            trimmed
        }
        if (unquoted.isEmpty()) return null
        if (unquoted.equals("<unknown ssid>", ignoreCase = true)) return null
        if (unquoted.equals("0x", ignoreCase = true)) return null
        return unquoted
    }

    fun frequencyToBandLabel(frequencyMhz: Int): String? = when (frequencyMhz) {
        in 2400..2500 -> "2.4 GHz"
        in 4900..5900 -> "5 GHz"
        in 5925..7125 -> "6 GHz"
        else -> null
    }

    fun rssiToSignalBars(rssi: Int): Int? {
        if (rssi !in -120..-1) return null
        return when {
            rssi >= -55 -> 4
            rssi >= -67 -> 3
            rssi >= -78 -> 2
            rssi >= -88 -> 1
            else -> 0
        }
    }

    fun formatTvNetworkTitle(status: TvWifiStatus): String = when (status.type) {
        TvNetworkType.WIFI -> if (status.ssid != null) "Wi-Fi • ${status.ssid}" else "Wi-Fi Connected"
        TvNetworkType.ETHERNET -> "Ethernet Connected"
        TvNetworkType.OTHER -> "Network Connected"
        TvNetworkType.DISCONNECTED -> "No Wi-Fi Connected"
    }

    fun formatTvNetworkSubtitle(status: TvWifiStatus): String {
        if (!status.isConnected) {
            return "Open Android TV Wi-Fi settings to connect to a network or hotspot"
        }
        val parts = listOfNotNull(status.ipAddress, status.bandLabel)
            .filter { it.isNotBlank() }
        return if (parts.isEmpty()) "Connected" else parts.joinToString(" • ")
    }

    fun formatTvNetworkSummary(status: TvWifiStatus): String {
        val title = formatTvNetworkTitle(status)
        return if (!status.ipAddress.isNullOrBlank()) "$title (${status.ipAddress})" else title
    }

    fun wifiSettingsIntentActions(sdkInt: Int = Build.VERSION.SDK_INT): List<String> = buildList {
        add(Settings.ACTION_WIFI_SETTINGS)
        if (sdkInt >= Build.VERSION_CODES.Q) {
            add(Settings.Panel.ACTION_WIFI)
            add(Settings.Panel.ACTION_INTERNET_CONNECTIVITY)
        }
        add(Settings.ACTION_WIRELESS_SETTINGS)
        add(Settings.ACTION_SETTINGS)
    }

    fun readCurrentTvWifiStatus(
        context: Context,
        overrideCapabilities: NetworkCapabilities? = null
    ): TvWifiStatus {
        val cm = runCatching {
            context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        }.getOrNull()
        val activeNetwork = runCatching { cm?.activeNetwork }.getOrNull()
        val capabilities = overrideCapabilities ?: runCatching {
            activeNetwork?.let { cm?.getNetworkCapabilities(it) }
        }.getOrNull()

        val ipv4Interfaces = runCatching { NetworkAddressProvider.getActiveIpv4Interfaces() }
            .getOrDefault(emptyList())

        val networkType = when {
            capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true -> TvNetworkType.WIFI
            capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) == true -> TvNetworkType.ETHERNET
            activeNetwork != null || ipv4Interfaces.isNotEmpty() -> TvNetworkType.OTHER
            else -> TvNetworkType.DISCONNECTED
        }

        if (networkType == TvNetworkType.DISCONNECTED) {
            return TvWifiStatus(type = TvNetworkType.DISCONNECTED)
        }

        val ipAddress = when (networkType) {
            TvNetworkType.WIFI -> ipv4Interfaces.firstOrNull {
                it.first.name.startsWith("wlan", ignoreCase = true)
            } ?: ipv4Interfaces.firstOrNull()
            TvNetworkType.ETHERNET -> ipv4Interfaces.firstOrNull {
                it.first.name.startsWith("eth", ignoreCase = true)
            } ?: ipv4Interfaces.firstOrNull()
            else -> ipv4Interfaces.firstOrNull()
        }?.second?.hostAddress

        if (networkType != TvNetworkType.WIFI) {
            return TvWifiStatus(
                type = networkType,
                ipAddress = ipAddress
            )
        }

        val wifiInfo = extractWifiInfo(context, capabilities)
        val ssid = cleanSsid(runCatching { wifiInfo?.ssid }.getOrNull())
        val frequency = runCatching { wifiInfo?.frequency ?: -1 }.getOrDefault(-1)
        val rssi = runCatching { wifiInfo?.rssi ?: Int.MIN_VALUE }.getOrDefault(Int.MIN_VALUE)

        return TvWifiStatus(
            type = TvNetworkType.WIFI,
            ssid = ssid,
            ipAddress = ipAddress,
            bandLabel = frequencyToBandLabel(frequency),
            signalBars = rssiToSignalBars(rssi)
        )
    }

    private fun extractWifiInfo(context: Context, capabilities: NetworkCapabilities?): WifiInfo? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val fromCaps = runCatching { capabilities?.transportInfo as? WifiInfo }.getOrNull()
            if (fromCaps != null) return fromCaps
        }
        val wifiManager = runCatching {
            context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        }.getOrNull()
        @Suppress("DEPRECATION")
        return runCatching { wifiManager?.connectionInfo }.getOrNull()
    }

    fun observeTvWifiStatus(context: Context): Flow<TvWifiStatus> = callbackFlow {
        val appContext = context.applicationContext
        trySend(readCurrentTvWifiStatus(appContext))

        val cm = runCatching {
            appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        }.getOrNull()

        if (cm == null) {
            awaitClose { }
            return@callbackFlow
        }

        val callback = createNetworkCallback(
            onUpdated = { caps ->
                trySend(readCurrentTvWifiStatus(appContext, caps))
            }
        )

        val registered = runCatching {
            cm.registerDefaultNetworkCallback(callback)
        }.isSuccess

        awaitClose {
            if (registered) {
                runCatching { cm.unregisterNetworkCallback(callback) }
            }
        }
    }.distinctUntilChanged()

    private fun createNetworkCallback(
        onUpdated: (NetworkCapabilities?) -> Unit
    ): ConnectivityManager.NetworkCallback {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            object : ConnectivityManager.NetworkCallback(FLAG_INCLUDE_LOCATION_INFO) {
                override fun onAvailable(network: Network) {
                    onUpdated(null)
                }

                override fun onLost(network: Network) {
                    onUpdated(null)
                }

                override fun onLinkPropertiesChanged(
                    network: Network,
                    linkProperties: android.net.LinkProperties
                ) {
                    onUpdated(null)
                }

                override fun onCapabilitiesChanged(
                    network: Network,
                    networkCapabilities: NetworkCapabilities
                ) {
                    onUpdated(networkCapabilities)
                }
            }
        } else {
            object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    onUpdated(null)
                }

                override fun onLost(network: Network) {
                    onUpdated(null)
                }

                override fun onLinkPropertiesChanged(
                    network: Network,
                    linkProperties: android.net.LinkProperties
                ) {
                    onUpdated(null)
                }

                override fun onCapabilitiesChanged(
                    network: Network,
                    networkCapabilities: NetworkCapabilities
                ) {
                    onUpdated(networkCapabilities)
                }
            }
        }
    }

    fun openTvWifiSettings(context: Context): Boolean {
        val activity = context.findActivity()
        val launchContext = activity ?: context
        for (action in wifiSettingsIntentActions()) {
            val intent = Intent(action).apply {
                if (activity == null) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            if (runCatching { launchContext.startActivity(intent) }.isSuccess) {
                return true
            }
        }
        return false
    }

    private tailrec fun Context.findActivity(): Activity? = when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }
}
