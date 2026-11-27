package com.orbitfiles.app.ui.share

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.orbitfiles.app.ui.components.StatusPill
import com.orbitfiles.app.ui.components.tvFocusHighlight
import com.orbitfiles.app.ui.theme.OrbitColors

@Composable
fun ShareScreen(
    state: ShareUiState,
    isBatteryOptimizationIgnored: Boolean = true,
    onToggleServer: () -> Unit,
    onAddSharedFolder: () -> Unit,
    onRemoveSharedFolder: (String) -> Unit,
    onUpdateServerConfig: (String, Int) -> Unit,
    onRequestIgnoreBatteryOptimizations: () -> Unit = {},
    onCopyUrl: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var showServerConfigDialog by remember { mutableStateOf(false) }

    val isRunning = state.serverState.isRunning
    val primaryUrl = state.serverState.addresses.firstOrNull()?.url
        ?: "http://127.0.0.1:${state.serverState.port}"

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(OrbitColors.Surface),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header
        item(key = "header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "LAN File Server",
                        style = MaterialTheme.typography.headlineMedium,
                        color = OrbitColors.OnSurface
                    )
                    Text(
                        text = "HTTP 206 streaming & Auto-NSD on Wi-Fi / Hotspot",
                        style = MaterialTheme.typography.bodySmall,
                        color = OrbitColors.SlateMuted
                    )
                }
                StatusPill(
                    text = if (isRunning) "Online" else "Offline",
                    containerColor = if (isRunning) OrbitColors.EmeraldBg else OrbitColors.SlateTonal,
                    contentColor = if (isRunning) OrbitColors.EmeraldText else OrbitColors.SlateMuted
                )
            }
        }

        // Server Control Card
        item(key = "server_card") {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = OrbitColors.SurfaceContainerLowest,
                border = BorderStroke(1.dp, OrbitColors.SlateOutline)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(
                                        if (isRunning) OrbitColors.EmeraldBg else OrbitColors.SurfaceContainerLow
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.WifiTethering,
                                    contentDescription = null,
                                    tint = if (isRunning) OrbitColors.EmeraldText else OrbitColors.Primary
                                )
                            }
                            Column {
                                Text(
                                    text = state.serverName.ifBlank { "OrbitFiles" },
                                    style = MaterialTheme.typography.titleSmall,
                                    color = OrbitColors.OnSurface
                                )
                                Text(
                                    text = if (isRunning) {
                                        "Port ${state.serverState.port} • Auto-NSD active"
                                    } else {
                                        "Port ${state.serverPort} • Ready to start"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = OrbitColors.SlateMuted
                                )
                            }
                        }
                        Surface(
                            shape = CircleShape,
                            color = OrbitColors.SlateTonal,
                            modifier = Modifier
                                .tvFocusHighlight(CircleShape)
                                .clickable { showServerConfigDialog = true }
                        ) {
                            Text(
                                text = "Port ${state.serverPort}",
                                style = MaterialTheme.typography.labelSmall,
                                color = OrbitColors.Primary,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }

                    if (isRunning) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = OrbitColors.SlateTonal,
                            border = BorderStroke(1.dp, OrbitColors.SlateOutline)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = primaryUrl,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = OrbitColors.Primary,
                                        fontWeight = FontWeight.Bold
                                    )
                                    if (state.serverState.addresses.size > 1) {
                                        Text(
                                            text = state.serverState.addresses.drop(1).joinToString(" • ") { it.url },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = OrbitColors.SlateMuted,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = { onCopyUrl(primaryUrl) },
                                    modifier = Modifier.tvFocusHighlight(CircleShape)
                                ) {
                                    Icon(
                                        Icons.Rounded.ContentCopy,
                                        contentDescription = "Copy URL",
                                        tint = OrbitColors.Primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }

                    state.serverState.errorMessage?.let { err ->
                        Text(
                            text = err,
                            style = MaterialTheme.typography.bodySmall,
                            color = OrbitColors.Error
                        )
                    }

                    Button(
                        onClick = onToggleServer,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isRunning) OrbitColors.Error else OrbitColors.Primary
                        ),
                        shape = CircleShape,
                        modifier = Modifier
                            .fillMaxWidth()
                            .tvFocusHighlight(CircleShape)
                    ) {
                        Icon(
                            imageVector = if (isRunning) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(if (isRunning) "Stop Server" else "Start HTTP 206 Server")
                    }
                }
            }
        }

        if (!isBatteryOptimizationIgnored) {
            item(key = "battery_optimization_card") {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = OrbitColors.SurfaceContainerLowest,
                    border = BorderStroke(1.dp, OrbitColors.SlateOutline)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Seamless Background Streaming",
                                style = MaterialTheme.typography.titleSmall,
                                color = OrbitColors.OnSurface
                            )
                            Text(
                                text = "Allow unrestricted background running so clients can browse seamlessly when the screen is off.",
                                style = MaterialTheme.typography.bodySmall,
                                color = OrbitColors.SlateMuted
                            )
                        }
                        OutlinedButton(
                            onClick = onRequestIgnoreBatteryOptimizations,
                            shape = CircleShape,
                            modifier = Modifier.tvFocusHighlight(CircleShape)
                        ) {
                            Text("Allow")
                        }
                    }
                }
            }
        }

        // Shared Folders Section
        item(key = "shares_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Shared Folders (${state.sharedFolders.size})",
                    style = MaterialTheme.typography.titleSmall,
                    color = OrbitColors.OnSurface
                )
                OutlinedButton(
                    onClick = onAddSharedFolder,
                    shape = CircleShape,
                    modifier = Modifier.tvFocusHighlight(CircleShape)
                ) {
                    Icon(Icons.Rounded.Add, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Add Folder")
                }
            }
        }

        if (state.sharedFolders.isEmpty()) {
            item(key = "empty_shares") {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = OrbitColors.SurfaceContainerLowest,
                    border = BorderStroke(1.dp, OrbitColors.SlateOutline)
                ) {
                    Text(
                        text = "No shared folders yet. Tap + Add Folder to share Downloads, Movies, or any folder on your network.",
                        style = MaterialTheme.typography.bodySmall,
                        color = OrbitColors.SlateMuted,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        } else {
            items(state.sharedFolders, key = { it.id }) { share ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = OrbitColors.SurfaceContainerLowest,
                    border = BorderStroke(1.dp, OrbitColors.SlateOutline)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Folder, null, tint = OrbitColors.Primary, modifier = Modifier.size(20.dp))
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 10.dp)
                        ) {
                            Text(
                                text = share.name,
                                style = MaterialTheme.typography.titleSmall,
                                color = OrbitColors.OnSurface
                            )
                            Text(
                                text = share.displayPath,
                                style = MaterialTheme.typography.labelSmall,
                                color = OrbitColors.SlateMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(
                            onClick = { onRemoveSharedFolder(share.id) },
                            modifier = Modifier.tvFocusHighlight(CircleShape)
                        ) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Remove", tint = OrbitColors.Error)
                        }
                    }
                }
            }
        }
    }

    if (showServerConfigDialog) {
        var nameInput by remember(state.serverName) { mutableStateOf(state.serverName) }
        var portInput by remember(state.serverPort) { mutableStateOf(state.serverPort.toString()) }
        AlertDialog(
            onDismissRequest = { showServerConfigDialog = false },
            title = { Text("Server Settings") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = nameInput,
                        onValueChange = { nameInput = it },
                        label = { Text("Server Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = portInput,
                        onValueChange = { portInput = it },
                        label = { Text("HTTP Port (1024-65535)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val port = (portInput.toIntOrNull() ?: 8080).coerceIn(1024, 65535)
                        onUpdateServerConfig(nameInput, port)
                        showServerConfigDialog = false
                    }
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { showServerConfigDialog = false }) { Text("Cancel") }
            }
        )
    }
}
