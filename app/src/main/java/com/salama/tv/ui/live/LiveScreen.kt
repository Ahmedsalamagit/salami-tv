package com.salama.tv.ui.live

import android.text.format.DateFormat
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.salama.tv.SalamaApp
import com.salama.tv.data.Category
import com.salama.tv.data.EpgEntry
import com.salama.tv.data.LiveChannel
import com.salama.tv.data.LiveFilter
import com.salama.tv.player.Playback
import com.salama.tv.ui.CatalogViewModel
import com.salama.tv.ui.components.LoadingOrError
import com.salama.tv.ui.components.ProgressBar
import com.salama.tv.ui.components.TvListItem
import com.salama.tv.ui.components.tvClickable
import com.salama.tv.ui.theme.Salama
import com.salama.tv.ui.toFavorite
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Date

/**
 * Three-pane guide: categories | channels | what's on now.
 * Moving through categories filters instantly; OK on a channel goes full screen.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun LiveScreen(catalog: CatalogViewModel) {
    val app = SalamaApp.instance
    val state by catalog.state.collectAsStateWithLifecycle()
    val favs by app.prefs.favorites.collectAsStateWithLifecycle(initialValue = emptyList())
    val recent by app.prefs.recentChannels.collectAsStateWithLifecycle(initialValue = emptyList())
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current

    var filter by rememberSaveable { mutableStateOf(LiveFilter.ALL) }
    var lastPlayed by rememberSaveable { mutableStateOf(-1) }
    var focusedChannel by remember { mutableStateOf<LiveChannel?>(null) }

    if (state.live.isEmpty()) {
        LoadingOrError(
            loading = state.loading || !state.loaded,
            error = state.error,
            onRetry = { catalog.load(force = true) },
            emptyText = "No live channels on this account",
        )
        return
    }

    val counts = remember(state.live) { state.live.groupingBy { it.categoryId }.eachCount() }
    val categories = remember(state.liveCats, counts) {
        listOf(
            Category(LiveFilter.FAVORITES, "Favorites"),
            Category(LiveFilter.RECENT, "Recently Watched"),
            Category(LiveFilter.ALL, "All Channels"),
        ) + state.liveCats.filter { (counts[it.id] ?: 0) > 0 }
    }
    val channels = remember(filter, state.live, favs, recent) { LiveFilter.apply(filter, state.live, favs, recent) }
    val favIds = remember(favs) { favs.filter { it.type == "live" }.map { it.id }.toSet() }

    // Focus restoration: back from the player → the channel you watched; otherwise → selected category.
    val restorePending = remember { mutableStateOf(true) }

    Row(Modifier.fillMaxSize().padding(top = 26.dp)) {
        // ---- categories
        Column(Modifier.width(230.dp).fillMaxHeight().padding(start = 16.dp)) {
            Text("Live TV", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(start = 12.dp, bottom = 12.dp))
            val catState = rememberLazyListState()
            LazyColumn(
                state = catState,
                modifier = Modifier.fillMaxSize().focusRestorer(),
                contentPadding = PaddingValues(bottom = 60.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                itemsIndexed(categories, key = { _, c -> c.id }) { _, c ->
                    val fr = remember { FocusRequester() }
                    if (c.id == filter) {
                        LaunchedEffect(Unit) {
                            if (restorePending.value && lastPlayed == -1) {
                                restorePending.value = false
                                delay(40)
                                runCatching { fr.requestFocus() }
                            }
                        }
                    }
                    val count = when (c.id) {
                        LiveFilter.ALL -> state.live.size
                        LiveFilter.FAVORITES -> favIds.size
                        LiveFilter.RECENT -> recent.size
                        else -> counts[c.id] ?: 0
                    }
                    TvListItem(
                        text = c.name,
                        selected = c.id == filter,
                        trailing = count.toString(),
                        onClick = { focusManager.moveFocus(FocusDirection.Right) },
                        onFocused = { filter = c.id },
                        focusRequester = fr,
                        icon = if (c.id == LiveFilter.FAVORITES) Icons.Rounded.Star else null,
                    )
                }
            }
        }

        // ---- channels
        Box(Modifier.weight(1f).fillMaxHeight().padding(horizontal = 14.dp)) {
            if (channels.isEmpty()) {
                Text(
                    when (filter) {
                        LiveFilter.FAVORITES -> "Hold OK on any channel to add it to Favorites"
                        LiveFilter.RECENT -> "Channels you watch will show up here"
                        else -> "No channels in this category"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.align(Alignment.Center),
                )
            } else {
                key(filter) {
                    val listState = rememberLazyListState()
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize().focusRestorer(),
                        contentPadding = PaddingValues(top = 44.dp, bottom = 60.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        itemsIndexed(channels, key = { _, ch -> ch.streamId }) { _, ch ->
                            val fr = remember { FocusRequester() }
                            if (ch.streamId == lastPlayed) {
                                LaunchedEffect(Unit) {
                                    if (restorePending.value) {
                                        restorePending.value = false
                                        delay(40)
                                        runCatching { fr.requestFocus() }
                                    }
                                }
                            }
                            ChannelRow(
                                ch = ch,
                                isFavorite = ch.streamId in favIds,
                                focusRequester = fr,
                                onFocused = { focusedChannel = ch },
                                onClick = {
                                    lastPlayed = ch.streamId
                                    Playback.playLive(context, ch, filter)
                                },
                                onLongClick = {
                                    scope.launch {
                                        val added = app.prefs.toggleFavorite(ch.toFavorite())
                                        Toast.makeText(context, if (added) "Added to Favorites" else "Removed from Favorites", Toast.LENGTH_SHORT).show()
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }

        // ---- now playing panel
        NowPanel(focusedChannel, Modifier.width(300.dp).fillMaxHeight().padding(end = 24.dp, top = 44.dp))
    }
}

@Composable
private fun ChannelRow(
    ch: LiveChannel,
    isFavorite: Boolean,
    focusRequester: FocusRequester,
    onFocused: () -> Unit,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(10.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .height(58.dp)
            .focusRequester(focusRequester)
            .onFocusChanged {
                if (it.isFocused != focused) {
                    focused = it.isFocused
                    if (it.isFocused) onFocused()
                }
            }
            .clip(shape)
            .background(if (focused) Color.White else Salama.Surface)
            .tvClickable(interaction, onClick, onLongClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val fg = if (focused) Color.Black else Salama.TextHi
        Text(
            if (ch.num > 0) ch.num.toString() else "",
            color = if (focused) Color.DarkGray else Salama.TextLow,
            fontSize = 13.sp,
            modifier = Modifier.width(44.dp),
        )
        Box(
            Modifier.size(64.dp, 40.dp).clip(RoundedCornerShape(6.dp)).background(if (focused) Color(0xFFEDEDED) else Salama.SurfaceHi),
            contentAlignment = Alignment.Center,
        ) {
            if (ch.icon != null) {
                AsyncImage(model = ch.icon, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(4.dp))
            } else {
                Text(ch.name.take(2).uppercase(), color = Salama.TextMid, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
        }
        Spacer(Modifier.width(14.dp))
        Text(ch.name, color = fg, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (isFavorite) Icon(Icons.Rounded.Star, null, tint = Salama.Gold, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun NowPanel(ch: LiveChannel?, modifier: Modifier) {
    val context = LocalContext.current
    val epg by produceState<List<EpgEntry>?>(null, ch?.streamId) {
        value = null
        if (ch == null) return@produceState
        delay(300)
        value = SalamaApp.instance.repo.shortEpg(ch.streamId)
    }
    val timeFmt = remember { DateFormat.getTimeFormat(context) }
    fun range(e: EpgEntry) = "${timeFmt.format(Date(e.startMs))} – ${timeFmt.format(Date(e.endMs))}"

    Column(modifier) {
        if (ch == null) return@Column
        Box(
            Modifier
                .fillMaxWidth()
                .height(150.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Salama.Surface)
                .border(1.dp, Color.White.copy(alpha = 0.06f), RoundedCornerShape(14.dp)),
            contentAlignment = Alignment.Center,
        ) {
            if (ch.icon != null) {
                AsyncImage(model = ch.icon, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(28.dp))
            } else {
                Text(ch.name, style = MaterialTheme.typography.headlineSmall)
            }
            Row(
                Modifier.align(Alignment.TopStart).padding(10.dp).clip(RoundedCornerShape(4.dp)).background(Salama.Live).padding(horizontal = 6.dp, vertical = 2.dp)
            ) { Text("LIVE", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold) }
        }
        Spacer(Modifier.height(14.dp))
        Text(ch.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(12.dp))

        val list = epg
        val now = list?.firstOrNull { it.startMs <= System.currentTimeMillis() }
        val next = list?.firstOrNull { it.startMs > System.currentTimeMillis() }
        when {
            list == null -> Text("Loading guide…", style = MaterialTheme.typography.bodySmall)
            now == null && next == null -> Text("No guide information", style = MaterialTheme.typography.bodySmall)
            else -> {
                if (now != null) {
                    Text("NOW", color = Salama.AccentHi, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Text(now.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(range(now), style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(6.dp))
                    ProgressBar(now.progress(), Modifier.clip(RoundedCornerShape(2.dp)), height = 3.dp)
                    if (now.description.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text(now.description, style = MaterialTheme.typography.bodySmall, maxLines = 5, overflow = TextOverflow.Ellipsis)
                    }
                    Spacer(Modifier.height(14.dp))
                }
                if (next != null) {
                    Text("NEXT", color = Salama.TextLow, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Text(next.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(range(next), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}
