package com.orbitfiles.app.ui.network

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.Context
import android.content.ContextWrapper
import android.media.audiofx.LoudnessEnhancer
import android.os.Build
import android.util.Rational
import android.view.View
import android.view.ViewGroup
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.text.CueGroup
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.orbitfiles.app.data.server.SubtitleTrackInfo
import com.orbitfiles.app.domain.engine.FormatUtils
import com.orbitfiles.app.domain.engine.SubtitleCue
import com.orbitfiles.app.domain.engine.SubtitleCueParser
import com.orbitfiles.app.domain.model.DiscoveredServer
import com.orbitfiles.app.domain.model.RemoteVideoItem
import com.orbitfiles.app.ui.components.rememberIsWideLayout
import com.orbitfiles.app.ui.components.tvFocusHighlight
import com.orbitfiles.app.ui.theme.OrbitColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private enum class PfPopupMenu { SLEEP, QUALITY, SPEED, AUDIO, SUBS }

private data class PfFramingMode(val resizeMode: Int, val label: String)

private data class PfEmbeddedTrack(
    val groupIndex: Int,
    val trackIndex: Int,
    val group: Tracks.Group,
    val label: String,
    val selected: Boolean
)

private val PF_ACCENT = Color(0xFF38BDF8)
private val PF_POPOVER_BG = Color(0xF0101014)
private val PF_POPOVER_BORDER = Color(0x24FFFFFF)

