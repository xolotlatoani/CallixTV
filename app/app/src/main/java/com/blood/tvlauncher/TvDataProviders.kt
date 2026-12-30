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


object TvDataProviders {
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    private val streamingKeywords = listOf(
        "youtube.tv", "youtube.tvunplugged", "netflix", "hulu", "disney", "peacock",
        "crunchyroll", "amazonvideo", "wbd.stream", "plex", "kodi", "twitch", "reelgood", "tubi", "pluto"
    )
    private val musicKeywords = listOf("tvmusic", "spotify", "pandora", "tidal", "soundcloud", "music")

    private fun resolveProfileDisplayName(email: String, prefs: LauncherPrefs): String {
        val cached = prefs.getCachedGoogleFirstName(email)
        if (cached.isNotBlank()) return cached
        val localPart = email.substringBefore("@")
        val tokens = localPart.split('.', '_', '-').filter { it.isNotBlank() }
        // Prefer an alphabetic name token (e.g. "juan" from "t3n0r10.juan") until Google userinfo loads
        val alphaToken = tokens.firstOrNull { it.length >= 2 && it.all { ch -> ch.isLetter() } }
        val chosen = alphaToken ?: tokens.firstOrNull() ?: localPart
        return chosen.replaceFirstChar { it.uppercase() }
    }

    fun loadProfiles(context: Context, prefs: LauncherPrefs): List<ProfileInfo> {
        val found = mutableListOf<ProfileInfo>()
        runCatching {
            val am = AccountManager.get(context)
            val accounts = am.getAccountsByType("com.google")
            for (acct in accounts) {
                val display = resolveProfileDisplayName(acct.name, prefs)
                found.add(ProfileInfo(name = display, email = acct.name, isGoogleAccount = true))
            }
        }.onFailure { err ->
            Log.w("TvDataProviders", "AccountManager lookup failed: ${err.message}")
        }
        val linked = prefs.getLinkedGoogleEmail()
        if (linked.isNotBlank() && found.none { it.email.equals(linked, ignoreCase = true) }) {
            val display = resolveProfileDisplayName(linked, prefs)
            found.add(0, ProfileInfo(name = display, email = linked, isGoogleAccount = true))
        }
        if (found.isEmpty()) {
            found.add(ProfileInfo(name = prefs.getCustomProfileName(), email = "tv.local", isGoogleAccount = false))
        }
        return found
    }

    /**
     * Builds 6 rich, genuinely personalized briefing cards from real on-device TV signals:
     * 7-day watch habits, live NOAA/Open-Meteo weather, tonight's personalized vibe,
     * synced Google Calendar, live TV health, and linked Google account.
     */
    fun buildLocalPersonalInsights(
        profile: ProfileInfo,
        weather: WeatherInfo,
        calendar: List<CalendarEvent>,
        usageHistory: List<String>,
        telemetry: SystemTelemetry,
        hour: Int,
        watchNextCount: Int
    ): List<InsightCard> {
        val cards = mutableListOf<InsightCard>()

        // 1. Watch Habits (real 7-day streaming breakdown)
        if (usageHistory.isNotEmpty()) {
            cards.add(
                InsightCard(
                    tag = "YOUR WATCH HABITS",
                    title = "Top App: ${usageHistory.first().substringBefore(" (")}",
                    body = usageHistory.take(3).joinToString(" • "),
                    actionPackage = ""
                )
            )
        }

        // 2. Live Local Weather
        if (weather.condition.isNotBlank()) {
            val cozyNote = when {
                weather.condition.contains("fog", true) -> "Misty outside — cozy indoor cinema weather"
                weather.condition.contains("rain", true) -> "Rainy weather — great time for a thriller or series"
                weather.condition.contains("snow", true) -> "Snowy outside — warm up with a long movie"
                weather.tempF in 1..50 -> "Chilly ${weather.tempF}°F outside — cozy night in"
                else -> "High ${weather.highF}°F, Low ${weather.lowF}°F in ${weather.city}"
            }
            cards.add(
                InsightCard(
                    tag = "LOCAL WEATHER",
                    title = "${weather.tempF}°F • ${weather.condition}",
                    body = "${weather.city} — $cozyNote",
                    actionPackage = ""
                )
            )
        }

        // 3. Tonight's / Current Personalized Vibe
        val period = when {
            hour < 12 -> "Morning"
            hour < 17 -> "Afternoon"
            else -> "Evening"
        }
        val topPlatform = usageHistory.firstOrNull()?.substringBefore(" (") ?: "your apps"
        val vibeBody = if (weather.condition.isNotBlank()) {
            "Matched to ${weather.tempF}°F ${weather.condition} & your recent $topPlatform sessions."
        } else {
            "Play Next picks ranked upfront for your recent $topPlatform sessions."
        }
        cards.add(
            InsightCard(
                tag = "${period.uppercase(Locale.US)} VIBE",
                title = "Tailored for ${profile.name}",
                body = vibeBody,
                actionPackage = ""
            )
        )

        // 4. Synced Calendar / Schedule
        if (calendar.isNotEmpty()) {
            val ev = calendar.first()
            cards.add(
                InsightCard(
                    tag = "YOUR CALENDAR",
                    title = ev.title,
                    body = "${ev.timeLabel} • ${ev.location}",
                    actionPackage = ""
                )
            )
        } else {
            cards.add(
                InsightCard(
                    tag = "YOUR CALENDAR",
                    title = "Clear Schedule Ahead",
                    body = "No upcoming events for 36h — uninterrupted movie & show time.",
                    actionPackage = ""
                )
            )
        }

        // 5. TV Health & Performance
        cards.add(
            InsightCard(
                tag = "TV HEALTH",
                title = String.format(Locale.US, "%.1f GB Storage Free", telemetry.storageFreeGb),
                body = "RAM ${telemetry.ramUsedMb}/${telemetry.ramTotalMb} MB • Running fast & ad-free",
                actionPackage = ""
            )
        )

        // 6. Linked Account Summary
        cards.add(
            InsightCard(
                tag = "ACCOUNT",
                title = if (profile.isGoogleAccount) profile.name else "Link Your Google Account",
                body = if (profile.isGoogleAccount) {
                    "${profile.email} • $watchNextCount titles in Continue Watching"
                } else {
                    "Click your avatar to link your TV Google account for personal sync."
                },
                actionPackage = ""
            )
        )
        return cards
    }

    /**
     * Returns the current automatic Watch Mode label and directive based on day of week & hour
     * (e.g. Weekend Movie Night, Weekday Morning Quick Picks, Late-Night Cozy).
     */
    fun resolveAutoWatchMode(cal: Calendar = Calendar.getInstance()): Pair<String, String> {
        val dow = cal.get(Calendar.DAY_OF_WEEK)
        val hour = cal.get(Calendar.HOUR_OF_DAY)
        val isWeekend = dow == Calendar.SATURDAY || dow == Calendar.SUNDAY || (dow == Calendar.FRIDAY && hour >= 17)
        return when {
            hour in 5..11 && !isWeekend -> "Morning Quick Mode" to "Weekday morning: prioritize quick 20-30 min episodes, YouTube, and light uplifting picks"
            hour in 12..16 && !isWeekend -> "Afternoon Comfort Mode" to "Afternoon: prioritize easy-watch series, documentaries, and engaging episodes"
            isWeekend && hour >= 17 -> "Weekend Movie Night" to "Weekend evening: prioritize big cinematic feature films and binge-worthy prestige series"
            isWeekend -> "Weekend Binge Mode" to "Weekend daytime: prioritize exciting movies, anime, and binge-worthy series"
            hour in 17..22 -> "Evening Movie Night" to "Evening prime time: prioritize acclaimed feature films and gripping prestige series"
            else -> "Late-Night Cozy Mode" to "Late night: prioritize atmospheric thrillers, cozy sci-fi, and chill episodes"
        }
    }

    /**
     * AI Smart App Ordering: floats the apps most relevant to the current hour & 7-day usage
     * habits to the front of "Your Apps" (e.g. YouTube/Music in morning, cinema apps at night).
     */
    fun smartOrderPinnedApps(
        apps: List<InstalledApp>,
        usageHistory: List<String>,
        hour: Int
    ): List<InstalledApp> {
        if (apps.size <= 1) return apps
        val isEveningCinema = hour >= 18 || hour < 4
        val topUsageNames = usageHistory.map { it.substringBefore(" (").lowercase(Locale.US) }
        val morningBias = listOf("youtube", "music", "spotify", "news", "twitch")
        val eveningBias = listOf("max", "hbo", "netflix", "prime", "disney", "hulu", "crunchyroll", "plex", "peacock")

        return apps.sortedByDescending { app ->
            val lbl = app.label.lowercase(Locale.US)
            val pkg = app.packageName.lowercase(Locale.US)
            var score = 0
            // 1. 7-day real usage boost
            val uIdx = topUsageNames.indexOfFirst { it.contains(lbl) || lbl.contains(it) }
            if (uIdx >= 0) score += (40 - uIdx * 6).coerceAtLeast(10)
            // 2. Time-of-day contextual boost
            val matchesMorning = morningBias.any { lbl.contains(it) || pkg.contains(it) }
            val matchesEvening = eveningBias.any { lbl.contains(it) || pkg.contains(it) }
            if (isEveningCinema && matchesEvening) score += 25
            if (!isEveningCinema && matchesMorning) score += 25
            // 3. Preserve explicit pins as a strong baseline
            if (app.isPinned) score += 15
            score
        }
    }

    /**
     * Actively personalizes Play Next recommendations upfront using the user's real
     * 7-day streaming habits, live weather, and Auto Evening/Weekend Watch Mode.
     */
    fun personalizeMoviePicksUpfront(
        picks: List<MoviePick>,
        usageHistory: List<String>,
        weather: WeatherInfo,
        hour: Int
    ): List<MoviePick> {
        if (picks.isEmpty()) return picks
        val (modeName, _) = resolveAutoWatchMode()
        val isMovieMode = modeName.contains("Movie", ignoreCase = true)
        val isMorningMode = modeName.contains("Morning", ignoreCase = true)
        val topPlatforms = usageHistory.map { it.substringBefore(" (").lowercase(Locale.US) }
        val isCozyWeather = weather.condition.contains("fog", true) ||
            weather.condition.contains("rain", true) ||
            weather.condition.contains("snow", true) ||
            weather.tempF in 1..52

        return picks.map { pick ->
            val platLower = pick.platform.lowercase(Locale.US)
            val usageRank = topPlatforms.indexOfFirst { u ->
                u.contains(platLower) || platLower.contains(u) ||
                    (platLower == "max" && u.contains("hbo"))
            }
            var score = pick.matchPct
            var customReason = pick.reason
            val isAiPick = pick.reason.startsWith("✦ AI")

            if (!isAiPick) {
                if (usageRank == 0) {
                    score = (score + 4L).coerceAtMost(99L)
                    customReason = "Because ${usageHistory[0]} is your #1 app • ${pick.genre}"
                } else if (usageRank in 1..2) {
                    score = (score + 2L).coerceAtMost(99L)
                    customReason = "Matched to your recent ${usageHistory[usageRank]} • ${pick.genre}"
                } else if (isCozyWeather && (pick.genre.contains("Sci-Fi", true) || pick.genre.contains("Thriller", true) || pick.genre.contains("Fantasy", true))) {
                    score = (score + 2L).coerceAtMost(99L)
                    customReason = "Cozy ${weather.tempF}°F ${weather.condition.lowercase(Locale.US)} pick on ${pick.platform}"
                }
            }
            // Auto Evening / Weekend Mode boost
            if (isMovieMode && pick.mediaType.equals("MOVIE", true)) {
                score = (score + 2L).coerceAtMost(99L)
            } else if (isMorningMode && !pick.mediaType.equals("MOVIE", true)) {
                score = (score + 2L).coerceAtMost(99L)
            }

            Triple(usageRank, score, pick.copy(matchPct = score, reason = customReason))
        }.sortedWith(
            compareByDescending<Triple<Int, Long, MoviePick>> { it.second }
                .thenBy { if (it.first < 0) 99 else it.first }
        ).map { it.third }
    }

    private val posterCache = java.util.concurrent.ConcurrentHashMap<String, Pair<String, String>>()

    private fun buildTmdbRequest(path: String, tmdbKey: String): Request.Builder {
        val k = tmdbKey.trim()
        return if (k.startsWith("eyJ")) {
            Request.Builder()
                .url("https://api.themoviedb.org/3$path")
                .header("Authorization", "Bearer $k")
        } else {
            val sep = if (path.contains("?")) "&" else "?"
            Request.Builder()
                .url("https://api.themoviedb.org/3$path${sep}api_key=${Uri.encode(k)}")
        }
    }

    /**
     * Fetches official HD poster artwork and synopsis for a movie/show title.
     * Pipeline: TMDB multi-search (when configured, supports both v3 & v4 tokens)
     * -> TVMaze -> iTunes Movies -> iTunes TV Shows. Never caches empty misses.
     */
    suspend fun fetchMediaArtworkAndInfo(title: String, tmdbApiKey: String = ""): Pair<String, String> = withContext(Dispatchers.IO) {
        val key = title.trim().lowercase(Locale.US)
        if (key.isBlank()) return@withContext "" to ""
        posterCache[key]?.let { if (it.first.isNotBlank() && it.second.isNotBlank()) return@withContext it }

        val encoded = Uri.encode(title.trim())

        // 1. TMDB multi-search when configured (highest coverage & crisp 780px backdrops + full synopsis)
        if (tmdbApiKey.isNotBlank()) {
            val fromTmdb = runCatching {
                val req = buildTmdbRequest("/search/multi?query=$encoded&include_adult=false", tmdbApiKey).build()
                httpClient.newCall(req).execute().use { res ->
                    if (!res.isSuccessful) return@use null
                    val arr = JSONObject(res.body?.string().orEmpty()).optJSONArray("results") ?: return@use null
                    for (i in 0 until minOf(arr.length(), 4)) {
                        val item = arr.getJSONObject(i)
                        val mt = item.optString("media_type", "")
                        if (mt != "movie" && mt != "tv") continue
                        val imgPath = item.optString("backdrop_path", "").ifBlank { item.optString("poster_path", "") }
                        val img = if (imgPath.isNotBlank()) "https://image.tmdb.org/t/p/w780$imgPath" else ""
                        val overview = item.optString("overview", "").trim()
                        if (img.isNotBlank() || overview.isNotBlank()) return@use img to overview
                    }
                    null
                }
            }.getOrNull()
            if (fromTmdb != null && fromTmdb.first.isNotBlank() && fromTmdb.second.isNotBlank()) {
                posterCache[key] = fromTmdb
                return@withContext fromTmdb
            }
        }

        // 2. TVMaze (series & anime)
        val fromTvMaze = runCatching {
            val req = Request.Builder().url("https://api.tvmaze.com/singlesearch/shows?q=$encoded").build()
            httpClient.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@use null
                val obj = JSONObject(res.body?.string().orEmpty())
                val imgObj = obj.optJSONObject("image")
                val img = imgObj?.optString("original").orEmpty().ifBlank { imgObj?.optString("medium").orEmpty() }
                val rawSummary = obj.optString("summary", "").replace(Regex("<[^>]*>"), "").trim()
                if (img.isNotBlank() || rawSummary.isNotBlank()) img to rawSummary else null
            }
        }.getOrNull()

        if (fromTvMaze != null && fromTvMaze.first.isNotBlank()) {
            posterCache[key] = fromTvMaze
            return@withContext fromTvMaze
        }

        // 3. iTunes Movies
        val fromItunesMovie = runCatching {
            val req = Request.Builder()
                .url("https://itunes.apple.com/search?term=$encoded&media=movie&limit=1")
                .build()
            httpClient.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@use null
                val arr = JSONObject(res.body?.string().orEmpty()).optJSONArray("results") ?: return@use null
                if (arr.length() == 0) return@use null
                val item = arr.getJSONObject(0)
                val art = item.optString("artworkUrl100", "").replace("100x100bb", "600x600bb")
                val desc = item.optString("longDescription", item.optString("shortDescription", "")).trim()
                if (art.isNotBlank() || desc.isNotBlank()) art to desc else null
            }
        }.getOrNull()

