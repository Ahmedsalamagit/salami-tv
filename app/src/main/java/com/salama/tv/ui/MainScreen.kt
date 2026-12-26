package com.salama.tv.ui

import android.app.Activity
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.salama.tv.SalamaApp
import com.salama.tv.data.LiveChannel
import com.salama.tv.data.LiveFilter
import com.salama.tv.data.WatchProgress
import com.salama.tv.player.Playback
import com.salama.tv.ui.components.Tile
import com.salama.tv.ui.components.TileKind
import com.salama.tv.ui.live.LiveScreen
import com.salama.tv.ui.screens.HomeScreen
import com.salama.tv.ui.screens.MoviesScreen
import com.salama.tv.ui.screens.SearchScreen
import com.salama.tv.ui.screens.SettingsScreen
import com.salama.tv.ui.screens.ShowsScreen
import com.salama.tv.ui.theme.Salama
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

class MainNav(
    val openMovie: (Int) -> Unit,
    val openSeries: (Int) -> Unit,
    val openFullList: () -> Unit,
    val addAccount: () -> Unit,
    val logout: () -> Unit,
)

/** Debug builds only: lets the screenshot job open a given screen directly. */
object DebugStart {
    var tab: String? = null
    var query: String? = null
}

/** Hands the row to the full-list screen (rows can be huge, so they aren't put in the route). */
object FullList {
    var row: com.salama.tv.ui.components.TileRow? = null
}

enum class Tab(val label: String, val icon: ImageVector) {
    SEARCH("Search", Icons.Rounded.Search),
    HOME("Home", Icons.Rounded.Home),
    LIVE("Live TV", Icons.Rounded.LiveTv),
    MOVIES("Movies", Icons.Rounded.Movie),
    SHOWS("Shows", Icons.Rounded.Tv),
    SETTINGS("Settings", Icons.Rounded.Settings),
}

