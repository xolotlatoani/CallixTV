package com.blood.tvlauncher

import android.content.Context
import android.util.Log
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.URLDecoder
import kotlin.concurrent.thread

/**
 * Lightweight local-Wi-Fi HTTP setup server running on the TV so the user can configure
 * Weather City, TMDB key/OAuth, and optional Gemini key from their phone browser—zero remote typing!
 */
class PhoneSetupServer(
    private val context: Context,
    private val prefs: LauncherPrefs,
    private val onConfigUpdated: () -> Unit
) {
    @Volatile
    private var running = false
    private var serverSocket: ServerSocket? = null
    val port: Int = 8765

    fun getLocalUrl(): String {
        val ip = findLanIpv4() ?: "127.0.0.1"
        return "http://$ip:$port"
    }

    fun start(): String {
        if (running) return getLocalUrl()
        running = true
        thread(isDaemon = true, name = "PhoneSetupServer") {
            try {
                val ss = ServerSocket(port)
                serverSocket = ss
                Log.i("PhoneSetupServer", "Listening on ${getLocalUrl()}")
                while (running) {
                    val client = runCatching { ss.accept() }.getOrNull() ?: break
                    thread(isDaemon = true) { handleClient(client) }
                }
            } catch (e: Exception) {
                Log.e("PhoneSetupServer", "Server stopped: ${e.message}")
            } finally {
                running = false
            }
        }
        return getLocalUrl()
    }

    fun stop() {
        running = false
        runCatching { serverSocket?.close() }
        serverSocket = null
    }

    private fun handleClient(socket: java.net.Socket) {
        socket.use { s ->
            val reader = BufferedReader(InputStreamReader(s.getInputStream(), Charsets.UTF_8))
            val requestLine = reader.readLine() ?: return
            val parts = requestLine.split(" ")
            val method = parts.getOrNull(0) ?: "GET"

            var contentLength = 0
            while (true) {
                val line = reader.readLine() ?: break
                if (line.isEmpty()) break
                if (line.startsWith("Content-Length:", ignoreCase = true)) {
                    contentLength = line.substringAfter(":").trim().toIntOrNull() ?: 0
                }
            }

            var savedBanner = ""
            if (method.equals("POST", ignoreCase = true) && contentLength > 0) {
                val buf = CharArray(contentLength.coerceAtMost(16_384))
                val read = reader.read(buf)
                val body = if (read > 0) String(buf, 0, read) else ""
                val form = parseForm(body)
                form["city"]?.let { prefs.setCityOverride(it) }
                form["tmdb_key"]?.let { if (it.isNotBlank()) prefs.setTmdbApiKey(it) }
                form["gemini_key"]?.let { if (it.isNotBlank()) prefs.setGeminiApiKey(it) }
                form["profile_name"]?.let { if (it.isNotBlank()) prefs.setCustomProfileName(it) }
                savedBanner = "<div class='ok'>Saved! Your TV launcher just updated live.</div>"
                onConfigUpdated()
            }

            val html = buildHtml(savedBanner)
            val bytes = html.toByteArray(Charsets.UTF_8)
            val out = s.getOutputStream()
            val headers = "HTTP/1.1 200 OK\r\n" +
                "Content-Type: text/html; charset=utf-8\r\n" +
                "Content-Length: ${bytes.size}\r\n" +
                "Connection: close\r\n\r\n"
            out.write(headers.toByteArray(Charsets.UTF_8))
            out.write(bytes)
            out.flush()
        }
    }

    private fun parseForm(body: String): Map<String, String> {
        val map = mutableMapOf<String, String>()
        for (pair in body.split("&")) {
            val idx = pair.indexOf('=')
            if (idx > 0) {
                val k = URLDecoder.decode(pair.substring(0, idx), "UTF-8")
                val v = URLDecoder.decode(pair.substring(idx + 1), "UTF-8").trim()
                map[k] = v
            }
        }
        return map
    }

    private fun esc(s: String): String = s
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")

    private fun buildHtml(banner: String): String {
        val city = esc(prefs.getCityOverride())
        val hasTmdb = if (prefs.getTmdbApiKey().isNotBlank()) "Configured (leave blank to keep)" else "Paste free TMDB v3 API key"
        val hasGemini = if (prefs.getGeminiApiKey().isNotBlank()) "Configured (leave blank to keep)" else "Optional Gemini API key"
        val prof = esc(prefs.getCustomProfileName())
        return """
            <!doctype html>
            <html>
            <head>
              <meta name="viewport" content="width=device-width, initial-scale=1" />
              <title>TV Launcher Phone Setup</title>
              <style>
                body { font-family: -apple-system, BlinkMacSystemFont, sans-serif; background:#0b0f1a; color:#f1f5f9; margin:0; padding:24px; }
                .card { max-width:460px; margin:0 auto; background:#141b2d; border:1px solid #26314d; border-radius:18px; padding:22px; }
                h1 { font-size:20px; margin:0 0 6px; color:#8ab4f8; }
                p { font-size:13px; color:#94a3b8; margin:0 0 18px; }
                label { display:block; font-size:12px; color:#cbd5e1; margin:14px 0 6px; font-weight:600; }
                input { width:100%; box-sizing:border-box; padding:12px; border-radius:10px; border:1px solid #334155; background:#0b1020; color:#fff; font-size:15px; }
                button { width:100%; margin-top:20px; padding:14px; border:0; border-radius:12px; background:#8ab4f8; color:#0b0f1a; font-size:16px; font-weight:700; cursor:pointer; }
                .ok { background:#064e3b; border:1px solid #34d399; color:#ecfdf5; padding:12px; border-radius:10px; margin-bottom:14px; font-size:13px; }
                .hint { font-size:11px; color:#64748b; margin-top:4px; }
                a { color:#38bdf8; }
              </style>
            </head>
            <body>
              <div class="card">
                <h1>TV Launcher • Phone Setup</h1>
                <p>Configure your TV from your phone over local Wi-Fi — no remote typing needed.</p>
                $banner
                <form method="POST" action="/">
                  <label>Weather City (NOAA / Open-Meteo)</label>
                  <input name="city" value="$city" placeholder="e.g. Atlanta, GA" />

                  <label>TMDB API Key (Movies, TV &amp; Watchlist OAuth)</label>
                  <input name="tmdb_key" placeholder="$hasTmdb" />
                  <div class="hint">Free key: <a href="https://www.themoviedb.org/settings/api" target="_blank">themoviedb.org/settings/api</a></div>

                  <label>Display Name (Fallback)</label>
                  <input name="profile_name" value="$prof" placeholder="Living Room" />

                  <label>Gemini API Key (Optional)</label>
                  <input name="gemini_key" placeholder="$hasGemini" />
                  <div class="hint">Free key: <a href="https://aistudio.google.com/apikey" target="_blank">aistudio.google.com/apikey</a></div>

                  <button type="submit">Send &amp; Save to TV</button>
                </form>
              </div>
            </body>
            </html>
        """.trimIndent()
    }

    private fun findLanIpv4(): String? {
        return runCatching {
            val ifaces = NetworkInterface.getNetworkInterfaces()
            while (ifaces.hasMoreElements()) {
                val nif = ifaces.nextElement()
                if (!nif.isUp || nif.isLoopback) continue
                val addrs = nif.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        val host = addr.hostAddress
                        if (!host.isNullOrBlank()) return host
                    }
                }
            }
            null
        }.getOrNull()
    }
}
