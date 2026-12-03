package com.orbitfiles.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.orbitfiles.app.data.server.TvWifiHelper
import com.orbitfiles.app.data.server.TvWifiStatus
import com.orbitfiles.app.domain.model.AppSettings
import com.orbitfiles.app.domain.model.ServerMode
import com.orbitfiles.app.domain.model.ThemeMode
import com.orbitfiles.app.ui.theme.OrbitColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSheet(
    settings: AppSettings,
    hasAllFilesAccess: Boolean,
    tmdbApiKey: String,
    onDismiss: () -> Unit,
    onThemeModeChange: (ThemeMode) -> Unit,
    onServerModeChange: (ServerMode) -> Unit,
    onMaxServerProfilesChange: (Int) -> Unit,
    onRequestAllFilesAccess: () -> Unit,
    onRequestNotifications: () -> Unit,
    onSaveTmdbApiKey: (String) -> Unit,
    onClearTmdbCache: () -> Unit,
    isTv: Boolean = false,
    tvWifiStatus: TvWifiStatus? = null,
    onSwitchWifi: (() -> Unit)? = null
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var tmdbInput by remember(tmdbApiKey) { mutableStateOf(tmdbApiKey) }
    var isEditingTmdbKey by remember(tmdbApiKey) { mutableStateOf(tmdbApiKey.isBlank()) }
    var showTmdbKey by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = OrbitColors.SurfaceContainerLowest,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = "Orbit Files Settings",
                style = MaterialTheme.typography.headlineMedium,
                color = OrbitColors.OnSurface
            )

            // Appearance Section
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "APPEARANCE",
                    style = MaterialTheme.typography.labelSmall,
                    color = OrbitColors.SlateMuted
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ThemeMode.entries.forEach { mode ->
                        val selected = settings.themeMode == mode
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (selected) OrbitColors.Primary else OrbitColors.SlateTonal,
                            border = BorderStroke(
                                1.dp,
                                if (selected) OrbitColors.Primary else OrbitColors.SlateOutline
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .tvFocusHighlight(RoundedCornerShape(12.dp))
                                .clickable { onThemeModeChange(mode) }
                        ) {
                            Text(
                                text = mode.label,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (selected) OrbitColors.OnPrimary else OrbitColors.OnSurface,
                                modifier = Modifier.padding(vertical = 10.dp, horizontal = 12.dp)
                            )
                        }
                    }
                }
            }

            // Web Server Mode & Synced Profiles (configured inside Settings)
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = OrbitColors.SlateTonal,
                border = BorderStroke(1.dp, OrbitColors.SlateOutline)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "WEB SERVER MODE & PROFILES",
                        style = MaterialTheme.typography.labelSmall,
                        color = OrbitColors.SlateMuted
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ServerMode.entries.forEach { mode ->
                            val selected = settings.serverMode == mode
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (selected) OrbitColors.Primary else OrbitColors.SurfaceContainerLowest,
                                border = BorderStroke(
                                    1.dp,
                                    if (selected) OrbitColors.Primary else OrbitColors.SlateOutline
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .tvFocusHighlight(RoundedCornerShape(12.dp))
                                    .clickable { onServerModeChange(mode) }
                            ) {
                                Text(
                                    text = mode.label.removeSuffix(" Server"),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (selected) OrbitColors.OnPrimary else OrbitColors.OnSurface,
                                    modifier = Modifier.padding(vertical = 10.dp, horizontal = 10.dp)
                                )
                            }
                        }
                    }
                    Text(
                        text = "${settings.serverMode.label}: ${settings.serverMode.subtitle}. Refresh open browser tabs after switching.",
                        style = MaterialTheme.typography.bodySmall,
                        color = OrbitColors.SlateMuted
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Max Server Profiles",
                                style = MaterialTheme.typography.titleSmall,
                                color = OrbitColors.OnSurface
                            )
                            Text(
                                text = "Default Guest profile is always available. Up to ${settings.maxServerProfiles} synced users.",
                                style = MaterialTheme.typography.bodySmall,
                                color = OrbitColors.SlateMuted
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    if (settings.maxServerProfiles > 1) {
                                        onMaxServerProfilesChange(settings.maxServerProfiles - 1)
                                    }
                                },
                                enabled = settings.maxServerProfiles > 1
                            ) {
                                Text("-")
                            }
                            Text(
                                text = settings.maxServerProfiles.toString(),
                                style = MaterialTheme.typography.titleMedium,
                                color = OrbitColors.OnSurface,
                                modifier = Modifier.padding(horizontal = 6.dp)
                            )
                            OutlinedButton(
                                onClick = {
                                    if (settings.maxServerProfiles < 10) {
                                        onMaxServerProfilesChange(settings.maxServerProfiles + 1)
                                    }
                                },
                                enabled = settings.maxServerProfiles < 10
                            ) {
                                Text("+")
                            }
                        }
                    }
                }
            }

            if (isTv && onSwitchWifi != null) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = OrbitColors.SlateTonal,
                    border = BorderStroke(1.dp, OrbitColors.SlateOutline)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "WI-FI & NETWORK",
                            style = MaterialTheme.typography.labelSmall,
                            color = OrbitColors.SlateMuted
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = tvWifiStatus?.let { TvWifiHelper.formatTvNetworkTitle(it) }
                                        ?: "Wi-Fi Connection",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = OrbitColors.OnSurface
                                )
                                Text(
                                    text = tvWifiStatus?.let { TvWifiHelper.formatTvNetworkSubtitle(it) }
                                        ?: "Open Android TV Wi-Fi settings",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = OrbitColors.SlateMuted
                                )
                            }
                            OutlinedButton(
                                onClick = onSwitchWifi,
                                shape = CircleShape,
                                modifier = Modifier.tvFocusHighlight(CircleShape)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Wifi,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.size(4.dp))
                                Text("Switch Wi-Fi")
                            }
                        }
                    }
                }
            }

            // Permissions Section
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = OrbitColors.SlateTonal,
                border = BorderStroke(1.dp, OrbitColors.SlateOutline)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "PERMISSIONS & ACCESS",
                        style = MaterialTheme.typography.labelSmall,
                        color = OrbitColors.SlateMuted
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "All Files Storage Access",
                                style = MaterialTheme.typography.titleSmall,
                                color = OrbitColors.OnSurface
                            )
                            Text(
                                text = if (hasAllFilesAccess) "Granted — full internal browsing active"
                                else "Grant to browse non-media folders directly",
                                style = MaterialTheme.typography.bodySmall,
                                color = OrbitColors.SlateMuted
                            )
                        }
                        if (hasAllFilesAccess) {
                            StatusPill(
                                text = "Active",
                                containerColor = OrbitColors.EmeraldBg,
                                contentColor = OrbitColors.EmeraldText,
                                icon = Icons.Rounded.Security
                            )
                        } else {
                            OutlinedButton(onClick = onRequestAllFilesAccess) {
                                Text("Grant")
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Server Notifications",
                                style = MaterialTheme.typography.titleSmall,
                                color = OrbitColors.OnSurface
                            )
                            Text(
                                text = "Foreground service notification for HTTP 206 LAN sharing",
                                style = MaterialTheme.typography.bodySmall,
                                color = OrbitColors.SlateMuted
                            )
                        }
                        OutlinedButton(onClick = onRequestNotifications) {
                            Icon(
                                Icons.Rounded.NotificationsActive,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.size(4.dp))
                            Text("Allow")
                        }
                    }
                }
            }

            // TMDB Metadata (BYOK) Section
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = OrbitColors.SlateTonal,
                border = BorderStroke(1.dp, OrbitColors.SlateOutline)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "TMDB METADATA (BYOK)",
                            style = MaterialTheme.typography.labelSmall,
                            color = OrbitColors.SlateMuted
                        )
                        StatusPill(
                            text = if (tmdbApiKey.isNotBlank()) "Active" else "Not Set",
                            containerColor = if (tmdbApiKey.isNotBlank()) OrbitColors.EmeraldBg else OrbitColors.SurfaceContainerLowest,
                            contentColor = if (tmdbApiKey.isNotBlank()) OrbitColors.EmeraldText else OrbitColors.SlateMuted
                        )
                    }
                    Text(
                        text = "Stored only on this Android device — never sent to browsers. Posters & info are cached locally.",
                        style = MaterialTheme.typography.bodySmall,
                        color = OrbitColors.SlateMuted
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = tmdbInput,
                            onValueChange = { tmdbInput = it },
                            enabled = isEditingTmdbKey,
                            label = { Text("TMDB API Key or Read Access Token") },
                            singleLine = true,
                            visualTransformation = if (showTmdbKey && isEditingTmdbKey) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = if (isEditingTmdbKey) {
                                {
                                    IconButton(onClick = { showTmdbKey = !showTmdbKey }) {
                                        Icon(
                                            imageVector = if (showTmdbKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                            contentDescription = if (showTmdbKey) "Hide key" else "Show key"
                                        )
                                    }
                                }
                            } else null,
                            modifier = Modifier.weight(1f)
                        )
                        if (!isEditingTmdbKey) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = OrbitColors.SurfaceContainerLowest,
                                border = BorderStroke(1.dp, OrbitColors.SlateOutline)
                            ) {
                                IconButton(
                                    onClick = { isEditingTmdbKey = true },
                                    modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp))
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Edit,
                                        contentDescription = "Edit API key",
                                        tint = OrbitColors.Primary
                                    )
                                }
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (isEditingTmdbKey) {
                            Button(
                                onClick = {
                                    val cleaned = tmdbInput.trim()
                                    if (cleaned.isNotEmpty()) {
                                        tmdbInput = cleaned
                                        isEditingTmdbKey = false
                                        showTmdbKey = false
                                        onSaveTmdbApiKey(cleaned)
                                    }
                                },
                                enabled = tmdbInput.trim().isNotEmpty() && tmdbInput.trim() != tmdbApiKey,
                                colors = ButtonDefaults.buttonColors(containerColor = OrbitColors.Primary)
                            ) {
                                Text("Save")
                            }
                            if (tmdbApiKey.isNotBlank()) {
                                OutlinedButton(
                                    onClick = {
                                        tmdbInput = tmdbApiKey
                                        isEditingTmdbKey = false
                                        showTmdbKey = false
                                    }
                                ) {
                                    Text("Cancel")
                                }
                            }
                        } else if (tmdbApiKey.isNotBlank()) {
                            OutlinedButton(
                                onClick = {
                                    tmdbInput = ""
                                    isEditingTmdbKey = true
                                    showTmdbKey = false
                                    onSaveTmdbApiKey("")
                                }
                            ) {
                                Text("Remove")
                            }
                        }
                        Spacer(modifier = Modifier.weight(1f))
                        TextButton(onClick = onClearTmdbCache) {
                            Text("Clear Cache")
                        }
                    }
                    Text(
                        text = "This product uses the TMDB API but is not endorsed or certified by TMDB.",
                        style = MaterialTheme.typography.labelSmall,
                        color = OrbitColors.SlateMuted
                    )
                }
            }
        }
    }
}
