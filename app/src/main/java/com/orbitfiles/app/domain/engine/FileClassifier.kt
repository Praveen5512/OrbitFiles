package com.orbitfiles.app.domain.engine

import com.orbitfiles.app.domain.model.AutoGroupType
import com.orbitfiles.app.domain.model.FileCategory
import com.orbitfiles.app.domain.model.ScannedFile

object FileClassifier {

    private val imageExtensions = setOf(
        "jpg", "jpeg", "png", "gif", "webp", "heic", "heif", "bmp", "svg", "raw", "dng", "cr2", "arw", "nef"
    )
    private val videoExtensions = setOf(
        "mp4", "mkv", "mov", "avi", "webm", "flv", "wmv", "3gp", "m4v", "ts"
    )
    private val audioExtensions = setOf(
        "mp3", "m4a", "wav", "flac", "aac", "ogg", "opus", "wma", "amr"
    )
    private val documentExtensions = setOf(
        "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "md", "csv", "rtf", "odt", "ods", "odp", "epub", "json", "xml"
    )
    private val archiveExtensions = setOf(
        "zip", "tar", "gz", "tgz", "bz2", "xz", "rar", "7z", "iso", "zst"
    )
    private val apkExtensions = setOf(
        "apk", "apks", "xapk", "aab"
    )

    private val activeDownloadExtensions = setOf(
        "crdownload", "part", "tmp", "download", "partial"
    )

    fun extractExtension(fileName: String): String {
        val lower = fileName.lowercase()
        if (lower.endsWith(".tar.gz")) return "tar.gz"
        if (lower.endsWith(".tar.bz2")) return "tar.bz2"
        if (lower.endsWith(".tar.xz")) return "tar.xz"
        val dotIdx = lower.lastIndexOf('.')
        return if (dotIdx in 1 until lower.length - 1) lower.substring(dotIdx + 1) else ""
    }

    fun classifyCategory(fileName: String, mimeType: String? = null): FileCategory {
        val ext = extractExtension(fileName)
        val normalizedExt = if (ext.startsWith("tar.")) ext.substringAfter('.') else ext
        val mime = mimeType?.lowercase().orEmpty()

        return when {
            ext in apkExtensions || mime == "application/vnd.android.package-archive" -> FileCategory.APKS
            ext in imageExtensions || mime.startsWith("image/") -> FileCategory.IMAGES
            ext in videoExtensions || mime.startsWith("video/") -> FileCategory.VIDEOS
            ext in audioExtensions || mime.startsWith("audio/") -> FileCategory.AUDIO
            ext in documentExtensions || mime == "application/pdf" || mime.startsWith("text/") -> FileCategory.DOCUMENTS_PDF
            ext in archiveExtensions || normalizedExt in archiveExtensions ||
                mime.contains("zip") || mime.contains("tar") || mime.contains("compressed") || mime.contains("archive") -> FileCategory.ARCHIVES
            else -> FileCategory.OTHER
        }
    }

    fun isProbablyActiveWrite(
        fileName: String,
        sizeBytes: Long,
        lastModifiedMillis: Long,
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean {
        val ext = extractExtension(fileName)
        if (ext in activeDownloadExtensions) return true
        val delta = nowMillis - lastModifiedMillis
        if (delta in 0L until 5_000L) return true
        if (sizeBytes == 0L && delta in 0L until 60_000L) return true
        return false
    }

    fun matchingAutoGroups(
        file: ScannedFile,
        enabledGroups: Set<AutoGroupType> = AutoGroupType.entries.toSet(),
        largeFileThresholdBytes: Long = AutoGroupType.LARGE_FILE_THRESHOLD_BYTES
    ): List<AutoGroupType> {
        val primary = when (file.category) {
            FileCategory.DOCUMENTS_PDF -> AutoGroupType.PDFS_DOCUMENTS
            FileCategory.IMAGES -> AutoGroupType.IMAGES_SCREENSHOTS
            FileCategory.VIDEOS -> AutoGroupType.VIDEOS
            FileCategory.AUDIO -> AutoGroupType.AUDIO
            FileCategory.ARCHIVES -> AutoGroupType.ARCHIVES
            FileCategory.APKS -> AutoGroupType.APKS_INSTALLERS
            FileCategory.OTHER -> AutoGroupType.OTHER
        }
        val matches = mutableListOf<AutoGroupType>()
        if (primary in enabledGroups) {
            matches += primary
        }
        if (file.sizeBytes >= largeFileThresholdBytes && AutoGroupType.LARGE_FILES in enabledGroups) {
            matches += AutoGroupType.LARGE_FILES
        }
        return matches
    }
}
