package com.orbitfiles.app.ui.network

import android.net.Uri
import android.widget.VideoView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.orbitfiles.app.data.server.ServerProfile
import com.orbitfiles.app.data.server.TmdbMetadataItem
import com.orbitfiles.app.domain.engine.FormatUtils
import com.orbitfiles.app.domain.model.DiscoveredServer
import com.orbitfiles.app.domain.model.RemoteAudioTrack
import com.orbitfiles.app.domain.model.RemoteVideoItem
import com.orbitfiles.app.ui.components.StatusPill
import com.orbitfiles.app.ui.components.rememberIsTv
import com.orbitfiles.app.ui.components.rememberIsWideLayout
import com.orbitfiles.app.ui.components.tvFocusHighlight
import com.orbitfiles.app.ui.theme.OrbitColors
import kotlinx.coroutines.delay

private data class VideoCatalogCardModel(
    val key: String,
    val title: String,
    val isTvShow: Boolean,
    val matched: Boolean,
    val year: Int?,
    val rating: Double?,
    val overview: String,
    val posterUrl: String?,
    val backdropUrl: String?,
    val folderPath: String,
    val primaryItem: RemoteVideoItem,
    val seasons: Map<Int, List<RemoteVideoItem>>
)

@Composable
private fun rememberRemoteBitmap(
    fullUrl: String?,
    loader: suspend (String) -> ImageBitmap?
): ImageBitmap? {
    val img by produceState<ImageBitmap?>(initialValue = null, key1 = fullUrl) {
        value = if (fullUrl.isNullOrBlank()) null else loader(fullUrl)
    }
    return img
}

