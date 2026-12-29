package com.blood.tvlauncher

import android.accounts.AccountManager
import android.app.Activity
import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * YouTube Data API v3 OAuth integration and TMDB phone-approval OAuth Watchlist sync.
 *
 * Uses the TV's signed-in Google account via [AccountManager] for YouTube feeds and TMDB's
 * request-token approval flow for phone-based Watchlist authentication.
 */
data class YouTubeVideoItem(
    val videoId: String,
    val title: String,
    val channelTitle: String,
    val thumbnailUrl: String
)

data class TmdbAuthStart(
    val requestToken: String,
    val approveUrl: String
)

data class PkcePair(
    val verifier: String,
    val challenge: String
)

data class TraktTokenBundle(
    val accessToken: String,
    val refreshToken: String
)

object YouTubeAndOAuth {
    private val http = OkHttpClient.Builder()
        .connectTimeout(NetworkConfig.DEFAULT_CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .readTimeout(NetworkConfig.DEFAULT_READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .build()

    /**
     * Fetches the user's real first name (`given_name`) from their signed-in Google Account
     * via Google's OAuth2 UserInfo endpoint (`userinfo.profile` scope).
     */
    suspend fun fetchGoogleGivenName(
        context: Context,
        email: String,
        activity: Activity? = null
    ): String? = withContext(Dispatchers.IO) {
        if (email.isBlank() || email == PrefKeys.LOCAL_PROFILE_EMAIL) return@withContext null
        runCatching {
            val am = AccountManager.get(context)
            val acct = am.getAccountsByType(NetworkConfig.GOOGLE_ACCOUNT_TYPE)
                .firstOrNull { it.name.equals(email, ignoreCase = true) }
                ?: return@withContext null
            val scope = NetworkConfig.GOOGLE_SCOPE_PROFILE
            val future = if (activity != null) {
                am.getAuthToken(acct, scope, null, activity, null, null)
            } else {
                am.getAuthToken(acct, scope, null, false, null, null)
            }
            val token = future.result?.getString(AccountManager.KEY_AUTHTOKEN)
            if (token.isNullOrBlank()) return@withContext null

            val req = Request.Builder()
                .url(NetworkConfig.GOOGLE_USERINFO_URL)
                .header("Authorization", "Bearer $token")
                .build()
            http.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@use null
                val obj = JSONObject(res.body?.string().orEmpty())
                val given = obj.optString("given_name", "").trim()
                if (given.isNotBlank()) return@use given
                val full = obj.optString("name", "").trim()
                full.substringBefore(' ').trim().ifBlank { null }
            }
        }.getOrNull()
    }

    /**
     * Requests a YouTube read-only OAuth token using the user's already-signed-in
     * Android TV Google account via AccountManager (zero keyboard typing on TV).
     */
    suspend fun getYouTubeOAuthToken(
        context: Context,
        email: String,
        activity: Activity? = null
    ): Pair<String?, String?> = withContext(Dispatchers.IO) {
        if (email.isBlank() || email == PrefKeys.LOCAL_PROFILE_EMAIL) {
            return@withContext null to "Link your TV Google Account first."
        }
        runCatching {
            val am = AccountManager.get(context)
            val acct = am.getAccountsByType(NetworkConfig.GOOGLE_ACCOUNT_TYPE)
                .firstOrNull { it.name.equals(email, ignoreCase = true) }
                ?: return@withContext null to "Google account $email not found on TV."
            val scope = NetworkConfig.GOOGLE_SCOPE_YOUTUBE_READONLY
            val future = if (activity != null) {
                am.getAuthToken(acct, scope, null, activity, null, null)
            } else {
                am.getAuthToken(acct, scope, null, false, null, null)
            }
            val token = future.result?.getString(AccountManager.KEY_AUTHTOKEN)
            if (!token.isNullOrBlank()) token to null
            else null to "Register com.callixtv.launcher SHA-1 in Google Cloud with YouTube Data API v3 enabled to authorize TV OAuth."
        }.getOrElse { err ->
            null to (err.message ?: "YouTube OAuth failed")
        }
    }

    /**
     * Fetches the user's liked videos and subscriptions via YouTube Data API v3.
     */
    suspend fun fetchYouTubePersonalFeed(accessToken: String): Result<List<YouTubeVideoItem>> = withContext(Dispatchers.IO) {
        runCatching {
            val url = "https://www.googleapis.com/youtube/v3/videos?part=snippet&myRating=like&maxResults=10"
            val req = Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $accessToken")
                .build()
            http.newCall(req).execute().use { res ->
                val body = res.body?.string().orEmpty()
                if (!res.isSuccessful) {
                    throw IllegalStateException("YouTube API ${res.code}: ${body.take(140)}")
                }
                val items = JSONObject(body).optJSONArray("items") ?: return@use emptyList()
                buildList {
                    for (i in 0 until items.length()) {
                        val obj = items.getJSONObject(i)
                        val vid = obj.optString("id", "")
                        val sn = obj.optJSONObject("snippet") ?: continue
                        val title = sn.optString("title", "").trim()
                        val channel = sn.optString("channelTitle", "YouTube").trim()
                        val thumbs = sn.optJSONObject("thumbnails")
                        val thumb = thumbs?.optJSONObject("high")?.optString("url").orEmpty()
                            .ifBlank { thumbs?.optJSONObject("medium")?.optString("url").orEmpty() }
                        if (vid.isNotBlank() && title.isNotBlank()) {
                            add(YouTubeVideoItem(vid, title, channel, thumb))
                        }
                    }
                }
            }
        }
    }

    /**
     * Fetches the user's subscribed YouTube channel names via YouTube Data API v3
     * to give Gemini rich insight into the user's real interests across topics & creators.
     */
    suspend fun fetchYouTubeSubscriptions(accessToken: String): Result<List<String>> = withContext(Dispatchers.IO) {
        runCatching {
            val url = "https://www.googleapis.com/youtube/v3/subscriptions?part=snippet&mine=true&maxResults=20"
            val req = Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $accessToken")
                .build()
            http.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@use emptyList()
                val items = JSONObject(res.body?.string().orEmpty()).optJSONArray("items") ?: return@use emptyList()
                buildList {
                    for (i in 0 until items.length()) {
                        val title = items.getJSONObject(i).optJSONObject("snippet")?.optString("title", "")?.trim().orEmpty()
                        if (title.isNotBlank()) add(title)
                    }
                }
            }
        }
    }

