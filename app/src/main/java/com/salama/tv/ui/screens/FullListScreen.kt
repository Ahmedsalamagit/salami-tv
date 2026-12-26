package com.salama.tv.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.salama.tv.SalamaApp
import com.salama.tv.data.ImdbRating
import com.salama.tv.data.LiveChannel
import com.salama.tv.data.Movie
import com.salama.tv.data.Series
import com.salama.tv.ui.FullList
import com.salama.tv.ui.MainNav
import com.salama.tv.ui.TileActions
import com.salama.tv.ui.components.LandscapeCard
import com.salama.tv.ui.components.LoadingOrError
import com.salama.tv.ui.components.MetaLine
import com.salama.tv.ui.components.PosterCard
import com.salama.tv.ui.components.Tile
import com.salama.tv.ui.components.formatDuration
import com.salama.tv.ui.theme.Salama
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** "View all": every title in a row, as a big grid. */
@Composable
fun FullListScreen(nav: MainNav) {
    val row = remember { FullList.row }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val actions = remember(nav) { TileActions(context, scope, nav) }

    if (row == null) {
        LoadingOrError(loading = false, error = null, onRetry = {}, emptyText = "Nothing to show")
        return
    }

    val tiles by produceState<List<Tile>?>(null, row) {
        value = withContext(Dispatchers.Default) { row.allTiles() }
    }
    var focused by remember { mutableStateOf<Tile?>(null) }
    var lastKey by rememberSaveable { mutableStateOf("") }
    val restorePending = remember { mutableStateOf(true) }

    Column(Modifier.fillMaxSize().background(Salama.Bg)) {
        // ---- header: list name + details of the focused title
        Column(Modifier.padding(start = 48.dp, end = 48.dp, top = 26.dp)) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(row.title, style = MaterialTheme.typography.displaySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                tiles?.let {
                    Spacer(Modifier.width(14.dp))
                    Text("${it.size} titles", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(bottom = 6.dp))
                }
            }
            Spacer(Modifier.height(8.dp))
            FocusedInfo(focused)
        }

        val list = tiles
        if (list == null) {
            LoadingOrError(loading = true, error = null, onRetry = {}, loadingText = "Loading…")
            return@Column
        }
        LazyVerticalGrid(
            state = rememberLazyGridState(),
            columns = GridCells.Fixed(if (row.landscape) 3 else 6),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 48.dp, end = 48.dp, top = 16.dp, bottom = 80.dp),
            horizontalArrangement = Arrangement.spacedBy(20.dp),
            verticalArrangement = Arrangement.spacedBy(22.dp),
        ) {
            itemsIndexed(list, key = { _, t -> t.key }) { i, tile ->
                val fr = remember { FocusRequester() }
                LaunchedEffect(Unit) {
                    val isTarget = if (lastKey.isEmpty()) i == 0 else tile.key == lastKey
                    if (restorePending.value && isTarget) {
                        restorePending.value = false
                        delay(40)
                        runCatching { fr.requestFocus() }
                    }
                }
                val onFocus = {
                    lastKey = tile.key
                    focused = tile
                }
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    if (row.landscape) {
                        LandscapeCard(
                            tile, onClick = { actions.open(tile) }, onFocused = onFocus,
                            onLongClick = { actions.toggleFavorite(tile) }, focusRequester = fr, width = maxWidth,
                        )
                    } else {
                        PosterCard(
                            tile, onClick = { actions.open(tile) }, onFocused = onFocus,
                            onLongClick = { actions.toggleFavorite(tile) }, focusRequester = fr, width = maxWidth,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FocusedInfo(tile: Tile?) {
    val details by produceState<Pair<List<String?>, ImdbRating?>?>(null, tile?.key) {
        value = null
        if (tile == null) return@produceState
        delay(300)
        val app = SalamaApp.instance
        value = runCatching {
            when (val r = tile.ref) {
                is Movie -> {
                    val i = app.repo.movieInfo(r.streamId)
                    listOf(i.year, formatDuration(i.durationSecs), i.genre) to app.ratings.lookup("movie", r.name, i.year, i.imdbId)
                }
                is Series -> {
                    val i = app.repo.seriesInfo(r.seriesId)
                    val seasons = i.seasons.size
                    listOf(i.year ?: r.year, if (seasons > 0) "$seasons Season${if (seasons > 1) "s" else ""}" else null, i.genre) to
                        app.ratings.lookup("series", i.name, i.year ?: r.year, i.imdbId)
                }
                is LiveChannel -> listOf("LIVE", if (r.num > 0) "Channel ${r.num}" else null) to null
                else -> listOf(tile.subtitle) to null
            }
        }.getOrNull()
    }
    Column(Modifier.height(48.dp)) {
        if (tile != null) {
            Text(tile.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(4.dp))
            val d = details
            MetaLine(d?.first ?: listOf(tile.year), tile.rating, imdb = d?.second)
        }
    }
}
