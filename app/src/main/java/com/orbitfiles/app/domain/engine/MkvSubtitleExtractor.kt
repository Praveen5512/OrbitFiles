package com.orbitfiles.app.domain.engine

import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.util.zip.Inflater

data class EmbeddedSubtitleTrack(
    val trackNumber: Int,
    val name: String,
    val language: String,
    val codecId: String,
    val isDefault: Boolean,
    val isForced: Boolean,
    val isZlibCompressed: Boolean
)

/**
 * Pure-Kotlin Matroska (MKV / WebM) subtitle inspector and extractor.
 * Jumps directly over video/audio frames via FileChannel seeking so multi-GB MKV
 * inspection finishes in milliseconds and subtitle extraction uses minimal memory.
 */
object MkvSubtitleExtractor {

    private const val ID_EBML = 0x1A45DFA3L
    private const val ID_SEGMENT = 0x18538067L
    private const val ID_SEEK_HEAD = 0x114D9B74L
    private const val ID_SEEK = 0x4DBBL
    private const val ID_SEEK_ID = 0x53ABL
    private const val ID_SEEK_POSITION = 0x53ACL
    private const val ID_INFO = 0x1549A966L
    private const val ID_TIMECODE_SCALE = 0x2AD7B1L
    private const val ID_TRACKS = 0x1654AE6BL
    private const val ID_TRACK_ENTRY = 0xAEL
    private const val ID_TRACK_NUMBER = 0xD7L
    private const val ID_TRACK_TYPE = 0x83L
    private const val ID_FLAG_DEFAULT = 0x88L
    private const val ID_FLAG_FORCED = 0x55AAL
    private const val ID_NAME = 0x536EL
    private const val ID_LANGUAGE = 0x22B59CL
    private const val ID_LANGUAGE_BCP47 = 0x22B59DL
    private const val ID_CODEC_ID = 0x86L
    private const val ID_CONTENT_ENCODINGS = 0x6D80L
    private const val ID_CONTENT_ENCODING = 0x6240L
    private const val ID_CONTENT_COMPRESSION = 0x5034L
    private const val ID_CONTENT_COMP_ALGO = 0x4254L
    private const val ID_CLUSTER = 0x1F43B675L
    private const val ID_CLUSTER_TIMESTAMP = 0xE7L
    private const val ID_BLOCK_GROUP = 0xA0L
    private const val ID_BLOCK = 0xA1L
    private const val ID_BLOCK_DURATION = 0x9BL
    private const val ID_SIMPLE_BLOCK = 0xA3L

    private const val ID_CUES = 0x1C53BB6BL
    private const val ID_TAGS = 0x1254C367L
    private const val ID_ATTACHMENTS = 0x1941A469L
    private const val ID_CHAPTERS = 0x1043A770L

    private const val TRACK_TYPE_SUBTITLE = 17
    private const val UNKNOWN_SIZE = -2L
    private const val DEFAULT_CUE_DURATION_MS = 4000L
    private const val MAX_INFLATED_CUE_BYTES = 512 * 1024

    private val SUPPORTED_TEXT_CODECS = setOf(
        "S_TEXT/UTF8",
        "S_TEXT/WEBVTT",
        "S_TEXT/ASS",
        "S_TEXT/SSA"
    )

    private val ASS_OVERRIDE_REGEX = Regex("""\{[^}]*\}""")
    private val SRT_TIMESTAMP_REGEX = Regex("""(\d{1,2}:\d{2}:\d{2}),(\d{3})""")

    private data class SubtitleCue(
        val startMs: Long,
        val endMs: Long,
        val text: String
    )

    data class InspectionResult(
        val timecodeScaleNs: Long,
        val tracks: List<EmbeddedSubtitleTrack>
    )

