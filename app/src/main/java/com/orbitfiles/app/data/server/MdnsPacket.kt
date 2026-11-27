package com.orbitfiles.app.data.server

import java.io.ByteArrayOutputStream
import java.net.Inet4Address
import java.nio.ByteBuffer

data class DnsQuestion(
    val qName: String,
    val qType: Int,
    val qClass: Int
)

/**
 * Pure Kotlin RFC 1035 / RFC 6762 DNS packet parser & serializer for mDNS discovery
 * (`PTR`, `SRV`, `TXT`, `A` records on `224.0.0.251:5353`).
 */
object MdnsPacket {

    const val TYPE_A = 1
    const val TYPE_PTR = 12
    const val TYPE_TXT = 16
    const val TYPE_SRV = 33
    const val TYPE_ANY = 255

    const val CLASS_IN = 1
    const val CLASS_IN_FLUSH = 0x8001

    const val SERVICE_TYPE = "_http._tcp.local"

    fun parseQuestions(packet: ByteArray, length: Int): List<DnsQuestion> {
        if (length < 12) return emptyList()
        val buf = ByteBuffer.wrap(packet, 0, length)
        buf.position(2)
        val flags = buf.short.toInt() and 0xFFFF
        val isQuery = (flags and 0x8000) == 0
        if (!isQuery) return emptyList()

        val qdCount = buf.short.toInt() and 0xFFFF
        buf.position(12)
        val result = ArrayList<DnsQuestion>(qdCount.coerceAtMost(16))

        for (i in 0 until qdCount) {
            val name = readDnsName(packet, length, buf) ?: break
            if (buf.remaining() < 4) break
            val qType = buf.short.toInt() and 0xFFFF
            val qClass = buf.short.toInt() and 0x7FFF
            result += DnsQuestion(qName = name, qType = qType, qClass = qClass)
        }
        return result
    }

    fun buildResponsePacket(
        serviceName: String,
        port: Int,
        ipv4Address: Inet4Address,
        txtAttributes: Map<String, String>,
        includePtr: Boolean = true,
        ttlPtrSeconds: Int = 4500,
        ttlHostSeconds: Int = 120
    ): ByteArray {
        val cleanHost = sanitizeLabel(serviceName)
        val instanceFqdn = "$cleanHost.$SERVICE_TYPE"
        val hostFqdn = "$cleanHost.local"

        val out = ByteArrayOutputStream(512)
        // Header: ID=0, Flags=0x8400 (Response, Authoritative), QD=0
        writeU16(out, 0)
        writeU16(out, 0x8400)
        writeU16(out, 0)
        val answerCount = if (includePtr) 4 else 3
        writeU16(out, answerCount)
        writeU16(out, 0)
        writeU16(out, 0)

        if (includePtr) {
            // 1. PTR: _http._tcp.local -> <service>._http._tcp.local
            writeDnsName(out, SERVICE_TYPE)
            writeU16(out, TYPE_PTR)
            writeU16(out, CLASS_IN)
            writeU32(out, ttlPtrSeconds.toLong())
            val ptrRdata = encodeNameBytes(instanceFqdn)
            writeU16(out, ptrRdata.size)
            out.write(ptrRdata)
        }

        // 2. SRV: <service>._http._tcp.local -> <host>.local:port
        writeDnsName(out, instanceFqdn)
        writeU16(out, TYPE_SRV)
        writeU16(out, CLASS_IN_FLUSH)
        writeU32(out, ttlHostSeconds.toLong())
        val srvHostBytes = encodeNameBytes(hostFqdn)
        writeU16(out, 6 + srvHostBytes.size)
        writeU16(out, 0) // priority
        writeU16(out, 0) // weight
        writeU16(out, port)
        out.write(srvHostBytes)

        // 3. TXT: <service>._http._tcp.local -> key=value entries
        writeDnsName(out, instanceFqdn)
        writeU16(out, TYPE_TXT)
        writeU16(out, CLASS_IN_FLUSH)
        writeU32(out, ttlHostSeconds.toLong())
        val txtRdata = encodeTxtBytes(txtAttributes)
        writeU16(out, txtRdata.size)
        out.write(txtRdata)

        // 4. A: <host>.local -> IPv4
        writeDnsName(out, hostFqdn)
        writeU16(out, TYPE_A)
        writeU16(out, CLASS_IN_FLUSH)
        writeU32(out, ttlHostSeconds.toLong())
        val ipBytes = ipv4Address.address
        writeU16(out, ipBytes.size)
        out.write(ipBytes)

        return out.toByteArray()
    }

    fun sanitizeLabel(raw: String): String {
        return raw.trim()
            .replace(Regex("[^A-Za-z0-9_-]"), "-")
            .trim('-')
            .take(60)
            .ifBlank { "OrbitFiles" }
    }

    private fun readDnsName(packet: ByteArray, limit: Int, buf: ByteBuffer): String? {
        val labels = mutableListOf<String>()
        var pos = buf.position()
        var jumped = false
        var endPos = -1
        var jumps = 0

        while (pos < limit && jumps < 16) {
            val len = packet[pos].toInt() and 0xFF
            if (len == 0) {
                pos++
                if (!jumped) endPos = pos
                break
            }
            if ((len and 0xC0) == 0xC0) {
                if (pos + 1 >= limit) return null
                val ptr = ((len and 0x3F) shl 8) or (packet[pos + 1].toInt() and 0xFF)
                if (!jumped) endPos = pos + 2
                pos = ptr
                jumped = true
                jumps++
            } else {
                pos++
                if (pos + len > limit) return null
                labels += String(packet, pos, len, Charsets.UTF_8)
                pos += len
            }
        }
        if (endPos >= 0) {
            buf.position(endPos)
        } else if (!jumped) {
            buf.position(pos.coerceAtMost(limit))
        }
        return labels.joinToString(".")
    }

    private fun encodeNameBytes(fqdn: String): ByteArray {
        val out = ByteArrayOutputStream()
        writeDnsName(out, fqdn)
        return out.toByteArray()
    }

    private fun writeDnsName(out: ByteArrayOutputStream, fqdn: String) {
        val parts = fqdn.trim('.').split('.').filter { it.isNotEmpty() }
        for (part in parts) {
            val bytes = part.toByteArray(Charsets.UTF_8)
            val len = bytes.size.coerceAtMost(63)
            out.write(len)
            out.write(bytes, 0, len)
        }
        out.write(0)
    }

    private fun encodeTxtBytes(attrs: Map<String, String>): ByteArray {
        if (attrs.isEmpty()) return byteArrayOf(0)
        val out = ByteArrayOutputStream()
        for ((k, v) in attrs) {
            val entry = "$k=$v".toByteArray(Charsets.UTF_8)
            val len = entry.size.coerceAtMost(255)
            out.write(len)
            out.write(entry, 0, len)
        }
        return out.toByteArray()
    }

    private fun writeU16(out: ByteArrayOutputStream, value: Int) {
        out.write((value ushr 8) and 0xFF)
        out.write(value and 0xFF)
    }

    private fun writeU32(out: ByteArrayOutputStream, value: Long) {
        out.write(((value ushr 24) and 0xFF).toInt())
        out.write(((value ushr 16) and 0xFF).toInt())
        out.write(((value ushr 8) and 0xFF).toInt())
        out.write((value and 0xFF).toInt())
    }
}
