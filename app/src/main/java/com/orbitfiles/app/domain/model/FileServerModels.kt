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

data class FileServerState(
    val isRunning: Boolean = false,
    val serverName: String = "",
    val port: Int = 8080,
    val addresses: List<NetworkAddressInfo> = emptyList(),
    val nsdRegistered: Boolean = false,
    val mdnsActive: Boolean = false,
    val errorMessage: String? = null
)
