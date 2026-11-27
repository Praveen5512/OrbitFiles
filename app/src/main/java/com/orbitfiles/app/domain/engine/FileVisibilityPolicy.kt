package com.orbitfiles.app.domain.engine

/**
 * Pure-Kotlin visibility policy that keeps hidden dot-entries, vital OS/OEM metadata folders,
 * and the Android system directory out of user-facing file listings and searches.
 */
object FileVisibilityPolicy {

    private val PROTECTED_SYSTEM_NAMES = setOf(
        "lost.dir",
        "system volume information",
        "\$recycle.bin",
        "thumbs.db",
        "desktop.ini",
        ".ds_store"
    )

    private val STORAGE_ANDROID_REGEX = Regex(
        "^/(?:storage/emulated/\\d+|storage/[^/]+|sdcard)/android(?:/.*)?$"
    )

    fun isAndroidSystemFolder(path: String): Boolean {
        val normalized = normalizePath(path)
        if (normalized.isEmpty()) return false
        return STORAGE_ANDROID_REGEX.matches(normalized) ||
            normalized.endsWith("/android/data") ||
            normalized.contains("/android/data/") ||
            normalized.endsWith("/android/obb") ||
            normalized.contains("/android/obb/") ||
            normalized.endsWith("/android/media") ||
            normalized.contains("/android/media/")
    }

    fun isHiddenOrProtected(
        path: String,
        name: String = path.replace('\\', '/').trimEnd('/').substringAfterLast('/')
    ): Boolean {
        val trimmedName = name.trim()
        if (trimmedName.startsWith(".")) return true
        if (trimmedName.lowercase() in PROTECTED_SYSTEM_NAMES) return true

        val normalized = normalizePath(path)
        if (normalized.isEmpty()) return false
        val segments = normalized.split('/')
        if (segments.any { it.startsWith(".") && it != "." && it != ".." }) return true
        if (segments.any { it in PROTECTED_SYSTEM_NAMES }) return true

        return isAndroidSystemFolder(normalized)
    }

    private fun normalizePath(path: String): String {
        val cleaned = path.replace('\\', '/').trim().lowercase()
        return if (cleaned.length > 1) cleaned.trimEnd('/') else cleaned
    }
}
