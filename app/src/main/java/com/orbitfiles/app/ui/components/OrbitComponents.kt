package com.orbitfiles.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Lan
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.orbitfiles.app.domain.model.FileCategory
import com.orbitfiles.app.ui.navigation.OrbitTab
import com.orbitfiles.app.ui.theme.OrbitColors

@Composable
fun OrbitTopBar(
    subtitle: String,
    storageSummary: String,
    isDarkActive: Boolean,
    onToggleTheme: () -> Unit,
    onSettingsClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = OrbitColors.Surface,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(
                    WindowInsets.statusBars.union(WindowInsets.displayCutout)
                        .only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
                )
                .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(OrbitColors.SurfaceContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.AccountTree,
                    contentDescription = "Orbit Files",
                    tint = OrbitColors.Primary,
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Orbit Files",
                    style = MaterialTheme.typography.titleMedium,
                    color = OrbitColors.OnSurface,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (storageSummary.isNotBlank()) "$subtitle • $storageSummary" else subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = OrbitColors.SlateMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(
                onClick = onToggleTheme,
                modifier = Modifier.tvFocusHighlight(CircleShape)
            ) {
                Icon(
                    imageVector = if (isDarkActive) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                    contentDescription = "Toggle theme",
                    tint = OrbitColors.OnSurface
                )
            }
            IconButton(
                onClick = onSettingsClick,
                modifier = Modifier.tvFocusHighlight(CircleShape)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Settings,
                    contentDescription = "Settings",
                    tint = OrbitColors.OnSurface
                )
            }
        }
    }
}

