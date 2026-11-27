package com.orbitfiles.app.ui.components

import android.net.Uri
import android.os.Environment
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.orbitfiles.app.data.storage.FileManagerRepository
import com.orbitfiles.app.data.storage.StorageUriHelper
import com.orbitfiles.app.domain.model.FileItem
import com.orbitfiles.app.ui.theme.OrbitColors
import kotlinx.coroutines.launch
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FolderPickerSheet(
    title: String,
    fileRepo: FileManagerRepository,
    hasAllFilesAccess: Boolean,
    disallowStorageRoot: Boolean,
    initialPath: String? = null,
    onSelectUri: (Uri) -> Unit,
    onUseSystemSafPicker: () -> Unit,
    onRequestAllFilesAccess: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val coroutineScope = rememberCoroutineScope()

    val rootDir = remember { Environment.getExternalStorageDirectory() }
    val rootPath = remember { rootDir?.absolutePath.orEmpty() }
    val downloadsDir = remember {
        File(rootPath, "Download").takeIf { it.exists() }
            ?: File(rootPath, "Downloads").takeIf { it.exists() }
            ?: rootDir
    }

    var currentPath by remember(initialPath) {
        mutableStateOf(
            initialPath?.takeIf { File(it).exists() && File(it).isDirectory }
                ?: downloadsDir?.absolutePath
                ?: rootPath
        )
    }
    var subFolders by remember { mutableStateOf<List<FileItem>>(emptyList()) }
    var showNewFolderDialog by remember { mutableStateOf(false) }

    LaunchedEffect(currentPath, hasAllFilesAccess) {
        if (hasAllFilesAccess && currentPath.isNotBlank()) {
            subFolders = fileRepo.listDirectory(currentPath).filter { it.isDirectory }
        } else {
            subFolders = emptyList()
        }
    }

    val isCurrentRoot = rootPath.isNotBlank() && File(currentPath).absolutePath == File(rootPath).absolutePath
    val canSelectCurrent = hasAllFilesAccess && currentPath.isNotBlank() && !(disallowStorageRoot && isCurrentRoot)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = OrbitColors.SurfaceContainerLowest,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
                color = OrbitColors.OnSurface
            )

            if (!hasAllFilesAccess) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = OrbitColors.AmberBg,
                    border = BorderStroke(1.dp, OrbitColors.AmberWarning.copy(alpha = 0.4f))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Rounded.Security, null, tint = OrbitColors.AmberText)
                            Text(
                                text = "All Files Access Needed for Downloads",
                                style = MaterialTheme.typography.titleSmall,
                                color = OrbitColors.AmberText
                            )
                        }
                        Text(
                            text = "Android 11+ blocks the system folder picker from selecting the Downloads folder directly. Grant All Files Access to pick Downloads or any internal folder here, or use the system SAF picker for SD cards & custom folders.",
                            style = MaterialTheme.typography.bodySmall,
                            color = OrbitColors.OnSurface
                        )
                        Button(
                            onClick = onRequestAllFilesAccess,
                            colors = ButtonDefaults.buttonColors(containerColor = OrbitColors.Primary),
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Grant All Files Access")
                        }
                    }
                }
            } else {
                // Quick-jump folder pills (Downloads, Documents, Pictures, DCIM, Music, Internal)
                val quickDirs = remember(rootPath) {
                    listOfNotNull(
                        downloadsDir?.let { "Downloads" to it.absolutePath },
                        File(rootPath, "Documents").takeIf { it.exists() }?.let { "Documents" to it.absolutePath },
                        File(rootPath, "Pictures").takeIf { it.exists() }?.let { "Pictures" to it.absolutePath },
                        File(rootPath, "DCIM").takeIf { it.exists() }?.let { "DCIM" to it.absolutePath },
                        File(rootPath, "Music").takeIf { it.exists() }?.let { "Music" to it.absolutePath },
                        rootDir?.let { "Internal" to it.absolutePath }
                    )
                }

                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    quickDirs.forEach { (label, path) ->
                        val selected = File(currentPath).absolutePath == File(path).absolutePath
                        FilterChip(
                            selected = selected,
                            onClick = { currentPath = path },
                            modifier = Modifier.tvFocusHighlight(CircleShape),
                            leadingIcon = {
                                Icon(
                                    imageVector = if (label == "Downloads") Icons.Rounded.Download else Icons.Rounded.Folder,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            label = { Text(label) }
                        )
                    }
                }

                // Current Path Bar + Up + New Folder
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = OrbitColors.SlateTonal,
                    border = BorderStroke(1.dp, OrbitColors.SlateOutline)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = {
                                val parent = File(currentPath).parentFile
                                if (parent != null && parent.absolutePath.length >= rootPath.length) {
                                    currentPath = parent.absolutePath
                                }
                            },
                            enabled = !isCurrentRoot,
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(Icons.Rounded.ArrowUpward, contentDescription = "Up", modifier = Modifier.size(18.dp))
                        }
                        Text(
                            text = StorageUriHelper.formatDisplayPath(
                                androidx.compose.ui.platform.LocalContext.current,
                                Uri.fromFile(File(currentPath))
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = OrbitColors.OnSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 6.dp)
                        )
                        IconButton(
                            onClick = { showNewFolderDialog = true },
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(
                                Icons.Rounded.CreateNewFolder,
                                contentDescription = "New folder",
                                tint = OrbitColors.Primary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                if (disallowStorageRoot && isCurrentRoot) {
                    Text(
                        text = "Select a specific subfolder (like Downloads) — Smart Router never scans entire device storage.",
                        style = MaterialTheme.typography.bodySmall,
                        color = OrbitColors.AmberText
                    )
                }

                // Subfolders List
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 120.dp, max = 260.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (subFolders.isEmpty()) {
                        item {
                            Text(
                                text = "No subfolders inside ${File(currentPath).name}",
                                style = MaterialTheme.typography.bodySmall,
                                color = OrbitColors.SlateMuted,
                                modifier = Modifier.padding(vertical = 12.dp)
                            )
                        }
                    } else {
                        items(subFolders, key = { it.path }) { folder ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = OrbitColors.SurfaceContainerLowest,
                                border = BorderStroke(1.dp, OrbitColors.SlateOutline),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .tvFocusHighlight(RoundedCornerShape(12.dp))
                                    .clickable(enabled = !folder.isRestricted) {
                                        currentPath = folder.path
                                    }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = if (folder.isRestricted) Icons.Rounded.Lock else Icons.Rounded.FolderOpen,
                                        contentDescription = null,
                                        tint = if (folder.isRestricted) OrbitColors.AmberText else OrbitColors.Primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Text(
                                        text = folder.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = if (folder.isRestricted) OrbitColors.SlateMuted else OrbitColors.OnSurface,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (folder.isRestricted) {
                                        Text(
                                            text = "Restricted",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = OrbitColors.AmberText
                                        )
                                    } else {
                                        Text(
                                            text = "${folder.childCount ?: 0} items",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = OrbitColors.SlateMuted
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Button(
                    onClick = {
                        onSelectUri(Uri.fromFile(File(currentPath)))
                        onDismiss()
                    },
                    enabled = canSelectCurrent,
                    colors = ButtonDefaults.buttonColors(containerColor = OrbitColors.Primary),
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .tvFocusHighlight(CircleShape)
                ) {
                    Text(
                        text = "Select \"${File(currentPath).name.ifBlank { "Folder" }}\"",
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            OutlinedButton(
                onClick = {
                    onDismiss()
                    onUseSystemSafPicker()
                },
                shape = RoundedCornerShape(999.dp),
                border = BorderStroke(1.dp, OrbitColors.SlateOutline),
                modifier = Modifier
                    .fillMaxWidth()
                    .tvFocusHighlight(CircleShape)
            ) {
                Icon(Icons.Rounded.FolderOpen, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Use Android System Picker (SAF)")
            }
        }
    }

    if (showNewFolderDialog) {
        var folderName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showNewFolderDialog = false },
            title = { Text("Create Subfolder") },
            text = {
                OutlinedTextField(
                    value = folderName,
                    onValueChange = { folderName = it },
                    label = { Text("Folder name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val nameToCreate = folderName.trim()
                        showNewFolderDialog = false
                        coroutineScope.launch {
                            fileRepo.createFolder(currentPath, nameToCreate).onSuccess { created ->
                                currentPath = created.path
                            }
                        }
                    },
                    enabled = folderName.isNotBlank()
                ) {
                    Text("Create")
                }
            },
            dismissButton = {
                TextButton(onClick = { showNewFolderDialog = false }) { Text("Cancel") }
            }
        )
    }
}
