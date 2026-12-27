package com.blood.tvlauncher

import android.accounts.AccountManager
import android.app.ActivityManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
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
import java.util.concurrent.TimeUnit

class LauncherPrefs(context: Context) {
    private val prefs = context.getSharedPreferences("blood_tv_prefs", Context.MODE_PRIVATE)

    fun getGeminiApiKey(): String = prefs.getString("gemini_api_key", "") ?: ""
    fun setGeminiApiKey(key: String) = prefs.edit().putString("gemini_api_key", key.trim()).apply()

    fun getCustomProfileName(): String = prefs.getString("custom_profile_name", "Living Room") ?: "Living Room"
    fun setCustomProfileName(name: String) = prefs.edit().putString("custom_profile_name", name.trim()).apply()

    fun getLinkedGoogleEmail(): String = prefs.getString("linked_google_email", "") ?: ""
    fun setLinkedGoogleEmail(email: String) = prefs.edit().putString("linked_google_email", email.trim()).apply()

    fun getTheme(): LauncherTheme {
        val raw = prefs.getString("theme_name", LauncherTheme.STOCK_FUTURE.name)
        return runCatching { LauncherTheme.valueOf(raw ?: "") }.getOrDefault(LauncherTheme.STOCK_FUTURE)
    }

    fun setTheme(theme: LauncherTheme) = prefs.edit().putString("theme_name", theme.name).apply()

    fun getPinnedPackages(): Set<String> = prefs.getStringSet("pinned_pkgs", emptySet()) ?: emptySet()

    fun togglePinned(pkg: String) {
        val next = getPinnedPackages().toMutableSet()
        if (next.contains(pkg)) next.remove(pkg) else next.add(pkg)
        prefs.edit().putStringSet("pinned_pkgs", next).apply()
    }

    fun getLaunchCount(pkg: String): Long = prefs.getLong("launch_$pkg", 0L)
    fun recordLaunch(pkg: String) {
        prefs.edit().putLong("launch_$pkg", getLaunchCount(pkg) + 1L).apply()
    }

    fun getSavedWatchNext(): List<WatchNextItem> {
        val raw = prefs.getString("saved_watch_next", "[]") ?: "[]"
        return runCatching {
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
    }

    fun addSavedWatchNext(item: WatchNextItem) {
        val current = getSavedWatchNext().filterNot { it.title.equals(item.title, ignoreCase = true) }.toMutableList()
        current.add(0, item)
        saveWatchNextList(current.take(12))
    }

    fun removeSavedWatchNext(title: String) {
        val next = getSavedWatchNext().filterNot { it.title.equals(title, ignoreCase = true) }
        saveWatchNextList(next)
    }

    private fun saveWatchNextList(items: List<WatchNextItem>) {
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
        prefs.edit().putString("saved_watch_next", arr.toString()).apply()
    }
}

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

    fun loadProfiles(context: Context, prefs: LauncherPrefs): List<ProfileInfo> {
        val found = mutableListOf<ProfileInfo>()
        runCatching {
            val am = AccountManager.get(context)
            val accounts = am.getAccountsByType("com.google")
            for (acct in accounts) {
                val display = acct.name.substringBefore("@")
                    .replace('.', ' ')
                    .split(' ')
                    .joinToString(" ") { part -> part.replaceFirstChar { it.uppercase() } }
                found.add(ProfileInfo(name = display, email = acct.name, isGoogleAccount = true))
            }
        }.onFailure { err ->
            Log.w("TvDataProviders", "AccountManager lookup failed: ${err.message}")
        }
        val linked = prefs.getLinkedGoogleEmail()
        if (linked.isNotBlank() && found.none { it.email.equals(linked, ignoreCase = true) }) {
            val display = linked.substringBefore("@")
                .replace('.', ' ')
                .split(' ')
                .joinToString(" ") { part -> part.replaceFirstChar { it.uppercase() } }
            found.add(0, ProfileInfo(name = display, email = linked, isGoogleAccount = true))
        }
        if (found.isEmpty()) {
            found.add(ProfileInfo(name = prefs.getCustomProfileName(), email = "tv.local", isGoogleAccount = false))
        }
        return found
    }

