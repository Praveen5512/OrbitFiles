package com.orbitfiles.app.ui.files

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.orbitfiles.app.data.server.TmdbMetadataItem
import com.orbitfiles.app.data.server.TmdbMetadataProvider
import com.orbitfiles.app.data.server.TmdbSearchCandidate
import com.orbitfiles.app.data.storage.FileManagerRepository
import com.orbitfiles.app.domain.model.FileCategory
import com.orbitfiles.app.domain.model.FileItem
import com.orbitfiles.app.domain.model.FileSortField
import com.orbitfiles.app.domain.model.QuickBucket
import com.orbitfiles.app.domain.model.SortOrder
import com.orbitfiles.app.domain.model.StorageVolumeInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File

data class FilesUiState(
    val volumes: List<StorageVolumeInfo> = emptyList(),
    val selectedVolumeIndex: Int = 0,
    val currentPath: String = "",
    val activeBucket: QuickBucket? = null,
    val items: List<FileItem> = emptyList(),
    val searchQuery: String = "",
    val sortField: FileSortField = FileSortField.NAME,
    val sortOrder: SortOrder = SortOrder.ASCENDING,
    val isGridView: Boolean = false,
    val selectedPaths: Set<String> = emptySet(),
    val downloadsCount: Int = 0,
    val hasAllFilesAccess: Boolean = false,
    val isLoading: Boolean = false,
    val clipboardPaths: List<String> = emptyList(),
    val clipboardIsMove: Boolean = false,
    val tmdbByPath: Map<String, TmdbMetadataItem> = emptyMap(),
    val tmdbConfigured: Boolean = false,
    val statusMessage: String? = null
) {
    val activeVolume: StorageVolumeInfo?
        get() = volumes.getOrNull(selectedVolumeIndex)

    val canNavigateUp: Boolean
        get() {
            if (activeBucket != null) return true
            val root = activeVolume?.rootPath?.takeIf { it.isNotBlank() } ?: return false
            if (currentPath.isBlank()) return false
            return File(currentPath).absolutePath != File(root).absolutePath
        }
}