@OptIn(UnstableApi::class)
@Composable
fun PhonofilmVideoPlayerOverlay(
    server: DiscoveredServer,
    item: RemoteVideoItem,
    resumePositionSec: Double,
    nextEpisode: RemoteVideoItem?,
    onPlayNextEpisode: (RemoteVideoItem) -> Unit,
    onLoadSubtitles: suspend (RemoteVideoItem) -> List<SubtitleTrackInfo>,
    onLoadSubtitleText: suspend (String) -> String?,
    onReportProgress: (Double, Double) -> Unit,
    onOpenExternal: (String, RemoteVideoItem) -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val hostView = LocalView.current
    val activity = remember(context) { context.findActivity() }
    val scope = rememberCoroutineScope()
    val isWide = rememberIsWideLayout()
    val streamUrl = remember(server.url, item.streamUrl) { "${server.url}${item.streamUrl}" }

    val framingModes = remember {
        listOf(
            PfFramingMode(AspectRatioFrameLayout.RESIZE_MODE_FIT, "Best Fit"),
            PfFramingMode(AspectRatioFrameLayout.RESIZE_MODE_ZOOM, "Fill (Crop)"),
            PfFramingMode(AspectRatioFrameLayout.RESIZE_MODE_FILL, "Stretch")
        )
    }

    val playFocusRequester = remember { FocusRequester() }
    val unlockFocusRequester = remember { FocusRequester() }

    val exoPlayer = remember(item.fileId) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(streamUrl))
            playWhenReady = true
            prepare()
        }
    }

    var loudnessEnhancer by remember(item.fileId) { mutableStateOf<LoudnessEnhancer?>(null) }

    var isPlaying by remember(item.fileId) { mutableStateOf(true) }
    var isBuffering by remember(item.fileId) { mutableStateOf(true) }
    var currentPosMs by remember(item.fileId) { mutableLongStateOf((resumePositionSec * 1000).toLong()) }
    var durationMs by remember(item.fileId) { mutableLongStateOf(0L) }
    var bufferedPosMs by remember(item.fileId) { mutableLongStateOf(0L) }
    var videoWidth by remember(item.fileId) { mutableIntStateOf(0) }
    var videoHeight by remember(item.fileId) { mutableIntStateOf(0) }
    var didSeekResume by remember(item.fileId) { mutableStateOf(false) }

    var hudVisible by remember(item.fileId) { mutableStateOf(true) }
    var lastPokeMs by remember(item.fileId) { mutableLongStateOf(System.currentTimeMillis()) }
    var openPopup by remember(item.fileId) { mutableStateOf<PfPopupMenu?>(null) }
    var locked by remember(item.fileId) { mutableStateOf(false) }
    var framingIdx by remember(item.fileId) { mutableIntStateOf(0) }
    var showRemaining by remember(item.fileId) { mutableStateOf(false) }
    var isImmersiveFs by remember(item.fileId) { mutableStateOf(true) }
    var speed by remember(item.fileId) { mutableFloatStateOf(1f) }
    var volPercent by remember { mutableIntStateOf(100) }
    var muted by remember { mutableStateOf(false) }

    var sleepMode by remember(item.fileId) { mutableStateOf("0") }
    var sleepDeadlineMs by remember(item.fileId) { mutableLongStateOf(0L) }

    var toastMessage by remember(item.fileId) { mutableStateOf<String?>(null) }
    var toastSeq by remember(item.fileId) { mutableIntStateOf(0) }
    var seekRippleLeft by remember(item.fileId) { mutableStateOf(false) }
    var seekRippleRight by remember(item.fileId) { mutableStateOf(false) }
    var upNextDismissed by remember(item.fileId) { mutableStateOf(false) }

    // Tracks & Subtitles
    var embeddedAudioTracks by remember(item.fileId) { mutableStateOf<List<PfEmbeddedTrack>>(emptyList()) }
    var embeddedTextTracks by remember(item.fileId) { mutableStateOf<List<PfEmbeddedTrack>>(emptyList()) }
    var embeddedCueText by remember(item.fileId) { mutableStateOf<String?>(null) }

    var remoteSubTracks by remember(item.fileId) { mutableStateOf<List<SubtitleTrackInfo>>(emptyList()) }
    var loadedRemoteCues by remember(item.fileId) { mutableStateOf<Map<String, List<SubtitleCue>>>(emptyMap()) }
    var activeRemoteSubId by remember(item.fileId) { mutableStateOf<String?>(null) }
    var extractingRemoteSubId by remember(item.fileId) { mutableStateOf<String?>(null) }

    fun showPfToast(msg: String) {
        toastMessage = msg
        toastSeq++
    }

    fun pokeHud() {
        if (!locked) {
            hudVisible = true
            lastPokeMs = System.currentTimeMillis()
        }
    }

    fun applyVolumeAndBoost(targetPercent: Int, isMuted: Boolean) {
        val clamped = targetPercent.coerceIn(0, 150)
        volPercent = clamped
        muted = isMuted
        val eff = if (isMuted) 0 else clamped
        if (eff <= 100) {
            exoPlayer.volume = eff / 100f
            runCatching {
                loudnessEnhancer?.setTargetGain(0)
                loudnessEnhancer?.enabled = false
            }
        } else {
            exoPlayer.volume = 1f
            runCatching {
                val sid = exoPlayer.audioSessionId
                if (sid != C.AUDIO_SESSION_ID_UNSET && sid > 0) {
                    val enhancer = loudnessEnhancer ?: LoudnessEnhancer(sid).also { loudnessEnhancer = it }
                    enhancer.setTargetGain((eff - 100) * 24)
                    enhancer.enabled = true
                }
            }
        }
    }

    fun selectEmbeddedTextTrack(target: PfEmbeddedTrack?) {
        activeRemoteSubId = null
        val builder = exoPlayer.trackSelectionParameters.buildUpon()
        if (target == null) {
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            builder.clearOverridesOfType(C.TRACK_TYPE_TEXT)
        } else {
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            builder.setOverrideForType(TrackSelectionOverride(target.group.mediaTrackGroup, target.trackIndex))
        }
        exoPlayer.trackSelectionParameters = builder.build()
    }

    fun activateRemoteSubtitle(track: SubtitleTrackInfo) {
        val cached = loadedRemoteCues[track.id]
        if (cached != null) {
            selectEmbeddedTextTrack(null)
            activeRemoteSubId = track.id
            openPopup = null
            showPfToast("Subtitles: ${track.label}")
            return
        }
        if (extractingRemoteSubId == track.id) return
        extractingRemoteSubId = track.id
        showPfToast(if (track.source == "embedded" && !track.cached) "Extracting subtitles…" else "Loading subtitles…")
        scope.launch {
            val subUrl = "${server.url}${track.url}"
            val raw = onLoadSubtitleText(subUrl)
            extractingRemoteSubId = null
            if (!raw.isNullOrBlank()) {
                val parsed = SubtitleCueParser.parse(raw)
                loadedRemoteCues = loadedRemoteCues + (track.id to parsed)
                selectEmbeddedTextTrack(null)
                activeRemoteSubId = track.id
                openPopup = null
                showPfToast("Subtitles: ${track.label}")
            } else {
                showPfToast("Could not load subtitle track")
            }
        }
    }

    fun togglePlayPause() {
        pokeHud()
        if (exoPlayer.isPlaying) {
            exoPlayer.pause()
            onReportProgress(currentPosMs / 1000.0, durationMs / 1000.0)
        } else {
            if (exoPlayer.playbackState == Player.STATE_ENDED) exoPlayer.seekTo(0L)
            exoPlayer.play()
        }
    }

    fun seekRelative(deltaMs: Long) {
        pokeHud()
        val maxDur = durationMs.coerceAtLeast(currentPosMs + deltaMs)
        val target = (currentPosMs + deltaMs).coerceIn(0L, maxDur)
        exoPlayer.seekTo(target)
        currentPosMs = target
        if (deltaMs < 0) seekRippleLeft = true else seekRippleRight = true
    }

    fun closePlayerCleanlySyncing() {
        val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
        val dur = exoPlayer.duration.coerceAtLeast(0L)
        onReportProgress(pos / 1000.0, dur / 1000.0)
        onClose()
    }

    // Immersive system bars
    DisposableEffect(isImmersiveFs, activity) {
        val window = activity?.window
        if (window != null) {
            val controller = WindowCompat.getInsetsController(window, hostView)
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (isImmersiveFs) controller.hide(WindowInsetsCompat.Type.systemBars())
            else controller.show(WindowInsetsCompat.Type.systemBars())
        }
        onDispose {
            if (window != null) {
                WindowCompat.getInsetsController(window, hostView).show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    // ExoPlayer listeners + cleanup
    DisposableEffect(item.fileId) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
                pokeHud()
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                isBuffering = playbackState == Player.STATE_BUFFERING
                if (playbackState == Player.STATE_READY) {
                    val dur = exoPlayer.duration.coerceAtLeast(0L)
                    if (dur > 0L) durationMs = dur
                    if (!didSeekResume && resumePositionSec > 5.0 && (resumePositionSec * 1000) < dur - 2000) {
                        didSeekResume = true
                        exoPlayer.seekTo((resumePositionSec * 1000).toLong())
                        showPfToast("Resumed at ${pfFormatClock((resumePositionSec * 1000).toLong())}")
                    }
                    applyVolumeAndBoost(volPercent, muted)
                } else if (playbackState == Player.STATE_ENDED) {
                    isBuffering = false
                    if (sleepMode == "end") {
                        sleepMode = "0"
                        onClose()
                    } else if (nextEpisode != null) {
                        onPlayNextEpisode(nextEpisode)
                    }
                }
            }

            override fun onVideoSizeChanged(size: VideoSize) {
                if (size.width > 0 && size.height > 0) {
                    videoWidth = size.width
                    videoHeight = size.height
                }
            }

            override fun onTracksChanged(tracks: Tracks) {
                val aud = mutableListOf<PfEmbeddedTrack>()
                val txt = mutableListOf<PfEmbeddedTrack>()
                tracks.groups.forEachIndexed { gIdx, group ->
                    for (tIdx in 0 until group.length) {
                        val fmt = group.getTrackFormat(tIdx)
                        val label = listOfNotNull(
                            fmt.label?.takeIf { it.isNotBlank() },
                            fmt.language?.takeIf { it.isNotBlank() && it != "und" }?.uppercase()
                        ).joinToString(" · ").ifBlank {
                            if (group.type == C.TRACK_TYPE_AUDIO) "Audio ${aud.size + 1}" else "Track ${txt.size + 1}"
                        }
                        val entry = PfEmbeddedTrack(
                            groupIndex = gIdx,
                            trackIndex = tIdx,
                            group = group,
                            label = label,
                            selected = group.isTrackSelected(tIdx)
                        )
                        if (group.type == C.TRACK_TYPE_AUDIO) aud += entry
                        else if (group.type == C.TRACK_TYPE_TEXT) txt += entry
                    }
                }
                embeddedAudioTracks = aud
                embeddedTextTracks = txt
            }

            override fun onCues(cueGroup: CueGroup) {
                val txt = cueGroup.cues.mapNotNull { it.text?.toString()?.trim() }.filter { it.isNotEmpty() }.joinToString("\n")
                embeddedCueText = txt.ifBlank { null }
            }

            override fun onPlayerError(error: PlaybackException) {
                isBuffering = false
                showPfToast("Playback error: ${error.errorCodeName}")
            }
        }
        exoPlayer.addListener(listener)

        onDispose {
            val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
            val dur = exoPlayer.duration.coerceAtLeast(0L)
            if (pos > 3000L) onReportProgress(pos / 1000.0, dur / 1000.0)
            exoPlayer.removeListener(listener)
            runCatching { loudnessEnhancer?.release() }
            loudnessEnhancer = null
            exoPlayer.release()
        }
    }

    // Discover remote /api/subtitles tracks (MKV/MP4 embedded & sibling .srt/.vtt)
    LaunchedEffect(item.fileId) {
        val discovered = onLoadSubtitles(item)
        remoteSubTracks = discovered
        val autoExt = discovered.firstOrNull { it.source == "external" }
        val autoCached = discovered.firstOrNull { it.source == "embedded" && it.cached && it.isDefault }
        if (autoExt != null) activateRemoteSubtitle(autoExt)
        else if (autoCached != null) activateRemoteSubtitle(autoCached)
    }

    // Progress, HUD auto-hide, sleep timer & periodic sync ticker
    LaunchedEffect(item.fileId) {
        runCatching { playFocusRequester.requestFocus() }
        var lastSyncedAt = 0L
        while (true) {
            delay(350L)
            val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
            val dur = exoPlayer.duration.coerceAtLeast(0L)
            val buf = exoPlayer.bufferedPosition.coerceAtLeast(0L)
            currentPosMs = pos
            if (dur > 0L) durationMs = dur
            bufferedPosMs = buf

            val now = System.currentTimeMillis()
            if (exoPlayer.isPlaying && pos > 4000L && now - lastSyncedAt >= 5000L) {
                lastSyncedAt = now
                onReportProgress(pos / 1000.0, dur / 1000.0)
            }
            if (sleepDeadlineMs > 0L && now >= sleepDeadlineMs) {
                sleepDeadlineMs = 0L
                sleepMode = "0"
                if (exoPlayer.isPlaying) exoPlayer.pause()
                showPfToast("Sleep timer paused playback")
            }
            if (!locked && exoPlayer.isPlaying && hudVisible && openPopup == null && now - lastPokeMs > 3000L) {
                hudVisible = false
            }
        }
    }

    LaunchedEffect(toastSeq) {
        if (toastSeq > 0) {
            delay(1350L)
            toastMessage = null
        }
    }
    LaunchedEffect(seekRippleLeft) {
        if (seekRippleLeft) { delay(450L); seekRippleLeft = false }
    }
    LaunchedEffect(seekRippleRight) {
        if (seekRippleRight) { delay(450L); seekRippleRight = false }
    }
    LaunchedEffect(locked) {
        if (locked) runCatching { unlockFocusRequester.requestFocus() }
    }

    val activeSubtitleText = remember(activeRemoteSubId, loadedRemoteCues, currentPosMs, embeddedCueText) {
        val remId = activeRemoteSubId
        if (remId != null) {
            SubtitleCueParser.activeTextAt(loadedRemoteCues[remId].orEmpty(), currentPosMs)
        } else {
            embeddedCueText
        }
    }

    val showUpNext = nextEpisode != null && !upNextDismissed && durationMs > 90_000L && (durationMs - currentPosMs) in 1L..60_000L

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onPreviewKeyEvent { ev ->
                if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (ev.key) {
                    Key.Back, Key.Escape -> {
                        when {
                            openPopup != null -> openPopup = null
                            locked -> {
                                locked = false
                                pokeHud()
                                showPfToast("Touch controls unlocked")
                            }
                            else -> closePlayerCleanlySyncing()
                        }
                        true
                    }
                    Key.MediaPlayPause, Key.Spacebar -> {
                        if (!locked) togglePlayPause()
                        true
                    }
                    Key.DirectionCenter, Key.Enter -> {
                        if (locked) {
                            locked = false
                            pokeHud()
                            true
                        } else if (!hudVisible) {
                            togglePlayPause()
                            true
                        } else {
                            pokeHud()
                            false
                        }
                    }
                    Key.DirectionLeft -> {
                        if (!locked && !hudVisible) {
                            seekRelative(-10_000L)
                            true
                        } else {
                            pokeHud()
                            false
                        }
                    }
                    Key.DirectionRight -> {
                        if (!locked && !hudVisible) {
                            seekRelative(10_000L)
                            true
                        } else {
                            pokeHud()
                            false
                        }
                    }
                    Key.DirectionUp, Key.DirectionDown -> {
                        if (!locked && !hudVisible) {
                            pokeHud()
                            true
                        } else {
                            pokeHud()
                            false
                        }
                    }
                    else -> {
                        pokeHud()
                        false
                    }
                }
            }
    ) {
        // Video Surface (Media3 PlayerView)
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    player = exoPlayer
                    useController = false
                    subtitleView?.visibility = View.GONE
                    resizeMode = framingModes[framingIdx].resizeMode
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                }
            },
            update = { view ->
                view.resizeMode = framingModes[framingIdx].resizeMode
            },
            modifier = Modifier.fillMaxSize()
        )

        // Gesture Surface (single-tap Play/Pause or popup close; double-tap left/right ±10s)
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(locked, openPopup) {
                    detectTapGestures(
                        onTap = {
                            if (locked) {
                                showPfToast("Locked · Tap unlock pill")
                            } else if (openPopup != null) {
                                openPopup = null
                            } else {
                                togglePlayPause()
                            }
                        },
                        onDoubleTap = { offset ->
                            if (locked) return@detectTapGestures
                            val relX = offset.x / size.width.toFloat().coerceAtLeast(1f)
                            when {
                                relX < 0.4f -> seekRelative(-10_000L)
                                relX > 0.6f -> seekRelative(10_000L)
                                else -> togglePlayPause()
                            }
                        }
                    )
                }
        ) {}

        // Phonofilm Subtitle Cue Box (#pfVideo::cue equivalent)
        if (!activeSubtitleText.isNullOrBlank()) {
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = Color(0xAD000000),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = if (hudVisible) 118.dp else 36.dp, start = 28.dp, end = 28.dp)
            ) {
                Text(
                    text = activeSubtitleText,
                    color = Color.White,
                    fontSize = if (isWide) 19.sp else 16.sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }

        // Left / Right Seek Ripples
        AnimatedVisibility(
            visible = seekRippleLeft,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 48.dp)
        ) {
            Surface(shape = CircleShape, color = Color(0x94000000)) {
                Text("« 10s", color = Color.White, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp))
            }
        }
        AnimatedVisibility(
            visible = seekRippleRight,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 48.dp)
        ) {
            Surface(shape = CircleShape, color = Color(0x94000000)) {
                Text("10s »", color = Color.White, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp))
            }
        }

        // Center Buffering Spinner / Paused Play Circle
        if (isBuffering) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .align(Alignment.Center)
                    .clip(CircleShape)
                    .background(Color(0x94000000)),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(color = PF_ACCENT, strokeWidth = 3.dp, modifier = Modifier.size(32.dp))
            }
        } else if (!isPlaying) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .align(Alignment.Center)
                    .clip(CircleShape)
                    .background(Color(0x94000000)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(34.dp))
            }
        }

        // Phonofilm Top Pill Toast
        AnimatedVisibility(
            visible = toastMessage != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 64.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = Color(0xC7000000),
                border = BorderStroke(1.dp, Color(0x29FFFFFF))
            ) {
                Text(
                    text = toastMessage.orEmpty(),
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                )
            }
        }

        // Up Next Episode Card
        if (showUpNext && nextEpisode != null) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = Color(0xF0101014),
                border = BorderStroke(1.dp, PF_ACCENT),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 24.dp, bottom = 132.dp)
                    .width(300.dp)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("UP NEXT EPISODE", fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, color = PF_ACCENT)
                    Text(
                        text = buildString {
                            if (nextEpisode.season != null && nextEpisode.episode != null) {
                                append("S${nextEpisode.season}E${nextEpisode.episode} — ")
                            }
                            append(nextEpisode.parsedTitle.ifBlank { nextEpisode.name })
                        },
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                onReportProgress(currentPosMs / 1000.0, durationMs / 1000.0)
                                onPlayNextEpisode(nextEpisode)
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = PF_ACCENT),
                            modifier = Modifier.weight(1f).tvFocusHighlight(CircleShape)
                        ) {
                            Text("Play Next", color = Color(0xFF061018), fontWeight = FontWeight.Bold)
                        }
                        OutlinedButton(
                            onClick = { upNextDismissed = true },
                            modifier = Modifier.tvFocusHighlight(CircleShape)
                        ) {
                            Text("Hide", color = Color.White)
                        }
                    }
                }
            }
        }

        // Unlock Pill when Touch Controls Locked
        if (locked) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = 32.dp),
                contentAlignment = Alignment.BottomCenter
            ) {
                Surface(
                    shape = CircleShape,
                    color = Color(0xC7000000),
                    border = BorderStroke(1.dp, Color(0x38FFFFFF)),
                    modifier = Modifier
                        .focusRequester(unlockFocusRequester)
                        .tvFocusHighlight(CircleShape)
                        .clickable {
                            locked = false
                            pokeHud()
                            showPfToast("Touch controls unlocked")
                        }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Rounded.Lock, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                        Text("Locked · Tap to unlock", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        // Top HUD Bar
        AnimatedVisibility(
            visible = hudVisible && !locked,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color(0xD1000000), Color(0x66000000), Color.Transparent)))
                    .padding(horizontal = if (isWide) 24.dp else 14.dp, vertical = 14.dp)
                    .padding(bottom = 26.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                IconButton(onClick = { closePlayerCleanlySyncing() }, modifier = Modifier.tvFocusHighlight(CircleShape)) {
                    Icon(Icons.Rounded.ChevronLeft, contentDescription = "Back", tint = Color.White, modifier = Modifier.size(30.dp))
                }
                Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = item.parsedTitle.ifBlank { item.name } + if (item.isTv && item.season != null && item.episode != null) " — S${item.season}E${item.episode}" else "",
                        color = Color.White,
                        fontSize = if (isWide) 19.sp else 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (sleepMode != "0") {
                        Surface(shape = CircleShape, color = Color(0x29FFFFFF)) {
                            Text(
                                text = if (sleepMode == "end") "🌙 End" else "🌙 ${sleepMode}m",
                                color = Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
                IconButton(
                    onClick = {
                        pokeHud()
                        openPopup = if (openPopup == PfPopupMenu.SLEEP) null else PfPopupMenu.SLEEP
                    },
                    modifier = Modifier.tvFocusHighlight(CircleShape)
                ) {
                    Icon(Icons.Rounded.DarkMode, contentDescription = "Sleep timer", tint = if (sleepMode != "0") PF_ACCENT else Color.White)
                }
                IconButton(
                    onClick = {
                        pokeHud()
                        framingIdx = (framingIdx + 1) % framingModes.size
                        showPfToast("Framing: ${framingModes[framingIdx].label}")
                    },
                    modifier = Modifier.tvFocusHighlight(CircleShape)
                ) {
                    Icon(Icons.Rounded.AspectRatio, contentDescription = "Picture framing", tint = Color.White)
                }
                IconButton(
                    onClick = {
                        pokeHud()
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && activity != null) {
                            val ratio = if (videoWidth > 0 && videoHeight > 0) Rational(videoWidth, videoHeight) else Rational(16, 9)
                            val ok = runCatching {
                                activity.enterPictureInPictureMode(PictureInPictureParams.Builder().setAspectRatio(ratio).build())
                            }.getOrDefault(false)
                            if (!ok) showPfToast("Picture-in-Picture unavailable on this device")
                        } else {
                            showPfToast("Picture-in-Picture requires Android 8+")
                        }
                    },
                    modifier = Modifier.tvFocusHighlight(CircleShape)
                ) {
                    Icon(Icons.Rounded.PictureInPictureAlt, contentDescription = "Picture in picture", tint = Color.White)
                }
                IconButton(
                    onClick = {
                        locked = true
                        openPopup = null
                        hudVisible = false
                        showPfToast("Controls locked")
                    },
                    modifier = Modifier.tvFocusHighlight(CircleShape)
                ) {
                    Icon(Icons.Rounded.Lock, contentDescription = "Lock controls", tint = Color.White)
                }
            }
        }

        // Bottom HUD Bar
        AnimatedVisibility(
            visible = hudVisible && !locked,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0x8C000000), Color(0xE6000000))))
                    .padding(horizontal = if (isWide) 24.dp else 14.dp, vertical = 14.dp)
                    .padding(top = 34.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PhonofilmScrubberBar(
                    currentPosMs = currentPosMs,
                    bufferedPosMs = bufferedPosMs,
                    durationMs = durationMs,
                    onSeekTo = { targetMs ->
                        pokeHud()
                        exoPlayer.seekTo(targetMs)
                        currentPosMs = targetMs
                    },
                    onScrubStep = { deltaMs -> seekRelative(deltaMs) }
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(if (isWide) 8.dp else 2.dp)
                ) {
                    IconButton(
                        onClick = { togglePlayPause() },
                        modifier = Modifier
                            .focusRequester(playFocusRequester)
                            .tvFocusHighlight(CircleShape)
                    ) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = "Play or Pause",
                            tint = Color.White,
                            modifier = Modifier.size(26.dp)
                        )
                    }

                    IconButton(
                        onClick = {
                            pokeHud()
                            applyVolumeAndBoost(volPercent, !muted)
                            showPfToast(if (muted) "Muted" else "Volume $volPercent%")
                        },
                        modifier = Modifier.tvFocusHighlight(CircleShape)
                    ) {
                        Icon(
                            imageVector = if (muted || volPercent == 0) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                            contentDescription = "Mute",
                            tint = Color.White
                        )
                    }

                    if (isWide) {
                        PhonofilmVolumeBoostSlider(
                            effectivePercent = if (muted) 0 else volPercent,
                            onChangePercent = { pct ->
                                pokeHud()
                                applyVolumeAndBoost(pct, pct == 0)
                                if (pct > 100) showPfToast("Audio Boost: $pct%")
                            }
                        )
                        if (!muted && volPercent > 100) {
                            Surface(shape = RoundedCornerShape(6.dp), color = Color(0x29EF4444)) {
                                Text(
                                    text = "$volPercent%",
                                    color = Color(0xFFF87171),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = Color.Transparent,
                        modifier = Modifier
                            .tvFocusHighlight(RoundedCornerShape(6.dp))
                            .clickable {
                                pokeHud()
                                showRemaining = !showRemaining
                            }
                    ) {
                        val clockText = if (showRemaining && durationMs > 0L) {
                            "-${pfFormatClock(durationMs - currentPosMs)} / ${pfFormatClock(durationMs)}"
                        } else {
                            "${pfFormatClock(currentPosMs)} / ${pfFormatClock(durationMs)}"
                        }
                        Text(
                            text = clockText,
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
                        )
                    }

                    Spacer(modifier = Modifier.weight(1f))

                    PfChipButton(
                        icon = Icons.Rounded.Settings,
                        label = if (videoHeight >= 2160) "4K · Direct" else if (videoHeight > 0) "${videoHeight}p · Direct" else "${item.resolution} · Direct",
                        showLabel = isWide,
                        highlighted = openPopup == PfPopupMenu.QUALITY,
                        onClick = {
                            pokeHud()
                            openPopup = if (openPopup == PfPopupMenu.QUALITY) null else PfPopupMenu.QUALITY
                        }
                    )

                    PfChipButton(
                        icon = Icons.Rounded.Speed,
                        label = if (speed == 1f) "Speed" else "${speed}×",
                        showLabel = isWide,
                        highlighted = speed != 1f || openPopup == PfPopupMenu.SPEED,
                        onClick = {
                            pokeHud()
                            openPopup = if (openPopup == PfPopupMenu.SPEED) null else PfPopupMenu.SPEED
                        }
                    )

                    PfChipButton(
                        icon = Icons.Rounded.Audiotrack,
                        label = "Audio",
                        showLabel = isWide,
                        highlighted = openPopup == PfPopupMenu.AUDIO,
                        onClick = {
                            pokeHud()
                            openPopup = if (openPopup == PfPopupMenu.AUDIO) null else PfPopupMenu.AUDIO
                        }
                    )

                    val subsActive = activeRemoteSubId != null || embeddedTextTracks.any { it.selected }
                    PfChipButton(
                        icon = Icons.Rounded.Subtitles,
                        label = "Subtitles",
                        showLabel = isWide,
                        highlighted = subsActive || openPopup == PfPopupMenu.SUBS,
                        onClick = {
                            pokeHud()
                            openPopup = if (openPopup == PfPopupMenu.SUBS) null else PfPopupMenu.SUBS
                        }
                    )

                    IconButton(
                        onClick = {
                            pokeHud()
                            isImmersiveFs = !isImmersiveFs
                        },
                        modifier = Modifier.tvFocusHighlight(CircleShape)
                    ) {
                        Icon(
                            imageVector = if (isImmersiveFs) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                            contentDescription = "Fullscreen",
                            tint = Color.White
                        )
                    }
                }
            }
        }

        // Floating Dark-Glass Popovers (Sleep / Quality / Speed / Audio / Subtitles)
        if (openPopup != null && !locked) {
            val isTopDrop = openPopup == PfPopupMenu.SLEEP
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = PF_POPOVER_BG,
                border = BorderStroke(1.dp, PF_POPOVER_BORDER),
                modifier = Modifier
                    .align(if (isTopDrop) Alignment.TopEnd else Alignment.BottomEnd)
                    .padding(
                        top = if (isTopDrop) 64.dp else 0.dp,
                        bottom = if (isTopDrop) 0.dp else 84.dp,
                        end = if (isWide) 24.dp else 14.dp
                    )
                    .widthIn(min = 160.dp, max = 250.dp)
            ) {
                Column(
                    modifier = Modifier
                        .padding(6.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    when (openPopup) {
                        PfPopupMenu.SLEEP -> {
                            PfPopoverTitle("SLEEP TIMER")
                            listOf("0" to "Off", "15" to "15 min", "30" to "30 min", "45" to "45 min", "60" to "60 min", "end" to "End of video").forEach { (code, lbl) ->
                                PfPopoverOption(
                                    label = lbl,
                                    checked = sleepMode == code,
                                    onClick = {
                                        sleepMode = code
                                        sleepDeadlineMs = when (code) {
                                            "0", "end" -> 0L
                                            else -> System.currentTimeMillis() + code.toLong() * 60_000L
                                        }
                                        openPopup = null
                                        showPfToast(if (code == "0") "Sleep timer off" else "Sleep timer: $lbl")
                                    }
                                )
                            }
                        }

                        PfPopupMenu.QUALITY -> {
                            PfPopoverTitle("SOURCE STREAM")
                            Text("Direct Play (HTTP 206)", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp))
                            Text(
                                text = buildString {
                                    if (videoWidth > 0 && videoHeight > 0) append("${videoWidth}×${videoHeight} · ")
                                    append("${item.codec} · ${FormatUtils.formatBytes(item.size)}")
                                },
                                color = Color(0x9EFFFFFF),
                                fontSize = 12.sp,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                            Button(
                                onClick = {
                                    openPopup = null
                                    onOpenExternal(streamUrl, item)
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = Color.White),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth().padding(4.dp).tvFocusHighlight(RoundedCornerShape(10.dp))
                            ) {
                                Text("Open External Player", color = Color(0xFF09090B), fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                        }

                        PfPopupMenu.SPEED -> {
                            PfPopoverTitle("SPEED")
                            listOf(0.5f to "0.5×", 0.75f to "0.75×", 1f to "1×", 1.25f to "1.25×", 1.5f to "1.5×", 2f to "2×").forEach { (sp, lbl) ->
                                PfPopoverOption(
                                    label = lbl,
                                    checked = speed == sp,
                                    onClick = {
                                        speed = sp
                                        exoPlayer.setPlaybackSpeed(sp)
                                        openPopup = null
                                        showPfToast("Speed: $lbl")
                                    }
                                )
                            }
                        }

                        PfPopupMenu.AUDIO -> {
                            PfPopoverTitle("AUDIO TRACK")
                            if (embeddedAudioTracks.isEmpty()) {
                                PfPopoverOption(label = "Default (Original)", checked = true, onClick = { openPopup = null })
                            } else {
                                embeddedAudioTracks.forEach { tr ->
                                    PfPopoverOption(
                                        label = tr.label,
                                        checked = tr.selected,
                                        onClick = {
                                            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                                .buildUpon()
                                                .setOverrideForType(TrackSelectionOverride(tr.group.mediaTrackGroup, tr.trackIndex))
                                                .build()
                                            openPopup = null
                                            showPfToast("Audio: ${tr.label}")
                                        }
                                    )
                                }
                            }
                        }

                        PfPopupMenu.SUBS -> {
                            PfPopoverTitle("SUBTITLES")
                            val embSelected = embeddedTextTracks.firstOrNull { it.selected }
                            PfPopoverOption(
                                label = "Off",
                                checked = activeRemoteSubId == null && embSelected == null,
                                onClick = {
                                    selectEmbeddedTextTrack(null)
                                    openPopup = null
                                    showPfToast("Subtitles off")
                                }
                            )
                            remoteSubTracks.forEach { tr ->
                                val tag = when {
                                    extractingRemoteSubId == tr.id -> "Extracting…"
                                    tr.source == "external" -> tr.codec.ifBlank { "EXT" }
                                    else -> "${tr.codec.ifBlank { "SUB" }}${if (tr.cached || loadedRemoteCues.containsKey(tr.id)) " · Cached" else ""}"
                                }
                                PfPopoverOption(
                                    label = tr.label,
                                    tag = tag,
                                    checked = activeRemoteSubId == tr.id,
                                    onClick = { activateRemoteSubtitle(tr) }
                                )
                            }
                            embeddedTextTracks.forEach { emb ->
                                PfPopoverOption(
                                    label = emb.label,
                                    tag = "Exo",
                                    checked = activeRemoteSubId == null && emb.selected,
                                    onClick = {
                                        selectEmbeddedTextTrack(emb)
                                        openPopup = null
                                        showPfToast("Subtitles: ${emb.label}")
                                    }
                                )
                            }
                        }

                        null -> {}
                    }
                }
            }
        }
    }
}

