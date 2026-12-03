package com.orbitfiles.app.ui.network

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AddLink
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SettingsEthernet
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiFind
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.orbitfiles.app.data.server.SubtitleTrackInfo
import com.orbitfiles.app.data.server.TvNetworkType
import com.orbitfiles.app.data.server.TvWifiHelper
import com.orbitfiles.app.data.server.TvWifiStatus
import com.orbitfiles.app.domain.engine.FileClassifier
import com.orbitfiles.app.domain.engine.FormatUtils
import com.orbitfiles.app.domain.model.DiscoveredServer
import com.orbitfiles.app.domain.model.FileCategory
import com.orbitfiles.app.domain.model.RemoteAudioTrack
import com.orbitfiles.app.domain.model.RemoteFileEntry
import com.orbitfiles.app.domain.model.RemoteShare
import com.orbitfiles.app.domain.model.RemoteVideoItem
import com.orbitfiles.app.domain.model.ServerMode
import com.orbitfiles.app.ui.components.CategoryIconBox
import com.orbitfiles.app.ui.components.StatusPill
import com.orbitfiles.app.ui.components.rememberIsTv
import com.orbitfiles.app.ui.components.tvFocusHighlight
import com.orbitfiles.app.ui.theme.OrbitColors

@Composable
fun NetworkScreen(
    state: NetworkUiState,
    onStartDiscovery: () -> Unit,
    onStopDiscovery: () -> Unit,
    onRefreshDiscovery: () -> Unit,
    onConnectByAddress: (String) -> Unit,
    onOpenServer: (DiscoveredServer) -> Unit,
    onOpenShare: (RemoteShare) -> Unit,
    onOpenDirectory: (RemoteShare, String) -> Unit,
    onShowSharesList: () -> Unit,
    onNavigateUp: () -> Unit,
    onRetry: () -> Unit,
    onCloseServer: () -> Unit,
    onPlayOrOpenRemoteFile: (String, RemoteFileEntry) -> Unit,
    onOpenInBrowser: (String) -> Unit,
    onSelectProfile: (String) -> Unit,
    onSetVideoFilter: (String) -> Unit,
    onOpenTvShow: (String, Int) -> Unit,
    onSelectShowSeason: (Int) -> Unit,
    onCloseTvShow: () -> Unit,
    onPlayRemoteVideo: (RemoteVideoItem) -> Unit,
    onOpenRemoteFileVideo: (String, RemoteFileEntry) -> Unit,
    nextEpisodeForVideo: (RemoteVideoItem) -> RemoteVideoItem?,
    onLoadSubtitles: suspend (RemoteVideoItem) -> List<SubtitleTrackInfo>,
    onLoadSubtitleText: suspend (String) -> String?,
    onReportVideoProgress: (RemoteVideoItem, Double, Double) -> Unit,
    onCloseRemoteVideo: () -> Unit,
    onSetMusicTab: (String) -> Unit,
    onOpenMusicGroup: (String) -> Unit,
    onCloseMusicGroup: () -> Unit,
    onPlayAudioTrack: (RemoteAudioTrack, List<RemoteAudioTrack>) -> Unit,
    onToggleAudioPlayPause: () -> Unit,
    onNextAudioTrack: () -> Unit,
    onPrevAudioTrack: () -> Unit,
    onSeekAudioTo: (Long) -> Unit,
    onToggleAudioLike: (RemoteAudioTrack) -> Unit,
    onToggleAudioShuffle: () -> Unit,
    onToggleAudioRepeat: () -> Unit,
    onSetShowFullAudioPlayer: (Boolean) -> Unit,
    onLoadRemoteImage: suspend (String) -> ImageBitmap?,
    tvWifiStatus: TvWifiStatus? = null,
    onSwitchWifi: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    DisposableEffect(Unit) {
        onStartDiscovery()
        onDispose { onStopDiscovery() }
    }

    val activeServer = state.activeServer
    Box(modifier = modifier.fillMaxSize()) {
        if (activeServer == null) {
            NearbyServersView(
                state = state,
                tvWifiStatus = tvWifiStatus,
                onSwitchWifi = onSwitchWifi,
                onRefreshDiscovery = onRefreshDiscovery,
                onConnectByAddress = onConnectByAddress,
                onOpenServer = onOpenServer,
                onOpenInBrowser = onOpenInBrowser
            )
        } else {
            when (state.connectedServerMode) {
                ServerMode.VIDEO_SERVER -> RemoteVideoServerView(
                    server = activeServer,
                    state = state,
                    onBack = onCloseServer,
                    onRetry = onRetry,
                    onOpenInBrowser = onOpenInBrowser,
                    onSelectProfile = onSelectProfile,
                    onSetFilter = onSetVideoFilter,
                    onOpenShow = onOpenTvShow,
                    onSelectShowSeason = onSelectShowSeason,
                    onCloseShow = onCloseTvShow,
                    onPlayVideo = onPlayRemoteVideo,
                    onLoadRemoteImage = onLoadRemoteImage
                )

                ServerMode.MUSIC_SERVER -> RemoteMusicServerView(
                    server = activeServer,
                    state = state,
                    onBack = onCloseServer,
                    onRetry = onRetry,
                    onOpenInBrowser = onOpenInBrowser,
                    onSelectProfile = onSelectProfile,
                    onSetMusicTab = onSetMusicTab,
                    onOpenMusicGroup = onOpenMusicGroup,
                    onCloseMusicGroup = onCloseMusicGroup,
                    onPlayTrack = onPlayAudioTrack,
                    onTogglePlayPause = onToggleAudioPlayPause,
                    onNextTrack = onNextAudioTrack,
                    onPrevTrack = onPrevAudioTrack,
                    onSeekTo = onSeekAudioTo,
                    onToggleLike = onToggleAudioLike,
                    onToggleShuffle = onToggleAudioShuffle,
                    onToggleRepeat = onToggleAudioRepeat,
                    onSetShowFullPlayer = onSetShowFullAudioPlayer,
                    onLoadRemoteImage = onLoadRemoteImage
                )

                ServerMode.FILE_SERVER -> RemoteExplorerView(
                    server = activeServer,
                    state = state,
                    onOpenShare = onOpenShare,
                    onOpenDirectory = onOpenDirectory,
                    onShowSharesList = onShowSharesList,
                    onNavigateUp = onNavigateUp,
                    onRetry = onRetry,
                    onCloseServer = onCloseServer,
                    onOpenRemoteFileVideo = onOpenRemoteFileVideo,
                    onPlayOrOpenRemoteFile = onPlayOrOpenRemoteFile,
                    onOpenInBrowser = onOpenInBrowser
                )
            }

            val videoPlayback = state.activeVideoPlayback
            if (videoPlayback != null) {
                PhonofilmVideoPlayerOverlay(
                    server = activeServer,
                    item = videoPlayback,
                    resumePositionSec = state.activeVideoResumeSec,
                    nextEpisode = nextEpisodeForVideo(videoPlayback),
                    onPlayNextEpisode = onPlayRemoteVideo,
                    onLoadSubtitles = onLoadSubtitles,
                    onLoadSubtitleText = onLoadSubtitleText,
                    onReportProgress = { pos, dur -> onReportVideoProgress(videoPlayback, pos, dur) },
                    onOpenExternal = { streamUrl, vidItem ->
                        onPlayOrOpenRemoteFile(
                            streamUrl,
                            RemoteFileEntry(
                                id = vidItem.id,
                                name = vidItem.name,
                                isDirectory = false,
                                size = vidItem.size,
                                lastModified = vidItem.lastModified,
                                mimeType = vidItem.mimeType,
                                relativePath = vidItem.relativePath,
                                streamUrl = vidItem.streamUrl,
                                downloadUrl = vidItem.downloadUrl
                            )
                        )
                    },
                    onClose = onCloseRemoteVideo
                )
            }
        }
    }
}

