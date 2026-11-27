package com.orbitfiles.app.domain.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.nio.file.Files
import java.util.zip.Deflater

class MkvSubtitleExtractorTest {

    @Test
    fun `inspects and extracts UTF8, ASS, and zlib-compressed embedded subtitle tracks`() {
        val mkvFile = Files.createTempFile("orbit_test_", ".mkv").toFile()
        try {
            val bytes = buildSampleMkv(
                includeSeekHeadTrailingTracks = false
            )
            mkvFile.writeBytes(bytes)

            FileInputStream(mkvFile).use { fis ->
                val inspection = MkvSubtitleExtractor.inspectTracks(fis.channel, mkvFile.length())
                // Track 1 is video, Track 5 is PGS bitmap (unsupported) -> only tracks 2, 3, 4
                assertEquals(3, inspection.tracks.size)
                assertEquals(listOf(2, 3, 4), inspection.tracks.map { it.trackNumber })
                assertEquals("S_TEXT/UTF8", inspection.tracks[0].codecId)
                assertEquals("eng", inspection.tracks[0].language)
                assertEquals("S_TEXT/ASS", inspection.tracks[1].codecId)
                assertTrue(inspection.tracks[2].isZlibCompressed)

                val vttPlain = MkvSubtitleExtractor.extractTrackToWebVtt(fis.channel, mkvFile.length(), 2)
                assertNotNull(vttPlain)
                assertTrue(vttPlain!!.startsWith("WEBVTT"))
                assertTrue(vttPlain.contains("00:00:01.000 --> 00:00:03.500"))
                assertTrue(vttPlain.contains("Hello from Orbit MKV!"))

                val vttAss = MkvSubtitleExtractor.extractTrackToWebVtt(fis.channel, mkvFile.length(), 3)
                assertNotNull(vttAss)
                assertTrue(vttAss!!.contains("Top line\nSecond line"))
                assertTrue(!vttAss.contains("{\\an8}"))

                val vttZlib = MkvSubtitleExtractor.extractTrackToWebVtt(fis.channel, mkvFile.length(), 4)
                assertNotNull(vttZlib)
                assertTrue(vttZlib!!.contains("Zlib compressed cue"))
            }
        } finally {
            mkvFile.delete()
        }
    }

    @Test
    fun `follows SeekHead when Tracks element appears after Clusters`() {
        val mkvFile = Files.createTempFile("orbit_seekhead_", ".mkv").toFile()
        try {
            mkvFile.writeBytes(buildSampleMkv(includeSeekHeadTrailingTracks = true))
            FileInputStream(mkvFile).use { fis ->
                val inspection = MkvSubtitleExtractor.inspectTracks(fis.channel, mkvFile.length())
                assertEquals(3, inspection.tracks.size)
                assertEquals(2, inspection.tracks.first().trackNumber)
            }
        } finally {
            mkvFile.delete()
        }
    }

    @Test
    fun `converts SRT timestamps to WebVTT cleanly`() {
        val srt = "\uFEFF1\r\n00:01:02,345 --> 00:01:05,678\r\nLine one\r\n"
        val vtt = MkvSubtitleExtractor.srtToWebVtt(srt)
        assertTrue(vtt.startsWith("WEBVTT\n\n"))
        assertTrue(vtt.contains("00:01:02.345 --> 00:01:05.678"))
        assertTrue(vtt.contains("Line one"))
    }

