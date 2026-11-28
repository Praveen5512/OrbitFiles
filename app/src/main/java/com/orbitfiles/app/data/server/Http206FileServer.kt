package com.orbitfiles.app.data.server

import com.orbitfiles.app.domain.engine.ByteRangeResult
import com.orbitfiles.app.domain.engine.HttpRangeParser
import com.orbitfiles.app.domain.engine.MediaFilenameParser
import com.orbitfiles.app.domain.engine.PathSanitizer
import com.orbitfiles.app.domain.model.NetworkAddressInfo
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Embedded HTTP/1.1 RFC 7233 (`206 Partial Content`) local file & media streaming server.
 */
class Http206FileServer(
    private val dataSource: FileShareDataSource,
    private val serverNameProvider: () -> String,
    private val addressesProvider: (Int) -> List<NetworkAddressInfo> = { port ->
        NetworkAddressProvider.getNetworkAddresses(port)
    },
    private val webClientHtmlProvider: () -> String = { FALLBACK_WEB_CLIENT_HTML },
    private val deviceNameProvider: () -> String = { serverNameProvider() },
    private val subtitleProvider: SubtitleProvider? = null,
    private val tmdbProvider: TmdbMetadataProvider? = null,
    private val serverModeProvider: () -> String = { "FILE_SERVER" },
    private val profileProvider: ServerProfileProvider? = null,
    private val audioMetadataProvider: AudioMetadataProvider? = null
) {

    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null
    private var scope: CoroutineScope? = null
    private val running = AtomicBoolean(false)

    val actualPort: Int
        get() = serverSocket?.localPort ?: -1

    val isRunning: Boolean
        get() = running.get()

    fun start(port: Int) {
        if (running.get()) return
        val socket = ServerSocket().apply {
            reuseAddress = true
            bind(InetSocketAddress("0.0.0.0", port))
        }
        serverSocket = socket
        val exceptionHandler = CoroutineExceptionHandler { _, _ -> }
        val serverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO + exceptionHandler)
        scope = serverScope
        running.set(true)

        acceptJob = serverScope.launch {
            while (isActive && running.get()) {
                val client = runCatching { socket.accept() }.getOrNull() ?: break
                serverScope.launch {
                    handleClient(client)
                }
            }
        }
    }

    fun stop() {
        running.set(false)
        runCatching { serverSocket?.close() }
        serverSocket = null
        acceptJob?.cancel()
        acceptJob = null
        scope?.cancel()
        scope = null
    }

    private fun handleClient(socket: Socket) {
        try {
            socket.use { sock ->
                sock.soTimeout = 30_000
                val input = BufferedInputStream(sock.getInputStream())
                val output = BufferedOutputStream(sock.getOutputStream())

                val requestLine = readLine(input) ?: return
                val parts = requestLine.split(' ')
                if (parts.size < 2) {
                    writeTextResponse(output, 400, "Bad Request", "text/plain; charset=UTF-8", "Bad Request", headOnly = false)
                    runCatching { output.flush() }
                    return
                }

                val method = parts[0].uppercase()
                val rawTarget = parts[1]
                val headers = mutableMapOf<String, String>()
                while (true) {
                    val line = readLine(input) ?: break
                    if (line.isEmpty()) break
                    val colon = line.indexOf(':')
                    if (colon > 0) {
                        val key = line.substring(0, colon).trim().lowercase()
                        val value = line.substring(colon + 1).trim()
                        headers[key] = value
                    }
                }

                if (method == "OPTIONS") {
                    writeEmptyResponse(output, 204, "No Content")
                    runCatching { output.flush() }
                    return
                }
                val qIdx = rawTarget.indexOf('?')
                val path = if (qIdx >= 0) rawTarget.substring(0, qIdx) else rawTarget
                val queryParams = if (qIdx >= 0) parseQuery(rawTarget.substring(qIdx + 1)) else emptyMap()
                val isAllowedPost = method == "POST" && path in setOf(
                    "/api/tmdb/override",
                    "/api/tmdb/clear",
                    "/api/profiles",
                    "/api/profiles/state"
                )
                val isAllowedDelete = method == "DELETE" && path == "/api/profiles"
                if (method != "GET" && method != "HEAD" && !isAllowedPost && !isAllowedDelete) {
                    writeTextResponse(output, 405, "Method Not Allowed", "text/plain; charset=UTF-8", "Method Not Allowed", headOnly = false)
                    runCatching { output.flush() }
                    return
                }

                val contentLength = headers["content-length"]?.toIntOrNull()?.coerceAtLeast(0) ?: 0
                val requestBody = if (isAllowedPost && contentLength in 1..MAX_JSON_BODY_BYTES) {
                    readFixedBody(input, contentLength)
                } else {
                    ""
                }

                val headOnly = method == "HEAD"
                val rangeHeader = headers["range"]

                routeRequest(method, path, queryParams, rangeHeader, requestBody, headOnly, output)
                runCatching { output.flush() }
            }
        } catch (_: IOException) {
            // Normal client disconnect / broken pipe during range seek or aborted download
        } catch (_: Throwable) {
            // Prevent any unexpected per-request failure from crashing the server process
        }
    }

    private fun routeRequest(
        method: String,
        path: String,
        query: Map<String, String>,
        rangeHeader: String?,
        requestBody: String,
        headOnly: Boolean,
        output: OutputStream
    ) {
        when {
            path == "/" -> {
                writeTextResponse(output, 200, "OK", "text/html; charset=UTF-8", webClientHtmlProvider(), headOnly)
            }

            path == "/sample.txt" -> {
                val payload = SAMPLE_TEXT.toByteArray(Charsets.UTF_8)
                serveByteArrayWithRange(output, payload, "text/plain; charset=UTF-8", "sample.txt", attachment = false, rangeHeader = rangeHeader, headOnly = headOnly)
            }

            path == "/api/status" -> {
                val port = actualPort
                val addrs = addressesProvider(port).map { a ->
                    StatusAddressDto(
                        `interface` = a.interfaceName,
                        displayName = a.displayName,
                        ip = a.ip,
                        url = a.url,
                        type = a.type
                    )
                }
                val body = json.encodeToString(
                    ServerStatusDto(
                        status = "running",
                        mode = "SERVER",
                        serverMode = serverModeProvider(),
                        serverName = serverNameProvider(),
                        deviceName = deviceNameProvider(),
                        streaming = false,
                        port = port,
                        bindAddress = "0.0.0.0",
                        timestamp = System.currentTimeMillis(),
                        addresses = addrs,
                        sharesCount = dataSource.getShares().size,
                        tmdbConfigured = tmdbProvider?.isConfigured() == true
                    )
                )
                writeTextResponse(output, 200, "OK", "application/json; charset=UTF-8", body, headOnly)
            }

            path == "/api/shares" -> {
                val list = dataSource.getShares().map { share ->
                    ShareDto(
                        id = share.id,
                        name = share.name,
                        uri = share.uriString,
                        isAccessible = dataSource.isShareAccessible(share),
                        createdAt = share.createdAt
                    )
                }
                writeTextResponse(output, 200, "OK", "application/json; charset=UTF-8", json.encodeToString(list), headOnly)
            }

            path.startsWith("/api/shares/") && path.endsWith("/browse") -> {
                val shareId = urlDecode(path.removePrefix("/api/shares/").removeSuffix("/browse").trim('/'))
                val rawRel = query["path"].orEmpty()
                val sanitized = PathSanitizer.sanitizeRelativePath(rawRel)
                if (sanitized == null) {
                    writeTextResponse(output, 400, "Bad Request", "application/json; charset=UTF-8", """{"error":"Invalid path"}""", headOnly)
                    return
                }
                val entries = dataSource.listDirectory(shareId, sanitized)
                if (entries == null) {
                    writeTextResponse(output, 404, "Not Found", "application/json; charset=UTF-8", """{"error":"Folder not found"}""", headOnly)
                    return
                }
                writeTextResponse(output, 200, "OK", "application/json; charset=UTF-8", entriesToJson(entries), headOnly)
            }

            path == "/api/media" -> {
                val shareId = query["shareId"]
                val entries = if (!shareId.isNullOrBlank()) {
                    val sanitized = PathSanitizer.sanitizeRelativePath(query["path"])
                    if (sanitized == null) {
                        writeTextResponse(output, 400, "Bad Request", "application/json; charset=UTF-8", """{"error":"Invalid path"}""", headOnly)
                        return
                    }
                    dataSource.listDirectory(shareId, sanitized).orEmpty()
                } else {
                    dataSource.aggregateMedia(query["type"] ?: "all")
                }
                writeTextResponse(output, 200, "OK", "application/json; charset=UTF-8", entriesToJson(entries), headOnly)
            }

            path == "/api/stream" -> {
                val shareId = query["shareId"].orEmpty()
                val relPath = query["path"].orEmpty()
                serveFileRequest(shareId, relPath, attachment = false, rangeHeader = rangeHeader, headOnly = headOnly, output = output)
            }

            path == "/api/subtitles" -> {
                val shareId = query["shareId"].orEmpty()
                val sanitized = PathSanitizer.sanitizeRelativePath(query["path"].orEmpty())
                if (shareId.isBlank() || sanitized.isNullOrBlank()) {
                    writeTextResponse(output, 400, "Bad Request", "application/json; charset=UTF-8", """{"error":"Invalid path"}""", headOnly)
                    return
                }
                val tracks = subtitleProvider?.listSubtitles(shareId, sanitized).orEmpty()
                writeTextResponse(output, 200, "OK", "application/json; charset=UTF-8", json.encodeToString(tracks), headOnly)
            }

            path == "/api/subtitles/track" -> {
                val shareId = query["shareId"].orEmpty()
                val sanitized = PathSanitizer.sanitizeRelativePath(query["path"].orEmpty())
                val trackNum = query["track"]?.toIntOrNull()
                if (shareId.isBlank() || sanitized.isNullOrBlank() || trackNum == null || trackNum < 0) {
                    writeTextResponse(output, 400, "Bad Request", "application/json; charset=UTF-8", """{"error":"Invalid subtitle parameters"}""", headOnly)
                    return
                }
                val vtt = subtitleProvider?.extractEmbeddedVtt(shareId, sanitized, trackNum)
                if (vtt == null) {
                    writeTextResponse(output, 404, "Not Found", "application/json; charset=UTF-8", """{"error":"Subtitle track not found"}""", headOnly)
                    return
                }
                writeTextResponse(output, 200, "OK", "text/vtt; charset=UTF-8", vtt, headOnly)
            }

            path == "/api/tmdb/lookup" -> {
                val shareId = query["shareId"].orEmpty()
                val sanitized = PathSanitizer.sanitizeRelativePath(query["path"].orEmpty())
                if (shareId.isBlank() || sanitized.isNullOrBlank()) {
                    writeTextResponse(output, 400, "Bad Request", "application/json; charset=UTF-8", """{"error":"Invalid path"}""", headOnly)
                    return
                }
                val result = tmdbProvider?.lookupForFile(shareId, sanitized)
                    ?: TmdbMetadataItem(fileId = "$shareId:$sanitized", matched = false)
                writeTextResponse(output, 200, "OK", "application/json; charset=UTF-8", json.encodeToString(result), headOnly)
            }

            path == "/api/tmdb/search" -> {
                val q = query["q"].orEmpty().trim()
                if (q.isEmpty()) {
                    writeTextResponse(output, 200, "OK", "application/json; charset=UTF-8", "[]", headOnly)
                    return
                }
                val year = query["year"]?.toIntOrNull()
                val type = query["type"].orEmpty().ifBlank { "multi" }
                val candidates = tmdbProvider?.searchCandidates(q, year, type).orEmpty()
                writeTextResponse(output, 200, "OK", "application/json; charset=UTF-8", json.encodeToString(candidates), headOnly)
            }

            path == "/api/tmdb/override" -> {
                if (method != "POST") {
                    writeTextResponse(output, 405, "Method Not Allowed", "application/json; charset=UTF-8", """{"error":"POST required"}""", headOnly)
                    return
                }
                val shareId = query["shareId"].orEmpty()
                val sanitized = PathSanitizer.sanitizeRelativePath(query["path"].orEmpty())
                val tmdbId = query["tmdbId"]?.toIntOrNull()
                val type = query["type"].orEmpty().ifBlank { "movie" }
                if (shareId.isBlank() || sanitized.isNullOrBlank() || tmdbId == null || tmdbId <= 0) {
                    writeTextResponse(output, 400, "Bad Request", "application/json; charset=UTF-8", """{"error":"Invalid override parameters"}""", headOnly)
                    return
                }
                val saved = tmdbProvider?.saveManualMatch(shareId, sanitized, tmdbId, type)
                if (saved == null) {
                    writeTextResponse(output, 404, "Not Found", "application/json; charset=UTF-8", """{"error":"TMDB entry unavailable"}""", headOnly)
                    return
                }
                writeTextResponse(output, 200, "OK", "application/json; charset=UTF-8", json.encodeToString(saved), headOnly)
            }

            path == "/api/tmdb/clear" -> {
                if (method != "POST") {
                    writeTextResponse(output, 405, "Method Not Allowed", "application/json; charset=UTF-8", """{"error":"POST required"}""", headOnly)
                    return
                }
                val shareId = query["shareId"].orEmpty()
                val sanitized = PathSanitizer.sanitizeRelativePath(query["path"].orEmpty())
                if (shareId.isBlank() || sanitized.isNullOrBlank()) {
                    writeTextResponse(output, 400, "Bad Request", "application/json; charset=UTF-8", """{"error":"Invalid path"}""", headOnly)
                    return
                }
                val result = tmdbProvider?.clearManualMatch(shareId, sanitized)
                    ?: TmdbMetadataItem(fileId = "$shareId:$sanitized", matched = false)
                writeTextResponse(output, 200, "OK", "application/json; charset=UTF-8", json.encodeToString(result), headOnly)
            }

            path == "/api/tmdb/artwork" -> {
                val size = query["size"].orEmpty().ifBlank { "w500" }
                val artPath = query["path"].orEmpty()
                if (size !in setOf("w185", "w342", "w500", "w780") ||
                    !artPath.matches(Regex("""^/[A-Za-z0-9_.-]+\.(?:jpg|jpeg|png|webp)$""", RegexOption.IGNORE_CASE))
                ) {
                    writeTextResponse(output, 400, "Bad Request", "application/json; charset=UTF-8", """{"error":"Invalid artwork path"}""", headOnly)
                    return
                }
                val art = tmdbProvider?.openArtworkBytes(size, artPath)
                if (art == null) {
                    writeTextResponse(output, 404, "Not Found", "application/json; charset=UTF-8", """{"error":"Artwork not found"}""", headOnly)
                    return
                }
                val (contentType, bytes) = art
                val headersText = buildString {
                    append("HTTP/1.1 200 OK\r\n")
                    append("Content-Type: $contentType\r\n")
                    append("Content-Length: ${bytes.size}\r\n")
                    append("Cache-Control: public, max-age=86400\r\n")
                    append("Access-Control-Allow-Origin: *\r\n")
                    append("Connection: close\r\n")
                    append("\r\n")
                }
                output.write(headersText.toByteArray(Charsets.US_ASCII))
                if (!headOnly) output.write(bytes)
            }

            path == "/api/profiles" -> {
                val store = profileProvider
                if (store == null) {
                    writeTextResponse(output, 404, "Not Found", "application/json; charset=UTF-8", """{"error":"Profiles not enabled"}""", headOnly)
                    return
                }
                when (method) {
                    "GET", "HEAD" -> {
                        val payload = json.encodeToString(store.listProfiles())
                        writeTextResponse(output, 200, "OK", "application/json; charset=UTF-8", payload, headOnly)
                    }
                    "POST" -> {
                        val req = runCatching { json.decodeFromString<CreateProfileRequestDto>(requestBody) }.getOrNull()
                        if (req == null) {
                            writeTextResponse(output, 400, "Bad Request", "application/json; charset=UTF-8", """{"error":"Invalid JSON"}""", headOnly)
                            return
                        }
                        when (val res = store.createProfile(req)) {
                            is CreateProfileResult.Created -> {
                                writeTextResponse(output, 201, "Created", "application/json; charset=UTF-8", json.encodeToString(res.profile), headOnly)
                            }
                            is CreateProfileResult.LimitReached -> {
                                writeTextResponse(output, 409, "Conflict", "application/json; charset=UTF-8", """{"error":"Maximum profile limit (${res.maxProfiles}) reached"}""", headOnly)
                            }
                            is CreateProfileResult.Invalid -> {
                                writeTextResponse(output, 400, "Bad Request", "application/json; charset=UTF-8", json.encodeToString(mapOf("error" to res.reason)), headOnly)
                            }
                        }
                    }
                    "DELETE" -> {
                        val id = query["id"].orEmpty().trim()
                        if (id.isEmpty() || !store.deleteProfile(id)) {
                            writeTextResponse(output, 400, "Bad Request", "application/json; charset=UTF-8", """{"error":"Cannot delete profile"}""", headOnly)
                            return
                        }
                        writeTextResponse(output, 200, "OK", "application/json; charset=UTF-8", """{"deleted":true}""", headOnly)
                    }
                    else -> {
                        writeTextResponse(output, 405, "Method Not Allowed", "application/json; charset=UTF-8", """{"error":"Method Not Allowed"}""", headOnly)
                    }
                }
            }

            path == "/api/profiles/state" -> {
                if (method != "POST") {
                    writeTextResponse(output, 405, "Method Not Allowed", "application/json; charset=UTF-8", """{"error":"POST required"}""", headOnly)
                    return
                }
                val store = profileProvider
                if (store == null) {
                    writeTextResponse(output, 404, "Not Found", "application/json; charset=UTF-8", """{"error":"Profiles not enabled"}""", headOnly)
                    return
                }
                val req = runCatching { json.decodeFromString<UpdateProfileStateRequestDto>(requestBody) }.getOrNull()
                if (req == null) {
                    writeTextResponse(output, 400, "Bad Request", "application/json; charset=UTF-8", """{"error":"Invalid JSON"}""", headOnly)
                    return
                }
                val updated = store.updateProfileState(req)
                if (updated == null) {
                    writeTextResponse(output, 404, "Not Found", "application/json; charset=UTF-8", """{"error":"Profile not found"}""", headOnly)
                    return
                }
                writeTextResponse(output, 200, "OK", "application/json; charset=UTF-8", json.encodeToString(updated), headOnly)
            }

            path == "/api/video/library" -> {
                val items = dataSource.aggregateMedia("video").map { entry ->
                    val encodedId = ServerFileEntry.urlEncode(entry.id)
                    val parentRel = entry.relativePath.substringBeforeLast('/', "")
                    val parentName = parentRel.substringAfterLast('/').takeIf { it.isNotBlank() } ?: entry.shareName
                    val parsed = MediaFilenameParser.parse(entry.name, parentName)
                    val folderDisplay = if (parentRel.isBlank()) entry.shareName else "${entry.shareName}/$parentRel"
                    VideoLibraryItemDto(
                        id = encodedId,
                        fileId = "${entry.shareId}:$encodedId",
                        shareId = entry.shareId,
                        shareName = entry.shareName,
                        name = entry.name,
                        size = entry.size,
                        lastModified = entry.lastModified,
                        mimeType = entry.mimeType,
                        relativePath = entry.relativePath,
                        folderPath = folderDisplay,
                        streamUrl = entry.streamUrl,
                        downloadUrl = entry.downloadUrl,
                        parsedTitle = parsed.title.ifBlank { entry.name.substringBeforeLast('.') },
                        parsedYear = parsed.year,
                        season = parsed.season,
                        episode = parsed.episode,
                        isTv = parsed.isTv,
                        resolution = extractResolutionBadge(entry.name),
                        codec = extractCodecBadge(entry.name),
                        container = entry.name.substringAfterLast('.', "").uppercase().ifBlank { "VIDEO" }
                    )
                }
                writeTextResponse(output, 200, "OK", "application/json; charset=UTF-8", json.encodeToString(items), headOnly)
            }

            path == "/api/audio/library" -> {
                val tracks = audioMetadataProvider?.listAudioLibrary().orEmpty()
                writeTextResponse(output, 200, "OK", "application/json; charset=UTF-8", json.encodeToString(tracks), headOnly)
            }

            path == "/api/audio/art" -> {
                val key = query["key"].orEmpty()
                val art = audioMetadataProvider?.openArtworkBytes(key)
                if (art == null) {
                    writeTextResponse(output, 404, "Not Found", "application/json; charset=UTF-8", """{"error":"Artwork not found"}""", headOnly)
                    return
                }
                val (contentType, bytes) = art
                val headersText = buildString {
                    append("HTTP/1.1 200 OK\r\n")
                    append("Content-Type: $contentType\r\n")
                    append("Content-Length: ${bytes.size}\r\n")
                    append("Cache-Control: public, max-age=86400\r\n")
                    append("Access-Control-Allow-Origin: *\r\n")
                    append("Connection: close\r\n")
                    append("\r\n")
                }
                output.write(headersText.toByteArray(Charsets.US_ASCII))
                if (!headOnly) output.write(bytes)
            }

            path == "/api/audio/lyrics" -> {
                val shareId = query["shareId"].orEmpty()
                val sanitized = PathSanitizer.sanitizeRelativePath(query["path"].orEmpty())
                if (shareId.isBlank() || sanitized.isNullOrBlank()) {
                    writeTextResponse(output, 400, "Bad Request", "application/json; charset=UTF-8", """{"error":"Invalid path"}""", headOnly)
                    return
                }
                val lrc = audioMetadataProvider?.readSidecarLyrics(shareId, sanitized)
                if (lrc == null) {
                    writeTextResponse(output, 404, "Not Found", "application/json; charset=UTF-8", """{"error":"Lyrics not found"}""", headOnly)
                    return
                }
                writeTextResponse(output, 200, "OK", "text/plain; charset=UTF-8", lrc, headOnly)
            }

            path.startsWith("/api/shares/") && path.contains("/files/") -> {
                val remainder = path.removePrefix("/api/shares/")
                val filesIdx = remainder.indexOf("/files/")
                if (filesIdx <= 0) {
                    writeTextResponse(output, 404, "Not Found", "text/plain; charset=UTF-8", "Not Found", headOnly)
                    return
                }
                val shareId = urlDecode(remainder.substring(0, filesIdx))
                val tail = remainder.substring(filesIdx + 7)
                val (encodedFileId, attachment) = when {
                    tail.endsWith("/stream") -> tail.removeSuffix("/stream") to false
                    tail.endsWith("/download") -> tail.removeSuffix("/download") to true
                    else -> {
                        writeTextResponse(output, 404, "Not Found", "text/plain; charset=UTF-8", "Not Found", headOnly)
                        return
                    }
                }
                val relPath = urlDecode(encodedFileId)
                serveFileRequest(shareId, relPath, attachment = attachment, rangeHeader = rangeHeader, headOnly = headOnly, output = output)
            }

            else -> {
                writeTextResponse(output, 404, "Not Found", "application/json; charset=UTF-8", """{"error":"Endpoint not found"}""", headOnly)
            }
        }
    }

    private fun serveFileRequest(
        shareId: String,
        rawRelativePath: String,
        attachment: Boolean,
        rangeHeader: String?,
        headOnly: Boolean,
        output: OutputStream
    ) {
        val sanitized = PathSanitizer.sanitizeRelativePath(rawRelativePath)
        if (sanitized.isNullOrBlank()) {
            writeTextResponse(output, 400, "Bad Request", "application/json; charset=UTF-8", """{"error":"Invalid file path"}""", headOnly)
            return
        }
        val handle = dataSource.openSeekableFile(shareId, sanitized)
        if (handle == null) {
            writeTextResponse(output, 404, "Not Found", "application/json; charset=UTF-8", """{"error":"File not found"}""", headOnly)
            return
        }
        handle.use { file ->
            val total = file.sizeBytes
            when (val parsed = HttpRangeParser.parse(rangeHeader, total)) {
                is ByteRangeResult.Unsatisfiable -> {
                    val hdr = buildString {
                        append("HTTP/1.1 416 Range Not Satisfiable\r\n")
                        append("Content-Range: bytes */$total\r\n")
                        append("Accept-Ranges: bytes\r\n")
                        append("Access-Control-Allow-Origin: *\r\n")
                        append("Content-Length: 0\r\n")
                        append("Connection: close\r\n\r\n")
                    }
                    output.write(hdr.toByteArray(Charsets.US_ASCII))
                }
                is ByteRangeResult.FullContent -> {
                    val disp = if (attachment) {
                        "attachment; filename=\"${sanitizeHeaderName(file.name)}\""
                    } else {
                        "inline; filename=\"${sanitizeHeaderName(file.name)}\""
                    }
                    val hdr = buildString {
                        append("HTTP/1.1 200 OK\r\n")
                        append("Content-Type: ${file.mimeType}\r\n")
                        append("Content-Length: $total\r\n")
                        append("Accept-Ranges: bytes\r\n")
                        append("Content-Disposition: $disp\r\n")
                        append("Access-Control-Allow-Origin: *\r\n")
                        append("Connection: close\r\n\r\n")
                    }
                    output.write(hdr.toByteArray(Charsets.US_ASCII))
                    if (!headOnly && total > 0L) {
                        file.streamRange(0L, total - 1L) { chunk, len ->
                            if (!running.get()) throw IOException("Server stopping")
                            output.write(chunk, 0, len)
                        }
                    }
                }
                is ByteRangeResult.Partial -> {
                    val disp = if (attachment) {
                        "attachment; filename=\"${sanitizeHeaderName(file.name)}\""
                    } else {
                        "inline; filename=\"${sanitizeHeaderName(file.name)}\""
                    }
                    val hdr = buildString {
                        append("HTTP/1.1 206 Partial Content\r\n")
                        append("Content-Type: ${file.mimeType}\r\n")
                        append("Content-Length: ${parsed.contentLength}\r\n")
                        append("Content-Range: bytes ${parsed.start}-${parsed.end}/${parsed.totalLength}\r\n")
                        append("Accept-Ranges: bytes\r\n")
                        append("Content-Disposition: $disp\r\n")
                        append("Access-Control-Allow-Origin: *\r\n")
                        append("Connection: close\r\n\r\n")
                    }
                    output.write(hdr.toByteArray(Charsets.US_ASCII))
                    if (!headOnly && parsed.contentLength > 0L) {
                        file.streamRange(parsed.start, parsed.end) { chunk, len ->
                            if (!running.get()) throw IOException("Server stopping")
                            output.write(chunk, 0, len)
                        }
                    }
                }
            }
        }
    }

    private fun serveByteArrayWithRange(
        output: OutputStream,
        bytes: ByteArray,
        mimeType: String,
        fileName: String,
        attachment: Boolean,
        rangeHeader: String?,
        headOnly: Boolean
    ) {
        val total = bytes.size.toLong()
        when (val parsed = HttpRangeParser.parse(rangeHeader, total)) {
            is ByteRangeResult.Unsatisfiable -> {
                val hdr = "HTTP/1.1 416 Range Not Satisfiable\r\nContent-Range: bytes */$total\r\nAccept-Ranges: bytes\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
                output.write(hdr.toByteArray(Charsets.US_ASCII))
            }
            is ByteRangeResult.FullContent -> {
                val hdr = "HTTP/1.1 200 OK\r\nContent-Type: $mimeType\r\nContent-Length: $total\r\nAccept-Ranges: bytes\r\nAccess-Control-Allow-Origin: *\r\nConnection: close\r\n\r\n"
                output.write(hdr.toByteArray(Charsets.US_ASCII))
                if (!headOnly) output.write(bytes)
            }
            is ByteRangeResult.Partial -> {
                val hdr = "HTTP/1.1 206 Partial Content\r\nContent-Type: $mimeType\r\nContent-Length: ${parsed.contentLength}\r\nContent-Range: bytes ${parsed.start}-${parsed.end}/$total\r\nAccept-Ranges: bytes\r\nAccess-Control-Allow-Origin: *\r\nConnection: close\r\n\r\n"
                output.write(hdr.toByteArray(Charsets.US_ASCII))
                if (!headOnly) {
                    output.write(bytes, parsed.start.toInt(), parsed.contentLength.toInt())
                }
            }
        }
    }

    private fun entriesToJson(entries: List<ServerFileEntry>): String {
        val dtos = entries.map { e ->
            val encodedId = ServerFileEntry.urlEncode(e.id)
            FileEntryDto(
                id = encodedId,
                fileId = "${e.shareId}:$encodedId",
                shareId = e.shareId,
                shareName = e.shareName,
                name = e.name,
                isDirectory = e.isDirectory,
                size = e.size,
                lastModified = e.lastModified,
                mimeType = e.mimeType,
                relativePath = e.relativePath,
                streamUrl = e.streamUrl,
                downloadUrl = e.downloadUrl
            )
        }
        return json.encodeToString(dtos)
    }

    private fun writeTextResponse(
        output: OutputStream,
        code: Int,
        reason: String,
        contentType: String,
        body: String,
        headOnly: Boolean
    ) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        val hdr = buildString {
            append("HTTP/1.1 $code $reason\r\n")
            append("Content-Type: $contentType\r\n")
            append("Content-Length: ${bytes.size}\r\n")
            append("Access-Control-Allow-Origin: *\r\n")
            append("Connection: close\r\n\r\n")
        }
        output.write(hdr.toByteArray(Charsets.US_ASCII))
        if (!headOnly) output.write(bytes)
    }

    private fun writeEmptyResponse(output: OutputStream, code: Int, reason: String) {
        val hdr = "HTTP/1.1 $code $reason\r\nAccess-Control-Allow-Origin: *\r\nAccess-Control-Allow-Methods: GET, HEAD, POST, DELETE, OPTIONS\r\nAccess-Control-Allow-Headers: Content-Type\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
        output.write(hdr.toByteArray(Charsets.US_ASCII))
    }

    private fun readFixedBody(input: BufferedInputStream, length: Int): String {
        if (length <= 0) return ""
        val buf = ByteArray(length)
        var offset = 0
        while (offset < length) {
            val read = input.read(buf, offset, length - offset)
            if (read <= 0) break
            offset += read
        }
        return String(buf, 0, offset, Charsets.UTF_8)
    }

    private fun extractResolutionBadge(name: String): String {
        val lower = name.lowercase()
        return when {
            lower.contains("2160p") || lower.contains("4k") || lower.contains("uhd") -> "4K"
            lower.contains("1080p") -> "1080p"
            lower.contains("720p") -> "720p"
            lower.contains("480p") -> "480p"
            else -> "HD"
        }
    }

    private fun extractCodecBadge(name: String): String {
        val lower = name.lowercase()
        return when {
            lower.contains("hevc") || lower.contains("x265") || lower.contains("h265") || lower.contains("h.265") -> "HEVC"
            lower.contains("av1") -> "AV1"
            lower.contains("x264") || lower.contains("h264") || lower.contains("h.264") || lower.contains("x26") -> "x264"
            else -> "Direct"
        }
    }

    private fun readLine(input: BufferedInputStream): String? {
        val out = ByteArrayOutputStream()
        while (true) {
            val b = input.read()
            if (b == -1) {
                return if (out.size() == 0) null else out.toString("UTF-8")
            }
            if (b == '\n'.code) break
            if (b != '\r'.code) out.write(b)
        }
        return out.toString("UTF-8")
    }

    private fun parseQuery(queryStr: String): Map<String, String> {
        if (queryStr.isBlank()) return emptyMap()
        val map = mutableMapOf<String, String>()
        queryStr.split('&').forEach { pair ->
            val eq = pair.indexOf('=')
            if (eq > 0) {
                val k = urlDecode(pair.substring(0, eq))
                val v = urlDecode(pair.substring(eq + 1))
                map[k] = v
            }
        }
        return map
    }

    private fun urlDecode(raw: String): String =
        runCatching { URLDecoder.decode(raw, "UTF-8") }.getOrDefault(raw)

    private fun sanitizeHeaderName(name: String): String =
        name.replace("\"", "_").replace("\r", "").replace("\n", "")

    @Serializable
    private data class StatusAddressDto(
        val `interface`: String,
        val displayName: String,
        val ip: String,
        val url: String,
        val type: String
    )

    @Serializable
    private data class ServerStatusDto(
        val status: String,
        val mode: String,
        val serverMode: String = "FILE_SERVER",
        val serverName: String,
        val deviceName: String,
        val streaming: Boolean,
        val port: Int,
        val bindAddress: String,
        val timestamp: Long,
        val addresses: List<StatusAddressDto>,
        val sharesCount: Int,
        val tmdbConfigured: Boolean = false
    )

    @Serializable
    private data class VideoLibraryItemDto(
        val id: String,
        val fileId: String,
        val shareId: String,
        val shareName: String,
        val name: String,
        val size: Long,
        val lastModified: Long,
        val mimeType: String,
        val relativePath: String,
        val folderPath: String,
        val streamUrl: String,
        val downloadUrl: String,
        val parsedTitle: String,
        val parsedYear: Int? = null,
        val season: Int? = null,
        val episode: Int? = null,
        val isTv: Boolean = false,
        val resolution: String = "HD",
        val codec: String = "Direct",
        val container: String = "VIDEO"
    )

    @Serializable
    private data class ShareDto(
        val id: String,
        val name: String,
        val uri: String,
        val isAccessible: Boolean,
        val createdAt: Long
    )

    @Serializable
    private data class FileEntryDto(
        val id: String,
        val fileId: String,
        val shareId: String,
        val shareName: String,
        val name: String,
        val isDirectory: Boolean,
        val size: Long,
        val lastModified: Long,
        val mimeType: String,
        val relativePath: String,
        val streamUrl: String,
        val downloadUrl: String
    )

    companion object {
        private val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }
        private const val MAX_JSON_BODY_BYTES = 512 * 1024
        private const val SAMPLE_TEXT = "OrbitFiles HTTP 206 Byte-Range Verification Sample. 0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ"

        private val FALLBACK_WEB_CLIENT_HTML = """
            <!DOCTYPE html>
            <html lang="en">
            <head>
              <meta charset="UTF-8" />
              <meta name="viewport" content="width=device-width, initial-scale=1.0" />
              <title>Orbit Files • Local HTTP 206 Server</title>
              <style>
                :root { --bg:#0b1220; --card:#111b2e; --border:#26344b; --text:#f1f5f9; --muted:#94a3b8; --accent:#3b82f6; }
                body { margin:0; font-family:system-ui,-apple-system,sans-serif; background:var(--bg); color:var(--text); }
                header { padding:16px 20px; border-bottom:1px solid var(--border); display:flex; align-items:center; justify-content:space-between; }
                main { max-width:900px; margin:0 auto; padding:16px; }
                .crumbs { display:flex; gap:8px; flex-wrap:wrap; margin-bottom:14px; font-size:14px; color:var(--muted); }
                .crumbs button { background:var(--card); color:var(--text); border:1px solid var(--border); padding:6px 12px; border-radius:999px; cursor:pointer; }
                .list { display:flex; flex-direction:column; gap:8px; }
                .row { background:var(--card); border:1px solid var(--border); border-radius:12px; padding:12px 14px; display:flex; align-items:center; justify-content:space-between; gap:12px; }
                .name { font-weight:600; word-break:break-word; }
                .meta { font-size:12px; color:var(--muted); margin-top:2px; }
                .actions { display:flex; gap:8px; }
                a.btn, button.btn { background:var(--accent); color:#fff; border:none; padding:7px 12px; border-radius:999px; text-decoration:none; font-size:13px; cursor:pointer; }
                a.btn.sec { background:transparent; border:1px solid var(--border); color:var(--text); }
                video, audio { width:100%; border-radius:12px; margin-bottom:14px; background:#000; }
              </style>
            </head>
            <body>
              <header>
                <strong>Orbit Files</strong>
                <span style="color:var(--muted);font-size:13px;">HTTP 206 Local Server</span>
              </header>
              <main>
                <div id="player"></div>
                <div id="crumbs" class="crumbs"></div>
                <div id="list" class="list">Loading shares...</div>
              </main>
              <script>
                let currentShare = null, currentPath = '';
                const listEl = document.getElementById('list');
                const crumbsEl = document.getElementById('crumbs');
                const playerEl = document.getElementById('player');

                function fmtSize(b) {
                  if (b < 1024) return b + ' B';
                  const u = ['KB','MB','GB']; let i = -1;
                  do { b /= 1024; i++; } while (b >= 1024 && i < u.length - 1);
                  return b.toFixed(1) + ' ' + u[i];
                }

                async function loadShares() {
                  currentShare = null; currentPath = '';
                  crumbsEl.innerHTML = '<button onclick="loadShares()">Shared Folders</button>';
                  const res = await fetch('/api/shares');
                  const shares = await res.json();
                  if (!shares.length) { listEl.innerHTML = '<div class="row">No shared folders configured on host.</div>'; return; }
                  listEl.innerHTML = shares.map(s =>
                    `<div class="row"><div><div class="name">📁 ${'$'}{s.name}</div><div class="meta">${'$'}{s.isAccessible ? 'Ready' : 'Unavailable'}</div></div><button class="btn" onclick="openDir('${'$'}{s.id}','')">Open</button></div>`
                  ).join('');
                }

                async function openDir(shareId, path) {
                  currentShare = shareId; currentPath = path;
                  const parts = path ? path.split('/') : [];
                  let html = `<button onclick="loadShares()">Shares</button><button onclick="openDir('${'$'}{shareId}','')">Root</button>`;
                  let acc = '';
                  parts.forEach(p => {
                    acc = acc ? acc + '/' + p : p;
                    const target = acc;
                    html += `<button onclick="openDir('${'$'}{shareId}','${'$'}{target.replace(/'/g,"\\'")}')">${'$'}{p}</button>`;
                  });
                  crumbsEl.innerHTML = html;

                  const res = await fetch(`/api/shares/${'$'}{encodeURIComponent(shareId)}/browse?path=${'$'}{encodeURIComponent(path)}`);
                  const items = await res.json();
                  if (!items.length) { listEl.innerHTML = '<div class="row">Empty folder</div>'; return; }
                  listEl.innerHTML = items.map(it => {
                    if (it.isDirectory) {
                      return `<div class="row"><div><div class="name">📁 ${'$'}{it.name}</div></div><button class="btn" onclick="openDir('${'$'}{shareId}','${'$'}{it.relativePath.replace(/'/g,"\\'")}')">Open</button></div>`;
                    }
                    const isMedia = it.mimeType.startsWith('video/') || it.mimeType.startsWith('audio/');
                    const playBtn = isMedia ? `<button class="btn" onclick="playMedia('${'$'}{it.streamUrl}','${'$'}{it.mimeType}')">Play</button>` : '';
                    return `<div class="row"><div><div class="name">${'$'}{it.name}</div><div class="meta">${'$'}{fmtSize(it.size)} • ${'$'}{it.mimeType}</div></div><div class="actions">${'$'}{playBtn}<a class="btn sec" href="${'$'}{it.downloadUrl}">Download</a></div></div>`;
                  }).join('');
                }

                function playMedia(url, mime) {
                  playerEl.innerHTML = mime.startsWith('audio/')
                    ? `<audio controls autoplay src="${'$'}{url}"></audio>`
                    : `<video controls autoplay src="${'$'}{url}"></video>`;
                }

                loadShares();
              </script>
            </body>
            </html>
        """.trimIndent()
    }
}