    fun inspectTracks(channel: FileChannel, fileSize: Long): InspectionResult {
        if (fileSize <= 12L) return InspectionResult(1_000_000L, emptyList())
        val reader = BufferedChannelReader(channel, fileSize)
        reader.seek(0L)

        val headerId = reader.readElementId()
        if (headerId != ID_EBML) return InspectionResult(1_000_000L, emptyList())
        val headerSize = reader.readVintDataSize()
        if (headerSize < 0L) return InspectionResult(1_000_000L, emptyList())
        reader.seek(reader.position + headerSize)

        val seg = findSegmentStart(reader, fileSize) ?: return InspectionResult(1_000_000L, emptyList())
        val (segmentDataStart, segmentEnd) = seg

        var timecodeScaleNs = 1_000_000L
        var tracks: List<EmbeddedSubtitleTrack>? = null
        var infoSeen = false
        val seekOffsets = mutableMapOf<Long, Long>()

        reader.seek(segmentDataStart)
        while (reader.position < segmentEnd) {
            val id = reader.readElementId()
            if (id < 0L) break
            val size = reader.readVintDataSize()
            if (size == -1L) break
            val payloadStart = reader.position
            val nextElem = if (size == UNKNOWN_SIZE) segmentEnd else (payloadStart + size).coerceAtMost(segmentEnd)

            when (id) {
                ID_INFO -> {
                    timecodeScaleNs = parseInfo(reader, nextElem)
                    infoSeen = true
                }
                ID_TRACKS -> {
                    tracks = parseTracks(reader, nextElem)
                }
                ID_SEEK_HEAD -> {
                    parseSeekHead(reader, nextElem, seekOffsets)
                }
                ID_CLUSTER -> {
                    // Do not scan through multi-GB clusters when inspecting headers
                    break
                }
            }
            reader.seek(nextElem)
        }

        if (!infoSeen) {
            seekOffsets[ID_INFO]?.let { relOffset ->
                val absPos = segmentDataStart + relOffset
                if (absPos in segmentDataStart until segmentEnd) {
                    reader.seek(absPos)
                    if (reader.readElementId() == ID_INFO) {
                        val size = reader.readVintDataSize()
                        if (size > 0L) {
                            timecodeScaleNs = parseInfo(reader, (reader.position + size).coerceAtMost(segmentEnd))
                        }
                    }
                }
            }
        }

        if (tracks == null) {
            seekOffsets[ID_TRACKS]?.let { relOffset ->
                val absPos = segmentDataStart + relOffset
                if (absPos in segmentDataStart until segmentEnd) {
                    reader.seek(absPos)
                    if (reader.readElementId() == ID_TRACKS) {
                        val size = reader.readVintDataSize()
                        if (size > 0L) {
                            tracks = parseTracks(reader, (reader.position + size).coerceAtMost(segmentEnd))
                        }
                    }
                }
            }
        }

        return InspectionResult(timecodeScaleNs, tracks.orEmpty())
    }

    fun extractTrackToWebVtt(channel: FileChannel, fileSize: Long, targetTrackNumber: Int): String? {
        val inspection = inspectTracks(channel, fileSize)
        val track = inspection.tracks.firstOrNull { it.trackNumber == targetTrackNumber } ?: return null
        val scaleNs = inspection.timecodeScaleNs

        val reader = BufferedChannelReader(channel, fileSize)
        reader.seek(0L)
        if (reader.readElementId() != ID_EBML) return null
        val headerSize = reader.readVintDataSize()
        if (headerSize < 0L) return null
        reader.seek(reader.position + headerSize)

        val seg = findSegmentStart(reader, fileSize) ?: return null
        val (segmentDataStart, segmentEnd) = seg

        val cues = ArrayList<SubtitleCue>(512)
        reader.seek(segmentDataStart)
        while (reader.position < segmentEnd) {
            val id = reader.readElementId()
            if (id < 0L) break
            val size = reader.readVintDataSize()
            if (size == -1L) break
            val payloadStart = reader.position
            val nextElem = if (size == UNKNOWN_SIZE) segmentEnd else (payloadStart + size).coerceAtMost(segmentEnd)

            if (id == ID_CLUSTER) {
                val stoppedAtTopLevel = parseClusterForTrack(
                    reader = reader,
                    clusterEnd = nextElem,
                    unknownClusterSize = size == UNKNOWN_SIZE,
                    targetTrack = track,
                    scaleNs = scaleNs,
                    cues = cues
                )
                if (stoppedAtTopLevel != null) {
                    reader.seek(stoppedAtTopLevel)
                    continue
                }
            }
            reader.seek(nextElem)
        }

        return formatCuesAsWebVtt(cues)
    }

    fun srtToWebVtt(srt: String): String {
        val normalized = srt.removePrefix("\uFEFF")
            .replace("\r\n", "\n")
            .replace('\r', '\n')
        val converted = SRT_TIMESTAMP_REGEX.replace(normalized) { match ->
            "${match.groupValues[1]}.${match.groupValues[2]}"
        }
        return "WEBVTT\n\n$converted"
    }

