package com.orbitfiles.app.server

import com.orbitfiles.app.data.server.MdnsPacket
import com.orbitfiles.app.data.server.NsdDiscoveryManager
import com.orbitfiles.app.domain.model.DiscoveredServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.net.Inet4Address
import java.net.InetAddress

class MdnsPacketTest {

    @Test
    fun `builds valid mDNS PTR SRV TXT A response packet`() {
        val ipv4 = InetAddress.getByAddress(byteArrayOf(192.toByte(), 168.toByte(), 1.toByte(), 42.toByte())) as Inet4Address
        val packet = MdnsPacket.buildResponsePacket(
            serviceName = "OrbitFiles-TV",
            port = 8080,
            ipv4Address = ipv4,
            txtAttributes = mapOf("path" to "/api/shares", "mode" to "SERVER"),
            includePtr = true
        )

        // Header: ID=0, Flags=0x8400, QD=0, AN=4
        assertEquals(0x84, packet[2].toInt() and 0xFF)
        assertEquals(0x00, packet[3].toInt() and 0xFF)
        assertEquals(4, packet[7].toInt() and 0xFF)
        val ascii = String(packet, Charsets.ISO_8859_1)
        assertTrue(ascii.contains("_http"))
        assertTrue(ascii.contains("OrbitFiles-TV"))
        assertTrue(ascii.contains("path=/api/shares"))
    }

    @Test
    fun `parses mDNS PTR question for _http _tcp local`() {
        val out = ByteArrayOutputStream()
        // Header: ID=0, Flags=0 (query), QD=1, AN=0, NS=0, AR=0
        out.write(byteArrayOf(0, 0, 0, 0, 0, 1, 0, 0, 0, 0, 0, 0))
        // QNAME: _http._tcp.local
        for (lbl in listOf("_http", "_tcp", "local")) {
            out.write(lbl.length)
            out.write(lbl.toByteArray(Charsets.UTF_8))
        }
        out.write(0)
        // QTYPE = PTR (12), QCLASS = IN (1)
        out.write(byteArrayOf(0, 12, 0, 1))

        val bytes = out.toByteArray()
        val questions = MdnsPacket.parseQuestions(bytes, bytes.size)
        assertEquals(1, questions.size)
        assertEquals("_http._tcp.local", questions.first().qName)
        assertEquals(MdnsPacket.TYPE_PTR, questions.first().qType)
    }

    @Test
    fun `deduplicateServers collapses duplicate host-port entries from dual NSD and mDNS`() {
        val list = listOf(
            DiscoveredServer("OrbitFiles-Phone", "192.168.1.25", 8080, "SERVER", "/api/shares", "http://192.168.1.25:8080"),
            DiscoveredServer("OrbitFiles-Phone (1)", "192.168.1.25", 8080, "SERVER", "/api/shares", "http://192.168.1.25:8080"),
            DiscoveredServer("OrbitFiles-TV", "192.168.1.30", 8080, "SERVER", "/api/shares", "http://192.168.1.30:8080")
        )
        val deduped = NsdDiscoveryManager.deduplicateServers(list)
        assertEquals(2, deduped.size)
        assertEquals(listOf("192.168.1.25", "192.168.1.30"), deduped.map { it.host })
    }
}