class FilesViewModel(
    private val fileRepo: FileManagerRepository,
    private val tmdbProvider: TmdbMetadataProvider
) : ViewModel() {

    private val _uiState = MutableStateFlow(FilesUiState())
    val uiState: StateFlow<FilesUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null
    private var tmdbJob: Job? = null
    private val artworkCache = LruCache<String, ImageBitmap>(48)

    init {
        refreshAll()
    }

    fun refreshAll() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            val hasAccess = fileRepo.hasAllFilesAccess()
            val volumes = fileRepo.getStorageVolumes()
            val idx = _uiState.value.selectedVolumeIndex.coerceIn(0, (volumes.size - 1).coerceAtLeast(0))
            val activeRoot = volumes.getOrNull(idx)?.rootPath.orEmpty()
            val dlCount = if (activeRoot.isNotEmpty()) fileRepo.countFilesInDownloads(activeRoot) else 0

            val currentPath = _uiState.value.currentPath.ifBlank { activeRoot }

            _uiState.update {
                it.copy(
                    volumes = volumes,
                    selectedVolumeIndex = idx,
                    currentPath = currentPath,
                    downloadsCount = dlCount,
                    hasAllFilesAccess = hasAccess
                )
            }
            reloadItems()
        }
    }

    fun selectVolume(index: Int) {
        val vol = _uiState.value.volumes.getOrNull(index) ?: return
        viewModelScope.launch {
            val dlCount = fileRepo.countFilesInDownloads(vol.rootPath)
            _uiState.update {
                it.copy(
                    selectedVolumeIndex = index,
                    currentPath = vol.rootPath,
                    activeBucket = null,
                    searchQuery = "",
                    selectedPaths = emptySet(),
                    downloadsCount = dlCount
                )
            }
            reloadItems()
        }
    }

    fun openDirectory(path: String) {
        if (fileRepo.isProtectedOrHiddenPath(path)) return
        _uiState.update {
            it.copy(
                currentPath = path,
                activeBucket = null,
                searchQuery = "",
                selectedPaths = emptySet()
            )
        }
        reloadItems()
    }

    fun navigateUp(): Boolean {
        val state = _uiState.value
        val root = state.activeVolume?.rootPath ?: return false
        if (state.activeBucket != null) {
            _uiState.update { it.copy(activeBucket = null, selectedPaths = emptySet()) }
            reloadItems()
            return true
        }
        if (state.currentPath.isBlank() || File(state.currentPath).absolutePath == File(root).absolutePath) {
            return false
        }
        val parent = File(state.currentPath).parentFile ?: return false
        val target = if (parent.absolutePath.length < root.length) root else parent.absolutePath
        openDirectory(target)
        return true
    }

    fun selectQuickBucket(bucket: QuickBucket?) {
        _uiState.update {
            val next = if (it.activeBucket == bucket) null else bucket
            it.copy(activeBucket = next, selectedPaths = emptySet())
        }
        reloadItems()
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
        reloadItems()
    }

    fun setSorting(field: FileSortField, order: SortOrder) {
        _uiState.update { it.copy(sortField = field, sortOrder = order) }
        reloadItems()
    }

    fun toggleViewMode() {
        _uiState.update { it.copy(isGridView = !it.isGridView) }
    }

    fun toggleSelect(path: String) {
        _uiState.update { state ->
            val updated = state.selectedPaths.toMutableSet()
            if (!updated.add(path)) updated.remove(path)
            state.copy(selectedPaths = updated)
        }
    }

    fun toggleSelectAll() {
        _uiState.update { state ->
            val selectable = state.items.filterNot { it.isRestricted }.map { it.path }.toSet()
            val next = if (state.selectedPaths.size == selectable.size && selectable.isNotEmpty()) {
                emptySet()
            } else {
                selectable
            }
            state.copy(selectedPaths = next)
        }
    }

    fun clearSelection() {
        _uiState.update { it.copy(selectedPaths = emptySet()) }
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    fun createFolder(name: String) {
        val dir = _uiState.value.currentPath
        if (dir.isBlank()) return
        viewModelScope.launch {
            val res = fileRepo.createFolder(dir, name)
            _uiState.update {
                it.copy(
                    statusMessage = res.fold(
                        onSuccess = { item -> "Created folder \"${item.name}\"" },
                        onFailure = { e -> e.message ?: "Failed to create folder" }
                    )
                )
            }
            reloadItems()
        }
    }

    fun renameItem(path: String, newName: String) {
        viewModelScope.launch {
            val res = fileRepo.renameFile(path, newName)
            _uiState.update {
                it.copy(
                    selectedPaths = emptySet(),
                    statusMessage = res.fold(
                        onSuccess = { item -> "Renamed to \"${item.name}\"" },
                        onFailure = { e -> e.message ?: "Rename failed" }
                    )
                )
            }
            reloadItems()
        }
    }

    fun deletePaths(paths: List<String>) {
        if (paths.isEmpty()) return
        viewModelScope.launch {
            val res = fileRepo.deleteFiles(paths)
            _uiState.update {
                it.copy(
                    selectedPaths = emptySet(),
                    statusMessage = res.fold(
                        onSuccess = { count -> "Deleted $count item(s)" },
                        onFailure = { e -> e.message ?: "Delete failed" }
                    )
                )
            }
            reloadItems()
        }
    }

    fun stageClipboard(paths: List<String>, isMove: Boolean) {
        _uiState.update {
            it.copy(
                clipboardPaths = paths,
                clipboardIsMove = isMove,
                selectedPaths = emptySet(),
                statusMessage = "${paths.size} item(s) ready to ${if (isMove) "move" else "copy"} — navigate to target folder and tap Paste"
            )
        }
    }

    fun clearClipboard() {
        _uiState.update { it.copy(clipboardPaths = emptyList()) }
    }

    fun pasteClipboardHere() {
        val state = _uiState.value
        if (state.clipboardPaths.isEmpty() || state.currentPath.isBlank()) return
        viewModelScope.launch {
            val res = if (state.clipboardIsMove) {
                fileRepo.moveFiles(state.clipboardPaths, state.currentPath)
            } else {
                fileRepo.copyFiles(state.clipboardPaths, state.currentPath)
            }
            _uiState.update {
                it.copy(
                    clipboardPaths = emptyList(),
                    statusMessage = res.fold(
                        onSuccess = { count ->
                            "${if (state.clipboardIsMove) "Moved" else "Copied"} $count item(s)"
                        },
                        onFailure = { e -> e.message ?: "Operation failed" }
                    )
                )
            }
            reloadItems()
        }
    }

    fun buildOpenIntent(item: FileItem) = fileRepo.buildOpenIntent(item)
    fun buildShareIntent(items: List<FileItem>) = fileRepo.buildShareIntent(items)

    fun refreshTmdb(clearMemory: Boolean = false) {
        if (clearMemory) {
            artworkCache.evictAll()
            _uiState.update { it.copy(tmdbByPath = emptyMap()) }
        }
        val configured = tmdbProvider.isConfigured()
        _uiState.update { it.copy(tmdbConfigured = configured) }
        enrichVideosTmdb(_uiState.value.items)
    }

    suspend fun loadArtworkBitmap(localArtworkUrl: String): ImageBitmap? {
        if (localArtworkUrl.isBlank()) return null
        artworkCache.get(localArtworkUrl)?.let { return it }
        return withContext(Dispatchers.IO) {
            val bytes = tmdbProvider.openArtworkFromLocalUrl(localArtworkUrl) ?: return@withContext null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            var sampleSize = 1
            while (bounds.outWidth / sampleSize > 512 || bounds.outHeight / sampleSize > 512) {
                sampleSize *= 2
            }
            val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)?.asImageBitmap()
            if (bmp != null) {
                artworkCache.put(localArtworkUrl, bmp)
            }
            bmp
        }
    }

    suspend fun searchTmdb(query: String, mediaType: String): List<TmdbSearchCandidate> =
        withContext(Dispatchers.IO) {
            tmdbProvider.searchCandidates(query = query, year = null, mediaType = mediaType)
        }

    fun applyManualTmdbMatch(path: String, tmdbId: Int, mediaType: String) {
        viewModelScope.launch {
            val saved = withContext(Dispatchers.IO) {
                tmdbProvider.saveManualMatchForLocalFile(path, tmdbId, mediaType)
            }
            if (saved != null) {
                _uiState.update { state ->
                    state.copy(
                        tmdbByPath = state.tmdbByPath + (path to saved),
                        statusMessage = "Matched \"${saved.title}\""
                    )
                }
            } else {
                _uiState.update { it.copy(statusMessage = "Could not apply TMDB match") }
            }
        }
    }

    fun resetTmdbMatch(path: String) {
        viewModelScope.launch {
            val reset = withContext(Dispatchers.IO) {
                tmdbProvider.clearManualMatchForLocalFile(path)
            }
            _uiState.update { state ->
                state.copy(
                    tmdbByPath = state.tmdbByPath + (path to reset),
                    statusMessage = "Reset to automatic TMDB match"
                )
            }
        }
    }

    private fun reloadItems() {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            val state = _uiState.value
            val root = state.activeVolume?.rootPath ?: state.currentPath
            val list = when {
                state.searchQuery.isNotBlank() && state.currentPath.isNotBlank() ->
                    fileRepo.searchInDirectory(state.currentPath, state.searchQuery, state.sortField, state.sortOrder)
                state.activeBucket != null && root.isNotBlank() ->
                    fileRepo.loadQuickBucket(root, state.activeBucket, state.sortField, state.sortOrder)
                state.currentPath.isNotBlank() ->
                    fileRepo.listDirectory(state.currentPath, state.sortField, state.sortOrder)
                else -> emptyList()
            }
            _uiState.update {
                it.copy(
                    items = list,
                    isLoading = false,
                    tmdbConfigured = tmdbProvider.isConfigured()
                )
            }
            enrichVideosTmdb(list)
        }
    }

    private fun enrichVideosTmdb(items: List<FileItem>) {
        tmdbJob?.cancel()
        val videoItems = items.filter { !it.isDirectory && it.category == FileCategory.VIDEOS }
        if (videoItems.isEmpty()) return

        tmdbJob = viewModelScope.launch {
            val semaphore = Semaphore(4)
            videoItems.map { item ->
                async(Dispatchers.IO) {
                    semaphore.withPermit {
                        val existing = _uiState.value.tmdbByPath[item.path]
                        if (existing != null && (existing.matched || !tmdbProvider.isConfigured())) {
                            return@withPermit
                        }
                        val meta = runCatching { tmdbProvider.lookupForLocalFile(item.path) }.getOrNull() ?: return@withPermit
                        if (meta.matched || existing == null) {
                            _uiState.update { state ->
                                state.copy(tmdbByPath = state.tmdbByPath + (item.path to meta))
                            }
                        }
                    }
                }
            }.awaitAll()
        }
    }

    class Factory(
        private val fileRepo: FileManagerRepository,
        private val tmdbProvider: TmdbMetadataProvider
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return FilesViewModel(fileRepo, tmdbProvider) as T
        }
    }
}
