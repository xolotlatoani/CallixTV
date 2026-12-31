package com.blood.tvlauncher

import android.accounts.AccountManager
import android.annotation.SuppressLint
import android.app.ActivityManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.location.Geocoder
import android.location.LocationManager
import android.net.Uri
import android.os.Environment
import android.os.StatFs
import android.provider.CalendarContract
import android.provider.Settings
import android.util.Log
import androidx.tvprovider.media.tv.TvContractCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

class LauncherPrefs(context: Context) {
    private val prefs = context.getSharedPreferences(PrefKeys.PREFS_FILE_NAME, Context.MODE_PRIVATE)

    private fun profileKey(base: String, email: String = getActiveProfileEmail()): String {
        val clean = email.trim().lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "_")
        return if (clean.isBlank() || clean == PrefKeys.LOCAL_PROFILE_KEY_SUFFIX) base else "${base}_$clean"
    }

    fun getActiveProfileEmail(): String = prefs.getString(PrefKeys.ACTIVE_PROFILE_EMAIL, "") ?: ""
    fun setActiveProfileEmail(email: String) = prefs.edit().putString(PrefKeys.ACTIVE_PROFILE_EMAIL, email.trim()).apply()

    // Unique per Google profile (falls back to legacy global key for the primary profile if unset)
    fun getGeminiApiKey(email: String = getActiveProfileEmail()): String {
        val scoped = prefs.getString(profileKey(PrefKeys.GEMINI_API_KEY, email), "").orEmpty()
        if (scoped.isNotBlank()) return scoped
        val linked = getLinkedGoogleEmail()
        if (linked.isBlank() || linked.equals(email, ignoreCase = true)) {
            return prefs.getString(PrefKeys.GEMINI_API_KEY, "") ?: ""
        }
        return ""
    }
    fun setGeminiApiKey(key: String, email: String = getActiveProfileEmail()) {
        prefs.edit().putString(profileKey(PrefKeys.GEMINI_API_KEY, email), key.trim()).apply()
    }

    // Shared / generic across all profiles on the TV
    fun getTmdbApiKey(): String = prefs.getString(PrefKeys.TMDB_API_KEY, "") ?: ""
    fun setTmdbApiKey(key: String) = prefs.edit().putString(PrefKeys.TMDB_API_KEY, key.trim()).apply()

    fun getTmdbSessionId(): String = prefs.getString(PrefKeys.TMDB_SESSION_ID, "") ?: ""
    fun setTmdbSessionId(sid: String) = prefs.edit().putString(PrefKeys.TMDB_SESSION_ID, sid.trim()).apply()

    // Optional per-profile Trakt.tv cross-platform watch history sync (unique per user via OAuth Device Login!)
    fun getTraktUsername(email: String = getActiveProfileEmail()): String =
        prefs.getString(profileKey(PrefKeys.TRAKT_USERNAME, email), "").orEmpty()
    fun setTraktUsername(user: String, email: String = getActiveProfileEmail()) =
        prefs.edit().putString(profileKey(PrefKeys.TRAKT_USERNAME, email), user.trim()).apply()

    fun getTraktAccessToken(email: String = getActiveProfileEmail()): String =
        prefs.getString(profileKey(PrefKeys.TRAKT_ACCESS_TOKEN, email), "").orEmpty()
    fun setTraktAccessToken(token: String, email: String = getActiveProfileEmail()) =
        prefs.edit().putString(profileKey(PrefKeys.TRAKT_ACCESS_TOKEN, email), token.trim()).apply()

    fun getTraktRefreshToken(email: String = getActiveProfileEmail()): String =
        prefs.getString(profileKey(PrefKeys.TRAKT_REFRESH_TOKEN, email), "").orEmpty()
    fun setTraktRefreshToken(token: String, email: String = getActiveProfileEmail()) =
        prefs.edit().putString(profileKey(PrefKeys.TRAKT_REFRESH_TOKEN, email), token.trim()).apply()

    fun clearTraktAuth(email: String = getActiveProfileEmail()) {
        prefs.edit()
            .remove(profileKey(PrefKeys.TRAKT_ACCESS_TOKEN, email))
            .remove(profileKey(PrefKeys.TRAKT_REFRESH_TOKEN, email))
            .remove(profileKey(PrefKeys.TRAKT_USERNAME, email))
            .apply()
    }

    fun getTraktClientId(email: String = getActiveProfileEmail()): String {
        val builtIn = BuildConfig.TRAKT_CLIENT_ID.trim()
        if (builtIn.isNotBlank()) return builtIn
        val scoped = prefs.getString(profileKey(PrefKeys.TRAKT_CLIENT_ID, email), "").orEmpty()
        if (scoped.isNotBlank()) return scoped
        val globalSaved = prefs.getString(PrefKeys.TRAKT_APP_CLIENT_ID, "").orEmpty()
        if (globalSaved.isNotBlank()) return globalSaved
        val linked = getLinkedGoogleEmail()
        if (linked.isBlank() || linked.equals(email, ignoreCase = true)) {
            return prefs.getString(PrefKeys.TRAKT_CLIENT_ID, "") ?: ""
        }
        return ""
    }
    fun setTraktClientId(id: String, email: String = getActiveProfileEmail()) =
        prefs.edit()
            .putString(profileKey(PrefKeys.TRAKT_CLIENT_ID, email), id.trim())
            .putString(PrefKeys.TRAKT_APP_CLIENT_ID, id.trim())
            .apply()

    fun hasTraktAppCredentials(): Boolean =
        getTraktClientId().isNotBlank()

    fun isTraktLinked(email: String = getActiveProfileEmail()): Boolean =
        getTraktAccessToken(email).isNotBlank() ||
            (getTraktUsername(email).isNotBlank() && getTraktClientId(email).isNotBlank())

    // Trailer launch cooldown + title memory so MediaCaptureService never records preview trailers in Continue Watching
    fun markTrailerLaunched(title: String = "") {
        prefs.edit()
            .putLong(PrefKeys.LAST_TRAILER_LAUNCH_MS, System.currentTimeMillis())
            .putString(PrefKeys.LAST_TRAILER_TITLE, TvDataProviders.normalizeWatchTitle(title))
            .apply()
    }
    fun getLastTrailerTitle(): String = prefs.getString(PrefKeys.LAST_TRAILER_TITLE, "").orEmpty()
    fun isWithinTrailerWindow(windowMs: Long = TimeUnit.MINUTES.toMillis(WatchThresholds.TRAILER_LAUNCH_COOLDOWN_MINUTES)): Boolean {
        val ts = prefs.getLong(PrefKeys.LAST_TRAILER_LAUNCH_MS, 0L)
        return ts > 0L && (System.currentTimeMillis() - ts) in 0L..windowMs
    }

    // Per-profile Already Watched history (used to refine Gemini taste & avoid re-recommending watched titles)
    fun getWatchedTitles(email: String = getActiveProfileEmail()): List<String> {
        val raw = prefs.getString(profileKey(PrefKeys.WATCHED_TITLES, email), "[]") ?: "[]"
        return runCatching {
            val arr = org.json.JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val t = arr.optString(i, "").trim()
                    if (t.isNotBlank()) add(t)
                }
            }
        }.getOrDefault(emptyList())
    }

    fun isTitleWatched(title: String, email: String = getActiveProfileEmail()): Boolean =
        getWatchedTitles(email).any { it.equals(title.trim(), ignoreCase = true) }

    fun markTitleWatched(title: String, email: String = getActiveProfileEmail()) {
        val clean = title.trim()
        if (clean.isBlank()) return
        val next = (listOf(clean) + getWatchedTitles(email).filterNot { it.equals(clean, ignoreCase = true) }).take(60)
        val arr = org.json.JSONArray()
        next.forEach { arr.put(it) }
        prefs.edit().putString(profileKey(PrefKeys.WATCHED_TITLES, email), arr.toString()).apply()
        removeSavedWatchNext(clean, email)
    }

    fun unmarkTitleWatched(title: String, email: String = getActiveProfileEmail()) {
        val next = getWatchedTitles(email).filterNot { it.equals(title.trim(), ignoreCase = true) }
        val arr = org.json.JSONArray()
        next.forEach { arr.put(it) }
        prefs.edit().putString(profileKey(PrefKeys.WATCHED_TITLES, email), arr.toString()).apply()
    }

    // Cached full Trakt.tv watched library per profile (prevents cold-start race with Gemini & modal "Watched" badge!)
    fun getCachedTraktWatchedTitles(email: String = getActiveProfileEmail()): List<String> {
        val raw = prefs.getString(profileKey(PrefKeys.TRAKT_WATCHED_CACHE, email), "[]") ?: "[]"
        return runCatching {
            val arr = org.json.JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val t = arr.optString(i, "").trim()
                    if (t.isNotBlank()) add(t)
                }
            }
        }.getOrDefault(emptyList())
    }

    fun setCachedTraktWatchedTitles(titles: List<String>, email: String = getActiveProfileEmail()) {
        val arr = org.json.JSONArray()
        titles.distinct().take(1500).forEach { arr.put(it) }
        prefs.edit().putString(profileKey(PrefKeys.TRAKT_WATCHED_CACHE, email), arr.toString()).apply()
    }

    // Per-profile Watch Later / Watchlist (two-way synced with Trakt.tv /sync/watchlist!)
    fun getWatchlistPicks(email: String = getActiveProfileEmail()): List<MoviePick> {
        val raw = prefs.getString(profileKey(PrefKeys.WATCHLIST_PICKS, email), "[]") ?: "[]"
        return runCatching {
            val arr = org.json.JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val title = o.optString("title", "").trim()
                    if (title.isBlank()) continue
                    add(
                        MoviePick(
                            title = title,
                            year = o.optString("year", ""),
                            genre = o.optString("genre", "Watch Later"),
                            mediaType = o.optString("media_type", "MOVIE"),
                            platform = o.optString("platform", "Watchlist"),
                            matchPct = o.optLong("match_pct", 98L),
                            reason = o.optString("reason", "Saved to your Watch Later list"),
                            actionPackage = o.optString("action_package", ""),
                            posterUrl = o.optString("poster_url", ""),
                            overview = o.optString("overview", ""),
                            accessType = o.optString("access_type", "")
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun isTitleInWatchlist(title: String, email: String = getActiveProfileEmail()): Boolean {
        val target = TvDataProviders.normalizeWatchTitle(title)
        return getWatchlistPicks(email).any {
            it.title.equals(title.trim(), ignoreCase = true) ||
                (target.isNotBlank() && TvDataProviders.normalizeWatchTitle(it.title) == target)
        }
    }

    fun addTitleToWatchlist(pick: MoviePick, email: String = getActiveProfileEmail()) {
        val target = TvDataProviders.normalizeWatchTitle(pick.title)
        if (target.isBlank()) return
        val existing = getWatchlistPicks(email).filterNot {
            TvDataProviders.normalizeWatchTitle(it.title) == target
        }
        saveWatchlistPicks((listOf(pick.copy(reason = "Saved to Watch Later • Trakt Sync")) + existing).take(40), email)
    }

    fun removeTitleFromWatchlist(title: String, email: String = getActiveProfileEmail()) {
        val target = TvDataProviders.normalizeWatchTitle(title)
        val next = getWatchlistPicks(email).filterNot {
            it.title.equals(title.trim(), ignoreCase = true) ||
                (target.isNotBlank() && TvDataProviders.normalizeWatchTitle(it.title) == target)
        }
        saveWatchlistPicks(next, email)
    }

    private fun saveWatchlistPicks(items: List<MoviePick>, email: String = getActiveProfileEmail()) {
        val arr = org.json.JSONArray()
        for (p in items) {
            arr.put(
                JSONObject()
                    .put("title", p.title)
                    .put("year", p.year)
                    .put("genre", p.genre)
                    .put("media_type", p.mediaType)
                    .put("platform", p.platform)
                    .put("match_pct", p.matchPct)
                    .put("reason", p.reason)
                    .put("action_package", p.actionPackage)
                    .put("poster_url", p.posterUrl)
                    .put("overview", p.overview)
                    .put("access_type", p.accessType)
            )
        }
        prefs.edit().putString(profileKey(PrefKeys.WATCHLIST_PICKS, email), arr.toString()).apply()
    }

    fun getCityOverride(): String = prefs.getString(PrefKeys.CITY_OVERRIDE, "") ?: ""
    fun setCityOverride(city: String) = prefs.edit().putString(PrefKeys.CITY_OVERRIDE, city.trim()).apply()

    fun getCustomProfileName(): String = prefs.getString(PrefKeys.CUSTOM_PROFILE_NAME, PrefKeys.DEFAULT_PROFILE_NAME) ?: PrefKeys.DEFAULT_PROFILE_NAME
    fun setCustomProfileName(name: String) = prefs.edit().putString(PrefKeys.CUSTOM_PROFILE_NAME, name.trim()).apply()

    fun getLinkedGoogleEmail(): String = prefs.getString(PrefKeys.LINKED_GOOGLE_EMAIL, "") ?: ""
    fun setLinkedGoogleEmail(email: String) = prefs.edit().putString(PrefKeys.LINKED_GOOGLE_EMAIL, email.trim()).apply()

    // Cached real first name (given_name) fetched from the user's Google Account (per email)
    fun getCachedGoogleFirstName(email: String): String =
        prefs.getString(profileKey(PrefKeys.GOOGLE_GIVEN_NAME, email), "").orEmpty()
    fun setCachedGoogleFirstName(email: String, firstName: String) {
        val clean = firstName.trim()
        if (clean.isNotBlank()) {
            prefs.edit().putString(profileKey(PrefKeys.GOOGLE_GIVEN_NAME, email), clean).apply()
        }
    }

    fun getTheme(): LauncherTheme {
        val raw = prefs.getString(PrefKeys.THEME_NAME, LauncherTheme.STOCK_FUTURE.name)
        return runCatching { LauncherTheme.valueOf(raw ?: "") }.getOrDefault(LauncherTheme.STOCK_FUTURE)
    }

    fun setTheme(theme: LauncherTheme) = prefs.edit().putString(PrefKeys.THEME_NAME, theme.name).apply()

    fun getBackgroundMode(): BackgroundMode {
        val raw = prefs.getString(PrefKeys.BACKGROUND_MODE, BackgroundMode.LIVE_WEATHER.name)
        return runCatching { BackgroundMode.valueOf(raw ?: "") }.getOrDefault(BackgroundMode.LIVE_WEATHER)
    }
    fun setBackgroundMode(mode: BackgroundMode) = prefs.edit().putString(PrefKeys.BACKGROUND_MODE, mode.name).apply()

    fun getAllowReviewSpoilers(): Boolean = prefs.getBoolean(PrefKeys.ALLOW_REVIEW_SPOILERS, false)
    fun setAllowReviewSpoilers(allow: Boolean) = prefs.edit().putBoolean(PrefKeys.ALLOW_REVIEW_SPOILERS, allow).apply()

    fun getGeminiModelId(): String {
        val raw = prefs.getString(PrefKeys.GEMINI_MODEL_ID, "").orEmpty().trim()
        if (raw.isNotBlank()) return raw
        // Migrate legacy enum-based preference if present
        return when (prefs.getString(PrefKeys.LEGACY_GEMINI_MODEL_OPTION, "")) {
            "FLASH_25" -> "gemini-2.5-flash"
            "PRO_25" -> "gemini-2.5-pro"
            else -> GeminiModelOption.DEFAULT.modelId
        }
    }
    fun setGeminiModelId(modelId: String) = prefs.edit().putString(PrefKeys.GEMINI_MODEL_ID, modelId.trim()).apply()

    fun getReasoningEffort(): ReasoningEffort {
        val raw = prefs.getString(PrefKeys.GEMINI_REASONING_EFFORT, ReasoningEffort.AUTO.name)
        return runCatching { ReasoningEffort.valueOf(raw ?: "") }.getOrDefault(ReasoningEffort.AUTO)
    }
    fun setReasoningEffort(effort: ReasoningEffort) = prefs.edit().putString(PrefKeys.GEMINI_REASONING_EFFORT, effort.name).apply()

    fun getCachedGeminiModels(): List<GeminiModelOption> {
        val raw = prefs.getString(PrefKeys.CACHED_GEMINI_MODELS, PrefKeys.EMPTY_JSON_ARRAY) ?: PrefKeys.EMPTY_JSON_ARRAY
        return runCatching {
            val arr = org.json.JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val id = o.optString("id", "").trim()
                    if (id.isNotBlank()) {
                        add(
                            GeminiModelOption(
                                modelId = id,
                                displayName = o.optString("name", id),
                                subtitle = o.optString("subtitle", "")
                            )
                        )
                    }
                }
            }
        }.getOrDefault(emptyList())
    }

    fun setCachedGeminiModels(models: List<GeminiModelOption>) {
        val arr = org.json.JSONArray()
        for (m in models) {
            arr.put(
                JSONObject()
                    .put("id", m.modelId)
                    .put("name", m.displayName)
                    .put("subtitle", m.subtitle)
            )
        }
        prefs.edit().putString(PrefKeys.CACHED_GEMINI_MODELS, arr.toString()).apply()
    }

    // Per-profile cached Gemini Viewer Persona so the profile bio is populated immediately on launch
    fun getCachedGeminiPersona(email: String = getActiveProfileEmail()): GeminiViewerPersona {
        val raw = prefs.getString(profileKey(PrefKeys.CACHED_GEMINI_PERSONA, email), "").orEmpty()
        if (raw.isBlank()) return GeminiViewerPersona()
        return runCatching {
            val o = JSONObject(raw)
            GeminiViewerPersona(
                archetype = o.optString("archetype", ""),
                summary = o.optString("summary", ""),
                tonightPlan = o.optString("tonight_plan", ""),
                heroTitle = o.optString("hero_title", ""),
                heroSubtitle = o.optString("hero_subtitle", "")
            )
        }.getOrDefault(GeminiViewerPersona())
    }

    fun setCachedGeminiPersona(persona: GeminiViewerPersona, email: String = getActiveProfileEmail()) {
        if (persona.summary.isBlank() && persona.archetype.isBlank()) return
        val o = JSONObject()
            .put("archetype", persona.archetype)
            .put("summary", persona.summary)
            .put("tonight_plan", persona.tonightPlan)
            .put("hero_title", persona.heroTitle)
            .put("hero_subtitle", persona.heroSubtitle)
        prefs.edit().putString(profileKey(PrefKeys.CACHED_GEMINI_PERSONA, email), o.toString()).apply()
    }

    // Per-profile cached Gemini picks & brief cards so switching profiles is instant and never re-calls Gemini automatically
    fun getCachedGeminiPicks(email: String = getActiveProfileEmail()): List<MoviePick> {
        val raw = prefs.getString(profileKey(PrefKeys.CACHED_GEMINI_PICKS, email), "[]") ?: "[]"
        return runCatching {
            val arr = org.json.JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val title = o.optString("title", "").trim()
                    if (title.isBlank()) continue
                    add(
                        MoviePick(
                            title = title,
                            year = o.optString("year", ""),
                            genre = o.optString("genre", ""),
                            mediaType = o.optString("media_type", "MOVIE"),
                            platform = o.optString("platform", ""),
                            matchPct = o.optLong("match_pct", 92L),
                            reason = o.optString("reason", ""),
                            actionPackage = o.optString("action_package", ""),
                            posterUrl = o.optString("poster_url", ""),
                            overview = o.optString("overview", ""),
                            accessType = o.optString("access_type", "")
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun setCachedGeminiPicks(picks: List<MoviePick>, email: String = getActiveProfileEmail()) {
        val arr = org.json.JSONArray()
        for (p in picks.take(30)) {
            arr.put(
                JSONObject()
                    .put("title", p.title)
                    .put("year", p.year)
                    .put("genre", p.genre)
                    .put("media_type", p.mediaType)
                    .put("platform", p.platform)
                    .put("match_pct", p.matchPct)
                    .put("reason", p.reason)
                    .put("action_package", p.actionPackage)
                    .put("poster_url", p.posterUrl)
                    .put("overview", p.overview)
                    .put("access_type", p.accessType)
            )
        }
        prefs.edit().putString(profileKey(PrefKeys.CACHED_GEMINI_PICKS, email), arr.toString()).apply()
    }

    fun getCachedGeminiCards(email: String = getActiveProfileEmail()): List<InsightCard> {
        val raw = prefs.getString(profileKey(PrefKeys.CACHED_GEMINI_CARDS, email), "[]") ?: "[]"
        return runCatching {
            val arr = org.json.JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        InsightCard(
                            tag = o.optString("tag", "✦ AI"),
                            title = o.optString("title", ""),
                            body = o.optString("body", ""),
                            actionPackage = o.optString("action_package", "")
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun setCachedGeminiCards(cards: List<InsightCard>, email: String = getActiveProfileEmail()) {
        val arr = org.json.JSONArray()
        for (c in cards.take(12)) {
            arr.put(
                JSONObject()
                    .put("tag", c.tag)
                    .put("title", c.title)
                    .put("body", c.body)
                    .put("action_package", c.actionPackage)
            )
        }
        prefs.edit().putString(profileKey(PrefKeys.CACHED_GEMINI_CARDS, email), arr.toString()).apply()
    }

    fun getPinnedPackages(): Set<String> = prefs.getStringSet(PrefKeys.PINNED_PACKAGES, emptySet()) ?: emptySet()

    fun togglePinned(pkg: String) {
        val next = getPinnedPackages().toMutableSet()
        if (next.contains(pkg)) next.remove(pkg) else next.add(pkg)
        prefs.edit().putStringSet(PrefKeys.PINNED_PACKAGES, next).apply()
    }

    fun getLaunchCount(pkg: String): Long = prefs.getLong("${PrefKeys.LAUNCH_COUNT_PREFIX}$pkg", 0L)
    fun recordLaunch(pkg: String) {
        prefs.edit().putLong("${PrefKeys.LAUNCH_COUNT_PREFIX}$pkg", getLaunchCount(pkg) + 1L).apply()
    }

    fun getSavedWatchNext(email: String = getActiveProfileEmail()): List<WatchNextItem> {
        val k = profileKey(PrefKeys.SAVED_WATCH_NEXT, email)
        val raw = prefs.getString(k, null)
            ?: if (getLinkedGoogleEmail().isBlank() || getLinkedGoogleEmail().equals(email, ignoreCase = true)) {
                prefs.getString(PrefKeys.SAVED_WATCH_NEXT, PrefKeys.EMPTY_JSON_ARRAY) ?: PrefKeys.EMPTY_JSON_ARRAY
            } else PrefKeys.EMPTY_JSON_ARRAY
        val parsed = runCatching {
            val arr = org.json.JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        WatchNextItem(
                            id = o.optString("id", "saved_$i"),
                            title = o.optString("title", "Untitled"),
                            subtitle = o.optString("subtitle", ""),
                            appPackage = o.optString("app_package", ""),
                            intentUri = o.optString("intent_uri", ""),
                            posterUri = o.optString("poster_uri", ""),
                            progressPct = o.optLong("progress_pct", 15L),
                            lastEngagedMs = o.optLong("last_engaged_ms", System.currentTimeMillis())
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
        val watched = getWatchedTitles(email).map { TvDataProviders.normalizeWatchTitle(it) }.toSet()
        return TvDataProviders.deduplicateWatchNext(parsed, watched)
    }

    fun addSavedWatchNext(item: WatchNextItem, email: String = getActiveProfileEmail()) {
        if (TvDataProviders.isTrailerTitle(item.title, item.subtitle)) return
        val newKey = TvDataProviders.normalizeWatchTitle(item.title)
        if (newKey.isBlank()) return
        val existingList = getSavedWatchNext(email)
        val existingMatch = existingList.firstOrNull { TvDataProviders.normalizeWatchTitle(it.title) == newKey }
        val mergedItem = if (existingMatch != null) {
            item.copy(
                posterUri = item.posterUri.ifBlank { existingMatch.posterUri },
                intentUri = item.intentUri.ifBlank { existingMatch.intentUri },
                appPackage = item.appPackage.ifBlank { existingMatch.appPackage }
            )
        } else {
            item
        }
        val current = existingList
            .filterNot { TvDataProviders.normalizeWatchTitle(it.title) == newKey }
            .toMutableList()
        current.add(0, mergedItem)
        saveWatchNextList(current.take(12), email)
    }

    fun removeSavedWatchNext(title: String, email: String = getActiveProfileEmail()) {
        val targetKey = TvDataProviders.normalizeWatchTitle(title)
        val next = getSavedWatchNext(email).filterNot {
            it.title.equals(title, ignoreCase = true) ||
                (targetKey.isNotBlank() && TvDataProviders.normalizeWatchTitle(it.title) == targetKey)
        }
        saveWatchNextList(next, email)
    }

    private fun saveWatchNextList(items: List<WatchNextItem>, email: String = getActiveProfileEmail()) {
        val arr = org.json.JSONArray()
        for (w in items) {
            arr.put(
                JSONObject()
                    .put("id", w.id)
                    .put("title", w.title)
                    .put("subtitle", w.subtitle)
                    .put("app_package", w.appPackage)
                    .put("intent_uri", w.intentUri)
                    .put("poster_uri", w.posterUri)
                    .put("progress_pct", w.progressPct)
                    .put("last_engaged_ms", w.lastEngagedMs)
            )
        }
        prefs.edit().putString(profileKey(PrefKeys.SAVED_WATCH_NEXT, email), arr.toString()).apply()
    }

    // Shared IPTV / M3U8 playlists (auto-indexed across the TV) + Phone-cast stream history
    fun getIptvPlaylists(): List<IptvPlaylistSource> {
        val raw = prefs.getString(PrefKeys.IPTV_PLAYLISTS, null) ?: return IptvManager.DEFAULT_PUBLIC_PLAYLISTS
        return runCatching {
            val arr = org.json.JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val url = o.optString("url", "").trim()
                    if (url.isNotBlank()) {
                        add(
                            IptvPlaylistSource(
                                name = o.optString("name", "Custom Playlist"),
                                url = url,
                                enabled = o.optBoolean("enabled", true),
                                countryCode = o.optString("country_code", "")
                            )
                        )
                    }
                }
            }
        }.getOrDefault(IptvManager.DEFAULT_PUBLIC_PLAYLISTS)
    }

    fun setIptvPlaylists(playlists: List<IptvPlaylistSource>) {
        val arr = org.json.JSONArray()
        for (p in playlists) {
            arr.put(
                JSONObject()
                    .put("name", p.name)
                    .put("url", p.url)
                    .put("enabled", p.enabled)
                    .put("country_code", p.countryCode)
            )
        }
        prefs.edit().putString(PrefKeys.IPTV_PLAYLISTS, arr.toString()).apply()
    }

    fun addIptvPlaylist(name: String, url: String) {
        val cleanUrl = url.trim()
        if (cleanUrl.isBlank()) return
        val cleanName = name.trim().ifBlank {
            cleanUrl.substringAfterLast('/').substringBefore('?').ifBlank { "Custom Playlist" }
        }
        val existing = getIptvPlaylists().filterNot { it.url.equals(cleanUrl, ignoreCase = true) }
        setIptvPlaylists(listOf(IptvPlaylistSource(cleanName, cleanUrl, true)) + existing)
    }

    fun getCastIptvStreams(): List<IptvChannel> {
        val raw = prefs.getString(PrefKeys.IPTV_CAST_STREAMS, PrefKeys.EMPTY_JSON_ARRAY) ?: PrefKeys.EMPTY_JSON_ARRAY
        return runCatching {
            val arr = org.json.JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val url = o.optString("url", "").trim()
                    if (url.isNotBlank()) {
                        add(
                            IptvChannel(
                                id = o.optString("id", "cast_$i"),
                                name = o.optString("name", "Cast Stream"),
                                streamUrl = url,
                                logoUrl = o.optString("logo", ""),
                                group = IptvChannel.CAST_GROUP,
                                sourceName = "Phone Cast",
                                isCastFromPhone = true
                            )
                        )
                    }
                }
            }
        }.getOrDefault(emptyList())
    }

    fun saveCastIptvStream(title: String, streamUrl: String): IptvChannel {
        val cleanUrl = streamUrl.trim()
        val cleanTitle = title.trim().ifBlank {
            cleanUrl.substringAfterLast('/').substringBefore('?').ifBlank { "Cast Live Stream" }
        }
        val ch = IptvChannel(
            id = "cast_${System.currentTimeMillis()}",
            name = cleanTitle,
            streamUrl = cleanUrl,
            group = IptvChannel.CAST_GROUP,
            sourceName = "Phone Cast",
            isCastFromPhone = true
        )
        val merged = (listOf(ch) + getCastIptvStreams().filterNot { it.streamUrl == cleanUrl }).take(25)
        val arr = org.json.JSONArray()
        for (c in merged) {
            arr.put(
                JSONObject()
                    .put("id", c.id)
                    .put("name", c.name)
                    .put("url", c.streamUrl)
                    .put("logo", c.logoUrl)
            )
        }
        prefs.edit().putString(PrefKeys.IPTV_CAST_STREAMS, arr.toString()).apply()
        return ch
    }
}

