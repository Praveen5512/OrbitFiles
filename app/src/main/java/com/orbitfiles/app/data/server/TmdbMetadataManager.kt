package com.orbitfiles.app.data.server

import android.content.Context
import com.orbitfiles.app.domain.engine.MediaFilenameParser
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

@Serializable
data class TmdbMetadataItem(
    val fileId: String,
    val matched: Boolean = false,
    val tmdbId: Int? = null,
    val mediaType: String = "movie",
    val title: String = "",
    val originalTitle: String? = null,
    val year: Int? = null,
    val rating: Double? = null,
    val genres: List<String> = emptyList(),
    val overview: String = "",
    val posterUrl: String? = null,
    val backdropUrl: String? = null,
    val parsedTitle: String = "",
    val parsedYear: Int? = null,
    val isManualOverride: Boolean = false,
    val updatedAt: Long = System.currentTimeMillis()
)

@Serializable
data class TmdbSearchCandidate(
    val tmdbId: Int,
    val mediaType: String,
    val title: String,
    val originalTitle: String? = null,
    val year: Int? = null,
    val rating: Double? = null,
    val overview: String = "",
    val posterUrl: String? = null,
    val backdropUrl: String? = null
)

interface TmdbMetadataProvider {
    fun isConfigured(): Boolean
    fun lookupForFile(shareId: String, relativePath: String): TmdbMetadataItem
    fun lookupForLocalFile(absolutePath: String): TmdbMetadataItem
    fun searchCandidates(query: String, year: Int? = null, mediaType: String = "multi"): List<TmdbSearchCandidate>
    fun saveManualMatch(shareId: String, relativePath: String, tmdbId: Int, mediaType: String): TmdbMetadataItem?
    fun saveManualMatchForLocalFile(absolutePath: String, tmdbId: Int, mediaType: String): TmdbMetadataItem?
    fun clearManualMatch(shareId: String, relativePath: String): TmdbMetadataItem
    fun clearManualMatchForLocalFile(absolutePath: String): TmdbMetadataItem
    fun openArtworkBytes(size: String, path: String): Pair<String, ByteArray>?
    fun openArtworkFromLocalUrl(localArtworkUrl: String): ByteArray?
    fun clearCache()
}

/**
 * Host-side TMDB API client + local disk cache.
 * The TMDB key stays strictly on the Android device (in Settings DataStore) and is never exposed
 * to web clients. Metadata JSON and poster/backdrop JPEGs are cached under cacheDir/orbit_tmdb.
 */
