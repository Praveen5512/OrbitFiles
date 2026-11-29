package com.orbitfiles.app.domain.engine

data class SubtitleCue(
    val startMs: Long,
    val endMs: Long,
    val text: String
)

/**
 * Pure-Kotlin parser for WebVTT and SRT subtitles used by the native Phonofilm player.
 */
object SubtitleCueParser {

    private val TIME_LINE_REGEX = Regex(
        """^\s*(?:(\d{1,3}):)?(\d{1,2}):(\d{2})[.,](\d{1,3})\s*-->\s*(?:(\d{1,3}):)?(\d{1,2}):(\d{2})[.,](\d{1,3}).*$"""
    )
    private val HTML_TAG_REGEX = Regex("""</?[A-Za-z][^>]*>""")
    private val ASS_TAG_REGEX = Regex("""\{[^}]*\}""")

    fun parse(raw: String): List<SubtitleCue> {
        if (raw.isBlank()) return emptyList()
        val normalized = raw
            .removePrefix("\uFEFF")
            .replace("\r\n", "\n")
            .replace('\r', '\n')

        val cues = mutableListOf<SubtitleCue>()
        val blocks = normalized.split(Regex("""\n{2,}"""))
        for (block in blocks) {
            val lines = block.lines().map { it.trimEnd() }.filter { it.isNotBlank() }
            if (lines.isEmpty()) continue
            val firstUpper = lines[0].trim().uppercase()
            if (firstUpper.startsWith("WEBVTT") || firstUpper.startsWith("NOTE") || firstUpper.startsWith("STYLE")) {
                continue
            }

            val timeIdx = lines.indexOfFirst { TIME_LINE_REGEX.matches(it) }
            if (timeIdx < 0) continue
            val match = TIME_LINE_REGEX.matchEntire(lines[timeIdx]) ?: continue

            val startMs = parseTimestampMs(
                hours = match.groupValues[1],
                minutes = match.groupValues[2],
                seconds = match.groupValues[3],
                millis = match.groupValues[4]
            )
            val endMs = parseTimestampMs(
                hours = match.groupValues[5],
                minutes = match.groupValues[6],
                seconds = match.groupValues[7],
                millis = match.groupValues[8]
            )
            if (endMs <= startMs) continue

            val textLines = lines.drop(timeIdx + 1)
                .joinToString("\n")
                .replace("\\N", "\n")
                .replace("\\n", "\n")
                .let { HTML_TAG_REGEX.replace(it, "") }
                .let { ASS_TAG_REGEX.replace(it, "") }
                .trim()

            if (textLines.isNotEmpty()) {
                cues += SubtitleCue(startMs = startMs, endMs = endMs, text = textLines)
            }
        }
        return cues.sortedBy { it.startMs }
    }

    fun activeTextAt(cues: List<SubtitleCue>, positionMs: Long): String? {
        if (cues.isEmpty() || positionMs < 0L) return null
        val active = cues.filter { positionMs in it.startMs..it.endMs }
        if (active.isEmpty()) return null
        return active.joinToString("\n") { it.text }
    }

    private fun parseTimestampMs(
        hours: String,
        minutes: String,
        seconds: String,
        millis: String
    ): Long {
        val h = hours.toLongOrNull() ?: 0L
        val m = minutes.toLongOrNull() ?: 0L
        val s = seconds.toLongOrNull() ?: 0L
        val ms = millis.padEnd(3, '0').take(3).toLongOrNull() ?: 0L
        return ((h * 3600L) + (m * 60L) + s) * 1000L + ms
    }
}
