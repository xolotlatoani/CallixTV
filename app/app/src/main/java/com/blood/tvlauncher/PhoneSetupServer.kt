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
    private val onTriggerYouTubeConnect: () -> Unit = {}
) {
    @Volatile
    private var running = false
    private var serverSocket: ServerSocket? = null
    val port: Int = 8765

    @Volatile
    private var traktPollState: String = "IDLE"
    @Volatile
    private var traktActiveCode: String = ""
    @Volatile
    private var traktActiveUrl: String = "https://trakt.tv/activate"
    @Volatile
    private var traktPolling = false

    private val http = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build()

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
                val approveUrl = "https://www.themoviedb.org/authenticate/$token?redirect_to=$encodedCb"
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

            // 2c. 1-Tap Trakt.tv Device OAuth Login (sign in with your existing Trakt account!)
            if (path == "/trakt-start") {
                val cid = prefs.getTraktClientId().trim()
                val csec = prefs.getTraktClientSecret().trim()
                if (cid.isBlank() || csec.isBlank()) {
                    sendHtml(
                        s,
                        buildHtml(
                            "<div class='warn'>This self-compiled build doesn't have Trakt OAuth app credentials baked in yet. " +
                                "Expand <b>Self-Host Trakt App Keys</b> below once (or install an official CallixTV release) for 1-tap Trakt sign-in.</div>"
                        )
                    )
                    return
                }
                val start = startTraktDeviceSync(cid)
                if (start == null) {
                    sendHtml(s, buildHtml("<div class='warn'>Could not reach Trakt.tv to start sign-in. Check Wi-Fi and try again.</div>"))
                    return
                }
                traktActiveCode = start.userCode
                traktActiveUrl = start.verificationUrl
                traktPollState = "PENDING"
                startTraktBackgroundPoller(start, cid, csec, prefs.getActiveProfileEmail())
                val codeHtml = """
                    <div class='ok' id='traktBox' style='text-align:center;padding:18px;'>
                      <div style='font-size:12px;letter-spacing:1px;opacity:0.85;margin-bottom:6px;'>ENTER THIS CODE ON TRAKT.TV</div>
                      <div style='font-size:32px;font-weight:900;letter-spacing:4px;color:#fff;margin:6px 0 12px;'>${esc(start.userCode)}</div>
                      <a href="${esc(start.verificationUrl)}" target="_blank" onclick="copyTrakt('${esc(start.userCode)}')" class="btn" style="background:#ed1c24;color:#fff;margin-top:4px;">📋 Copy Code &amp; Sign In on Trakt.tv</a>
                      <div id='traktMsg' style='font-size:12px;margin-top:10px;opacity:0.9;'>Waiting for you to tap Authorize on Trakt.tv...</div>
                    </div>
                    <script>
                      function copyTrakt(c){ if(navigator.clipboard){ navigator.clipboard.writeText(c); } }
                      (function poll(){
                        fetch('/trakt-status').then(r=>r.text()).then(t=>{
                          if(t.startsWith('OK:')){
                            var u = t.substring(3);
                            document.getElementById('traktBox').innerHTML = '✓ Signed in to Trakt as <b>@' + u + '</b>! Your TV just updated live.';
                          } else if(t.startsWith('ERR:')){
                            document.getElementById('traktMsg').innerText = t.substring(4);
                          } else {
                            setTimeout(poll, 3000);
                          }
                        }).catch(()=>setTimeout(poll, 4000));
                      })();
                    </script>
                """.trimIndent()
                sendHtml(s, buildHtml(codeHtml))
                return
            }

            if (path == "/trakt-status") {
                sendPlain(s, traktPollState)
                return
            }

            if (path == "/trakt-logout") {
                traktPolling = false
                traktPollState = "IDLE"
                prefs.clearTraktAuth()
                onConfigUpdated()
                sendHtml(s, buildHtml("<div class='ok'>✓ Signed out of Trakt.tv for this profile.</div>"))
                return
            }

            // 3. POST form save (Gemini AI / TMDB / Profile)
            var savedBanner = ""
            if (method.equals("POST", ignoreCase = true) && contentLength > 0) {
                val buf = CharArray(contentLength.coerceAtMost(16_384))
                val read = reader.read(buf)
                val body = if (read > 0) String(buf, 0, read) else ""
                val form = parseForm(body)
                form["tmdb_key"]?.let { if (it.isNotBlank()) prefs.setTmdbApiKey(it) }
                form["gemini_key"]?.let { if (it.isNotBlank()) prefs.setGeminiApiKey(it) }
                form["trakt_username"]?.let { if (it.isNotBlank()) prefs.setTraktUsername(it) }
                form["trakt_client_id"]?.let { if (it.isNotBlank()) prefs.setTraktClientId(it) }
                form["trakt_client_secret"]?.let { if (it.isNotBlank()) prefs.setTraktClientSecret(it) }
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

    private fun startTraktDeviceSync(clientId: String): TraktDeviceAuthStart? = runCatching {
        val payload = JSONObject().put("client_id", clientId).toString()
        val req = Request.Builder()
            .url("https://api.trakt.tv/oauth/device/code")
            .header("Content-Type", "application/json")
            .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()
        http.newCall(req).execute().use { res ->
            if (!res.isSuccessful) return@use null
            val o = JSONObject(res.body?.string().orEmpty())
            val dc = o.optString("device_code", "")
            val uc = o.optString("user_code", "")
            if (dc.isBlank() || uc.isBlank()) return@use null
            TraktDeviceAuthStart(
                deviceCode = dc,
                userCode = uc,
                verificationUrl = o.optString("verification_url", "https://trakt.tv/activate"),
                expiresInSec = o.optInt("expires_in", 600),
                intervalSec = o.optInt("interval", 5).coerceAtLeast(3)
            )
        }
    }.getOrNull()

    private fun startTraktBackgroundPoller(
        start: TraktDeviceAuthStart,
        clientId: String,
        clientSecret: String,
        targetEmail: String
    ) {
        traktPolling = true
        thread(isDaemon = true, name = "TraktDevicePoller") {
            val deadline = System.currentTimeMillis() + start.expiresInSec * 1000L
            while (traktPolling && System.currentTimeMillis() < deadline) {
                try {
                    Thread.sleep(start.intervalSec * 1000L)
                } catch (_: InterruptedException) {
                    break
                }
                if (!traktPolling) break
                val payload = JSONObject()
                    .put("code", start.deviceCode)
                    .put("client_id", clientId)
                    .put("client_secret", clientSecret)
                    .toString()
                val req = Request.Builder()
                    .url("https://api.trakt.tv/oauth/device/token")
                    .header("Content-Type", "application/json")
                    .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
                    .build()
                val done = runCatching {
                    http.newCall(req).execute().use { res ->
                        when (res.code) {
                            200 -> {
                                val o = JSONObject(res.body?.string().orEmpty())
                                val access = o.optString("access_token", "")
                                val refresh = o.optString("refresh_token", "")
                                if (access.isNotBlank()) {
                                    prefs.setTraktAccessToken(access, targetEmail)
                                    if (refresh.isNotBlank()) prefs.setTraktRefreshToken(refresh, targetEmail)
                                    val meReq = Request.Builder()
                                        .url("https://api.trakt.tv/users/me")
                                        .header("Content-Type", "application/json")
                                        .header("Authorization", "Bearer $access")
                                        .header("trakt-api-version", "2")
                                        .header("trakt-api-key", clientId)
                                        .build()
                                    val username = runCatching {
                                        http.newCall(meReq).execute().use { mr ->
                                            if (mr.isSuccessful) JSONObject(mr.body?.string().orEmpty()).optString("username", "") else ""
                                        }
                                    }.getOrDefault("").ifBlank { "trakt_user" }
                                    prefs.setTraktUsername(username, targetEmail)
                                    traktPollState = "OK:$username"
                                    onConfigUpdated()
                                }
                                true
                            }
                            404, 410 -> {
                                traktPollState = "ERR:Code expired — tap Sign In with Trakt to try again."
                                true
                            }
                            418 -> {
                                traktPollState = "ERR:Authorization was declined on Trakt.tv."
                                true
                            }
                            else -> false
                        }
                    }
                }.getOrDefault(false)
                if (done) {
                    traktPolling = false
                    break
                }
            }
        }
    }

    private fun sendPlain(s: java.net.Socket, text: String) {
        val bytes = text.toByteArray(Charsets.UTF_8)
        val out = s.getOutputStream()
        val headers = "HTTP/1.1 200 OK\r\n" +
            "Content-Type: text/plain; charset=utf-8\r\n" +
            "Cache-Control: no-store\r\n" +
            "Content-Length: ${bytes.size}\r\n" +
            "Connection: close\r\n\r\n"
        out.write(headers.toByteArray(Charsets.UTF_8))
        out.write(bytes)
        out.flush()
    }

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
                  <p>Sign in with your existing <b>Trakt.tv</b> account for <b>$prof</b> — no API key needed! Syncs your watched Netflix, HBO Max, Hulu, Disney+, Prime &amp; Plex history into Gemini.</p>
                  <a href="/trakt-start" class="btn" style="background:linear-gradient(135deg,#ed1c24,#ff4b55);color:#fff;">${if (hasTrakt) "↻ Switch / Reconnect Trakt Account" else "▶ Sign In with Trakt.tv"}</a>
                  ${if (hasTrakt) "<a href='/trakt-logout' class='btn' style='background:#1e293b;color:#cbd5e1;margin-top:8px;'>Sign Out of Trakt</a>" else ""}
                  ${if (!prefs.hasTraktAppCredentials()) """
                  <details style="margin-top:12px;">
                    <summary style="font-size:12px;color:#94a3b8;cursor:pointer;">Self-Host Developer Setup (custom builds only)</summary>
                    <form method="POST" action="/" style="margin-top:8px;">
                      <input name="trakt_client_id" placeholder="Trakt App Client ID" />
                      <input name="trakt_client_secret" style="margin-top:8px;" placeholder="Trakt App Client Secret" />
                      <button type="submit" class="btn">Save Trakt App Credentials</button>
                      <div class="hint">One-time app registration for custom builds: <a href="https://trakt.tv/oauth/applications" target="_blank">trakt.tv/oauth/applications</a></div>
                    </form>
                  </details>
                  """ else ""}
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