    private fun findSegmentStart(reader: BufferedChannelReader, fileSize: Long): Pair<Long, Long>? {
        while (reader.position < fileSize) {
            val id = reader.readElementId()
            if (id < 0L) return null
            val size = reader.readVintDataSize()
            if (size == -1L) return null
            val dataStart = reader.position
            val end = if (size == UNKNOWN_SIZE) fileSize else (dataStart + size).coerceAtMost(fileSize)
            if (id == ID_SEGMENT) {
                return dataStart to end
            }
            reader.seek(end)
        }
        return null
    }

    private fun parseSeekHead(
        reader: BufferedChannelReader,
        end: Long,
        outOffsets: MutableMap<Long, Long>
    ) {
        while (reader.position < end) {
            val id = reader.readElementId()
            if (id < 0L) break
            val size = reader.readVintDataSize()
            if (size < 0L) break
            val elemEnd = (reader.position + size).coerceAtMost(end)
            if (id == ID_SEEK) {
                var seekId: Long? = null
                var seekPos: Long? = null
                while (reader.position < elemEnd) {
                    val cid = reader.readElementId()
                    if (cid < 0L) break
                    val csize = reader.readVintDataSize()
                    if (csize < 0L) break
                    val cEnd = (reader.position + csize).coerceAtMost(elemEnd)
                    when (cid) {
                        ID_SEEK_ID -> seekId = reader.readUnsignedInt(csize.toInt())
                        ID_SEEK_POSITION -> seekPos = reader.readUnsignedInt(csize.toInt())
                    }
                    reader.seek(cEnd)
                }
                if (seekId != null && seekPos != null) {
                    outOffsets[seekId] = seekPos
                }
            }
            reader.seek(elemEnd)
        }
    }

    private fun parseInfo(reader: BufferedChannelReader, end: Long): Long {
        var timecodeScaleNs = 1_000_000L
        while (reader.position < end) {
            val id = reader.readElementId()
            if (id < 0L) break
            val size = reader.readVintDataSize()
            if (size < 0L) break
            val elemEnd = (reader.position + size).coerceAtMost(end)
            if (id == ID_TIMECODE_SCALE && size in 1..8) {
                val parsed = reader.readUnsignedInt(size.toInt())
                if (parsed > 0L) timecodeScaleNs = parsed
            }
            reader.seek(elemEnd)
        }
        return timecodeScaleNs
    }

    private fun parseTracks(reader: BufferedChannelReader, end: Long): List<EmbeddedSubtitleTrack> {
        val result = mutableListOf<EmbeddedSubtitleTrack>()
        while (reader.position < end) {
            val id = reader.readElementId()
            if (id < 0L) break
            val size = reader.readVintDataSize()
            if (size < 0L) break
            val elemEnd = (reader.position + size).coerceAtMost(end)
            if (id == ID_TRACK_ENTRY) {
                parseTrackEntry(reader, elemEnd)?.let { result += it }
            }
            reader.seek(elemEnd)
        }
        return result
    }

    private fun parseTrackEntry(reader: BufferedChannelReader, end: Long): EmbeddedSubtitleTrack? {
        var trackNum = -1
        var trackType = -1
        var name = ""
        var lang = "und"
        var bcp47 = ""
        var codecId = ""
        var isDefault = true
        var isForced = false
        var isZlib = false

        while (reader.position < end) {
            val id = reader.readElementId()
            if (id < 0L) break
            val size = reader.readVintDataSize()
            if (size < 0L) break
            val elemEnd = (reader.position + size).coerceAtMost(end)

            when (id) {
                ID_TRACK_NUMBER -> if (size in 1..4) trackNum = reader.readUnsignedInt(size.toInt()).toInt()
                ID_TRACK_TYPE -> if (size in 1..4) trackType = reader.readUnsignedInt(size.toInt()).toInt()
                ID_FLAG_DEFAULT -> if (size in 1..4) isDefault = reader.readUnsignedInt(size.toInt()) != 0L
                ID_FLAG_FORCED -> if (size in 1..4) isForced = reader.readUnsignedInt(size.toInt()) != 0L
                ID_NAME -> if (size in 1..2048) name = reader.readUtf8(size.toInt())
                ID_LANGUAGE -> if (size in 1..64) lang = reader.readUtf8(size.toInt()).ifBlank { "und" }
                ID_LANGUAGE_BCP47 -> if (size in 1..64) bcp47 = reader.readUtf8(size.toInt())
                ID_CODEC_ID -> if (size in 1..128) codecId = reader.readUtf8(size.toInt())
                ID_CONTENT_ENCODINGS -> isZlib = hasZlibEncoding(reader, elemEnd)
            }
            reader.seek(elemEnd)
        }

        if (trackType != TRACK_TYPE_SUBTITLE || trackNum <= 0) return null
        val normalizedCodec = codecId.trim().uppercase()
        if (normalizedCodec !in SUPPORTED_TEXT_CODECS) return null

        return EmbeddedSubtitleTrack(
            trackNumber = trackNum,
            name = name.trim(),
            language = bcp47.ifBlank { lang }.trim(),
            codecId = normalizedCodec,
            isDefault = isDefault,
            isForced = isForced,
            isZlibCompressed = isZlib
        )
    }

