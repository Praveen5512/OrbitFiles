package com.orbitfiles.app.domain.model

data class FileItem(
    val path: String,
    val uriString: String,
    val name: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val lastModifiedMillis: Long,
    val createdMillis: Long,
    val mimeType: String,
    val extension: String,
    val category: FileCategory,
    val isRestricted: Boolean = false,
    val isSymlink: Boolean = false,
    val childCount: Int? = null,
    val sortKey: String = name.lowercase()
)

enum class FileSortField {
    NAME,
    DATE,
    SIZE,
    TYPE
}

enum class SortOrder {
    ASCENDING,
    DESCENDING
}

enum class QuickBucket(val label: String) {
    RECENT("Recent"),
    DOWNLOADS("Downloads"),
    IMAGES("Images"),
    DOCUMENTS("Documents"),
    VIDEOS("Videos"),
    AUDIO("Audio"),
    APKS("APKs"),
    ARCHIVES("Archives")
}