@Composable
private fun NearbyServersView(
    state: NetworkUiState,
    tvWifiStatus: TvWifiStatus?,
    onSwitchWifi: (() -> Unit)?,
    onRefreshDiscovery: () -> Unit,
    onConnectByAddress: (String) -> Unit,
    onOpenServer: (DiscoveredServer) -> Unit,
    onOpenInBrowser: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val isTv = rememberIsTv()
    val horizontalPad = if (isTv) 28.dp else 16.dp
    var showConnectDialog by remember { mutableStateOf(false) }
    var ipInput by remember { mutableStateOf("") }

    val uniqueServers = remember(state.discoveredServers) {
        state.discoveredServers.distinctBy { "${it.host}:${it.port}" }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(OrbitColors.Surface),
        contentPadding = PaddingValues(start = horizontalPad, end = horizontalPad, top = if (isTv) 16.dp else 8.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Network",
                        style = MaterialTheme.typography.headlineMedium,
                        color = OrbitColors.OnSurface
                    )
                    Text(
                        text = "Auto-NSD discovery & mode-aware LAN client",
                        style = MaterialTheme.typography.bodySmall,
                        color = OrbitColors.SlateMuted
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StatusPill(
                        text = if (state.isScanning) "Scanning" else "Idle",
                        containerColor = if (state.isScanning) OrbitColors.EmeraldBg else OrbitColors.SlateTonal,
                        contentColor = if (state.isScanning) OrbitColors.EmeraldText else OrbitColors.SlateMuted
                    )
                    OutlinedButton(
                        onClick = { showConnectDialog = true },
                        shape = CircleShape,
                        modifier = Modifier.tvFocusHighlight(CircleShape)
                    ) {
                        Icon(Icons.Rounded.AddLink, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Connect IP")
                    }
                    IconButton(
                        onClick = onRefreshDiscovery,
                        modifier = Modifier.tvFocusHighlight(CircleShape)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Refresh discovery",
                            tint = OrbitColors.Primary
                        )
                    }
                }
            }
        }

        if (isTv && tvWifiStatus != null && onSwitchWifi != null) {
            item(key = "tv_wifi_banner") {
                val connected = tvWifiStatus.isConnected
                val connectionIcon = when (tvWifiStatus.type) {
                    TvNetworkType.ETHERNET -> Icons.Rounded.SettingsEthernet
                    TvNetworkType.DISCONNECTED -> Icons.Rounded.WifiOff
                    else -> Icons.Rounded.Wifi
                }
                val iconBg = if (connected) OrbitColors.EmeraldBg else OrbitColors.AmberBg
                val iconTint = if (connected) OrbitColors.EmeraldText else OrbitColors.AmberText
                val borderColor = if (connected) OrbitColors.SlateOutline else OrbitColors.AmberWarning
                val titleText = TvWifiHelper.formatTvNetworkTitle(tvWifiStatus)
                val subtitleText = TvWifiHelper.formatTvNetworkSubtitle(tvWifiStatus)

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = OrbitColors.SurfaceContainerLowest,
                    border = BorderStroke(1.dp, borderColor)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(iconBg),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = connectionIcon,
                                contentDescription = null,
                                tint = iconTint,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = titleText,
                                style = MaterialTheme.typography.titleSmall,
                                color = OrbitColors.OnSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = subtitleText,
                                style = MaterialTheme.typography.labelSmall,
                                color = OrbitColors.SlateMuted,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (connected) {
                            OutlinedButton(
                                onClick = onSwitchWifi,
                                shape = CircleShape,
                                modifier = Modifier.tvFocusHighlight(CircleShape)
                            ) {
                                Icon(Icons.Rounded.Wifi, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Switch Wi-Fi")
                            }
                        } else {
                            Button(
                                onClick = onSwitchWifi,
                                colors = ButtonDefaults.buttonColors(containerColor = OrbitColors.Primary),
                                shape = CircleShape,
                                modifier = Modifier.tvFocusHighlight(CircleShape)
                            ) {
                                Icon(Icons.Rounded.Wifi, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Connect Wi-Fi")
                            }
                        }
                    }
                }
            }
        }

        if (uniqueServers.isEmpty()) {
            item(key = "empty_servers") {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = OrbitColors.SurfaceContainerLowest,
                    border = BorderStroke(1.dp, OrbitColors.SlateOutline)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.WifiFind,
                            contentDescription = null,
                            tint = OrbitColors.Primary,
                            modifier = Modifier.size(34.dp)
                        )
                        Text(
                            text = "No Nearby Servers Found",
                            style = MaterialTheme.typography.titleSmall,
                            color = OrbitColors.OnSurface
                        )
                        Text(
                            text = "Scanning local Wi-Fi / Hotspot for Orbit Files servers (_http._tcp). You can also connect directly by IP address.",
                            style = MaterialTheme.typography.bodySmall,
                            color = OrbitColors.SlateMuted
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(
                                onClick = onRefreshDiscovery,
                                shape = CircleShape,
                                modifier = Modifier.tvFocusHighlight(CircleShape)
                            ) {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Refresh Scan")
                            }
                            Button(
                                onClick = { showConnectDialog = true },
                                colors = ButtonDefaults.buttonColors(containerColor = OrbitColors.Primary),
                                shape = CircleShape,
                                modifier = Modifier.tvFocusHighlight(CircleShape)
                            ) {
                                Icon(Icons.Rounded.AddLink, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Enter IP")
                            }
                            if (isTv && onSwitchWifi != null) {
                                OutlinedButton(
                                    onClick = onSwitchWifi,
                                    shape = CircleShape,
                                    modifier = Modifier.tvFocusHighlight(CircleShape)
                                ) {
                                    Icon(Icons.Rounded.Wifi, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Switch Wi-Fi")
                                }
                            }
                        }
                    }
                }
            }
        } else {
            items(uniqueServers, key = { "${it.host}:${it.port}" }) { server ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = OrbitColors.SurfaceContainerLowest,
                        border = BorderStroke(1.dp, OrbitColors.SlateOutline),
                        modifier = Modifier
                            .weight(1f)
                            .tvFocusHighlight(RoundedCornerShape(14.dp))
                            .clickable { onOpenServer(server) }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = if (isTv) 14.dp else 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(Icons.Rounded.Dns, contentDescription = null, tint = OrbitColors.Primary, modifier = Modifier.size(24.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = server.serviceName,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = OrbitColors.OnSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = server.url,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = OrbitColors.SlateMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            StatusPill(text = "Open", containerColor = OrbitColors.CobaltIndicator, contentColor = OrbitColors.Primary)
                        }
                    }
                    IconButton(
                        onClick = { onOpenInBrowser(server.url) },
                        modifier = Modifier.tvFocusHighlight(CircleShape)
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.OpenInNew,
                            contentDescription = "Open in web browser",
                            tint = OrbitColors.SlateMuted
                        )
                    }
                }
            }
        }
    }

    if (showConnectDialog) {
        AlertDialog(
            onDismissRequest = { showConnectDialog = false },
            title = { Text("Connect by IP / URL") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Enter the phone's IP address & port (e.g. 192.168.1.24:8080 or 192.168.43.1).",
                        style = MaterialTheme.typography.bodySmall,
                        color = OrbitColors.SlateMuted
                    )
                    OutlinedTextField(
                        value = ipInput,
                        onValueChange = { ipInput = it },
                        label = { Text("Server Address") },
                        placeholder = { Text("192.168.1.100:8080") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showConnectDialog = false
                        onConnectByAddress(ipInput)
                    },
                    modifier = Modifier.tvFocusHighlight(CircleShape)
                ) {
                    Text("Connect")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showConnectDialog = false },
                    modifier = Modifier.tvFocusHighlight(CircleShape)
                ) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun RemoteExplorerView(
    server: DiscoveredServer,
    state: NetworkUiState,
    onOpenShare: (RemoteShare) -> Unit,
    onOpenDirectory: (RemoteShare, String) -> Unit,
    onShowSharesList: () -> Unit,
    onNavigateUp: () -> Unit,
    onRetry: () -> Unit,
    onCloseServer: () -> Unit,
    onOpenRemoteFileVideo: (String, RemoteFileEntry) -> Unit,
    onPlayOrOpenRemoteFile: (String, RemoteFileEntry) -> Unit,
    onOpenInBrowser: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val isTv = rememberIsTv()
    val horizontalPad = if (isTv) 28.dp else 16.dp

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(OrbitColors.Surface),
        contentPadding = PaddingValues(start = horizontalPad, end = horizontalPad, top = if (isTv) 16.dp else 8.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "explorer_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(
                    onClick = onCloseServer,
                    modifier = Modifier.tvFocusHighlight(CircleShape)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back to servers",
                        tint = OrbitColors.OnSurface
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = server.serviceName,
                            style = MaterialTheme.typography.titleMedium,
                            color = OrbitColors.OnSurface,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        StatusPill(text = "File Server", containerColor = OrbitColors.CobaltIndicator, contentColor = OrbitColors.Primary)
                    }
                    Text(
                        text = server.url,
                        style = MaterialTheme.typography.labelSmall,
                        color = OrbitColors.SlateMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                OutlinedButton(
                    onClick = { onOpenInBrowser(server.url) },
                    shape = CircleShape,
                    modifier = Modifier.tvFocusHighlight(CircleShape)
                ) {
                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Web")
                }
            }
        }

        if (state.selectedShare != null) {
            item(key = "explorer_breadcrumbs") {
                val share = state.selectedShare
                val segments = if (state.currentPath.isEmpty()) emptyList() else state.currentPath.split('/')
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    IconButton(
                        onClick = onNavigateUp,
                        modifier = Modifier
                            .size(34.dp)
                            .tvFocusHighlight(CircleShape)
                    ) {
                        Icon(Icons.Rounded.ArrowUpward, contentDescription = "Up", tint = OrbitColors.OnSurface, modifier = Modifier.size(18.dp))
                    }
                    if (state.shares.size > 1) {
                        Surface(
                            shape = CircleShape,
                            color = OrbitColors.SurfaceContainerLowest,
                            modifier = Modifier.tvFocusHighlight(CircleShape).clickable(onClick = onShowSharesList)
                        ) {
                            Text(
                                text = "Shares",
                                style = MaterialTheme.typography.labelMedium,
                                color = OrbitColors.SlateMuted,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                        Icon(Icons.Rounded.ChevronRight, null, tint = OrbitColors.SlateMuted, modifier = Modifier.size(16.dp))
                    }
                    Surface(
                        shape = CircleShape,
                        color = if (segments.isEmpty()) OrbitColors.CobaltIndicator else OrbitColors.SurfaceContainerLowest,
                        modifier = Modifier.tvFocusHighlight(CircleShape).clickable { onOpenDirectory(share, "") }
                    ) {
                        Text(
                            text = share.name,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (segments.isEmpty()) OrbitColors.Primary else OrbitColors.SlateMuted,
                            fontWeight = if (segments.isEmpty()) FontWeight.Bold else FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                    var running = ""
                    segments.forEachIndexed { idx, seg ->
                        running = if (running.isEmpty()) seg else "$running/$seg"
                        val target = running
                        val isLast = idx == segments.lastIndex
                        Icon(Icons.Rounded.ChevronRight, null, tint = OrbitColors.SlateMuted, modifier = Modifier.size(16.dp))
                        Surface(
                            shape = CircleShape,
                            color = if (isLast) OrbitColors.CobaltIndicator else OrbitColors.SurfaceContainerLowest,
                            modifier = Modifier.tvFocusHighlight(CircleShape).clickable { onOpenDirectory(share, target) }
                        ) {
                            Text(
                                text = seg,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (isLast) OrbitColors.Primary else OrbitColors.SlateMuted,
                                fontWeight = if (isLast) FontWeight.Bold else FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }
        }

        if (state.isLoading) {
            item(key = "loading") {
                LinearProgressIndicator(color = OrbitColors.Primary, modifier = Modifier.fillMaxWidth())
            }
        }

        state.error?.let { err ->
            item(key = "error") {
                Surface(shape = RoundedCornerShape(14.dp), color = OrbitColors.ErrorContainer) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(text = err, style = MaterialTheme.typography.bodySmall, color = OrbitColors.OnErrorContainer, modifier = Modifier.weight(1f))
                        Spacer(Modifier.width(8.dp))
                        OutlinedButton(onClick = onRetry, shape = CircleShape, modifier = Modifier.tvFocusHighlight(CircleShape)) {
                            Text("Retry")
                        }
                    }
                }
            }
        }

        if (state.selectedShare == null) {
            if (state.shares.isEmpty() && !state.isLoading && state.error == null) {
                item(key = "no_shares") {
                    Surface(shape = RoundedCornerShape(16.dp), color = OrbitColors.SurfaceContainerLowest, border = BorderStroke(1.dp, OrbitColors.SlateOutline)) {
                        Text(text = "This server has no shared folders configured.", style = MaterialTheme.typography.bodySmall, color = OrbitColors.SlateMuted, modifier = Modifier.padding(16.dp))
                    }
                }
            } else {
                items(state.shares, key = { it.id }) { share ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = OrbitColors.SurfaceContainerLowest,
                        border = BorderStroke(1.dp, OrbitColors.SlateOutline),
                        modifier = Modifier
                            .fillMaxWidth()
                            .tvFocusHighlight(RoundedCornerShape(14.dp))
                            .clickable { onOpenShare(share) }
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = if (isTv) 14.dp else 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(Icons.Rounded.Folder, contentDescription = null, tint = OrbitColors.Primary)
                            Text(text = share.name, style = MaterialTheme.typography.titleSmall, color = OrbitColors.OnSurface, modifier = Modifier.weight(1f))
                            Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = OrbitColors.SlateMuted)
                        }
                    }
                }
            }
        } else if (state.entries.isEmpty() && !state.isLoading && state.error == null) {
            item(key = "empty_dir") {
                Surface(shape = RoundedCornerShape(16.dp), color = OrbitColors.SurfaceContainerLowest, border = BorderStroke(1.dp, OrbitColors.SlateOutline)) {
                    Text(text = "Empty folder", style = MaterialTheme.typography.bodySmall, color = OrbitColors.SlateMuted, modifier = Modifier.padding(16.dp))
                }
            }
        } else {
            val activeShare = state.selectedShare
            items(state.entries, key = { it.id }) { entry ->
                val cat = FileClassifier.classifyCategory(entry.name, entry.mimeType)
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = OrbitColors.SurfaceContainerLowest,
                    border = BorderStroke(1.dp, OrbitColors.SlateOutline),
                    modifier = Modifier
                        .fillMaxWidth()
                        .tvFocusHighlight(RoundedCornerShape(14.dp))
                        .clickable {
                            if (entry.isDirectory) {
                                onOpenDirectory(activeShare, entry.relativePath)
                            } else if (cat == FileCategory.VIDEOS) {
                                onOpenRemoteFileVideo(activeShare.id, entry)
                            } else {
                                onPlayOrOpenRemoteFile("${server.url}${entry.streamUrl}", entry)
                            }
                        }
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = if (isTv) 12.dp else 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CategoryIconBox(category = cat, isDirectory = entry.isDirectory)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(text = entry.name, style = MaterialTheme.typography.titleSmall, color = OrbitColors.OnSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(text = if (entry.isDirectory) "Folder" else FormatUtils.formatBytes(entry.size), style = MaterialTheme.typography.labelSmall, color = OrbitColors.SlateMuted)
                        }
                        if (entry.isDirectory) {
                            Icon(Icons.Rounded.ChevronRight, contentDescription = "Open folder", tint = OrbitColors.SlateMuted)
                        } else {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = "Stream", tint = OrbitColors.Primary)
                        }
                    }
                }
            }
        }
    }
}