    /**
     * Generates a cryptographic PKCE verifier (64 chars) and S256 base64url challenge
     * for Trakt.tv OAuth 2.0 PKCE sign-in (requires ONLY Client ID — no Client Secret).
     */
    fun generatePkcePair(): PkcePair {
        val bytes = ByteArray(48)
        java.security.SecureRandom().nextBytes(bytes)
        val verifier = android.util.Base64.encodeToString(
            bytes,
            android.util.Base64.URL_SAFE or android.util.Base64.NO_PADDING or android.util.Base64.NO_WRAP
        )
        val digest = java.security.MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII))
        val challenge = android.util.Base64.encodeToString(
            digest,
            android.util.Base64.URL_SAFE or android.util.Base64.NO_PADDING or android.util.Base64.NO_WRAP
        )
        return PkcePair(verifier = verifier, challenge = challenge)
    }

    /**
     * Builds the Trakt.tv OAuth 2.0 PKCE authorize URL so users sign in with their existing
     * Trakt account and bounce straight back to the TV.
     */
    fun buildTraktPkceAuthUrl(
        clientId: String,
        redirectUri: String,
        codeChallenge: String,
        state: String
    ): String {
        return "https://auth.trakt.tv/oauth/authorize" +
            "?response_type=code" +
            "&client_id=${Uri.encode(clientId.trim())}" +
            "&redirect_uri=${Uri.encode(redirectUri.trim())}" +
            "&code_challenge=${Uri.encode(codeChallenge)}" +
            "&code_challenge_method=S256" +
            "&state=${Uri.encode(state)}"
    }

    /**
     * Exchanges a Trakt PKCE authorization code + verifier for OAuth tokens (Client ID only, no secret!).
     */
    suspend fun exchangeTraktPkceCode(
        code: String,
        clientId: String,
        redirectUri: String,
        codeVerifier: String
    ): Result<TraktTokenBundle> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = JSONObject()
                .put("code", code.trim())
                .put("client_id", clientId.trim())
                .put("redirect_uri", redirectUri.trim())
                .put("grant_type", "authorization_code")
                .put("code_verifier", codeVerifier)
                .toString()
            val req = Request.Builder()
                .url("https://auth.trakt.tv/oauth/token")
                .header("Content-Type", "application/json")
                .header("trakt-api-version", "2")
                .header("trakt-api-key", clientId.trim())
                .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            http.newCall(req).execute().use { res ->
                val body = res.body?.string().orEmpty()
                if (!res.isSuccessful) throw IllegalStateException("Trakt PKCE token error ${res.code}")
                val o = JSONObject(body)
                val access = o.optString("access_token", "")
                val refresh = o.optString("refresh_token", "")
                if (access.isBlank()) throw IllegalStateException("Empty Trakt access token")
                TraktTokenBundle(accessToken = access, refreshToken = refresh)
            }
        }
    }

    /**
     * Fetches the authenticated user's Trakt username (`/users/me`).
     */
    suspend fun fetchTraktMeUsername(accessToken: String, clientId: String): String? = withContext(Dispatchers.IO) {
        if (accessToken.isBlank() || clientId.isBlank()) return@withContext null
        runCatching {
            val req = Request.Builder()
                .url("https://api.trakt.tv/users/me")
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer ${accessToken.trim()}")
                .header("trakt-api-version", "2")
                .header("trakt-api-key", clientId.trim())
                .build()
            http.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@use null
                val o = JSONObject(res.body?.string().orEmpty())
                o.optString("username", "").trim().ifBlank { null }
            }
        }.getOrNull()
    }

    /**
     * Fetches cross-platform recently watched Movies & TV Shows for the signed-in Trakt user
     * (works for BOTH public and private Trakt accounts via OAuth Bearer token!).
     */
    suspend fun fetchTraktAuthenticatedHistory(accessToken: String, clientId: String): Result<List<String>> = withContext(Dispatchers.IO) {
        if (accessToken.isBlank() || clientId.isBlank()) return@withContext Result.success(emptyList())
        runCatching {
            val req = Request.Builder()
                .url("https://api.trakt.tv/users/me/history?limit=25")
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer ${accessToken.trim()}")
                .header("trakt-api-version", "2")
                .header("trakt-api-key", clientId.trim())
                .build()
            http.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@use emptyList()
                val arr = org.json.JSONArray(res.body?.string().orEmpty())
                buildList {
                    for (i in 0 until arr.length()) {
                        val item = arr.getJSONObject(i)
                        val title = item.optJSONObject("movie")?.optString("title")
                            ?: item.optJSONObject("show")?.optString("title")
                            ?: ""
                        if (title.isNotBlank()) add(title)
                    }
                }.distinct()
            }
        }
    }

    /**
     * Automatically scrobbles / syncs a finished (>=80%) or manually marked-watched Movie/Show
     * straight into the active profile's Trakt.tv history (`POST /sync/history`) using their PKCE OAuth token.
     */
    suspend fun syncTitleToTraktHistory(
        accessToken: String,
        clientId: String,
        title: String,
        mediaTypeHint: String = "",
        remove: Boolean = false
    ): Boolean = withContext(Dispatchers.IO) {
        if (accessToken.isBlank() || clientId.isBlank() || title.isBlank()) return@withContext false
        syncTitleToTraktHistorySync(accessToken, clientId, title, mediaTypeHint, remove)
    }

    fun syncTitleToTraktHistorySync(
        accessToken: String,
        clientId: String,
        title: String,
        mediaTypeHint: String = "",
        remove: Boolean = false
    ): Boolean = runCatching {
        if (accessToken.isBlank() || clientId.isBlank() || title.isBlank()) return@runCatching false
        val cleanTitle = TvDataProviders.normalizeWatchTitle(title).ifBlank { title.trim() }
        val searchType = when {
            mediaTypeHint.equals("MOVIE", ignoreCase = true) -> "movie"
            mediaTypeHint.equals("SERIES", ignoreCase = true) -> "show"
            else -> "movie,show"
        }
        val searchReq = Request.Builder()
            .url("https://api.trakt.tv/search/$searchType?query=${Uri.encode(cleanTitle)}&limit=1")
            .header("Content-Type", "application/json")
            .header("trakt-api-version", "2")
            .header("trakt-api-key", clientId.trim())
            .build()

        var kind = ""
        var traktId = -1
        http.newCall(searchReq).execute().use { res ->
            if (!res.isSuccessful) return@use
            val arr = org.json.JSONArray(res.body?.string().orEmpty())
            if (arr.length() == 0) return@use
            val first = arr.getJSONObject(0)
            kind = first.optString("type", "")
            val obj = first.optJSONObject(kind) ?: return@use
            traktId = obj.optJSONObject("ids")?.optInt("trakt", -1) ?: -1
        }
        if (traktId <= 0 || (kind != "movie" && kind != "show")) return@runCatching false

        val payloadKey = if (kind == "movie") "movies" else "shows"
        val entry = JSONObject().put("ids", JSONObject().put("trakt", traktId))
        val body = JSONObject().put(payloadKey, org.json.JSONArray().put(entry)).toString()
        val endpoint = if (remove) "https://api.trakt.tv/sync/history/remove" else "https://api.trakt.tv/sync/history"
        val syncReq = Request.Builder()
            .url(endpoint)
            .header("Content-Type", "application/json")
            .header("Authorization", "Bearer ${accessToken.trim()}")
            .header("trakt-api-version", "2")
            .header("trakt-api-key", clientId.trim())
            .post(body.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()
        http.newCall(syncReq).execute().use { it.isSuccessful }
    }.getOrDefault(false)

    /**
     * Fetches 100% of the signed-in user's watched Movies (`/users/me/watched/movies?extended=full`)
     * and TV Shows (`/users/me/watched/shows?extended=full,noseasons`), including real genres,
     * descriptions (`overview`), year, and play counts — sorted most-recently-watched first!
     */
    suspend fun fetchTraktWatchedPicks(
        accessToken: String,
        clientId: String,
        fallbackPkg: String
    ): Result<List<MoviePick>> = withContext(Dispatchers.IO) {
        if (accessToken.isBlank() || clientId.isBlank()) return@withContext Result.success(emptyList())
        runCatching {
            fun fetchEndpoint(url: String, itemKey: String, mediaType: String): List<Pair<String, MoviePick>> {
                val req = Request.Builder()
                    .url(url)
                    .header("Content-Type", "application/json")
                    .header("Authorization", "Bearer ${accessToken.trim()}")
                    .header("trakt-api-version", "2")
                    .header("trakt-api-key", clientId.trim())
                    .build()
                return http.newCall(req).execute().use { res ->
                    if (!res.isSuccessful) return@use emptyList()
                    val arr = org.json.JSONArray(res.body?.string().orEmpty())
                    buildList {
                        for (i in 0 until arr.length()) {
                            val item = arr.getJSONObject(i)
                            val obj = item.optJSONObject(itemKey) ?: continue
                            val title = obj.optString("title", "").trim()
                            if (title.isBlank()) continue
                            val year = obj.optInt("year", 0).let { if (it > 0) it.toString() else "" }
                            val plays = item.optInt("plays", 1).coerceAtLeast(1)
                            val overview = obj.optString("overview", "").trim()
                            val genresArr = obj.optJSONArray("genres")
                            val genresStr = buildList {
                                if (genresArr != null) {
                                    for (g in 0 until minOf(genresArr.length(), 3)) {
                                        val gn = genresArr.optString(g, "").trim()
                                        if (gn.isNotBlank()) add(gn.replaceFirstChar { it.uppercase() })
                                    }
                                }
                            }.joinToString(" / ")
                            val lastWatched = item.optString("last_watched_at", "")
                            add(
                                lastWatched to MoviePick(
                                    title = title,
                                    year = year.ifBlank { if (mediaType == "MOVIE") "Movie" else "TV" },
                                    genre = genresStr.ifBlank { "Watched Before" },
                                    mediaType = mediaType,
                                    platform = "Watch Again",
                                    matchPct = (94L + minOf(plays, 5)).coerceAtMost(99L),
                                    reason = if (plays > 1) "Watched ${plays}x • Rewatch favorite" else "In your watched history • Rewatch anytime",
                                    actionPackage = fallbackPkg,
                                    overview = overview
                                )
                            )
                        }
                    }
                }
            }

            val movies = fetchEndpoint("https://api.trakt.tv/users/me/watched/movies?extended=full", "movie", "MOVIE")
            val shows = fetchEndpoint("https://api.trakt.tv/users/me/watched/shows?extended=full,noseasons", "show", "SERIES")
            (movies + shows)
                .sortedByDescending { it.first }
                .map { it.second }
                .distinctBy { TvDataProviders.normalizeWatchTitle(it.title) }
        }
    }

    /**
     * Fetches the user's personal Trakt.tv ratings (`/users/me/ratings`) mapped by normalized title -> rating (1..10).
     */
    suspend fun fetchTraktPersonalRatings(
        accessToken: String,
        clientId: String
    ): Map<String, Int> = withContext(Dispatchers.IO) {
        if (accessToken.isBlank() || clientId.isBlank()) return@withContext emptyMap()
        runCatching {
            val req = Request.Builder()
                .url("https://api.trakt.tv/users/me/ratings")
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer ${accessToken.trim()}")
                .header("trakt-api-version", "2")
                .header("trakt-api-key", clientId.trim())
                .build()
            http.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@use emptyMap()
                val arr = org.json.JSONArray(res.body?.string().orEmpty())
                buildMap {
                    for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        val r = o.optInt("rating", -1)
                        if (r !in 1..10) continue
                        val title = o.optJSONObject("movie")?.optString("title")
                            ?: o.optJSONObject("show")?.optString("title")
                            ?: ""
                        val norm = TvDataProviders.normalizeWatchTitle(title)
                        if (norm.isNotBlank()) put(norm, r)
                    }
                }
            }
        }.getOrDefault(emptyMap())
    }

    /**
     * Adds or removes a Movie/TV Show in the signed-in user's Trakt.tv Watchlist
     * (`POST /sync/watchlist` or `POST /sync/watchlist/remove`) using their PKCE OAuth token.
     */
    suspend fun syncTitleToTraktWatchlist(
        accessToken: String,
        clientId: String,
        title: String,
        mediaTypeHint: String = "",
        remove: Boolean = false
    ): Boolean = withContext(Dispatchers.IO) {
        if (accessToken.isBlank() || clientId.isBlank() || title.isBlank()) return@withContext false
        runCatching {
            val cleanTitle = TvDataProviders.normalizeWatchTitle(title).ifBlank { title.trim() }
            val searchType = when {
                mediaTypeHint.equals("MOVIE", ignoreCase = true) -> "movie"
                mediaTypeHint.equals("SERIES", ignoreCase = true) -> "show"
                else -> "movie,show"
            }
            val searchReq = Request.Builder()
                .url("https://api.trakt.tv/search/$searchType?query=${Uri.encode(cleanTitle)}&limit=1")
                .header("Content-Type", "application/json")
                .header("trakt-api-version", "2")
                .header("trakt-api-key", clientId.trim())
                .build()

            var kind = ""
            var traktId = -1
            http.newCall(searchReq).execute().use { res ->
                if (!res.isSuccessful) return@use
                val arr = org.json.JSONArray(res.body?.string().orEmpty())
                if (arr.length() == 0) return@use
                val first = arr.getJSONObject(0)
                kind = first.optString("type", "")
                val obj = first.optJSONObject(kind) ?: return@use
                traktId = obj.optJSONObject("ids")?.optInt("trakt", -1) ?: -1
            }
            if (traktId <= 0 || (kind != "movie" && kind != "show")) return@runCatching false

            val payloadKey = if (kind == "movie") "movies" else "shows"
            val entry = JSONObject().put("ids", JSONObject().put("trakt", traktId))
            val body = JSONObject().put(payloadKey, org.json.JSONArray().put(entry)).toString()
            val endpoint = if (remove) "https://api.trakt.tv/sync/watchlist/remove" else "https://api.trakt.tv/sync/watchlist"
            val syncReq = Request.Builder()
                .url(endpoint)
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer ${accessToken.trim()}")
                .header("trakt-api-version", "2")
                .header("trakt-api-key", clientId.trim())
                .post(body.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            http.newCall(syncReq).execute().use { it.isSuccessful }
        }.getOrDefault(false)
    }

    /**
     * Fetches Trakt.tv community rating + top reviews sorted by likes (`/comments/likes`),
     * automatically filtering out spoiler comments unless [includeSpoilers] is true.
     */
    suspend fun fetchTraktReviewsAndRating(
        clientId: String,
        title: String,
        mediaTypeHint: String = "",
        includeSpoilers: Boolean = false
    ): MediaReviewsBundle? = withContext(Dispatchers.IO) {
        if (clientId.isBlank() || title.isBlank()) return@withContext null
        runCatching {
            val cleanTitle = TvDataProviders.normalizeWatchTitle(title).ifBlank { title.trim() }
            val searchType = when {
                mediaTypeHint.equals("MOVIE", ignoreCase = true) -> "movie"
                mediaTypeHint.equals("SERIES", ignoreCase = true) -> "show"
                else -> "movie,show"
            }
            val searchReq = Request.Builder()
                .url("https://api.trakt.tv/search/$searchType?query=${Uri.encode(cleanTitle)}&limit=1")
                .header("Content-Type", "application/json")
                .header("trakt-api-version", "2")
                .header("trakt-api-key", clientId.trim())
                .build()

            var kind = ""
            var slugOrId = ""
            http.newCall(searchReq).execute().use { res ->
                if (!res.isSuccessful) return@use
                val arr = org.json.JSONArray(res.body?.string().orEmpty())
                if (arr.length() == 0) return@use
                val first = arr.getJSONObject(0)
                kind = first.optString("type", "")
                val ids = first.optJSONObject(kind)?.optJSONObject("ids") ?: return@use
                slugOrId = ids.optString("slug", "").ifBlank { ids.optInt("trakt", -1).takeIf { it > 0 }?.toString().orEmpty() }
            }
            if (slugOrId.isBlank() || (kind != "movie" && kind != "show")) return@runCatching null
            val plural = if (kind == "movie") "movies" else "shows"

            var score: Double? = null
            var votes = 0
            runCatching {
                val ratReq = Request.Builder()
                    .url("https://api.trakt.tv/$plural/$slugOrId/ratings")
                    .header("Content-Type", "application/json")
                    .header("trakt-api-version", "2")
                    .header("trakt-api-key", clientId.trim())
                    .build()
                http.newCall(ratReq).execute().use { res ->
                    if (res.isSuccessful) {
                        val o = JSONObject(res.body?.string().orEmpty())
                        val r = o.optDouble("rating", -1.0)
                        if (r > 0.0) score = r
                        votes = o.optInt("votes", 0)
                    }
                }
            }

            var totalReviewCount = 0
            val reviews = runCatching {
                val comReq = Request.Builder()
                    .url("https://api.trakt.tv/$plural/$slugOrId/comments/likes?limit=30")
                    .header("Content-Type", "application/json")
                    .header("trakt-api-version", "2")
                    .header("trakt-api-key", clientId.trim())
                    .build()
                http.newCall(comReq).execute().use { res ->
                    if (!res.isSuccessful) return@use emptyList<MediaReview>()
                    totalReviewCount = res.header("X-Pagination-Item-Count")?.toIntOrNull() ?: 0
                    val arr = org.json.JSONArray(res.body?.string().orEmpty())
                    buildList {
                        for (i in 0 until arr.length()) {
                            val o = arr.getJSONObject(i)
                            val isSpoiler = o.optBoolean("spoiler", false)
                            if (isSpoiler && !includeSpoilers) continue
                            val text = o.optString("comment", "").trim()
                            if (text.length < 15) continue
                            val author = o.optJSONObject("user")?.optString("username", "")?.ifBlank { "Trakt Viewer" } ?: "Trakt Viewer"
                            val userRating = o.optInt("user_rating", -1).takeIf { it in 1..10 }
                            add(MediaReview(author = "@$author", text = text, rating = userRating, isSpoiler = isSpoiler, source = "Trakt"))
                            if (size >= 25) break
                        }
                    }
                }
            }.getOrDefault(emptyList())

            MediaReviewsBundle(
                communityScore = score,
                voteCount = votes,
                source = "Trakt",
                reviews = reviews,
                totalReviewCount = maxOf(totalReviewCount, reviews.size)
            )
        }.getOrNull()
    }

    /**
     * Sends a personal 1-10 rating (or removes it when rating <= 0) directly to Trakt.tv
     * (`POST /sync/ratings` or `/sync/ratings/remove`).
     */
    suspend fun syncTraktRating(
        accessToken: String,
        clientId: String,
        title: String,
        mediaTypeHint: String = "",
        rating: Int
    ): Boolean = withContext(Dispatchers.IO) {
        if (accessToken.isBlank() || clientId.isBlank() || title.isBlank()) return@withContext false
        runCatching {
            val cleanTitle = TvDataProviders.normalizeWatchTitle(title).ifBlank { title.trim() }
            val searchType = when {
                mediaTypeHint.equals("MOVIE", ignoreCase = true) -> "movie"
                mediaTypeHint.equals("SERIES", ignoreCase = true) -> "show"
                else -> "movie,show"
            }
            val searchReq = Request.Builder()
                .url("https://api.trakt.tv/search/$searchType?query=${Uri.encode(cleanTitle)}&limit=1")
                .header("Content-Type", "application/json")
                .header("trakt-api-version", "2")
                .header("trakt-api-key", clientId.trim())
                .build()

            var kind = ""
            var idsObj: JSONObject? = null
            http.newCall(searchReq).execute().use { res ->
                if (!res.isSuccessful) return@use
                val arr = org.json.JSONArray(res.body?.string().orEmpty())
                if (arr.length() == 0) return@use
                val first = arr.getJSONObject(0)
                kind = first.optString("type", "")
                idsObj = first.optJSONObject(kind)?.optJSONObject("ids")
            }
            if (idsObj == null || (kind != "movie" && kind != "show")) return@runCatching false

            val itemObj = JSONObject().put("ids", idsObj)
            val endpoint = if (rating in 1..10) {
                itemObj.put("rating", rating)
                "https://api.trakt.tv/sync/ratings"
            } else {
                "https://api.trakt.tv/sync/ratings/remove"
            }
            val key = if (kind == "movie") "movies" else "shows"
            val payload = JSONObject().put(key, org.json.JSONArray().put(itemObj))

            val syncReq = Request.Builder()
                .url(endpoint)
                .header("Content-Type", "application/json")
                .header("trakt-api-version", "2")
                .header("trakt-api-key", clientId.trim())
                .header("Authorization", "Bearer ${accessToken.trim()}")
                .post(payload.toString().toRequestBody("application/json".toMediaType()))
                .build()
            http.newCall(syncReq).execute().use { it.isSuccessful }
        }.getOrDefault(false)
    }

    /**
     * Fetches the list of season numbers (1..N) and the set of already-completed season numbers
     * for a TV show from Trakt.tv (`/shows/{id}/seasons` + `/shows/{id}/progress/watched`).
     */
    suspend fun fetchTraktShowSeasonsProgress(
        accessToken: String,
        clientId: String,
        title: String
    ): Pair<List<Int>, Set<Int>> = withContext(Dispatchers.IO) {
        if (clientId.isBlank() || title.isBlank()) return@withContext emptyList<Int>() to emptySet<Int>()
        runCatching<Pair<List<Int>, Set<Int>>> {
            val cleanTitle = TvDataProviders.normalizeWatchTitle(title).ifBlank { title.trim() }
            val searchReq = Request.Builder()
                .url("https://api.trakt.tv/search/show?query=${Uri.encode(cleanTitle)}&limit=1")
                .header("Content-Type", "application/json")
                .header("trakt-api-version", "2")
                .header("trakt-api-key", clientId.trim())
                .build()
            var slugOrId = ""
            http.newCall(searchReq).execute().use { res ->
                if (!res.isSuccessful) return@use
                val arr = org.json.JSONArray(res.body?.string().orEmpty())
                if (arr.length() == 0) return@use
                val ids = arr.getJSONObject(0).optJSONObject("show")?.optJSONObject("ids") ?: return@use
                slugOrId = ids.optString("slug", "").ifBlank { ids.optInt("trakt", -1).takeIf { it > 0 }?.toString().orEmpty() }
            }
            if (slugOrId.isBlank()) return@runCatching emptyList<Int>() to emptySet<Int>()

            val allSeasons = mutableListOf<Int>()
            val seasonsReq = Request.Builder()
                .url("https://api.trakt.tv/shows/$slugOrId/seasons")
                .header("Content-Type", "application/json")
                .header("trakt-api-version", "2")
                .header("trakt-api-key", clientId.trim())
                .build()
            http.newCall(seasonsReq).execute().use { res ->
                if (res.isSuccessful) {
                    val arr = org.json.JSONArray(res.body?.string().orEmpty())
                    for (i in 0 until arr.length()) {
                        val num = arr.getJSONObject(i).optInt("number", 0)
                        if (num > 0) allSeasons.add(num)
                    }
                }
            }

            val completedSeasons = mutableSetOf<Int>()
            if (accessToken.isNotBlank()) {
                val progReq = Request.Builder()
                    .url("https://api.trakt.tv/shows/$slugOrId/progress/watched?hidden=false&specials=false")
                    .header("Content-Type", "application/json")
                    .header("trakt-api-version", "2")
                    .header("trakt-api-key", clientId.trim())
                    .header("Authorization", "Bearer ${accessToken.trim()}")
                    .build()
                http.newCall(progReq).execute().use { res ->
                    if (res.isSuccessful) {
                        val o = JSONObject(res.body?.string().orEmpty())
                        val sArr = o.optJSONArray("seasons")
                        if (sArr != null) {
                            for (i in 0 until sArr.length()) {
                                val s = sArr.getJSONObject(i)
                                val num = s.optInt("number", 0)
                                val aired = s.optInt("aired", 0)
                                val completed = s.optInt("completed", 0)
                                if (num > 0 && aired > 0 && completed >= aired) {
                                    completedSeasons.add(num)
                                }
                            }
                        }
                    }
                }
            }
            allSeasons.distinct().sorted() to completedSeasons.toSet()
        }.getOrDefault(emptyList<Int>() to emptySet<Int>())
    }

    /**
     * Marks or unmarks a specific TV season (`seasonNumber`) as watched on Trakt.tv
     * via `POST /sync/history` or `/sync/history/remove`.
     */
    suspend fun syncTraktSeasonWatchedStatus(
        accessToken: String,
        clientId: String,
        title: String,
        seasonNumber: Int,
        markWatched: Boolean
    ): Boolean = withContext(Dispatchers.IO) {
        if (accessToken.isBlank() || clientId.isBlank() || title.isBlank() || seasonNumber <= 0) return@withContext false
        runCatching {
            val cleanTitle = TvDataProviders.normalizeWatchTitle(title).ifBlank { title.trim() }
            val searchReq = Request.Builder()
                .url("https://api.trakt.tv/search/show?query=${Uri.encode(cleanTitle)}&limit=1")
                .header("Content-Type", "application/json")
                .header("trakt-api-version", "2")
                .header("trakt-api-key", clientId.trim())
                .build()
            var idsObj: JSONObject? = null
            http.newCall(searchReq).execute().use { res ->
                if (!res.isSuccessful) return@use
                val arr = org.json.JSONArray(res.body?.string().orEmpty())
                if (arr.length() == 0) return@use
                idsObj = arr.getJSONObject(0).optJSONObject("show")?.optJSONObject("ids")
            }
            if (idsObj == null) return@runCatching false

            val seasonObj = JSONObject().put("number", seasonNumber)
            val showObj = JSONObject()
                .put("ids", idsObj)
                .put("seasons", org.json.JSONArray().put(seasonObj))
            val payload = JSONObject().put("shows", org.json.JSONArray().put(showObj))
            val endpoint = if (markWatched) "https://api.trakt.tv/sync/history" else "https://api.trakt.tv/sync/history/remove"

            val syncReq = Request.Builder()
                .url(endpoint)
                .header("Content-Type", "application/json")
                .header("trakt-api-version", "2")
                .header("trakt-api-key", clientId.trim())
                .header("Authorization", "Bearer ${accessToken.trim()}")
                .post(payload.toString().toRequestBody("application/json".toMediaType()))
                .build()
            http.newCall(syncReq).execute().use { it.isSuccessful }
        }.getOrDefault(false)
    }

    /**
     * Fetches the signed-in user's personal Trakt Watchlist (`/users/me/watchlist`),
     * which also automatically includes items synced from Reelgood's Trakt Two-Way Sync!
     */
    suspend fun fetchTraktAuthenticatedWatchlist(
        accessToken: String,
        clientId: String,
        fallbackPkg: String
    ): Result<List<MoviePick>> = withContext(Dispatchers.IO) {
        if (accessToken.isBlank() || clientId.isBlank()) return@withContext Result.success(emptyList())
        runCatching {
            val req = Request.Builder()
                .url("https://api.trakt.tv/users/me/watchlist?extended=full")
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer ${accessToken.trim()}")
                .header("trakt-api-version", "2")
                .header("trakt-api-key", clientId.trim())
                .build()
            http.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@use emptyList()
                val arr = org.json.JSONArray(res.body?.string().orEmpty())
                buildList {
                    for (i in 0 until arr.length()) {
                        val item = arr.getJSONObject(i)
                        val movie = item.optJSONObject("movie")
                        val show = item.optJSONObject("show")
                        val obj = movie ?: show ?: continue
                        val title = obj.optString("title", "").trim()
                        if (title.isBlank()) continue
                        val year = obj.optInt("year", 0).let { if (it > 0) it.toString() else "" }
                        val overview = obj.optString("overview", "").trim()
                        val genresArr = obj.optJSONArray("genres")
                        val genresStr = buildList {
                            if (genresArr != null) {
                                for (g in 0 until minOf(genresArr.length(), 2)) {
                                    val gn = genresArr.optString(g, "").trim()
                                    if (gn.isNotBlank()) add(gn.replaceFirstChar { it.uppercase() })
                                }
                            }
                        }.joinToString(" / ")
                        val mediaType = if (movie != null) "MOVIE" else "SERIES"
                        add(
                            MoviePick(
                                title = title,
                                year = year.ifBlank { if (mediaType == "MOVIE") "Movie" else "TV" },
                                genre = genresStr.ifBlank { "Trakt Watchlist" },
                                mediaType = mediaType,
                                platform = "Watchlist",
                                matchPct = 98L,
                                reason = "From your Trakt / Reelgood Watchlist",
                                actionPackage = fallbackPkg,
                                overview = overview
                            )
                        )
                    }
                }.distinctBy { "${it.mediaType}:${it.title.lowercase()}" }
            }
        }
    }

    /**
     * Legacy fallback: fetches public recently watched Movies & TV Shows by username + Client ID.
     */
    suspend fun fetchTraktRecentHistory(username: String, clientId: String): Result<List<String>> = withContext(Dispatchers.IO) {
        if (username.isBlank() || clientId.isBlank()) return@withContext Result.success(emptyList())
        runCatching {
            val url = "https://api.trakt.tv/users/${Uri.encode(username.trim())}/history?limit=15"
            val req = Request.Builder()
                .url(url)
                .header("Content-Type", "application/json")
                .header("trakt-api-version", "2")
                .header("trakt-api-key", clientId.trim())
                .build()
            http.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@use emptyList()
                val arr = org.json.JSONArray(res.body?.string().orEmpty())
                buildList {
                    for (i in 0 until arr.length()) {
                        val item = arr.getJSONObject(i)
                        val title = item.optJSONObject("movie")?.optString("title")
                            ?: item.optJSONObject("show")?.optString("title")
                            ?: ""
                        if (title.isNotBlank()) add(title)
                    }
                }.distinct()
            }
        }
    }

    /**
     * Starts TMDB phone-approval OAuth flow: user opens the returned URL on their phone
     * and taps Approve, then returns to the TV.
     */
    suspend fun startTmdbPhoneOAuth(tmdbAppKey: String): Result<TmdbAuthStart> = withContext(Dispatchers.IO) {
        if (tmdbAppKey.isBlank()) {
            return@withContext Result.failure(
                IllegalStateException("Add your app's TMDB Client Key in System → Location & Keys first to enable phone OAuth.")
            )
        }
        runCatching {
            val url = "https://api.themoviedb.org/3/authentication/token/new?api_key=${Uri.encode(tmdbAppKey.trim())}"
            val req = Request.Builder().url(url).build()
            http.newCall(req).execute().use { res ->
                val body = res.body?.string().orEmpty()
                if (!res.isSuccessful) throw IllegalStateException("TMDB token error ${res.code}")
                val token = JSONObject(body).optString("request_token", "")
                if (token.isBlank()) throw IllegalStateException("TMDB did not return a request_token")
                TmdbAuthStart(
                    requestToken = token,
                    approveUrl = "https://www.themoviedb.org/authenticate/$token"
                )
            }
        }
    }

    /**
     * Exchanges an approved TMDB request_token for a persistent user session_id.
     */
    suspend fun completeTmdbPhoneOAuth(tmdbAppKey: String, requestToken: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val url = "https://api.themoviedb.org/3/authentication/session/new?api_key=${Uri.encode(tmdbAppKey.trim())}"
            val payload = JSONObject().put("request_token", requestToken).toString()
            val req = Request.Builder()
                .url(url)
                .post(payload.toRequestBody("application/json".toMediaType()))
                .build()
            http.newCall(req).execute().use { res ->
                val body = res.body?.string().orEmpty()
                if (!res.isSuccessful) throw IllegalStateException("TMDB session error ${res.code} (did you tap Approve on your phone?)")
                val sid = JSONObject(body).optString("session_id", "")
                if (sid.isBlank()) throw IllegalStateException("No session_id returned")
                sid
            }
        }
    }

    /**
     * Fetches the authenticated user's personal TMDB Watchlist (Movies & TV Shows).
     */
    suspend fun fetchTmdbWatchlist(
        tmdbAppKey: String,
        sessionId: String,
        fallbackPkg: String
    ): Result<List<MoviePick>> = withContext(Dispatchers.IO) {
        runCatching {
            val acctUrl = "https://api.themoviedb.org/3/account?api_key=${Uri.encode(tmdbAppKey)}&session_id=${Uri.encode(sessionId)}"
            val accountId = http.newCall(Request.Builder().url(acctUrl).build()).execute().use { res ->
                if (!res.isSuccessful) throw IllegalStateException("TMDB account error ${res.code}")
                JSONObject(res.body?.string().orEmpty()).optInt("id", 0)
            }
            if (accountId == 0) return@runCatching emptyList()

            fun queryKind(kind: String, mediaType: String): List<MoviePick> {
                val u = "https://api.themoviedb.org/3/account/$accountId/watchlist/$kind?api_key=${Uri.encode(tmdbAppKey)}&session_id=${Uri.encode(sessionId)}"
                return http.newCall(Request.Builder().url(u).build()).execute().use { res ->
                    if (!res.isSuccessful) return@use emptyList()
                    val arr = JSONObject(res.body?.string().orEmpty()).optJSONArray("results") ?: return@use emptyList()
                    buildList {
                        for (i in 0 until minOf(arr.length(), 10)) {
                            val o = arr.getJSONObject(i)
                            val title = (if (mediaType == "MOVIE") o.optString("title") else o.optString("name")).trim()
                            if (title.isBlank()) continue
                            val date = if (mediaType == "MOVIE") o.optString("release_date") else o.optString("first_air_date")
                            val img = o.optString("backdrop_path", "").ifBlank { o.optString("poster_path", "") }
                            val overview = o.optString("overview", "").trim()
                            add(
                                MoviePick(
                                    title = title,
                                    year = date.take(4).ifBlank { mediaType },
                                    genre = "Your TMDB Watchlist",
                                    mediaType = mediaType,
                                    platform = "Watchlist",
                                    matchPct = 99L,
                                    reason = "From your personal TMDB Watchlist",
                                    actionPackage = fallbackPkg,
                                    posterUrl = if (img.isNotBlank()) "https://image.tmdb.org/t/p/w780$img" else "",
                                    overview = overview
                                )
                            )
                        }
                    }
                }
            }
            queryKind("movies", "MOVIE") + queryKind("tv", "SERIES")
        }
    }
}
