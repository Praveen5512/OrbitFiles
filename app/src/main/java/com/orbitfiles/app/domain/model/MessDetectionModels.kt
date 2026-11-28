package com.orbitfiles.app.domain.model

data class SourceFolderConfig(
    val id: Long = 0L,
    val treeUri: String,
    val displayName: String,
    val displayPath: String,
    val scanRecursively: Boolean = true,
    val lastAnalyzedMillis: Long? = null,
    val lastStateHash: String? = null,
    val lastNotifiedStateHash: String? = null,
    val lastMessyFileCount: Int = 0,
    val lastMessyCategoryCount: Int = 0,
    val lastMessyTotalBytes: Long = 0L,
    val lastOrganizedMillis: Long? = null
)

data class MessAnalysisResult(
    val sourceFolderId: Long,
    val totalUnorganizedFiles: Int,
    val totalBytes: Long,
    val distinctCategoryCount: Int,
    val categoryCounts: Map<FileCategory, Int>,
    val stateHash: String,
    val isMessy: Boolean,
    val shouldNotify: Boolean
)

enum class ThemeMode(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark")
}

enum class ServerMode(val label: String, val assetPath: String, val subtitle: String) {
    FILE_SERVER("File Server", "web/index.html", "Full shared folder explorer, video, music & photos"),
    VIDEO_SERVER("Video Server", "web/video.html", "Netflix-style movies & TV hub with synced profiles"),
    MUSIC_SERVER("Music Server", "web/music.html", "Audio streamer with albums, lyrics, EQ & profiles")
}

data class AppSettings(
    val conflictPolicy: ConflictPolicy = ConflictPolicy.RENAME,
    val promptOnCustomVsAutoConflict: Boolean = false,
    val messFileThreshold: Int = 10,
    val messCategoryThreshold: Int = 2,
    val messCheckIntervalHours: Int = 6,
    val messMonitoringEnabled: Boolean = true,
    val enabledAutoGroups: Set<AutoGroupType> = AutoGroupType.entries.toSet(),
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val serverMode: ServerMode = ServerMode.FILE_SERVER,
    val maxServerProfiles: Int = 4
)
