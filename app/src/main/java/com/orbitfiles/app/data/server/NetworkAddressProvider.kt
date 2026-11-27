package com.orbitfiles.app.data.server

import com.orbitfiles.app.domain.model.NetworkAddressInfo
import java.net.Inet4Address
import java.net.NetworkInterface

object NetworkAddressProvider {

    fun getActiveIpv4Interfaces(): List<Pair<NetworkInterface, Inet4Address>> {
        val result = mutableListOf<Pair<NetworkInterface, Inet4Address>>()
        val interfaces = runCatching { NetworkInterface.getNetworkInterfaces() }.getOrNull() ?: return emptyList()
        while (interfaces.hasMoreElements()) {
            val nif = interfaces.nextElement()
            val up = runCatching { nif.isUp && !nif.isLoopback && !nif.isVirtual }.getOrDefault(false)
            if (!up) continue
            val addrs = nif.inetAddresses
            while (addrs.hasMoreElements()) {
                val addr = addrs.nextElement()
                if (addr is Inet4Address && !addr.isLoopbackAddress && addr.isSiteLocalAddress) {
                    result += nif to addr
                }
            }
        }
        return result.sortedBy { priorityOf(it.first.name) }
    }

    fun getNetworkAddresses(port: Int): List<NetworkAddressInfo> {
        return getActiveIpv4Interfaces().map { (nif, addr) ->
            val ip = addr.hostAddress.orEmpty()
            val name = nif.name.lowercase()
            val (type, label) = when {
                name.startsWith("wlan") -> "WIFI" to "Wi-Fi ($name)"
                name.startsWith("ap") || name.startsWith("swlan") -> "HOTSPOT" to "Hotspot ($name)"
                name.startsWith("eth") -> "ETHERNET" to "Ethernet ($name)"
                name.startsWith("rndis") -> "USB" to "USB Tethering ($name)"
                else -> "LAN" to "Network ($name)"
            }
            NetworkAddressInfo(
                interfaceName = nif.name,
                displayName = label,
                ip = ip,
                url = "http://$ip:$port",
                type = type
            )
        }
    }

    private fun priorityOf(ifName: String): Int {
        val lower = ifName.lowercase()
        return when {
            lower.startsWith("wlan") -> 0
            lower.startsWith("eth") -> 1
            lower.startsWith("ap") || lower.startsWith("swlan") -> 2
            else -> 3
        }
    }
}
