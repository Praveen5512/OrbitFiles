package com.orbitfiles.app.server

import com.orbitfiles.app.data.server.FileShareDataSource
import com.orbitfiles.app.data.server.Http206FileServer
import com.orbitfiles.app.data.server.SeekableFileHandle
import com.orbitfiles.app.data.server.ServerFileEntry
import com.orbitfiles.app.data.server.SubtitleProvider
import com.orbitfiles.app.data.server.SubtitleTrackInfo
import com.orbitfiles.app.data.server.TmdbMetadataItem
import com.orbitfiles.app.data.server.TmdbMetadataProvider
import com.orbitfiles.app.data.server.TmdbSearchCandidate
import com.orbitfiles.app.domain.engine.PathSanitizer
import com.orbitfiles.app.domain.model.SharedFolder
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.io.FileInputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.nio.file.Files

class Http206FileServerTest {

    private lateinit var tempDir: File
    private lateinit var server: Http206FileServer
    private lateinit var share: SharedFolder

    @Before
    fun setUp() {
        tempDir = Files.createTempDirectory("orbit_http206_test").toFile()
        File(tempDir, "movie.bin").writeBytes("ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789".toByteArray())
        File(tempDir, "large.bin").writeBytes(ByteArray(512 * 1024) { (it % 251).toByte() })
        val sub = File(tempDir, "docs").apply { mkdirs() }
        File(sub, "notes.txt").writeText("Hello Orbit HTTP 206!")

        share = SharedFolder(
            id = "share1",
            name = "TestShare",
            uriString = tempDir.toURI().toString(),
            displayPath = "/TestShare"
        )

        val dataSource = object : FileShareDataSource {
            override fun getShares(): List<SharedFolder> = listOf(share)
            override fun isShareAccessible(share: SharedFolder): Boolean = tempDir.exists()

            override fun listDirectory(shareId: String, relativePath: String): List<ServerFileEntry>? {
                if (shareId != share.id) return null
                val clean = PathSanitizer.sanitizeRelativePath(relativePath) ?: return null
                val dir = if (clean.isEmpty()) tempDir else File(tempDir, clean)
                if (!dir.exists() || !dir.isDirectory) return null
                return dir.listFiles()?.map { f ->
                    val rel = if (clean.isEmpty()) f.name else "$clean/${f.name}"
                    ServerFileEntry(
                        id = rel,
                        shareId = shareId,
                        name = f.name,
                        isDirectory = f.isDirectory,
                        size = if (f.isDirectory) 0L else f.length(),
                        lastModified = f.lastModified(),
                        mimeType = if (f.isDirectory) "inode/directory" else "application/octet-stream",
                        relativePath = rel
                    )
                }.orEmpty()
            }

            override fun aggregateMedia(typeFilter: String): List<ServerFileEntry> = emptyList()

            override fun openSeekableFile(shareId: String, relativePath: String): SeekableFileHandle? {
                if (shareId != share.id) return null
                val clean = PathSanitizer.sanitizeRelativePath(relativePath) ?: return null
                val file = File(tempDir, clean)
                if (!file.exists() || !file.isFile) return null
                val fis = FileInputStream(file)
                val ch = fis.channel
                return object : SeekableFileHandle {
                    override val name: String = file.name
                    override val mimeType: String = "application/octet-stream"
                    override val sizeBytes: Long = file.length()
                    override fun streamRange(start: Long, endInclusive: Long, onChunk: (ByteArray, Int) -> Unit) {
                        ch.position(start)
                        var remaining = endInclusive - start + 1L
                        val raw = ByteArray(1024)
                        val buf = ByteBuffer.wrap(raw)
                        while (remaining > 0L) {
                            buf.clear()
                            buf.limit(remaining.coerceAtMost(raw.size.toLong()).toInt())
                            val read = ch.read(buf)
                            if (read <= 0) break
                            onChunk(raw, read)
                            remaining -= read
                        }
                    }

                    override fun close() {
                        ch.close()
                        fis.close()
                    }
                }
            }
        }

        val stubSubtitles = object : SubtitleProvider {
            override fun listSubtitles(shareId: String, relativePath: String): List<SubtitleTrackInfo> =
                if (shareId == share.id && relativePath == "movie.bin") {
                    listOf(
                        SubtitleTrackInfo(
                            id = "emb:2",
                            label = "English",
                            language = "eng",
                            codec = "SRT",
                            source = "embedded",
                            trackNumber = 2,
                            isDefault = true,
                            cached = false,
                            url = "/api/subtitles/track?shareId=share1&path=movie.bin&track=2"
                        )
                    )
                } else {
                    emptyList()
                }

            override fun extractEmbeddedVtt(shareId: String, relativePath: String, trackNumber: Int): String? =
                if (shareId == share.id && relativePath == "movie.bin" && trackNumber == 2) {
                    "WEBVTT\n\n00:00:01.000 --> 00:00:03.000\nSample cue\n\n"
                } else {
                    null
                }
        }

        val stubTmdb = object : TmdbMetadataProvider {
            private var manual: TmdbMetadataItem? = null
            override fun isConfigured(): Boolean = true
            override fun lookupForFile(shareId: String, relativePath: String): TmdbMetadataItem {
                manual?.let { if (it.fileId == "$shareId:$relativePath") return it }
                return TmdbMetadataItem(
                    fileId = "$shareId:$relativePath",
                    matched = true,
                    tmdbId = 155,
                    mediaType = "movie",
                    title = "The Dark Knight",
                    year = 2008,
                    rating = 8.5,
                    genres = listOf("Action", "Drama"),
                    overview = "Sample overview",
                    posterUrl = "/api/tmdb/artwork?size=w500&path=%2Fposter.jpg",
                    parsedTitle = "The Dark Knight",
                    parsedYear = 2008
                )
            }

            override fun lookupForLocalFile(absolutePath: String): TmdbMetadataItem =
                lookupForFile("local", absolutePath)

            override fun searchCandidates(query: String, year: Int?, mediaType: String): List<TmdbSearchCandidate> =
                listOf(
                    TmdbSearchCandidate(
                        tmdbId = 272,
                        mediaType = "movie",
                        title = "Batman Begins",
                        year = 2005,
                        rating = 7.7,
                        overview = "Origin story",
                        posterUrl = "/api/tmdb/artwork?size=w185&path=%2Fbb.jpg"
                    )
                )

            override fun saveManualMatch(shareId: String, relativePath: String, tmdbId: Int, mediaType: String): TmdbMetadataItem {
                val updated = TmdbMetadataItem(
                    fileId = "$shareId:$relativePath",
                    matched = true,
                    tmdbId = tmdbId,
                    mediaType = mediaType,
                    title = "Batman Begins",
                    year = 2005,
                    rating = 7.7,
                    isManualOverride = true
                )
                manual = updated
                return updated
            }

            override fun saveManualMatchForLocalFile(absolutePath: String, tmdbId: Int, mediaType: String): TmdbMetadataItem =
                saveManualMatch("local", absolutePath, tmdbId, mediaType)

            override fun clearManualMatch(shareId: String, relativePath: String): TmdbMetadataItem {
                manual = null
                return lookupForFile(shareId, relativePath)
            }

            override fun clearManualMatchForLocalFile(absolutePath: String): TmdbMetadataItem =
                clearManualMatch("local", absolutePath)

            override fun openArtworkBytes(size: String, path: String): Pair<String, ByteArray>? =
                if (path == "/poster.jpg") "image/jpeg" to byteArrayOf(1, 2, 3, 4) else null

            override fun openArtworkFromLocalUrl(localArtworkUrl: String): ByteArray? =
                if (localArtworkUrl.contains("poster.jpg")) byteArrayOf(1, 2, 3, 4) else null

            override fun clearCache() {
                manual = null
            }
        }

        server = Http206FileServer(
            dataSource = dataSource,
            serverNameProvider = { "TestServer" },
            webClientHtmlProvider = { "<html><title>Nemo</title></html>" },
            deviceNameProvider = { "Pixel Test Device" },
            subtitleProvider = stubSubtitles,
            tmdbProvider = stubTmdb
        )
        server.start(0)
    }