    private fun hasZlibEncoding(reader: BufferedChannelReader, end: Long): Boolean {
        while (reader.position < end) {
            val id = reader.readElementId()
            if (id < 0L) break
            val size = reader.readVintDataSize()
            if (size < 0L) break
            val elemEnd = (reader.position + size).coerceAtMost(end)
            if (id == ID_CONTENT_ENCODING) {
                while (reader.position < elemEnd) {
                    val cid = reader.readElementId()
                    if (cid < 0L) break
                    val csize = reader.readVintDataSize()
                    if (csize < 0L) break
                    val cEnd = (reader.position + csize).coerceAtMost(elemEnd)
                    if (cid == ID_CONTENT_COMPRESSION) {
                        var algo = 0L // 0 = zlib in EBML spec default
                        while (reader.position < cEnd) {
                            val aid = reader.readElementId()
                            if (aid < 0L) break
                            val asize = reader.readVintDataSize()
                            if (asize < 0L) break
                            val aEnd = (reader.position + asize).coerceAtMost(cEnd)
                            if (aid == ID_CONTENT_COMP_ALGO && asize in 1..4) {
                                algo = reader.readUnsignedInt(asize.toInt())
                            }
                            reader.seek(aEnd)
                        }
                        if (algo == 0L) return true
                    }
                    reader.seek(cEnd)
                }
            }
            reader.seek(elemEnd)
        }
        return false
    }

    /**
     * Scans a single Cluster for cues belonging to [targetTrack].
     * Returns the absolute file position of the next top-level Segment element when
     * [unknownClusterSize] is true and another top-level element is encountered.
     */
    private fun parseClusterForTrack(
        reader: BufferedChannelReader,
        clusterEnd: Long,
        unknownClusterSize: Boolean,
        targetTrack: EmbeddedSubtitleTrack,
        scaleNs: Long,
        cues: MutableList<SubtitleCue>
    ): Long? {
        var clusterTs = 0L
        while (reader.position < clusterEnd) {
            val elemStart = reader.position
            val id = reader.readElementId()
            if (id < 0L) break
            if (unknownClusterSize && isTopLevelSegmentElement(id)) {
                return elemStart
            }
            val size = reader.readVintDataSize()
            if (size < 0L) break
            val elemEnd = (reader.position + size).coerceAtMost(clusterEnd)

            when (id) {
                ID_CLUSTER_TIMESTAMP -> {
                    if (size in 1..8) clusterTs = reader.readUnsignedInt(size.toInt())
                }
                ID_SIMPLE_BLOCK -> {
                    readBlockIfMatches(reader, elemEnd, targetTrack, clusterTs, scaleNs, durationMs = -1L)?.let {
                        cues += it
                    }
                }
                ID_BLOCK_GROUP -> {
                    var blockStartMs = -1L
                    var blockText: String? = null
                    var blockDurationMs = -1L

                    while (reader.position < elemEnd) {
                        val cid = reader.readElementId()
                        if (cid < 0L) break
                        val csize = reader.readVintDataSize()
                        if (csize < 0L) break
                        val cEnd = (reader.position + csize).coerceAtMost(elemEnd)

                        when (cid) {
                            ID_BLOCK -> {
                                val parsed = readBlockIfMatches(reader, cEnd, targetTrack, clusterTs, scaleNs, durationMs = -1L)
                                if (parsed == null) {
                                    // Non-matching track in BlockGroup: skip remaining BlockGroup children immediately
                                    break
                                }
                                blockStartMs = parsed.startMs
                                blockText = parsed.text
                            }
                            ID_BLOCK_DURATION -> {
                                if (csize in 1..8) {
                                    val rawDur = reader.readUnsignedInt(csize.toInt())
                                    blockDurationMs = (rawDur * scaleNs) / 1_000_000L
                                }
                            }
                        }
                        reader.seek(cEnd)
                    }

                    if (blockText != null && blockStartMs >= 0L) {
                        val resolvedEnd = if (blockDurationMs > 0L) blockStartMs + blockDurationMs else -1L
                        cues += SubtitleCue(blockStartMs, resolvedEnd, blockText)
                    }
                }
            }
            reader.seek(elemEnd)
        }
        return null
    }

