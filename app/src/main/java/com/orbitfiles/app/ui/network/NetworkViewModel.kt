package com.orbitfiles.app.ui.network

import android.graphics.BitmapFactory
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.orbitfiles.app.data.server.FileServerController
import com.orbitfiles.app.data.server.RemoteServerClient
import com.orbitfiles.app.data.server.ServerProfile
import com.orbitfiles.app.data.server.SubtitleTrackInfo
import com.orbitfiles.app.data.server.TmdbMetadataItem
import com.orbitfiles.app.data.server.UpdateProfileStateRequestDto
import com.orbitfiles.app.data.server.VideoProgressEntry
import com.orbitfiles.app.domain.engine.MediaFilenameParser
import com.orbitfiles.app.domain.model.DiscoveredServer
import com.orbitfiles.app.domain.model.RemoteAudioTrack
import com.orbitfiles.app.domain.model.RemoteFileEntry
import com.orbitfiles.app.domain.model.RemoteServerStatus
import com.orbitfiles.app.domain.model.RemoteShare
import com.orbitfiles.app.domain.model.RemoteVideoItem
import com.orbitfiles.app.domain.model.ServerMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicInteger

data class NetworkUiState(
    val discoveredServers: List<DiscoveredServer> = emptyList(),
    val isScanning: Boolean = false,
    val activeServer: DiscoveredServer? = null,
    val connectedServerMode: ServerMode = ServerMode.FILE_SERVER,
    val connectedServerStatus: RemoteServerStatus? = null,
    val profiles: List<ServerProfile> = emptyList(),
    val activeProfileId: String = "guest",
    val shares: List<RemoteShare> = emptyList(),
    val selectedShare: RemoteShare? = null,
    val currentPath: String = "",
    val entries: List<RemoteFileEntry> = emptyList(),
    val videoItems: List<RemoteVideoItem> = emptyList(),
    val videoTmdbByFileId: Map<String, TmdbMetadataItem> = emptyMap(),
    val videoFilter: String = "ALL",
    val selectedShowKey: String? = null,
    val selectedShowSeason: Int = 1,
    val activeVideoPlayback: RemoteVideoItem? = null,
    val activeVideoResumeSec: Double = 0.0,
    val audioTracks: List<RemoteAudioTrack> = emptyList(),
    val musicTab: String = "TRACKS",
    val selectedMusicGroup: String? = null,
    val activeAudioTrack: RemoteAudioTrack? = null,
    val isAudioPlaying: Boolean = false,
    val audioPositionMs: Long = 0L,
    val audioDurationMs: Long = 0L,
    val audioShuffle: Boolean = false,
    val audioRepeatOne: Boolean = false,
    val activeLyrics: List<Pair<Long, String>> = emptyList(),
    val showFullAudioPlayer: Boolean = false,
    val isLoading: Boolean = false,
    val error: String? = null,
    val statusMessage: String? = null
) {
    val activeProfile: ServerProfile?
        get() = profiles.firstOrNull { it.id == activeProfileId } ?: profiles.firstOrNull()

    val canNavigateUp: Boolean
        get() = activeServer != null
}