    @After
    fun tearDown() {
        server.stop()
        tempDir.deleteRecursively()
    }

    @Test
    fun `serves 206 partial content, HEAD headers, directory browse, and blocks traversal`() {
        val baseUrl = "http://127.0.0.1:${server.actualPort}"

        // 1. /api/status & GET / web interface & /api/shares/{id}/browse DTO fields
        val rootConn = (URL("$baseUrl/").openConnection() as HttpURLConnection)
        assertEquals(200, rootConn.responseCode)
        assertTrue(rootConn.inputStream.bufferedReader().readText().contains("<title>Nemo</title>"))
        rootConn.disconnect()

        val browseConn = (URL("$baseUrl/api/shares/share1/browse").openConnection() as HttpURLConnection)
        assertEquals(200, browseConn.responseCode)
        val browseJson = browseConn.inputStream.bufferedReader().readText()
        assertTrue(browseJson.contains("\"fileId\":\"share1:"))
        assertTrue(browseJson.contains("\"shareName\""))
        browseConn.disconnect()

        val statusConn = (URL("$baseUrl/api/status").openConnection() as HttpURLConnection)
        assertEquals(200, statusConn.responseCode)
        val statusJson = statusConn.inputStream.bufferedReader().readText()
        assertTrue(statusJson.contains("\"mode\":\"SERVER\""))
        assertTrue(statusJson.contains("\"sharesCount\":1"))
        assertTrue(statusJson.contains("\"deviceName\":\"Pixel Test Device\""))
        assertTrue(statusJson.contains("\"tmdbConfigured\":true"))
        statusConn.disconnect()

        // 2. Partial Range 206 on movie.bin (bytes 10..19 -> KLMNOPQRST)
        val rangeConn = (URL("$baseUrl/api/stream?shareId=share1&path=movie.bin").openConnection() as HttpURLConnection).apply {
            setRequestProperty("Range", "bytes=10-19")
        }
        assertEquals(206, rangeConn.responseCode)
        assertEquals("bytes", rangeConn.getHeaderField("Accept-Ranges"))
        assertEquals("bytes 10-19/36", rangeConn.getHeaderField("Content-Range"))
        assertEquals("KLMNOPQRST", rangeConn.inputStream.bufferedReader().readText())
        rangeConn.disconnect()

        // 3. HEAD request returns 206 with Content-Length & Content-Range and empty body
        val headConn = (URL("$baseUrl/api/stream?shareId=share1&path=movie.bin").openConnection() as HttpURLConnection).apply {
            requestMethod = "HEAD"
            setRequestProperty("Range", "bytes=0-4")
        }
        assertEquals(206, headConn.responseCode)
        assertEquals("bytes 0-4/36", headConn.getHeaderField("Content-Range"))
        assertEquals("5", headConn.getHeaderField("Content-Length"))
        assertEquals(0, headConn.inputStream.readBytes().size)
        headConn.disconnect()

        // 4. Out-of-bounds Range returns 416
        val badRangeConn = (URL("$baseUrl/api/stream?shareId=share1&path=movie.bin").openConnection() as HttpURLConnection).apply {
            setRequestProperty("Range", "bytes=9999-10000")
        }
        assertEquals(416, badRangeConn.responseCode)
        badRangeConn.disconnect()

        // 5. Path traversal returns 400
        val traversalConn = (URL("$baseUrl/api/shares/share1/browse?path=../secret").openConnection() as HttpURLConnection)
        assertEquals(400, traversalConn.responseCode)
        traversalConn.disconnect()

        // 6. Nested file download with attachment disposition
        val dlConn = (URL("$baseUrl/api/shares/share1/files/docs%2Fnotes.txt/download").openConnection() as HttpURLConnection)
        assertEquals(200, dlConn.responseCode)
        assertTrue(dlConn.getHeaderField("Content-Disposition").contains("attachment"))
        assertEquals("Hello Orbit HTTP 206!", dlConn.inputStream.bufferedReader().readText())
        dlConn.disconnect()

        // 7. Embedded subtitles listing and WebVTT track extraction endpoints
        val subListConn = (URL("$baseUrl/api/subtitles?shareId=share1&path=movie.bin").openConnection() as HttpURLConnection)
        assertEquals(200, subListConn.responseCode)
        val subListJson = subListConn.inputStream.bufferedReader().readText()
        assertTrue(subListJson.contains("\"trackNumber\":2"))
        assertTrue(subListJson.contains("\"source\":\"embedded\""))
        subListConn.disconnect()

        val subTrackConn = (URL("$baseUrl/api/subtitles/track?shareId=share1&path=movie.bin&track=2").openConnection() as HttpURLConnection)
        assertEquals(200, subTrackConn.responseCode)
        assertTrue(subTrackConn.contentType.contains("text/vtt"))
        val vttBody = subTrackConn.inputStream.bufferedReader().readText()
        assertTrue(vttBody.startsWith("WEBVTT"))
        assertTrue(vttBody.contains("Sample cue"))
        subTrackConn.disconnect()

        // 8. TMDB lookup, search, manual override, artwork cache, and validation
        val tmdbLookupConn = (URL("$baseUrl/api/tmdb/lookup?shareId=share1&path=movie.bin").openConnection() as HttpURLConnection)
        assertEquals(200, tmdbLookupConn.responseCode)
        assertTrue(tmdbLookupConn.inputStream.bufferedReader().readText().contains("\"title\":\"The Dark Knight\""))
        tmdbLookupConn.disconnect()

        val tmdbSearchConn = (URL("$baseUrl/api/tmdb/search?q=Batman").openConnection() as HttpURLConnection)
        assertEquals(200, tmdbSearchConn.responseCode)
        assertTrue(tmdbSearchConn.inputStream.bufferedReader().readText().contains("\"title\":\"Batman Begins\""))
        tmdbSearchConn.disconnect()

        val overrideConn = (URL("$baseUrl/api/tmdb/override?shareId=share1&path=movie.bin&tmdbId=272&type=movie").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = false
        }
        assertEquals(200, overrideConn.responseCode)
        assertTrue(overrideConn.inputStream.bufferedReader().readText().contains("\"isManualOverride\":true"))
        overrideConn.disconnect()

        val artConn = (URL("$baseUrl/api/tmdb/artwork?size=w500&path=%2Fposter.jpg").openConnection() as HttpURLConnection)
        assertEquals(200, artConn.responseCode)
        assertEquals(4, artConn.inputStream.readBytes().size)
        artConn.disconnect()

        val badArtConn = (URL("$baseUrl/api/tmdb/artwork?size=original&path=../evil.jpg").openConnection() as HttpURLConnection)
        assertEquals(400, badArtConn.responseCode)
        badArtConn.disconnect()
    }

    @Test
    fun `survives abrupt client socket disconnect mid-stream without crashing`() {
        val baseUrl = "http://127.0.0.1:${server.actualPort}"

        // Abruptly abort a 512KB stream after reading only a small chunk (simulates video seek / browser cancel)
        val abortedConn = (URL("$baseUrl/api/stream?shareId=share1&path=large.bin").openConnection() as HttpURLConnection)
        assertEquals(200, abortedConn.responseCode)
        val stream = abortedConn.inputStream
        val tiny = ByteArray(16)
        assertEquals(16, stream.read(tiny))
        stream.close()
        abortedConn.disconnect()

        // Server must remain alive and serve subsequent 206 range requests cleanly
        val followUp = (URL("$baseUrl/api/stream?shareId=share1&path=movie.bin").openConnection() as HttpURLConnection).apply {
            setRequestProperty("Range", "bytes=0-4")
        }
        assertEquals(206, followUp.responseCode)
        assertEquals("ABCDE", followUp.inputStream.bufferedReader().readText())
        followUp.disconnect()
    }
}
