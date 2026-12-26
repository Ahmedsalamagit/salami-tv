package com.salama.tv.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.salama.tv.SalamaApp
import com.salama.tv.data.Category
import com.salama.tv.data.LiveChannel
import com.salama.tv.data.Movie
import com.salama.tv.data.Series
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class CatalogState(
    val loading: Boolean = false,
    val loaded: Boolean = false,
    val error: String? = null,
    val liveCats: List<Category> = emptyList(),
    val live: List<LiveChannel> = emptyList(),
    val vodCats: List<Category> = emptyList(),
    val movies: List<Movie> = emptyList(),
    val seriesCats: List<Category> = emptyList(),
    val series: List<Series> = emptyList(),
)

class CatalogViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = (app as SalamaApp).repo
    private val _state = MutableStateFlow(CatalogState())
    val state: StateFlow<CatalogState> = _state.asStateFlow()
    private var job: Job? = null

    /** Loads live, movies and shows in parallel; one section failing never blocks the others. */
    fun load(force: Boolean = false) {
        job?.cancel()
        job = viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null) }
            val errors = mutableListOf<String>()
            coroutineScope {
                launch {
                    runCatching { repo.liveCategories(force) to repo.liveChannels(force) }
                        .onSuccess { (c, l) -> _state.update { it.copy(liveCats = c, live = l) } }
                        .onFailure { errors += "Live TV: ${it.message}" }
                }
                launch {
                    runCatching { repo.vodCategories(force) to repo.movies(force) }
                        .onSuccess { (c, m) -> _state.update { it.copy(vodCats = c, movies = m) } }
                        .onFailure { errors += "Movies: ${it.message}" }
                }
                launch {
                    runCatching { repo.seriesCategories(force) to repo.series(force) }
                        .onSuccess { (c, s) -> _state.update { it.copy(seriesCats = c, series = s) } }
                        .onFailure { errors += "Shows: ${it.message}" }
                }
            }
            _state.update {
                it.copy(loading = false, loaded = true, error = errors.takeIf { e -> e.isNotEmpty() }?.joinToString("\n"))
            }
        }
    }

    fun reset() {
        job?.cancel()
        _state.value = CatalogState()
    }
}
