package com.orbitfiles.app.domain.engine

sealed interface ByteRangeResult {
    data class FullContent(val totalLength: Long) : ByteRangeResult
    data class Partial(val start: Long, val end: Long, val totalLength: Long) : ByteRangeResult {
        val contentLength: Long get() = end - start + 1L
    }
    data class Unsatisfiable(val totalLength: Long) : ByteRangeResult
}

/**
 * RFC 7233 single byte-range parser supporting closed (`bytes=0-1023`),
 * open (`bytes=1024-`), and suffix (`bytes=-512`) specifications.
 */
object HttpRangeParser {

    fun parse(rangeHeader: String?, totalLength: Long): ByteRangeResult {
        if (rangeHeader.isNullOrBlank()) {
            return ByteRangeResult.FullContent(totalLength)
        }
        val trimmed = rangeHeader.trim()
        if (!trimmed.startsWith("bytes=", ignoreCase = true)) {
            return ByteRangeResult.Unsatisfiable(totalLength)
        }
        if (totalLength <= 0L) {
            return ByteRangeResult.Unsatisfiable(0L)
        }

        val spec = trimmed.substring(6).trim()
        // Reject multi-range requests or empty specs conservatively
        if (spec.isEmpty() || spec.contains(',')) {
            return ByteRangeResult.Unsatisfiable(totalLength)
        }

        val dashIdx = spec.indexOf('-')
        if (dashIdx < 0) {
            return ByteRangeResult.Unsatisfiable(totalLength)
        }

        val startStr = spec.substring(0, dashIdx).trim()
        val endStr = spec.substring(dashIdx + 1).trim()

        // Suffix range: bytes=-<suffixLength>
        if (startStr.isEmpty()) {
            val suffixLen = endStr.toLongOrNull()
            if (suffixLen == null || suffixLen <= 0L) {
                return ByteRangeResult.Unsatisfiable(totalLength)
            }
            val start = (totalLength - suffixLen).coerceAtLeast(0L)
            val end = totalLength - 1L
            return ByteRangeResult.Partial(start, end, totalLength)
        }

        val start = startStr.toLongOrNull() ?: return ByteRangeResult.Unsatisfiable(totalLength)
        if (start < 0L || start >= totalLength) {
            return ByteRangeResult.Unsatisfiable(totalLength)
        }

        val end = if (endStr.isEmpty()) {
            totalLength - 1L
        } else {
            val parsedEnd = endStr.toLongOrNull() ?: return ByteRangeResult.Unsatisfiable(totalLength)
            if (parsedEnd < start) {
                return ByteRangeResult.Unsatisfiable(totalLength)
            }
            parsedEnd.coerceAtMost(totalLength - 1L)
        }

        return ByteRangeResult.Partial(start, end, totalLength)
    }
}
