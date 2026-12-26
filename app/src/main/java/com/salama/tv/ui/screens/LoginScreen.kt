package com.salama.tv.ui.screens

import androidx.compose.foundation.Image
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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.salama.tv.SalamaApp
import com.salama.tv.data.Account
import com.salama.tv.data.PhoneLoginServer
import com.salama.tv.data.XtreamRepository
import com.salama.tv.ui.components.TvButton
import com.salama.tv.ui.components.TvTextField
import com.salama.tv.ui.theme.Salama
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * First-run sign-in. Left: scan a QR code with your phone and type the details there.
 * Right: type them on the TV instead.
 */
@Composable
fun LoginScreen(onSignedIn: () -> Unit) {
    val app = SalamaApp.instance
    val scope = rememberCoroutineScope()
    val signedIn by rememberUpdatedState(onSignedIn)

    var server by rememberSaveable { mutableStateOf("") }
    var user by rememberSaveable { mutableStateOf("") }
    var pass by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var phoneStatus by remember { mutableStateOf<String?>(null) }

    /** Checks the details with the provider and saves them. Returns an error message or null. */
    suspend fun attempt(rawServer: String, rawUser: String, rawPass: String): String? {
        var s = rawServer.trim()
        var u = rawUser.trim()
        var p = rawPass.trim()
        XtreamRepository.parseM3uLink(s)?.let {
            s = it.server
            if (u.isEmpty()) u = it.username
            if (p.isEmpty()) p = it.password
        }
        if (s.isEmpty() || u.isEmpty() || p.isEmpty()) return "Fill in all three fields"
        val acc = Account(XtreamRepository.normalizeServer(s), u, p)
        return try {
            val (working, _) = app.repo.loginResolving(acc)
            app.repo.setAccount(working)
            app.prefs.setAccount(working)
            null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e.message ?: "Couldn't connect to that server"
        }
    }

    // ---- phone (QR) sign-in
    val phoneServer = remember {
        PhoneLoginServer(
            onSubmit = { s, u, p, omdbKey ->
                withContext(Dispatchers.Main) { phoneStatus = "Checking the details from your phone…" }
                if (omdbKey.isNotBlank()) {
                    app.prefs.setOmdbKey(omdbKey)
                    app.ratings.keyChanged()
                }
                val err = attempt(s, u, p)
                withContext(Dispatchers.Main) { phoneStatus = err?.let { "Phone sign-in failed: $it" } }
                err
            },
            onSuccess = { scope.launch(Dispatchers.Main) { signedIn() } },
        )
    }
    var qr by remember { mutableStateOf<ImageBitmap?>(null) }
    var qrUrl by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        val result = withContext(Dispatchers.IO) {
            val ip = PhoneLoginServer.lanIp()
            if (ip != null && phoneServer.start()) {
                val url = phoneServer.url(ip)
                url to runCatching { PhoneLoginServer.qrCode(url) }.getOrNull()
            } else {
                null
            }
        }
        if (result != null) {
            qrUrl = result.first
            qr = result.second
        }
    }
    DisposableEffect(Unit) {
        onDispose { phoneServer.stop() }
    }

    // ---- typed sign-in
    val serverFocus = remember { FocusRequester() }
    val userFocus = remember { FocusRequester() }
    val passFocus = remember { FocusRequester() }
    val buttonFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(80); runCatching { serverFocus.requestFocus() } }

    fun submitTyped() {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            val err = attempt(server, user, pass)
            busy = false
            if (err == null) signedIn() else error = err
        }
    }

    Row(Modifier.fillMaxSize()) {
        // ---- left: brand + QR
        Column(
            Modifier
                .weight(1f)
                .fillMaxHeight()
                .background(Brush.linearGradient(listOf(Color(0xFF1E1036), Salama.Bg, Color(0xFF2A0F2E))))
                .padding(horizontal = 48.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(Salama.AccentBrush),
                    contentAlignment = Alignment.Center,
                ) { Text("S", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Black) }
                Spacer(Modifier.width(14.dp))
                Text("SALAMA TV", color = Salama.TextHi, fontSize = 30.sp, fontWeight = FontWeight.Black)
            }
            Spacer(Modifier.height(26.dp))
            val code = qr
            if (code != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(196.dp).clip(RoundedCornerShape(14.dp)).background(Color.White).padding(10.dp)
                    ) {
                        Image(
                            bitmap = code,
                            contentDescription = "Sign-in QR code",
                            filterQuality = FilterQuality.None,
                            modifier = Modifier.size(176.dp),
                        )
                    }
                    Spacer(Modifier.width(22.dp))
                    Column(Modifier.width(220.dp)) {
                        Text("Sign in with your phone", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "1. Open your iPhone camera and point it at the code\n2. Tap the link and enter your details\n3. Tap Sign in on TV",
                            style = MaterialTheme.typography.bodySmall,
                            lineHeight = 19.sp,
                        )
                        Spacer(Modifier.height(10.dp))
                        Text("Phone and TV must be on the same Wi-Fi.", style = MaterialTheme.typography.bodySmall, color = Salama.TextLow)
                    }
                }
                qrUrl?.let {
                    Spacer(Modifier.height(12.dp))
                    Text("Or open $it", style = MaterialTheme.typography.bodySmall, color = Salama.TextLow)
                }
                phoneStatus?.let {
                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (it.startsWith("Checking")) {
                            CircularProgressIndicator(color = Salama.AccentHi, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(10.dp))
                        }
                        Text(it, color = if (it.startsWith("Checking")) Salama.TextHi else Salama.Live, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            } else {
                Text(
                    "Live TV, movies and shows from your own provider.\nNo extra subscriptions.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    "Phone sign-in needs the TV to be on Wi-Fi or Ethernet. You can type your details on the right.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Salama.TextLow,
                )
            }
        }

        // ---- right: type on the TV
        Column(
            Modifier.weight(0.85f).fillMaxHeight().padding(horizontal = 44.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            Text("Or type them here", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(6.dp))
            Text(
                "Your Xtream Codes details from your IPTV provider. A full M3U link also works in the server box.",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.width(380.dp),
            )
            Spacer(Modifier.height(18.dp))
            Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.width(380.dp)) {
                TvTextField(
                    server, { server = it }, "Server  (http://line.example.com:8080)",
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
                TvButton(if (busy) "Signing in…" else "Sign in", onClick = { submitTyped() }, primary = true, focusRequester = buttonFocus)
                error?.let { Text(it, color = Salama.Live, style = MaterialTheme.typography.bodyMedium) }
            }
        }
    }
}
