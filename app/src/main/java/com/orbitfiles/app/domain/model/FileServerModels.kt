package com.orbitfiles.app.domain.model

import kotlinx.serialization.Serializable

@Serializable
data class SharedFolder(
    val id: String,
    val name: String,
    val uriString: String,
    val displayPath: String,
    val createdAt: Long = System.currentTimeMillis()
)

data class NetworkAddressInfo(
    val interfaceName: String,
    val displayName: String,
    val ip: String,
    val url: String,
    val type: String
)

data class DiscoveredServer(
    val serviceName: String,
    val host: String,
    val port: Int,
    val mode: String,
    val path: String,
    val url: String
)

data class RemoteShare(
    val id: String,
    val name: String,
    val isAccessible: Boolean
)

data class RemoteFileEntry(
    val id: String,
    val name: String,
    val isDirectory: Boolean,
    val size: Long,
    val lastModified: Long,
    val mimeType: String,
    val relativePath: String,
    val streamUrl: String,
    val downloadUrl: String
)

data class RemoteServerStatus(
    val serverMode: ServerMode = ServerMode.FILE_SERVER,
    val serverName: String = "",
    val deviceName: String = "",
    val tmdbConfigured: Boolean = false,
    val sharesCount: Int = 0
)

@Serializable
data class RemoteVideoItem(
    val id: String,
    val fileId: String,
    val shareId: String,
    val shareName: String = "",
    val name: String,
    val size: Long = 0L,
    val lastModified: Long = 0L,
    val mimeType: String = "video/mp4",
    val relativePath: String,
    val folderPath: String = "",
    val streamUrl: String,
    val downloadUrl: String = "",
    val parsedTitle: String = "",
    val parsedYear: Int? = null,
    val season: Int? = null,
    val episode: Int? = null,
    val isTv: Boolean = false,
    val resolution: String = "HD",
    val codec: String = "Direct",
    val container: String = "VIDEO"
)

@Serializable
data class RemoteAudioTrack(
    val fileId: String,
    val shareId: String,
    val shareName: String = "",
    val relativePath: String,
    val folderPath: String = "",
    val name: String,
    val title: String = "",
    val artist: String = "Unknown Artist",
    val album: String = "Singles",
    val durationMs: Long = 0L,
    val bitrate: String = "",
    val codec: String = "AUDIO",
    val size: Long = 0L,
    val lastModified: Long = 0L,
    val streamUrl: String,
    val downloadUrl: String = "",
    val artUrl: String? = null,
    val artSource: String = "Filename Parsed",
    val hasLyrics: Boolean = false
)

data class FileServerState(
    val isRunning: Boolean = false,
    val serverName: String = "",
    val port: Int = 8080,
    val addresses: List<NetworkAddressInfo> = emptyList(),
    val nsdRegistered: Boolean = false,
    val mdnsActive: Boolean = false,
    val errorMessage: String? = null
)