class NetworkViewModel(
    private val controller: FileServerController,
    private val remoteClient: RemoteServerClient
) : ViewModel() {

    private val _uiState = MutableStateFlow(NetworkUiState())
    val uiState: StateFlow<NetworkUiState> = _uiState.asStateFlow()

    private val imageCache = LruCache<String, ImageBitmap>(64)
    private var tmdbHydrateJob: Job? = null
    private var audioProgressJob: Job? = null
    private var mediaPlayer: MediaPlayer? = null
    private var audioQueue: List<RemoteAudioTrack> = emptyList()

    init {
        viewModelScope.launch {
            controller.discoveredServers.collect { servers ->
                _uiState.update { it.copy(discoveredServers = servers) }
            }
        }
    }

    fun startDiscovery() {
        _uiState.update { it.copy(isScanning = true) }
        controller.startLanDiscovery()
    }

    fun stopDiscovery() {
        _uiState.update { it.copy(isScanning = false) }
        controller.stopLanDiscovery()
    }

    fun refreshDiscovery() {
        controller.stopLanDiscovery()
        _uiState.update { it.copy(isScanning = true) }
        controller.startLanDiscovery()
    }

    fun connectByAddress(rawAddress: String) {
        val cleaned = rawAddress.trim()
        if (cleaned.isEmpty()) {
            _uiState.update { it.copy(statusMessage = "Enter a server IP address or URL") }
            return
        }
        val withScheme = if (cleaned.startsWith("http://", ignoreCase = true) ||
            cleaned.startsWith("https://", ignoreCase = true)
        ) {
            cleaned.trimEnd('/')
        } else {
            val hasPort = cleaned.substringAfterLast(':').all { it.isDigit() } && cleaned.contains(':')
            if (hasPort) "http://$cleaned" else "http://$cleaned:8080"
        }
        val hostPart = withScheme.substringAfter("://").substringBefore('/').substringBefore(':')
        val portPart = withScheme.substringAfter("://").substringBefore('/').substringAfter(':', "8080").toIntOrNull() ?: 8080
        openServer(
            DiscoveredServer(
                serviceName = hostPart.ifBlank { withScheme },
                host = hostPart,
                port = portPart,
                mode = "MANUAL",
                path = "/",
                url = withScheme
            )
        )
    }

    fun openServer(server: DiscoveredServer) {
        releaseAudioPlayer()
        tmdbHydrateJob?.cancel()
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    activeServer = server,
                    connectedServerMode = ServerMode.FILE_SERVER,
                    connectedServerStatus = null,
                    profiles = emptyList(),
                    activeProfileId = "guest",
                    shares = emptyList(),
                    selectedShare = null,
                    currentPath = "",
                    entries = emptyList(),
                    videoItems = emptyList(),
                    videoTmdbByFileId = emptyMap(),
                    videoFilter = "ALL",
                    selectedShowKey = null,
                    selectedShowSeason = 1,
                    activeVideoPlayback = null,
                    audioTracks = emptyList(),
                    musicTab = "TRACKS",
                    selectedMusicGroup = null,
                    activeAudioTrack = null,
                    isAudioPlaying = false,
                    showFullAudioPlayer = false,
                    isLoading = true,
                    error = null
                )
            }

            val statusRes = remoteClient.fetchStatus(server.url)
            val status = statusRes.getOrNull()
            val mode = status?.serverMode ?: ServerMode.FILE_SERVER
            _uiState.update { it.copy(connectedServerMode = mode, connectedServerStatus = status) }

            when (mode) {
                ServerMode.FILE_SERVER -> loadFileServerContent(server)
                ServerMode.VIDEO_SERVER -> loadVideoServerContent(server)
                ServerMode.MUSIC_SERVER -> loadMusicServerContent(server)
            }
        }
    }

    private suspend fun loadFileServerContent(server: DiscoveredServer) {
        val res = remoteClient.fetchShares(server.url)
        res.fold(
            onSuccess = { shares ->
                _uiState.update { it.copy(shares = shares, isLoading = false) }
                if (shares.size == 1) {
                    openDirectory(shares.first(), "")
                }
            },
            onFailure = { e ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        error = e.message ?: "Could not connect to ${server.serviceName}"
                    )
                }
            }
        )
    }

    private suspend fun loadVideoServerContent(server: DiscoveredServer) {
        val profRes = remoteClient.fetchProfiles(server.url)
        val vidRes = remoteClient.fetchVideoLibrary(server.url)
        val profiles = profRes.getOrNull()?.profiles.orEmpty()
        val chosenProfile = profiles.firstOrNull { it.id == _uiState.value.activeProfileId }?.id
            ?: profiles.firstOrNull()?.id ?: "guest"

        vidRes.fold(
            onSuccess = { items ->
                _uiState.update {
                    it.copy(
                        profiles = profiles,
                        activeProfileId = chosenProfile,
                        videoItems = items,
                        isLoading = false
                    )
                }
                startTmdbHydration(server.url, items)
            },
            onFailure = { e ->
                _uiState.update {
                    it.copy(
                        profiles = profiles,
                        activeProfileId = chosenProfile,
                        isLoading = false,
                        error = e.message ?: "Could not load video library"
                    )
                }
            }
        )
    }

    private suspend fun loadMusicServerContent(server: DiscoveredServer) {
        val profRes = remoteClient.fetchProfiles(server.url)
        val audRes = remoteClient.fetchAudioLibrary(server.url)
        val profiles = profRes.getOrNull()?.profiles.orEmpty()
        val chosenProfile = profiles.firstOrNull { it.id == _uiState.value.activeProfileId }?.id
            ?: profiles.firstOrNull()?.id ?: "guest"

        audRes.fold(
            onSuccess = { tracks ->
                _uiState.update {
                    it.copy(
                        profiles = profiles,
                        activeProfileId = chosenProfile,
                        audioTracks = tracks,
                        isLoading = false
                    )
                }
            },
            onFailure = { e ->
                _uiState.update {
                    it.copy(
                        profiles = profiles,
                        activeProfileId = chosenProfile,
                        isLoading = false,
                        error = e.message ?: "Could not load music library"
                    )
                }
            }
        )
    }

    private fun startTmdbHydration(baseUrl: String, items: List<RemoteVideoItem>) {
        tmdbHydrateJob?.cancel()
        if (items.isEmpty()) return
        tmdbHydrateJob = viewModelScope.launch {
            val nextIdx = AtomicInteger(0)
            List(4) {
                async(Dispatchers.IO) {
                    while (isActive) {
                        val idx = nextIdx.getAndIncrement()
                        if (idx >= items.size) break
                        val item = items[idx]
                        val meta = remoteClient.fetchTmdbLookup(baseUrl, item.shareId, item.relativePath).getOrNull()
                        if (meta != null && meta.matched) {
                            _uiState.update { st ->
                                if (st.activeServer?.url != baseUrl) st
                                else st.copy(videoTmdbByFileId = st.videoTmdbByFileId + (item.fileId to meta))
                            }
                        }
                    }
                }
            }.awaitAll()
        }
    }

    suspend fun loadRemoteImageBitmap(fullUrl: String): ImageBitmap? {
        imageCache.get(fullUrl)?.let { return it }
        val bytes = remoteClient.fetchImageBytes(fullUrl) ?: return null
        val bitmap = withContext(Dispatchers.Default) {
            runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() }.getOrNull()
        } ?: return null
        imageCache.put(fullUrl, bitmap)
        return bitmap
    }

    fun selectProfile(profileId: String) {
        _uiState.update { it.copy(activeProfileId = profileId) }
    }

    fun setVideoFilter(filter: String) {
        _uiState.update { it.copy(videoFilter = filter, selectedShowKey = null) }
    }

    fun openTvShow(showKey: String, initialSeason: Int) {
        _uiState.update { it.copy(selectedShowKey = showKey, selectedShowSeason = initialSeason) }
    }

    fun selectShowSeason(season: Int) {
        _uiState.update { it.copy(selectedShowSeason = season) }
    }

    fun closeTvShow() {
        _uiState.update { it.copy(selectedShowKey = null) }
    }

    fun openRemoteVideo(item: RemoteVideoItem) {
        if (mediaPlayer?.isPlaying == true) {
            runCatching { mediaPlayer?.pause() }
            _uiState.update { it.copy(isAudioPlaying = false) }
        }
        val existingPos = _uiState.value.activeProfile?.videoProgress?.get(item.fileId)?.positionSec ?: 0.0
        _uiState.update {
            it.copy(
                activeVideoPlayback = item,
                activeVideoResumeSec = if (existingPos > 4.0) existingPos else 0.0
            )
        }
    }

    fun reportRemoteVideoProgress(item: RemoteVideoItem, posSec: Double, durSec: Double) {
        val server = _uiState.value.activeServer ?: return
        val prof = _uiState.value.activeProfile ?: return
        if (posSec < 3.0) return
        val meta = _uiState.value.videoTmdbByFileId[item.fileId]
        val entry = VideoProgressEntry(
            fileId = item.fileId,
            itemId = item.fileId,
            shareId = item.shareId,
            relativePath = item.relativePath,
            title = meta?.title?.ifBlank { item.parsedTitle } ?: item.parsedTitle.ifBlank { item.name },
            episodeTitle = if (item.isTv) item.name else null,
            season = item.season,
            episode = item.episode,
            positionSec = posSec,
            durationSec = durSec,
            updatedAt = System.currentTimeMillis()
        )
        viewModelScope.launch {
            remoteClient.updateProfileState(
                server.url,
                UpdateProfileStateRequestDto(profileId = prof.id, upsertVideoProgress = entry)
            ).onSuccess { updated ->
                replaceProfile(updated)
            }
        }
    }

    fun closeRemoteVideo() {
        _uiState.update { it.copy(activeVideoPlayback = null, activeVideoResumeSec = 0.0) }
    }

    fun openRemoteFileAsVideo(shareId: String, entry: RemoteFileEntry) {
        val parsed = MediaFilenameParser.parse(entry.name)
        val item = RemoteVideoItem(
            id = entry.id,
            fileId = "$shareId:${entry.id}",
            shareId = shareId,
            name = entry.name,
            size = entry.size,
            lastModified = entry.lastModified,
            mimeType = entry.mimeType,
            relativePath = entry.relativePath,
            streamUrl = entry.streamUrl,
            downloadUrl = entry.downloadUrl,
            parsedTitle = parsed.title.ifBlank { entry.name.substringBeforeLast('.') },
            parsedYear = parsed.year,
            season = parsed.season,
            episode = parsed.episode,
            isTv = parsed.isTv,
            container = entry.name.substringAfterLast('.', "VIDEO").uppercase()
        )
        openRemoteVideo(item)
    }

    fun computeNextEpisode(item: RemoteVideoItem): RemoteVideoItem? {
        if (!item.isTv || item.season == null || item.episode == null) return null
        val sameShow = _uiState.value.videoItems.filter {
            it.isTv && it.parsedTitle.equals(item.parsedTitle, ignoreCase = true)
        }
        val nextInSeason = sameShow.firstOrNull {
            it.season == item.season && it.episode == item.episode + 1
        }
        if (nextInSeason != null) return nextInSeason
        return sameShow
            .filter { (it.season ?: 0) > item.season }
            .minWithOrNull(compareBy<RemoteVideoItem> { it.season ?: 0 }.thenBy { it.episode ?: 0 })
    }

    suspend fun fetchRemoteSubtitles(item: RemoteVideoItem): List<SubtitleTrackInfo> {
        val server = _uiState.value.activeServer ?: return emptyList()
        if (item.shareId.isBlank() || item.relativePath.isBlank()) return emptyList()
        return remoteClient.fetchSubtitles(server.url, item.shareId, item.relativePath).getOrDefault(emptyList())
    }

    suspend fun fetchRemoteSubtitleText(fullUrl: String): String? {
        return remoteClient.fetchSubtitleText(fullUrl).getOrNull()
    }

    // Music Mode Controls
    fun setMusicTab(tab: String) {
        _uiState.update { it.copy(musicTab = tab, selectedMusicGroup = null) }
    }

    fun openMusicGroup(group: String) {
        _uiState.update { it.copy(selectedMusicGroup = group) }
    }

    fun closeMusicGroup() {
        _uiState.update { it.copy(selectedMusicGroup = null) }
    }

    fun setShowFullAudioPlayer(show: Boolean) {
        _uiState.update { it.copy(showFullAudioPlayer = show) }
    }

    fun playAudioTrack(track: RemoteAudioTrack, queue: List<RemoteAudioTrack>) {
        val server = _uiState.value.activeServer ?: return
        audioQueue = queue.ifEmpty { listOf(track) }
        releaseAudioPlayer()

        _uiState.update {
            it.copy(
                activeAudioTrack = track,
                isAudioPlaying = true,
                audioPositionMs = 0L,
                audioDurationMs = track.durationMs,
                activeLyrics = emptyList()
            )
        }

        viewModelScope.launch {
            if (track.hasLyrics) {
                val raw = remoteClient.fetchLyrics(server.url, track.shareId, track.relativePath).getOrNull()
                _uiState.update { it.copy(activeLyrics = parseLrcLines(raw)) }
            }
            val prof = _uiState.value.activeProfile
            if (prof != null) {
                val nextRecent = (listOf(track.fileId) + prof.musicRecent.filterNot { it == track.fileId }).take(30)
                remoteClient.updateProfileState(
                    server.url,
                    UpdateProfileStateRequestDto(
                        profileId = prof.id,
                        musicRecent = nextRecent,
                        musicLastTrackId = track.fileId
                    )
                ).onSuccess { replaceProfile(it) }
            }
        }

        val mp = MediaPlayer().apply {
            setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            setOnPreparedListener { player ->
                player.start()
                _uiState.update {
                    it.copy(
                        isAudioPlaying = true,
                        audioDurationMs = player.duration.toLong().coerceAtLeast(track.durationMs)
                    )
                }
                startAudioTicker()
            }
            setOnCompletionListener {
                if (_uiState.value.audioRepeatOne) {
                    seekTo(0)
                    start()
                } else {
                    playNextAudio()
                }
            }
            setOnErrorListener { _, _, _ ->
                _uiState.update { it.copy(isAudioPlaying = false, statusMessage = "Could not stream ${track.title}") }
                true
            }
        }
        mediaPlayer = mp
        runCatching {
            mp.setDataSource("${server.url}${track.streamUrl}")
            mp.prepareAsync()
        }.onFailure {
            _uiState.update { it.copy(isAudioPlaying = false, statusMessage = "Failed to open audio stream") }
        }
    }

    fun toggleAudioPlayPause() {
        val mp = mediaPlayer ?: run {
            val track = _uiState.value.activeAudioTrack ?: _uiState.value.audioTracks.firstOrNull() ?: return
            playAudioTrack(track, _uiState.value.audioTracks)
            return
        }
        runCatching {
            if (mp.isPlaying) {
                mp.pause()
                _uiState.update { it.copy(isAudioPlaying = false) }
            } else {
                mp.start()
                _uiState.update { it.copy(isAudioPlaying = true) }
            }
        }
    }

    fun playNextAudio() {
        val queue = audioQueue.ifEmpty { _uiState.value.audioTracks }
        if (queue.isEmpty()) return
        val current = _uiState.value.activeAudioTrack
        val next = if (_uiState.value.audioShuffle && queue.size > 1) {
            queue.filterNot { it.fileId == current?.fileId }.random()
        } else {
            val idx = queue.indexOfFirst { it.fileId == current?.fileId }
            queue[(idx + 1) % queue.size]
        }
        playAudioTrack(next, queue)
    }

    fun playPrevAudio() {
        val mp = mediaPlayer
        if (mp != null && runCatching { mp.currentPosition > 4000 }.getOrDefault(false)) {
            runCatching { mp.seekTo(0) }
            _uiState.update { it.copy(audioPositionMs = 0L) }
            return
        }
        val queue = audioQueue.ifEmpty { _uiState.value.audioTracks }
        if (queue.isEmpty()) return
        val idx = queue.indexOfFirst { it.fileId == _uiState.value.activeAudioTrack?.fileId }
        val prevIdx = if (idx <= 0) queue.lastIndex else idx - 1
        playAudioTrack(queue[prevIdx], queue)
    }

    fun seekAudioTo(ms: Long) {
        runCatching { mediaPlayer?.seekTo(ms.toInt().coerceAtLeast(0)) }
        _uiState.update { it.copy(audioPositionMs = ms.coerceAtLeast(0L)) }
    }

    fun toggleAudioShuffle() {
        _uiState.update { it.copy(audioShuffle = !it.audioShuffle) }
    }

    fun toggleAudioRepeat() {
        _uiState.update { it.copy(audioRepeatOne = !it.audioRepeatOne) }
    }

    fun toggleAudioLike(track: RemoteAudioTrack) {
        val server = _uiState.value.activeServer ?: return
        val prof = _uiState.value.activeProfile ?: return
        val cur = prof.musicLikes
        val next = if (track.fileId in cur) cur - track.fileId else cur + track.fileId
        viewModelScope.launch {
            remoteClient.updateProfileState(
                server.url,
                UpdateProfileStateRequestDto(profileId = prof.id, musicLikes = next)
            ).onSuccess { replaceProfile(it) }
        }
    }

    private fun startAudioTicker() {
        audioProgressJob?.cancel()
        audioProgressJob = viewModelScope.launch {
            while (isActive) {
                val mp = mediaPlayer
                if (mp != null && runCatching { mp.isPlaying }.getOrDefault(false)) {
                    val pos = runCatching { mp.currentPosition.toLong() }.getOrDefault(0L)
                    val dur = runCatching { mp.duration.toLong() }.getOrDefault(0L)
                    _uiState.update {
                        it.copy(
                            audioPositionMs = pos,
                            audioDurationMs = if (dur > 0L) dur else it.audioDurationMs
                        )
                    }
                }
                delay(500L)
            }
        }
    }

    private fun releaseAudioPlayer() {
        audioProgressJob?.cancel()
        audioProgressJob = null
        mediaPlayer?.let { mp ->
            runCatching { if (mp.isPlaying) mp.stop() }
            runCatching { mp.release() }
        }
        mediaPlayer = null
    }

    private fun replaceProfile(updated: ServerProfile) {
        _uiState.update { st ->
            st.copy(profiles = st.profiles.map { if (it.id == updated.id) updated else it })
        }
    }

    private fun parseLrcLines(raw: String?): List<Pair<Long, String>> {
        if (raw.isNullOrBlank()) return emptyList()
        val regex = Regex("""\[(\d{1,2}):(\d{2})(?:[.:](\d{1,3}))?\]""")
        val tagStrip = Regex("""\[[^\]]+\]""")
        val list = mutableListOf<Pair<Long, String>>()
        raw.lineSequence().forEach { line ->
            val text = tagStrip.replace(line, "").trim()
            if (text.isNotEmpty()) {
                regex.findAll(line).forEach { m ->
                    val mins = m.groupValues[1].toLongOrNull() ?: 0L
                    val secs = m.groupValues[2].toLongOrNull() ?: 0L
                    val frac = m.groupValues[3].padEnd(3, '0').take(3).toLongOrNull() ?: 0L
                    list += (mins * 60_000L + secs * 1_000L + frac) to text
                }
            }
        }
        return list.sortedBy { it.first }
    }

    fun openDirectory(share: RemoteShare, path: String) {
        val server = _uiState.value.activeServer ?: return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    selectedShare = share,
                    currentPath = path,
                    isLoading = true,
                    error = null
                )
            }
            val res = remoteClient.browseDirectory(server.url, share.id, path)
            res.fold(
                onSuccess = { entries ->
                    _uiState.update { it.copy(entries = entries, isLoading = false) }
                },
                onFailure = { e ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            error = e.message ?: "Browse failed"
                        )
                    }
                }
            )
        }
    }

    fun showSharesList() {
        _uiState.update {
            it.copy(
                selectedShare = null,
                currentPath = "",
                entries = emptyList(),
                error = null
            )
        }
    }

    fun navigateUp(): Boolean {
        val state = _uiState.value
        if (state.activeServer == null) return false
        when {
            state.activeVideoPlayback != null -> closeRemoteVideo()
            state.showFullAudioPlayer -> setShowFullAudioPlayer(false)
            state.selectedShowKey != null -> closeTvShow()
            state.selectedMusicGroup != null -> closeMusicGroup()
            state.selectedShare == null -> closeServer()
            state.currentPath.isNotEmpty() -> {
                val parent = state.currentPath.substringBeforeLast('/', "")
                openDirectory(state.selectedShare, parent)
            }
            state.shares.size > 1 -> showSharesList()
            else -> closeServer()
        }
        return true
    }

    fun retryCurrent() {
        val state = _uiState.value
        val server = state.activeServer ?: return
        val share = state.selectedShare
        if (state.connectedServerMode == ServerMode.FILE_SERVER && share != null) {
            openDirectory(share, state.currentPath)
        } else {
            openServer(server)
        }
    }

    fun closeServer() {
        releaseAudioPlayer()
        tmdbHydrateJob?.cancel()
        _uiState.update {
            it.copy(
                activeServer = null,
                connectedServerMode = ServerMode.FILE_SERVER,
                connectedServerStatus = null,
                profiles = emptyList(),
                shares = emptyList(),
                selectedShare = null,
                currentPath = "",
                entries = emptyList(),
                videoItems = emptyList(),
                videoTmdbByFileId = emptyMap(),
                selectedShowKey = null,
                activeVideoPlayback = null,
                audioTracks = emptyList(),
                selectedMusicGroup = null,
                activeAudioTrack = null,
                isAudioPlaying = false,
                showFullAudioPlayer = false,
                isLoading = false,
                error = null
            )
        }
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    override fun onCleared() {
        releaseAudioPlayer()
        tmdbHydrateJob?.cancel()
        super.onCleared()
    }

    class Factory(
        private val controller: FileServerController,
        private val remoteClient: RemoteServerClient
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return NetworkViewModel(controller, remoteClient) as T
        }
    }
}
