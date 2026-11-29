package com.orbitfiles.app.data.server

import com.orbitfiles.app.domain.model.RemoteAudioTrack
import com.orbitfiles.app.domain.model.RemoteFileEntry
import com.orbitfiles.app.domain.model.RemoteServerStatus
import com.orbitfiles.app.domain.model.RemoteShare
import com.orbitfiles.app.domain.model.RemoteVideoItem
import com.orbitfiles.app.domain.model.ServerMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

class RemoteServerClient {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Serializable
    private data class RemoteStatusWireDto(
        val serverMode: String = "FILE_SERVER",
        val serverName: String = "",
        val deviceName: String = "",
        val tmdbConfigured: Boolean = false,
        val sharesCount: Int = 0
    )

    @Serializable
    private data class RemoteShareWireDto(
        val id: String,
        val name: String,
        val isAccessible: Boolean = true
    )

    @Serializable
    private data class RemoteFileEntryWireDto(
        val id: String,
        val name: String,
        val isDirectory: Boolean,
        val size: Long = 0L,
        val lastModified: Long = 0L,
        val mimeType: String = "application/octet-stream",
        val relativePath: String = "",
        val streamUrl: String = "",
        val downloadUrl: String = ""
    )

    suspend fun fetchStatus(baseUrl: String): Result<RemoteServerStatus> = withContext(Dispatchers.IO) {
        runCatching {
            val body = httpGet("$baseUrl/api/status")
            val dto = json.decodeFromString<RemoteStatusWireDto>(body)
            val parsedMode = runCatching { ServerMode.valueOf(dto.serverMode) }
                .getOrDefault(ServerMode.FILE_SERVER)
            RemoteServerStatus(
                serverMode = parsedMode,
                serverName = dto.serverName,
                deviceName = dto.deviceName,
                tmdbConfigured = dto.tmdbConfigured,
                sharesCount = dto.sharesCount
            )
        }
    }

    suspend fun fetchShares(baseUrl: String): Result<List<RemoteShare>> = withContext(Dispatchers.IO) {
        runCatching {
            val body = httpGet("$baseUrl/api/shares")
            json.decodeFromString<List<RemoteShareWireDto>>(body).map { dto ->
                RemoteShare(
                    id = dto.id,
                    name = dto.name,
                    isAccessible = dto.isAccessible
                )
            }
        }
    }

    suspend fun browseDirectory(
        baseUrl: String,
        shareId: String,
        relativePath: String
    ): Result<List<RemoteFileEntry>> = withContext(Dispatchers.IO) {
        runCatching {
            val encodedShare = encodeSegment(shareId)
            val encodedPath = encodeSegment(relativePath)
            val body = httpGet("$baseUrl/api/shares/$encodedShare/browse?path=$encodedPath")
            json.decodeFromString<List<RemoteFileEntryWireDto>>(body).map { dto ->
                RemoteFileEntry(
                    id = dto.id,
                    name = dto.name,
                    isDirectory = dto.isDirectory,
                    size = dto.size,
                    lastModified = dto.lastModified,
                    mimeType = dto.mimeType,
                    relativePath = dto.relativePath,
                    streamUrl = dto.streamUrl,
                    downloadUrl = dto.downloadUrl
                )
            }
        }
    }

    suspend fun fetchVideoLibrary(baseUrl: String): Result<List<RemoteVideoItem>> = withContext(Dispatchers.IO) {
        runCatching {
            val body = httpGet("$baseUrl/api/video/library")
            json.decodeFromString<List<RemoteVideoItem>>(body)
        }
    }

    suspend fun fetchAudioLibrary(baseUrl: String): Result<List<RemoteAudioTrack>> = withContext(Dispatchers.IO) {
        runCatching {
            val body = httpGet("$baseUrl/api/audio/library")
            json.decodeFromString<List<RemoteAudioTrack>>(body)
        }
    }

    suspend fun fetchTmdbLookup(
        baseUrl: String,
        shareId: String,
        relativePath: String
    ): Result<TmdbMetadataItem> = withContext(Dispatchers.IO) {
        runCatching {
            val url = "$baseUrl/api/tmdb/lookup?shareId=${encodeSegment(shareId)}&path=${encodeSegment(relativePath)}"
            json.decodeFromString<TmdbMetadataItem>(httpGet(url))
        }
    }

    suspend fun fetchProfiles(baseUrl: String): Result<ProfilesResponseDto> = withContext(Dispatchers.IO) {
        runCatching {
            val body = httpGet("$baseUrl/api/profiles")
            json.decodeFromString<ProfilesResponseDto>(body)
        }
    }

    suspend fun updateProfileState(
        baseUrl: String,
        request: UpdateProfileStateRequestDto
    ): Result<ServerProfile> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = json.encodeToString(request)
            val body = httpPostJson("$baseUrl/api/profiles/state", payload)
            json.decodeFromString<ServerProfile>(body)
        }
    }

    suspend fun fetchLyrics(
        baseUrl: String,
        shareId: String,
        relativePath: String
    ): Result<String?> = withContext(Dispatchers.IO) {
        runCatching {
            val urlString = "$baseUrl/api/audio/lyrics?shareId=${encodeSegment(shareId)}&path=${encodeSegment(relativePath)}"
            val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 5000
                readTimeout = 8000
            }
            try {
                val code = conn.responseCode
                if (code == 404) return@runCatching null
                if (code !in 200..299) error("HTTP $code from server")
                conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            } finally {
                conn.disconnect()
            }
        }
    }

    suspend fun fetchSubtitles(
        baseUrl: String,
        shareId: String,
        relativePath: String
    ): Result<List<SubtitleTrackInfo>> = withContext(Dispatchers.IO) {
        runCatching {
            val url = "$baseUrl/api/subtitles?shareId=${encodeSegment(shareId)}&path=${encodeSegment(relativePath)}"
            json.decodeFromString<List<SubtitleTrackInfo>>(httpGet(url))
        }
    }

    suspend fun fetchSubtitleText(fullUrl: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching { httpGet(fullUrl) }
    }

    suspend fun fetchImageBytes(fullUrl: String): ByteArray? = withContext(Dispatchers.IO) {
        runCatching {
            val conn = (URL(fullUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 4000
                readTimeout = 8000
            }
            try {
                if (conn.responseCode !in 200..299) return@runCatching null
                conn.inputStream.use { it.readBytes() }
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }

    private fun encodeSegment(value: String): String =
        URLEncoder.encode(value, "UTF-8").replace("+", "%20")

    private fun httpGet(urlString: String): String {
        val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 5000
            readTimeout = 8000
        }
        return try {
            val code = conn.responseCode
            if (code !in 200..299) {
                error("HTTP $code from server")
            }
            conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    private fun httpPostJson(urlString: String, jsonBody: String): String {
        val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 5000
            readTimeout = 8000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            outputStream.use { it.write(jsonBody.toByteArray(Charsets.UTF_8)) }
        }
        return try {
            val code = conn.responseCode
            if (code !in 200..299) {
                error("HTTP $code from server")
            }
            conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }
}
