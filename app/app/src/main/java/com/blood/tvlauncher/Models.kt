package com.blood.tvlauncher

import android.graphics.drawable.Drawable
import androidx.compose.ui.graphics.Color
import org.json.JSONArray
import org.json.JSONObject

/**
 * CallixTV core UI and domain models.
 *
 * All models are immutable data classes shared between the Android TV Compose host,
 * on-device data providers ([TvDataProviders]), optional AI personalizer ([GeminiPersonalizer]),
 * and the Blood `wasm32` core ranking engine ([BloodWasmEngine]).
 */
data class ProfileInfo(
    val name: String,
    val email: String,
    val isGoogleAccount: Boolean = false
)

data class WeatherInfo(
    val city: String = "",
    val tempF: Int = 0,
    val condition: String = "",
    val highF: Int = 0,
    val lowF: Int = 0
)

data class CalendarEvent(
    val title: String,
    val timeLabel: String,
    val location: String = ""
)

data class SystemTelemetry(
    val ramUsedMb: Long = 0,
    val ramTotalMb: Long = 0,
    val storageFreeGb: Float = 0f,
    val storageTotalGb: Float = 0f,
    val topPlatformThisWeek: String = ""
)

data class InstalledApp(
    val packageName: String,
    val label: String,
    val category: String = AppCategory.OTHER.code,
    val isMedia: Boolean = false,
    val isPinned: Boolean = false,
    val launchCount: Long = 0,
    val banner: Drawable? = null,
    val icon: Drawable? = null
)

data class WatchNextItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val appPackage: String,
    val intentUri: String,
    val posterUri: String,
    val progressPct: Long,
    val lastEngagedMs: Long
)

data class InsightCard(
    val tag: String,
    val title: String,
    val body: String,
    val actionPackage: String = ""
)

data class MoviePick(
    val title: String,
    val year: String,
    val genre: String,
    val mediaType: String = MediaKind.MOVIE.apiValue,
    val platform: String,
    val matchPct: Long,
    val reason: String,
    val actionPackage: String = "",
    val posterUrl: String = "",
    val overview: String = "",
    val accessType: String = ""
)

data class WatchProviderInfo(
    val platform: String,
    val actionPackage: String,
    val accessType: String,
    val detailLine: String
)

data class MediaReview(
    val author: String,
    val text: String,
    val rating: Int? = null,
    val isSpoiler: Boolean = false,
    val source: String = "Trakt"
)

data class MediaReviewsBundle(
    val communityScore: Double? = null,
    val voteCount: Int = 0,
    val source: String = "",
    val reviews: List<MediaReview> = emptyList(),
    val totalReviewCount: Int = 0
)

enum class BackgroundMode(val displayName: String, val subtitle: String) {
    LIVE_WEATHER("Live Weather", "Cozy scene matched to local weather"),
    AI_VIBE("AI Mood Canvas", "Adapts to Gemini's tonight vibe"),
    COZY_HEARTH("Fireplace Hearth", "Always-on warm firelight & embers"),
    AURORA_NIGHT("Aurora Night", "Northern lights & twinkling stars"),
    DEEP_MINIMAL("Deep Minimal", "Clean obsidian with subtle accent")
}

data class GeminiModelOption(
    val modelId: String,
    val displayName: String,
    val subtitle: String = ""
) {
    companion object {
        val DEFAULT = GeminiModelOption(
            modelId = "gemini-3.5-flash-lite",
            displayName = "Gemini 3.5 Flash-Lite",
            subtitle = "Default fast model"
        )
    }
}

enum class ReasoningEffort(val apiValue: String, val displayName: String, val subtitle: String) {
    AUTO("", "Auto", "Model default"),
    MINIMAL("minimal", "Minimal", "Fastest"),
    LOW("low", "Low", "Fast & balanced"),
    MEDIUM("medium", "Medium", "Moderate"),
    HIGH("high", "High", "Deep reasoning"),
    XHIGH("xhigh", "XHigh", "Max reasoning")
}

data class HeroSpotlight(
    val badge: String = "CALLIXTV",
    val title: String = "Welcome",
    val description: String = "Futuristic Android TV powered by Blood wasm32 and Gemini",
    val actionLabel: String = "Explore",
    val actionPackage: String = "",
    val actionIntentUri: String = "",
    val posterUri: String = ""
)

