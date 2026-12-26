package com.salama.tv.ui.browse

import android.os.Build
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.salama.tv.SalamaApp
import com.salama.tv.data.ImdbRating
import com.salama.tv.data.LiveChannel
import com.salama.tv.data.Movie
import com.salama.tv.data.Series
import com.salama.tv.ui.components.LandscapeCard
import com.salama.tv.ui.components.MetaLine
import com.salama.tv.ui.components.PosterCard
import com.salama.tv.ui.components.Tile
import com.salama.tv.ui.components.TileKind
import com.salama.tv.ui.components.TileRow
import com.salama.tv.ui.components.ViewAllCard
import com.salama.tv.ui.components.formatDuration
import com.salama.tv.ui.theme.Salama
import kotlinx.coroutines.delay

private val SpotlightHeight = 250.dp

/**
 * Remembers which card had focus so coming back from a details page or the player
 * lands you exactly where you were.
 */
class FocusMemory(private val saved: MutableState<String>, var pending: Boolean) {
    val key: String get() = saved.value
    fun set(key: String) {
        saved.value = key
    }
}

@Composable
fun rememberFocusMemory(autoFocus: Boolean = true): FocusMemory {
    val saved = rememberSaveable { mutableStateOf("") }
    return remember { FocusMemory(saved, pending = autoFocus) }
}

/**
 * Turns off the built-in animated "scroll the focused card into view". Rows jump
 * instantly instead (see scrollToItem calls below), so holding the D-pad never queues
 * up scroll animations and flipping through stays fast.
 */
@OptIn(ExperimentalFoundationApi::class)
object NoAutoScroll : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float = 0f
}

/** Instantly puts item [index] at the start of the list (after its padding). */
fun CoroutineScope.jumpTo(state: LazyListState, index: Int) {
    if (state.firstVisibleItemIndex != index || state.firstVisibleItemScrollOffset != 0) {
        launch { state.scrollToItem(index) }
    }
}

data class SpotDetail(
    val title: String,
    val image: String?,
    val isBackdrop: Boolean,
    val meta: List<String?>,
    val rating: Double?,
    val plot: String?,
    val imdb: ImdbRating? = null,
)

