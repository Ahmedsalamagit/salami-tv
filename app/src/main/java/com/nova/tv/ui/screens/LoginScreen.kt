package com.nova.tv.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nova.tv.NovaApp
import com.nova.tv.data.Account
import com.nova.tv.data.XtreamRepository
import com.nova.tv.ui.components.TvButton
import com.nova.tv.ui.components.TvTextField
import com.nova.tv.ui.theme.Nova
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun LoginScreen(onSignedIn: () -> Unit) {
    val app = NovaApp.instance
    val scope = rememberCoroutineScope()
    var server by rememberSaveable { mutableStateOf("") }
    var user by rememberSaveable { mutableStateOf("") }
    var pass by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val serverFocus = remember { FocusRequester() }
    val userFocus = remember { FocusRequester() }
    val passFocus = remember { FocusRequester() }
    val buttonFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(80); runCatching { serverFocus.requestFocus() } }

    fun submit() {
        if (busy) return
        // If they pasted a full M3U link, pull everything out of it.
        XtreamRepository.parseM3uLink(server)?.let {
            server = it.server
            user = it.username
            pass = it.password
        }
        if (server.isBlank() || user.isBlank() || pass.isBlank()) {
            error = "Fill in all three fields"
            return
        }
        val acc = Account(XtreamRepository.normalizeServer(server), user.trim(), pass.trim())
        busy = true
        error = null
        scope.launch {
            try {
                app.repo.login(acc)
                app.repo.setAccount(acc)
                app.prefs.setAccount(acc)
                onSignedIn()
            } catch (e: Exception) {
                error = e.message ?: "Couldn't connect"
            } finally {
                busy = false
            }
        }
    }

    Row(Modifier.fillMaxSize()) {
        // Brand panel
        Box(
            Modifier
                .weight(0.9f)
                .fillMaxHeight()
                .background(Brush.linearGradient(listOf(Color(0xFF1E1036), Nova.Bg, Color(0xFF2A0F2E)))),
            contentAlignment = Alignment.CenterStart,
        ) {
            Column(Modifier.padding(start = 64.dp)) {
                Box(
                    Modifier.size(56.dp).clip(RoundedCornerShape(14.dp)).background(Nova.AccentBrush),
                    contentAlignment = Alignment.Center,
                ) { Text("N", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Black) }
                Spacer(Modifier.height(20.dp))
                Text("NOVA", color = Nova.TextHi, fontSize = 44.sp, fontWeight = FontWeight.Black)
                Spacer(Modifier.height(6.dp))
                Text("Live TV, movies and shows from your own provider.\nNo extra subscriptions.", style = MaterialTheme.typography.bodyMedium)
            }
        }

        // Form
        Column(
            Modifier.weight(1f).fillMaxHeight().padding(horizontal = 56.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            Text("Sign in with Xtream Codes", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(6.dp))
            Text(
                "Use the details from your IPTV provider. You can also paste your full M3U link into the server box.",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.width(440.dp),
            )
            Spacer(Modifier.height(22.dp))
            Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.width(440.dp)) {
                TvTextField(
                    server, { server = it }, "Server  (e.g. http://line.example.com:8080)",
                    keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next,
                    onImeAction = { runCatching { userFocus.requestFocus() } }, focusRequester = serverFocus,
                )
                TvTextField(
                    user, { user = it }, "Username",
                    imeAction = ImeAction.Next,
                    onImeAction = { runCatching { passFocus.requestFocus() } }, focusRequester = userFocus,
                )
                TvTextField(
                    pass, { pass = it }, "Password", password = true,
                    keyboardType = KeyboardType.Password, imeAction = ImeAction.Done,
                    onImeAction = { runCatching { buttonFocus.requestFocus() } }, focusRequester = passFocus,
                )
                Spacer(Modifier.height(4.dp))
                TvButton(if (busy) "Signing in…" else "Sign in", onClick = { submit() }, primary = true, focusRequester = buttonFocus)
                error?.let { Text(it, color = Nova.Live, style = MaterialTheme.typography.bodyMedium) }
            }
        }
    }
}
