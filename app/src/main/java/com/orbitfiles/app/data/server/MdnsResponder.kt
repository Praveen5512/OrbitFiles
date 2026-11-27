package com.orbitfiles.app.data.server

import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.net.DatagramPacket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.MulticastSocket
import java.net.NetworkInterface
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Pure Kotlin UDP 5353 mDNS responder so devices on Android SoftAP Hotspots and
 * Wi-Fi LAN discover Orbit Files even when Android's NsdManager drops hotspot multicast.
 */
class MdnsResponder {

    private val running = AtomicBoolean(false)
    private var socket: MulticastSocket? = null
    private var scope: CoroutineScope? = null
    private var listenJob: Job? = null

    val isActive: Boolean
        get() = running.get()

    fun start(serviceName: String, port: Int, txtAttributes: Map<String, String>) {
        stop()
        val exceptionHandler = CoroutineExceptionHandler { _, _ -> }
        val mdnsScope = CoroutineScope(SupervisorJob() + Dispatchers.IO + exceptionHandler)
        scope = mdnsScope
        running.set(true)

        val multicastGroup = runCatching { InetAddress.getByName("224.0.0.251") }.getOrNull() ?: return
        val sock = runCatching {
            MulticastSocket(5353).apply {
                reuseAddress = true
                timeToLive = 255
            }
        }.getOrNull()

        if (sock == null) {
            running.set(false)
            return
        }
        socket = sock

        // Join multicast group across all active interfaces (wlan*, ap*, eth*, rndis*)
        val activeIfs = NetworkAddressProvider.getActiveIpv4Interfaces()
        activeIfs.map { it.first }.distinctBy { it.name }.forEach { nif ->
            runCatching {
                sock.joinGroup(InetSocketAddress(multicastGroup, 5353), nif)
            }
        }

        val cleanName = MdnsPacket.sanitizeLabel(serviceName)
        val instanceFqdn = "$cleanName.${MdnsPacket.SERVICE_TYPE}"
        val hostFqdn = "$cleanName.local"

        // Unsolicited announcement bursts (0ms, 250ms, 500ms, 1000ms)
        mdnsScope.launch {
            val delays = longArrayOf(0L, 250L, 250L, 500L)
            for (d in delays) {
                if (!running.get() || !isActive) break
                if (d > 0L) delay(d)
                broadcastAnnouncement(sock, multicastGroup, serviceName, port, txtAttributes, includePtr = true)
            }
        }

        // Listen for mDNS queries
        listenJob = mdnsScope.launch {
            val buffer = ByteArray(2048)
            while (isActive && running.get()) {
                val packet = DatagramPacket(buffer, buffer.size)
                val received = runCatching {
                    sock.receive(packet)
                    true
                }.getOrDefault(false)
                if (!received) break

                val questions = MdnsPacket.parseQuestions(packet.data, packet.length)
                if (questions.isEmpty()) continue

                val shouldReplyPtr = questions.any {
                    it.qName.equals(MdnsPacket.SERVICE_TYPE, ignoreCase = true) &&
                        (it.qType == MdnsPacket.TYPE_PTR || it.qType == MdnsPacket.TYPE_ANY)
                }
                val shouldReplyInstance = questions.any {
                    it.qName.equals(instanceFqdn, ignoreCase = true) ||
                        it.qName.equals(hostFqdn, ignoreCase = true)
                }

                if (shouldReplyPtr || shouldReplyInstance) {
                    val replyIp = matchBestLocalIp(packet.address) ?: continue
                    val responseBytes = MdnsPacket.buildResponsePacket(
                        serviceName = serviceName,
                        port = port,
                        ipv4Address = replyIp,
                        txtAttributes = txtAttributes,
                        includePtr = shouldReplyPtr
                    )
                    val outPacket = DatagramPacket(responseBytes, responseBytes.size, multicastGroup, 5353)
                    runCatching { sock.send(outPacket) }
                }
            }
        }
    }

    fun stop() {
        running.set(false)
        listenJob?.cancel()
        listenJob = null
        runCatching { socket?.close() }
        socket = null
        scope?.cancel()
        scope = null
    }

    private fun broadcastAnnouncement(
        sock: MulticastSocket,
        group: InetAddress,
        serviceName: String,
        port: Int,
        txt: Map<String, String>,
        includePtr: Boolean
    ) {
        for ((nif, ipv4) in NetworkAddressProvider.getActiveIpv4Interfaces()) {
            runCatching {
                val payload = MdnsPacket.buildResponsePacket(
                    serviceName = serviceName,
                    port = port,
                    ipv4Address = ipv4,
                    txtAttributes = txt,
                    includePtr = includePtr
                )
                sock.networkInterface = nif
                sock.send(DatagramPacket(payload, payload.size, group, 5353))
            }
        }
    }

    private fun matchBestLocalIp(sender: InetAddress?): Inet4Address? {
        val active = NetworkAddressProvider.getActiveIpv4Interfaces()
        if (active.isEmpty()) return null
        val senderBytes = (sender as? Inet4Address)?.address
        if (senderBytes != null) {
            val sameSubnet = active.firstOrNull { (_, local) ->
                val lb = local.address
                lb[0] == senderBytes[0] && lb[1] == senderBytes[1] && lb[2] == senderBytes[2]
            }
            if (sameSubnet != null) return sameSubnet.second
        }
        return active.first().second
    }
}
