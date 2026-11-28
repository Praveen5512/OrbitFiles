package com.orbitfiles.app.server

import com.orbitfiles.app.data.server.CreateProfileRequestDto
import com.orbitfiles.app.data.server.CreateProfileResult
import com.orbitfiles.app.data.server.FileServerProfileStore
import com.orbitfiles.app.data.server.FileShareDataSource
import com.orbitfiles.app.data.server.Http206FileServer
import com.orbitfiles.app.data.server.MusicPlaylistEntry
import com.orbitfiles.app.data.server.SeekableFileHandle
import com.orbitfiles.app.data.server.ServerFileEntry
import com.orbitfiles.app.data.server.UpdateProfileStateRequestDto
import com.orbitfiles.app.data.server.VideoProgressEntry
import com.orbitfiles.app.domain.model.ServerMode
import com.orbitfiles.app.domain.model.SharedFolder
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.nio.file.Files

class ServerProfileAndModeTest {

    private lateinit var tempDir: File

    @Before
    fun setUp() {
        tempDir = Files.createTempDirectory("orbit_profile_mode_test").toFile()
    }

    @After
    fun tearDown() {
        tempDir.deleteRecursively()
    }

    @Test
    fun profileStoreAlwaysSeedsGuestEnforcesMaxLimitAndPersistsState() {
        val storeFile = File(tempDir, "profiles.json")
        var maxProfiles = 2
        val store = FileServerProfileStore(storeFile) { maxProfiles }

        val initial = store.listProfiles()
        assertEquals(2, initial.maxProfiles)
        assertEquals(1, initial.profiles.size)
        assertEquals("guest", initial.profiles[0].id)
        assertTrue(initial.profiles[0].isGuest)

        // Default Guest cannot be deleted
        assertFalse(store.deleteProfile("guest"))

        // Second profile succeeds (2/2)
        val createdRes = store.createProfile(CreateProfileRequestDto(name = "Praveen", color = "#0284c7", emoji = "🎬"))
        assertTrue(createdRes is CreateProfileResult.Created)
        val created = (createdRes as CreateProfileResult.Created).profile

        // Third profile blocked by max limit (2)
        val blocked = store.createProfile(CreateProfileRequestDto(name = "Kids"))
        assertTrue(blocked is CreateProfileResult.LimitReached)

        // Persist video progress & music state
        val updated = store.updateProfileState(
            UpdateProfileStateRequestDto(
                profileId = created.id,
                upsertVideoProgress = VideoProgressEntry(
                    fileId = "s1:movie.mkv",
                    itemId = "mov-1",
                    shareId = "s1",
                    relativePath = "movie.mkv",
                    title = "Dune",
                    positionSec = 142.5,
                    durationSec = 3000.0
                ),
                videoMyList = listOf("mov-1"),
                musicLikes = listOf("trk-1"),
                musicPlaylists = listOf(MusicPlaylistEntry(id = "pl-1", name = "Chill", trackIds = listOf("trk-1"))),
                musicEqPreset = "Bass Boost",
                musicEqBands = listOf(6, 4, 0, 1, 2),
                musicLastTrackId = "trk-1",
                musicLastPosSec = 55.0
            )
        )
        assertNotNull(updated)

        // Reload from disk with higher cap and verify persistence
        maxProfiles = 4
        val reloaded = FileServerProfileStore(storeFile) { maxProfiles }
        val profiles = reloaded.listProfiles().profiles
        assertEquals(2, profiles.size)
        val loadedUser = profiles.first { it.id == created.id }
        assertEquals(142.5, loadedUser.videoProgress["s1:movie.mkv"]?.positionSec ?: 0.0, 0.01)
        assertEquals(listOf("mov-1"), loadedUser.videoMyList)
        assertEquals(listOf("trk-1"), loadedUser.musicLikes)
        assertEquals("Bass Boost", loadedUser.musicEqPreset)
        assertEquals("Chill", loadedUser.musicPlaylists.firstOrNull()?.name)

        // Deleting non-guest profile removes it
        assertTrue(reloaded.deleteProfile(created.id))
        assertEquals(1, reloaded.listProfiles().profiles.size)
    }