@Composable
private fun PhonofilmScrubberBar(
    currentPosMs: Long,
    bufferedPosMs: Long,
    durationMs: Long,
    onSeekTo: (Long) -> Unit,
    onScrubStep: (Long) -> Unit
) {
    val density = LocalDensity.current
    var draggingRatio by remember { mutableStateOf<Float?>(null) }
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()

    val progressRatio = when {
        draggingRatio != null -> draggingRatio!!
        durationMs > 0L -> (currentPosMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
        else -> 0f
    }
    val bufferedRatio = if (durationMs > 0L) (bufferedPosMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(28.dp)
            .onPreviewKeyEvent { ev ->
                if (ev.type != KeyEventType.KeyDown || !isFocused) return@onPreviewKeyEvent false
                when (ev.key) {
                    Key.DirectionLeft -> { onScrubStep(-10_000L); true }
                    Key.DirectionRight -> { onScrubStep(10_000L); true }
                    else -> false
                }
            }
            .pointerInput(durationMs) {
                detectTapGestures { offset ->
                    if (durationMs > 0L) {
                        val ratio = (offset.x / size.width.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
                        onSeekTo((ratio * durationMs).toLong())
                    }
                }
            }
            .pointerInput(durationMs) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        draggingRatio = (offset.x / size.width.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        draggingRatio = (change.position.x / size.width.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
                    },
                    onDragEnd = {
                        val finalR = draggingRatio
                        draggingRatio = null
                        if (finalR != null && durationMs > 0L) {
                            onSeekTo((finalR * durationMs).toLong())
                        }
                    },
                    onDragCancel = { draggingRatio = null }
                )
            }
            .tvFocusHighlight(RoundedCornerShape(8.dp))
            .clickable(interactionSource = interactionSource, indication = null) { }
    ) {
        val trackHeight = if (draggingRatio != null || isFocused) 7.dp else 5.dp
        val widthPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
        val thumbX = (progressRatio * widthPx).roundToInt()

        if (draggingRatio != null && durationMs > 0L) {
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = Color(0xE0000000),
                border = BorderStroke(1.dp, Color(0x26FFFFFF)),
                modifier = Modifier.offset { IntOffset((thumbX - 42).coerceIn(0, (widthPx - 84).toInt().coerceAtLeast(0)), -62) }
            ) {
                Text(
                    text = pfFormatClock((draggingRatio!! * durationMs).toLong()),
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(trackHeight)
                .align(Alignment.CenterStart)
                .clip(CircleShape)
                .background(Color(0x40FFFFFF))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(bufferedRatio)
                    .fillMaxHeight()
                    .background(Color(0x59FFFFFF))
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth(progressRatio)
                    .fillMaxHeight()
                    .background(PF_ACCENT)
            )
        }

        Box(
            modifier = Modifier
                .offset { IntOffset((thumbX - 18).coerceIn(0, (widthPx - 24).toInt().coerceAtLeast(0)), 0) }
                .size(if (draggingRatio != null || isFocused) 16.dp else 14.dp)
                .align(Alignment.CenterStart)
                .clip(CircleShape)
                .background(PF_ACCENT)
        )
    }
}

@Composable
private fun PhonofilmVolumeBoostSlider(
    effectivePercent: Int,
    onChangePercent: (Int) -> Unit
) {
    val ratio = (effectivePercent / 150f).coerceIn(0f, 1f)
    val normalStop = 100f / 150f

    Canvas(
        modifier = Modifier
            .width(88.dp)
            .height(22.dp)
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val r = (offset.x / size.width.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
                    onChangePercent((r * 150f).roundToInt())
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    val r = (change.position.x / size.width.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
                    onChangePercent((r * 150f).roundToInt())
                }
            }
    ) {
        val y = size.height / 2f
        val normalX = size.width * normalStop
        val curX = size.width * ratio
        drawLine(Color(0x4DFFFFFF), Offset(0f, y), Offset(normalX, y), strokeWidth = 4.dp.toPx(), cap = StrokeCap.Round)
        drawLine(Color(0x73EF4444), Offset(normalX, y), Offset(size.width, y), strokeWidth = 4.dp.toPx(), cap = StrokeCap.Round)
        if (curX <= normalX) {
            drawLine(Color.White, Offset(0f, y), Offset(curX, y), strokeWidth = 4.dp.toPx(), cap = StrokeCap.Round)
        } else {
            drawLine(Color.White, Offset(0f, y), Offset(normalX, y), strokeWidth = 4.dp.toPx(), cap = StrokeCap.Round)
            drawLine(Color(0xFFEF4444), Offset(normalX, y), Offset(curX, y), strokeWidth = 4.dp.toPx(), cap = StrokeCap.Round)
        }
        drawCircle(Color.White, radius = 6.dp.toPx(), center = Offset(curX, y))
    }
}

@Composable
private fun PfChipButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    showLabel: Boolean,
    highlighted: Boolean,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = Color.Transparent,
        modifier = Modifier
            .tvFocusHighlight(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            val tint = if (highlighted) PF_ACCENT else Color(0xE6FFFFFF)
            Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(19.dp))
            if (showLabel) {
                Text(label, color = tint, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
        }
    }
}

@Composable
private fun PfPopoverTitle(title: String) {
    Text(
        text = title,
        fontSize = 10.sp,
        fontWeight = FontWeight.Bold,
        color = Color(0x73FFFFFF),
        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
    )
}

@Composable
private fun PfPopoverOption(
    label: String,
    checked: Boolean,
    tag: String? = null,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = if (checked) Color(0x14FFFFFF) else Color.Transparent,
        modifier = Modifier
            .fillMaxWidth()
            .tvFocusHighlight(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = label,
                color = Color.White,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (!tag.isNullOrBlank()) {
                Text(text = tag, color = Color(0x9EFFFFFF), fontSize = 10.sp)
            }
            if (checked) {
                Icon(Icons.Rounded.Check, contentDescription = null, tint = PF_ACCENT, modifier = Modifier.size(14.dp))
            }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private fun pfFormatClock(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val h = totalSec / 3600L
    val m = (totalSec % 3600L) / 60L
    val s = totalSec % 60L
    return if (h > 0L) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}