data class HomeUiState(
    val greeting: String = "Welcome",
    val subtitle: String = "Loading...",
    val engineBadge: String = EngineConfig.ENGINE_BADGE_VERSION,
    val hero: HeroSpotlight = HeroSpotlight(),
    val insights: List<InsightCard> = emptyList(),
    val moviePicks: List<MoviePick> = emptyList(),
    val playNext: List<WatchNextItem> = emptyList(),
    val pinnedApps: List<InstalledApp> = emptyList(),
    val apps: List<InstalledApp> = emptyList(),
    val totalApps: Int = 0,
    val pendingTitles: Int = 0,
    val isGeminiLoading: Boolean = false,
    val geminiError: String? = null
)

enum class LauncherTheme(
    val displayName: String,
    val bgTop: Color,
    val bgBottom: Color,
    val primaryGlow: Color,
    val secondaryGlow: Color
) {
    STOCK_FUTURE(
        "Stock Future",
        Color(0xFF131722),
        Color(0xFF0A0C12),
        Color(0xFF8AB4F8),
        Color(0xFFA5F3FC)
    ),
    NEON_CRIMSON(
        "Neon Crimson",
        Color(0xFF130816),
        Color(0xFF05070E),
        Color(0xFFFF2E63),
        Color(0xFF00E5FF)
    ),
    CYBER_CYAN(
        "Cyber Cyan",
        Color(0xFF071626),
        Color(0xFF04070E),
        Color(0xFF00E5FF),
        Color(0xFF7C4DFF)
    ),
    QUANTUM_VIOLET(
        "Quantum Violet",
        Color(0xFF140B29),
        Color(0xFF06060F),
        Color(0xFFA855F7),
        Color(0xFF22D3EE)
    ),
    SOLAR_AMBER(
        "Solar Amber",
        Color(0xFF1D1208),
        Color(0xFF07070C),
        Color(0xFFFF9F1C),
        Color(0xFF2EC4B6)
    )
}

