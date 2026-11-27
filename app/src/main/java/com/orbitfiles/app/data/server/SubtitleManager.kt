package com.orbitfiles.app.data.server

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import com.orbitfiles.app.domain.engine.MkvSubtitleExtractor
import com.orbitfiles.app.domain.engine.PathSanitizer
import kotlinx.serialization.Serializable
import java.io.File
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

@Serializable
data class SubtitleTrackInfo(
    val id: String,
    val label: String,
    val language: String = "",
    val codec: String = "",
    val source: String,
    val trackNumber: Int = -1,
    val isDefault: Boolean = false,
    val isForced: Boolean = false,
    val cached: Boolean = false,
    val url: String
)

interface SubtitleProvider {
    fun listSubtitles(shareId: String, relativePath: String): List<SubtitleTrackInfo>
    fun extractEmbeddedVtt(shareId: String, relativePath: String, trackNumber: Int): String?
}

/**
 * Discovers external sibling subtitle files (.srt/.vtt) and embedded text subtitle
 * tracks (MKV/WebM via pure-Kotlin EBML extraction, MP4/MOV via MediaExtractor),
 * caching extracted WebVTT files in app cacheDir so subsequent opens cost 0% CPU.
 */
class AndroidSubtitleProvider(
    private val context: Context,
    private val dataSource: AndroidShareDataSource
) : SubtitleProvider {

    private val cacheDir = File(context.cacheDir, "orbit_subtitles").apply { mkdirs() }
    private val extractionLocks = ConcurrentHashMap<String, Any>()

    override fun listSubtitles(shareId: String, relativePath: String): List<SubtitleTrackInfo> {
        val cleanPath = PathSanitizer.sanitizeRelativePath(relativePath) ?: return emptyList()
        if (cleanPath.isEmpty()) return emptyList()

        val result = mutableListOf<SubtitleTrackInfo>()

        // 1. External sibling .vtt / .srt files in the same folder
        val parentDir = cleanPath.substringBeforeLast('/', "")
        val videoName = cleanPath.substringAfterLast('/')
        val videoStem = videoName.substringBeforeLast('.', videoName).lowercase()

        val siblings = dataSource.listDirectory(shareId, parentDir).orEmpty()
        siblings.forEach { entry ->
            if (!entry.isDirectory) {
                val ext = entry.name.substringAfterLast('.', "").lowercase()
                if (ext == "vtt" || ext == "srt") {
                    val subStem = entry.name.substringBeforeLast('.', entry.name).lowercase()
                    if (subStem == videoStem || subStem.startsWith("$videoStem.")) {
                        val suffixPart = if (subStem.length > videoStem.length + 1) {
                            subStem.substring(videoStem.length + 1)
                        } else {
                            ""
                        }
                        val langLabel = mapLanguageName(suffixPart).ifBlank { "External" }
                        result += SubtitleTrackInfo(
                            id = "ext:${entry.id}",
                            label = "$langLabel (.${ext})",
                            language = suffixPart,
                            codec = ext.uppercase(),
                            source = "external",
                            trackNumber = -1,
                            isDefault = result.isEmpty(),
                            isForced = false,
                            cached = true,
                            url = entry.streamUrl
                        )
                    }
                }
            }
        }

        // 2. Embedded text tracks (MKV / WebM / MP4)
        val fileInfo = dataSource.openFileChannel(shareId, cleanPath) ?: return result
        fileInfo.use { info ->
            val ext = info.name.substringAfterLast('.', "").lowercase()
            if (isMatroska(info.channel, ext)) {
                val inspection = MkvSubtitleExtractor.inspectTracks(info.channel, info.sizeBytes)
                inspection.tracks.forEach { tr ->
                    val cacheKey = buildCacheKey(shareId, cleanPath, info.sizeBytes, info.lastModified, tr.trackNumber)
                    val cacheFile = File(cacheDir, "$cacheKey.vtt")
                    result += SubtitleTrackInfo(
                        id = "emb:${tr.trackNumber}",
                        label = buildFriendlyLabel(tr.name, tr.language, tr.trackNumber, tr.isForced),
                        language = tr.language,
                        codec = shortCodecName(tr.codecId),
                        source = "embedded",
                        trackNumber = tr.trackNumber,
                        isDefault = tr.isDefault && result.none { it.source == "external" },
                        isForced = tr.isForced,
                        cached = cacheFile.exists(),
                        url = buildEmbeddedTrackUrl(shareId, cleanPath, tr.trackNumber)
                    )
                }
            } else if (ext in MP4_EXTENSIONS) {
                inspectMp4Tracks(info).forEach { tr ->
                    val cacheKey = buildCacheKey(shareId, cleanPath, info.sizeBytes, info.lastModified, tr.trackNumber)
                    val cacheFile = File(cacheDir, "$cacheKey.vtt")
                    result += SubtitleTrackInfo(
                        id = "emb:${tr.trackNumber}",
                        label = buildFriendlyLabel(tr.name, tr.language, tr.trackNumber, tr.isForced),
                        language = tr.language,
                        codec = tr.codecId,
                        source = "embedded",
                        trackNumber = tr.trackNumber,
                        isDefault = tr.isDefault && result.none { it.source == "external" },
                        isForced = false,
                        cached = cacheFile.exists(),
                        url = buildEmbeddedTrackUrl(shareId, cleanPath, tr.trackNumber)
                    )
                }
            }
        }

        return result
    }

    override fun extractEmbeddedVtt(shareId: String, relativePath: String, trackNumber: Int): String? {
        if (trackNumber < 0) return null
        val cleanPath = PathSanitizer.sanitizeRelativePath(relativePath) ?: return null
        if (cleanPath.isEmpty()) return null

        val fileInfo = dataSource.openFileChannel(shareId, cleanPath) ?: return null
        fileInfo.use { info ->
            val cacheKey = buildCacheKey(shareId, cleanPath, info.sizeBytes, info.lastModified, trackNumber)
            val cacheFile = File(cacheDir, "$cacheKey.vtt")
            if (cacheFile.exists()) {
                return runCatching { cacheFile.readText(Charsets.UTF_8) }.getOrNull()
            }

            val lock = extractionLocks.computeIfAbsent(cacheKey) { Any() }
            synchronized(lock) {
                if (cacheFile.exists()) {
                    return runCatching { cacheFile.readText(Charsets.UTF_8) }.getOrNull()
                }

                val ext = info.name.substringAfterLast('.', "").lowercase()
                val vttText = when {
                    isMatroska(info.channel, ext) -> {
                        MkvSubtitleExtractor.extractTrackToWebVtt(info.channel, info.sizeBytes, trackNumber)
                    }
                    ext in MP4_EXTENSIONS -> {
                        extractMp4TrackToWebVtt(info, trackNumber)
                    }
                    else -> null
                } ?: return null

                runCatching {
                    val tmpFile = File(cacheDir, "$cacheKey.tmp")
                    tmpFile.writeText(vttText, Charsets.UTF_8)
                    if (!tmpFile.renameTo(cacheFile)) {
                        cacheFile.writeText(vttText, Charsets.UTF_8)
                        tmpFile.delete()
                    }
                    pruneCacheIfNeeded()
                }
                return vttText
            }
        }
    }

    private fun isMatroska(channel: java.nio.channels.FileChannel, ext: String): Boolean {
        if (ext == "mkv" || ext == "webm") return true
        return runCatching {
            channel.position(0L)
            val bb = ByteBuffer.allocate(4)
            val read = channel.read(bb)
            channel.position(0L)
            read == 4 &&
                bb.get(0) == 0x1A.toByte() &&
                bb.get(1) == 0x45.toByte() &&
                bb.get(2) == 0xDF.toByte() &&
                bb.get(3) == 0xA3.toByte()
        }.getOrDefault(false)
    }

    private fun inspectMp4Tracks(info: ResolvedFileInfo): List<com.orbitfiles.app.domain.engine.EmbeddedSubtitleTrack> {
        val extractor = MediaExtractor()
        return try {
            val fd = info.fileDescriptor ?: return emptyList()
            extractor.setDataSource(fd)
            val tracks = mutableListOf<com.orbitfiles.app.domain.engine.EmbeddedSubtitleTrack>()
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty().lowercase()
                if (mime in SUPPORTED_MP4_SUB_MIMES) {
                    val lang = runCatching { fmt.getString(MediaFormat.KEY_LANGUAGE) }.getOrNull().orEmpty()
                    tracks += com.orbitfiles.app.domain.engine.EmbeddedSubtitleTrack(
                        trackNumber = i,
                        name = "",
                        language = lang.ifBlank { "und" },
                        codecId = shortCodecName(mime),
                        isDefault = tracks.isEmpty(),
                        isForced = false,
                        isZlibCompressed = false
                    )
                }
            }
            tracks
        } catch (_: Throwable) {
            emptyList()
        } finally {
            runCatching { extractor.release() }
        }
    }

    private fun extractMp4TrackToWebVtt(info: ResolvedFileInfo, trackIndex: Int): String? {
        val extractor = MediaExtractor()
        return try {
            val fd = info.fileDescriptor ?: return null
            extractor.setDataSource(fd)
            if (trackIndex !in 0 until extractor.trackCount) return null
            val fmt = extractor.getTrackFormat(trackIndex)
            val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty().lowercase()
            if (mime !in SUPPORTED_MP4_SUB_MIMES) return null

            extractor.selectTrack(trackIndex)
            val rawCues = mutableListOf<Pair<Long, String>>()
            val buf = ByteBuffer.allocate(256 * 1024)
            while (true) {
                buf.clear()
                val sampleSize = extractor.readSampleData(buf, 0)
                if (sampleSize < 0) break
                val startMs = (extractor.sampleTime / 1000L).coerceAtLeast(0L)
                val bytes = ByteArray(sampleSize)
                buf.position(0)
                buf.get(bytes, 0, sampleSize)

                val text = when {
                    mime.contains("tx3g") || mime.contains("3gpp") -> parseTx3gSample(bytes)
                    else -> String(bytes, Charsets.UTF_8).trim()
                }
                rawCues += startMs to text
                extractor.advance()
            }

            val sb = StringBuilder("WEBVTT\n\n")
            for (i in rawCues.indices) {
                val (startMs, text) = rawCues[i]
                if (text.isBlank()) continue
                val nextMs = rawCues.getOrNull(i + 1)?.first
                val endMs = if (nextMs != null && nextMs > startMs) minOf(nextMs, startMs + 6000L) else startMs + 4000L
                sb.append(formatVttTs(startMs))
                    .append(" --> ")
                    .append(formatVttTs(endMs))
                    .append('\n')
                    .append(text.replace("-->", "->"))
                    .append("\n\n")
            }
            sb.toString()
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { extractor.release() }
        }
    }

    private fun parseTx3gSample(bytes: ByteArray): String {
        if (bytes.size < 2) return ""
        val len = ((bytes[0].toInt() and 0xFF) shl 8) or (bytes[1].toInt() and 0xFF)
        if (len <= 0 || 2 + len > bytes.size) return ""
        return String(bytes, 2, len, Charsets.UTF_8).trim()
    }

    private fun formatVttTs(ms: Long): String {
        val c = ms.coerceAtLeast(0L)
        return String.format(
            "%02d:%02d:%02d.%03d",
            c / 3_600_000L,
            (c % 3_600_000L) / 60_000L,
            (c % 60_000L) / 1_000L,
            c % 1_000L
        )
    }

    private fun buildEmbeddedTrackUrl(shareId: String, cleanPath: String, trackNumber: Int): String =
        "/api/subtitles/track?shareId=${ServerFileEntry.urlEncode(shareId)}&path=${ServerFileEntry.urlEncode(cleanPath)}&track=$trackNumber"

    private fun buildFriendlyLabel(name: String, language: String, trackNumber: Int, isForced: Boolean): String {
        val langReadable = mapLanguageName(language)
        val base = when {
            name.isNotBlank() && langReadable.isNotBlank() && !name.contains(langReadable, ignoreCase = true) ->
                "$langReadable · $name"
            name.isNotBlank() -> name
            langReadable.isNotBlank() -> langReadable
            else -> "Track $trackNumber"
        }
        return if (isForced) "$base (Forced)" else base
    }

    private fun shortCodecName(codec: String): String {
        val c = codec.uppercase()
        return when {
            c.contains("ASS") || c.contains("SSA") -> "ASS"
            c.contains("WEBVTT") || c.contains("VTT") -> "VTT"
            c.contains("UTF8") || c.contains("SUBRIP") -> "SRT"
            c.contains("TX3G") -> "TX3G"
            else -> c.substringAfterLast('/')
        }
    }

    private fun mapLanguageName(code: String): String {
        val clean = code.trim().lowercase().substringBefore('-')
        if (clean.isEmpty() || clean == "und") return ""
        return LANGUAGE_NAMES[clean] ?: code.uppercase()
    }

    private fun buildCacheKey(shareId: String, cleanPath: String, size: Long, lastModified: Long, track: Int): String {
        val raw = "$shareId|$cleanPath|$size|$lastModified|$track"
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }.take(32)
    }

    private fun pruneCacheIfNeeded() {
        val files = cacheDir.listFiles { f -> f.isFile && f.name.endsWith(".vtt") } ?: return
        if (files.size <= MAX_CACHE_FILES) {
            val totalSize = files.sumOf { it.length() }
            if (totalSize <= MAX_CACHE_BYTES) return
        }
        val sortedOldestFirst = files.sortedBy { it.lastModified() }
        var remainingCount = sortedOldestFirst.size
        var remainingBytes = sortedOldestFirst.sumOf { it.length() }
        for (f in sortedOldestFirst) {
            if (remainingCount <= MAX_CACHE_FILES && remainingBytes <= MAX_CACHE_BYTES) break
            val len = f.length()
            if (f.delete()) {
                remainingCount--
                remainingBytes -= len
            }
        }
    }

    companion object {
        private const val MAX_CACHE_FILES = 100
        private const val MAX_CACHE_BYTES = 30L * 1024L * 1024L

        private val MP4_EXTENSIONS = setOf("mp4", "m4v", "mov")
        private val SUPPORTED_MP4_SUB_MIMES = setOf(
            "text/vtt",
            "application/x-subrip",
            "text/x-ssa",
            "application/x-quicktime-tx3g",
            "text/3gpp-tt"
        )

        private val LANGUAGE_NAMES = mapOf(
            "en" to "English", "eng" to "English", "english" to "English",
            "es" to "Spanish", "spa" to "Spanish", "spanish" to "Spanish",
            "fr" to "French", "fra" to "French", "fre" to "French", "french" to "French",
            "de" to "German", "deu" to "German", "ger" to "German", "german" to "German",
            "ja" to "Japanese", "jpn" to "Japanese", "japanese" to "Japanese",
            "ko" to "Korean", "kor" to "Korean", "korean" to "Korean",
            "hi" to "Hindi", "hin" to "Hindi", "hindi" to "Hindi",
            "ta" to "Tamil", "tam" to "Tamil", "tamil" to "Tamil",
            "te" to "Telugu", "tel" to "Telugu", "telugu" to "Telugu",
            "ml" to "Malayalam", "mal" to "Malayalam", "malayalam" to "Malayalam",
            "kn" to "Kannada", "kan" to "Kannada",
            "zh" to "Chinese", "chi" to "Chinese", "zho" to "Chinese", "chinese" to "Chinese",
            "ar" to "Arabic", "ara" to "Arabic",
            "pt" to "Portuguese", "por" to "Portuguese",
            "ru" to "Russian", "rus" to "Russian",
            "it" to "Italian", "ita" to "Italian",
            "nl" to "Dutch", "nld" to "Dutch", "dut" to "Dutch",
            "tr" to "Turkish", "tur" to "Turkish",
            "vi" to "Vietnamese", "vie" to "Vietnamese",
            "th" to "Thai", "tha" to "Thai",
            "id" to "Indonesian", "ind" to "Indonesian"
        )
    }
}
