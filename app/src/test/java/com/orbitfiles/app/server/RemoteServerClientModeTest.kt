package com.orbitfiles.app.server

import com.orbitfiles.app.data.server.AudioMetadataProvider
import com.orbitfiles.app.data.server.AudioTrackMetaDto
import com.orbitfiles.app.data.server.FileServerProfileStore
import com.orbitfiles.app.data.server.FileShareDataSource
import com.orbitfiles.app.data.server.Http206FileServer
import com.orbitfiles.app.data.server.RemoteServerClient
import com.orbitfiles.app.data.server.SeekableFileHandle
import com.orbitfiles.app.data.server.ServerFileEntry
import com.orbitfiles.app.data.server.SubtitleProvider
import com.orbitfiles.app.data.server.SubtitleTrackInfo
import com.orbitfiles.app.data.server.UpdateProfileStateRequestDto
import com.orbitfiles.app.data.server.VideoProgressEntry
import com.orbitfiles.app.domain.model.ServerMode
import com.orbitfiles.app.domain.model.SharedFolder
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

class RemoteServerClientModeTest {

    private lateinit var tempDir: File

    @Before
    fun setUp() {
        tempDir = Files.createTempDirectory("orbit_remote_client_mode_test").toFile()
    }

    @After
    fun tearDown() {
        tempDir.deleteRecursively()
    }

    @Test
    fun clientDetectsServerModeAndFetchesVideoAudioProfilesAndLyrics() = runBlocking {
        var mode = ServerMode.FILE_SERVER
        val profileStore = FileServerProfileStore(File(tempDir, "profiles.json")) { 4 }

        val dataSource = object : FileShareDataSource {
            override fun getShares(): List<SharedFolder> = listOf(
                SharedFolder(id = "sh1", name = "Media", uriString = "file:///Media", displayPath = "/Media")
            )

            override fun isShareAccessible(share: SharedFolder): Boolean = true
            override fun listDirectory(shareId: String, relativePath: String): List<ServerFileEntry>? = emptyList()
            override fun aggregateMedia(typeFilter: String): List<ServerFileEntry> {
                if (typeFilter != "video") return emptyList()
                return listOf(
                    ServerFileEntry(
                        id = "Dune.1984.1080p.HEVC.mkv",
                        shareId = "sh1",
                        shareName = "Media",
                        name = "Dune.1984.1080p.HEVC.mkv",
                        isDirectory = false,
                        size = 1_500_000_000L,
                        lastModified = 1000L,
                        mimeType = "video/x-matroska",
                        relativePath = "Movies/Dune.1984.1080p.HEVC.mkv"
                    )
                )
            }

            override fun openSeekableFile(shareId: String, relativePath: String): SeekableFileHandle? = null
        }

        val audioProvider = object : AudioMetadataProvider {
            override fun listAudioLibrary(): List<AudioTrackMetaDto> = listOf(
                AudioTrackMetaDto(
                    fileId = "sh1:song.flac",
                    shareId = "sh1",
                    shareName = "Media",
                    relativePath = "Music/song.flac",
                    folderPath = "/Media/Music",
                    name = "song.flac",
                    title = "Midnight Echo",
                    artist = "Kaelen Voss",
                    album = "Orbit Sessions",
                    durationMs = 210_000L,
                    bitrate = "960k",
                    codec = "FLAC Lossless",
                    size = 24_000_000L,
                    streamUrl = "/api/shares/sh1/files/song.flac/stream",
                    downloadUrl = "/api/shares/sh1/files/song.flac/download",
                    hasLyrics = true
                )
            )

            override fun openArtworkBytes(artKey: String): Pair<String, ByteArray>? = null

            override fun readSidecarLyrics(shareId: String, relativePath: String): String? =
                if (relativePath == "Music/song.flac") "[00:12.00]Lost inside the midnight echo" else null
        }

        val subtitleProvider = object : SubtitleProvider {
            override fun listSubtitles(shareId: String, relativePath: String): List<SubtitleTrackInfo> = listOf(
                SubtitleTrackInfo(
                    id = "emb:0:2",
                    label = "English",
                    language = "eng",
                    codec = "WEBVTT",
                    source = "embedded",
                    trackNumber = 2,
                    isDefault = true,
                    cached = true,
                    url = "/api/subtitles/track?shareId=sh1&path=Movies%2FDune.1984.1080p.HEVC.mkv&track=2"
                )
            )

            override fun extractEmbeddedVtt(shareId: String, relativePath: String, trackNumber: Int): String? =
                if (trackNumber == 2) "WEBVTT\n\n00:00:01.000 --> 00:00:04.000\nHe who controls the spice" else null
        }

        val server = Http206FileServer(
            dataSource = dataSource,
            serverNameProvider = { "LivingRoomHost" },
            subtitleProvider = subtitleProvider,
            serverModeProvider = { mode.name },
            profileProvider = profileStore,
            audioMetadataProvider = audioProvider
        )
        server.start(0)
        try {
            val base = "http://127.0.0.1:${server.actualPort}"
            val client = RemoteServerClient()

            assertEquals(ServerMode.FILE_SERVER, client.fetchStatus(base).getOrThrow().serverMode)

            mode = ServerMode.VIDEO_SERVER
            val vidStatus = client.fetchStatus(base).getOrThrow()
            assertEquals(ServerMode.VIDEO_SERVER, vidStatus.serverMode)

            val videos = client.fetchVideoLibrary(base).getOrThrow()
            assertEquals(1, videos.size)
            assertEquals("Dune", videos[0].parsedTitle)
            assertEquals("1080p", videos[0].resolution)
            assertEquals("HEVC", videos[0].codec)

            val subs = client.fetchSubtitles(base, "sh1", videos[0].relativePath).getOrThrow()
            assertEquals(1, subs.size)
            assertEquals("English", subs[0].label)
            val vttText = client.fetchSubtitleText("$base${subs[0].url}").getOrThrow()
            assertTrue(vttText.contains("He who controls the spice"))

            mode = ServerMode.MUSIC_SERVER
            val musStatus = client.fetchStatus(base).getOrThrow()
            assertEquals(ServerMode.MUSIC_SERVER, musStatus.serverMode)

            val tracks = client.fetchAudioLibrary(base).getOrThrow()
            assertEquals(1, tracks.size)
            assertEquals("Midnight Echo", tracks[0].title)
            assertTrue(tracks[0].hasLyrics)

            val lyrics = client.fetchLyrics(base, "sh1", "Music/song.flac").getOrThrow()
            assertEquals("[00:12.00]Lost inside the midnight echo", lyrics)
            assertNull(client.fetchLyrics(base, "sh1", "Music/missing.mp3").getOrThrow())

            val profRes = client.fetchProfiles(base).getOrThrow()
            assertEquals("guest", profRes.profiles.first().id)

            val updated = client.updateProfileState(
                base,
                UpdateProfileStateRequestDto(
                    profileId = "guest",
                    upsertVideoProgress = VideoProgressEntry(
                        fileId = videos[0].fileId,
                        title = "Dune",
                        positionSec = 95.0,
                        durationSec = 7200.0
                    ),
                    musicLikes = listOf(tracks[0].fileId)
                )
            ).getOrThrow()
            assertEquals(95.0, updated.videoProgress[videos[0].fileId]?.positionSec ?: 0.0, 0.01)
            assertEquals(listOf(tracks[0].fileId), updated.musicLikes)
        } finally {
            server.stop()
        }
    }
}