    private fun isTopLevelSegmentElement(id: Long): Boolean = when (id) {
        ID_CLUSTER, ID_CUES, ID_TRACKS, ID_INFO, ID_SEEK_HEAD, ID_TAGS, ID_ATTACHMENTS, ID_CHAPTERS -> true
        else -> false
    }

    private fun readBlockIfMatches(
        reader: BufferedChannelReader,
        blockEnd: Long,
        targetTrack: EmbeddedSubtitleTrack,
        clusterTs: Long,
        scaleNs: Long,
        durationMs: Long
    ): SubtitleCue? {
        val trackNum = reader.readVintDataSize()
        if (trackNum != targetTrack.trackNumber.toLong()) return null
        if (reader.position + 3L > blockEnd) return null

        val relTs = reader.readSignedInt16()
        reader.readByte() // flags (keyframe/lacing)

        val remaining = (blockEnd - reader.position).toInt()
        if (remaining <= 0) return null
        val rawBytes = reader.readBytes(remaining) ?: return null
        val bytes = if (targetTrack.isZlibCompressed) {
            inflateZlib(rawBytes) ?: return null
        } else {
            rawBytes
        }

        val rawText = String(bytes, Charsets.UTF_8)
        val formatted = formatCueText(rawText, targetTrack.codecId) ?: return null
        val startMs = (((clusterTs + relTs) * scaleNs) / 1_000_000L).coerceAtLeast(0L)
        return SubtitleCue(startMs = startMs, endMs = durationMs, text = formatted)
    }

    private fun formatCueText(raw: String, codecId: String): String? {
        val cleaned = when (codecId) {
            "S_TEXT/ASS", "S_TEXT/SSA" -> extractAssDialogueText(raw)
            else -> raw
        }
        val normalized = cleaned
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .replace("-->", "->")
            .trim()
        return normalized.takeIf { it.isNotEmpty() }
    }

    private fun extractAssDialogueText(raw: String): String {
        val parts = raw.split(',', limit = 9)
        val dialogue = when {
            parts.size >= 9 -> parts[8]
            raw.startsWith("Dialogue:", ignoreCase = true) -> raw.substringAfter(':', raw)
            else -> raw
        }
        return ASS_OVERRIDE_REGEX.replace(dialogue, "")
            .replace("\\N", "\n")
            .replace("\\n", "\n")
            .replace("\\h", " ")
    }

    private fun inflateZlib(compressed: ByteArray): ByteArray? {
        val inflater = Inflater(false)
        return try {
            inflater.setInput(compressed)
            val out = java.io.ByteArrayOutputStream()
            val buf = ByteArray(4096)
            var total = 0
            while (!inflater.finished() && total < MAX_INFLATED_CUE_BYTES) {
                val count = inflater.inflate(buf)
                if (count == 0) {
                    if (inflater.needsInput() || inflater.needsDictionary()) break
                } else {
                    out.write(buf, 0, count)
                    total += count
                }
            }
            out.toByteArray()
        } catch (_: Throwable) {
            null
        } finally {
            inflater.end()
        }
    }

    private fun formatCuesAsWebVtt(rawCues: List<SubtitleCue>): String {
        if (rawCues.isEmpty()) return "WEBVTT\n\n"
        val sorted = rawCues.sortedBy { it.startMs }
        val sb = StringBuilder(sorted.size * 64 + 16)
        sb.append("WEBVTT\n\n")
        for (i in sorted.indices) {
            val cue = sorted[i]
            val start = cue.startMs
            val nextStart = sorted.getOrNull(i + 1)?.startMs
            val end = when {
                cue.endMs > start -> cue.endMs
                nextStart != null && nextStart > start -> minOf(nextStart, start + DEFAULT_CUE_DURATION_MS)
                else -> start + DEFAULT_CUE_DURATION_MS
            }
            sb.append(formatVttTime(start))
                .append(" --> ")
                .append(formatVttTime(end))
                .append('\n')
                .append(cue.text)
                .append("\n\n")
        }
        return sb.toString()
    }

