package com.orbitfiles.app.domain.model

data class StorageVolumeInfo(
    val id: String,
    val label: String,
    val rootPath: String,
    val totalBytes: Long,
    val usedBytes: Long,
    val freeBytes: Long,
    val isRemovable: Boolean,
    val mediaBytes: Long,
    val appsBytes: Long,
    val systemBytes: Long,
    val categoryCounts: Map<FileCategory, Int> = emptyMap(),
    val categoryBytes: Map<FileCategory, Long> = emptyMap()
) {
    val usedPercent: Int
        get() = if (totalBytes <= 0L) 0 else ((usedBytes * 100L) / totalBytes).toInt().coerceIn(0, 100)
}