/** Shared tile actions: OK opens/plays, long-press (or Menu) toggles My List. */
class TileActions(
    private val context: android.content.Context,
    private val scope: CoroutineScope,
    private val nav: MainNav,
) {
    fun open(t: Tile) {
        when (t.kind) {
            TileKind.MOVIE -> nav.openMovie(t.id)
            TileKind.SERIES -> nav.openSeries(t.id)
            TileKind.LIVE -> (t.ref as? LiveChannel)?.let { Playback.playLive(context, it, LiveFilter.ALL) }
            TileKind.RESUME -> (t.ref as? WatchProgress)?.let { p -> scope.launch { Playback.resume(context, p) } }
        }
    }

    fun viewAll(row: com.salama.tv.ui.components.TileRow) {
        FullList.row = row
        nav.openFullList()
    }

    fun toggleFavorite(t: Tile) {
        if (t.kind == TileKind.RESUME) {
            val p = t.ref as? WatchProgress ?: return
            scope.launch {
                SalamaApp.instance.prefs.removeProgress(p.key)
                Toast.makeText(context, "Removed from Continue Watching", Toast.LENGTH_SHORT).show()
            }
            return
        }
        val fav = t.toFavorite() ?: return
        scope.launch {
            val added = SalamaApp.instance.prefs.toggleFavorite(fav)
            val where = if (fav.type == "live") "Favorite Channels" else "My List"
            Toast.makeText(context, if (added) "Added to $where" else "Removed from $where", Toast.LENGTH_SHORT).show()
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun MainScreen(catalog: CatalogViewModel, nav: MainNav) {
    var tab by rememberSaveable {
        mutableStateOf(DebugStart.tab?.let { t -> Tab.entries.firstOrNull { it.name.equals(t, true) } } ?: Tab.HOME)
    }
    val holder = rememberSaveableStateHolder()
    var railFocused by remember { mutableStateOf(false) }
    val requesters = remember { Tab.entries.associateWith { FocusRequester() } }
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val actions = remember(nav) { TileActions(context, scope, nav) }

    // Back: content → menu → Home → exit
    var lastBack by remember { mutableStateOf(0L) }
    BackHandler {
        when {
            !railFocused -> runCatching { requesters.getValue(tab).requestFocus() }
            tab != Tab.HOME -> tab = Tab.HOME
            System.currentTimeMillis() - lastBack < 2_000 -> (context as? Activity)?.finish()
            else -> {
                lastBack = System.currentTimeMillis()
                Toast.makeText(context, "Press Back again to exit", Toast.LENGTH_SHORT).show()
            }
        }
    }

    Box(Modifier.fillMaxSize().background(Salama.Bg)) {
        Box(Modifier.fillMaxSize().padding(start = Salama.RailCollapsed)) {
            holder.SaveableStateProvider(tab.name) {
                when (tab) {
                    Tab.SEARCH -> SearchScreen(catalog, actions)
                    Tab.HOME -> HomeScreen(catalog, actions)
                    Tab.LIVE -> LiveScreen(catalog)
                    Tab.MOVIES -> MoviesScreen(catalog, actions)
                    Tab.SHOWS -> ShowsScreen(catalog, actions)
                    Tab.SETTINGS -> SettingsScreen(catalog, nav)
                }
            }
        }
        SideRail(
            selected = tab,
            requesters = requesters,
            onFocusChanged = { railFocused = it },
            onSelect = {
                if (it == tab) focusManager.moveFocus(FocusDirection.Right) else tab = it
            },
        )
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun SideRail(
    selected: Tab,
    requesters: Map<Tab, FocusRequester>,
    onFocusChanged: (Boolean) -> Unit,
    onSelect: (Tab) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val width by animateDpAsState(if (expanded) 270.dp else Salama.RailCollapsed, label = "railWidth")
    Box(
        Modifier
            .fillMaxHeight()
            .width(width)
            .background(
                if (expanded) Brush.horizontalGradient(0f to Salama.Bg, 0.7f to Salama.Bg.copy(alpha = 0.96f), 1f to Color.Transparent)
                else Brush.horizontalGradient(listOf(Salama.Bg, Salama.Bg))
            )
    ) {
        Column(
            Modifier
                .fillMaxHeight()
                .width(if (expanded) 210.dp else Salama.RailCollapsed)
                .padding(horizontal = 8.dp, vertical = 22.dp)
                .onFocusChanged {
                    expanded = it.hasFocus
                    onFocusChanged(it.hasFocus)
                }
                .focusProperties { enter = { requesters.getValue(selected) } }
                .focusGroup(),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(Modifier.fillMaxWidth().height(40.dp), contentAlignment = Alignment.CenterStart) {
                Box(
                    Modifier
                        .padding(start = 8.dp)
                        .size(30.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Salama.AccentBrush),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("S", color = Color.White, fontWeight = FontWeight.Black, fontSize = 17.sp)
                }
                if (expanded) {
                    Text(
                        "SALAMA TV",
                        color = Salama.TextHi,
                        fontWeight = FontWeight.Black,
                        fontSize = 18.sp,
                        modifier = Modifier.padding(start = 50.dp),
                    )
                }
            }
            Spacer(Modifier.height(18.dp))
            Tab.entries.forEach { t ->
                RailItem(
                    tab = t,
                    selected = t == selected,
                    expanded = expanded,
                    requester = requesters.getValue(t),
                    onClick = { onSelect(t) },
                )
            }
        }
    }
}

@Composable
private fun RailItem(tab: Tab, selected: Boolean, expanded: Boolean, requester: FocusRequester, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    val fg = when {
        focused -> Color.Black
        selected -> Salama.TextHi
        else -> Salama.TextLow
    }
    Row(
        Modifier
            .fillMaxWidth()
            .height(44.dp)
            .focusRequester(requester)
            .onFocusChanged { focused = it.isFocused }
            .clip(RoundedCornerShape(22.dp))
            .background(if (focused) Color.White else Color.Transparent)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            Icon(tab.icon, contentDescription = tab.label, tint = fg, modifier = Modifier.size(22.dp))
            if (selected && !focused) {
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .offset(y = 8.dp)
                        .size(4.dp)
                        .clip(CircleShape)
                        .background(Salama.Accent)
                )
            }
        }
        if (expanded) {
            Spacer(Modifier.width(16.dp))
            Text(tab.label, color = fg, fontSize = 15.sp, fontWeight = if (selected || focused) FontWeight.SemiBold else FontWeight.Normal)
        }
    }
}
