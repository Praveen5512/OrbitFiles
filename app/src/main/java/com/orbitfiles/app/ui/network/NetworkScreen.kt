package com.orbitfiles.app.ui.network

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.WifiFind
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.orbitfiles.app.domain.engine.FileClassifier
import com.orbitfiles.app.domain.engine.FormatUtils
import com.orbitfiles.app.domain.model.DiscoveredServer
import com.orbitfiles.app.domain.model.RemoteFileEntry
import com.orbitfiles.app.domain.model.RemoteShare
import com.orbitfiles.app.ui.components.CategoryIconBox
import com.orbitfiles.app.ui.components.StatusPill
import com.orbitfiles.app.ui.components.tvFocusHighlight
import com.orbitfiles.app.ui.theme.OrbitColors

@Composable
fun NetworkScreen(
    state: NetworkUiState,
    onStartDiscovery: () -> Unit,
    onStopDiscovery: () -> Unit,
    onRefreshDiscovery: () -> Unit,
    onOpenServer: (DiscoveredServer) -> Unit,
    onOpenShare: (RemoteShare) -> Unit,
    onOpenDirectory: (RemoteShare, String) -> Unit,
    onShowSharesList: () -> Unit,
    onNavigateUp: () -> Unit,
    onRetry: () -> Unit,
    onCloseServer: () -> Unit,
    onPlayOrOpenRemoteFile: (String, RemoteFileEntry) -> Unit,
    onOpenInBrowser: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    DisposableEffect(Unit) {
        onStartDiscovery()
        onDispose { onStopDiscovery() }
    }

    val activeServer = state.activeServer
    if (activeServer == null) {
        NearbyServersView(
            state = state,
            onRefreshDiscovery = onRefreshDiscovery,
            onOpenServer = onOpenServer,
            onOpenInBrowser = onOpenInBrowser,
            modifier = modifier
        )
    } else {
        RemoteExplorerView(
            server = activeServer,
            state = state,
            onOpenShare = onOpenShare,
            onOpenDirectory = onOpenDirectory,
            onShowSharesList = onShowSharesList,
            onNavigateUp = onNavigateUp,
            onRetry = onRetry,
            onCloseServer = onCloseServer,
            onPlayOrOpenRemoteFile = onPlayOrOpenRemoteFile,
            onOpenInBrowser = onOpenInBrowser,
            modifier = modifier
        )
    }
}

