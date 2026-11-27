package com.orbitfiles.app.domain.model

import kotlinx.serialization.Serializable

@Serializable
enum class FileCategory(val displayName: String) {
    IMAGES("Images"),
    VIDEOS("Videos"),
    AUDIO("Audio"),
    DOCUMENTS_PDF("Documents"),
    ARCHIVES("Archives"),
    APKS("APKs"),
    OTHER("Other")
}

@Serializable
enum class AutoGroupType(
    val displayName: String,
    val subtitle: String,
    val primaryCategory: FileCategory? = null
) {
    PDFS_DOCUMENTS(
        displayName = "PDFs & Documents",
        subtitle = "Sorts .pdf, .docx, .xlsx, .pptx, .txt into your chosen folder",
        primaryCategory = FileCategory.DOCUMENTS_PDF
    ),
    IMAGES_SCREENSHOTS(
        displayName = "Photos & Screenshots",
        subtitle = "Groups .jpg, .png, .webp, .heic and camera shots",
        primaryCategory = FileCategory.IMAGES
    ),
    VIDEOS(
        displayName = "Videos & Clips",
        subtitle = "Groups .mp4, .mkv, .mov and screen recordings",
        primaryCategory = FileCategory.VIDEOS
    ),
    AUDIO(
        displayName = "Audio & Recordings",
        subtitle = "Groups .mp3, .m4a, .wav, .flac and voice notes",
        primaryCategory = FileCategory.AUDIO
    ),
    ARCHIVES(
        displayName = "Archives & Backups",
        subtitle = "Groups .zip, .tar, .gz, .rar and .7z packages",
        primaryCategory = FileCategory.ARCHIVES
    ),
    APKS_INSTALLERS(
        displayName = "Installers (APK / XAPK)",
        subtitle = "Consolidates inbound .apk, .apks and .xapk packages",
        primaryCategory = FileCategory.APKS
    ),
    LARGE_FILES(
        displayName = "Large Files (> 100 MB)",
        subtitle = "Flags isolated large files over 100 MB for storage relief",
        primaryCategory = null
    ),
    OTHER(
        displayName = "Other Files",
        subtitle = "Residual uncategorized file formats",
        primaryCategory = FileCategory.OTHER
    );

    companion object {
        const val LARGE_FILE_THRESHOLD_BYTES: Long = 100L * 1024L * 1024L
    }
}
