package com.salama.tv.ui.screens

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.LiveTv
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.salama.tv.SalamaApp
import com.salama.tv.data.Account
import com.salama.tv.data.AccountInfo
import com.salama.tv.data.Prefs
import com.salama.tv.ui.CatalogViewModel
import com.salama.tv.ui.MainNav
import com.salama.tv.ui.components.TvButton
import com.salama.tv.ui.components.TvListItem
import com.salama.tv.ui.components.TvTextField
import com.salama.tv.ui.theme.Salama
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

@Composable
fun SettingsScreen(catalog: CatalogViewModel, nav: MainNav) {
    val app = SalamaApp.instance
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val liveFormat by app.prefs.liveFormat.collectAsStateWithLifecycle(initialValue = "ts")
    val savedUa by app.prefs.userAgent.collectAsStateWithLifecycle(initialValue = Prefs.DEFAULT_USER_AGENT)
    var ua by remember { mutableStateOf("") }
    LaunchedEffect(savedUa) { ua = savedUa }
    val savedOmdb by app.prefs.omdbKey.collectAsStateWithLifecycle(initialValue = "")
    var omdb by remember { mutableStateOf("") }
    LaunchedEffect(savedOmdb) { omdb = savedOmdb }
    var refreshKey by remember { mutableIntStateOf(0) }
    val account by app.prefs.account.collectAsStateWithLifecycle(initialValue = app.repo.account)
    val accounts by app.prefs.accounts.collectAsStateWithLifecycle(initialValue = emptyList())

    val info by produceState<Result<AccountInfo>?>(null, refreshKey, account) {
        value = null
        value = runCatching { app.repo.accountInfo() }
    }

    fun toast(msg: String) = Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()

    fun switchTo(a: Account) {
        scope.launch {
            app.prefs.setAccount(a)
            app.repo.setAccount(a)
            catalog.reset()
            catalog.load()
            refreshKey++
            toast("Switched to ${Prefs.accountLabel(a)}")
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = Salama.ContentStart, top = 30.dp, bottom = 60.dp)
    ) {
        Text("Settings", style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(18.dp))

        // ---- account card
        Column(
            Modifier
                .width(560.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Salama.Surface)
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text("Account", style = MaterialTheme.typography.titleMedium)
            InfoLine("Server", account?.server ?: "—")
            InfoLine("Username", account?.username ?: "—")
            val i = info
            when {
                i == null -> InfoLine("Status", "Checking…")
                i.isFailure -> InfoLine("Status", "Couldn't reach server (${i.exceptionOrNull()?.message})")
                else -> {
                    val a = i.getOrThrow()
                    InfoLine("Status", (a.status ?: "Unknown") + if (a.isTrial) " (trial)" else "")
                    InfoLine("Expires", a.expiresAtMs?.let { DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(it)) } ?: "Never / unknown")
                    InfoLine("Connections", "${a.activeConnections ?: 0} in use of ${a.maxConnections ?: "?"}")
                }
            }
        }

        Spacer(Modifier.height(22.dp))
        Column(Modifier.width(560.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            TvListItem(
                text = "Live stream format",
                trailing = if (liveFormat == "m3u8") "HLS (.m3u8)" else "MPEG-TS (.ts)",
                icon = Icons.Rounded.LiveTv,
                onClick = {
                    scope.launch {
                        val next = if (liveFormat == "m3u8") "ts" else "m3u8"
                        app.prefs.setLiveFormat(next)
                        toast("Live TV will use ${if (next == "ts") "MPEG-TS" else "HLS"}")
                    }
                },
            )
            Text(
                "MPEG-TS works best with most providers. Switch to HLS if channels stutter or won't start.",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(start = 14.dp, bottom = 10.dp),
            )
            TvListItem(
                text = "Refresh channels & library",
                icon = Icons.Rounded.Refresh,
                onClick = {
                    catalog.load(force = true)
                    refreshKey++
                    toast("Refreshing from your provider…")
                },
            )
            TvListItem(
                text = "Clear watch history",
                icon = Icons.Rounded.DeleteSweep,
                onClick = { scope.launch { app.prefs.clearHistory(); toast("History cleared") } },
            )
        }

        Spacer(Modifier.height(26.dp))
        Text("Accounts", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(6.dp))
        Text(
            "Each account keeps its own favorites, history and Continue Watching. Pick one to switch.",
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.width(560.dp),
        )
        Spacer(Modifier.height(8.dp))
        Column(Modifier.width(560.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            val activeId = account?.let { Prefs.accountId(it) }
            accounts.forEach { a ->
                val isActive = Prefs.accountId(a) == activeId
                TvListItem(
                    text = Prefs.accountLabel(a),
                    selected = isActive,
                    trailing = if (isActive) "Active" else "Switch",
                    icon = Icons.Rounded.Person,
                    onClick = { if (!isActive) switchTo(a) },
                )
            }
            TvListItem(
                text = "Add another account",
                icon = Icons.Rounded.Add,
                onClick = { nav.addAccount() },
            )
            TvListItem(
                text = if (accounts.size > 1) "Remove this account" else "Sign out",
                icon = Icons.Rounded.PowerSettingsNew,
                onClick = {
                    val current = account ?: return@TvListItem
                    scope.launch {
                        val next = app.prefs.removeAccount(current)
                        if (next != null) {
                            app.repo.setAccount(next)
                            catalog.reset()
                            catalog.load()
                            refreshKey++
                            toast("Switched to ${Prefs.accountLabel(next)}")
                        } else {
                            app.repo.clearDiskCache()
                            app.repo.setAccount(null)
                            catalog.reset()
                            nav.logout()
                        }
                    }
                },
            )
        }

        Spacer(Modifier.height(26.dp))
        Text("IMDb ratings", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(6.dp))
        Text(
            if (savedOmdb.isBlank()) "Add a free OMDb key to show IMDb and Rotten Tomatoes scores. Get one at omdbapi.com → API Key → FREE, then confirm the email they send. Until then, your provider's rating is shown."
            else "IMDb ratings are on. Results are cached, so the free 1,000 lookups a day go a long way.",
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.width(560.dp),
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TvTextField(value = omdb, onValueChange = { omdb = it }, placeholder = "OMDb API key (8 characters)", modifier = Modifier.width(420.dp))
            TvButton("Save", onClick = {
                scope.launch {
                    app.prefs.setOmdbKey(omdb)
                    app.ratings.keyChanged()
                    toast(if (omdb.isBlank()) "IMDb ratings off" else "IMDb ratings on")
                }
            })
        }

        Spacer(Modifier.height(26.dp))
        Text("Advanced", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(6.dp))
        Text(
            "User-Agent sent to your provider. Some providers only allow certain players — if streams get refused, try the one your provider recommends.",
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.width(560.dp),
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TvTextField(value = ua, onValueChange = { ua = it }, placeholder = Prefs.DEFAULT_USER_AGENT, modifier = Modifier.width(420.dp))
            TvButton("Save", onClick = { scope.launch { app.prefs.setUserAgent(ua); toast("Saved") } })
            TvButton("Reset", onClick = { scope.launch { app.prefs.setUserAgent(""); toast("Reset to default") } })
        }
    }
}

@Composable
private fun InfoLine(label: String, value: String) {
    Row {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = Salama.TextLow, modifier = Modifier.width(120.dp))
        Text(value, style = MaterialTheme.typography.bodyMedium, color = Salama.TextHi)
    }
}
