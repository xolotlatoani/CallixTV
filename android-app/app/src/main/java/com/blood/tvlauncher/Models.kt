package com.blood.tvlauncher

import android.graphics.drawable.Drawable
import org.json.JSONArray
import org.json.JSONObject

data class ProfileInfo(
    val name: String,
    val email: String
)

data class InstalledApp(
    val packageName: String,
    val label: String,
    val isMedia: Boolean,
    val launchCount: Long,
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

data class HomeUiState(
    val greeting: String = "Welcome",
    val subtitle: String = "Loading...",
    val engineBadge: String = "Blood 0.0.25 (wasm32)",
    val insights: List<InsightCard> = emptyList(),
    val playNext: List<WatchNextItem> = emptyList(),
    val apps: List<InstalledApp> = emptyList(),
    val totalApps: Int = 0,
    val pendingTitles: Int = 0,
    val isGeminiLoading: Boolean = false,
    val geminiError: String? = null
)

object LauncherJson {
    fun encodeEngineInput(
        profile: ProfileInfo,
        hour: Int,
        apps: List<InstalledApp>,
        watchNext: List<WatchNextItem>,
        geminiCards: List<InsightCard>,
        query: String
    ): String {
        val root = JSONObject()
        root.put(
            "profile",
            JSONObject()
                .put("name", profile.name)
                .put("email", profile.email)
                .put("hour", hour.toLong())
        )
        val appsArr = JSONArray()
        for (a in apps) {
            appsArr.put(
                JSONObject()
                    .put("package_name", a.packageName)
                    .put("label", a.label)
                    .put("is_media", a.isMedia)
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
        root.put("query", query)
        return root.toString()
    }

    fun decodeEngineOutput(
        json: String,
        appLookup: Map<String, InstalledApp>
    ): HomeUiState {
        val obj = JSONObject(json)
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

        val appsArr = obj.optJSONArray("apps") ?: JSONArray()
        val rankedApps = buildList {
            for (i in 0 until appsArr.length()) {
                val item = appsArr.getJSONObject(i)
                val pkg = item.optString("package_name", "")
                val existing = appLookup[pkg]
                add(
                    InstalledApp(
                        packageName = pkg,
                        label = item.optString("label", existing?.label ?: pkg),
                        isMedia = item.optBoolean("is_media", existing?.isMedia ?: false),
                        launchCount = item.optLong("launch_count", existing?.launchCount ?: 0L),
                        banner = existing?.banner,
                        icon = existing?.icon
                    )
                )
            }
        }

        return HomeUiState(
            greeting = obj.optString("greeting", "Welcome"),
            subtitle = obj.optString("subtitle", ""),
            engineBadge = obj.optString("engine_badge", "Blood 0.0.25 (wasm32)"),
            insights = insights,
            playNext = playNext,
            apps = rankedApps,
            totalApps = obj.optInt("total_apps", rankedApps.size),
            pendingTitles = obj.optInt("pending_titles", playNext.size)
        )
    }
}
