package com.salama.tv.ui.detail

import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import com.salama.tv.ui.browse.jumpTo
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.salama.tv.SalamaApp
import com.salama.tv.data.Favorite
import com.salama.tv.data.ImdbRating
import com.salama.tv.data.MovieInfo
import com.salama.tv.data.SeriesInfo
import com.salama.tv.player.Playback
import com.salama.tv.player.Trailers
import com.salama.tv.ui.components.LandscapeCard
import com.salama.tv.ui.components.LoadingOrError
import com.salama.tv.ui.components.MetaLine
import com.salama.tv.ui.components.Tile
import com.salama.tv.ui.components.TileKind
import com.salama.tv.ui.components.TvButton
import com.salama.tv.ui.components.TvListItem
import com.salama.tv.ui.components.formatDuration
import com.salama.tv.ui.theme.Salama
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
private fun Backdrop(image: String?, content: @Composable BoxScope.() -> Unit) {
    Box(Modifier.fillMaxSize().background(Salama.Bg)) {
        if (image != null) {
            AsyncImage(
                model = image,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxWidth(0.8f).fillMaxHeight().align(Alignment.TopEnd),
            )
        }
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to Salama.Bg, 0.35f to Salama.Bg.copy(alpha = 0.92f), 0.7f to Salama.Bg.copy(alpha = 0.35f), 1f to Color.Transparent)))
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.45f to Color.Transparent, 1f to Salama.Bg)))
        content()
    }
}

// ======================================================================== Movie

@Composable
fun MovieDetailScreen(movieId: Int) {
    val app = SalamaApp.instance
    var attempt by remember { mutableIntStateOf(0) }
    val result by produceState<Result<MovieInfo>?>(null, movieId, attempt) {
        value = null
        value = runCatching { app.repo.movieInfo(movieId) }
    }
    val r = result
    when {
        r == null -> LoadingOrError(loading = true, error = null, onRetry = {}, loadingText = "Loading…")
        r.isFailure -> LoadingOrError(loading = false, error = r.exceptionOrNull()?.message ?: "Unknown error", onRetry = { attempt++ })
        else -> MovieDetail(r.getOrThrow())
    }
}

@Composable
private fun MovieDetail(info: MovieInfo) {
    val app = SalamaApp.instance
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val progressList by app.prefs.progress.collectAsStateWithLifecycle(initialValue = emptyList())
    val favs by app.prefs.favorites.collectAsStateWithLifecycle(initialValue = emptyList())
    val m = info.movie
    val progress = progressList.firstOrNull { it.key == "movie:${m.streamId}" }
    val isFav = favs.any { it.type == "movie" && it.id == m.streamId }
    val imdb by produceState<ImdbRating?>(null, m.streamId) {
        value = app.ratings.lookup("movie", m.name, info.year, info.imdbId)
    }
    val playFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(60); runCatching { playFocus.requestFocus() } }

    Backdrop(info.backdrop ?: info.poster) {
        Row(Modifier.fillMaxSize().padding(start = 56.dp, top = 56.dp, end = 56.dp), horizontalArrangement = Arrangement.spacedBy(36.dp)) {
            Column(Modifier.width(520.dp)) {
                Text(m.name, style = MaterialTheme.typography.displaySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(10.dp))
                MetaLine(listOf(info.year, formatDuration(info.durationSecs), info.genre), info.rating, imdb = imdb)
                Spacer(Modifier.height(22.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (progress != null) {
                        TvButton(
                            "Resume ${formatClock(progress.positionMs)}",
                            onClick = { Playback.playMovie(context, info, progress.positionMs) },
                            icon = Icons.Rounded.PlayArrow, primary = true, focusRequester = playFocus,
                        )
                        TvButton("Start over", onClick = { Playback.playMovie(context, info, 0) }, icon = Icons.Rounded.Replay)
                    } else {
                        TvButton("Play", onClick = { Playback.playMovie(context, info, 0) }, icon = Icons.Rounded.PlayArrow, primary = true, focusRequester = playFocus)
                    }
                    TvButton("Trailer", onClick = { Trailers.open(context, info.trailer, m.name, info.year) }, icon = Icons.Rounded.Movie)
                    TvButton(
                        if (isFav) "In My List" else "My List",
                        onClick = { scope.launch { toggle(context, Favorite("movie", m.streamId, m.name, info.poster)) } },
                        icon = if (isFav) Icons.Rounded.Check else Icons.Rounded.Add,
                    )
                }
                if (progress != null) {
                    Spacer(Modifier.height(12.dp))
                    com.salama.tv.ui.components.ProgressBar(progress.fraction, Modifier.width(240.dp).clip(RoundedCornerShape(2.dp)), height = 3.dp)
                }
                Spacer(Modifier.height(22.dp))
                info.plot?.let { Text(it, style = MaterialTheme.typography.bodyMedium, maxLines = 6, overflow = TextOverflow.Ellipsis) }
                Spacer(Modifier.height(14.dp))
                info.cast?.let { Credit("Starring", it) }
                info.director?.let { Credit("Director", it) }
                Credit("Trailer", Trailers.link(info.trailer, m.name, info.year).removePrefix("https://www."))
            }
        }
    }
}