    private fun formatVttTime(ms: Long): String {
        val clamped = ms.coerceAtLeast(0L)
        val hours = clamped / 3_600_000L
        val minutes = (clamped % 3_600_000L) / 60_000L
        val seconds = (clamped % 60_000L) / 1_000L
        val millis = clamped % 1_000L
        return String.format("%02d:%02d:%02d.%03d", hours, minutes, seconds, millis)
    }

    private class BufferedChannelReader(
        private val channel: FileChannel,
        private val fileSize: Long
    ) {
        private val buf = ByteArray(64 * 1024)
        private val byteBuffer = ByteBuffer.wrap(buf)
        private var bufStartPos = 0L
        private var bufPos = 0
        private var bufLimit = 0

        val position: Long
            get() = bufStartPos + bufPos

        fun seek(offset: Long) {
            val target = offset.coerceIn(0L, fileSize)
            if (target in bufStartPos until (bufStartPos + bufLimit)) {
                bufPos = (target - bufStartPos).toInt()
            } else {
                bufStartPos = target
                bufPos = 0
                bufLimit = 0
                channel.position(target)
            }
        }

        fun readByte(): Int {
            if (bufPos >= bufLimit && !refill()) return -1
            return buf[bufPos++].toInt() and 0xFF
        }

        fun readBytes(count: Int): ByteArray? {
            if (count < 0) return null
            if (count == 0) return ByteArray(0)
            if (position + count > fileSize) return null
            val out = ByteArray(count)
            var written = 0
            while (written < count) {
                if (bufPos >= bufLimit && !refill()) return null
                val avail = bufLimit - bufPos
                val toCopy = minOf(avail, count - written)
                System.arraycopy(buf, bufPos, out, written, toCopy)
                bufPos += toCopy
                written += toCopy
            }
            return out
        }

        fun readElementId(): Long {
            val b0 = readByte()
            if (b0 < 0) return -1L
            var mask = 0x80
            var len = 1
            while (len <= 4 && (b0 and mask) == 0) {
                mask = mask shr 1
                len++
            }
            if (len > 4) return -1L
            var value = b0.toLong()
            for (i in 1 until len) {
                val b = readByte()
                if (b < 0) return -1L
                value = (value shl 8) or b.toLong()
            }
            return value
        }

        fun readVintDataSize(): Long {
            val b0 = readByte()
            if (b0 < 0) return -1L
            var mask = 0x80
            var len = 1
            while (len <= 8 && (b0 and mask) == 0) {
                mask = mask shr 1
                len++
            }
            if (len > 8) return -1L
            var value = (b0 and (mask - 1)).toLong()
            for (i in 1 until len) {
                val b = readByte()
                if (b < 0) return -1L
                value = (value shl 8) or b.toLong()
            }
            val unknownSentinel = if (len == 8) (1L shl 56) - 1L else (1L shl (7 * len)) - 1L
            return if (value == unknownSentinel) UNKNOWN_SIZE else value
        }

        fun readUnsignedInt(len: Int): Long {
            var value = 0L
            for (i in 0 until len) {
                val b = readByte()
                if (b < 0) return value
                value = (value shl 8) or b.toLong()
            }
            return value
        }

        fun readSignedInt16(): Int {
            val b0 = readByte()
            val b1 = readByte()
            if (b0 < 0 || b1 < 0) return 0
            return ((b0 shl 8) or b1).toShort().toInt()
        }

        fun readUtf8(len: Int): String {
            val bytes = readBytes(len) ?: return ""
            var actualLen = bytes.size
            while (actualLen > 0 && bytes[actualLen - 1] == 0.toByte()) {
                actualLen--
            }
            return String(bytes, 0, actualLen, Charsets.UTF_8)
        }

        private fun refill(): Boolean {
            val cur = position
            if (cur >= fileSize) return false
            bufStartPos = cur
            bufPos = 0
            bufLimit = 0
            channel.position(cur)
            byteBuffer.clear()
            val read = channel.read(byteBuffer)
            if (read <= 0) return false
            bufLimit = read
            return true
        }
    }
}