    /**
     * Builds genuine personalized user brief cards locally from real TV account,
     * 7-day viewing stats, live weather, and synced calendar — works even without a Gemini key.
     */
    fun buildLocalPersonalInsights(
        profile: ProfileInfo,
        weather: WeatherInfo,
        calendar: List<CalendarEvent>,
        usageHistory: List<String>,
        watchNextCount: Int
    ): List<InsightCard> {
        val cards = mutableListOf<InsightCard>()
        if (usageHistory.isNotEmpty()) {
            cards.add(
                InsightCard(
                    tag = "YOUR WATCH HABITS",
                    title = "Most Watched: ${usageHistory.first().substringBefore(" (")}",
                    body = usageHistory.take(3).joinToString(" • "),
                    actionPackage = ""
                )
            )
        }
        if (weather.condition.isNotBlank()) {
            cards.add(
                InsightCard(
                    tag = "LOCAL WEATHER",
                    title = "${weather.tempF}°F • ${weather.condition}",
                    body = "${weather.city} — High ${weather.highF}°F, Low ${weather.lowF}°F today.",
                    actionPackage = ""
                )
            )
        }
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
                    tag = "ACCOUNT",
                    title = if (profile.isGoogleAccount) profile.name else "Link Your Google Account",
                    body = if (profile.isGoogleAccount) {
                        "${profile.email} • $watchNextCount items in Continue Watching"
                    } else {
                        "Click your avatar or System → Link TV Google Account for personal sync."
                    },
                    actionPackage = ""
                )
            )
        }
        return cards
    }

    private val posterCache = java.util.concurrent.ConcurrentHashMap<String, Pair<String, String>>()

    /**
     * Fetches official HD poster artwork and short synopsis for a movie/show title using
     * keyless TVMaze + iTunes Search APIs (cached in memory).
     */
    suspend fun fetchMediaArtworkAndInfo(title: String): Pair<String, String> = withContext(Dispatchers.IO) {
        val key = title.trim().lowercase(Locale.US)
        if (key.isBlank()) return@withContext "" to ""
        posterCache[key]?.let { return@withContext it }

        val encoded = Uri.encode(title.trim())

        // 1. Try TVMaze (great for series & anime, returns crisp image + summary)
        val fromTvMaze = runCatching {
            val req = Request.Builder().url("https://api.tvmaze.com/singlesearch/shows?q=$encoded").build()
            httpClient.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@use null
                val obj = JSONObject(res.body?.string().orEmpty())
                val imgObj = obj.optJSONObject("image")
                val img = imgObj?.optString("original").orEmpty().ifBlank { imgObj?.optString("medium").orEmpty() }
                val rawSummary = obj.optString("summary", "").replace(Regex("<[^>]*>"), "").trim()
                if (img.isNotBlank()) img to rawSummary else null
            }
        }.getOrNull()

        if (fromTvMaze != null) {
            posterCache[key] = fromTvMaze
            return@withContext fromTvMaze
        }

        // 2. Fallback to iTunes Search API (official HD movie & TV artwork + description)
        val fromItunes = runCatching {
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
                if (art.isNotBlank()) art to desc else null
            }
        }.getOrNull()

        val finalPair = fromItunes ?: ("" to "")
        posterCache[key] = finalPair
        finalPair
    }

    suspend fun enrichMoviePicksWithArtwork(picks: List<MoviePick>): List<MoviePick> = withContext(Dispatchers.IO) {
        coroutineScope {
            picks.map { pick ->
                async {
                    if (pick.posterUrl.isNotBlank()) {
                        pick
                    } else {
                        val (poster, overview) = fetchMediaArtworkAndInfo(pick.title)
                        pick.copy(
                            posterUrl = poster,
                            overview = pick.overview.ifBlank { overview }
                        )
                    }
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
                            subtitle = "$agoLabel • ${totalMins}m this week",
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
                .filter { it.totalTimeInForeground > 60_000L && labelMap.containsKey(it.packageName) }
                .sortedByDescending { it.totalTimeInForeground }
                .take(6)
                .forEach { st ->
                    val mins = st.totalTimeInForeground / 60_000L
                    results.add("${labelMap[st.packageName]} (${mins}m this week)")
                }
        }.onFailure { err ->
            Log.w("TvDataProviders", "UsageStats unavailable: ${err.message}")
        }
        return results
    }

    suspend fun fetchWeather(): WeatherInfo = withContext(Dispatchers.IO) {
        runCatching {
            val geoReq = Request.Builder().url("https://ipwho.is/").build()
            val (city, lat, lon) = httpClient.newCall(geoReq).execute().use { res ->
                val obj = JSONObject(res.body?.string().orEmpty())
                Triple(
                    obj.optString("city", "Local"),
                    obj.optDouble("latitude", Double.NaN),
                    obj.optDouble("longitude", Double.NaN)
                )
            }
            if (lat.isNaN() || lon.isNaN()) return@withContext WeatherInfo()

            val wxUrl = "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon" +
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
                    city = city,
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

    suspend fun searchLiveCatalog(query: String, installedApps: List<InstalledApp>): List<MoviePick> = withContext(Dispatchers.IO) {
        val q = query.trim()
        if (q.isBlank()) return@withContext emptyList()
        val encoded = Uri.encode(q)
        val ytPkg = installedApps.firstOrNull { it.packageName.contains("youtube.tv") }?.packageName.orEmpty()
        val fallbackPkg = installedApps.firstOrNull { it.isMedia }?.packageName ?: ytPkg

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
                                        reason = summary.take(85).ifBlank { "TV Series on $net" },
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
                                        platform = if (ytPkg.isNotBlank()) "YouTube" else "Movies",
                                        matchPct = 92L,
                                        reason = desc.take(85).ifBlank { "$year • $genre" },
                                        actionPackage = fallbackPkg,
                                        posterUrl = poster,
                                        overview = desc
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

    private fun matchPlatformPackage(networkName: String, apps: List<InstalledApp>, fallback: String): String {
        val n = networkName.lowercase(Locale.US)
        val hint = when {
            n.contains("netflix") -> "netflix"
            n.contains("hbo") || n.contains("max") -> "wbd.stream"
            n.contains("hulu") || n.contains("fx") -> "hulu"
            n.contains("disney") -> "disney"
            n.contains("crunchy") -> "crunchyroll"
            n.contains("amazon") || n.contains("prime") -> "amazonvideo"
            n.contains("peacock") || n.contains("nbc") -> "peacock"
            n.contains("youtube") -> "youtube.tv"
            else -> ""
        }
        if (hint.isNotBlank()) {
            apps.firstOrNull { it.packageName.contains(hint, ignoreCase = true) }?.let { return it.packageName }
        }
        return fallback
    }

    fun launchTitleOrSearch(context: Context, prefs: LauncherPrefs, pick: MoviePick) {
        if (pick.actionPackage.contains("youtube.tv", ignoreCase = true) && pick.title.isNotBlank()) {
            val ytSearch = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=${Uri.encode(pick.title)}"))
                .setPackage(pick.actionPackage)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (runCatching { context.startActivity(ytSearch) }.isSuccess) {
                prefs.recordLaunch(pick.actionPackage)
                return
            }
        }
        launchApp(context, prefs, pick.actionPackage)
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
