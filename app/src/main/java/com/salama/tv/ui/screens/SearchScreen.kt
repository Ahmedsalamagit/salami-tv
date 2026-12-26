package com.salama.tv.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.salama.tv.SalamaApp
import com.salama.tv.data.SearchResults
import com.salama.tv.ui.CatalogViewModel
import com.salama.tv.ui.TileActions
import com.salama.tv.ui.browse.TileRows
import com.salama.tv.ui.browse.rememberFocusMemory
import com.salama.tv.ui.clean
import com.salama.tv.ui.components.TileRow
import com.salama.tv.ui.components.TvButton
import com.salama.tv.ui.components.TvTextField
import kotlinx.coroutines.launch
import com.salama.tv.ui.theme.Salama
import com.salama.tv.ui.toTile
import kotlinx.coroutines.delay

@Composable
fun SearchScreen(catalog: CatalogViewModel, actions: TileActions) {
    val state by catalog.state.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf(com.salama.tv.ui.DebugStart.query ?: "") }
    val prefs = SalamaApp.instance.prefs
    val franco by prefs.francoSearch.collectAsStateWithLifecycle(initialValue = false)
    val scope = rememberCoroutineScope()
    val fieldFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(60); runCatching { fieldFocus.requestFocus() } }

    val results by produceState(SearchResults(), query, state.loaded, franco) {
        if (query.trim().length < 2) {
            value = SearchResults()
            return@produceState
        }
        delay(250)
        value = SalamaApp.instance.repo.search(query, franco)
    }
    val rows = remember(results) {
        listOf(
            TileRow("sl", "Channels", results.live.map { it.toTile() }, landscape = true),
            TileRow("sm", "Movies", results.movies.map { it.toTile() }),
            TileRow("ss", "Shows", results.series.map { it.toTile() }),
        ).clean()
    }
    val memory = rememberFocusMemory(autoFocus = false)

    Column(Modifier.fillMaxSize().padding(top = 30.dp)) {
        Text("Search", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(start = Salama.ContentStart, bottom = 12.dp))
        Row(
            Modifier.padding(start = Salama.ContentStart),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TvTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = if (franco) "Type Arabic names in Franco, e.g. ana esmy ahmed" else "Movies, shows, channels…",
                imeAction = ImeAction.Search,
                focusRequester = fieldFocus,
                modifier = Modifier.width(520.dp),
            )
            TvButton(
                if (franco) "Franco: On" else "Franco: Off",
                onClick = { scope.launch { prefs.setFrancoSearch(!franco) } },
                primary = franco,
            )
        }
        Box(Modifier.fillMaxWidth().weight(1f).padding(top = 12.dp)) {
            when {
                query.trim().length < 2 -> Text(
                    if (franco) "Franco search is on: write Arabic titles in English letters and numbers (3, 7, 2…). " +
                        "Spelling doesn't have to be exact — \"el ekhtiyar\", \"el ekhteyar\" and \"al ikhtiar\" all find الاختيار."
                    else "Press OK to type. Turn on Franco to search Arabic titles with English letters. " +
                        "Tip: the Google TV app on your phone works as a keyboard.",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.align(Alignment.TopStart).padding(start = Salama.ContentStart, top = 8.dp),
                )
                rows.isEmpty() -> Text(
                    "No matches for “${query.trim()}”",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.align(Alignment.TopStart).padding(start = Salama.ContentStart, top = 8.dp),
                )
                else -> TileRows(
                    rows = rows,
                    memory = memory,
                    onFocused = {},
                    onClick = actions::open,
                    onLongClick = actions::toggleFavorite,
                    onViewAll = actions::viewAll,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}