@Composable
private fun NearbyServersView(
    state: NetworkUiState,
    onRefreshDiscovery: () -> Unit,
    onOpenServer: (DiscoveredServer) -> Unit,
    onOpenInBrowser: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val uniqueServers = remember(state.discoveredServers) {
        state.discoveredServers.distinctBy { "${it.host}:${it.port}" }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(OrbitColors.Surface),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp),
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
                        text = "Auto-NSD discovery on local Wi-Fi / Hotspot",
                        style = MaterialTheme.typography.bodySmall,
                        color = OrbitColors.SlateMuted
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    StatusPill(
                        text = if (state.isScanning) "Scanning" else "Idle",
                        containerColor = if (state.isScanning) OrbitColors.EmeraldBg else OrbitColors.SlateTonal,
                        contentColor = if (state.isScanning) OrbitColors.EmeraldText else OrbitColors.SlateMuted
                    )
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
                            modifier = Modifier.size(32.dp)
                        )
                        Text(
                            text = "No Nearby Servers Found",
                            style = MaterialTheme.typography.titleSmall,
                            color = OrbitColors.OnSurface
                        )
                        Text(
                            text = "Scanning local Wi-Fi / Hotspot for Orbit Files servers (_http._tcp). Start HTTP sharing on another device or this phone to browse it here.",
                            style = MaterialTheme.typography.bodySmall,
                            color = OrbitColors.SlateMuted
                        )
                        OutlinedButton(
                            onClick = onRefreshDiscovery,
                            shape = CircleShape,
                            modifier = Modifier.tvFocusHighlight(CircleShape)
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Refresh Scan")
                        }
                    }
                }
            }
        } else {
            items(uniqueServers, key = { "${it.host}:${it.port}" }) { server ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = OrbitColors.SurfaceContainerLowest,
                    border = BorderStroke(1.dp, OrbitColors.SlateOutline),
                    modifier = Modifier
                        .fillMaxWidth()
                        .tvFocusHighlight(RoundedCornerShape(14.dp))
                        .clickable { onOpenServer(server) }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Dns, contentDescription = null, tint = OrbitColors.Primary, modifier = Modifier.size(22.dp))
                            Column {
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
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            IconButton(
                                onClick = { onOpenInBrowser(server.url) },
                                modifier = Modifier.tvFocusHighlight(CircleShape)
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Rounded.OpenInNew,
                                    contentDescription = "Open in web browser",
                                    tint = OrbitColors.SlateMuted,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Button(
                                onClick = { onOpenServer(server) },
                                colors = ButtonDefaults.buttonColors(containerColor = OrbitColors.Primary),
                                shape = CircleShape,
                                modifier = Modifier.tvFocusHighlight(CircleShape)
                            ) {
                                Text("Browse")
                            }
                        }
                    }
                }
            }
        }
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
    onPlayOrOpenRemoteFile: (String, RemoteFileEntry) -> Unit,
    onOpenInBrowser: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(OrbitColors.Surface),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp),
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
                    Text(
                        text = server.serviceName,
                        style = MaterialTheme.typography.titleMedium,
                        color = OrbitColors.OnSurface,
                        fontWeight = FontWeight.Bold,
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
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onNavigateUp,
                        modifier = Modifier
                            .size(28.dp)
                            .tvFocusHighlight(CircleShape)
                    ) {
                        Icon(
                            Icons.Rounded.ArrowUpward,
                            contentDescription = "Up",
                            tint = OrbitColors.OnSurface,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    if (state.shares.size > 1) {
                        Text(
                            text = "Shares",
                            style = MaterialTheme.typography.labelMedium,
                            color = OrbitColors.SlateMuted,
                            modifier = Modifier.clickable(onClick = onShowSharesList)
                        )
                        Icon(Icons.Rounded.ChevronRight, null, tint = OrbitColors.SlateMuted, modifier = Modifier.size(16.dp))
                    }
                    Text(
                        text = share.name,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (segments.isEmpty()) OrbitColors.OnSurface else OrbitColors.SlateMuted,
                        fontWeight = if (segments.isEmpty()) FontWeight.Bold else FontWeight.Medium,
                        modifier = Modifier.clickable { onOpenDirectory(share, "") }
                    )
                    var running = ""
                    segments.forEachIndexed { idx, seg ->
                        running = if (running.isEmpty()) seg else "$running/$seg"
                        val target = running
                        val isLast = idx == segments.lastIndex
                        Icon(Icons.Rounded.ChevronRight, null, tint = OrbitColors.SlateMuted, modifier = Modifier.size(16.dp))
                        Text(
                            text = seg,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (isLast) OrbitColors.OnSurface else OrbitColors.SlateMuted,
                            fontWeight = if (isLast) FontWeight.Bold else FontWeight.Medium,
                            modifier = Modifier.clickable { onOpenDirectory(share, target) }
                        )
                    }
                }
            }
        }

        if (state.isLoading) {
            item(key = "loading") {
                LinearProgressIndicator(
                    color = OrbitColors.Primary,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        state.error?.let { err ->
            item(key = "error") {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = OrbitColors.ErrorContainer
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = err,
                            style = MaterialTheme.typography.bodySmall,
                            color = OrbitColors.OnErrorContainer,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(8.dp))
                        OutlinedButton(onClick = onRetry, shape = CircleShape) {
                            Text("Retry")
                        }
                    }
                }
            }
        }

        if (state.selectedShare == null) {
            if (state.shares.isEmpty() && !state.isLoading && state.error == null) {
                item(key = "no_shares") {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = OrbitColors.SurfaceContainerLowest,
                        border = BorderStroke(1.dp, OrbitColors.SlateOutline)
                    ) {
                        Text(
                            text = "This server has no shared folders configured.",
                            style = MaterialTheme.typography.bodySmall,
                            color = OrbitColors.SlateMuted,
                            modifier = Modifier.padding(16.dp)
                        )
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
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(Icons.Rounded.Folder, contentDescription = null, tint = OrbitColors.Primary)
                            Text(
                                text = share.name,
                                style = MaterialTheme.typography.titleSmall,
                                color = OrbitColors.OnSurface,
                                modifier = Modifier.weight(1f)
                            )
                            Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = OrbitColors.SlateMuted)
                        }
                    }
                }
            }
        } else if (state.entries.isEmpty() && !state.isLoading && state.error == null) {
            item(key = "empty_dir") {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = OrbitColors.SurfaceContainerLowest,
                    border = BorderStroke(1.dp, OrbitColors.SlateOutline)
                ) {
                    Text(
                        text = "Empty folder",
                        style = MaterialTheme.typography.bodySmall,
                        color = OrbitColors.SlateMuted,
                        modifier = Modifier.padding(16.dp)
                    )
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
                            } else {
                                onPlayOrOpenRemoteFile("${server.url}${entry.streamUrl}", entry)
                            }
                        }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CategoryIconBox(
                            category = cat,
                            isDirectory = entry.isDirectory
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = entry.name,
                                style = MaterialTheme.typography.titleSmall,
                                color = OrbitColors.OnSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (entry.isDirectory) "Folder" else FormatUtils.formatBytes(entry.size),
                                style = MaterialTheme.typography.labelSmall,
                                color = OrbitColors.SlateMuted
                            )
                        }
                        if (entry.isDirectory) {
                            Icon(
                                Icons.Rounded.ChevronRight,
                                contentDescription = "Open folder",
                                tint = OrbitColors.SlateMuted
                            )
                        } else {
                            Icon(
                                Icons.Rounded.PlayArrow,
                                contentDescription = "Stream",
                                tint = OrbitColors.Primary
                            )
                        }
                    }
                }
            }
        }
    }
}