object LauncherJson {
    fun encodeEngineInput(
        profile: ProfileInfo,
        hour: Int,
        minute: Int,
        weather: WeatherInfo,
        calendar: List<CalendarEvent>,
        apps: List<InstalledApp>,
        watchNext: List<WatchNextItem>,
        geminiCards: List<InsightCard>,
        moviePicks: List<MoviePick>,
        categoryFilter: String,
        query: String
    ): String {
        val root = JSONObject()
        root.put(
            "profile",
            JSONObject()
                .put("name", profile.name)
                .put("email", profile.email)
                .put("hour", hour.toLong())
                .put("minute", minute.toLong())
        )
        root.put(
            "weather",
            JSONObject()
                .put("city", weather.city)
                .put("temp_f", weather.tempF.toLong())
                .put("condition", weather.condition)
                .put("high_f", weather.highF.toLong())
                .put("low_f", weather.lowF.toLong())
        )

        val calArr = JSONArray()
        for (c in calendar) {
            calArr.put(
                JSONObject()
                    .put("title", c.title)
                    .put("time_label", c.timeLabel)
                    .put("location", c.location)
            )
        }
        root.put("calendar", calArr)

        val appsArr = JSONArray()
        for (a in apps) {
            appsArr.put(
                JSONObject()
                    .put("package_name", a.packageName)
                    .put("label", a.label)
                    .put("category", a.category)
                    .put("is_media", a.isMedia)
                    .put("is_pinned", a.isPinned)
                    .put("launch_count", a.launchCount)
            )
        }
        root.put("apps", appsArr)

        val wnArr = JSONArray()
        for (w in watchNext) {
            wnArr.put(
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
        root.put("watch_next", wnArr)

        val gArr = JSONArray()
        for (c in geminiCards) {
            gArr.put(
                JSONObject()
                    .put("tag", c.tag)
                    .put("title", c.title)
                    .put("body", c.body)
                    .put("action_package", c.actionPackage)
            )
        }
        root.put("gemini_cards", gArr)

        val pArr = JSONArray()
        for (m in moviePicks) {
            pArr.put(
                JSONObject()
                    .put("title", m.title)
                    .put("year", m.year)
                    .put("genre", m.genre)
                    .put("media_type", m.mediaType)
                    .put("platform", m.platform)
                    .put("match_pct", m.matchPct)
                    .put("reason", m.reason)
                    .put("action_package", m.actionPackage)
            )
        }
        root.put("movie_picks", pArr)
        root.put("category_filter", categoryFilter)
        root.put("query", query)
        return root.toString()
    }

    fun decodeEngineOutput(
        json: String,
        appLookup: Map<String, InstalledApp>
    ): HomeUiState {
        val obj = JSONObject(json)

        val heroObj = obj.optJSONObject("hero")
        val hero = if (heroObj != null) {
            HeroSpotlight(
                badge = heroObj.optString("badge", "CALLIXTV"),
                title = heroObj.optString("title", "Welcome"),
                description = heroObj.optString("description", ""),
                actionLabel = heroObj.optString("action_label", "Launch"),
                actionPackage = heroObj.optString("action_package", ""),
                actionIntentUri = heroObj.optString("action_intent_uri", ""),
                posterUri = heroObj.optString("poster_uri", "")
            )
        } else {
            HeroSpotlight()
        }

        val insightsArr = obj.optJSONArray("insights") ?: JSONArray()
        val insights = buildList {
            for (i in 0 until insightsArr.length()) {
                val item = insightsArr.getJSONObject(i)
                add(
                    InsightCard(
                        tag = item.optString("tag", "INFO"),
                        title = item.optString("title", ""),
                        body = item.optString("body", ""),
                        actionPackage = item.optString("action_package", "")
                    )
                )
            }
        }

        val picksArr = obj.optJSONArray("movie_picks") ?: JSONArray()
        val picks = buildList {
            for (i in 0 until picksArr.length()) {
                val item = picksArr.getJSONObject(i)
                add(
                    MoviePick(
                        title = item.optString("title", ""),
                        year = item.optString("year", ""),
                        genre = item.optString("genre", ""),
                        mediaType = item.optString("media_type", MediaKind.MOVIE.apiValue),
                        platform = item.optString("platform", ""),
                        matchPct = item.optLong("match_pct", WatchThresholds.DEFAULT_MATCH_PCT),
                        reason = item.optString("reason", ""),
                        actionPackage = item.optString("action_package", "")
                    )
                )
            }
        }

        val pnArr = obj.optJSONArray("play_next") ?: JSONArray()
        val playNext = buildList {
            for (i in 0 until pnArr.length()) {
                val item = pnArr.getJSONObject(i)
                add(
                    WatchNextItem(
                        id = item.optString("id", i.toString()),
                        title = item.optString("title", "Untitled"),
                        subtitle = item.optString("subtitle", ""),
                        appPackage = item.optString("app_package", ""),
                        intentUri = item.optString("intent_uri", ""),
                        posterUri = item.optString("poster_uri", ""),
                        progressPct = item.optLong("progress_pct", 0L),
                        lastEngagedMs = item.optLong("last_engaged_ms", 0L)
                    )
                )
            }
        }

        fun decodeApps(arr: JSONArray): List<InstalledApp> = buildList {
            for (i in 0 until arr.length()) {
                val item = arr.getJSONObject(i)
                val pkg = item.optString("package_name", "")
                val existing = appLookup[pkg]
                add(
                    InstalledApp(
                        packageName = pkg,
                        label = item.optString("label", existing?.label ?: pkg),
                        category = item.optString("category", existing?.category ?: AppCategory.OTHER.code),
                        isMedia = item.optBoolean("is_media", existing?.isMedia ?: false),
                        isPinned = item.optBoolean("is_pinned", existing?.isPinned ?: false),
                        launchCount = item.optLong("launch_count", existing?.launchCount ?: 0L),
                        banner = existing?.banner,
                        icon = existing?.icon
                    )
                )
            }
        }

        val pinnedApps = decodeApps(obj.optJSONArray("pinned_apps") ?: JSONArray())
        val rankedApps = decodeApps(obj.optJSONArray("apps") ?: JSONArray())

        return HomeUiState(
            greeting = obj.optString("greeting", "Welcome"),
            subtitle = obj.optString("subtitle", ""),
            engineBadge = obj.optString("engine_badge", EngineConfig.ENGINE_BADGE_VERSION),
            hero = hero,
            insights = insights,
            moviePicks = picks,
            playNext = playNext,
            pinnedApps = pinnedApps,
            apps = rankedApps,
            totalApps = obj.optInt("total_apps", rankedApps.size),
            pendingTitles = obj.optInt("pending_titles", playNext.size)
        )
    }
}