@Composable
fun RemoteVideoServerView(
    server: DiscoveredServer,
    state: NetworkUiState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onOpenInBrowser: (String) -> Unit,
    onSelectProfile: (String) -> Unit,
    onSetFilter: (String) -> Unit,
    onOpenShow: (String, Int) -> Unit,
    onSelectShowSeason: (Int) -> Unit,
    onCloseShow: () -> Unit,
    onPlayVideo: (RemoteVideoItem) -> Unit,
    onLoadRemoteImage: suspend (String) -> ImageBitmap?
) {
    val isTv = rememberIsTv()
    val isWide = rememberIsWideLayout()
    val cols = if (isWide) 4 else 2
    var showProfileDialog by remember { mutableStateOf(false) }

    val groupedCatalog = remember(state.videoItems, state.videoTmdbByFileId) {
        val map = LinkedHashMap<String, MutableList<RemoteVideoItem>>()
        state.videoItems.forEach { item ->
            val meta = state.videoTmdbByFileId[item.fileId]
            val isShow = (item.isTv && item.season != null && item.episode != null) ||
                (meta?.matched == true && meta.mediaType == "tv")
            val key = if (isShow) {
                if (meta?.matched == true && meta.tmdbId != null) "tv-${meta.tmdbId}"
                else "tv-${(meta?.title?.ifBlank { item.parsedTitle } ?: item.parsedTitle).lowercase()}"
            } else {
                "mov-${item.fileId}"
            }
            map.getOrPut(key) { mutableListOf() }.add(item)
        }
        map.entries.map { (key, list) ->
            val first = list.first()
            val meta = list.firstNotNullOfOrNull { state.videoTmdbByFileId[it.fileId]?.takeIf(TmdbMetadataItem::matched) }
            val isShow = key.startsWith("tv-")
            val seasons = if (isShow) {
                list.groupBy { it.season ?: 1 }.toSortedMap().mapValues { (_, eps) ->
                    eps.sortedWith(compareBy<RemoteVideoItem> { it.episode ?: 0 }.thenBy { it.name })
                }
            } else emptyMap()
            VideoCatalogCardModel(
                key = key,
                title = meta?.title?.ifBlank { first.parsedTitle } ?: first.parsedTitle.ifBlank { first.name },
                isTvShow = isShow,
                matched = meta != null,
                year = meta?.year ?: first.parsedYear,
                rating = meta?.rating,
                overview = meta?.overview.orEmpty(),
                posterUrl = meta?.posterUrl?.let { "${server.url}$it" },
                backdropUrl = meta?.backdropUrl?.let { "${server.url}$it" },
                folderPath = first.folderPath,
                primaryItem = first,
                seasons = seasons
            )
        }
    }

    val selectedShow = remember(groupedCatalog, state.selectedShowKey) {
        groupedCatalog.firstOrNull { it.key == state.selectedShowKey }
    }

    if (selectedShow != null) {
        RemoteTvShowDetailView(
            show = selectedShow,
            selectedSeason = state.selectedShowSeason,
            activeProfile = state.activeProfile,
            onBack = onCloseShow,
            onSelectSeason = onSelectShowSeason,
            onPlayEpisode = onPlayVideo,
            onLoadRemoteImage = onLoadRemoteImage
        )
        return
    }

    val filteredCatalog = remember(groupedCatalog, state.videoFilter) {
        when (state.videoFilter) {
            "MOVIES" -> groupedCatalog.filter { !it.isTvShow }
            "SHOWS" -> groupedCatalog.filter { it.isTvShow }
            else -> groupedCatalog
        }
    }

    val continueWatching = remember(state.activeProfile, state.videoItems) {
        val entries = state.activeProfile?.videoProgress?.values?.sortedByDescending { it.updatedAt }.orEmpty()
        entries.mapNotNull { prog ->
            state.videoItems.firstOrNull { it.fileId == prog.fileId }?.let { it to prog }
        }
    }

    val heroItem = remember(continueWatching, groupedCatalog) {
        val cwPair = continueWatching.firstOrNull()
        if (cwPair != null) {
            val matchedCard = groupedCatalog.firstOrNull { card ->
                card.primaryItem.fileId == cwPair.first.fileId ||
                    card.seasons.values.any { eps -> eps.any { it.fileId == cwPair.first.fileId } }
            }
            Triple(cwPair.first, matchedCard, cwPair.second)
        } else {
            val firstCard = groupedCatalog.firstOrNull()
            if (firstCard != null) Triple(firstCard.primaryItem, firstCard, null) else null
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(OrbitColors.Surface)
    ) {
        RemoteModeHeaderBar(
            title = server.serviceName,
            modeBadge = "Video Server",
            activeProfile = state.activeProfile,
            onBack = onBack,
            onSwitchProfile = { showProfileDialog = true },
            onRefresh = onRetry,
            onOpenWeb = { onOpenInBrowser(server.url) }
        )

        if (state.isLoading) {
            LinearProgressIndicator(color = OrbitColors.Primary, modifier = Modifier.fillMaxWidth())
        }

        state.error?.let { err ->
            RemoteErrorBanner(err = err, onRetry = onRetry)
        }

        LazyVerticalGrid(
            columns = GridCells.Fixed(cols),
            contentPadding = PaddingValues(
                horizontal = if (isTv) 28.dp else 16.dp,
                vertical = if (isTv) 16.dp else 10.dp
            ),
            horizontalArrangement = Arrangement.spacedBy(if (isTv) 16.dp else 12.dp),
            verticalArrangement = Arrangement.spacedBy(if (isTv) 18.dp else 14.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            if (heroItem != null) {
                item(key = "hero", span = { GridItemSpan(cols) }) {
                    val (playEntry, cardModel, resumeProg) = heroItem
                    val artUrl = cardModel?.backdropUrl ?: cardModel?.posterUrl
                    val heroBitmap = rememberRemoteBitmap(artUrl, onLoadRemoteImage)
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = OrbitColors.SurfaceContainerLowest,
                        border = BorderStroke(1.dp, OrbitColors.SlateOutline),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(if (isTv) 250.dp else 210.dp)
                    ) {
                        Box(modifier = Modifier.fillMaxSize()) {
                            if (heroBitmap != null) {
                                Image(
                                    bitmap = heroBitmap,
                                    contentDescription = cardModel?.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.horizontalGradient(
                                            listOf(
                                                Color(0xF00B111E),
                                                Color(0xCC0B111E),
                                                Color(0x550B111E)
                                            )
                                        )
                                    )
                            )
                            Column(
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .padding(if (isTv) 24.dp else 16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = if (resumeProg != null) "CONTINUE WATCHING" else "FEATURED IN LIBRARY",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = OrbitColors.Primary,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = cardModel?.title ?: playEntry.parsedTitle.ifBlank { playEntry.name },
                                    style = if (isTv) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.titleLarge,
                                    color = Color.White,
                                    fontWeight = FontWeight.ExtraBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    cardModel?.rating?.let { r ->
                                        StatusPill(text = "★ ${"%.1f".format(r)}", containerColor = Color(0x33F59E0B), contentColor = Color(0xFFFBBF24))
                                    }
                                    StatusPill(text = "${playEntry.resolution} • ${playEntry.codec}", containerColor = Color(0x3338BDF8), contentColor = Color(0xFF7DD3FC))
                                }
                                if (cardModel?.overview?.isNotBlank() == true) {
                                    Text(
                                        text = cardModel.overview,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color(0xFFD1D5DB),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Button(
                                        onClick = { onPlayVideo(playEntry) },
                                        colors = ButtonDefaults.buttonColors(containerColor = OrbitColors.Primary),
                                        shape = CircleShape,
                                        modifier = Modifier.tvFocusHighlight(CircleShape)
                                    ) {
                                        Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                                        Spacer(Modifier.width(4.dp))
                                        Text(if (resumeProg != null) "Resume" else "Play")
                                    }
                                    if (cardModel?.isTvShow == true) {
                                        OutlinedButton(
                                            onClick = { onOpenShow(cardModel.key, cardModel.seasons.keys.firstOrNull() ?: 1) },
                                            shape = CircleShape,
                                            modifier = Modifier.tvFocusHighlight(CircleShape)
                                        ) {
                                            Text("Episodes", color = Color.White)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (continueWatching.isNotEmpty()) {
                item(key = "cw_title", span = { GridItemSpan(cols) }) {
                    Text(
                        text = "Continue Watching",
                        style = MaterialTheme.typography.titleMedium,
                        color = OrbitColors.OnSurface,
                        fontWeight = FontWeight.Bold
                    )
                }
                item(key = "cw_row", span = { GridItemSpan(cols) }) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(continueWatching, key = { it.first.fileId }) { (video, prog) ->
                            val pct = if (prog.durationSec > 0) (prog.positionSec / prog.durationSec).toFloat().coerceIn(0.02f, 0.99f) else 0.1f
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = OrbitColors.SurfaceContainerLowest,
                                border = BorderStroke(1.dp, OrbitColors.SlateOutline),
                                modifier = Modifier
                                    .width(if (isTv) 240.dp else 190.dp)
                                    .tvFocusHighlight(RoundedCornerShape(14.dp))
                                    .clickable { onPlayVideo(video) }
                            ) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        text = prog.title.ifBlank { video.parsedTitle.ifBlank { video.name } },
                                        style = MaterialTheme.typography.titleSmall,
                                        color = OrbitColors.OnSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${video.resolution} • ${formatClockMillis((prog.positionSec * 1000).toLong())}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = OrbitColors.SlateMuted
                                    )
                                    LinearProgressIndicator(
                                        progress = { pct },
                                        color = OrbitColors.Primary,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item(key = "filter_chips", span = { GridItemSpan(cols) }) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState())
                ) {
                    listOf("ALL" to "All Videos", "MOVIES" to "Movies", "SHOWS" to "TV Shows").forEach { (key, label) ->
                        val selected = state.videoFilter == key
                        Surface(
                            shape = CircleShape,
                            color = if (selected) OrbitColors.Primary else OrbitColors.SurfaceContainerLowest,
                            border = BorderStroke(1.dp, if (selected) OrbitColors.Primary else OrbitColors.SlateOutline),
                            modifier = Modifier
                                .tvFocusHighlight(CircleShape)
                                .clickable { onSetFilter(key) }
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (selected) OrbitColors.OnPrimary else OrbitColors.OnSurface,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp)
                            )
                        }
                    }
                }
            }

            if (filteredCatalog.isEmpty() && !state.isLoading) {
                item(key = "empty_videos", span = { GridItemSpan(cols) }) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = OrbitColors.SurfaceContainerLowest,
                        border = BorderStroke(1.dp, OrbitColors.SlateOutline)
                    ) {
                        Text(
                            text = "No videos found in the server's shared folders.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = OrbitColors.SlateMuted,
                            modifier = Modifier.padding(20.dp)
                        )
                    }
                }
            } else {
                items(filteredCatalog, key = { it.key }) { card ->
                    val posterBitmap = rememberRemoteBitmap(card.posterUrl, onLoadRemoteImage)
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = OrbitColors.SurfaceContainerLowest,
                        border = BorderStroke(1.dp, OrbitColors.SlateOutline),
                        modifier = Modifier
                            .fillMaxWidth()
                            .tvFocusHighlight(RoundedCornerShape(16.dp))
                            .clickable {
                                if (card.isTvShow) {
                                    onOpenShow(card.key, card.seasons.keys.firstOrNull() ?: 1)
                                } else {
                                    onPlayVideo(card.primaryItem)
                                }
                            }
                    ) {
                        Column {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(2f / 3f)
                                    .background(OrbitColors.SurfaceContainer)
                            ) {
                                if (posterBitmap != null) {
                                    Image(
                                        bitmap = posterBitmap,
                                        contentDescription = card.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Icon(
                                        imageVector = if (card.isTvShow) Icons.Rounded.Tv else Icons.Rounded.Movie,
                                        contentDescription = null,
                                        tint = OrbitColors.Primary,
                                        modifier = Modifier
                                            .size(44.dp)
                                            .align(Alignment.Center)
                                    )
                                }
                                StatusPill(
                                    text = if (card.isTvShow) "TV • ${card.seasons.values.sumOf { it.size }} Ep" else card.primaryItem.resolution,
                                    containerColor = Color(0xCC0B111E),
                                    contentColor = Color.White,
                                    modifier = Modifier
                                        .align(Alignment.TopStart)
                                        .padding(8.dp)
                                )
                            }
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(
                                    text = card.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = OrbitColors.OnSurface,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = buildString {
                                        if (card.year != null) append("${card.year} • ")
                                        append("${card.primaryItem.codec} ${card.primaryItem.container}")
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = OrbitColors.SlateMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showProfileDialog && state.profiles.isNotEmpty()) {
        RemoteProfilePickerDialog(
            profiles = state.profiles,
            activeProfileId = state.activeProfileId,
            onSelect = {
                onSelectProfile(it)
                showProfileDialog = false
            },
            onDismiss = { showProfileDialog = false }
        )
    }
}

@Composable
private fun RemoteTvShowDetailView(
    show: VideoCatalogCardModel,
    selectedSeason: Int,
    activeProfile: ServerProfile?,
    onBack: () -> Unit,
    onSelectSeason: (Int) -> Unit,
    onPlayEpisode: (RemoteVideoItem) -> Unit,
    onLoadRemoteImage: suspend (String) -> ImageBitmap?
) {
    val isTv = rememberIsTv()
    val posterBitmap = rememberRemoteBitmap(show.posterUrl, onLoadRemoteImage)
    val seasonKeys = remember(show) { show.seasons.keys.toList() }
    val activeSeason = if (selectedSeason in seasonKeys) selectedSeason else seasonKeys.firstOrNull() ?: 1
    val episodes = show.seasons[activeSeason].orEmpty()

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(OrbitColors.Surface),
        contentPadding = PaddingValues(horizontal = if (isTv) 28.dp else 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "show_header") {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                IconButton(onClick = onBack, modifier = Modifier.tvFocusHighlight(CircleShape)) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = OrbitColors.OnSurface)
                }
                Text(
                    text = show.title,
                    style = MaterialTheme.typography.headlineSmall,
                    color = OrbitColors.OnSurface,
                    fontWeight = FontWeight.Bold
                )
            }
        }
        item(key = "show_banner") {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = OrbitColors.SurfaceContainerLowest,
                border = BorderStroke(1.dp, OrbitColors.SlateOutline)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (posterBitmap != null) {
                        Image(
                            bitmap = posterBitmap,
                            contentDescription = show.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(width = 90.dp, height = 135.dp)
                                .clip(RoundedCornerShape(12.dp))
                        )
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(text = show.overview.ifBlank { "TV Series • ${episodes.size} episodes in Season $activeSeason" }, style = MaterialTheme.typography.bodySmall, color = OrbitColors.SlateMuted)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            seasonKeys.forEach { s ->
                                val sel = s == activeSeason
                                Surface(
                                    shape = CircleShape,
                                    color = if (sel) OrbitColors.Primary else OrbitColors.SurfaceContainer,
                                    modifier = Modifier.tvFocusHighlight(CircleShape).clickable { onSelectSeason(s) }
                                ) {
                                    Text(
                                        text = "Season $s",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (sel) OrbitColors.OnPrimary else OrbitColors.OnSurface,
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        items(episodes, key = { it.fileId }) { ep ->
            val prog = activeProfile?.videoProgress?.get(ep.fileId)
            val pct = if (prog != null && prog.durationSec > 0) (prog.positionSec / prog.durationSec).toFloat().coerceIn(0f, 1f) else 0f
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = OrbitColors.SurfaceContainerLowest,
                border = BorderStroke(1.dp, OrbitColors.SlateOutline),
                modifier = Modifier
                    .fillMaxWidth()
                    .tvFocusHighlight(RoundedCornerShape(14.dp))
                    .clickable { onPlayEpisode(ep) }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    StatusPill(text = "E${ep.episode ?: 1}", containerColor = OrbitColors.CobaltIndicator, contentColor = OrbitColors.Primary)
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(text = ep.parsedTitle.ifBlank { ep.name }, style = MaterialTheme.typography.titleSmall, color = OrbitColors.OnSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(text = "${ep.resolution} • ${ep.codec} • ${FormatUtils.formatBytes(ep.size)}", style = MaterialTheme.typography.labelSmall, color = OrbitColors.SlateMuted)
                        if (pct > 0.01f) {
                            LinearProgressIndicator(progress = { pct }, color = OrbitColors.Primary, modifier = Modifier.fillMaxWidth(0.6f))
                        }
                    }
                    Icon(Icons.Rounded.PlayArrow, contentDescription = "Play episode", tint = OrbitColors.Primary)
                }
            }
        }
    }
}

@Composable
fun RemoteMusicServerView(
    server: DiscoveredServer,
    state: NetworkUiState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onOpenInBrowser: (String) -> Unit,
    onSelectProfile: (String) -> Unit,
    onSetMusicTab: (String) -> Unit,
    onOpenMusicGroup: (String) -> Unit,
    onCloseMusicGroup: () -> Unit,
    onPlayTrack: (RemoteAudioTrack, List<RemoteAudioTrack>) -> Unit,
    onTogglePlayPause: () -> Unit,
    onNextTrack: () -> Unit,
    onPrevTrack: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onToggleLike: (RemoteAudioTrack) -> Unit,
    onToggleShuffle: () -> Unit,
    onToggleRepeat: () -> Unit,
    onSetShowFullPlayer: (Boolean) -> Unit,
    onLoadRemoteImage: suspend (String) -> ImageBitmap?
) {
    val isTv = rememberIsTv()
    val isWide = rememberIsWideLayout()
    val cols = if (isWide) 4 else 2
    var showProfileDialog by remember { mutableStateOf(false) }

    if (state.showFullAudioPlayer && state.activeAudioTrack != null) {
        RemoteMusicNowPlayingView(
            server = server,
            track = state.activeAudioTrack,
            isPlaying = state.isAudioPlaying,
            positionMs = state.audioPositionMs,
            durationMs = state.audioDurationMs,
            isShuffle = state.audioShuffle,
            isRepeatOne = state.audioRepeatOne,
            isLiked = state.activeAudioTrack.fileId in state.activeProfile?.musicLikes.orEmpty(),
            lyrics = state.activeLyrics,
            onMinimize = { onSetShowFullPlayer(false) },
            onTogglePlayPause = onTogglePlayPause,
            onPrev = onPrevTrack,
            onNext = onNextTrack,
            onSeekTo = onSeekTo,
            onToggleLike = { onToggleLike(state.activeAudioTrack) },
            onToggleShuffle = onToggleShuffle,
            onToggleRepeat = onToggleRepeat,
            onLoadRemoteImage = onLoadRemoteImage
        )
        return
    }

    val profLikes = state.activeProfile?.musicLikes.orEmpty().toSet()
    val displayTracks = remember(state.audioTracks, state.musicTab, state.selectedMusicGroup, profLikes) {
        when {
            state.selectedMusicGroup != null && state.musicTab == "ALBUMS" -> state.audioTracks.filter { it.album == state.selectedMusicGroup }
            state.selectedMusicGroup != null && state.musicTab == "ARTISTS" -> state.audioTracks.filter { it.artist == state.selectedMusicGroup }
            state.selectedMusicGroup != null && state.musicTab == "FOLDERS" -> state.audioTracks.filter { it.folderPath == state.selectedMusicGroup }
            state.musicTab == "LIKED" -> state.audioTracks.filter { it.fileId in profLikes }
            else -> state.audioTracks
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(OrbitColors.Surface)
    ) {
        RemoteModeHeaderBar(
            title = server.serviceName,
            modeBadge = "Music Server",
            activeProfile = state.activeProfile,
            onBack = if (state.selectedMusicGroup != null) onCloseMusicGroup else onBack,
            onSwitchProfile = { showProfileDialog = true },
            onRefresh = onRetry,
            onOpenWeb = { onOpenInBrowser(server.url) }
        )

        if (state.isLoading) {
            LinearProgressIndicator(color = OrbitColors.Primary, modifier = Modifier.fillMaxWidth())
        }
        state.error?.let { RemoteErrorBanner(err = it, onRetry = onRetry) }

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = if (isTv) 28.dp else 16.dp, vertical = 8.dp)
        ) {
            listOf(
                "TRACKS" to "All Tracks",
                "ALBUMS" to "Albums",
                "ARTISTS" to "Artists",
                "FOLDERS" to "Folders",
                "LIKED" to "Liked"
            ).forEach { (key, label) ->
                val sel = state.musicTab == key
                Surface(
                    shape = CircleShape,
                    color = if (sel) OrbitColors.Primary else OrbitColors.SurfaceContainerLowest,
                    border = BorderStroke(1.dp, if (sel) OrbitColors.Primary else OrbitColors.SlateOutline),
                    modifier = Modifier.tvFocusHighlight(CircleShape).clickable { onSetMusicTab(key) }
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (sel) OrbitColors.OnPrimary else OrbitColors.OnSurface,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
            }
            if (displayTracks.isNotEmpty() && (state.musicTab == "TRACKS" || state.musicTab == "LIKED" || state.selectedMusicGroup != null)) {
                OutlinedButton(
                    onClick = { onPlayTrack(displayTracks.first(), displayTracks) },
                    shape = CircleShape,
                    modifier = Modifier.tvFocusHighlight(CircleShape)
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Play All")
                }
            }
        }

        Box(modifier = Modifier.weight(1f)) {
            if (state.selectedMusicGroup == null && state.musicTab in setOf("ALBUMS", "ARTISTS", "FOLDERS")) {
                val groups = remember(state.audioTracks, state.musicTab) {
                    val grouped = when (state.musicTab) {
                        "ALBUMS" -> state.audioTracks.groupBy { it.album }
                        "ARTISTS" -> state.audioTracks.groupBy { it.artist }
                        else -> state.audioTracks.groupBy { it.folderPath }
                    }
                    grouped.entries.map { (name, items) ->
                        Triple(name, "${items.size} tracks", items.firstNotNullOfOrNull { it.artUrl }?.let { "${server.url}$it" })
                    }
                }
                LazyVerticalGrid(
                    columns = GridCells.Fixed(cols),
                    contentPadding = PaddingValues(horizontal = if (isTv) 28.dp else 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(groups, key = { it.first }) { (groupName, sub, artUrl) ->
                        val artBmp = rememberRemoteBitmap(artUrl, onLoadRemoteImage)
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = OrbitColors.SurfaceContainerLowest,
                            border = BorderStroke(1.dp, OrbitColors.SlateOutline),
                            modifier = Modifier
                                .fillMaxWidth()
                                .tvFocusHighlight(RoundedCornerShape(16.dp))
                                .clickable { onOpenMusicGroup(groupName) }
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(1f)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(OrbitColors.SurfaceContainer),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (artBmp != null) {
                                        Image(bitmap = artBmp, contentDescription = groupName, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                    } else {
                                        val ic = when (state.musicTab) {
                                            "ARTISTS" -> Icons.Rounded.Person
                                            "FOLDERS" -> Icons.Rounded.Folder
                                            else -> Icons.Rounded.Album
                                        }
                                        Icon(ic, contentDescription = null, tint = OrbitColors.Primary, modifier = Modifier.size(40.dp))
                                    }
                                }
                                Text(text = groupName, style = MaterialTheme.typography.titleSmall, color = OrbitColors.OnSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(text = sub, style = MaterialTheme.typography.labelSmall, color = OrbitColors.SlateMuted)
                            }
                        }
                    }
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(horizontal = if (isTv) 28.dp else 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(displayTracks, key = { it.fileId }) { track ->
                        val active = state.activeAudioTrack?.fileId == track.fileId
                        val liked = track.fileId in profLikes
                        val artUrl = track.artUrl?.let { "${server.url}$it" }
                        val artBmp = rememberRemoteBitmap(artUrl, onLoadRemoteImage)
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (active) OrbitColors.CobaltIndicator else OrbitColors.SurfaceContainerLowest,
                            border = BorderStroke(1.dp, if (active) OrbitColors.Primary else OrbitColors.SlateOutline),
                            modifier = Modifier
                                .fillMaxWidth()
                                .tvFocusHighlight(RoundedCornerShape(14.dp))
                                .clickable { onPlayTrack(track, displayTracks) }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(OrbitColors.SurfaceContainer),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (artBmp != null) {
                                        Image(bitmap = artBmp, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                    } else {
                                        Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = OrbitColors.Primary)
                                    }
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = track.title.ifBlank { track.name },
                                        style = MaterialTheme.typography.titleSmall,
                                        color = OrbitColors.OnSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${track.artist} • ${track.album}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = OrbitColors.SlateMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                StatusPill(text = track.codec, containerColor = OrbitColors.SlateTonal, contentColor = OrbitColors.SlateMuted)
                                IconButton(onClick = { onToggleLike(track) }, modifier = Modifier.tvFocusHighlight(CircleShape)) {
                                    Icon(
                                        imageVector = if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                        contentDescription = "Like track",
                                        tint = if (liked) Color(0xFFFB7185) else OrbitColors.SlateMuted
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        state.activeAudioTrack?.let { current ->
            val miniArt = rememberRemoteBitmap(current.artUrl?.let { "${server.url}$it" }, onLoadRemoteImage)
            Surface(
                color = OrbitColors.SurfaceContainerLowest,
                border = BorderStroke(1.dp, OrbitColors.SlateOutline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    val frac = if (state.audioDurationMs > 0L) (state.audioPositionMs.toFloat() / state.audioDurationMs.toFloat()).coerceIn(0f, 1f) else 0f
                    LinearProgressIndicator(progress = { frac }, color = OrbitColors.Primary, modifier = Modifier.fillMaxWidth())
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = if (isTv) 28.dp else 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(OrbitColors.SurfaceContainer)
                                .tvFocusHighlight(RoundedCornerShape(10.dp))
                                .clickable { onSetShowFullPlayer(true) },
                            contentAlignment = Alignment.Center
                        ) {
                            if (miniArt != null) {
                                Image(bitmap = miniArt, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                            } else {
                                Icon(Icons.Rounded.Equalizer, contentDescription = null, tint = OrbitColors.Primary)
                            }
                        }
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .tvFocusHighlight(RoundedCornerShape(8.dp))
                                .clickable { onSetShowFullPlayer(true) }
                        ) {
                            Text(text = current.title.ifBlank { current.name }, style = MaterialTheme.typography.titleSmall, color = OrbitColors.OnSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(text = "${current.artist} • ${formatClockMillis(state.audioPositionMs)} / ${formatClockMillis(state.audioDurationMs)}", style = MaterialTheme.typography.labelSmall, color = OrbitColors.SlateMuted, maxLines = 1)
                        }
                        IconButton(onClick = onPrevTrack, modifier = Modifier.tvFocusHighlight(CircleShape)) {
                            Icon(Icons.Rounded.SkipPrevious, contentDescription = "Previous", tint = OrbitColors.OnSurface)
                        }
                        Button(
                            onClick = onTogglePlayPause,
                            colors = ButtonDefaults.buttonColors(containerColor = OrbitColors.Primary),
                            shape = CircleShape,
                            modifier = Modifier.tvFocusHighlight(CircleShape)
                        ) {
                            Icon(if (state.isAudioPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, contentDescription = "Play or Pause")
                        }
                        IconButton(onClick = onNextTrack, modifier = Modifier.tvFocusHighlight(CircleShape)) {
                            Icon(Icons.Rounded.SkipNext, contentDescription = "Next", tint = OrbitColors.OnSurface)
                        }
                        if (isWide) {
                            OutlinedButton(
                                onClick = { onSetShowFullPlayer(true) },
                                shape = CircleShape,
                                modifier = Modifier.tvFocusHighlight(CircleShape)
                            ) {
                                Icon(Icons.Rounded.Lyrics, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Now Playing")
                            }
                        }
                    }
                }
            }
        }
    }

    if (showProfileDialog && state.profiles.isNotEmpty()) {
        RemoteProfilePickerDialog(
            profiles = state.profiles,
            activeProfileId = state.activeProfileId,
            onSelect = {
                onSelectProfile(it)
                showProfileDialog = false
            },
            onDismiss = { showProfileDialog = false }
        )
    }
}

@Composable
private fun RemoteMusicNowPlayingView(
    server: DiscoveredServer,
    track: RemoteAudioTrack,
    isPlaying: Boolean,
    positionMs: Long,
    durationMs: Long,
    isShuffle: Boolean,
    isRepeatOne: Boolean,
    isLiked: Boolean,
    lyrics: List<Pair<Long, String>>,
    onMinimize: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onToggleLike: () -> Unit,
    onToggleShuffle: () -> Unit,
    onToggleRepeat: () -> Unit,
    onLoadRemoteImage: suspend (String) -> ImageBitmap?
) {
    val artBmp = rememberRemoteBitmap(track.artUrl?.let { "${server.url}$it" }, onLoadRemoteImage)
    val isWide = rememberIsWideLayout()
    val playFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { playFocus.requestFocus() } }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(OrbitColors.Surface)
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            OutlinedButton(onClick = onMinimize, shape = CircleShape, modifier = Modifier.tvFocusHighlight(CircleShape)) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Back to Library")
            }
            StatusPill(text = track.codec, containerColor = OrbitColors.CobaltIndicator, contentColor = OrbitColors.Primary)
        }

        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(24.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(if (isWide) 260.dp else 210.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(OrbitColors.SurfaceContainer),
                    contentAlignment = Alignment.Center
                ) {
                    if (artBmp != null) {
                        Image(bitmap = artBmp, contentDescription = track.album, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    } else {
                        Icon(Icons.Rounded.Album, contentDescription = null, tint = OrbitColors.Primary, modifier = Modifier.size(84.dp))
                    }
                }
                Text(text = track.title.ifBlank { track.name }, style = MaterialTheme.typography.headlineSmall, color = OrbitColors.OnSurface, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(text = "${track.artist} • ${track.album}", style = MaterialTheme.typography.bodyMedium, color = OrbitColors.SlateMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val frac = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
                LinearProgressIndicator(progress = { frac }, color = OrbitColors.Primary, modifier = Modifier.fillMaxWidth())
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(text = formatClockMillis(positionMs), style = MaterialTheme.typography.labelSmall, color = OrbitColors.SlateMuted)
                    Text(text = formatClockMillis(durationMs), style = MaterialTheme.typography.labelSmall, color = OrbitColors.SlateMuted)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onToggleShuffle, modifier = Modifier.tvFocusHighlight(CircleShape)) {
                        Icon(Icons.Rounded.Shuffle, contentDescription = "Shuffle", tint = if (isShuffle) OrbitColors.Primary else OrbitColors.SlateMuted)
                    }
                    IconButton(onClick = onPrev, modifier = Modifier.tvFocusHighlight(CircleShape)) {
                        Icon(Icons.Rounded.SkipPrevious, contentDescription = "Previous", tint = OrbitColors.OnSurface)
                    }
                    Button(
                        onClick = onTogglePlayPause,
                        colors = ButtonDefaults.buttonColors(containerColor = OrbitColors.Primary),
                        shape = CircleShape,
                        modifier = Modifier.focusRequester(playFocus).tvFocusHighlight(CircleShape)
                    ) {
                        Icon(if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, contentDescription = "Play or Pause")
                    }
                    IconButton(onClick = onNext, modifier = Modifier.tvFocusHighlight(CircleShape)) {
                        Icon(Icons.Rounded.SkipNext, contentDescription = "Next", tint = OrbitColors.OnSurface)
                    }
                    IconButton(onClick = onToggleRepeat, modifier = Modifier.tvFocusHighlight(CircleShape)) {
                        Icon(if (isRepeatOne) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat, contentDescription = "Repeat", tint = if (isRepeatOne) OrbitColors.Primary else OrbitColors.SlateMuted)
                    }
                    IconButton(onClick = onToggleLike, modifier = Modifier.tvFocusHighlight(CircleShape)) {
                        Icon(if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, contentDescription = "Like", tint = if (isLiked) Color(0xFFFB7185) else OrbitColors.SlateMuted)
                    }
                }
            }

            if (isWide) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = OrbitColors.SurfaceContainerLowest,
                    border = BorderStroke(1.dp, OrbitColors.SlateOutline),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(text = "Synced Lyrics (.lrc)", style = MaterialTheme.typography.titleMedium, color = OrbitColors.Primary, fontWeight = FontWeight.Bold)
                        if (lyrics.isEmpty()) {
                            Text(text = "No synced .lrc file found for this track.", style = MaterialTheme.typography.bodySmall, color = OrbitColors.SlateMuted)
                        } else {
                            val activeIdx = lyrics.indexOfLast { positionMs >= it.first }.coerceAtLeast(0)
                            LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(lyrics.indices.toList()) { idx ->
                                    val (ts, line) = lyrics[idx]
                                    val isCurrent = idx == activeIdx
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = if (isCurrent) OrbitColors.CobaltIndicator else Color.Transparent,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .tvFocusHighlight(RoundedCornerShape(10.dp))
                                            .clickable { onSeekTo(ts) }
                                    ) {
                                        Text(
                                            text = line,
                                            style = if (isCurrent) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium,
                                            color = if (isCurrent) Color.White else OrbitColors.SlateMuted,
                                            fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                                            modifier = Modifier.padding(10.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RemoteModeHeaderBar(
    title: String,
    modeBadge: String,
    activeProfile: ServerProfile?,
    onBack: () -> Unit,
    onSwitchProfile: () -> Unit,
    onRefresh: () -> Unit,
    onOpenWeb: () -> Unit
) {
    val isTv = rememberIsTv()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = if (isTv) 28.dp else 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        IconButton(onClick = onBack, modifier = Modifier.tvFocusHighlight(CircleShape)) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = OrbitColors.OnSurface)
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleMedium, color = OrbitColors.OnSurface, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            StatusPill(text = modeBadge, containerColor = OrbitColors.CobaltIndicator, contentColor = OrbitColors.Primary)
        }
        if (activeProfile != null) {
            OutlinedButton(onClick = onSwitchProfile, shape = CircleShape, modifier = Modifier.tvFocusHighlight(CircleShape)) {
                Text("${activeProfile.emoji} ${activeProfile.name}")
            }
        }
        IconButton(onClick = onRefresh, modifier = Modifier.tvFocusHighlight(CircleShape)) {
            Icon(Icons.Rounded.Refresh, contentDescription = "Refresh", tint = OrbitColors.Primary)
        }
        OutlinedButton(onClick = onOpenWeb, shape = CircleShape, modifier = Modifier.tvFocusHighlight(CircleShape)) {
            Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("Web")
        }
    }
}

@Composable
private fun RemoteErrorBanner(err: String, onRetry: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = OrbitColors.ErrorContainer,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(text = err, style = MaterialTheme.typography.bodySmall, color = OrbitColors.OnErrorContainer, modifier = Modifier.weight(1f))
            OutlinedButton(onClick = onRetry, shape = CircleShape, modifier = Modifier.tvFocusHighlight(CircleShape)) {
                Text("Retry")
            }
        }
    }
}

@Composable
fun RemoteProfilePickerDialog(
    profiles: List<ServerProfile>,
    activeProfileId: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Select Server Profile") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                profiles.forEach { p ->
                    val selected = p.id == activeProfileId
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) OrbitColors.CobaltIndicator else OrbitColors.SurfaceContainer,
                        border = BorderStroke(1.dp, if (selected) OrbitColors.Primary else OrbitColors.SlateOutline),
                        modifier = Modifier
                            .fillMaxWidth()
                            .tvFocusHighlight(RoundedCornerShape(12.dp))
                            .clickable { onSelect(p.id) }
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(text = "${p.emoji}  ${p.name}", style = MaterialTheme.typography.titleSmall, color = OrbitColors.OnSurface)
                            if (selected) StatusPill(text = "Active", containerColor = OrbitColors.EmeraldBg, contentColor = OrbitColors.EmeraldText)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.tvFocusHighlight(CircleShape)) { Text("Close") }
        }
    )
}

private fun formatClockMillis(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val h = totalSec / 3600L
    val m = (totalSec % 3600L) / 60L
    val s = totalSec % 60L
    return if (h > 0L) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}