    @Test
    fun httpServerRoutesDynamicHtmlByModeServesProfilesApiAndVideoLibrary() {
        var currentMode = ServerMode.FILE_SERVER
        val profileStore = FileServerProfileStore(File(tempDir, "http_profiles.json")) { 2 }
        val dataSource = object : FileShareDataSource {
            override fun getShares(): List<SharedFolder> = listOf(
                SharedFolder(id = "sh1", name = "Cinema", uriString = "file:///Cinema", displayPath = "/Cinema")
            )
            override fun isShareAccessible(share: SharedFolder): Boolean = true
            override fun listDirectory(shareId: String, relativePath: String): List<ServerFileEntry>? = emptyList()
            override fun aggregateMedia(typeFilter: String): List<ServerFileEntry> {
                if (typeFilter != "video") return emptyList()
                return listOf(
                    ServerFileEntry(
                        id = "Orbital.Protocol.S01E02.1080p.HEVC.mkv",
                        shareId = "sh1",
                        shareName = "Cinema",
                        name = "Orbital.Protocol.S01E02.1080p.HEVC.mkv",
                        isDirectory = false,
                        size = 1024L * 1024L * 800L,
                        lastModified = 1000L,
                        mimeType = "video/x-matroska",
                        relativePath = "Series/Orbital.Protocol.S01E02.1080p.HEVC.mkv"
                    )
                )
            }
            override fun openSeekableFile(shareId: String, relativePath: String): SeekableFileHandle? = null
        }

        val server = Http206FileServer(
            dataSource = dataSource,
            serverNameProvider = { "TestOrbit" },
            webClientHtmlProvider = {
                when (currentMode) {
                    ServerMode.FILE_SERVER -> "<html>FILE_PORTAL</html>"
                    ServerMode.VIDEO_SERVER -> "<html>VIDEO_PORTAL</html>"
                    ServerMode.MUSIC_SERVER -> "<html>MUSIC_PORTAL</html>"
                }
            },
            serverModeProvider = { currentMode.name },
            profileProvider = profileStore
        )

        server.start(0)
        try {
            val base = "http://127.0.0.1:${server.actualPort}"

            assertEquals("<html>FILE_PORTAL</html>", getText("$base/").second)
            currentMode = ServerMode.VIDEO_SERVER
            assertEquals("<html>VIDEO_PORTAL</html>", getText("$base/").second)
            currentMode = ServerMode.MUSIC_SERVER
            assertEquals("<html>MUSIC_PORTAL</html>", getText("$base/").second)

            val (statusCode, statusJson) = getText("$base/api/status")
            assertEquals(200, statusCode)
            assertTrue(statusJson.contains("\"serverMode\":\"MUSIC_SERVER\""))

            val (postCode, postBody) = requestWithBody(
                url = "$base/api/profiles",
                method = "POST",
                body = """{"name":"Living Room","color":"#d97706","emoji":"🛋️"}"""
            )
            assertEquals(201, postCode)
            assertTrue(postBody.contains("Living Room"))

            val (limitCode, _) = requestWithBody(
                url = "$base/api/profiles",
                method = "POST",
                body = """{"name":"Third User"}"""
            )
            assertEquals(409, limitCode)

            val (guestDelCode, _) = requestWithBody(
                url = "$base/api/profiles?id=guest",
                method = "DELETE",
                body = null
            )
            assertEquals(400, guestDelCode)

            val (vidCode, vidJson) = getText("$base/api/video/library")
            assertEquals(200, vidCode)
            assertTrue(vidJson.contains("\"isTv\":true"))
            assertTrue(vidJson.contains("\"season\":1"))
            assertTrue(vidJson.contains("\"episode\":2"))
            assertTrue(vidJson.contains("\"resolution\":\"1080p\""))
            assertTrue(vidJson.contains("\"codec\":\"HEVC\""))
        } finally {
            server.stop()
        }
    }

    private fun getText(url: String): Pair<Int, String> {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 5000
            readTimeout = 5000
        }
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
        return code to text
    }

    private fun requestWithBody(url: String, method: String, body: String?): Pair<Int, String> {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 5000
            readTimeout = 5000
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
        }
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
        return code to text
    }
}
