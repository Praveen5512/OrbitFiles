package com.orbitfiles.app.ui.files

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.orbitfiles.app.data.server.TmdbMetadataItem
import com.orbitfiles.app.data.server.TmdbSearchCandidate
import com.orbitfiles.app.domain.engine.FormatUtils
import com.orbitfiles.app.domain.model.FileCategory
import com.orbitfiles.app.domain.model.FileItem
import com.orbitfiles.app.domain.model.StorageVolumeInfo
import com.orbitfiles.app.ui.components.CategoryIconBox
import com.orbitfiles.app.ui.theme.OrbitColors
import kotlinx.coroutines.launch

@Composable
fun CreateFolderDialog(
    onDismiss: () -> Unit,
    onCreate: (String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New Folder") },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Folder name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(
                onClick = { onCreate(name) },
                enabled = name.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = OrbitColors.Primary)
            ) {
                Text("Create")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun RenameItemDialog(
    item: FileItem,
    onDismiss: () -> Unit,
    onRename: (String) -> Unit
) {
    var name by remember(item) { mutableStateOf(item.name) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Rename") },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("New name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(
                onClick = { onRename(name) },
                enabled = name.isNotBlank() && name != item.name,
                colors = ButtonDefaults.buttonColors(containerColor = OrbitColors.Primary)
            ) {
                Text("Rename")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun DeleteConfirmDialog(
    count: Int,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Delete $count item(s)?") },
        text = { Text("Selected files or folders will be permanently removed from storage.") },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(containerColor = OrbitColors.Error)
            ) {
                Text("Delete")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun FileInfoDialog(
    item: FileItem,
    tmdbMeta: TmdbMetadataItem? = null,
    tmdbConfigured: Boolean = false,
    onLoadArtwork: suspend (String) -> ImageBitmap? = { null },
    onSearchTmdb: suspend (String, String) -> List<TmdbSearchCandidate> = { _, _ -> emptyList() },
    onApplyTmdbMatch: (String, Int, String) -> Unit = { _, _, _ -> },
    onResetTmdbMatch: (String) -> Unit = {},
    onDismiss: () -> Unit
) {
    var showFixMatchDialog by remember { mutableStateOf(false) }
    val posterUrl = tmdbMeta?.takeIf { it.matched }?.let { it.posterUrl ?: it.backdropUrl }
    val posterBmp by produceState<ImageBitmap?>(initialValue = null, posterUrl) {
        value = if (!posterUrl.isNullOrBlank()) onLoadArtwork(posterUrl) else null
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                CategoryIconBox(
                    category = item.category,
                    isDirectory = item.isDirectory,
                    isRestricted = item.isRestricted
                )
                Text(
                    text = tmdbMeta?.takeIf { it.matched && it.title.isNotBlank() }?.let {
                        if (it.year != null) "${it.title} (${it.year})" else it.title
                    } ?: item.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (tmdbMeta?.matched == true) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = OrbitColors.SurfaceContainerLow,
                        border = BorderStroke(1.dp, OrbitColors.SlateOutline)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                if (posterBmp != null) {
                                    Image(
                                        bitmap = posterBmp!!,
                                        contentDescription = tmdbMeta.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .width(64.dp)
                                            .height(94.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                    )
                                }
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    val sub = listOfNotNull(
                                        tmdbMeta.year?.toString(),
                                        tmdbMeta.rating?.let { "★ ${String.format("%.1f", it)}" },
                                        tmdbMeta.genres.take(2).takeIf { it.isNotEmpty() }?.joinToString(", ")
                                    ).joinToString(" • ")
                                    if (sub.isNotBlank()) {
                                        Text(
                                            text = sub,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = OrbitColors.Primary,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                    if (tmdbMeta.overview.isNotBlank()) {
                                        Text(
                                            text = tmdbMeta.overview,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = OrbitColors.SlateMuted,
                                            maxLines = 5,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                            if (tmdbConfigured) {
                                OutlinedButton(
                                    onClick = { showFixMatchDialog = true },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("Fix TMDB Match")
                                }
                            }
                        }
                    }
                } else if (!item.isDirectory && item.category == FileCategory.VIDEOS && tmdbConfigured) {
                    OutlinedButton(
                        onClick = { showFixMatchDialog = true },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Match with TMDB")
                    }
                }

                InfoRow("Filename", item.name)
                InfoRow("Type", if (item.isDirectory) "Directory" else "${item.category.displayName} (${item.mimeType})")
                InfoRow("Size", if (item.isDirectory) "${item.childCount ?: 0} items" else FormatUtils.formatBytes(item.sizeBytes))
                InfoRow("Modified", FormatUtils.formatFullDateTime(item.lastModifiedMillis))
                InfoRow("Created", FormatUtils.formatFullDateTime(item.createdMillis))
                InfoRow("Path", item.path)
                if (item.isSymlink) InfoRow("Link", "Symbolic link")
                if (item.isRestricted) InfoRow("Access", "Android scoped system restriction")
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )

    if (showFixMatchDialog) {
        TmdbFixMatchDialog(
            item = item,
            tmdbMeta = tmdbMeta,
            onLoadArtwork = onLoadArtwork,
            onSearchTmdb = onSearchTmdb,
            onSelectCandidate = { cand ->
                showFixMatchDialog = false
                onApplyTmdbMatch(item.path, cand.tmdbId, cand.mediaType)
            },
            onResetAutoMatch = {
                showFixMatchDialog = false
                onResetTmdbMatch(item.path)
            },
            onDismiss = { showFixMatchDialog = false }
        )
    }
}

@Composable
private fun TmdbFixMatchDialog(
    item: FileItem,
    tmdbMeta: TmdbMetadataItem?,
    onLoadArtwork: suspend (String) -> ImageBitmap?,
    onSearchTmdb: suspend (String, String) -> List<TmdbSearchCandidate>,
    onSelectCandidate: (TmdbSearchCandidate) -> Unit,
    onResetAutoMatch: () -> Unit,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var query by remember(item.path) {
        mutableStateOf(
            tmdbMeta?.parsedTitle?.ifBlank { null }
                ?: tmdbMeta?.title?.ifBlank { null }
                ?: item.name.substringBeforeLast('.')
        )
    }
    var mediaType by remember(item.path) {
        mutableStateOf(if (tmdbMeta?.mediaType == "tv") "tv" else "multi")
    }
    var results by remember { mutableStateOf<List<TmdbSearchCandidate>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }

    fun triggerSearch() {
        val q = query.trim()
        if (q.isEmpty()) return
        searching = true
        scope.launch {
            results = runCatching { onSearchTmdb(q, mediaType) }.getOrDefault(emptyList())
            searching = false
        }
    }

    LaunchedEffect(item.path) {
        triggerSearch()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Match with TMDB") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.labelSmall,
                    color = OrbitColors.SlateMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        label = { Text("Title") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = { triggerSearch() },
                        colors = ButtonDefaults.buttonColors(containerColor = OrbitColors.Primary)
                    ) {
                        Text("Go")
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("multi" to "All", "movie" to "Movie", "tv" to "TV").forEach { (key, label) ->
                        FilterChip(
                            selected = mediaType == key,
                            onClick = {
                                mediaType = key
                                triggerSearch()
                            },
                            label = { Text(label) }
                        )
                    }
                }
                if (searching) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = OrbitColors.Primary)
                }
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 120.dp, max = 260.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (!searching && results.isEmpty()) {
                        item {
                            Text(
                                text = "No TMDB matches found. Try a shorter title.",
                                style = MaterialTheme.typography.bodySmall,
                                color = OrbitColors.SlateMuted
                            )
                        }
                    } else {
                        items(results, key = { "${it.mediaType}_${it.tmdbId}" }) { cand ->
                            val thumbBmp by produceState<ImageBitmap?>(initialValue = null, cand.posterUrl) {
                                value = cand.posterUrl?.let { onLoadArtwork(it) }
                            }
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = OrbitColors.SurfaceContainerLow,
                                border = BorderStroke(1.dp, OrbitColors.SlateOutline),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSelectCandidate(cand) }
                            ) {
                                Row(
                                    modifier = Modifier.padding(8.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (thumbBmp != null) {
                                        Image(
                                            bitmap = thumbBmp!!,
                                            contentDescription = cand.title,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .width(40.dp)
                                                .height(58.dp)
                                                .clip(RoundedCornerShape(6.dp))
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = cand.title,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = OrbitColors.OnSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        val metaLine = listOfNotNull(
                                            if (cand.mediaType == "tv") "TV" else "Movie",
                                            cand.year?.toString(),
                                            cand.rating?.let { "★ ${String.format("%.1f", it)}" }
                                        ).joinToString(" • ")
                                        Text(
                                            text = metaLine,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = OrbitColors.Primary
                                        )
                                        if (cand.overview.isNotBlank()) {
                                            Text(
                                                text = cand.overview,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = OrbitColors.SlateMuted,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onResetAutoMatch) { Text("Reset Auto") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun InfoRow(label: String, value: String) {
    Column {
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = OrbitColors.SlateMuted)
        Text(text = value, style = MaterialTheme.typography.labelMedium, color = OrbitColors.OnSurface)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StorageAnalyzeSheet(
    volume: StorageVolumeInfo,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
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
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "${volume.label} Breakdown",
                style = MaterialTheme.typography.headlineMedium,
                color = OrbitColors.OnSurface
            )
            Text(
                text = "${FormatUtils.formatBytes(volume.usedBytes)} used of ${FormatUtils.formatBytes(volume.totalBytes)} • ${FormatUtils.formatBytes(volume.freeBytes)} free",
                style = MaterialTheme.typography.labelMedium,
                color = OrbitColors.SlateMuted
            )

            val totalSampled = volume.categoryBytes.values.sum().coerceAtLeast(1L)
            FileCategory.entries.forEach { category ->
                val bytes = volume.categoryBytes[category] ?: 0L
                val count = volume.categoryCounts[category] ?: 0
                val fraction = (bytes.toFloat() / totalSampled.toFloat()).coerceIn(0f, 1f)
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = OrbitColors.SurfaceContainerLow,
                    border = BorderStroke(1.dp, OrbitColors.SlateOutline)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CategoryIconBox(category = category, modifier = Modifier.size(32.dp))
                                Column {
                                    Text(
                                        text = category.displayName,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = OrbitColors.OnSurface
                                    )
                                    Text(
                                        text = "$count sampled files",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = OrbitColors.SlateMuted
                                    )
                                }
                            }
                            Text(
                                text = FormatUtils.formatBytes(bytes),
                                style = MaterialTheme.typography.labelMedium,
                                color = OrbitColors.Primary
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(OrbitColors.SlateOutline)
                        ) {
                            LinearProgressIndicator(
                                progress = { fraction },
                                color = OrbitColors.Primary,
                                trackColor = OrbitColors.SlateOutline,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
