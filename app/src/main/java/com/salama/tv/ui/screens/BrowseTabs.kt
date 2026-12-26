package com.salama.tv.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.salama.tv.SalamaApp
import com.salama.tv.data.Favorite
import com.salama.tv.data.WatchProgress
import com.salama.tv.ui.CatalogState
import com.salama.tv.ui.CatalogViewModel
import com.salama.tv.ui.TileActions
import com.salama.tv.ui.browse.BrowseScreen
import com.salama.tv.ui.clean
import com.salama.tv.ui.components.LoadingOrError
import com.salama.tv.ui.components.TileRow
import com.salama.tv.ui.toTile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun HomeScreen(catalog: CatalogViewModel, actions: TileActions) {
    val prefs = SalamaApp.instance.prefs
    val state by catalog.state.collectAsStateWithLifecycle()
    val progress by prefs.progress.collectAsStateWithLifecycle(initialValue = emptyList())
    val favs by prefs.favorites.collectAsStateWithLifecycle(initialValue = emptyList())
    val recent by prefs.recentChannels.collectAsStateWithLifecycle(initialValue = emptyList())

    val rows by produceState<List<TileRow>?>(null, state, progress, favs, recent) {
        value = withContext(Dispatchers.Default) { buildHomeRows(state, progress, favs, recent) }
    }
    TabContent(rows, state, catalog, actions)
}

@Composable
fun MoviesScreen(catalog: CatalogViewModel, actions: TileActions) {
    val state by catalog.state.collectAsStateWithLifecycle()
    val favs by SalamaApp.instance.prefs.favorites.collectAsStateWithLifecycle(initialValue = emptyList())
    val rows by produceState<List<TileRow>?>(null, state.movies, state.vodCats, favs) {
        value = withContext(Dispatchers.Default) { buildMovieRows(state, favs) }
    }
    TabContent(rows, state, catalog, actions)
}

@Composable
fun ShowsScreen(catalog: CatalogViewModel, actions: TileActions) {
    val state by catalog.state.collectAsStateWithLifecycle()
    val favs by SalamaApp.instance.prefs.favorites.collectAsStateWithLifecycle(initialValue = emptyList())
    val rows by produceState<List<TileRow>?>(null, state.series, state.seriesCats, favs) {
        value = withContext(Dispatchers.Default) { buildShowRows(state, favs) }
    }
    TabContent(rows, state, catalog, actions)
}

@Composable
private fun TabContent(rows: List<TileRow>?, state: CatalogState, catalog: CatalogViewModel, actions: TileActions) {
    // On the very first load, wait until live, movies and shows are all in. Otherwise focus
    // lands on whichever row arrives first and rows that load later appear above it.
    if (rows.isNullOrEmpty() || (state.loading && !state.loaded)) {
        LoadingOrError(
            loading = rows == null || state.loading || !state.loaded,
            error = state.error,
            onRetry = { catalog.load(force = true) },
        )
    } else {
        BrowseScreen(rows = rows, onClick = actions::open, onLongClick = actions::toggleFavorite, onViewAll = actions::viewAll)
    }
}

// ------------------------------------------------------------------ row builders

