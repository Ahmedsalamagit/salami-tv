package com.salama.tv.data

import android.graphics.Bitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedInputStream
import java.io.IOException
import java.io.InputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder

/**
 * Tiny web server that runs on the TV while the sign-in screen is open.
 * The TV shows a QR code for http://<tv-ip>:<port>/?k=<token>; your phone opens a form
 * there, and the details are sent straight to the TV over your home Wi-Fi.
 * Nothing goes through the internet or GitHub, and the server stops once you're signed in.
 */
class PhoneLoginServer(
    /** Try the details; return null on success or an error message to show on the phone. */
    private val onSubmit: suspend (server: String, user: String, pass: String, omdbKey: String) -> String?,
    /** Called after the phone has been told it worked. */
    private val onSuccess: () -> Unit,
) {
    val token: String = (1..8).map { "abcdefghjkmnpqrstuvwxyz23456789".random() }.joinToString("")
    var port: Int = 0
        private set

    private var socket: ServerSocket? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun start(): Boolean {
        for (p in listOf(8765, 8766, 8767, 8780, 0)) {
            try {
                socket = ServerSocket(p)
                port = socket!!.localPort
                break
            } catch (e: IOException) {
                // port busy, try the next one
            }
        }
        val s = socket ?: return false
        scope.launch {
            while (isActive) {
                val client = try {
                    s.accept()
                } catch (e: IOException) {
                    break
                }
                launch { handle(client) }
            }
        }
        return true
    }

    fun stop() {
        runCatching { socket?.close() }
        scope.cancel()
    }

    fun url(ip: String) = "http://$ip:$port/?k=$token"

    // ------------------------------------------------------------------ HTTP

    private suspend fun handle(client: Socket) {
        try {
            client.use { sock ->
                sock.soTimeout = 20_000
                val input = BufferedInputStream(sock.getInputStream())
                val requestLine = readLine(input) ?: return
                var contentLength = 0
                while (true) {
                    val h = readLine(input) ?: break
                    if (h.isEmpty()) break
                    if (h.startsWith("Content-Length:", ignoreCase = true)) {
                        contentLength = h.substringAfter(':').trim().toIntOrNull() ?: 0
                    }
                }
                val parts = requestLine.split(" ")
                val method = parts.getOrNull(0).orEmpty()
                val target = parts.getOrNull(1).orEmpty()
                val path = target.substringBefore('?')
                val query = parseForm(target.substringAfter('?', ""))
                val body = if (contentLength in 1..16_384) {
                    val buf = ByteArray(contentLength)
                    var read = 0
                    while (read < contentLength) {
                        val n = input.read(buf, read, contentLength - read)
                        if (n < 0) break
                        read += n
                    }
                    parseForm(String(buf, 0, read, Charsets.UTF_8))
                } else {
                    emptyMap()
                }

                val out = sock.getOutputStream()
                fun send(code: Int, html: String) {
                    val bytes = html.toByteArray(Charsets.UTF_8)
                    val status = when (code) { 200 -> "OK"; 403 -> "Forbidden"; else -> "Not Found" }
                    out.write(
                        ("HTTP/1.1 $code $status\r\nContent-Type: text/html; charset=utf-8\r\n" +
                            "Content-Length: ${bytes.size}\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n")
                            .toByteArray()
                    )
                    out.write(bytes)
                    out.flush()
                }

                when {
                    path == "/" && method == "GET" -> {
                        if (query["k"] != token) send(403, page(expired()))
                        else send(200, page(form(null, "", "")))
                    }
                    path == "/login" && method == "POST" -> {
                        if (body["k"] != token) {
                            send(403, page(expired()))
                        } else {
                            val server = body["server"].orEmpty()
                            val user = body["username"].orEmpty()
                            val pass = body["password"].orEmpty()
                            val error = onSubmit(server, user, pass, body["omdb"].orEmpty())
                            if (error == null) {
                                send(200, page(done()))
                                onSuccess()
                            } else {
                                send(200, page(form(error, server, user)))
                            }
                        }
                    }
                    else -> send(404, page("<h1>Not found</h1>"))
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // a dropped phone connection shouldn't take anything down
        }
    }

    private fun readLine(input: InputStream): String? {
        val sb = StringBuilder()
        while (true) {
            val b = input.read()
            if (b == -1) return if (sb.isEmpty()) null else sb.toString()
            if (b == '\n'.code) return sb.toString().trimEnd('\r')
            sb.append(b.toChar())
            if (sb.length > 8_192) return sb.toString()
        }
    }

    private fun parseForm(s: String): Map<String, String> =
        s.split('&').filter { it.isNotEmpty() }.associate { pair ->
            val k = pair.substringBefore('=')
            val v = pair.substringAfter('=', "")
            dec(k) to dec(v)
        }

    private fun dec(s: String) = try {
        URLDecoder.decode(s, "UTF-8")
    } catch (e: Exception) {
        s
    }

    private fun esc(s: String) = s
        .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
        .replace("\"", "&quot;").replace("'", "&#39;")

    // ------------------------------------------------------------------ pages

    private fun page(content: String) = """
        <!DOCTYPE html><html><head><meta charset="utf-8">
        <meta name="viewport" content="width=device-width, initial-scale=1">
        <title>Salama TV sign-in</title>
        <style>
          *{box-sizing:border-box}
          body{margin:0;font-family:-apple-system,system-ui,sans-serif;background:#0A0A0F;color:#F5F5F7;
               display:flex;justify-content:center;padding:28px 18px}
          .card{width:100%;max-width:420px}
          .logo{width:48px;height:48px;border-radius:12px;background:linear-gradient(135deg,#6D28D9,#8B5CF6,#EC4899);
                display:flex;align-items:center;justify-content:center;font-weight:900;font-size:26px}
          h1{font-size:24px;margin:16px 0 6px}
          p{color:#B8B8C6;line-height:1.45;margin:0 0 18px;font-size:15px}
          label{display:block;font-size:13px;color:#B8B8C6;margin:14px 0 6px}
          input{width:100%;padding:14px;border-radius:10px;border:1px solid #2a2a36;background:#15151D;color:#fff;font-size:17px}
          input:focus{outline:none;border-color:#8B5CF6}
          button{width:100%;margin-top:22px;padding:15px;border:0;border-radius:10px;background:#fff;color:#000;
                 font-size:17px;font-weight:700}
          button:disabled{opacity:.6}
          .err{background:#3b1219;color:#fecaca;padding:12px 14px;border-radius:10px;margin-bottom:6px;font-size:15px}
          .hint{font-size:13px;color:#777788;margin-top:14px}
          .big{font-size:56px;margin:10px 0}
        </style></head><body><div class="card">$content</div></body></html>
    """.trimIndent()

    private fun form(error: String?, server: String, user: String) = """
        <div class="logo">S</div>
        <h1>Sign in to Salama TV</h1>
        <p>Enter the Xtream Codes details from your IPTV provider. They go straight to your TV over your home Wi-Fi.</p>
        ${if (error != null) "<div class=\"err\">${esc(error)}</div>" else ""}
        <form method="POST" action="/login" onsubmit="var b=this.querySelector('button');b.disabled=true;b.textContent='Checking on your TV…';">
          <input type="hidden" name="k" value="$token">
          <label>Server</label>
          <input name="server" value="${esc(server)}" placeholder="http://line.example.com:8080"
                 inputmode="url" autocapitalize="off" autocorrect="off" spellcheck="false" required>
          <label>Username</label>
          <input name="username" value="${esc(user)}" autocapitalize="off" autocorrect="off" spellcheck="false" autocomplete="username">
          <label>Password</label>
          <input name="password" type="password" autocomplete="current-password">
          <label>IMDb ratings key <span style="color:#777788">(optional, free from omdbapi.com)</span></label>
          <input name="omdb" autocapitalize="off" autocorrect="off" spellcheck="false">
          <button type="submit">Sign in on TV</button>
        </form>
        <div class="hint">Tip: you can paste your full M3U link (…/get.php?username=…&amp;password=…) into Server and leave the other two empty.</div>
    """.trimIndent()

    private fun done() = """
        <div class="big">✅</div>
        <h1>You're in</h1>
        <p>Salama TV is loading your channels and library. You can put your phone down.</p>
    """.trimIndent()

    private fun expired() = """
        <div class="logo">S</div>
        <h1>This code has expired</h1>
        <p>Open the sign-in screen on your TV and scan the new QR code.</p>
    """.trimIndent()

    companion object {
        /** The TV's address on your home network, e.g. 192.168.1.42. */
        fun lanIp(): String? = try {
            NetworkInterface.getNetworkInterfaces().toList()
                .filter { it.isUp && !it.isLoopback && !it.isVirtual }
                .sortedBy { if (it.name.startsWith("wlan") || it.name.startsWith("eth")) 0 else 1 }
                .flatMap { it.inetAddresses.toList() }
                .filterIsInstance<Inet4Address>()
                .firstOrNull { it.isSiteLocalAddress }
                ?.hostAddress
        } catch (e: Exception) {
            null
        }

        fun qrCode(text: String, size: Int = 480): ImageBitmap {
            val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size, mapOf(EncodeHintType.MARGIN to 1))
            val w = matrix.width
            val h = matrix.height
            val pixels = IntArray(w * h)
            for (y in 0 until h) {
                for (x in 0 until w) {
                    pixels[y * w + x] = if (matrix.get(x, y)) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
                }
            }
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            bmp.setPixels(pixels, 0, w, 0, 0, w, h)
            return bmp.asImageBitmap()
        }
    }
}