class AndroidTmdbMetadataProvider(
    context: Context,
    private val apiKeyProvider: () -> String
) : TmdbMetadataProvider {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val rootCacheDir = File(context.cacheDir, "orbit_tmdb").apply { mkdirs() }
    private val metaCacheDir = File(rootCacheDir, "meta").apply { mkdirs() }
    private val artCacheDir = File(rootCacheDir, "art").apply { mkdirs() }

    private val lookupLocks = ConcurrentHashMap<String, Any>()
    private val artLocks = ConcurrentHashMap<String, Any>()
    private val byFilenameLower = ConcurrentHashMap<String, TmdbMetadataItem>()
    private val byParsedKey = ConcurrentHashMap<String, TmdbMetadataItem>()
    private val indexLock = Any()

    @Volatile
    private var indexLoaded = false

    override fun isConfigured(): Boolean = apiKeyProvider().trim().isNotEmpty()

    override fun lookupForFile(shareId: String, relativePath: String): TmdbMetadataItem {
        val fileId = "$shareId:$relativePath"
        val filename = relativePath.substringAfterLast('/')
        val parentFolder = relativePath.substringBeforeLast('/', "").substringAfterLast('/').takeIf { it.isNotBlank() }
        return lookupByKey(fileId, filename, parentFolder)
    }

    override fun lookupForLocalFile(absolutePath: String): TmdbMetadataItem {
        val file = File(absolutePath)
        val fileId = "local:${file.absolutePath}"
        val filename = file.name
        val parentFolder = file.parentFile?.name?.takeIf { it.isNotBlank() }
        return lookupByKey(fileId, filename, parentFolder)
    }

    private fun lookupByKey(
        fileId: String,
        filename: String,
        parentFolder: String?
    ): TmdbMetadataItem {
        val parsed = MediaFilenameParser.parse(filename, parentFolder)
        val parsedKey = buildParsedKey(parsed)
        val apiKey = apiKeyProvider().trim()
        val cacheFile = File(metaCacheDir, "${sha256(fileId)}.json")
        val queryCacheFile = if (parsed.title.isNotBlank()) File(metaCacheDir, "q_${sha256(parsedKey)}.json") else null
        val lock = lookupLocks.computeIfAbsent(fileId) { Any() }

        synchronized(lock) {
            val existing = readCachedMeta(cacheFile)
            if (existing != null) {
                if (existing.matched || existing.isManualOverride) {
                    indexMatchedItem(existing)
                    return existing
                }
            }

            // Reuse any existing matched entry from disk/index (e.g., populated by Web Explorer) even if offline or key is unset
            ensureIndexLoaded()
            val reused = byFilenameLower[filename.lowercase()]
                ?: (if (parsed.title.isNotBlank()) byParsedKey[parsedKey] else null)
                ?: queryCacheFile?.let { readCachedMeta(it) }?.takeIf { it.matched }

            if (reused != null) {
                val materialized = reused.copy(
                    fileId = fileId,
                    parsedTitle = parsed.title,
                    parsedYear = parsed.year
                )
                runCatching { cacheFile.writeText(json.encodeToString(materialized), Charsets.UTF_8) }
                indexMatchedItem(materialized)
                return materialized
            }

            if (existing != null) {
                val ageMs = System.currentTimeMillis() - existing.updatedAt
                if (apiKey.isEmpty() || ageMs < NEGATIVE_TTL_MS) {
                    return existing
                }
            }

            if (apiKey.isEmpty() || parsed.title.isBlank()) {
                return TmdbMetadataItem(
                    fileId = fileId,
                    matched = false,
                    parsedTitle = parsed.title,
                    parsedYear = parsed.year
                )
            }

            val resolved = resolveBestMatch(fileId, parsed, apiKey)
            runCatching { cacheFile.writeText(json.encodeToString(resolved), Charsets.UTF_8) }
            if (resolved.matched) {
                if (queryCacheFile != null) {
                    runCatching { queryCacheFile.writeText(json.encodeToString(resolved), Charsets.UTF_8) }
                }
                indexMatchedItem(resolved)
            }
            return resolved
        }
    }

    override fun searchCandidates(query: String, year: Int?, mediaType: String): List<TmdbSearchCandidate> {
        val apiKey = apiKeyProvider().trim()
        val cleanQuery = query.trim()
        if (apiKey.isEmpty() || cleanQuery.isEmpty()) return emptyList()

        val parsed = MediaFilenameParser.parse(cleanQuery)
        val effectiveQuery = parsed.title.ifBlank { cleanQuery }
        val effectiveYear = year ?: parsed.year
        val normalizedType = mediaType.lowercase()

        val results = when (normalizedType) {
            "movie" -> queryTmdbEndpoint("search/movie", effectiveQuery, effectiveYear, apiKey, fixedType = "movie")
            "tv" -> queryTmdbEndpoint("search/tv", effectiveQuery, effectiveYear, apiKey, fixedType = "tv")
            else -> queryTmdbEndpoint("search/multi", effectiveQuery, effectiveYear, apiKey, fixedType = null)
        }

        val finalResults = if (results.isEmpty() && effectiveYear != null) {
            when (normalizedType) {
                "movie" -> queryTmdbEndpoint("search/movie", effectiveQuery, null, apiKey, fixedType = "movie")
                "tv" -> queryTmdbEndpoint("search/tv", effectiveQuery, null, apiKey, fixedType = "tv")
                else -> queryTmdbEndpoint("search/multi", effectiveQuery, null, apiKey, fixedType = null)
            }
        } else {
            results
        }

        return finalResults.take(15).map { c ->
            TmdbSearchCandidate(
                tmdbId = c.tmdbId,
                mediaType = c.mediaType,
                title = c.title,
                originalTitle = c.originalTitle,
                year = c.year,
                rating = c.rating,
                overview = c.overview,
                posterUrl = c.posterPath?.let { localArtUrl("w185", it) },
                backdropUrl = c.backdropPath?.let { localArtUrl("w780", it) }
            )
        }
    }

    override fun saveManualMatch(
        shareId: String,
        relativePath: String,
        tmdbId: Int,
        mediaType: String
    ): TmdbMetadataItem? {
        val fileId = "$shareId:$relativePath"
        val filename = relativePath.substringAfterLast('/')
        val parentFolder = relativePath.substringBeforeLast('/', "").substringAfterLast('/').takeIf { it.isNotBlank() }
        return saveManualMatchByKey(fileId, filename, parentFolder, tmdbId, mediaType)
    }

    override fun saveManualMatchForLocalFile(
        absolutePath: String,
        tmdbId: Int,
        mediaType: String
    ): TmdbMetadataItem? {
        val file = File(absolutePath)
        val fileId = "local:${file.absolutePath}"
        return saveManualMatchByKey(fileId, file.name, file.parentFile?.name, tmdbId, mediaType)
    }

    private fun saveManualMatchByKey(
        fileId: String,
        filename: String,
        parentFolder: String?,
        tmdbId: Int,
        mediaType: String
    ): TmdbMetadataItem? {
        val apiKey = apiKeyProvider().trim()
        if (apiKey.isEmpty() || tmdbId <= 0) return null
        val normalizedType = if (mediaType.equals("tv", ignoreCase = true)) "tv" else "movie"
        val parsed = MediaFilenameParser.parse(filename, parentFolder)

        val detail = fetchDetail(tmdbId, normalizedType, apiKey) ?: return null
        val saved = TmdbMetadataItem(
            fileId = fileId,
            matched = true,
            tmdbId = detail.tmdbId,
            mediaType = detail.mediaType,
            title = detail.title,
            originalTitle = detail.originalTitle,
            year = detail.year,
            rating = detail.rating,
            genres = detail.genres,
            overview = detail.overview,
            posterUrl = detail.posterPath?.let { localArtUrl("w500", it) },
            backdropUrl = detail.backdropPath?.let { localArtUrl("w780", it) },
            parsedTitle = parsed.title,
            parsedYear = parsed.year,
            isManualOverride = true,
            updatedAt = System.currentTimeMillis()
        )

        val cacheFile = File(metaCacheDir, "${sha256(fileId)}.json")
        val lock = lookupLocks.computeIfAbsent(fileId) { Any() }
        synchronized(lock) {
            runCatching { cacheFile.writeText(json.encodeToString(saved), Charsets.UTF_8) }
            indexMatchedItem(saved)
        }
        return saved
    }

    override fun clearManualMatch(shareId: String, relativePath: String): TmdbMetadataItem {
        val fileId = "$shareId:$relativePath"
        val filename = relativePath.substringAfterLast('/')
        val parentFolder = relativePath.substringBeforeLast('/', "").substringAfterLast('/').takeIf { it.isNotBlank() }
        return clearManualMatchByKey(fileId, filename, parentFolder)
    }

    override fun clearManualMatchForLocalFile(absolutePath: String): TmdbMetadataItem {
        val file = File(absolutePath)
        val fileId = "local:${file.absolutePath}"
        return clearManualMatchByKey(fileId, file.name, file.parentFile?.name)
    }

    private fun clearManualMatchByKey(
        fileId: String,
        filename: String,
        parentFolder: String?
    ): TmdbMetadataItem {
        val parsed = MediaFilenameParser.parse(filename, parentFolder)
        val parsedKey = buildParsedKey(parsed)
        val cacheFile = File(metaCacheDir, "${sha256(fileId)}.json")
        val queryCacheFile = File(metaCacheDir, "q_${sha256(parsedKey)}.json")
        val lock = lookupLocks.computeIfAbsent(fileId) { Any() }
        synchronized(lock) {
            runCatching { if (cacheFile.exists()) cacheFile.delete() }
            runCatching { if (queryCacheFile.exists()) queryCacheFile.delete() }
            byFilenameLower.remove(filename.lowercase())
            byParsedKey.remove(parsedKey)
        }
        return lookupByKey(fileId, filename, parentFolder)
    }

    override fun openArtworkFromLocalUrl(localArtworkUrl: String): ByteArray? {
        val (size, path) = parseLocalArtworkUrl(localArtworkUrl) ?: return null
        return openArtworkBytes(size, path)?.second
    }

    override fun openArtworkBytes(size: String, path: String): Pair<String, ByteArray>? {
        if (size !in ALLOWED_SIZES) return null
        val cleanPath = path.trim()
        if (!ARTWORK_PATH_REGEX.matches(cleanPath)) return null

        val key = "${size}_$cleanPath"
        val cachedFile = File(artCacheDir, "${sha256(key)}.img")
        val lock = artLocks.computeIfAbsent(key) { Any() }
        val contentType = if (cleanPath.endsWith(".png", ignoreCase = true)) "image/png" else "image/jpeg"

        synchronized(lock) {
            if (cachedFile.exists() && cachedFile.length() > 0L) {
                return contentType to cachedFile.readBytes()
            }
            val remoteUrl = "https://image.tmdb.org/t/p/$size$cleanPath"
            val bytes = httpGetBytes(remoteUrl) ?: return null
            if (bytes.isEmpty()) return null
            runCatching {
                cachedFile.writeBytes(bytes)
                pruneArtCacheIfNeeded()
            }
            return contentType to bytes
        }
    }

    override fun clearCache() {
        synchronized(indexLock) {
            byFilenameLower.clear()
            byParsedKey.clear()
            indexLoaded = false
        }
        runCatching { metaCacheDir.listFiles()?.forEach { it.delete() } }
        runCatching { artCacheDir.listFiles()?.forEach { it.delete() } }
    }

    private fun ensureIndexLoaded() {
        if (indexLoaded) return
        synchronized(indexLock) {
            if (indexLoaded) return
            runCatching {
                metaCacheDir.listFiles()?.forEach { file ->
                    if (file.extension == "json") {
                        readCachedMeta(file)?.takeIf { it.matched }?.let { indexMatchedItem(it) }
                    }
                }
            }
            indexLoaded = true
        }
    }

    private fun indexMatchedItem(item: TmdbMetadataItem) {
        if (!item.matched) return
        val nameLower = item.fileId.substringAfterLast('/').substringAfterLast('\\').trim().lowercase()
        if (nameLower.isNotEmpty() && ':' in item.fileId) {
            byFilenameLower[nameLower] = item
        }
        if (item.parsedTitle.isNotBlank()) {
            val isTv = item.mediaType.equals("tv", ignoreCase = true)
            byParsedKey["$isTv|${item.parsedTitle.trim().lowercase()}|${item.parsedYear ?: ""}"] = item
        }
    }

    private fun buildParsedKey(parsed: com.orbitfiles.app.domain.engine.ParsedMediaQuery): String =
        "${parsed.isTv}|${parsed.title.trim().lowercase()}|${parsed.year ?: ""}"

    private fun resolveBestMatch(
        fileId: String,
        parsed: com.orbitfiles.app.domain.engine.ParsedMediaQuery,
        apiKey: String
    ): TmdbMetadataItem {
        val candidates = mutableListOf<InternalCandidate>()
        val preferredEndpoint = if (parsed.isTv) "search/tv" else "search/movie"
        val fixedType = if (parsed.isTv) "tv" else "movie"

        // Pass 1: clean query + year
        candidates += queryTmdbEndpoint(preferredEndpoint, parsed.title, parsed.year, apiKey, fixedType)

        // Pass 2: retry without year filter if empty
        if (candidates.isEmpty() && parsed.year != null) {
            candidates += queryTmdbEndpoint(preferredEndpoint, parsed.title, null, apiKey, fixedType)
        }

        // Pass 3: strip leading article (e.g. "The Raiders..." -> "Raiders...") or multi-search fallback
        if (candidates.isEmpty()) {
            val withoutArticle = MediaFilenameParser.stripLeadingArticle(parsed.title)
            if (withoutArticle != null) {
                candidates += queryTmdbEndpoint(preferredEndpoint, withoutArticle, parsed.year, apiKey, fixedType)
                if (candidates.isEmpty() && parsed.year != null) {
                    candidates += queryTmdbEndpoint(preferredEndpoint, withoutArticle, null, apiKey, fixedType)
                }
            }
        }
        if (candidates.isEmpty()) {
            candidates += queryTmdbEndpoint("search/multi", parsed.title, null, apiKey, fixedType = null)
        }

        val best = candidates.maxByOrNull { c ->
            MediaFilenameParser.rankCandidate(
                query = parsed,
                candidateTitle = c.title,
                candidateOriginalTitle = c.originalTitle,
                candidateYear = c.year,
                candidateLanguage = c.originalLanguage,
                popularity = c.popularity
            )
        }

        val bestScore = best?.let {
            MediaFilenameParser.rankCandidate(
                query = parsed,
                candidateTitle = it.title,
                candidateOriginalTitle = it.originalTitle,
                candidateYear = it.year,
                candidateLanguage = it.originalLanguage,
                popularity = it.popularity
            )
        } ?: Double.NEGATIVE_INFINITY

        if (best == null || bestScore < 45.0) {
            return TmdbMetadataItem(
                fileId = fileId,
                matched = false,
                parsedTitle = parsed.title,
                parsedYear = parsed.year,
                updatedAt = System.currentTimeMillis()
            )
        }

        return TmdbMetadataItem(
            fileId = fileId,
            matched = true,
            tmdbId = best.tmdbId,
            mediaType = best.mediaType,
            title = best.title,
            originalTitle = best.originalTitle,
            year = best.year,
            rating = best.rating,
            genres = best.genres,
            overview = best.overview,
            posterUrl = best.posterPath?.let { localArtUrl("w500", it) },
            backdropUrl = best.backdropPath?.let { localArtUrl("w780", it) },
            parsedTitle = parsed.title,
            parsedYear = parsed.year,
            isManualOverride = false,
            updatedAt = System.currentTimeMillis()
        )
    }

    private data class InternalCandidate(
        val tmdbId: Int,
        val mediaType: String,
        val title: String,
        val originalTitle: String?,
        val year: Int?,
        val rating: Double?,
        val genres: List<String>,
        val overview: String,
        val posterPath: String?,
        val backdropPath: String?,
        val originalLanguage: String?,
        val popularity: Double
    )

    private fun queryTmdbEndpoint(
        endpoint: String,
        query: String,
        year: Int?,
        apiKey: String,
        fixedType: String?
    ): List<InternalCandidate> {
        val params = buildString {
            append("query=").append(URLEncoder.encode(query, "UTF-8"))
            append("&include_adult=false")
            if (year != null) {
                when (endpoint) {
                    "search/movie" -> append("&primary_release_year=").append(year)
                    "search/tv" -> append("&first_air_date_year=").append(year)
                }
            }
        }
        val root = tmdbGetJson("https://api.themoviedb.org/3/$endpoint?$params", apiKey) ?: return emptyList()
        val arr = root["results"]?.jsonArray ?: return emptyList()
        return arr.mapNotNull { parseSearchElement(it, fixedType) }
    }

    private fun fetchDetail(tmdbId: Int, mediaType: String, apiKey: String): InternalCandidate? {
        val root = tmdbGetJson("https://api.themoviedb.org/3/$mediaType/$tmdbId", apiKey) ?: return null
        val title = root.stringOrNull(if (mediaType == "tv") "name" else "title") ?: return null
        val origTitle = root.stringOrNull(if (mediaType == "tv") "original_name" else "original_title")
        val date = root.stringOrNull(if (mediaType == "tv") "first_air_date" else "release_date")
        val year = date?.take(4)?.toIntOrNull()
        val genres = root["genres"]?.jsonArray
            ?.mapNotNull { it.jsonObject.stringOrNull("name") }
            .orEmpty()
        val rating = root["vote_average"]?.jsonPrimitive?.doubleOrNull?.takeIf { it > 0.0 }
        return InternalCandidate(
            tmdbId = tmdbId,
            mediaType = mediaType,
            title = title,
            originalTitle = origTitle,
            year = year,
            rating = rating?.let { kotlin.math.round(it * 10.0) / 10.0 },
            genres = genres,
            overview = root.stringOrNull("overview").orEmpty(),
            posterPath = root.stringOrNull("poster_path"),
            backdropPath = root.stringOrNull("backdrop_path"),
            originalLanguage = root.stringOrNull("original_language"),
            popularity = root["popularity"]?.jsonPrimitive?.doubleOrNull ?: 0.0
        )
    }

    private fun parseSearchElement(el: JsonElement, fixedType: String?): InternalCandidate? {
        val obj = el as? JsonObject ?: return null
        val type = fixedType ?: obj.stringOrNull("media_type") ?: "movie"
        if (type != "movie" && type != "tv") return null
        val id = obj["id"]?.jsonPrimitive?.intOrNull ?: return null
        val title = obj.stringOrNull(if (type == "tv") "name" else "title")
            ?: obj.stringOrNull("title")
            ?: obj.stringOrNull("name")
            ?: return null
        val origTitle = obj.stringOrNull(if (type == "tv") "original_name" else "original_title")
        val date = obj.stringOrNull(if (type == "tv") "first_air_date" else "release_date")
        val year = date?.take(4)?.toIntOrNull()
        val genreIds = obj["genre_ids"]?.jsonArray?.mapNotNull { it.jsonPrimitive.intOrNull }.orEmpty()
        val genres = genreIds.mapNotNull { TMDB_GENRES[it] }
        val rating = obj["vote_average"]?.jsonPrimitive?.doubleOrNull?.takeIf { it > 0.0 }
        return InternalCandidate(
            tmdbId = id,
            mediaType = type,
            title = title,
            originalTitle = origTitle,
            year = year,
            rating = rating?.let { kotlin.math.round(it * 10.0) / 10.0 },
            genres = genres,
            overview = obj.stringOrNull("overview").orEmpty(),
            posterPath = obj.stringOrNull("poster_path"),
            backdropPath = obj.stringOrNull("backdrop_path"),
            originalLanguage = obj.stringOrNull("original_language"),
            popularity = obj["popularity"]?.jsonPrimitive?.doubleOrNull ?: 0.0
        )
    }

    private fun tmdbGetJson(baseUrl: String, rawApiKey: String): JsonObject? {
        val isBearer = rawApiKey.startsWith("eyJ") || rawApiKey.length > 40
        val finalUrl = if (isBearer) {
            baseUrl
        } else {
            val sep = if ('?' in baseUrl) '&' else '?'
            "$baseUrl${sep}api_key=${URLEncoder.encode(rawApiKey, "UTF-8")}"
        }
        return runCatching {
            val conn = (URL(finalUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 5000
                readTimeout = 8000
                setRequestProperty("Accept", "application/json")
                if (isBearer) {
                    setRequestProperty("Authorization", "Bearer $rawApiKey")
                }
            }
            try {
                if (conn.responseCode !in 200..299) return null
                val text = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                json.parseToJsonElement(text).jsonObject
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }

    private fun httpGetBytes(url: String): ByteArray? {
        return runCatching {
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 5000
                readTimeout = 10_000
            }
            try {
                if (conn.responseCode !in 200..299) return null
                conn.inputStream.readBytes()
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }

    private fun readCachedMeta(file: File): TmdbMetadataItem? {
        if (!file.exists()) return null
        return runCatching {
            json.decodeFromString<TmdbMetadataItem>(file.readText(Charsets.UTF_8))
        }.getOrNull()
    }

    private fun pruneArtCacheIfNeeded() {
        val files = artCacheDir.listFiles()?.sortedBy { it.lastModified() } ?: return
        var total = files.sumOf { it.length() }
        var count = files.size
        for (f in files) {
            if (count <= MAX_ART_FILES && total <= MAX_ART_BYTES) break
            total -= f.length()
            count--
            runCatching { f.delete() }
        }
    }

    private fun localArtUrl(size: String, path: String): String {
        val clean = path.trim()
        return "/api/tmdb/artwork?size=$size&path=${URLEncoder.encode(clean, "UTF-8")}"
    }

    private fun JsonObject.stringOrNull(key: String): String? =
        this[key]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }

    private fun sha256(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    companion object {
        private const val NEGATIVE_TTL_MS = 24L * 60L * 60L * 1000L
        private const val MAX_ART_FILES = 300
        private const val MAX_ART_BYTES = 80L * 1024L * 1024L
        private val ALLOWED_SIZES = setOf("w185", "w342", "w500", "w780")
        private val ARTWORK_PATH_REGEX = Regex("""^/[A-Za-z0-9_.-]+\.(?:jpg|jpeg|png|webp)$""", RegexOption.IGNORE_CASE)

        fun parseLocalArtworkUrl(url: String): Pair<String, String>? {
            val qIdx = url.indexOf('?')
            if (qIdx < 0) return null
            val route = url.substring(0, qIdx)
            if (!route.endsWith("/api/tmdb/artwork")) return null
            val query = url.substring(qIdx + 1)
            var size: String? = null
            var path: String? = null
            query.split('&').forEach { pair ->
                val eq = pair.indexOf('=')
                if (eq > 0) {
                    val key = pair.substring(0, eq)
                    val rawVal = pair.substring(eq + 1)
                    val decoded = runCatching { URLDecoder.decode(rawVal, "UTF-8") }.getOrDefault(rawVal)
                    when (key) {
                        "size" -> size = decoded
                        "path" -> path = decoded
                    }
                }
            }
            val s = size?.takeIf { it in ALLOWED_SIZES } ?: return null
            val p = path?.trim()?.takeIf { ARTWORK_PATH_REGEX.matches(it) } ?: return null
            return s to p
        }

        private val TMDB_GENRES = mapOf(
            28 to "Action", 12 to "Adventure", 16 to "Animation", 35 to "Comedy",
            80 to "Crime", 99 to "Documentary", 18 to "Drama", 10751 to "Family",
            14 to "Fantasy", 36 to "History", 27 to "Horror", 10402 to "Music",
            9648 to "Mystery", 10749 to "Romance", 878 to "Sci-Fi", 10770 to "TV Movie",
            53 to "Thriller", 10752 to "War", 37 to "Western", 10759 to "Action & Adventure",
            10762 to "Kids", 10763 to "News", 10764 to "Reality", 10765 to "Sci-Fi & Fantasy",
            10766 to "Soap", 10767 to "Talk", 10768 to "War & Politics"
        )
    }
}