private fun buildHomeRows(
    s: CatalogState,
    progress: List<WatchProgress>,
    favs: List<Favorite>,
    recent: List<Int>,
): List<TileRow> {
    val rows = mutableListOf<TileRow>()
    val liveById = s.live.associateBy { it.streamId }
    val movieById = s.movies.associateBy { it.streamId }
    val seriesById = s.series.associateBy { it.seriesId }

    if (progress.isNotEmpty()) rows += TileRow("continue", "Continue Watching", progress.map { it.toTile() }, landscape = true)

    val myList = favs.mapNotNull { f ->
        when (f.type) {
            "movie" -> movieById[f.id]?.toTile()
            "series" -> seriesById[f.id]?.toTile()
            else -> null
        }
    }
    if (myList.isNotEmpty()) rows += TileRow("mylist", "My List", myList)

    val favChannels = favs.filter { it.type == "live" }.mapNotNull { liveById[it.id]?.toTile() }
    if (favChannels.isNotEmpty()) rows += TileRow("favlive", "Favorite Channels", favChannels, landscape = true)

    val recentChannels = recent.mapNotNull { liveById[it]?.toTile() }
    if (recentChannels.isNotEmpty()) rows += TileRow("recentlive", "Recently Watched Channels", recentChannels, landscape = true)

    val newestMovies = s.movies.sortedByDescending { it.added }
    if (newestMovies.isNotEmpty()) rows += TileRow("newmovies", "New Movies", newestMovies.take(40).map { it.toTile() }, more = { newestMovies.map { it.toTile() } })

    val newestShows = s.series.sortedByDescending { it.lastModified }
    if (newestShows.isNotEmpty()) rows += TileRow("newshows", "New Episodes", newestShows.take(40).map { it.toTile() }, more = { newestShows.map { it.toTile() } })

    val topMovies = newestMovies.take(1500).filter { (it.rating ?: 0.0) >= 6.5 }.sortedByDescending { it.rating }.take(40)
    if (topMovies.isNotEmpty()) rows += TileRow(
        "topmovies", "Top Rated Movies", topMovies.map { it.toTile() },
        more = { s.movies.filter { (it.rating ?: 0.0) >= 6.5 }.sortedByDescending { it.rating }.map { it.toTile() } },
    )

    val topShows = newestShows.take(1500).filter { (it.rating ?: 0.0) >= 6.5 }.sortedByDescending { it.rating }.take(40)
    if (topShows.isNotEmpty()) rows += TileRow(
        "topshows", "Top Rated Shows", topShows.map { it.toTile() },
        more = { s.series.filter { (it.rating ?: 0.0) >= 6.5 }.sortedByDescending { it.rating }.map { it.toTile() } },
    )

    // A taste of live TV from the first few categories.
    val liveByCat = s.live.groupBy { it.categoryId }
    s.liveCats.take(3).forEach { c ->
        liveByCat[c.id]?.let { all ->
            rows += TileRow("live_${c.id}", "Live · ${c.name}", all.take(30).map { it.toTile() }, landscape = true, more = { all.map { it.toTile() } })
        }
    }
    return rows.clean()
}

private fun buildMovieRows(s: CatalogState, favs: List<Favorite>): List<TileRow> {
    val rows = mutableListOf<TileRow>()
    val byId = s.movies.associateBy { it.streamId }
    val myList = favs.filter { it.type == "movie" }.mapNotNull { byId[it.id]?.toTile() }
    if (myList.isNotEmpty()) rows += TileRow("mylist", "My List", myList)
    if (s.movies.isNotEmpty()) {
        val sorted = s.movies.sortedByDescending { it.added }
        rows += TileRow("recent", "Recently Added", sorted.take(60).map { it.toTile() }, more = { sorted.map { it.toTile() } })
    }
    val byCat = s.movies.groupBy { it.categoryId }
    s.vodCats.forEach { c ->
        byCat[c.id]?.let { list ->
            rows += TileRow("c_${c.id}", c.name, list.sortedByDescending { it.added }.map { it.toTile() })
        }
    }
    val known = s.vodCats.map { it.id }.toSet()
    val other = s.movies.filter { it.categoryId == null || it.categoryId !in known }
    if (other.isNotEmpty()) rows += TileRow("other", "More Movies", other.map { it.toTile() })
    return rows.clean()
}

private fun buildShowRows(s: CatalogState, favs: List<Favorite>): List<TileRow> {
    val rows = mutableListOf<TileRow>()
    val byId = s.series.associateBy { it.seriesId }
    val myList = favs.filter { it.type == "series" }.mapNotNull { byId[it.id]?.toTile() }
    if (myList.isNotEmpty()) rows += TileRow("mylist", "My List", myList)
    if (s.series.isNotEmpty()) {
        val sorted = s.series.sortedByDescending { it.lastModified }
        rows += TileRow("recent", "Recently Updated", sorted.take(60).map { it.toTile() }, more = { sorted.map { it.toTile() } })
    }
    val byCat = s.series.groupBy { it.categoryId }
    s.seriesCats.forEach { c ->
        byCat[c.id]?.let { list ->
            rows += TileRow("c_${c.id}", c.name, list.sortedByDescending { it.lastModified }.map { it.toTile() })
        }
    }
    val known = s.seriesCats.map { it.id }.toSet()
    val other = s.series.filter { it.categoryId == null || it.categoryId !in known }
    if (other.isNotEmpty()) rows += TileRow("other", "More Shows", other.map { it.toTile() })
    return rows.clean()
}