    private fun buildSampleMkv(includeSeekHeadTrailingTracks: Boolean): ByteArray {
        val ebmlHeader = el(0x1A45DFA3L, el(0x4286L, byteArrayOf(1)))

        val infoEl = el(0x1549A966L, el(0x2AD7B1L, uIntBytes(1_000_000L)))

        val videoTrack = el(
            0xAEL,
            el(0xD7L, uIntBytes(1)) +
                el(0x83L, uIntBytes(1)) + // video
                el(0x86L, "V_MPEG4/ISO/AVC".toByteArray())
        )
        val srtTrack = el(
            0xAEL,
            el(0xD7L, uIntBytes(2)) +
                el(0x83L, uIntBytes(17)) + // subtitle
                el(0x22B59CL, "eng".toByteArray()) +
                el(0x536EL, "English SRT".toByteArray()) +
                el(0x86L, "S_TEXT/UTF8".toByteArray())
        )
        val assTrack = el(
            0xAEL,
            el(0xD7L, uIntBytes(3)) +
                el(0x83L, uIntBytes(17)) +
                el(0x22B59CL, "jpn".toByteArray()) +
                el(0x86L, "S_TEXT/ASS".toByteArray())
        )
        val zlibTrack = el(
            0xAEL,
            el(0xD7L, uIntBytes(4)) +
                el(0x83L, uIntBytes(17)) +
                el(0x22B59CL, "spa".toByteArray()) +
                el(0x86L, "S_TEXT/UTF8".toByteArray()) +
                el(0x6D80L, el(0x6240L, el(0x5034L, el(0x4254L, uIntBytes(0)))))
        )
        val pgsTrack = el(
            0xAEL,
            el(0xD7L, uIntBytes(5)) +
                el(0x83L, uIntBytes(17)) +
                el(0x86L, "S_HDMV/PGS".toByteArray())
        )
        val tracksEl = el(0x1654AE6BL, videoTrack + srtTrack + assTrack + zlibTrack + pgsTrack)

        // Cluster starting at 1000ms
        val fakeVideoPayload = ByteArray(256) { 0x55 }
        val videoSimpleBlock = el(0xA3L, blockBytes(1, 0, fakeVideoPayload))
        val srtBlockGroup = el(
            0xA0L,
            el(0xA1L, blockBytes(2, 0, "Hello from Orbit MKV!".toByteArray())) +
                el(0x9BL, uIntBytes(2500))
        )
        val assBlockGroup = el(
            0xA0L,
            el(0xA1L, blockBytes(3, 500, "1,0,Default,,0,0,0,,{\\an8}Top line\\NSecond line".toByteArray())) +
                el(0x9BL, uIntBytes(2000))
        )
        val zlibBlockGroup = el(
            0xA0L,
            el(0xA1L, blockBytes(4, 1000, deflate("Zlib compressed cue".toByteArray()))) +
                el(0x9BL, uIntBytes(1500))
        )
        val clusterEl = el(
            0x1F43B675L,
            el(0xE7L, uIntBytes(1000)) + videoSimpleBlock + srtBlockGroup + assBlockGroup + zlibBlockGroup
        )

        val segContent = if (!includeSeekHeadTrailingTracks) {
            infoEl + tracksEl + clusterEl
        } else {
            // Put SeekHead -> Info -> Cluster -> Tracks (compute exact offset of Tracks inside Segment)
            val dummySeekHead = buildSeekHead(0L)
            val tracksOffset = (dummySeekHead.size + infoEl.size + clusterEl.size).toLong()
            val realSeekHead = buildSeekHead(tracksOffset)
            assertEquals(dummySeekHead.size, realSeekHead.size)
            realSeekHead + infoEl + clusterEl + tracksEl
        }

        return ebmlHeader + el(0x18538067L, segContent)
    }

    private fun buildSeekHead(tracksOffset: Long): ByteArray {
        val posBytes = ByteArray(4)
        posBytes[0] = ((tracksOffset shr 24) and 0xFF).toByte()
        posBytes[1] = ((tracksOffset shr 16) and 0xFF).toByte()
        posBytes[2] = ((tracksOffset shr 8) and 0xFF).toByte()
        posBytes[3] = (tracksOffset and 0xFF).toByte()
        val seekTracks = el(0x4DBBL, el(0x53ABL, byteArrayOf(0x16, 0x54, 0xAE.toByte(), 0x6B)) + el(0x53ACL, posBytes))
        return el(0x114D9B74L, seekTracks)
    }

    private fun blockBytes(trackNum: Int, relTs: Int, payload: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(0x80 or trackNum) // 1-byte VINT
        out.write((relTs shr 8) and 0xFF)
        out.write(relTs and 0xFF)
        out.write(0x00) // flags
        out.write(payload)
        return out.toByteArray()
    }

    private fun deflate(raw: ByteArray): ByteArray {
        val deflater = Deflater()
        deflater.setInput(raw)
        deflater.finish()
        val out = ByteArrayOutputStream()
        val buf = ByteArray(256)
        while (!deflater.finished()) {
            val n = deflater.deflate(buf)
            out.write(buf, 0, n)
        }
        deflater.end()
        return out.toByteArray()
    }

    private fun el(id: Long, payload: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        writeId(out, id)
        writeSize(out, payload.size.toLong())
        out.write(payload)
        return out.toByteArray()
    }

    private fun writeId(out: ByteArrayOutputStream, id: Long) {
        val bytes = mutableListOf<Byte>()
        var v = id
        do {
            bytes.add(0, (v and 0xFF).toByte())
            v = v ushr 8
        } while (v != 0L)
        bytes.forEach { out.write(it.toInt() and 0xFF) }
    }

    private fun writeSize(out: ByteArrayOutputStream, size: Long) {
        if (size < 127) {
            out.write((0x80L or size).toInt())
        } else {
            out.write((0x4000L or size).ushr(8).toInt() and 0xFF)
            out.write((0x4000L or size).toInt() and 0xFF)
        }
    }

    private fun uIntBytes(v: Long): ByteArray {
        val bytes = mutableListOf<Byte>()
        var cur = v
        do {
            bytes.add(0, (cur and 0xFF).toByte())
            cur = cur ushr 8
        } while (cur != 0L)
        return bytes.toByteArray()
    }
}
