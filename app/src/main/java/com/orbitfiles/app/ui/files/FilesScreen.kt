package com.orbitfiles.app.ui.files

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.SdStorage
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.orbitfiles.app.data.server.TmdbMetadataItem
import com.orbitfiles.app.data.server.TmdbSearchCandidate
import com.orbitfiles.app.domain.engine.FormatUtils
import com.orbitfiles.app.domain.model.FileItem
import com.orbitfiles.app.domain.model.FileSortField
import com.orbitfiles.app.domain.model.QuickBucket
import com.orbitfiles.app.domain.model.SortOrder
import com.orbitfiles.app.domain.model.StorageVolumeInfo
import com.orbitfiles.app.ui.components.CategoryIconBox
import com.orbitfiles.app.ui.components.StatusPill
import com.orbitfiles.app.ui.components.rememberIsWideLayout
import com.orbitfiles.app.ui.components.tvFocusHighlight
import com.orbitfiles.app.ui.theme.OrbitColors
import java.io.File

private val essentialBuckets = listOf(
    QuickBucket.DOWNLOADS,
    QuickBucket.RECENT,
    QuickBucket.IMAGES,
    QuickBucket.DOCUMENTS,
    QuickBucket.VIDEOS,
    QuickBucket.APKS
)

@Composable
fun FilesScreen(
    state: FilesUiState,
    focusSearchTrigger: Int,
    onSelectVolume: (Int) -> Unit,
    onOpenDirectory: (String) -> Unit,
    onNavigateUp: () -> Unit,
    onSelectBucket: (QuickBucket?) -> Unit,
    onSearchChange: (String) -> Unit,
    onSortChange: (FileSortField, SortOrder) -> Unit,
    onToggleViewMode: () -> Unit,
    onToggleSelect: (String) -> Unit,
    onToggleSelectAll: () -> Unit,
    onClearSelection: () -> Unit,
    onCreateFolder: (String) -> Unit,
    onRenameItem: (String, String) -> Unit,
    onDeletePaths: (List<String>) -> Unit,
    onStageClipboard: (List<String>, Boolean) -> Unit,
    onPasteClipboard: () -> Unit,
    onClearClipboard: () -> Unit,
    onOpenItem: (FileItem) -> Unit,
    onShareItems: (List<FileItem>) -> Unit,
    onRequestAllFilesAccess: () -> Unit,
    onLoadArtwork: suspend (String) -> ImageBitmap? = { null },
    onSearchTmdb: suspend (String, String) -> List<TmdbSearchCandidate> = { _, _ -> emptyList() },
    onApplyTmdbMatch: (String, Int, String) -> Unit = { _, _, _ -> },
    onResetTmdbMatch: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    var showCreateFolderDialog by remember { mutableStateOf(false) }
    var showSortMenu by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<FileItem?>(null) }
    var deleteTargets by remember { mutableStateOf<List<String>?>(null) }
    var infoTarget by remember { mutableStateOf<FileItem?>(null) }
    var showAnalyzeSheet by remember { mutableStateOf(false) }

    val isWide = rememberIsWideLayout()
    val gridColumns = if (isWide) 3 else 2

    Box(modifier = modifier.fillMaxSize().background(OrbitColors.Surface)) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 92.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Compact Storage Strip
            state.activeVolume?.let { volume ->
                item(key = "storage_strip") {
                    CompactStorageStrip(
                        volume = volume,
                        volumes = state.volumes,
                        selectedIndex = state.selectedVolumeIndex,
                        onSelectVolume = onSelectVolume,
                        onAnalyzeClick = { showAnalyzeSheet = true }
                    )
                }
            }

            // Essential Quick Filters
            item(key = "quick_buckets") {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(essentialBuckets) { bucket ->
                        val selected = state.activeBucket == bucket
                        val badge = if (bucket == QuickBucket.DOWNLOADS && state.downloadsCount > 0) {
                            state.downloadsCount
                        } else null
                        QuickBucketChip(
                            bucket = bucket,
                            selected = selected,
                            badgeCount = badge,
                            onClick = { onSelectBucket(bucket) }
                        )
                    }
                }
            }

            // Breadcrumbs + Storage Access Pill
            item(key = "breadcrumbs") {
                BreadcrumbBar(
                    rootPath = state.activeVolume?.rootPath.orEmpty(),
                    currentPath = state.currentPath,
                    activeBucket = state.activeBucket,
                    hasAllFilesAccess = state.hasAllFilesAccess,
                    onNavigateUp = onNavigateUp,
                    onPathClick = onOpenDirectory,
                    onClearBucket = { onSelectBucket(null) },
                    onRequestAllFilesAccess = onRequestAllFilesAccess
                )
            }

            // Search, Sort, View Row
            item(key = "search_bar") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = OrbitColors.SurfaceContainerLowest,
                        border = BorderStroke(1.dp, OrbitColors.SlateOutline),
                        modifier = Modifier
                            .weight(1f)
                            .height(42.dp)
                            .tvFocusHighlight(CircleShape, enableScale = false)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = null,
                                tint = OrbitColors.SlateMuted,
                                modifier = Modifier.size(18.dp)
                            )
                            Box(modifier = Modifier.weight(1f)) {
                                if (state.searchQuery.isEmpty()) {
                                    val isVolumeRoot = state.activeVolume?.rootPath?.let { root ->
                                        state.currentPath.isNotBlank() &&
                                            File(state.currentPath).absolutePath == File(root).absolutePath
                                    } ?: false
                                    val folderLabel = state.activeBucket?.label
                                        ?: if (isVolumeRoot) state.activeVolume?.label.orEmpty().ifBlank { "Storage" }
                                        else File(state.currentPath).name.ifBlank { "Storage" }
                                    Text(
                                        text = "Search in $folderLabel...",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = OrbitColors.SlateMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                BasicTextField(
                                    value = state.searchQuery,
                                    onValueChange = onSearchChange,
                                    singleLine = true,
                                    cursorBrush = SolidColor(OrbitColors.Primary),
                                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                                        color = OrbitColors.OnSurface
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            if (state.searchQuery.isNotEmpty()) {
                                IconButton(
                                    onClick = { onSearchChange("") },
                                    modifier = Modifier.size(24.dp)
                                ) {
                                    Icon(
                                        Icons.Rounded.Close,
                                        contentDescription = "Clear",
                                        tint = OrbitColors.SlateMuted,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }

                    Box {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = OrbitColors.SurfaceContainerLowest,
                            border = BorderStroke(1.dp, OrbitColors.SlateOutline),
                            modifier = Modifier
                                .size(42.dp)
                                .tvFocusHighlight(RoundedCornerShape(12.dp))
                                .clickable { showSortMenu = true }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.AutoMirrored.Rounded.Sort,
                                    contentDescription = "Sort",
                                    tint = OrbitColors.OnSurface
                                )
                            }
                        }
                        DropdownMenu(
                            expanded = showSortMenu,
                            onDismissRequest = { showSortMenu = false }
                        ) {
                            FileSortField.entries.forEach { field ->
                                DropdownMenuItem(
                                    text = {
                                        val suffix = if (state.sortField == field) {
                                            if (state.sortOrder == SortOrder.ASCENDING) " ↑" else " ↓"
                                        } else ""
                                        Text("${field.name.lowercase().replaceFirstChar { it.uppercase() }}$suffix")
                                    },
                                    onClick = {
                                        val nextOrder = if (state.sortField == field && state.sortOrder == SortOrder.ASCENDING) {
                                            SortOrder.DESCENDING
                                        } else {
                                            SortOrder.ASCENDING
                                        }
                                        onSortChange(field, nextOrder)
                                        showSortMenu = false
                                    }
                                )
                            }
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = OrbitColors.SurfaceContainerLowest,
                        border = BorderStroke(1.dp, OrbitColors.SlateOutline),
                        modifier = Modifier
                            .size(42.dp)
                            .tvFocusHighlight(RoundedCornerShape(12.dp))
                            .clickable(onClick = onToggleViewMode)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (state.isGridView) {
                                    Icons.AutoMirrored.Rounded.ViewList
                                } else {
                                    Icons.Rounded.GridView
                                },
                                contentDescription = "Toggle view",
                                tint = OrbitColors.OnSurface
                            )
                        }
                    }
                }
            }

            // Clipboard Bar (only shown when staging copy/move)
            if (state.clipboardPaths.isNotEmpty()) {
                item(key = "clipboard_bar") {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = OrbitColors.CobaltWash,
                        border = BorderStroke(1.dp, OrbitColors.ElectricCobalt.copy(alpha = 0.3f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "${state.clipboardPaths.size} item(s) ready to ${if (state.clipboardIsMove) "move" else "copy"}",
                                style = MaterialTheme.typography.labelMedium,
                                color = OrbitColors.Primary,
                                modifier = Modifier.weight(1f)
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                TextButton(onClick = onClearClipboard) { Text("Cancel") }
                                Button(
                                    onClick = onPasteClipboard,
                                    colors = ButtonDefaults.buttonColors(containerColor = OrbitColors.Primary),
                                    shape = CircleShape,
                                    modifier = Modifier.tvFocusHighlight(CircleShape)
                                ) {
                                    Icon(Icons.Rounded.ContentPaste, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Paste")
                                }
                            }
                        }
                    }
                }
            }

            // Item Count + Selection Actions
            item(key = "list_header") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        val selectedText = if (state.selectedPaths.isNotEmpty()) {
                            "${state.items.size} items • ${state.selectedPaths.size} selected"
                        } else {
                            "${state.items.size} items"
                        }
                        Text(
                            text = selectedText,
                            style = MaterialTheme.typography.labelSmall,
                            color = OrbitColors.SlateMuted
                        )
                        Text(
                            text = if (state.selectedPaths.isNotEmpty()) "Clear" else "Select All",
                            style = MaterialTheme.typography.labelMedium,
                            color = OrbitColors.Primary,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .tvFocusHighlight(RoundedCornerShape(6.dp))
                                .clickable {
                                    if (state.selectedPaths.isNotEmpty()) onClearSelection() else onToggleSelectAll()
                                }
                                .padding(horizontal = 4.dp, vertical = 2.dp)
                        )
                    }

                    if (state.selectedPaths.isNotEmpty()) {
                        val selectedItems = state.items.filter { it.path in state.selectedPaths }
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = OrbitColors.SurfaceContainerLowest,
                            border = BorderStroke(1.dp, OrbitColors.SlateOutline)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.SpaceEvenly
                            ) {
                                TextButton(onClick = { onStageClipboard(state.selectedPaths.toList(), false) }) {
                                    Icon(Icons.Rounded.ContentCopy, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Copy")
                                }
                                TextButton(onClick = { onStageClipboard(state.selectedPaths.toList(), true) }) {
                                    Icon(Icons.AutoMirrored.Rounded.DriveFileMove, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Move")
                                }
                                TextButton(onClick = { onShareItems(selectedItems) }) {
                                    Icon(Icons.Rounded.Share, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Share")
                                }
                                TextButton(onClick = { deleteTargets = state.selectedPaths.toList() }) {
                                    Icon(Icons.Rounded.DeleteOutline, null, tint = OrbitColors.Error, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Delete", color = OrbitColors.Error)
                                }
                            }
                        }
                    }
                }
            }

            if (state.items.isEmpty() && !state.isLoading) {
                item(key = "empty") {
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
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = if (!state.hasAllFilesAccess) {
                                    "Storage access needed"
                                } else {
                                    "No files here"
                                },
                                style = MaterialTheme.typography.titleSmall,
                                color = OrbitColors.OnSurface
                            )
                            Text(
                                text = if (!state.hasAllFilesAccess) {
                                    "Grant All Files Access to browse folders directly."
                                } else {
                                    "Try clearing search or switching filters."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = OrbitColors.SlateMuted
                            )
                            if (!state.hasAllFilesAccess) {
                                Button(
                                    onClick = onRequestAllFilesAccess,
                                    colors = ButtonDefaults.buttonColors(containerColor = OrbitColors.Primary),
                                    shape = CircleShape,
                                    modifier = Modifier.tvFocusHighlight(CircleShape)
                                ) {
                                    Text("Grant Access")
                                }
                            }
                        }
                    }
                }
            } else if (!state.isGridView) {
                items(state.items, key = { it.path }) { item ->
                    FileRowCard(
                        item = item,
                        tmdbMeta = state.tmdbByPath[item.path],
                        isSelected = item.path in state.selectedPaths,
                        selectionActive = state.selectedPaths.isNotEmpty(),
                        onLoadArtwork = onLoadArtwork,
                        onClick = {
                            when {
                                state.selectedPaths.isNotEmpty() && !item.isRestricted -> onToggleSelect(item.path)
                                item.isDirectory && !item.isRestricted -> onOpenDirectory(item.path)
                                !item.isRestricted -> onOpenItem(item)
                                else -> infoTarget = item
                            }
                        },
                        onLongClick = {
                            if (!item.isRestricted) onToggleSelect(item.path)
                        },
                        onCopy = { onStageClipboard(listOf(item.path), false) },
                        onMove = { onStageClipboard(listOf(item.path), true) },
                        onRename = { renameTarget = item },
                        onDelete = { deleteTargets = listOf(item.path) },
                        onShare = { onShareItems(listOf(item)) },
                        onInfo = { infoTarget = item }
                    )
                }
            } else {
                item(key = "grid_block") {
                    val rows = state.items.chunked(gridColumns)
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        rows.forEach { rowItems ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                rowItems.forEach { item ->
                                    FileGridCard(
                                        item = item,
                                        tmdbMeta = state.tmdbByPath[item.path],
                                        isSelected = item.path in state.selectedPaths,
                                        onLoadArtwork = onLoadArtwork,
                                        onClick = {
                                            when {
                                                state.selectedPaths.isNotEmpty() && !item.isRestricted -> onToggleSelect(item.path)
                                                item.isDirectory && !item.isRestricted -> onOpenDirectory(item.path)
                                                !item.isRestricted -> onOpenItem(item)
                                                else -> infoTarget = item
                                            }
                                        },
                                        onLongClick = { if (!item.isRestricted) onToggleSelect(item.path) },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                repeat(gridColumns - rowItems.size) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = { showCreateFolderDialog = true },
            containerColor = OrbitColors.Primary,
            contentColor = OrbitColors.OnPrimary,
            shape = CircleShape,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp)
                .tvFocusHighlight(CircleShape)
        ) {
            Icon(Icons.Rounded.CreateNewFolder, contentDescription = "New Folder")
        }
    }

    if (showCreateFolderDialog) {
        CreateFolderDialog(
            onDismiss = { showCreateFolderDialog = false },
            onCreate = {
                onCreateFolder(it)
                showCreateFolderDialog = false
            }
        )
    }
    renameTarget?.let { target ->
        RenameItemDialog(
            item = target,
            onDismiss = { renameTarget = null },
            onRename = { newName ->
                onRenameItem(target.path, newName)
                renameTarget = null
            }
        )
    }
    deleteTargets?.let { targets ->
        DeleteConfirmDialog(
            count = targets.size,
            onDismiss = { deleteTargets = null },
            onConfirm = {
                onDeletePaths(targets)
                deleteTargets = null
            }
        )
    }
    infoTarget?.let { target ->
        FileInfoDialog(
            item = target,
            tmdbMeta = state.tmdbByPath[target.path],
            tmdbConfigured = state.tmdbConfigured,
            onLoadArtwork = onLoadArtwork,
            onSearchTmdb = onSearchTmdb,
            onApplyTmdbMatch = onApplyTmdbMatch,
            onResetTmdbMatch = onResetTmdbMatch,
            onDismiss = { infoTarget = null }
        )
    }
    if (showAnalyzeSheet && state.activeVolume != null) {
        StorageAnalyzeSheet(
            volume = state.activeVolume!!,
            onDismiss = { showAnalyzeSheet = false }
        )
    }
}

@Composable
private fun CompactStorageStrip(
    volume: StorageVolumeInfo,
    volumes: List<StorageVolumeInfo>,
    selectedIndex: Int,
    onSelectVolume: (Int) -> Unit,
    onAnalyzeClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = OrbitColors.SurfaceContainerLowest,
        border = BorderStroke(1.dp, OrbitColors.SlateOutline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = if (volume.isRemovable) Icons.Rounded.SdStorage else Icons.Rounded.PhoneAndroid,
                        contentDescription = null,
                        tint = OrbitColors.Primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = volume.label,
                        style = MaterialTheme.typography.titleSmall,
                        color = OrbitColors.OnSurface
                    )
                    Text(
                        text = "${FormatUtils.formatBytes(volume.freeBytes)} free",
                        style = MaterialTheme.typography.labelMedium,
                        color = OrbitColors.EmeraldText
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (volumes.size > 1) {
                        val nextIdx = (selectedIndex + 1) % volumes.size
                        Surface(
                            shape = CircleShape,
                            color = OrbitColors.SurfaceContainerLow,
                            modifier = Modifier
                                .tvFocusHighlight(CircleShape)
                                .clickable { onSelectVolume(nextIdx) }
                        ) {
                            Text(
                                text = volumes[nextIdx].label,
                                style = MaterialTheme.typography.labelSmall,
                                color = OrbitColors.Primary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                    Surface(
                        shape = CircleShape,
                        color = OrbitColors.SlateTonal,
                        modifier = Modifier
                            .tvFocusHighlight(CircleShape)
                            .clickable(onClick = onAnalyzeClick)
                    ) {
                        Text(
                            text = "Breakdown",
                            style = MaterialTheme.typography.labelSmall,
                            color = OrbitColors.OnSurface,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            val total = volume.totalBytes.coerceAtLeast(1L).toFloat()
            val mediaFrac = (volume.mediaBytes / total).coerceIn(0f, 1f)
            val appsFrac = (volume.appsBytes / total).coerceIn(0f, 1f - mediaFrac)
            val systemFrac = (volume.systemBytes / total).coerceIn(0f, 1f - mediaFrac - appsFrac)
            val freeFrac = (1f - mediaFrac - appsFrac - systemFrac).coerceAtLeast(0f)

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(CircleShape)
                    .background(OrbitColors.SlateTonal),
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                if (mediaFrac > 0.01f) {
                    Box(modifier = Modifier.weight(mediaFrac).height(6.dp).background(OrbitColors.ElectricCobalt))
                }
                if (appsFrac > 0.01f) {
                    Box(modifier = Modifier.weight(appsFrac).height(6.dp).background(OrbitColors.Primary))
                }
                if (systemFrac > 0.01f) {
                    Box(modifier = Modifier.weight(systemFrac).height(6.dp).background(OrbitColors.SlateMuted))
                }
                if (freeFrac > 0.01f) {
                    Box(modifier = Modifier.weight(freeFrac).height(6.dp).background(OrbitColors.SlateTonal))
                }
            }
        }
    }
}

@Composable
private fun QuickBucketChip(
    bucket: QuickBucket,
    selected: Boolean,
    badgeCount: Int?,
    onClick: () -> Unit
) {
    val icon = when (bucket) {
        QuickBucket.RECENT -> Icons.Rounded.History
        QuickBucket.DOWNLOADS -> Icons.Rounded.Download
        QuickBucket.IMAGES -> Icons.Rounded.Image
        else -> Icons.Rounded.Tune
    }
    Surface(
        shape = CircleShape,
        color = if (selected) OrbitColors.Primary else OrbitColors.SurfaceContainerLowest,
        border = BorderStroke(1.dp, if (selected) OrbitColors.Primary else OrbitColors.SlateOutline),
        modifier = Modifier
            .tvFocusHighlight(CircleShape)
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) OrbitColors.OnPrimary else OrbitColors.SlateNavy,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = bucket.label,
                style = MaterialTheme.typography.labelLarge,
                color = if (selected) OrbitColors.OnPrimary else OrbitColors.OnSurface
            )
            if (badgeCount != null) {
                Surface(
                    shape = CircleShape,
                    color = if (selected) OrbitColors.OnPrimary.copy(alpha = 0.2f) else OrbitColors.SurfaceContainer
                ) {
                    Text(
                        text = badgeCount.toString(),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (selected) OrbitColors.OnPrimary else OrbitColors.Primary,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun BreadcrumbBar(
    rootPath: String,
    currentPath: String,
    activeBucket: QuickBucket?,
    hasAllFilesAccess: Boolean,
    onNavigateUp: () -> Unit,
    onPathClick: (String) -> Unit,
    onClearBucket: () -> Unit,
    onRequestAllFilesAccess: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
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
            if (activeBucket != null) {
                Text(
                    text = "Quick View",
                    style = MaterialTheme.typography.labelMedium,
                    color = OrbitColors.SlateMuted,
                    modifier = Modifier.clickable(onClick = onClearBucket)
                )
                Icon(Icons.Rounded.ChevronRight, null, tint = OrbitColors.SlateMuted, modifier = Modifier.size(16.dp))
                Text(
                    text = activeBucket.label,
                    style = MaterialTheme.typography.labelMedium,
                    color = OrbitColors.OnSurface,
                    fontWeight = FontWeight.Bold
                )
            } else {
                val relative = if (rootPath.isNotEmpty() && currentPath.startsWith(rootPath)) {
                    currentPath.removePrefix(rootPath).trimStart('/')
                } else {
                    currentPath.trimStart('/')
                }
                val segments = if (relative.isEmpty()) emptyList() else relative.split('/')

                Text(
                    text = "Internal",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (segments.isEmpty()) OrbitColors.OnSurface else OrbitColors.SlateMuted,
                    fontWeight = if (segments.isEmpty()) FontWeight.Bold else FontWeight.Medium,
                    modifier = Modifier.clickable {
                        if (rootPath.isNotEmpty()) onPathClick(rootPath)
                    }
                )
                var running = rootPath.trimEnd('/')
                segments.forEachIndexed { idx, seg ->
                    running = "$running/$seg"
                    val target = running
                    val isLast = idx == segments.lastIndex
                    Icon(Icons.Rounded.ChevronRight, null, tint = OrbitColors.SlateMuted, modifier = Modifier.size(16.dp))
                    Text(
                        text = seg,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (isLast) OrbitColors.OnSurface else OrbitColors.SlateMuted,
                        fontWeight = if (isLast) FontWeight.Bold else FontWeight.Medium,
                        modifier = Modifier.clickable { onPathClick(target) }
                    )
                }
            }
        }

        if (!hasAllFilesAccess) {
            Spacer(Modifier.width(8.dp))
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = OrbitColors.AmberBg,
                modifier = Modifier
                    .tvFocusHighlight(RoundedCornerShape(8.dp))
                    .clickable(onClick = onRequestAllFilesAccess)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        Icons.Rounded.Shield,
                        contentDescription = null,
                        tint = OrbitColors.AmberText,
                        modifier = Modifier.size(12.dp)
                    )
                    Text(
                        text = "Grant Access",
                        style = MaterialTheme.typography.labelSmall,
                        color = OrbitColors.AmberText
                    )
                }
            }
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun FileRowCard(
    item: FileItem,
    tmdbMeta: TmdbMetadataItem?,
    isSelected: Boolean,
    selectionActive: Boolean,
    onLoadArtwork: suspend (String) -> ImageBitmap?,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onCopy: () -> Unit,
    onMove: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onShare: () -> Unit,
    onInfo: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val matched = tmdbMeta?.matched == true && tmdbMeta.title.isNotBlank()
    val artUrl = if (matched) (tmdbMeta?.backdropUrl ?: tmdbMeta?.posterUrl) else null
    val artBitmap by produceState<ImageBitmap?>(initialValue = null, artUrl) {
        value = if (!artUrl.isNullOrBlank()) onLoadArtwork(artUrl) else null
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (isSelected) OrbitColors.CobaltWash else OrbitColors.SurfaceContainerLowest,
        border = BorderStroke(
            1.dp,
            if (isSelected) OrbitColors.ElectricCobalt else OrbitColors.SlateOutline
        ),
        modifier = Modifier
            .fillMaxWidth()
            .tvFocusHighlight(RoundedCornerShape(14.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (selectionActive && !item.isRestricted) {
                Checkbox(
                    checked = isSelected,
                    onCheckedChange = { onLongClick() },
                    modifier = Modifier.padding(end = 6.dp)
                )
            }
            if (artBitmap != null) {
                Image(
                    bitmap = artBitmap!!,
                    contentDescription = tmdbMeta?.title ?: item.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .width(52.dp)
                        .height(36.dp)
                        .clip(RoundedCornerShape(8.dp))
                )
            } else {
                CategoryIconBox(
                    category = item.category,
                    isDirectory = item.isDirectory,
                    isRestricted = item.isRestricted
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                val displayName = if (matched) {
                    val m = tmdbMeta!!
                    if (m.year != null) "${m.title} (${m.year})" else m.title
                } else {
                    item.name
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = displayName,
                        style = MaterialTheme.typography.titleSmall,
                        color = OrbitColors.OnSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (matched && tmdbMeta?.rating != null) {
                        StatusPill(
                            text = "★ ${String.format("%.1f", tmdbMeta.rating)}",
                            containerColor = OrbitColors.AmberBg,
                            contentColor = OrbitColors.AmberText
                        )
                    }
                }
                val meta = if (item.isRestricted) {
                    "System Restricted"
                } else if (item.isDirectory) {
                    val countStr = item.childCount?.let { "$it items" } ?: "Folder"
                    "$countStr • ${FormatUtils.formatRelativeDate(item.lastModifiedMillis)}"
                } else if (matched && tmdbMeta?.genres?.isNotEmpty() == true) {
                    "${FormatUtils.formatBytes(item.sizeBytes)} • ${tmdbMeta.genres.take(2).joinToString(", ")}"
                } else {
                    "${FormatUtils.formatBytes(item.sizeBytes)} • ${FormatUtils.formatRelativeDate(item.lastModifiedMillis)}"
                }
                Text(
                    text = meta,
                    style = MaterialTheme.typography.labelMedium,
                    color = OrbitColors.SlateMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (item.isRestricted) {
                    StatusPill(
                        text = "Restricted",
                        containerColor = OrbitColors.AmberBg,
                        contentColor = OrbitColors.AmberText,
                        icon = Icons.Rounded.Lock
                    )
                }
            }
            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier.tvFocusHighlight(CircleShape)
                ) {
                    Icon(
                        Icons.Rounded.MoreVert,
                        contentDescription = "Actions",
                        tint = OrbitColors.SlateMuted
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false }
                ) {
                    if (!item.isRestricted) {
                        DropdownMenuItem(
                            text = { Text("Copy") },
                            onClick = { menuExpanded = false; onCopy() }
                        )
                        DropdownMenuItem(
                            text = { Text("Move") },
                            onClick = { menuExpanded = false; onMove() }
                        )
                        DropdownMenuItem(
                            text = { Text("Rename") },
                            onClick = { menuExpanded = false; onRename() }
                        )
                        if (!item.isDirectory) {
                            DropdownMenuItem(
                                text = { Text("Share") },
                                onClick = { menuExpanded = false; onShare() }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("Delete", color = OrbitColors.Error) },
                            onClick = { menuExpanded = false; onDelete() }
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("Properties") },
                        onClick = { menuExpanded = false; onInfo() }
                    )
                }
            }
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun FileGridCard(
    item: FileItem,
    tmdbMeta: TmdbMetadataItem?,
    isSelected: Boolean,
    onLoadArtwork: suspend (String) -> ImageBitmap?,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val matched = tmdbMeta?.matched == true && tmdbMeta.title.isNotBlank()
    val artUrl = if (matched) (tmdbMeta?.backdropUrl ?: tmdbMeta?.posterUrl) else null
    val artBitmap by produceState<ImageBitmap?>(initialValue = null, artUrl) {
        value = if (!artUrl.isNullOrBlank()) onLoadArtwork(artUrl) else null
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (isSelected) OrbitColors.CobaltWash else OrbitColors.SurfaceContainerLowest,
        border = BorderStroke(1.dp, if (isSelected) OrbitColors.ElectricCobalt else OrbitColors.SlateOutline),
        modifier = modifier
            .tvFocusHighlight(RoundedCornerShape(14.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (artBitmap != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(104.dp)
                ) {
                    Image(
                        bitmap = artBitmap!!,
                        contentDescription = tmdbMeta?.title ?: item.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color.Black.copy(alpha = 0.25f), Color.Black.copy(alpha = 0.55f))
                                )
                            )
                    )
                    if (isSelected) {
                        Icon(
                            Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = OrbitColors.Primary,
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(8.dp)
                                .size(18.dp)
                        )
                    }
                    if (tmdbMeta?.rating != null) {
                        StatusPill(
                            text = "★ ${String.format("%.1f", tmdbMeta.rating)}",
                            containerColor = Color.Black.copy(alpha = 0.72f),
                            contentColor = Color(0xFFFBBF24),
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(8.dp)
                        )
                    }
                }
            }
            Column(
                modifier = Modifier.padding(
                    start = 12.dp,
                    end = 12.dp,
                    top = if (artBitmap != null) 2.dp else 12.dp,
                    bottom = 12.dp
                ),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (artBitmap == null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        CategoryIconBox(
                            category = item.category,
                            isDirectory = item.isDirectory,
                            isRestricted = item.isRestricted
                        )
                        if (isSelected) {
                            Icon(
                                Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = OrbitColors.Primary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
                val displayName = if (matched) {
                    val m = tmdbMeta!!
                    if (m.year != null) "${m.title} (${m.year})" else m.title
                } else {
                    item.name
                }
                Text(
                    text = displayName,
                    style = MaterialTheme.typography.titleSmall,
                    color = OrbitColors.OnSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                val subMeta = when {
                    item.isDirectory -> "${item.childCount ?: 0} items"
                    matched && tmdbMeta?.genres?.isNotEmpty() == true ->
                        "${FormatUtils.formatBytes(item.sizeBytes)} • ${tmdbMeta.genres.first()}"
                    else -> FormatUtils.formatBytes(item.sizeBytes)
                }
                Text(
                    text = subMeta,
                    style = MaterialTheme.typography.labelSmall,
                    color = OrbitColors.SlateMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