@Composable
fun BrowseScreen(
    rows: List<TileRow>,
    onClick: (Tile) -> Unit,
    onLongClick: (Tile) -> Unit,
    onViewAll: (TileRow) -> Unit,
    memory: FocusMemory = rememberFocusMemory(),
) {
    var focused by remember { mutableStateOf<Tile?>(null) }
    Box(Modifier.fillMaxSize()) {
        Spotlight(focused)
        Column(Modifier.fillMaxSize()) {
            Spacer(Modifier.height(SpotlightHeight))
            TileRows(
                rows = rows,
                memory = memory,
                onFocused = { focused = it },
                onClick = onClick,
                onLongClick = onLongClick,
                onViewAll = onViewAll,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TileRows(
    rows: List<TileRow>,
    memory: FocusMemory,
    onFocused: (Tile) -> Unit,
    onClick: (Tile) -> Unit,
    onLongClick: (Tile) -> Unit,
    onViewAll: (TileRow) -> Unit,
    modifier: Modifier = Modifier,
) {
    val columnState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    CompositionLocalProvider(LocalBringIntoViewSpec provides NoAutoScroll) {
        LazyColumn(
            state = columnState,
            modifier = modifier,
            contentPadding = PaddingValues(top = 10.dp, bottom = 120.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            itemsIndexed(rows, key = { _, r -> r.key }, contentType = { _, r -> if (r.landscape) 1 else 0 }) { index, row ->
                TileRowView(row, index == 0, memory, onFocused, onClick, onLongClick, onViewAll) {
                    scope.jumpTo(columnState, index)
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalComposeUiApi::class)
@Composable
private fun TileRowView(
    row: TileRow,
    isFirstRow: Boolean,
    memory: FocusMemory,
    onFocused: (Tile) -> Unit,
    onClick: (Tile) -> Unit,
    onLongClick: (Tile) -> Unit,
    onViewAll: (TileRow) -> Unit,
    onRowFocused: () -> Unit,
) {
    val rowState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    Column {
        Text(
            row.title,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(start = Salama.ContentStart, bottom = 6.dp),
        )
        CompositionLocalProvider(LocalBringIntoViewSpec provides NoAutoScroll) {
            LazyRow(
                state = rowState,
                modifier = Modifier.fillMaxWidth().focusRestorer(),
                contentPadding = PaddingValues(horizontal = Salama.ContentStart, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                item(key = "__view_all__") {
                    val memKey = row.key + "/__view_all__"
                    val fr = remember { FocusRequester() }
                    LaunchedEffect(Unit) {
                        if (memory.pending && memory.key == memKey) {
                            memory.pending = false
                            delay(40)
                            runCatching { fr.requestFocus() }
                        }
                    }
                    ViewAllCard(
                        landscape = row.landscape,
                        onClick = { onViewAll(row) },
                        onFocused = {
                            memory.set(memKey)
                            scope.jumpTo(rowState, 0)
                            onRowFocused()
                        },
                        focusRequester = fr,
                    )
                }
                itemsIndexed(row.tiles, key = { _, t -> t.key }) { i, tile ->
                    val memKey = row.key + "/" + tile.key
                    val fr = remember { FocusRequester() }
                    LaunchedEffect(Unit) {
                        val target = memory.key
                        val isTarget = if (target.isEmpty()) isFirstRow && i == 0 else target == memKey
                        if (memory.pending && isTarget) {
                            memory.pending = false
                            delay(40)
                            runCatching { fr.requestFocus() }
                        }
                    }
                    val focus = {
                        memory.set(memKey)
                        onFocused(tile)
                        // index 0 is View all; keep it visible while on the first card
                        scope.jumpTo(rowState, if (i == 0) 0 else i + 1)
                        onRowFocused()
                    }
                    if (row.landscape) {
                        LandscapeCard(tile, onClick = { onClick(tile) }, onFocused = focus, onLongClick = { onLongClick(tile) }, focusRequester = fr)
                    } else {
                        PosterCard(tile, onClick = { onClick(tile) }, onFocused = focus, onLongClick = { onLongClick(tile) }, focusRequester = fr)
                    }
                }
            }
        }
    }
}

/** The big top area: backdrop + title + details of whatever card is focused. */
@Composable
fun Spotlight(tile: Tile?) {
    val detail by produceState<SpotDetail?>(null, tile?.key) {
        if (tile == null) return@produceState
        // Text updates right away; the background image only changes once you pause,
        // so flipping through cards doesn't load and decode a big image on every press.
        val previous = value
        value = basicDetail(tile).copy(image = previous?.image, isBackdrop = previous?.isBackdrop ?: false)
        delay(350)
        value = richDetail(tile) ?: basicDetail(tile)
    }

    Box(Modifier.fillMaxSize()) {
        Crossfade(
            targetState = detail?.image to (detail?.isBackdrop == true),
            animationSpec = tween(250),
            label = "spotBg",
            modifier = Modifier
                .fillMaxWidth(0.78f)
                .fillMaxHeight(0.74f)
                .align(Alignment.TopEnd),
        ) { (img, isBackdrop) ->
            Box(Modifier.fillMaxSize()) {
                if (img != null) {
                    val m = Modifier.fillMaxSize().let {
                        when {
                            isBackdrop -> it
                            Build.VERSION.SDK_INT >= 31 -> it.blur(28.dp).alpha(0.55f)
                            else -> it.alpha(0.3f)
                        }
                    }
                    AsyncImage(model = img, contentDescription = null, contentScale = ContentScale.Crop, modifier = m)
                }
                Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to Salama.Bg, 0.45f to Salama.Bg.copy(alpha = 0.55f), 1f to Color.Transparent)))
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color.Transparent, 0.6f to Salama.Bg.copy(alpha = 0.4f), 1f to Salama.Bg)))
            }
        }

        val d = detail
        if (d != null) {
            Column(
                Modifier
                    .padding(start = Salama.ContentStart, top = 34.dp)
                    .width(460.dp)
            ) {
                Text(d.title, style = MaterialTheme.typography.displaySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(8.dp))
                MetaLine(d.meta, d.rating, imdb = d.imdb)
                if (!d.plot.isNullOrBlank()) {
                    Spacer(Modifier.height(10.dp))
                    Text(d.plot, style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

private fun basicDetail(t: Tile): SpotDetail = when (val r = t.ref) {
    is Movie -> SpotDetail(r.name, r.poster, false, listOf(r.year, "Movie"), r.rating, null)
    is Series -> SpotDetail(r.name, r.cover, false, listOf(r.year, r.genre), r.rating, r.plot)
    is LiveChannel -> SpotDetail(r.name, r.icon, false, listOf("LIVE", if (r.num > 0) "Channel ${r.num}" else null), null, null)
    else -> SpotDetail(t.title, t.image, true, listOf(t.subtitle), null, null)
}

private suspend fun richDetail(t: Tile): SpotDetail? {
    val repo = SalamaApp.instance.repo
    return runCatching {
        when (val r = t.ref) {
            is Movie -> {
                val i = repo.movieInfo(r.streamId)
                val imdb = SalamaApp.instance.ratings.lookup("movie", r.name, i.year, i.imdbId)
                SpotDetail(
                    title = r.name,
                    image = i.backdrop ?: i.poster,
                    isBackdrop = i.backdrop != null,
                    meta = listOf(i.year, formatDuration(i.durationSecs), i.genre),
                    rating = i.rating,
                    plot = i.plot,
                    imdb = imdb,
                )
            }
            is Series -> {
                val i = repo.seriesInfo(r.seriesId)
                val imdb = SalamaApp.instance.ratings.lookup("series", i.name, i.year ?: r.year, i.imdbId)
                val seasons = i.seasons.size
                SpotDetail(
                    title = i.name,
                    image = i.backdrop ?: i.cover,
                    isBackdrop = i.backdrop != null,
                    meta = listOf(i.year ?: r.year, if (seasons > 0) "$seasons Season${if (seasons > 1) "s" else ""}" else null, i.genre),
                    rating = i.rating,
                    plot = i.plot,
                    imdb = imdb,
                )
            }
            is LiveChannel -> {
                val now = repo.shortEpg(r.streamId).firstOrNull { it.startMs <= System.currentTimeMillis() }
                SpotDetail(r.name, r.icon, false, listOf("LIVE", now?.title), null, now?.description)
            }
            else -> null
        }
    }.getOrNull()
}
