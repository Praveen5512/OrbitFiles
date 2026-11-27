package com.orbitfiles.app.domain.model

enum class TimestampSource(val label: String) {
    EXIF("EXIF"),
    FILESYSTEM_CREATED("Filesystem"),
    LAST_MODIFIED("Last Modified")
}

data class ScannedFile(
    val uriString: String,
    val parentUriString: String,
    val documentId: String,
    val relativePath: String,
    val name: String,
    val extension: String,
    val mimeType: String,
    val category: FileCategory,
    val sizeBytes: Long,
    val createdTimestampMillis: Long,
    val timestampSource: TimestampSource,
    val lastModifiedMillis: Long,
    val isProbablyBeingWritten: Boolean = false
)