// ======================================================================== Series

@Composable
fun SeriesDetailScreen(seriesId: Int) {
    val app = SalamaApp.instance
    var attempt by remember { mutableIntStateOf(0) }
    val result by produceState<Result<SeriesInfo>?>(null, seriesId, attempt) {
        value = null
        value = runCatching { app.repo.seriesInfo(seriesId) }
    }
    val r = result
    when {
        r == null -> LoadingOrError(loading = true, error = null, onRetry = {}, loadingText = "Loading…")
        r.isFailure -> LoadingOrError(loading = false, error = r.exceptionOrNull()?.message ?: "Unknown error", onRetry = { attempt++ })
        else -> SeriesDetail(r.getOrThrow())
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalComposeUiApi::class)
@Composable
private fun SeriesDetail(info: SeriesInfo) {
    val app = SalamaApp.instance
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val progressList by app.prefs.progress.collectAsStateWithLifecycle(initialValue = emptyList())
    val favs by app.prefs.favorites.collectAsStateWithLifecycle(initialValue = emptyList())
    val isFav = favs.any { it.type == "series" && it.id == info.seriesId }
    val imdb by produceState<ImdbRating?>(null, info.seriesId) {
        value = app.ratings.lookup("series", info.name, info.year, info.imdbId)
    }
    val progressById = remember(progressList) { progressList.associateBy { it.id } }
    val lastWatched = progressList.filter { it.seriesId == info.seriesId }.maxByOrNull { it.updatedAt }
    val allEpisodes = remember(info) { info.episodes.values.flatten() }
    val resumeEpisode = lastWatched?.let { lw -> allEpisodes.firstOrNull { it.id == lw.id } }
    val firstEpisode = info.seasons.firstOrNull()?.let { info.episodes[it]?.firstOrNull() }

    var season by rememberSaveable { mutableIntStateOf(resumeEpisode?.season ?: info.seasons.firstOrNull() ?: 1) }
    val playFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(60); runCatching { playFocus.requestFocus() } }

    Backdrop(info.backdrop ?: info.cover) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(top = 44.dp, bottom = 40.dp)
        ) {
            Column(Modifier.padding(start = 56.dp).width(560.dp)) {
                Text(info.name, style = MaterialTheme.typography.displaySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(10.dp))
                val seasonCount = info.seasons.size
                MetaLine(listOf(info.year, if (seasonCount > 0) "$seasonCount Season${if (seasonCount > 1) "s" else ""}" else null, info.genre), info.rating, imdb = imdb)
                Spacer(Modifier.height(12.dp))
                info.plot?.let { Text(it, style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis) }
                Spacer(Modifier.height(18.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    val target = resumeEpisode ?: firstEpisode
                    if (target != null) {
                        val label = if (resumeEpisode != null && lastWatched != null) "Resume S${target.season}:E${target.episodeNum}" else "Play S${target.season}:E${target.episodeNum}"
                        TvButton(
                            label,
                            onClick = { Playback.playEpisode(context, info, target, if (resumeEpisode != null) lastWatched?.positionMs ?: 0 else 0) },
                            icon = Icons.Rounded.PlayArrow, primary = true, focusRequester = playFocus,
                        )
                    }
                    TvButton("Trailer", onClick = { Trailers.open(context, info.trailer, info.name, info.year) }, icon = Icons.Rounded.Movie)
                    TvButton(
                        if (isFav) "In My List" else "My List",
                        onClick = { scope.launch { toggle(context, Favorite("series", info.seriesId, info.name, info.cover)) } },
                        icon = if (isFav) Icons.Rounded.Check else Icons.Rounded.Add,
                        focusRequester = if (target == null) playFocus else null,
                    )
                }
            }

            if (info.seasons.isEmpty()) {
                Spacer(Modifier.height(24.dp))
                Text("No episodes available yet", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = 56.dp))
                return@Column
            }

            Spacer(Modifier.height(22.dp))
            // Season picker
            LazyRow(
                modifier = Modifier.fillMaxWidth().focusRestorer(),
                contentPadding = PaddingValues(horizontal = 56.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(info.seasons, key = { it }) { s ->
                    TvListItem(
                        text = "Season $s",
                        selected = s == season,
                        onClick = { season = s },
                        onFocused = { season = s },
                        modifier = Modifier.width(124.dp),
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
            val episodes = info.episodes[season].orEmpty()
            val px = with(LocalDensity.current) { 56.dp.toPx() }
            androidx.compose.runtime.CompositionLocalProvider(LocalBringIntoViewSpec provides com.salama.tv.ui.browse.NoAutoScroll) {
                androidx.compose.runtime.key(season) {
                    val episodeState = rememberLazyListState()
                    LazyRow(
                        state = episodeState,
                        modifier = Modifier.fillMaxWidth().focusRestorer(),
                        contentPadding = PaddingValues(horizontal = 56.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        itemsIndexed(episodes, key = { _, it -> it.id }) { idx, e ->
                            val p = progressById[e.id]
                            Column(Modifier.width(240.dp)) {
                                LandscapeCard(
                                    tile = Tile(
                                        key = e.id, kind = TileKind.RESUME, id = 0,
                                        title = "${e.episodeNum}. ${e.title}",
                                        image = e.image ?: info.backdrop ?: info.cover,
                                        subtitle = formatDuration(e.durationSecs),
                                        progress = p?.fraction,
                                    ),
                                    onClick = { Playback.playEpisode(context, info, e, p?.positionMs ?: 0) },
                                    onFocused = { scope.jumpTo(episodeState, idx) },
                                    width = 240.dp,
                                    isLogo = false,
                                )
                                e.plot?.let {
                                    Spacer(Modifier.height(8.dp))
                                    Text(it, style = MaterialTheme.typography.bodySmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// ======================================================================== shared

@Composable
private fun Credit(label: String, value: String) {
    Row(Modifier.padding(bottom = 4.dp)) {
        Text("$label: ", style = MaterialTheme.typography.bodySmall, color = Salama.TextLow)
        Text(value, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

private suspend fun toggle(context: android.content.Context, f: Favorite) {
    val added = SalamaApp.instance.prefs.toggleFavorite(f)
    Toast.makeText(context, if (added) "Added to My List" else "Removed from My List", Toast.LENGTH_SHORT).show()
}

private fun formatClock(ms: Long): String {
    val total = ms / 1000
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}
