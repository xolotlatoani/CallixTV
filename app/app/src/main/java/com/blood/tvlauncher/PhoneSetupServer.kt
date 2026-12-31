package com.blood.tvlauncher

import android.content.Context
import android.util.Log
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * Lightweight local-Wi-Fi HTTP setup server running on the TV so the user can connect
 * TMDB OAuth and optional Gemini AI personalization right from their phone browser—
 * no city prompts (location comes automatically from the TV) and zero remote typing.
 */
class PhoneSetupServer(
    private val context: Context,
    private val prefs: LauncherPrefs,
    private val onConfigUpdated: () -> Unit,
    private val onTriggerYouTubeConnect: () -> Unit = {},
    private val onCastStream: (IptvChannel) -> Unit = {},
    private val onIptvPlaylistsUpdated: () -> Unit = {}
) {
    @Volatile
    private var running = false
    private var serverSocket: ServerSocket? = null
    val port: Int = NetworkConfig.PHONE_SETUP_SERVER_PORT

    @Volatile
    private var pendingTraktVerifier: String = ""
    @Volatile
    private var pendingTraktProfileEmail: String = ""

    private val http = OkHttpClient.Builder()
        .connectTimeout(NetworkConfig.DEFAULT_CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .readTimeout(NetworkConfig.PHONE_SERVER_READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .build()

    fun getLocalUrl(): String {
        val ip = findLanIpv4() ?: NetworkConfig.LOOPBACK_IPV4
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
            val rawTarget = parts.getOrNull(1) ?: "/"
            val path = rawTarget.substringBefore("?")
            val queryStr = rawTarget.substringAfter("?", "")
            val query = parseForm(queryStr)

            var contentLength = 0
            while (true) {
                val line = reader.readLine() ?: break
                if (line.isEmpty()) break
                if (line.startsWith("Content-Length:", ignoreCase = true)) {
                    contentLength = line.substringAfter(":").trim().toIntOrNull() ?: 0
                }
            }

            // 1. 1-Tap TMDB OAuth Start -> redirects phone straight to TMDB Approve with automatic callback back to TV
            if (path == "/tmdb-start") {
                val tmdbKey = prefs.getTmdbApiKey().trim()
                if (tmdbKey.isBlank()) {
                    sendHtml(
                        s,
                        buildHtml(
                            "<div class='warn'>TMDB needs a one-time app API key before 1-tap login can run. " +
                                "Open <b>Connect Keys</b> below to save your free TMDB key once — after that, TMDB login is 1-tap automatic!</div>"
                        )
                    )
                    return
                }
                val token = fetchTmdbRequestTokenSync(tmdbKey)
                if (token.isNullOrBlank()) {
                    sendHtml(s, buildHtml("<div class='warn'>Could not start TMDB login. Check your TMDB API key or Wi-Fi connection.</div>"))
                    return
                }
                val callbackUrl = "${getLocalUrl()}/tmdb-callback"
                val encodedCb = URLEncoder.encode(callbackUrl, "UTF-8")
                val approveUrl = "${NetworkConfig.TMDB_AUTH_BASE_URL}/$token?redirect_to=$encodedCb"
                sendRedirect(s, approveUrl)
                return
            }

            // 2. Automatic TMDB OAuth Callback -> TMDB bounces phone right back here after tapping Approve
            if (path == "/tmdb-callback") {
                val approved = query["approved"] == "true"
                val token = query["request_token"].orEmpty()
                val tmdbKey = prefs.getTmdbApiKey().trim()
                if (approved && token.isNotBlank() && tmdbKey.isNotBlank()) {
                    val sid = completeTmdbSessionSync(tmdbKey, token)
                    if (!sid.isNullOrBlank()) {
                        prefs.setTmdbSessionId(sid)
                        onConfigUpdated()
                        sendHtml(s, buildHtml("<div class='ok'>✓ TMDB Watchlist connected automatically! Your TV just updated live.</div>"))
                        return
                    }
                }
                sendHtml(s, buildHtml("<div class='warn'>TMDB login was cancelled or expired. Tap Sign In with TMDB to try again.</div>"))
                return
            }

            // 2b. Trigger YouTube OAuth connection on the TV directly from the phone
            if (path == "/youtube-connect") {
                onTriggerYouTubeConnect()
                sendHtml(
                    s,
                    buildHtml("<div class='ok'>✓ Connecting YouTube on your TV! Look at your TV screen to confirm if prompted.</div>")
                )
                return
            }

            // 2c. 1-Tap Trakt.tv OAuth 2.0 PKCE Login (Client ID only — zero secret, sign in with existing Trakt account!)
            if (path == "/trakt-start") {
                val cid = prefs.getTraktClientId().trim()
                if (cid.isBlank()) {
                    sendHtml(s, buildHtml("<div class='warn'>Trakt Client ID is not configured in this build.</div>"))
                    return
                }
                val pkce = YouTubeAndOAuth.generatePkcePair()
                pendingTraktVerifier = pkce.verifier
                pendingTraktProfileEmail = prefs.getActiveProfileEmail()
                val authUrl = YouTubeAndOAuth.buildTraktPkceAuthUrl(
                    clientId = cid,
                    redirectUri = BuildConfig.TRAKT_REDIRECT_URI,
                    codeChallenge = pkce.challenge,
                    state = getLocalUrl()
                )
                sendRedirect(s, authUrl)
                return
            }

            // 2d. Automatic Trakt.tv PKCE OAuth Callback -> bounces back from GitHub Pages with ?code=...
            if (path == "/trakt-callback") {
                val code = query["code"].orEmpty().trim()
                val verifier = pendingTraktVerifier
                val targetEmail = pendingTraktProfileEmail.ifBlank { prefs.getActiveProfileEmail() }
                val cid = prefs.getTraktClientId(targetEmail).trim()
                if (code.isNotBlank() && verifier.isNotBlank() && cid.isNotBlank()) {
                    val tokens = exchangeTraktPkceSync(code, cid, BuildConfig.TRAKT_REDIRECT_URI, verifier)
                    if (tokens != null) {
                        pendingTraktVerifier = ""
                        prefs.setTraktAccessToken(tokens.accessToken, targetEmail)
                        if (tokens.refreshToken.isNotBlank()) {
                            prefs.setTraktRefreshToken(tokens.refreshToken, targetEmail)
                        }
                        val username = fetchTraktUsernameSync(tokens.accessToken, cid) ?: "trakt_user"
                        prefs.setTraktUsername(username, targetEmail)
                        onConfigUpdated()
                        sendHtml(
                            s,
                            buildHtml("<div class='ok'>✓ Signed in to Trakt.tv as <b>@${esc(username)}</b>! Your TV just updated live.</div>")
                        )
                        return
                    }
                }
                sendHtml(
                    s,
                    buildHtml("<div class='warn'>Trakt sign-in expired or was cancelled. Tap <b>Sign In with Trakt.tv</b> to try again.</div>")
                )
                return
            }

            if (path == "/trakt-logout") {
                pendingTraktVerifier = ""
                prefs.clearTraktAuth()
                onConfigUpdated()
                sendHtml(s, buildHtml("<div class='ok'>✓ Signed out of Trakt.tv for this profile.</div>"))
                return
            }

            // 3. POST form save (Cast M3U8 / Add IPTV Playlist / Gemini AI / TMDB / Profile)
            var savedBanner = ""
            if (method.equals("POST", ignoreCase = true) && contentLength > 0) {
                val buf = CharArray(contentLength.coerceAtMost(16_384))
                val read = reader.read(buf)
                val body = if (read > 0) String(buf, 0, read) else ""
                val form = parseForm(body)

                if (path == "/cast-stream") {
                    val streamUrl = form["stream_url"].orEmpty().trim()
                    val streamTitle = form["stream_title"].orEmpty().trim()
                    if (streamUrl.startsWith("http://", true) || streamUrl.startsWith("https://", true)) {
                        val channel = prefs.saveCastIptvStream(streamTitle, streamUrl)
                        onCastStream(channel)
                        savedBanner = "<div class='ok'>▶ Casting <b>${esc(channel.name)}</b> straight to your TV now!</div>"
                    } else {
                        savedBanner = "<div class='warn'>Please enter a valid http:// or https:// M3U8 stream URL.</div>"
                    }
                    sendHtml(s, buildHtml(savedBanner))
                    return
                }

                if (path == "/add-playlist") {
                    val plUrl = form["playlist_url"].orEmpty().trim()
                    val plName = form["playlist_name"].orEmpty().trim()
                    if (plUrl.startsWith("http://", true) || plUrl.startsWith("https://", true)) {
                        prefs.addIptvPlaylist(plName, plUrl)
                        onIptvPlaylistsUpdated()
                        savedBanner = "<div class='ok'>✓ Playlist saved! Your TV is automatically indexing its channels now.</div>"
                    } else {
                        savedBanner = "<div class='warn'>Please enter a valid http:// or https:// M3U / M3U8 playlist URL.</div>"
                    }
                    sendHtml(s, buildHtml(savedBanner))
                    return
                }

                form["tmdb_key"]?.let { if (it.isNotBlank()) prefs.setTmdbApiKey(it) }
                form["gemini_key"]?.let { if (it.isNotBlank()) prefs.setGeminiApiKey(it) }
                form["trakt_username"]?.let { if (it.isNotBlank()) prefs.setTraktUsername(it) }
                form["trakt_client_id"]?.let { if (it.isNotBlank()) prefs.setTraktClientId(it) }
                form["profile_name"]?.let { if (it.isNotBlank()) prefs.setCustomProfileName(it) }
                savedBanner = "<div class='ok'>✓ Saved! Your TV is now refreshing personalized AI picks live.</div>"
                onConfigUpdated()
            }

            sendHtml(s, buildHtml(savedBanner))
        }
    }

    private fun buildTmdbRequest(path: String, apiKey: String): Request.Builder {
        val k = apiKey.trim()
        return if (k.startsWith("eyJ")) {
            Request.Builder()
                .url("https://api.themoviedb.org/3$path")
                .header("Authorization", "Bearer $k")
        } else {
            val sep = if (path.contains("?")) "&" else "?"
            Request.Builder()
                .url("https://api.themoviedb.org/3$path${sep}api_key=${URLEncoder.encode(k, "UTF-8")}")
        }
    }

    private fun fetchTmdbRequestTokenSync(apiKey: String): String? = runCatching {
        val req = buildTmdbRequest("/authentication/token/new", apiKey).build()
        http.newCall(req).execute().use { res ->
            if (!res.isSuccessful) {
                Log.w("PhoneSetupServer", "TMDB token/new failed HTTP ${res.code}")
                return@use null
            }
            JSONObject(res.body?.string().orEmpty()).optString("request_token", "").ifBlank { null }
        }
    }.getOrNull()

    private fun completeTmdbSessionSync(apiKey: String, requestToken: String): String? = runCatching {
        val payload = JSONObject().put("request_token", requestToken).toString()
        val req = buildTmdbRequest("/authentication/session/new", apiKey)
            .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()
        http.newCall(req).execute().use { res ->
            if (!res.isSuccessful) {
                Log.w("PhoneSetupServer", "TMDB session/new failed HTTP ${res.code}")
                return@use null
            }
            JSONObject(res.body?.string().orEmpty()).optString("session_id", "").ifBlank { null }
        }
    }.getOrNull()

    private fun exchangeTraktPkceSync(
        code: String,
        clientId: String,
        redirectUri: String,
        codeVerifier: String
    ): TraktTokenBundle? = runCatching {
        val payload = JSONObject()
            .put("code", code)
            .put("client_id", clientId)
            .put("redirect_uri", redirectUri)
            .put("grant_type", "authorization_code")
            .put("code_verifier", codeVerifier)
            .toString()
        val req = Request.Builder()
            .url("https://auth.trakt.tv/oauth/token")
            .header("Content-Type", "application/json")
            .header("trakt-api-version", "2")
            .header("trakt-api-key", clientId)
            .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()
        http.newCall(req).execute().use { res ->
            if (!res.isSuccessful) {
                Log.w("PhoneSetupServer", "Trakt PKCE token failed HTTP ${res.code}")
                return@use null
            }
            val o = JSONObject(res.body?.string().orEmpty())
            val access = o.optString("access_token", "")
            val refresh = o.optString("refresh_token", "")
            if (access.isBlank()) null else TraktTokenBundle(access, refresh)
        }
    }.getOrNull()

    private fun fetchTraktUsernameSync(accessToken: String, clientId: String): String? = runCatching {
        val req = Request.Builder()
            .url("https://api.trakt.tv/users/me")
            .header("Content-Type", "application/json")
            .header("Authorization", "Bearer $accessToken")
            .header("trakt-api-version", "2")
            .header("trakt-api-key", clientId)
            .build()
        http.newCall(req).execute().use { res ->
            if (!res.isSuccessful) return@use null
            JSONObject(res.body?.string().orEmpty()).optString("username", "").trim().ifBlank { null }
        }
    }.getOrNull()

    private fun sendRedirect(s: java.net.Socket, location: String) {
        val out = s.getOutputStream()
        val headers = "HTTP/1.1 302 Found\r\n" +
            "Location: $location\r\n" +
            "Content-Length: 0\r\n" +
            "Connection: close\r\n\r\n"
        out.write(headers.toByteArray(Charsets.UTF_8))
        out.flush()
    }

    private fun sendHtml(s: java.net.Socket, html: String) {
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
        val hasTmdbKey = prefs.getTmdbApiKey().isNotBlank()
        val hasTmdbSession = prefs.getTmdbSessionId().isNotBlank()
        val hasGemini = prefs.getGeminiApiKey().isNotBlank()
        val traktUser = prefs.getTraktUsername()
        val hasTrakt = prefs.isTraktLinked()
        val prof = esc(prefs.getActiveProfileEmail().ifBlank { prefs.getCustomProfileName() })

        val tmdbStatus = when {
            hasTmdbSession -> "<span class='badge green'>CONNECTED</span>"
            hasTmdbKey -> "<span class='badge blue'>READY FOR 1-TAP</span>"
            else -> "<span class='badge muted'>NEEDS APP KEY</span>"
        }
        val geminiStatus = if (hasGemini) "<span class='badge green'>AI ACTIVE</span>" else "<span class='badge muted'>OPTIONAL</span>"
        val traktStatus = if (hasTrakt) "<span class='badge green'>✓ LINKED (@${esc(traktUser)})</span>" else "<span class='badge muted'>OPTIONAL</span>"

        return """
            <!doctype html>
            <html>
            <head>
              <meta name="viewport" content="width=device-width, initial-scale=1" />
              <title>CallixTV • Phone Setup</title>
              <style>
                * { box-sizing: border-box; }
                body { font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', sans-serif; background:#090d16; color:#f1f5f9; margin:0; padding:20px; }
                .wrap { max-width:460px; margin:0 auto; display:flex; flex-direction:column; gap:16px; }
                .card { background:#12192b; border:1px solid #24314f; border-radius:18px; padding:20px; }
                h1 { font-size:21px; margin:0 0 4px; color:#8ab4f8; }
                h2 { font-size:14px; margin:0 0 10px; color:#cbd5e1; text-transform:uppercase; letter-spacing:0.8px; display:flex; justify-content:space-between; align-items:center; }
                p { font-size:13px; color:#94a3b8; margin:0 0 12px; line-height:1.45; }
                label { display:block; font-size:12px; color:#cbd5e1; margin:12px 0 6px; font-weight:600; }
                input { width:100%; padding:12px; border-radius:10px; border:1px solid #334155; background:#0a0f1d; color:#fff; font-size:15px; }
                .btn { display:block; width:100%; text-align:center; text-decoration:none; margin-top:12px; padding:13px 16px; border:0; border-radius:12px; background:#8ab4f8; color:#090d16; font-size:15px; font-weight:700; cursor:pointer; }
                .btn-tmdb { background:linear-gradient(135deg,#01b4e4,#90cea1); color:#05141f; }
                .btn-yt { background:linear-gradient(135deg,#ff0033,#ff4d4d); color:#ffffff; }
                .btn-gemini { background:linear-gradient(135deg,#8ab4f8,#c084fc); color:#090d16; }
                .ok { background:#064e3b; border:1px solid #34d399; color:#ecfdf5; padding:12px 14px; border-radius:12px; font-size:13px; }
                .warn { background:#451a03; border:1px solid #f59e0b; color:#fef3c7; padding:12px 14px; border-radius:12px; font-size:13px; }
                .badge { font-size:10px; padding:3px 8px; border-radius:99px; font-weight:800; letter-spacing:0.6px; }
                .green { background:#064e3b; color:#4ade80; }
                .blue { background:#172554; color:#60a5fa; }
                .muted { background:#1e293b; color:#94a3b8; }
                .hint { font-size:11px; color:#64748b; margin-top:8px; line-height:1.4; }
                a { color:#38bdf8; }
              </style>
            </head>
            <body>
              <div class="wrap">
                <div class="card">
                  <h1>CallixTV • Phone Setup</h1>
                  <p>Connect your accounts from your phone over Wi-Fi. Weather location is detected automatically by your TV.</p>
                  $banner
                </div>

                <div class="card" id="iptv">
                  <h2>Cast M3U8 Stream &amp; IPTV Playlists <span class='badge green'>${prefs.getIptvPlaylists().size} PLAYLISTS</span></h2>
                  <p>Paste any live <b>.m3u8</b> stream link to play it natively on your TV immediately, or add an <b>.m3u / .m3u8</b> playlist URL to automatically index its channels.</p>
                  <form method="POST" action="/cast-stream">
                    <input name="stream_title" placeholder="Stream name (optional, e.g. Live Match)" style="margin-bottom:8px;" />
                    <input name="stream_url" placeholder="https://example.com/live/stream.m3u8" required />
                    <button type="submit" class="btn" style="background:linear-gradient(135deg,#22c55e,#14b8a6);color:#04130c;">▶ Cast M3U8 Stream to TV Now</button>
                  </form>
                  <form method="POST" action="/add-playlist" style="margin-top:14px;padding-top:12px;border-top:1px solid #24314f;">
                    <input name="playlist_name" placeholder="Playlist name (optional, e.g. Sports IPTV)" style="margin-bottom:8px;" />
                    <input name="playlist_url" placeholder="https://example.com/playlist.m3u" required />
                    <button type="submit" class="btn" style="background:#1e293b;color:#e2e8f0;border:1px solid #334155;">+ Add &amp; Auto-Index M3U Playlist</button>
                  </form>
                </div>

                <div class="card">
                  <h2>Gemini AI Personalization (Active Profile) $geminiStatus</h2>
                  <p>Saved uniquely for <b>$prof</b>. Automatically personalizes Play Next, Discover, and Personal Briefs in the background.</p>
                  <form method="POST" action="/" id="geminiForm">
                    <input name="gemini_key" placeholder="${if (hasGemini) "Gemini AI Active (paste new key to replace)" else "Paste Gemini API key (auto-saves on paste)"}" onpaste="autoSubmit('geminiForm')" />
                    <button type="submit" class="btn btn-gemini">Enable Gemini AI on TV</button>
                    <div class="hint">Get a free key: <a href="https://aistudio.google.com/apikey" target="_blank">aistudio.google.com/apikey</a></div>
                  </form>
                </div>

                <div class="card">
                  <h2>YouTube Personal Feed <span class='badge blue'>TV ACCOUNT</span></h2>
                  <p>Connect your YouTube subscriptions &amp; personalized feed using the Google account already signed in on your TV.</p>
                  <a href="/youtube-connect" class="btn btn-yt">▶ Connect YouTube on TV</a>
                </div>

                <div class="card">
                  <h2>TMDB Catalog &amp; Watchlist (Shared TV) $tmdbStatus</h2>
                  <p>Sign in with your TMDB account — redirects straight back to your TV automatically after you tap Approve.</p>
                  <a href="/tmdb-start" class="btn btn-tmdb">${if (hasTmdbSession) "↻ Reconnect TMDB (1-Tap)" else "▶ Sign In with TMDB (1-Tap)"}</a>
                  <form method="POST" action="/" id="tmdbForm" style="margin-top:12px;">
                    <input name="tmdb_key" placeholder="${if (hasTmdbKey) "TMDB Key Saved (paste new key to replace)" else "Paste TMDB API key or Read Access Token"}" onpaste="autoSubmit('tmdbForm')" />
                    <button type="submit" class="btn">Save TMDB Key to TV</button>
                    <div class="hint">Free key: <a href="https://www.themoviedb.org/settings/api" target="_blank">themoviedb.org/settings/api</a> (supports both API Key &amp; Read Access Token)</div>
                  </form>
                </div>

                <div class="card">
                  <h2>Trakt.tv Account (Active Profile) $traktStatus</h2>
                  <p>1-tap sign in with your existing <b>Trakt.tv</b> account for <b>$prof</b> (OAuth PKCE — zero API keys!). Syncs your Trakt watch history &amp; watchlist into Gemini. <i>Tip: Enable Trakt Two-Way Sync in Reelgood Settings to automatically bring your Reelgood watchlist here too.</i></p>
                  <a href="/trakt-start" class="btn" style="background:linear-gradient(135deg,#ed1c24,#ff4b55);color:#fff;">${if (hasTrakt) "↻ Switch / Reconnect Trakt Account" else "▶ Sign In with Trakt.tv (1-Tap)"}</a>
                  ${if (hasTrakt) "<a href='/trakt-logout' class='btn' style='background:#1e293b;color:#cbd5e1;margin-top:8px;'>Sign Out of Trakt</a>" else ""}
                </div>

                <div class="card">
                  <h2>Display Name</h2>
                  <form method="POST" action="/">
                    <input name="profile_name" value="$prof" placeholder="Living Room" />
                    <button type="submit" class="btn">Save Name to TV</button>
                  </form>
                </div>
              </div>
              <script>
                function autoSubmit(id) {
                  setTimeout(function() { document.getElementById(id).submit(); }, 250);
                }
              </script>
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