        if (fromItunesMovie != null && fromItunesMovie.first.isNotBlank()) {
            posterCache[key] = fromItunesMovie
            return@withContext fromItunesMovie
        }

        // 4. iTunes TV Shows fallback (catches shows missing from TVMaze)
        val fromItunesTv = runCatching {
            val req = Request.Builder()
                .url("https://itunes.apple.com/search?term=$encoded&media=tvShow&limit=1")
                .build()
            httpClient.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@use null
                val arr = JSONObject(res.body?.string().orEmpty()).optJSONArray("results") ?: return@use null
                if (arr.length() == 0) return@use null
                val item = arr.getJSONObject(0)
                val art = item.optString("artworkUrl100", "").replace("100x100bb", "600x600bb")
                val desc = item.optString("longDescription", item.optString("shortDescription", "")).trim()
                if (art.isNotBlank() || desc.isNotBlank()) art to desc else null
            }
        }.getOrNull()

        val finalPair = fromItunesTv ?: fromTvMaze ?: fromItunesMovie ?: ("" to "")
        if (finalPair.first.isNotBlank() || finalPair.second.isNotBlank()) {
            posterCache[key] = finalPair
        }
        finalPair
    }

    private val ratingCache = java.util.concurrent.ConcurrentHashMap<String, Pair<String, String>>()

    private fun describeContentRating(code: String): String = when (code.uppercase(Locale.US).trim()) {
        "R" -> "Restricted (17+) • Contains adult material, strong language, intense violence, or mature themes."
        "NC-17" -> "Adults Only (18+) • Explicit adult content; not suitable for children."
        "TV-MA" -> "Mature Audiences (17+) • May contain adult content, strong profanity, or graphic violence."
        "PG-13" -> "Parents Strongly Cautioned (13+) • May include mild profanity, intense action, or suggestive themes."
        "TV-14" -> "Parents Strongly Cautioned (14+) • May contain suggestive dialogue, strong language, or intense violence."
        "PG" -> "Parental Guidance Suggested • Mild thematic elements, brief action, or mild language."
        "TV-PG" -> "Parental Guidance Suggested • May include mild suggestive dialogue or infrequent coarse language."
        "G", "TV-G" -> "General Audiences • Suitable for all ages; family-friendly with no adult content or profanity."
        "TV-Y", "TV-Y7" -> "Youth / Family • Designed for children and family viewing."
        else -> "Standard broadcast rating • Check your streaming app for full regional advisories."
    }

    private fun extractContentAdvisories(descriptors: List<String>, keywords: List<String>, isAdultFlag: Boolean): List<String> {
        val found = linkedSetOf<String>()
        // 1. Official TMDB certification descriptors (e.g. "Nudity", "Strong Language", "Violence")
        for (d in descriptors) {
            val clean = d.trim()
            if (clean.isNotBlank()) found.add(clean)
        }
        val kwLower = keywords.map { it.trim().lowercase(Locale.US) }
        // 2. Specific content flags from TMDB crowd-verified keywords
        val hasFullNudity = kwLower.any { it.contains("full frontal") || it.contains("frontal nudity") || it.contains("explicit nudity") }
        val hasNudity = isAdultFlag || hasFullNudity || kwLower.any {
            it.contains("nudity") || it.contains("nude") || it.contains("topless") || it.contains("stripper")
        }
        if (hasFullNudity) found.add("Full / Explicit Nudity")
        else if (hasNudity) found.add("Nudity")

        if (kwLower.any {
                it.contains("sexual") || it == "sex" || it.contains("sex scene") ||
                    it.contains("erotic") || it.contains("orgy") || it.contains("prostitut")
            }
        ) {
            found.add("Sexual Content")
        }
        if (kwLower.any {
                it.contains("profanity") || it.contains("foul language") || it.contains("strong language") ||
                    it.contains("swearing") || it.contains("vulgar") || it.contains("cursing")
            }
        ) {
            found.add("Foul Language")
        }
        val hasGore = kwLower.any {
            it.contains("gore") || it.contains("graphic violence") || it.contains("brutal") ||
                it.contains("torture") || it.contains("slasher") || it.contains("bloodbath") || it.contains("dismemberment")
        }
        val hasViolence = hasGore || kwLower.any {
            it.contains("violence") || it.contains("blood") || it.contains("murder") ||
                it.contains("massacre") || it.contains("shootout") || it.contains("fighting")
        }
        if (hasGore) found.add("Graphic Violence & Gore")
        else if (hasViolence) found.add("Violence")

        if (kwLower.any {
                it.contains("drug") || it.contains("cocaine") || it.contains("heroin") ||
                    it.contains("marijuana") || it.contains("alcoholism") || it.contains("substance abuse") || it.contains("smoking")
            }
        ) {
            found.add("Drugs / Alcohol")
        }
        if (kwLower.any {
                it.contains("suicide") || it.contains("self-harm") || it.contains("sexual assault") ||
                    it.contains("abuse") || it.contains("psychological horror")
            }
        ) {
            found.add("Intense / Disturbing Themes")
        }
        return found.toList()
    }

    /**
     * Fetches official US Content Rating (e.g. R, PG-13, TV-MA, TV-14) plus title-specific
     * parental advisories (nudity, sexual content, foul language, violence/gore, drugs/alcohol)
     * from TMDB certification descriptors + keywords (with iTunes fallback).
     */
    suspend fun fetchTitleContentRating(
        title: String,
        mediaType: String,
        tmdbApiKey: String = ""
    ): Pair<String, String> = withContext(Dispatchers.IO) {
        val key = "${mediaType.lowercase(Locale.US)}:${title.trim().lowercase(Locale.US)}"
        if (title.isBlank()) return@withContext "" to ""
        ratingCache[key]?.let { return@withContext it }

        val encoded = Uri.encode(title.trim())
        var cert = ""
        val descriptors = mutableListOf<String>()
        val keywords = mutableListOf<String>()
        var isAdultFlag = false

        // 1. TMDB official US certification, descriptors & content keywords when configured
        if (tmdbApiKey.isNotBlank()) {
            val isMovie = mediaType.equals("MOVIE", ignoreCase = true)
            runCatching {
                val searchPath = if (isMovie) "/search/movie?query=$encoded" else "/search/tv?query=$encoded"
                val id = httpClient.newCall(buildTmdbRequest(searchPath, tmdbApiKey).build()).execute().use { res ->
                    if (!res.isSuccessful) return@use 0
                    val arr = JSONObject(res.body?.string().orEmpty()).optJSONArray("results") ?: return@use 0
                    if (arr.length() > 0) {
                        val first = arr.getJSONObject(0)
                        isAdultFlag = first.optBoolean("adult", false)
                        first.optInt("id", 0)
                    } else 0
                }
                if (id <= 0) return@runCatching
                if (isMovie) {
                    httpClient.newCall(buildTmdbRequest("/movie/$id/release_dates", tmdbApiKey).build()).execute().use { res ->
                        if (!res.isSuccessful) return@use
                        val arr = JSONObject(res.body?.string().orEmpty()).optJSONArray("results") ?: return@use
                        for (i in 0 until arr.length()) {
                            val country = arr.getJSONObject(i)
                            if (country.optString("iso_3166_1").equals("US", true)) {
                                val dates = country.optJSONArray("release_dates") ?: continue
                                for (j in 0 until dates.length()) {
                                    val entry = dates.getJSONObject(j)
                                    val c = entry.optString("certification", "").trim()
                                    if (c.isNotBlank() && cert.isBlank()) cert = c
                                    val dArr = entry.optJSONArray("descriptors")
                                    if (dArr != null) {
                                        for (k in 0 until dArr.length()) {
                                            val d = dArr.optString(k, "").trim()
                                            if (d.isNotBlank()) descriptors.add(d)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    httpClient.newCall(buildTmdbRequest("/movie/$id/keywords", tmdbApiKey).build()).execute().use { res ->
                        if (!res.isSuccessful) return@use
                        val arr = JSONObject(res.body?.string().orEmpty()).optJSONArray("keywords") ?: return@use
                        for (i in 0 until arr.length()) {
                            val name = arr.getJSONObject(i).optString("name", "").trim()
                            if (name.isNotBlank()) keywords.add(name)
                        }
                    }
                } else {
                    httpClient.newCall(buildTmdbRequest("/tv/$id/content_ratings", tmdbApiKey).build()).execute().use { res ->
                        if (!res.isSuccessful) return@use
                        val arr = JSONObject(res.body?.string().orEmpty()).optJSONArray("results") ?: return@use
                        for (i in 0 until arr.length()) {
                            val country = arr.getJSONObject(i)
                            if (country.optString("iso_3166_1").equals("US", true)) {
                                val c = country.optString("rating", "").trim()
                                if (c.isNotBlank() && cert.isBlank()) cert = c
                                val dArr = country.optJSONArray("descriptors")
                                if (dArr != null) {
                                    for (k in 0 until dArr.length()) {
                                        val d = dArr.optString(k, "").trim()
                                        if (d.isNotBlank()) descriptors.add(d)
                                    }
                                }
                            }
                        }
                    }
                    httpClient.newCall(buildTmdbRequest("/tv/$id/keywords", tmdbApiKey).build()).execute().use { res ->
                        if (!res.isSuccessful) return@use
                        val arr = JSONObject(res.body?.string().orEmpty()).optJSONArray("results") ?: return@use
                        for (i in 0 until arr.length()) {
                            val name = arr.getJSONObject(i).optString("name", "").trim()
                            if (name.isNotBlank()) keywords.add(name)
                        }
                    }
                }
            }
        }

        // 2. Keyless iTunes Search fallback (returns official US MPAA / TV Parental rating)
        if (cert.isBlank()) {
            val mediaParam = if (mediaType.equals("MOVIE", true)) "movie" else "tvShow"
            cert = runCatching {
                val req = Request.Builder()
                    .url("https://itunes.apple.com/search?term=$encoded&media=$mediaParam&limit=1")
                    .build()
                httpClient.newCall(req).execute().use { res ->
                    if (!res.isSuccessful) return@use ""
                    val arr = JSONObject(res.body?.string().orEmpty()).optJSONArray("results") ?: return@use ""
                    if (arr.length() > 0) arr.getJSONObject(0).optString("contentAdvisoryRating", "").trim() else ""
                }
            }.getOrDefault("")
        }

        val advisories = extractContentAdvisories(descriptors, keywords, isAdultFlag)
        val baseDesc = if (cert.isNotBlank()) describeContentRating(cert) else "Rating details not listed for this region."
        val fullAdvisory = when {
            advisories.isNotEmpty() && cert.isNotBlank() -> "Contains: ${advisories.joinToString(" • ")} — $baseDesc"
            advisories.isNotEmpty() -> "Contains: ${advisories.joinToString(" • ")}"
            else -> baseDesc
        }
        val result = (if (cert.isNotBlank()) cert else "NR") to fullAdvisory
        if (cert.isNotBlank() || advisories.isNotEmpty()) ratingCache[key] = result
        result
    }

    /**
     * Finds an official YouTube trailer URL via TMDB `/videos` when configured, or falls back
     * to a direct YouTube official-trailer search URL so Trailer playback works for any title.
     */
    suspend fun fetchTrailerUrl(
        title: String,
        year: String,
        mediaType: String,
        tmdbApiKey: String = ""
    ): String = withContext(Dispatchers.IO) {
        val cleanTitle = title.trim()
        if (cleanTitle.isBlank()) return@withContext ""
        val encoded = Uri.encode(cleanTitle)

        if (tmdbApiKey.isNotBlank()) {
            val isMovie = mediaType.equals("MOVIE", ignoreCase = true)
            val ytKey = runCatching {
                val searchPath = if (isMovie) "/search/movie?query=$encoded" else "/search/tv?query=$encoded"
                val id = httpClient.newCall(buildTmdbRequest(searchPath, tmdbApiKey).build()).execute().use { res ->
                    if (!res.isSuccessful) return@use 0
                    val arr = JSONObject(res.body?.string().orEmpty()).optJSONArray("results") ?: return@use 0
                    if (arr.length() > 0) arr.getJSONObject(0).optInt("id", 0) else 0
                }
                if (id <= 0) return@runCatching ""
                val vidPath = if (isMovie) "/movie/$id/videos" else "/tv/$id/videos"
                httpClient.newCall(buildTmdbRequest(vidPath, tmdbApiKey).build()).execute().use { res ->
                    if (!res.isSuccessful) return@use ""
                    val arr = JSONObject(res.body?.string().orEmpty()).optJSONArray("results") ?: return@use ""
                    var fallbackKey = ""
                    for (i in 0 until arr.length()) {
                        val v = arr.getJSONObject(i)
                        if (!v.optString("site").equals("YouTube", true)) continue
                        val k = v.optString("key", "")
                        if (k.isBlank()) continue
                        if (v.optString("type").equals("Trailer", true)) return@use k
                        if (fallbackKey.isBlank()) fallbackKey = k
                    }
                    fallbackKey
                }
            }.getOrDefault("")
            if (ytKey.isNotBlank()) return@withContext "https://www.youtube.com/watch?v=$ytKey"
        }

        val q = Uri.encode("$cleanTitle ${year.take(4)} official trailer".trim())
        "https://www.youtube.com/results?search_query=$q"
    }

    /**
     * Always launches trailers in the main YouTube TV app (never YouTube Kids) and passes
     * the main profile's Google account hint so trailers don't get trapped in a kid profile.
     */
    private val trailerKeywords = listOf(
        "trailer", "teaser", "sneak peek", "movie clip", "official clip",
        "first look", "official look", "final look", "tv spot", "promo",
        "preview", "featurette", "behind the scenes", "red band", "opening scene"
    )

    fun isTrailerTitle(title: String, subtitle: String = ""): Boolean {
        val combined = "$title $subtitle".lowercase(Locale.US)
        return trailerKeywords.any { combined.contains(it) }
    }

    /**
     * Normalizes a movie/show title so variations of the same unfinished title
     * (e.g. "The Bear", "The Bear - S1E2", "The Bear (2022)", "The Bear | Hulu")
     * collapse to a single canonical key and never duplicate in Continue Watching.
     */
    fun normalizeWatchTitle(raw: String): String {
        // Strip accents/diacritics first so "Shōgun" == "Shogun" and "Amélie" == "Amelie"
        var s = java.text.Normalizer.normalize(raw.trim(), java.text.Normalizer.Form.NFD)
            .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
            .lowercase(Locale.US)
        if (s.isBlank()) return ""
        // Strip trailing pipe / em-dash metadata (e.g. "Title | Official ..." or "Title — Season 1")
        s = s.substringBefore(" | ").substringBefore(" — ")
        // Strip season/episode suffixes (S01E02, S1 E2, Season 1, Episode 4, Ep. 4)
        s = s.replace(Regex("[-:•\\s]+s\\d{1,2}\\s*e\\d{1,3}.*$"), "")
        s = s.replace(Regex("[-:•\\s]+(season|episode|ep\\.?|series)\\s*\\d+.*$"), "")
        // Strip parenthetical/bracketed year or quality tags: (2024), [4K], (UHD), (HD)
        s = s.replace(Regex("\\s*[\\(\\[]\\s*(19\\d{2}|20\\d{2}|4k|uhd|hd|hdr|official|sub|dub)[^\\)\\]]*[\\)\\]]"), "")
        // Collapse punctuation & whitespace
        s = s.replace(Regex("[^a-z0-9]+"), " ").trim()
        return s
    }

    /**
     * Returns true when a Watch Next / MediaSession item is from the YouTube Kids app
     * OR from a YouTube Kids profile / kids channel played inside the regular YouTube TV app.
     * (Android TV's MediaMetadata does not expose which YouTube profile is active.)
     */
    fun isYouTubeKidsContent(title: String, subtitle: String, appPackage: String): Boolean {
        val pkgLower = appPackage.lowercase(Locale.US)
        if (pkgLower.contains("tvkids") || pkgLower.contains("youtubekids") || pkgLower.contains("youtube.kids")) {
            return true
        }
        if (!pkgLower.contains("youtube")) return false
        val combined = "$title $subtitle".lowercase(Locale.US)
        val kidsSignals = listOf(
            "youtube kids", "kids songs", "nursery rhymes", "baby songs", "canciones infantiles",
            "para niños", "para ninos", "kids toy", "toddler", "lullaby",
            "cocomelon", "blippi", "ms rachel", "baby shark", "pinkfong",
            "super simple songs", "little baby bum", "peppa pig", "paw patrol",
            "pbs kids", "nick jr", "disney junior", "chuchutv", "chu chu tv",
            "looloo kids", "loo loo kids", "dave and ava", "ryan's world", "ryans world",
            "vlad and niki", "vlad y niki", "vlad & niki", "vlad and nikita",
            "like nastya", "nastya", "diana y roma", "diana and roma", "kids diana",
            "vanimani", "jason vlogs", "millimone", "aprende peque",
            "plim plim", "bely y beto", "la granja de zenon", "el reino infantil",
            "pocoyo", "bluey", "masha and the bear", "masha y el oso", "babytv"
        )
        return kidsSignals.any { combined.contains(it) }
    }

    /**
     * Removes trailers, YouTube Kids content, finished (>=90%) items, already-watched titles,
     * and duplicate entries for the same unfinished title, preserving the most recently engaged
     * entry (while keeping the best available artwork/intent).
     */
    fun deduplicateWatchNext(
        items: List<WatchNextItem>,
        watchedNormalized: Set<String> = emptySet()
    ): List<WatchNextItem> {
        val byKey = linkedMapOf<String, WatchNextItem>()
        for (item in items) {
            if (isTrailerTitle(item.title, item.subtitle)) continue
            if (isYouTubeKidsContent(item.title, item.subtitle, item.appPackage)) continue
            // Enforce 10%..89% watched for auto-captured titles (manual "+ Play Next" items use id "saved_...")
            if (!item.id.startsWith(UiConstants.SAVED_WATCH_NEXT_ID_PREFIX) &&
                (item.progressPct < WatchThresholds.MIN_CONTINUE_WATCHING_PROGRESS_PCT ||
                    item.progressPct >= WatchThresholds.MAX_CONTINUE_WATCHING_PROGRESS_PCT)
            ) continue
            val key = normalizeWatchTitle(item.title)
            if (key.isBlank() || watchedNormalized.contains(key)) continue
            val prev = byKey[key]
            if (prev == null) {
                byKey[key] = item
            } else {
                // Keep the newer / higher-progress entry, preserving poster & intentUri if either has one
                val winner = if (item.lastEngagedMs >= prev.lastEngagedMs) item else prev
                val fallback = if (winner === item) prev else item
                byKey[key] = winner.copy(
                    posterUri = winner.posterUri.ifBlank { fallback.posterUri },
                    intentUri = winner.intentUri.ifBlank { fallback.intentUri },
                    appPackage = winner.appPackage.ifBlank { fallback.appPackage },
                    progressPct = maxOf(winner.progressPct, fallback.progressPct)
                )
            }
        }
        val deduped = byKey.values.sortedByDescending { it.lastEngagedMs }.toMutableList()
        // Self-heal stale duplicate local thumbnails captured during app track transitions:
        // keep the thumbnail on the older (original) video and clear duplicate copies on newer entries.
        val seenFileSig = mutableMapOf<String, Int>()
        for (i in deduped.indices.reversed()) {
            val uri = deduped[i].posterUri
            if (uri.startsWith("file:")) {
                val f = runCatching { java.io.File(java.net.URI(uri)) }.getOrNull()
                if (f == null || !f.exists() || f.length() <= 0L) {
                    deduped[i] = deduped[i].copy(posterUri = "")
                } else {
                    val sig = runCatching {
                        val bytes = f.readBytes()
                        "${bytes.size}:${bytes.contentHashCode()}"
                    }.getOrNull()
                    if (sig != null) {
                        if (seenFileSig.containsKey(sig)) {
                            deduped[i] = deduped[i].copy(posterUri = "")
                        } else {
                            seenFileSig[sig] = i
                        }
                    }
                }
            }
        }
        return deduped
    }

    fun launchTrailer(context: Context, trailerUrl: String, title: String, mainAccountEmail: String = "") {
        if (trailerUrl.isBlank()) return
        LauncherPrefs(context).markTrailerLaunched(title)
        val mainYtPkg = "com.google.android.youtube.tv"
        val isAdultEmail = mainAccountEmail.isNotBlank() && mainAccountEmail != "tv.local"

        if (trailerUrl.contains("watch?v=")) {
            val videoId = trailerUrl.substringAfter("watch?v=").substringBefore("&")
            val directYt = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/watch?v=$videoId")).apply {
                setPackage(mainYtPkg)
                if (isAdultEmail) {
                    putExtra("authAccount", mainAccountEmail)
                    putExtra("account_name", mainAccountEmail)
                }
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            if (runCatching { context.startActivity(directYt) }.isSuccess) return
        } else {
            val ytSearch = Intent(Intent.ACTION_SEARCH).apply {
                setPackage(mainYtPkg)
                putExtra("query", "$title official trailer")
                if (isAdultEmail) {
                    putExtra("authAccount", mainAccountEmail)
                    putExtra("account_name", mainAccountEmail)
                }
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            if (runCatching { context.startActivity(ytSearch) }.isSuccess) return
        }
        // Fallback: explicitly target main YouTube TV package if installed, avoiding YouTube Kids
        runCatching {
            val fallback = Intent(Intent.ACTION_VIEW, Uri.parse(trailerUrl)).apply {
                setPackage(mainYtPkg)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(fallback)
        }.onFailure {
            runCatching {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(trailerUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
    }

    suspend fun enrichMoviePicksWithArtwork(
        picks: List<MoviePick>,
        tmdbApiKey: String = "",
        installedApps: List<InstalledApp> = emptyList()
    ): List<MoviePick> = withContext(Dispatchers.IO) {
        coroutineScope {
            picks.map { pick ->
                async {
                    val artDef = async {
                        if (pick.posterUrl.isNotBlank() && pick.overview.isNotBlank()) {
                            pick.posterUrl to pick.overview
                        } else {
                            fetchMediaArtworkAndInfo(pick.title, tmdbApiKey)
                        }
                    }
                    val provDef = async {
                        if (tmdbApiKey.isNotBlank() && installedApps.isNotEmpty() && pick.accessType.isBlank()) {
                            fetchWatchProviderDetails(pick.title, pick.mediaType, tmdbApiKey, installedApps)
                        } else null
                    }
                    val (poster, overview) = artDef.await()
                    val prov = provDef.await()
                    pick.copy(
                        posterUrl = pick.posterUrl.ifBlank { poster },
                        overview = pick.overview.ifBlank { overview },
                        platform = prov?.platform?.ifBlank { pick.platform } ?: pick.platform,
                        actionPackage = prov?.actionPackage?.ifBlank { pick.actionPackage } ?: pick.actionPackage,
                        accessType = prov?.accessType?.ifBlank { pick.accessType } ?: pick.accessType
                    )
                }
            }.awaitAll()
        }
    }

    /**
     * Builds real "Continue Watching" resume cards from the user's actual recent streaming
     * app sessions via UsageStatsManager (when TvProvider is restricted to system apps).
     */
    fun loadRecentlyWatchedContinueItems(context: Context, apps: List<InstalledApp>): List<WatchNextItem> {
        val items = mutableListOf<WatchNextItem>()
        runCatching {
            val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager ?: return emptyList()
            val now = System.currentTimeMillis()
            val start = now - TimeUnit.DAYS.toMillis(7)
            val stats = usm.queryUsageStats(UsageStatsManager.INTERVAL_WEEKLY, start, now)
            val mediaMap = apps.filter { it.isMedia }.associateBy { it.packageName }
            stats
                .filter { it.lastTimeUsed > 0L && mediaMap.containsKey(it.packageName) }
                .sortedByDescending { it.lastTimeUsed }
                .take(8)
                .forEach { st ->
                    val app = mediaMap[st.packageName] ?: return@forEach
                    val minsAgo = ((now - st.lastTimeUsed) / 60_000L).coerceAtLeast(1L)
                    val agoLabel = when {
                        minsAgo < 60L -> "Watched ${minsAgo}m ago"
                        minsAgo < 1440L -> "Watched ${minsAgo / 60L}h ago"
                        else -> "Watched ${minsAgo / 1440L}d ago"
                    }
                    val totalMins = (st.totalTimeInForeground / 60_000L).coerceAtLeast(1L)
                    items.add(
                        WatchNextItem(
                            id = "recent_${app.packageName}",
                            title = "Resume ${app.label}",
                            subtitle = "$agoLabel • ${if (totalMins >= 60) "${totalMins / 60}h ${totalMins % 60}m" else "${totalMins}m"} this week",
                            appPackage = app.packageName,
                            intentUri = "",
                            posterUri = "",
                            progressPct = 35L,
                            lastEngagedMs = st.lastTimeUsed
                        )
                    )
                }
        }.onFailure { err ->
            Log.w("TvDataProviders", "Recent continue-watching query skipped: ${err.message}")
        }
        return items
    }

    /**
     * Attempts to obtain an OAuth bearer token for the already signed-in Google account on the TV.
     * Pass an Activity to allow Android/Play Services to display the native consent prompt.
     */
    suspend fun tryGetGoogleOAuthToken(
        context: Context,
        email: String,
        activity: android.app.Activity? = null
    ): Pair<String?, String?> = withContext(Dispatchers.IO) {
        if (email.isBlank() || email == "tv.local") return@withContext null to "No Google account signed in on this TV"
        runCatching {
            val am = AccountManager.get(context)
            val acct = am.getAccountsByType("com.google").firstOrNull { it.name.equals(email, ignoreCase = true) }
                ?: return@withContext null to "Google account $email not found in AccountManager"
            val scope = "oauth2:https://www.googleapis.com/auth/generative-language.retriever"
            val future = if (activity != null) {
                am.getAuthToken(acct, scope, null, activity, null, null)
            } else {
                am.getAuthToken(acct, scope, null, false, null, null)
            }
            val token = future.result?.getString(AccountManager.KEY_AUTHTOKEN)
            if (!token.isNullOrBlank()) token to null else null to "Google Play Services did not return a Gemini OAuth token for this debug build"
        }.getOrElse { err ->
            null to (err.message ?: "Google OAuth unavailable on this TV")
        }
    }

    fun loadTodayCalendarEvents(context: Context, accountEmail: String): List<CalendarEvent> {
        val events = mutableListOf<CalendarEvent>()
        val now = Calendar.getInstance()
        val startMs = now.timeInMillis
        val endCal = Calendar.getInstance().apply {
            add(Calendar.HOUR_OF_DAY, 36)
        }
        val endMs = endCal.timeInMillis

        runCatching {
            val builder = CalendarContract.Instances.CONTENT_URI.buildUpon()
            android.content.ContentUris.appendId(builder, startMs)
            android.content.ContentUris.appendId(builder, endMs)
            val projection = arrayOf(
                CalendarContract.Instances.TITLE,
                CalendarContract.Instances.BEGIN,
                CalendarContract.Instances.EVENT_LOCATION,
                CalendarContract.Instances.CALENDAR_DISPLAY_NAME
            )
            val fmt = SimpleDateFormat("EEE h:mm a", Locale.getDefault())
            context.contentResolver.query(
                builder.build(),
                projection,
                null,
                null,
                "${CalendarContract.Instances.BEGIN} ASC"
            )?.use { cursor ->
                while (cursor.moveToNext() && events.size < 5) {
                    val title = cursor.getString(0)?.trim().orEmpty()
                    if (title.isBlank()) continue
                    val begin = cursor.getLong(1)
                    val loc = cursor.getString(2)?.trim().orEmpty()
                    val calName = cursor.getString(3)?.trim().orEmpty()
                    events.add(
                        CalendarEvent(
                            title = title,
                            timeLabel = fmt.format(Date(begin)),
                            location = loc.ifBlank { calName.ifBlank { accountEmail } }
                        )
                    )
                }
            }
        }.onFailure { err ->
            Log.w("TvDataProviders", "Calendar query skipped: ${err.message}")
        }
        return events
    }

    fun loadRecentPlatformUsage(context: Context, apps: List<InstalledApp>): List<String> {
        val results = mutableListOf<String>()
        runCatching {
            val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager ?: return emptyList()
            val end = System.currentTimeMillis()
            val start = end - TimeUnit.DAYS.toMillis(7)
            val stats = usm.queryUsageStats(UsageStatsManager.INTERVAL_WEEKLY, start, end)
            val labelMap = apps.associate { it.packageName to it.label }
            stats
                .filter { it.totalTimeInForeground > 0L && labelMap.containsKey(it.packageName) }
                .groupBy { it.packageName }
                .mapValues { (_, list) -> list.sumOf { it.totalTimeInForeground } }
                .filterValues { it > 60_000L }
                .entries
                .sortedByDescending { it.value }
                .take(6)
                .forEach { (pkg, totalMs) ->
                    val mins = totalMs / 60_000L
                    val durStr = if (mins >= 60) "${mins / 60}h ${mins % 60}m" else "${mins}m"
                    results.add("${labelMap[pkg]} ($durStr this week)")
                }
        }.onFailure { err ->
            Log.w("TvDataProviders", "UsageStats unavailable: ${err.message}")
        }
        return results
    }

    @SuppressLint("MissingPermission")
    private fun resolveNativeLocation(context: Context, prefs: LauncherPrefs): Triple<String, Double, Double>? {
        val geocoder = runCatching { Geocoder(context, Locale.getDefault()) }.getOrNull()

        // 1. User-configured city override via Google's built-in Android Geocoder
        val customCity = prefs.getCityOverride()
        if (customCity.isNotBlank() && geocoder != null) {
            @Suppress("DEPRECATION")
            val addr = runCatching { geocoder.getFromLocationName(customCity, 1)?.firstOrNull() }.getOrNull()
            if (addr != null) {
                val label = addr.locality ?: addr.adminArea ?: customCity
                return Triple(label, addr.latitude, addr.longitude)
            }
        }

        // 2. Native Android LocationManager (network/passive provider via Google Play Services)
        runCatching {
            val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            val providers = listOf(
                LocationManager.NETWORK_PROVIDER,
                LocationManager.PASSIVE_PROVIDER,
                LocationManager.GPS_PROVIDER
            )
            var loc = providers.firstNotNullOfOrNull { p ->
                runCatching { lm?.getLastKnownLocation(p) }.getOrNull()
            }
            if (loc == null && lm != null && runCatching { lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) }.getOrDefault(false)) {
                val latch = java.util.concurrent.CountDownLatch(1)
                val listener = object : android.location.LocationListener {
                    override fun onLocationChanged(location: android.location.Location) {
                        loc = location
                        latch.countDown()
                    }
                    @Deprecated("Deprecated in Java")
                    override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) {}
                }
                runCatching {
                    @Suppress("DEPRECATION")
                    lm.requestSingleUpdate(LocationManager.NETWORK_PROVIDER, listener, android.os.Looper.getMainLooper())
                    latch.await(3, TimeUnit.SECONDS)
                    lm.removeUpdates(listener)
                }
            }
            if (loc != null) {
                val foundLoc = loc!!
                @Suppress("DEPRECATION")
                val city = if (geocoder != null) {
                    runCatching {
                        geocoder.getFromLocation(foundLoc.latitude, foundLoc.longitude, 1)?.firstOrNull()?.let { a ->
                            a.locality ?: a.subAdminArea ?: a.adminArea
                        }
                    }.getOrNull()
                } else null
                return Triple(city ?: "Local", foundLoc.latitude, foundLoc.longitude)
            }
        }

        // 3. Fallback: Android TimeZone city geocoded via Google's built-in Android Geocoder (no external IP service!)
        if (geocoder != null) {
            val tzCity = TimeZone.getDefault().id.substringAfterLast('/').replace('_', ' ')
            @Suppress("DEPRECATION")
            val addr = runCatching { geocoder.getFromLocationName(tzCity, 1)?.firstOrNull() }.getOrNull()
            if (addr != null) {
                return Triple(addr.locality ?: tzCity, addr.latitude, addr.longitude)
            }
        }
        return null
    }

    /**
     * Fetches weather using native Android Location + Google Geocoder and the official
     * U.S. National Weather Service API (api.weather.gov / NOAA), falling back to
     * Open-Meteo only for non-U.S. coordinates. Zero ipwho.is dependency.
     */
    suspend fun fetchWeather(context: Context, prefs: LauncherPrefs): WeatherInfo = withContext(Dispatchers.IO) {
        val loc = resolveNativeLocation(context, prefs) ?: return@withContext WeatherInfo()
        val (resolvedCity, lat, lon) = loc
        val latStr = String.format(Locale.US, "%.4f", lat)
        val lonStr = String.format(Locale.US, "%.4f", lon)

        // Primary: Official U.S. National Weather Service (NOAA api.weather.gov)
        val nwsResult = runCatching {
            val pointsReq = Request.Builder()
                .url("https://api.weather.gov/points/$latStr,$lonStr")
                .header("User-Agent", "CallixTV/1.0 (AndroidTV)")
                .header("Accept", "application/geo+json")
                .build()
            val (forecastUrl, nwsCity) = httpClient.newCall(pointsReq).execute().use { res ->
                if (!res.isSuccessful) return@use null
                val props = JSONObject(res.body?.string().orEmpty()).optJSONObject("properties") ?: return@use null
                val fUrl = props.optString("forecast", "")
                val relCity = props.optJSONObject("relativeLocation")
                    ?.optJSONObject("properties")
                    ?.optString("city", "")
                    .orEmpty()
                if (fUrl.isBlank()) null else (fUrl to relCity.ifBlank { resolvedCity })
            } ?: return@runCatching null

            val fcReq = Request.Builder()
                .url(forecastUrl)
                .header("User-Agent", "CallixTV/1.0 (AndroidTV)")
                .header("Accept", "application/geo+json")
                .build()
            httpClient.newCall(fcReq).execute().use { res ->
                if (!res.isSuccessful) return@use null
                val periods = JSONObject(res.body?.string().orEmpty())
                    .optJSONObject("properties")
                    ?.optJSONArray("periods") ?: return@use null
                if (periods.length() == 0) return@use null
                val cur = periods.getJSONObject(0)
                val temp = cur.optInt("temperature", 0)
                val shortFc = cur.optString("shortForecast", "Clear")
                val nextTemp = if (periods.length() > 1) periods.getJSONObject(1).optInt("temperature", temp) else temp
                WeatherInfo(
                    city = nwsCity,
                    tempF = temp,
                    condition = shortFc,
                    highF = maxOf(temp, nextTemp),
                    lowF = minOf(temp, nextTemp)
                )
            }
        }.getOrNull()

        if (nwsResult != null) return@withContext nwsResult

        // International fallback: Open-Meteo (for non-U.S. coordinates)
        runCatching {
            val wxUrl = "https://api.open-meteo.com/v1/forecast?latitude=$latStr&longitude=$lonStr" +
                "&current=temperature_2m,weather_code&daily=temperature_2m_max,temperature_2m_min" +
                "&temperature_unit=fahrenheit&timezone=auto&forecast_days=1"
            val wxReq = Request.Builder().url(wxUrl).build()
            httpClient.newCall(wxReq).execute().use { res ->
                val root = JSONObject(res.body?.string().orEmpty())
                val cur = root.getJSONObject("current")
                val daily = root.getJSONObject("daily")
                val temp = cur.optDouble("temperature_2m", 0.0).toInt()
                val code = cur.optInt("weather_code", 0)
                val high = daily.getJSONArray("temperature_2m_max").optDouble(0, temp.toDouble()).toInt()
                val low = daily.getJSONArray("temperature_2m_min").optDouble(0, temp.toDouble()).toInt()
                WeatherInfo(
                    city = resolvedCity,
                    tempF = temp,
                    condition = weatherCodeToLabel(code),
                    highF = high,
                    lowF = low
                )
            }
        }.getOrDefault(WeatherInfo())
    }

    private fun weatherCodeToLabel(code: Int): String = when (code) {
        0 -> "Clear Sky"
        1, 2 -> "Partly Cloudy"
        3 -> "Overcast"
        45, 48 -> "Foggy"
        51, 53, 55, 61, 63, 65 -> "Rain"
        71, 73, 75 -> "Snow"
        80, 81, 82 -> "Showers"
        95, 96, 99 -> "Thunderstorm"
        else -> "Mild"
    }

    fun loadTelemetry(context: Context, topUsage: List<String>): SystemTelemetry {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val mi = ActivityManager.MemoryInfo()
        am?.getMemoryInfo(mi)
        val ramTotalMb = mi.totalMem / (1024L * 1024L)
        val ramUsedMb = (mi.totalMem - mi.availMem) / (1024L * 1024L)

        val stat = StatFs(Environment.getDataDirectory().path)
        val totalGb = (stat.totalBytes.toDouble() / (1024.0 * 1024.0 * 1024.0)).toFloat()
        val freeGb = (stat.availableBytes.toDouble() / (1024.0 * 1024.0 * 1024.0)).toFloat()

        return SystemTelemetry(
            ramUsedMb = ramUsedMb,
            ramTotalMb = ramTotalMb,
            storageFreeGb = freeGb,
            storageTotalGb = totalGb,
            topPlatformThisWeek = topUsage.firstOrNull() ?: "Ready"
        )
    }

    fun loadInstalledApps(context: Context, prefs: LauncherPrefs): List<InstalledApp> {
        val pm = context.packageManager
        val pinnedSet = prefs.getPinnedPackages()
        val seen = LinkedHashMap<String, InstalledApp>()

        fun queryCategory(category: String) {
            val intent = Intent(Intent.ACTION_MAIN).addCategory(category)
            val resolved = pm.queryIntentActivities(intent, 0)
            for (ri in resolved) {
                val pkg = ri.activityInfo?.packageName ?: continue
                if (pkg == context.packageName || seen.containsKey(pkg)) continue
                val label = ri.loadLabel(pm)?.toString()?.trim().orEmpty().ifBlank { pkg }
                val banner = runCatching { ri.activityInfo.loadBanner(pm) }.getOrNull()
                    ?: runCatching { pm.getApplicationBanner(pkg) }.getOrNull()
                val icon = runCatching { ri.loadIcon(pm) }.getOrNull()
                val isMusic = musicKeywords.any { pkg.contains(it, ignoreCase = true) }
                val isStream = streamingKeywords.any { pkg.contains(it, ignoreCase = true) }
                val appCat = when {
                    isMusic -> "MUSIC"
                    isStream -> "STREAMING"
                    else -> "SYSTEM"
                }
                seen[pkg] = InstalledApp(
                    packageName = pkg,
                    label = label,
                    category = appCat,
                    isMedia = isStream || isMusic,
                    isPinned = pinnedSet.contains(pkg),
                    launchCount = prefs.getLaunchCount(pkg),
                    banner = banner,
                    icon = icon
                )
            }
        }

        queryCategory(Intent.CATEGORY_LEANBACK_LAUNCHER)
        queryCategory(Intent.CATEGORY_LAUNCHER)
        return seen.values.toList()
    }

    fun loadWatchNext(context: Context): List<WatchNextItem> {
        val items = mutableListOf<WatchNextItem>()
        val projection = arrayOf(
            TvContractCompat.WatchNextPrograms._ID,
            TvContractCompat.WatchNextPrograms.COLUMN_TITLE,
            TvContractCompat.WatchNextPrograms.COLUMN_EPISODE_TITLE,
            TvContractCompat.WatchNextPrograms.COLUMN_PACKAGE_NAME,
            TvContractCompat.WatchNextPrograms.COLUMN_INTENT_URI,
            TvContractCompat.WatchNextPrograms.COLUMN_POSTER_ART_URI,
            TvContractCompat.WatchNextPrograms.COLUMN_LAST_PLAYBACK_POSITION_MILLIS,
            TvContractCompat.WatchNextPrograms.COLUMN_DURATION_MILLIS,
            TvContractCompat.WatchNextPrograms.COLUMN_LAST_ENGAGEMENT_TIME_UTC_MILLIS
        )

        runCatching {
            context.contentResolver.query(
                TvContractCompat.WatchNextPrograms.CONTENT_URI,
                projection,
                null,
                null,
                null
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    val id = cursor.getLong(0).toString()
                    val title = cursor.getString(1).orEmpty().ifBlank { "Continue Watching" }
                    val ep = cursor.getString(2).orEmpty()
                    val pkg = cursor.getString(3).orEmpty()
                    val intentUri = cursor.getString(4).orEmpty()
                    val posterUri = cursor.getString(5).orEmpty()
                    val posMs = cursor.getLong(6).coerceAtLeast(0L)
                    val durMs = cursor.getLong(7).coerceAtLeast(0L)
                    val engaged = cursor.getLong(8).coerceAtLeast(0L)
                    val pct = if (durMs > 0L) ((posMs * 100L) / durMs).coerceIn(0L, 100L) else 0L
                    items.add(
                        WatchNextItem(
                            id = id,
                            title = title,
                            subtitle = ep.ifBlank { pkg.substringAfterLast('.') },
                            appPackage = pkg,
                            intentUri = intentUri,
                            posterUri = posterUri,
                            progressPct = pct,
                            lastEngagedMs = engaged
                        )
                    )
                }
            }
        }.onFailure { err ->
            Log.w("TvDataProviders", "WatchNext query failed: ${err.message}")
        }
        return items
    }

    suspend fun searchLiveCatalog(
        query: String,
        installedApps: List<InstalledApp>,
        tmdbApiKey: String = ""
    ): List<MoviePick> = withContext(Dispatchers.IO) {
        val q = query.trim()
        if (q.isBlank()) return@withContext emptyList()
        val encoded = Uri.encode(q)
        val ytPkg = installedApps.firstOrNull { it.packageName.contains("youtube.tv") }?.packageName.orEmpty()
        val fallbackPkg = installedApps.firstOrNull { it.isMedia }?.packageName ?: ytPkg

        // Primary when configured: TMDB Multi-Search (supports both v3 API Key & v4 Bearer Token)
        if (tmdbApiKey.isNotBlank()) {
            val fromTmdb = runCatching {
                val req = buildTmdbRequest("/search/multi?query=$encoded&include_adult=false", tmdbApiKey).build()
                httpClient.newCall(req).execute().use { res ->
                    if (!res.isSuccessful) return@use emptyList<MoviePick>()
                    val results = JSONObject(res.body?.string().orEmpty()).optJSONArray("results") ?: return@use emptyList()
                    buildList {
                        for (i in 0 until minOf(results.length(), 14)) {
                            val item = results.getJSONObject(i)
                            val mt = item.optString("media_type", "")
                            if (mt != "movie" && mt != "tv") continue
                            val title = (if (mt == "movie") item.optString("title") else item.optString("name")).trim()
                            if (title.isBlank()) continue
                            val date = if (mt == "movie") item.optString("release_date") else item.optString("first_air_date")
                            val posterPath = item.optString("backdrop_path", "").ifBlank { item.optString("poster_path", "") }
                            val poster = if (posterPath.isNotBlank()) "https://image.tmdb.org/t/p/w780$posterPath" else ""
                            val overview = item.optString("overview", "").trim()
                            val vote = item.optDouble("vote_average", 7.8)
                            add(
                                MoviePick(
                                    title = title,
                                    year = date.take(4).ifBlank { if (mt == "movie") "Movie" else "TV" },
                                    genre = if (mt == "movie") "Movie" else "TV Series",
                                    mediaType = if (mt == "movie") "MOVIE" else "SERIES",
                                    platform = installedApps.firstOrNull { it.packageName == fallbackPkg }?.label ?: "Watch on TV",
                                    matchPct = (vote * 10.0).toLong().coerceIn(75L, 99L),
                                    reason = cleanSnippet(overview, 82).ifBlank { "Via TMDB" },
                                    actionPackage = fallbackPkg,
                                    posterUrl = poster,
                                    overview = overview
                                )
                            )
                        }
                    }
                }
            }.getOrDefault(emptyList())
            if (fromTmdb.isNotEmpty()) return@withContext fromTmdb
        }

        coroutineScope {
            val tvDeferred = async {
                runCatching {
                    val req = Request.Builder().url("https://api.tvmaze.com/search/shows?q=$encoded").build()
                    httpClient.newCall(req).execute().use { res ->
                        if (!res.isSuccessful) return@use emptyList<MoviePick>()
                        val arr = org.json.JSONArray(res.body?.string().orEmpty())
                        buildList {
                            for (i in 0 until minOf(arr.length(), 8)) {
                                val show = arr.getJSONObject(i).optJSONObject("show") ?: continue
                                val name = show.optString("name", "").trim()
                                if (name.isBlank()) continue
                                val premiered = show.optString("premiered", "").take(4).ifBlank { "TV" }
                                val genresArr = show.optJSONArray("genres")
                                val genre = if (genresArr != null && genresArr.length() > 0) genresArr.optString(0) else "Series"
                                val net = show.optJSONObject("webChannel")?.optString("name").orEmpty()
                                    .ifBlank { show.optJSONObject("network")?.optString("name").orEmpty() }
                                    .ifBlank { "TV Series" }
                                val matchedPkg = matchPlatformPackage(net, installedApps, fallbackPkg)
                                val imgObj = show.optJSONObject("image")
                                val poster = imgObj?.optString("original").orEmpty().ifBlank { imgObj?.optString("medium").orEmpty() }
                                val summary = show.optString("summary", "").replace(Regex("<[^>]*>"), "").trim()
                                val rating = show.optJSONObject("rating")?.optDouble("average", 8.2) ?: 8.2
                                val matchPct = ((rating * 10.0).toLong()).coerceIn(78L, 99L)
                                add(
                                    MoviePick(
                                        title = name,
                                        year = premiered,
                                        genre = genre,
                                        mediaType = "SERIES",
                                        platform = net,
                                        matchPct = matchPct,
                                        reason = cleanSnippet(summary, 82).ifBlank { "TV Series on $net" },
                                        actionPackage = matchedPkg,
                                        posterUrl = poster,
                                        overview = summary
                                    )
                                )
                            }
                        }
                    }
                }.getOrDefault(emptyList())
            }

            val movieDeferred = async {
                runCatching {
                    val req = Request.Builder()
                        .url("https://itunes.apple.com/search?term=$encoded&media=movie&limit=8")
                        .build()
                    httpClient.newCall(req).execute().use { res ->
                        if (!res.isSuccessful) return@use emptyList<MoviePick>()
                        val arr = JSONObject(res.body?.string().orEmpty()).optJSONArray("results") ?: return@use emptyList()
                        buildList {
                            for (i in 0 until arr.length()) {
                                val item = arr.getJSONObject(i)
                                val name = item.optString("trackName", "").trim()
                                if (name.isBlank()) continue
                                val year = item.optString("releaseDate", "").take(4).ifBlank { "Movie" }
                                val genre = item.optString("primaryGenreName", "Movie")
                                val poster = item.optString("artworkUrl100", "").replace("100x100bb", "600x600bb")
                                val desc = item.optString("longDescription", item.optString("shortDescription", "")).trim()
                                add(
                                    MoviePick(
                                        title = name,
                                        year = year,
                                        genre = genre,
                                        mediaType = "MOVIE",
                                        platform = if (ytPkg.isNotBlank()) "YouTube (Rent/Buy)" else "Rent / Buy",
                                        matchPct = 92L,
                                        reason = cleanSnippet(desc, 82).ifBlank { "$year • $genre" },
                                        actionPackage = ytPkg.ifBlank { fallbackPkg },
                                        posterUrl = poster,
                                        overview = desc,
                                        accessType = "RENT / BUY"
                                    )
                                )
                            }
                        }
                    }
                }.getOrDefault(emptyList())
            }

            (movieDeferred.await() + tvDeferred.await())
                .distinctBy { "${it.mediaType}:${it.title.lowercase(Locale.US)}" }
        }
    }

    // Official TMDB US watch-provider IDs mapped to installed Android TV subscription streaming apps
    private data class ProviderRule(val tmdbId: Int, val pkgHint: String, val displayName: String)

    private val subscriptionProviderRules = listOf(
        ProviderRule(8, "netflix", "Netflix"),
        ProviderRule(1899, "wbd.stream", "HBO Max"),
        ProviderRule(15, "hulu", "Hulu"),
        ProviderRule(337, "disney", "Disney+"),
        ProviderRule(9, "amazonvideo", "Prime Video"),
        ProviderRule(386, "peacock", "Peacock"),
        ProviderRule(387, "peacock", "Peacock"),
        ProviderRule(531, "paramount", "Paramount+"),
        ProviderRule(531, "cbs", "Paramount+"),
        ProviderRule(2303, "paramount", "Paramount+"),
        ProviderRule(2303, "cbs", "Paramount+"),
        ProviderRule(2616, "paramount", "Paramount+"),
        ProviderRule(2616, "cbs", "Paramount+"),
        ProviderRule(1770, "paramount", "Paramount+"),
        ProviderRule(1770, "cbs", "Paramount+"),
        ProviderRule(283, "crunchyroll", "Crunchyroll"),
        ProviderRule(350, "apple", "Apple TV+"),
        ProviderRule(73, "tubi", "Tubi"),
        ProviderRule(300, "pluto", "Pluto TV"),
        ProviderRule(538, "plex", "Plex")
    )

    private fun installedSubscriptionProviders(installedApps: List<InstalledApp>): List<Pair<ProviderRule, InstalledApp>> {
        val out = mutableListOf<Pair<ProviderRule, InstalledApp>>()
        val seenIds = mutableSetOf<Int>()
        for (rule in subscriptionProviderRules) {
            if (rule.tmdbId in seenIds) continue
            val app = installedApps.firstOrNull { it.packageName.contains(rule.pkgHint, ignoreCase = true) }
            if (app != null) {
                seenIds.add(rule.tmdbId)
                out.add(rule to app)
            }
        }
        return out
    }

    private fun resolveProviderFromTmdbJson(
        usObj: JSONObject?,
        installedApps: List<InstalledApp>,
        fallbackSubApp: InstalledApp?,
        ytPkg: String
    ): WatchProviderInfo {
        if (usObj == null) {
            return WatchProviderInfo(
                platform = "Check Streaming",
                actionPackage = "",
                accessType = "RENT / BUY",
                detailLine = "Not listed on your installed base subscription apps — may require Rent/Buy or another service"
            )
        }

        fun extractNames(key: String): List<Pair<Int, String>> {
            val arr = usObj.optJSONArray(key) ?: return emptyList()
            return buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optInt("provider_id", -1)
                    val name = o.optString("provider_name", "").trim()
                    if (id > 0 && name.isNotBlank()) add(id to name)
                }
            }
        }

        val installedMap = installedSubscriptionProviders(installedApps).associateBy { it.first.tmdbId }
        val flatrate = extractNames("flatrate")
        val freeList = extractNames("free") + extractNames("ads")
        val rentList = extractNames("rent")
        val buyList = extractNames("buy")

        // 1. FIRST PRIORITY: Included with subscription on an app the user already has installed!
        val matchedFlat = flatrate.mapNotNull { (id, _) -> installedMap[id] }
        if (matchedFlat.isNotEmpty()) {
            val primary = matchedFlat.first()
            val names = matchedFlat.map { it.first.displayName }.distinct().joinToString(", ")
            return WatchProviderInfo(
                platform = primary.first.displayName,
                actionPackage = primary.second.packageName,
                accessType = "INCLUDED",
                detailLine = "Included with your subscription on $names"
            )
        }

        // 2. SECOND PRIORITY: Free / Ad-supported on an installed app (e.g. Tubi, Pluto, Plex)
        val matchedFree = freeList.mapNotNull { (id, _) -> installedMap[id] }
        if (matchedFree.isNotEmpty()) {
            val primary = matchedFree.first()
            val names = matchedFree.map { it.first.displayName }.distinct().joinToString(", ")
            return WatchProviderInfo(
                platform = primary.first.displayName,
                actionPackage = primary.second.packageName,
                accessType = "FREE",
                detailLine = "Free to stream on $names"
            )
        }

        fun isAddOnChannelName(name: String): Boolean {
            val lower = name.lowercase(Locale.US)
            return lower.contains("channel") ||
                lower.contains("add-on") ||
                lower.contains("addon") ||
                (lower.contains("amazon") && !lower.startsWith("amazon prime") && !lower.equals("amazon video")) ||
                (lower.contains("hulu") && !lower.equals("hulu")) ||
                (lower.contains("apple tv") && !lower.equals("apple tv+") && !lower.equals("apple tv"))
        }

        fun extractAddOnHost(name: String): String {
            val lower = name.lowercase(Locale.US)
            return when {
                lower.contains("amazon") || lower.contains("prime") -> "Prime Video"
                lower.contains("hulu") -> "Hulu"
                lower.contains("apple tv") -> "Apple TV+"
                lower.contains("roku") -> "The Roku Channel"
                lower.contains("youtube") -> "YouTube"
                else -> "another app"
            }
        }

        // 3. THIRD PRIORITY: Paid Add-On Channel inside an app (e.g. "HBO Max Amazon Channel", "Starz Hulu Channel")
        //    OR a separate subscription service not currently installed
        if (flatrate.isNotEmpty()) {
            val firstSub = flatrate.first().second
            val allSubs = flatrate.map { it.second }.distinct().take(3).joinToString(", ")
            val isAddOn = isAddOnChannelName(firstSub) || flatrate.all { isAddOnChannelName(it.second) }
            if (isAddOn) {
                val host = extractAddOnHost(firstSub)
                val hostPkg = matchPlatformPackage(host, installedApps, "")
                return WatchProviderInfo(
                    platform = firstSub,
                    actionPackage = hostPkg,
                    accessType = "ADD-ON",
                    detailLine = "Requires extra paid add-on inside $host ($firstSub) — not included in base subscription"
                )
            }
            val exactPkg = matchPlatformPackage(firstSub, installedApps, "")
            return WatchProviderInfo(
                platform = firstSub,
                actionPackage = exactPkg,
                accessType = "EXTRA SUB",
                detailLine = "Requires separate subscription ($allSubs) — not included in your installed base apps"
            )
        }

        // 4. LAST OPTION: Rent or Buy (YouTube / Google TV / Prime / Apple TV)
        val hasRent = rentList.isNotEmpty()
        val hasBuy = buyList.isNotEmpty()
        val rbType = when {
            hasRent && hasBuy -> "RENT / BUY"
            hasRent -> "RENT"
            hasBuy -> "BUY"
            else -> "RENT / BUY"
        }
        val rbNames = (rentList + buyList).map { it.second }.distinct()
        // Pick a Rent/Buy provider whose app is actually installed (Prime Video, YouTube, Google Play Movies, Vudu, Apple TV)
        val installedRbMatch = rbNames.firstOrNull { name ->
            matchPlatformPackage(name, installedApps, "").isNotBlank()
        }
        val primaryName = installedRbMatch
            ?: rbNames.firstOrNull { it.contains("YouTube", true) || it.contains("Google", true) }
            ?: rbNames.firstOrNull()
            ?: "YouTube"
        val rbPkg = matchPlatformPackage(primaryName, installedApps, ytPkg)
        val detail = if (rbNames.isNotEmpty()) {
            "$rbType required (not included on your installed subscription apps) • Available on ${rbNames.joinToString(", ")}"
        } else {
            "$rbType required — not currently included on your installed subscription apps"
        }
        return WatchProviderInfo(
            platform = primaryName,
            actionPackage = rbPkg,
            accessType = rbType,
            detailLine = detail
        )
    }

    private fun fetchTmdbWatchProviderById(
        tmdbId: Int,
        mediaType: String,
        tmdbApiKey: String,
        installedApps: List<InstalledApp>,
        fallbackSubApp: InstalledApp?,
        ytPkg: String
    ): WatchProviderInfo? = runCatching {
        val kind = if (mediaType.equals("MOVIE", true)) "movie" else "tv"
        val req = buildTmdbRequest("/$kind/$tmdbId/watch/providers", tmdbApiKey).build()
        httpClient.newCall(req).execute().use { res ->
            if (!res.isSuccessful) return@use null
            val us = JSONObject(res.body?.string().orEmpty())
                .optJSONObject("results")
                ?.optJSONObject("US")
            resolveProviderFromTmdbJson(us, installedApps, fallbackSubApp, ytPkg)
        }
    }.getOrNull()

    /**
     * Fetches live US streaming/rent/buy availability for a title (used in the Title Detail Modal
     * so users immediately know whether a title is included on their installed apps or requires Rent/Buy).
     */
    /**
     * Fallback TMDB review fetcher (`GET /{movie|tv}/{id}/reviews`) used when Trakt has no reviews.
     */
    suspend fun fetchTmdbReviewsFallback(
        title: String,
        mediaType: String,
        tmdbApiKey: String
    ): MediaReviewsBundle? = withContext(Dispatchers.IO) {
        if (tmdbApiKey.isBlank() || title.isBlank()) return@withContext null
        runCatching {
            val encoded = Uri.encode(title.trim())
            val kind = if (mediaType.equals("MOVIE", true)) "movie" else "tv"
            val searchReq = buildTmdbRequest("/search/$kind?query=$encoded&page=1", tmdbApiKey).build()
            var tmdbId = -1
            var voteAvg: Double? = null
            var voteCount = 0
            httpClient.newCall(searchReq).execute().use { res ->
                if (!res.isSuccessful) return@use
                val arr = JSONObject(res.body?.string().orEmpty()).optJSONArray("results") ?: return@use
                if (arr.length() > 0) {
                    val first = arr.getJSONObject(0)
                    tmdbId = first.optInt("id", -1)
                    val v = first.optDouble("vote_average", -1.0)
                    if (v > 0.0) voteAvg = v
                    voteCount = first.optInt("vote_count", 0)
                }
            }
            if (tmdbId <= 0) return@runCatching null

            val revReq = buildTmdbRequest("/$kind/$tmdbId/reviews?page=1", tmdbApiKey).build()
            val reviews = httpClient.newCall(revReq).execute().use { res ->
                if (!res.isSuccessful) return@use emptyList<MediaReview>()
                val arr = JSONObject(res.body?.string().orEmpty()).optJSONArray("results") ?: return@use emptyList()
                buildList {
                    for (i in 0 until minOf(arr.length(), 5)) {
                        val o = arr.getJSONObject(i)
                        val text = o.optString("content", "").trim()
                        if (text.length < 15) continue
                        val author = o.optString("author", "TMDB Viewer").ifBlank { "TMDB Viewer" }
                        val rating = o.optJSONObject("author_details")?.optDouble("rating", -1.0)
                            ?.takeIf { it > 0.0 }?.toInt()?.coerceIn(1, 10)
                        add(MediaReview(author = author, text = text.take(650), rating = rating, isSpoiler = false, source = "TMDB"))
                    }
                }
            }
            MediaReviewsBundle(communityScore = voteAvg, voteCount = voteCount, source = "TMDB", reviews = reviews)
        }.getOrNull()
    }

    suspend fun fetchWatchProviderDetails(
        title: String,
        mediaType: String,
        tmdbApiKey: String,
        installedApps: List<InstalledApp>
    ): WatchProviderInfo? = withContext(Dispatchers.IO) {
        if (tmdbApiKey.isBlank() || title.isBlank()) return@withContext null
        val ytPkg = installedApps.firstOrNull { it.packageName.contains("youtube.tv", true) }?.packageName.orEmpty()
        val fallbackSub = installedSubscriptionProviders(installedApps).firstOrNull()?.second
        runCatching {
            val encoded = Uri.encode(title.trim())
            val kind = if (mediaType.equals("MOVIE", true)) "movie" else "tv"
            val searchReq = buildTmdbRequest("/search/$kind?query=$encoded&page=1", tmdbApiKey).build()
            val tmdbId = httpClient.newCall(searchReq).execute().use { res ->
                if (!res.isSuccessful) return@use -1
                val arr = JSONObject(res.body?.string().orEmpty()).optJSONArray("results") ?: return@use -1
                if (arr.length() == 0) -1 else arr.getJSONObject(0).optInt("id", -1)
            }
            if (tmdbId <= 0) return@runCatching null
            fetchTmdbWatchProviderById(tmdbId, mediaType, tmdbApiKey, installedApps, fallbackSub, ytPkg)
        }.getOrNull()
    }

    /**
     * Fetches "More Like This" recommendations for a selected movie or TV series using TMDB's
     * `/recommendations` (with `/similar` fallback), enriched with live streaming availability
     * filtered to installed apps (allowing INCLUDED/FREE/ADD-ON/RENT-OR-BUY on installed apps).
     */
    suspend fun fetchMoreLikeThis(
        title: String,
        mediaType: String,
        tmdbApiKey: String,
        installedApps: List<InstalledApp>,
        excludeNormalized: Set<String> = emptySet(),
        localCatalogFallback: List<MoviePick> = emptyList()
    ): List<MoviePick> = withContext(Dispatchers.IO) {
        val selfNorm = normalizeWatchTitle(title)
        val excluded = excludeNormalized + selfNorm
        val isMovie = MediaKind.isMovie(mediaType)
        val kind = if (isMovie) "movie" else "tv"
        val resolvedMediaType = if (isMovie) MediaKind.MOVIE.apiValue else MediaKind.SERIES.apiValue
        val ytPkg = installedApps.firstOrNull { it.packageName.contains("youtube.tv", true) }?.packageName.orEmpty()
        val fallbackSub = installedSubscriptionProviders(installedApps).firstOrNull()?.second
        val fallbackPkg = fallbackSub?.packageName
            ?: installedApps.firstOrNull { it.isMedia && !it.packageName.contains("youtube", true) }?.packageName
            ?: ytPkg

        if (tmdbApiKey.isNotBlank() && title.isNotBlank()) {
            val tmdbPicks = runCatching {
                val encoded = Uri.encode(title.trim())
                val searchReq = buildTmdbRequest("/search/$kind?query=$encoded&page=1", tmdbApiKey).build()
                val tmdbId = httpClient.newCall(searchReq).execute().use { res ->
                    if (!res.isSuccessful) return@use -1
                    val arr = JSONObject(res.body?.string().orEmpty()).optJSONArray("results") ?: return@use -1
                    if (arr.length() == 0) -1 else arr.getJSONObject(0).optInt("id", -1)
                }
                if (tmdbId <= 0) return@runCatching emptyList<MoviePick>()

                fun parseTmdbArray(endpoint: String): List<Triple<Int, MoviePick, Double>> {
                    val req = buildTmdbRequest(endpoint, tmdbApiKey).build()
                    return httpClient.newCall(req).execute().use { res ->
                        if (!res.isSuccessful) return@use emptyList()
                        val arr = JSONObject(res.body?.string().orEmpty()).optJSONArray("results") ?: return@use emptyList()
                        buildList {
                            for (i in 0 until arr.length()) {
                                val obj = arr.getJSONObject(i)
                                val id = obj.optInt("id", -1)
                                val itemTitle = if (isMovie) {
                                    obj.optString("title", "").ifBlank { obj.optString("original_title", "") }
                                } else {
                                    obj.optString("name", "").ifBlank { obj.optString("original_name", "") }
                                }.trim()
                                if (itemTitle.isBlank()) continue
                                val norm = normalizeWatchTitle(itemTitle)
                                if (norm.isBlank() || excluded.contains(norm)) continue
                                val rawDate = if (isMovie) obj.optString("release_date", "") else obj.optString("first_air_date", "")
                                val year = rawDate.take(4).ifBlank { if (isMovie) "Movie" else "Series" }
                                val backdrop = obj.optString("backdrop_path", "").trim()
                                val poster = obj.optString("poster_path", "").trim()
                                val imgUrl = when {
                                    backdrop.isNotBlank() && backdrop != "null" -> "${NetworkConfig.TMDB_IMAGE_BASE_URL}/w780$backdrop"
                                    poster.isNotBlank() && poster != "null" -> "${NetworkConfig.TMDB_IMAGE_BASE_URL}/w500$poster"
                                    else -> ""
                                }
                                val voteAvg = obj.optDouble("vote_average", 7.4)
                                val matchPct = (voteAvg * 10.0).toLong().coerceIn(
                                    WatchThresholds.MIN_DISPLAY_MATCH_PCT,
                                    WatchThresholds.MAX_DISPLAY_MATCH_PCT
                                )
                                val overview = obj.optString("overview", "").trim()
                                add(
                                    Triple(
                                        id,
                                        MoviePick(
                                            title = itemTitle,
                                            year = year,
                                            genre = if (isMovie) MediaKind.MOVIE.displayLabel else MediaKind.SERIES.displayLabel,
                                            mediaType = resolvedMediaType,
                                            platform = fallbackSub?.label ?: "Watch on TV",
                                            matchPct = matchPct,
                                            reason = "Similar to $title",
                                            actionPackage = fallbackPkg,
                                            posterUrl = imgUrl,
                                            overview = overview
                                        ),
                                        voteAvg
                                    )
                                )
                            }
                        }
                    }
                }

                val recs = parseTmdbArray("/$kind/$tmdbId/recommendations?page=1")
                val combined = if (recs.size < UiConstants.MORE_LIKE_THIS_MIN_TMDB_RESULTS) {
                    (recs + parseTmdbArray("/$kind/$tmdbId/similar?page=1"))
                        .distinctBy { normalizeWatchTitle(it.second.title) }
                } else {
                    recs
                }.take(UiConstants.MORE_LIKE_THIS_LIMIT + 4)

                // Resolve live streaming availability in parallel & drop uninstalled EXTRA SUB services
                coroutineScope {
                    combined.map { (id, basePick, _) ->
                        async {
                            val prov = if (id > 0) {
                                fetchTmdbWatchProviderById(id, resolvedMediaType, tmdbApiKey, installedApps, fallbackSub, ytPkg)
                            } else null
                            if (prov != null) {
                                basePick.copy(
                                    platform = prov.platform.ifBlank { basePick.platform },
                                    actionPackage = prov.actionPackage.ifBlank { basePick.actionPackage },
                                    accessType = prov.accessType
                                )
                            } else {
                                basePick
                            }
                        }
                    }.awaitAll()
                }.filterNot { ContentAccessType.fromRaw(it.accessType) == ContentAccessType.EXTRA_SUB }
                    .sortedBy { accessPriority(it.accessType) }
                    .take(UiConstants.MORE_LIKE_THIS_LIMIT)
            }.getOrDefault(emptyList())

            if (tmdbPicks.isNotEmpty()) return@withContext tmdbPicks
        }

        // Local catalog fallback when offline or TMDB key is not configured
        localCatalogFallback
            .filter { p ->
                val norm = normalizeWatchTitle(p.title)
                norm.isNotBlank() && !excluded.contains(norm) && MediaKind.isMovie(p.mediaType) == isMovie
            }
            .distinctBy { normalizeWatchTitle(it.title) }
            .take(UiConstants.MORE_LIKE_THIS_LIMIT)
    }

    private fun accessPriority(accessType: String): Int = when (accessType.uppercase(Locale.US)) {
        "INCLUDED" -> 0
        "FREE" -> 1
        "ADD-ON" -> 2
        "EXTRA SUB", "SUBSCRIPTION", "" -> 3
        else -> 4 // RENT / BUY always last!
    }

    /**
     * Fetches fresh, rotating Movies & TV Shows for a Discover mood/genre (e.g. Thriller, Sci-Fi, Anime).
     * Prioritizes titles INCLUDED on the user's installed subscription apps first, putting Rent/Buy (YouTube) last!
     */
    suspend fun discoverByGenre(
        mood: String,
        pageSeed: Int,
        installedApps: List<InstalledApp>,
        tmdbApiKey: String = ""
    ): List<MoviePick> = withContext(Dispatchers.IO) {
        val installedSubs = installedSubscriptionProviders(installedApps)
        val fallbackSubApp = installedSubs.firstOrNull()?.second
        val fallbackPkg = fallbackSubApp?.packageName
            ?: installedApps.firstOrNull { it.isMedia && !it.packageName.contains("youtube", true) }?.packageName
            ?: installedApps.firstOrNull { it.isMedia }?.packageName.orEmpty()
        val ytPkg = installedApps.firstOrNull { it.packageName.contains("youtube.tv") }?.packageName ?: fallbackPkg
        val page = (pageSeed % 6) + 1

        // 1. TMDB Discover API (filtered to the user's installed subscription apps FIRST!)
        if (tmdbApiKey.isNotBlank()) {
            val movieGenreId = when (mood.lowercase(Locale.US)) {
                "sci-fi" -> "878"
                "thriller" -> "53"
                "anime" -> "16"
                "action" -> "28"
                "comedy" -> "35"
                "drama" -> "18"
                "horror" -> "27"
                "documentary" -> "99"
                "mystery" -> "9648"
                "fantasy" -> "14"
                "crime" -> "80"
                "adventure" -> "12"
                "family" -> "10751"
                else -> ""
            }
            val tvGenreId = when (mood.lowercase(Locale.US)) {
                "sci-fi" -> "10765"
                "thriller" -> "9648"
                "anime" -> "16"
                "action" -> "10759"
                "comedy" -> "35"
                "drama" -> "18"
                "horror" -> "9648"
                "documentary" -> "99"
                "mystery" -> "9648"
                "fantasy" -> "10765"
                "crime" -> "80"
                "adventure" -> "10759"
                "family" -> "10751"
                else -> ""
            }
            val providerIdsParam = installedSubs.map { it.first.tmdbId }.distinct().joinToString("|")
            val providerFilter = if (providerIdsParam.isNotBlank()) {
                "&watch_region=US&with_watch_providers=${Uri.encode(providerIdsParam)}&with_watch_monetization_types=flatrate|free|ads"
            } else {
                "&watch_region=US&with_watch_monetization_types=flatrate|free|ads"
            }

            val fromTmdb = coroutineScope {
                suspend fun fetchKind(kind: String, mediaType: String, genreId: String): List<MoviePick> {
                    val gParam = if (genreId.isNotBlank()) "&with_genres=$genreId" else ""
                    val rawItems = runCatching {
                        val req = buildTmdbRequest("/discover/$kind?sort_by=popularity.desc&page=$page$gParam$providerFilter", tmdbApiKey).build()
                        httpClient.newCall(req).execute().use { res ->
                            if (!res.isSuccessful) return@use emptyList<JSONObject>()
                            val arr = JSONObject(res.body?.string().orEmpty()).optJSONArray("results") ?: return@use emptyList()
                            (0 until minOf(arr.length(), 10)).map { arr.getJSONObject(it) }
                        }
                    }.getOrDefault(emptyList())

                    return rawItems.map { item ->
                        async {
                            val tmdbId = item.optInt("id", -1)
                            val title = (if (mediaType == "MOVIE") item.optString("title") else item.optString("name")).trim()
                            if (title.isBlank()) return@async null
                            val posterPath = item.optString("backdrop_path", "").ifBlank { item.optString("poster_path", "") }
                            val poster = if (posterPath.isNotBlank()) "https://image.tmdb.org/t/p/w780$posterPath" else ""
                            val overview = item.optString("overview", "").trim()
                            val vote = item.optDouble("vote_average", 7.8)
                            val year = (if (mediaType == "MOVIE") item.optString("release_date") else item.optString("first_air_date"))
                                .take(4).ifBlank { if (mediaType == "MOVIE") "Movie" else "TV" }

                            val prov = if (tmdbId > 0) {
                                fetchTmdbWatchProviderById(tmdbId, mediaType, tmdbApiKey, installedApps, fallbackSubApp, ytPkg)
                            } else null

                            MoviePick(
                                title = title,
                                year = year,
                                genre = if (mood == "All") (if (mediaType == "MOVIE") "Trending Movie" else "Trending Series") else mood,
                                mediaType = mediaType,
                                platform = prov?.platform ?: "Streaming",
                                matchPct = (vote * 10.0).toLong().coerceIn(75L, 99L),
                                reason = cleanSnippet(overview, 82).ifBlank { prov?.detailLine ?: "$mood pick" },
                                actionPackage = prov?.actionPackage.orEmpty(),
                                posterUrl = poster,
                                overview = overview,
                                accessType = prov?.accessType.orEmpty()
                            )
                        }
                    }.awaitAll().filterNotNull()
                }

                val mDef = async { fetchKind("movie", "MOVIE", movieGenreId) }
                val tDef = async { fetchKind("tv", "SERIES", tvGenreId) }
                val combined = (mDef.await() + tDef.await())
                // Keep titles available on the user's INSTALLED apps (included, free, add-on, or rent/buy inside an installed app);
                // strictly drop uninstalled subscription services (like FuboTV)!
                val installedOnly = if (installedSubs.isNotEmpty()) {
                    combined.filter { p ->
                        val at = p.accessType.uppercase(Locale.US)
                        at == "INCLUDED" || at == "FREE" || at == "ADD-ON" ||
                            ((at.contains("RENT") || at.contains("BUY")) && p.actionPackage.isNotBlank())
                    }
                } else combined
                (if (installedOnly.isNotEmpty()) installedOnly else combined)
                    .shuffled(java.util.Random(pageSeed.toLong()))
                    .sortedBy { accessPriority(it.accessType) }
            }
            if (fromTmdb.isNotEmpty()) return@withContext fromTmdb
        }

        // 2. Keyless rotating live pools (iTunes Movies + TVMaze Shows) — fresh set on every Refresh/click
        val seedPools = mapOf(
            "sci-fi" to listOf("sci-fi", "space", "cyberpunk", "alien", "galaxy", "future", "quantum", "dystopia"),
            "thriller" to listOf("thriller", "mystery", "crime", "detective", "suspense", "heist", "spy", "conspiracy"),
            "anime" to listOf("anime", "samurai", "dragon", "tokyo", "shonen", "demon", "mecha", "spirit"),
            "action" to listOf("action", "mission", "warrior", "agent", "assassin", "vengeance", "tactical", "hero"),
            "comedy" to listOf("comedy", "funny", "buddy", "wedding", "vacation", "office", "superbad", "party"),
            "drama" to listOf("drama", "crown", "empire", "dynasty", "justice", "legend", "story", "brotherhood"),
            "family" to listOf("pixar", "disney", "adventure", "magic", "princess", "dreamworks", "animal", "wonder"),
            "all" to listOf("award", "epic", "journey", "shadow", "star", "chronicles", "midnight", "horizon")
        )
        val pool = seedPools[mood.lowercase(Locale.US)] ?: seedPools["all"]!!
        val term1 = pool[pageSeed % pool.size]
        val term2 = pool[(pageSeed + 3) % pool.size]

        coroutineScope {
            val m1 = async { fetchItunesMoviesByTerm(term1, mood, ytPkg, fallbackPkg) }
            val m2 = async { fetchItunesMoviesByTerm(term2, mood, ytPkg, fallbackPkg) }
            val t1 = async { fetchTvMazeShowsByTerm(term1, mood, installedApps, fallbackPkg) }
            val t2 = async { fetchTvMazeShowsByTerm(term2, mood, installedApps, fallbackPkg) }
            (m1.await() + m2.await() + t1.await() + t2.await())
                .distinctBy { "${it.mediaType}:${it.title.lowercase(Locale.US)}" }
                .shuffled(java.util.Random(pageSeed.toLong() + System.currentTimeMillis() / 1000L))
        }
    }

    private fun cleanSnippet(text: String, maxLen: Int = 82): String {
        val clean = text.trim().replace(Regex("\\s+"), " ")
        if (clean.length <= maxLen) return clean
        val cut = clean.take(maxLen)
        val lastSpace = cut.lastIndexOf(' ')
        val trimmed = if (lastSpace > maxLen / 2) cut.substring(0, lastSpace) else cut
        return trimmed.trimEnd('.', ',', ';', ':') + "…"
    }

    private fun fetchItunesMoviesByTerm(term: String, mood: String, ytPkg: String, fallbackPkg: String): List<MoviePick> = runCatching {
        val enc = Uri.encode(term)
        val req = Request.Builder().url("https://itunes.apple.com/search?term=$enc&media=movie&limit=10").build()
        httpClient.newCall(req).execute().use { res ->
            if (!res.isSuccessful) return@use emptyList()
            val arr = JSONObject(res.body?.string().orEmpty()).optJSONArray("results") ?: return@use emptyList()
            buildList {
                for (i in 0 until arr.length()) {
                    val item = arr.getJSONObject(i)
                    val name = item.optString("trackName", "").trim()
                    if (name.isBlank()) continue
                    val year = item.optString("releaseDate", "").take(4).ifBlank { "Movie" }
                    val genre = item.optString("primaryGenreName", if (mood == "All") "Movie" else mood)
                    val poster = item.optString("artworkUrl100", "").replace("100x100bb", "600x600bb")
                    val desc = item.optString("longDescription", item.optString("shortDescription", "")).trim()
                    add(
                        MoviePick(
                            title = name,
                            year = year,
                            genre = genre,
                            mediaType = "MOVIE",
                            platform = if (ytPkg.isNotBlank()) "YouTube" else "Movies",
                            matchPct = (86L + (i % 13)).coerceAtMost(98L),
                            reason = cleanSnippet(desc, 82).ifBlank { "$mood • $year" },
                            actionPackage = fallbackPkg,
                            posterUrl = poster,
                            overview = desc
                        )
                    )
                }
            }
        }
    }.getOrDefault(emptyList())

    private fun fetchTvMazeShowsByTerm(term: String, mood: String, installedApps: List<InstalledApp>, fallbackPkg: String): List<MoviePick> = runCatching {
        val enc = Uri.encode(term)
        val req = Request.Builder().url("https://api.tvmaze.com/search/shows?q=$enc").build()
        httpClient.newCall(req).execute().use { res ->
            if (!res.isSuccessful) return@use emptyList()
            val arr = org.json.JSONArray(res.body?.string().orEmpty())
            buildList {
                for (i in 0 until minOf(arr.length(), 10)) {
                    val show = arr.getJSONObject(i).optJSONObject("show") ?: continue
                    val name = show.optString("name", "").trim()
                    if (name.isBlank()) continue
                    val premiered = show.optString("premiered", "").take(4).ifBlank { "TV" }
                    val genresArr = show.optJSONArray("genres")
                    val genre = if (genresArr != null && genresArr.length() > 0) genresArr.optString(0) else if (mood == "All") "Series" else mood
                    val net = show.optJSONObject("webChannel")?.optString("name").orEmpty()
                        .ifBlank { show.optJSONObject("network")?.optString("name").orEmpty() }
                        .ifBlank { "TV Series" }
                    val matchedPkg = matchPlatformPackage(net, installedApps, fallbackPkg)
                    val imgObj = show.optJSONObject("image")
                    val poster = imgObj?.optString("original").orEmpty().ifBlank { imgObj?.optString("medium").orEmpty() }
                    val summary = show.optString("summary", "").replace(Regex("<[^>]*>"), "").trim()
                    val rating = show.optJSONObject("rating")?.optDouble("average", 8.1) ?: 8.1
                    add(
                        MoviePick(
                            title = name,
                            year = premiered,
                            genre = genre,
                            mediaType = "SERIES",
                            platform = net,
                            matchPct = (rating * 10.0).toLong().coerceIn(78L, 98L),
                            reason = cleanSnippet(summary, 82).ifBlank { "$mood series on $net" },
                            actionPackage = matchedPkg,
                            posterUrl = poster,
                            overview = summary
                        )
                    )
                }
            }
        }
    }.getOrDefault(emptyList())

    private fun matchPlatformPackage(networkName: String, apps: List<InstalledApp>, fallback: String): String {
        val n = networkName.lowercase(Locale.US)
        val hint = when {
            n.contains("netflix") -> "netflix"
            n.contains("hbo") || n.contains("max") -> "wbd.stream"
            n.contains("hulu") || n.contains("fx") -> "hulu"
            n.contains("disney") -> "disney"
            n.contains("paramount") || n.contains("cbs") -> "cbs.ott"
            n.contains("apple") -> "apple"
            n.contains("crunchy") -> "crunchyroll"
            n.contains("amazon") || n.contains("prime") -> "amazonvideo"
            n.contains("peacock") || n.contains("nbc") -> "peacock"
            n.contains("tubi") -> "tubi"
            n.contains("pluto") -> "pluto"
            n.contains("plex") -> "plex"
            n.contains("youtube") || n.contains("google play") || n.contains("google tv") -> "youtube.tv"
            n.contains("vudu") || n.contains("fandango") -> "vudu"
            else -> ""
        }
        if (hint.isNotBlank()) {
            apps.firstOrNull { it.packageName.contains(hint, ignoreCase = true) }?.let { return it.packageName }
        }
        return fallback
    }

    private val directTitleUrls = mapOf(
        "3 body problem" to "https://www.netflix.com/title/81024821",
        "dark" to "https://www.netflix.com/title/80100172",
        "glass onion" to "https://www.netflix.com/title/81458416",
        "dune: part two" to "https://play.max.com/search?q=Dune%3A%20Part%20Two",
        "the batman" to "https://play.max.com/search?q=The%20Batman",
        "the last of us" to "https://play.max.com/search?q=The%20Last%20of%20Us",
        "andor" to "https://www.disneyplus.com/search?q=Andor",
        "inside out 2" to "https://www.disneyplus.com/search?q=Inside%20Out%202",
        "solo leveling" to "https://www.crunchyroll.com/search?q=Solo%20Leveling",
        "frieren: beyond journey's end" to "https://www.crunchyroll.com/search?q=Frieren",
        "fallout" to "https://app.primevideo.com/search?phrase=Fallout",
        "interstellar" to "https://app.primevideo.com/search?phrase=Interstellar",
        "oppenheimer" to "https://www.peacocktv.com/watch/search?q=Oppenheimer"
    )

    fun launchTitleOrSearch(context: Context, prefs: LauncherPrefs, pick: MoviePick) {
        val pkg = pick.actionPackage
        val title = pick.title.trim()
        if (pkg.isBlank()) return

        val encoded = Uri.encode(title)
        // Hulu's Android TV app (com.hulu.livingroomplus) rejects https://www.hulu.com/search?q=... as an invalid
        // entity URL, but natively supports Intent.ACTION_SEARCH with SearchManager.QUERY!
        if (pkg.contains("hulu", ignoreCase = true) && title.isNotBlank()) {
            val huluSearch = Intent(Intent.ACTION_SEARCH)
                .setPackage(pkg)
                .putExtra(android.app.SearchManager.QUERY, title)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (runCatching { context.startActivity(huluSearch) }.isSuccess) {
                prefs.recordLaunch(pkg)
                return
            }
            launchApp(context, prefs, pkg)
            return
        }

        val directUrl = directTitleUrls[title.lowercase(Locale.US)]
        val appSearchUrl = when {
            pkg.contains("youtube.tv", true) -> "https://www.youtube.com/results?search_query=$encoded"
            pkg.contains("netflix", true) -> "https://www.netflix.com/search?q=$encoded"
            pkg.contains("wbd.stream", true) -> "https://play.max.com/search?q=$encoded"
            pkg.contains("disney", true) -> "https://www.disneyplus.com/search?q=$encoded"
            pkg.contains("amazonvideo", true) -> "https://app.primevideo.com/search?phrase=$encoded"
            pkg.contains("crunchyroll", true) -> "https://www.crunchyroll.com/search?q=$encoded"
            pkg.contains("peacock", true) -> "https://www.peacocktv.com/watch/search?q=$encoded"
            else -> null
        }

        // Try direct title deep link first, then app-scoped search deep link, then fallback to app launch
        val candidates = listOfNotNull(directUrl, appSearchUrl).distinct()
        for (url in candidates) {
            val deepIntent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                .setPackage(pkg)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (runCatching { context.startActivity(deepIntent) }.isSuccess) {
                prefs.recordLaunch(pkg)
                return
            }
        }
        launchApp(context, prefs, pkg)
    }

    fun launchApp(context: Context, prefs: LauncherPrefs, packageName: String) {
        if (packageName.isBlank()) return
        val pm = context.packageManager
        val intent = pm.getLeanbackLaunchIntentForPackage(packageName)
            ?: pm.getLaunchIntentForPackage(packageName)
            ?: return
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        prefs.recordLaunch(packageName)
        runCatching { context.startActivity(intent) }
    }

    fun launchWatchNext(context: Context, prefs: LauncherPrefs, item: WatchNextItem) {
        if (item.intentUri.isNotBlank()) {
            val parsed = runCatching { Intent.parseUri(item.intentUri, Intent.URI_INTENT_SCHEME) }.getOrNull()
            if (parsed != null) {
                parsed.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (runCatching { context.startActivity(parsed) }.isSuccess) {
                    if (item.appPackage.isNotBlank()) prefs.recordLaunch(item.appPackage)
                    return
                }
            }
            val viewIntent = Intent(Intent.ACTION_VIEW, Uri.parse(item.intentUri))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (runCatching { context.startActivity(viewIntent) }.isSuccess) {
                if (item.appPackage.isNotBlank()) prefs.recordLaunch(item.appPackage)
                return
            }
        }
        launchApp(context, prefs, item.appPackage)
    }

    fun openAndroidSettings(context: Context) {
        runCatching {
            context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    fun openUsageAccessSettings(context: Context) {
        runCatching {
            context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}
