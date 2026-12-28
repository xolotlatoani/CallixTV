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

object YouTubeAndOAuth {
    private val http = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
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
        if (email.isBlank() || email == "tv.local") return@withContext null
        runCatching {
            val am = AccountManager.get(context)
            val acct = am.getAccountsByType("com.google")
                .firstOrNull { it.name.equals(email, ignoreCase = true) }
                ?: return@withContext null
            val scope = "oauth2:https://www.googleapis.com/auth/userinfo.profile"
            val future = if (activity != null) {
                am.getAuthToken(acct, scope, null, activity, null, null)
            } else {
                am.getAuthToken(acct, scope, null, false, null, null)
            }
            val token = future.result?.getString(AccountManager.KEY_AUTHTOKEN)
            if (token.isNullOrBlank()) return@withContext null

            val req = Request.Builder()
                .url("https://www.googleapis.com/oauth2/v3/userinfo")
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
        if (email.isBlank() || email == "tv.local") {
            return@withContext null to "Link your TV Google Account first."
        }
        runCatching {
            val am = AccountManager.get(context)
            val acct = am.getAccountsByType("com.google")
                .firstOrNull { it.name.equals(email, ignoreCase = true) }
                ?: return@withContext null to "Google account $email not found on TV."
            val scope = "oauth2:https://www.googleapis.com/auth/youtube.readonly"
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
     * Fetches cross-platform recently watched Movies & TV Shows from a user's Trakt.tv profile
     * (when they link their Trakt username & Client ID via Phone Setup).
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
