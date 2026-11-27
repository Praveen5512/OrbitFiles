package com.orbitfiles.app.domain.engine

/**
 * Sanitizes client-supplied relative paths against directory traversal (`..`),
 * null bytes, control characters, and backslash/slash inconsistencies.
 */
object PathSanitizer {

    fun sanitizeRelativePath(raw: String?): String? {
        if (raw == null) return ""
        for (ch in raw) {
            if (ch == '\u0000' || ch.code in 1..0x1F) {
                return null
            }
        }
        val normalized = raw.replace('\\', '/')
        val rawSegments = normalized.split('/')
        val cleanSegments = mutableListOf<String>()
        for (seg in rawSegments) {
            if (seg.isEmpty() || seg == ".") continue
            if (seg == "..") return null
            cleanSegments += seg
        }
        return cleanSegments.joinToString("/")
    }
}
