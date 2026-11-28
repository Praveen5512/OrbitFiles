package com.orbitfiles.app.data.server

import android.content.Context
import android.media.MediaMetadataRetriever
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

@Serializable
data class AudioTrackMetaDto(
    val fileId: String,
    val shareId: String,
    val shareName: String,
    val relativePath: String,
    val folderPath: String,
    val name: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long = 0L,
    val bitrate: String = "",
    val codec: String = "",
    val size: Long = 0L,
    val lastModified: Long = 0L,
    val streamUrl: String,
    val downloadUrl: String,
    val artUrl: String? = null,
    val artSource: String = "Filename Parsed",
    val hasLyrics: Boolean = false
)

interface AudioMetadataProvider {
    fun listAudioLibrary(): List<AudioTrackMetaDto>
    fun openArtworkBytes(artKey: String): Pair<String, ByteArray>?
    fun readSidecarLyrics(shareId: String, relativePath: String): String?
}

/**
 * Extracts and disk-caches ID3/FLAC/M4A tags & embedded cover art via Android's built-in
 * [MediaMetadataRetriever], falling back to folder cover images (`cover.jpg`, `folder.jpg`)
 * and clean filename parsing (`Artist - Title`). Also discovers sibling `.lrc` lyrics files.
 */
class AndroidAudioMetadataProvider(
    context: Context,
    private val dataSource: AndroidShareDataSource
) : AudioMetadataProvider {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val rootCacheDir = File(context.cacheDir, "orbit_audio").apply { mkdirs() }
    private val metaCacheDir = File(rootCacheDir, "meta").apply { mkdirs() }
    private val artCacheDir = File(rootCacheDir, "art").apply { mkdirs() }
    private val memoryCache = ConcurrentHashMap<String, AudioTrackMetaDto>()

    override fun listAudioLibrary(): List<AudioTrackMetaDto> {
        val entries = dataSource.aggregateMedia("audio")
        if (entries.isEmpty()) return emptyList()

        val dirListingCache = HashMap<String, List<ServerFileEntry>>()
        return entries.map { entry ->
            val parentRel = entry.relativePath.substringBeforeLast('/', "")
            val dirKey = "${entry.shareId}:$parentRel"
            val siblings = dirListingCache.getOrPut(dirKey) {
                dataSource.listDirectory(entry.shareId, parentRel).orEmpty()
            }
            resolveTrackMeta(entry, parentRel, siblings)
        }.sortedWith(compareBy<AudioTrackMetaDto> { it.album.lowercase() }.thenBy { it.title.lowercase() })
    }

    override fun openArtworkBytes(artKey: String): Pair<String, ByteArray>? {
        val cleanKey = artKey.trim().lowercase()
        if (!cleanKey.matches(Regex("^[a-f0-9]{16,64}\\.(jpg|png)$"))) return null
        val file = File(artCacheDir, cleanKey)
        if (!file.exists() || !file.isFile) return null
        val mime = if (cleanKey.endsWith(".png")) "image/png" else "image/jpeg"
        val bytes = runCatching { file.readBytes() }.getOrNull() ?: return null
        return mime to bytes
    }

    override fun readSidecarLyrics(shareId: String, relativePath: String): String? {
        val stem = relativePath.substringAfterLast('/').substringBeforeLast('.')
        val parentRel = relativePath.substringBeforeLast('/', "")
        val siblings = dataSource.listDirectory(shareId, parentRel).orEmpty()
        val lrcEntry = siblings.firstOrNull {
            !it.isDirectory && it.name.equals("$stem.lrc", ignoreCase = true)
        } ?: return null

        val handle = dataSource.openSeekableFile(shareId, lrcEntry.relativePath) ?: return null
        handle.use { file ->
            val cap = file.sizeBytes.coerceAtMost(256L * 1024L)
            if (cap <= 0L) return null
            val out = ByteArrayOutputStream()
            file.streamRange(0L, cap - 1L) { chunk, len -> out.write(chunk, 0, len) }
            return out.toString("UTF-8")
        }
    }

    private fun resolveTrackMeta(
        entry: ServerFileEntry,
        parentRel: String,
        siblings: List<ServerFileEntry>
    ): AudioTrackMetaDto {
        val encodedId = ServerFileEntry.urlEncode(entry.id)
        val fileId = "${entry.shareId}:$encodedId"
        val fingerprint = sha256("${entry.shareId}:${entry.relativePath}:${entry.size}:${entry.lastModified}")

        val stem = entry.name.substringBeforeLast('.')
        val hasLyrics = siblings.any { !it.isDirectory && it.name.equals("$stem.lrc", ignoreCase = true) }
        val cachedInMem = memoryCache[fingerprint]
        if (cachedInMem != null) {
            return cachedInMem.copy(hasLyrics = hasLyrics)
        }

        val metaFile = File(metaCacheDir, "$fingerprint.json")
        if (metaFile.exists()) {
            val cached = runCatching {
                json.decodeFromString<AudioTrackMetaDto>(metaFile.readText(Charsets.UTF_8))
            }.getOrNull()
            if (cached != null) {
                val updated = cached.copy(
                    fileId = fileId,
                    streamUrl = entry.streamUrl,
                    downloadUrl = entry.downloadUrl,
                    hasLyrics = hasLyrics
                )
                memoryCache[fingerprint] = updated
                return updated
            }
        }

        val ext = entry.name.substringAfterLast('.', "").uppercase()
        var parsedTitle = ""
        var parsedArtist = ""
        var parsedAlbum = ""
        var durationMs = 0L
        var bitrateLabel = ""
        var embeddedArt: ByteArray? = null

        dataSource.openFileChannel(entry.shareId, entry.relativePath)?.use { info ->
            val fd = info.fileDescriptor
            if (fd != null) {
                val mmr = MediaMetadataRetriever()
                try {
                    mmr.setDataSource(fd)
                    parsedTitle = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)?.trim().orEmpty()
                    parsedArtist = (mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                        ?: mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST))?.trim().orEmpty()
                    parsedAlbum = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)?.trim().orEmpty()
                    durationMs = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                    val br = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toLongOrNull() ?: 0L
                    if (br > 0L) bitrateLabel = "${(br / 1000L)}k"
                    embeddedArt = mmr.embeddedPicture
                } catch (_: Throwable) {
                } finally {
                    runCatching { mmr.release() }
                }
            }
        }

        val (fallbackArtist, fallbackTitle) = parseFilenameTitleArtist(stem)
        val folderDisplay = if (parentRel.isBlank()) "/${entry.shareName}" else "/${entry.shareName}/$parentRel"
        val folderLeaf = parentRel.substringAfterLast('/').ifBlank { entry.shareName }.ifBlank { "Singles" }

        val finalTitle = parsedTitle.ifBlank { fallbackTitle }
        val finalArtist = parsedArtist.ifBlank { fallbackArtist }.ifBlank { "Unknown Artist" }
        val finalAlbum = parsedAlbum.ifBlank { folderLeaf }
        val codecLabel = when {
            ext == "FLAC" -> "FLAC Lossless"
            ext.isNotBlank() && bitrateLabel.isNotBlank() -> "$ext $bitrateLabel"
            ext.isNotBlank() -> ext
            else -> "AUDIO"
        }

        var artUrl: String? = null
        var artSource = "Filename Parsed"

        if (embeddedArt != null && embeddedArt!!.isNotEmpty()) {
            val isPng = embeddedArt!!.size >= 4 &&
                embeddedArt!![0] == 0x89.toByte() &&
                embeddedArt!![1] == 0x50.toByte()
            val artExt = if (isPng) "png" else "jpg"
            val artKey = "${sha256Bytes(embeddedArt!!).take(32)}.$artExt"
            val artFile = File(artCacheDir, artKey)
            if (!artFile.exists()) {
                runCatching { artFile.writeBytes(embeddedArt!!) }
            }
            artUrl = "/api/audio/art?key=$artKey"
            artSource = "Embedded ID3 Art"
        } else {
            val coverSibling = findSiblingCover(siblings)
            if (coverSibling != null) {
                val artBytes = readSmallBytes(entry.shareId, coverSibling.relativePath)
                if (artBytes != null && artBytes.isNotEmpty()) {
                    val artExt = if (coverSibling.name.endsWith(".png", ignoreCase = true)) "png" else "jpg"
                    val artKey = "${sha256Bytes(artBytes).take(32)}.$artExt"
                    val artFile = File(artCacheDir, artKey)
                    if (!artFile.exists()) {
                        runCatching { artFile.writeBytes(artBytes) }
                    }
                    artUrl = "/api/audio/art?key=$artKey"
                    artSource = "Folder ${coverSibling.name}"
                }
            }
        }

        val dto = AudioTrackMetaDto(
            fileId = fileId,
            shareId = entry.shareId,
            shareName = entry.shareName,
            relativePath = entry.relativePath,
            folderPath = folderDisplay,
            name = entry.name,
            title = finalTitle,
            artist = finalArtist,
            album = finalAlbum,
            durationMs = durationMs,
            bitrate = bitrateLabel,
            codec = codecLabel,
            size = entry.size,
            lastModified = entry.lastModified,
            streamUrl = entry.streamUrl,
            downloadUrl = entry.downloadUrl,
            artUrl = artUrl,
            artSource = artSource,
            hasLyrics = hasLyrics
        )
        memoryCache[fingerprint] = dto
        runCatching { metaFile.writeText(json.encodeToString(dto), Charsets.UTF_8) }
        return dto
    }

    private fun findSiblingCover(siblings: List<ServerFileEntry>): ServerFileEntry? {
        val candidates = listOf("cover.jpg", "cover.png", "folder.jpg", "folder.png", "album.jpg", "album.png", "artwork.jpg")
        for (name in candidates) {
            val match = siblings.firstOrNull { !it.isDirectory && it.name.equals(name, ignoreCase = true) }
            if (match != null) return match
        }
        return null
    }

    private fun readSmallBytes(shareId: String, relativePath: String): ByteArray? {
        val handle = dataSource.openSeekableFile(shareId, relativePath) ?: return null
        handle.use { file ->
            val cap = file.sizeBytes.coerceAtMost(4L * 1024L * 1024L)
            if (cap <= 0L) return null
            val out = ByteArrayOutputStream()
            file.streamRange(0L, cap - 1L) { chunk, len -> out.write(chunk, 0, len) }
            return out.toByteArray()
        }
    }

    private fun parseFilenameTitleArtist(stem: String): Pair<String, String> {
        val cleaned = stem
            .replace('_', ' ')
            .replace(Regex("^\\d{1,3}[.\\s-]+"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
        val dashIdx = cleaned.indexOf(" - ")
        return if (dashIdx > 0 && dashIdx + 3 < cleaned.length) {
            cleaned.substring(0, dashIdx).trim() to cleaned.substring(dashIdx + 3).trim()
        } else {
            "" to cleaned.ifBlank { stem }
        }
    }

    private fun sha256(text: String): String =
        sha256Bytes(text.toByteArray(Charsets.UTF_8))

    private fun sha256Bytes(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256")
            .digest(bytes)
            .joinToString("") { "%02x".format(it) }
}