@Composable
fun OrbitNavigationRail(
    currentTab: OrbitTab,
    isDarkActive: Boolean,
    onSelectTab: (OrbitTab) -> Unit,
    onToggleTheme: () -> Unit,
    onSettingsClick: () -> Unit,
    showWifiAction: Boolean = false,
    isWifiConnected: Boolean = true,
    onWifiClick: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    NavigationRail(
        containerColor = OrbitColors.SurfaceContainerLowest,
        contentColor = OrbitColors.OnSurface,
        modifier = modifier.fillMaxHeight(),
        header = {
            Box(
                modifier = Modifier
                    .padding(top = 12.dp, bottom = 8.dp)
                    .size(42.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(OrbitColors.SurfaceContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.AccountTree,
                    contentDescription = "Orbit Files",
                    tint = OrbitColors.Primary,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    ) {
        OrbitTab.entries.forEach { tab ->
            val selected = tab == currentTab
            val icon = tabIcon(tab)
            NavigationRailItem(
                selected = selected,
                onClick = { onSelectTab(tab) },
                modifier = Modifier
                    .padding(vertical = 4.dp)
                    .tvFocusHighlight(RoundedCornerShape(14.dp)),
                icon = {
                    Icon(imageVector = icon, contentDescription = tab.label)
                },
                label = {
                    Text(
                        text = tab.label,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                    )
                },
                colors = NavigationRailItemDefaults.colors(
                    selectedIconColor = OrbitColors.Primary,
                    selectedTextColor = OrbitColors.Primary,
                    indicatorColor = OrbitColors.CobaltIndicator,
                    unselectedIconColor = OrbitColors.SlateMuted,
                    unselectedTextColor = OrbitColors.SlateMuted
                )
            )
        }
        Spacer(modifier = Modifier.weight(1f))
        if (showWifiAction) {
            NavigationRailItem(
                selected = false,
                onClick = onWifiClick,
                modifier = Modifier
                    .padding(vertical = 4.dp)
                    .tvFocusHighlight(RoundedCornerShape(14.dp)),
                icon = {
                    Icon(
                        imageVector = if (isWifiConnected) Icons.Rounded.Wifi else Icons.Rounded.WifiOff,
                        contentDescription = "Switch Wi-Fi"
                    )
                },
                label = {
                    Text(
                        text = "Wi-Fi",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Medium
                    )
                },
                colors = NavigationRailItemDefaults.colors(
                    selectedIconColor = OrbitColors.Primary,
                    selectedTextColor = OrbitColors.Primary,
                    indicatorColor = OrbitColors.CobaltIndicator,
                    unselectedIconColor = if (isWifiConnected) OrbitColors.Primary else OrbitColors.AmberWarning,
                    unselectedTextColor = if (isWifiConnected) OrbitColors.OnSurface else OrbitColors.AmberText
                )
            )
        }
        IconButton(
            onClick = onToggleTheme,
            modifier = Modifier
                .padding(vertical = 4.dp)
                .tvFocusHighlight(CircleShape)
        ) {
            Icon(
                imageVector = if (isDarkActive) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                contentDescription = "Toggle theme",
                tint = OrbitColors.OnSurface
            )
        }
        IconButton(
            onClick = onSettingsClick,
            modifier = Modifier
                .padding(bottom = 12.dp)
                .tvFocusHighlight(CircleShape)
        ) {
            Icon(
                imageVector = Icons.Rounded.Settings,
                contentDescription = "Settings",
                tint = OrbitColors.OnSurface
            )
        }
    }
}

@Composable
fun OrbitBottomNavBar(
    currentTab: OrbitTab,
    onSelectTab: (OrbitTab) -> Unit,
    modifier: Modifier = Modifier
) {
    NavigationBar(
        containerColor = OrbitColors.SurfaceContainerLowest,
        tonalElevation = 0.dp,
        modifier = modifier
    ) {
        OrbitTab.entries.forEach { tab ->
            val selected = tab == currentTab
            val icon = tabIcon(tab)
            NavigationBarItem(
                selected = selected,
                onClick = { onSelectTab(tab) },
                modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp), enableScale = false),
                icon = {
                    Icon(imageVector = icon, contentDescription = tab.label)
                },
                label = {
                    Text(
                        text = tab.label,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                    )
                },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = OrbitColors.Primary,
                    selectedTextColor = OrbitColors.Primary,
                    indicatorColor = OrbitColors.CobaltIndicator,
                    unselectedIconColor = OrbitColors.SlateMuted,
                    unselectedTextColor = OrbitColors.SlateMuted
                )
            )
        }
    }
}

private fun tabIcon(tab: OrbitTab): ImageVector = when (tab) {
    OrbitTab.FILES -> Icons.Rounded.Folder
    OrbitTab.SHARE -> Icons.Rounded.WifiTethering
    OrbitTab.NETWORK -> Icons.Rounded.Lan
}

@Composable
fun StatusPill(
    text: String,
    containerColor: Color,
    contentColor: Color,
    icon: ImageVector? = null,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = CircleShape,
        color = containerColor,
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(12.dp)
                )
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall,
                color = contentColor,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun CategoryIconBox(
    category: FileCategory,
    isDirectory: Boolean = false,
    isRestricted: Boolean = false,
    modifier: Modifier = Modifier
) {
    val (bg, tint, icon) = when {
        isRestricted -> Triple(OrbitColors.AmberBg, OrbitColors.AmberText, Icons.Rounded.Lock)
        isDirectory -> Triple(OrbitColors.SurfaceContainer, OrbitColors.Primary, Icons.Rounded.Folder)
        category == FileCategory.DOCUMENTS_PDF -> Triple(OrbitColors.PdfBg, OrbitColors.PdfFg, Icons.Rounded.Description)
        category == FileCategory.IMAGES -> Triple(OrbitColors.EmeraldBg, OrbitColors.EmeraldText, Icons.Rounded.Image)
        category == FileCategory.VIDEOS -> Triple(OrbitColors.VideoBg, OrbitColors.VideoFg, Icons.Rounded.VideoFile)
        category == FileCategory.AUDIO -> Triple(OrbitColors.SurfaceContainer, OrbitColors.Primary, Icons.Rounded.AudioFile)
        category == FileCategory.ARCHIVES -> Triple(OrbitColors.SlateTonal, OrbitColors.SlateNavy, Icons.Rounded.FolderZip)
        category == FileCategory.APKS -> Triple(OrbitColors.SurfaceContainerLow, OrbitColors.Secondary, Icons.Rounded.Android)
        else -> Triple(OrbitColors.SlateTonal, OrbitColors.SlateMuted, Icons.AutoMirrored.Rounded.InsertDriveFile)
    }

    Box(
        modifier = modifier
            .size(40.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(bg),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(20.dp)
        )
    }
}
