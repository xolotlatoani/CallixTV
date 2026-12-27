package com.blood.tvlauncher

import android.accounts.AccountManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.util.Log
import androidx.tvprovider.media.tv.TvContractCompat

class LauncherPrefs(context: Context) {
    private val prefs = context.getSharedPreferences("blood_tv_prefs", Context.MODE_PRIVATE)

    fun getGeminiApiKey(): String = prefs.getString("gemini_api_key", "") ?: ""
    fun setGeminiApiKey(key: String) = prefs.edit().putString("gemini_api_key", key.trim()).apply()

    fun getActiveProfileEmail(): String = prefs.getString("active_profile_email", "") ?: ""
    fun setActiveProfileEmail(email: String) = prefs.edit().putString("active_profile_email", email).apply()

    fun getCustomProfileName(): String = prefs.getString("custom_profile_name", "Living Room") ?: "Living Room"
    fun setCustomProfileName(name: String) = prefs.edit().putString("custom_profile_name", name.trim()).apply()

    fun getLaunchCount(pkg: String): Long = prefs.getLong("launch_$pkg", 0L)
    fun recordLaunch(pkg: String) {
        val next = getLaunchCount(pkg) + 1L
        prefs.edit().putLong("launch_$pkg", next).apply()
    }
}

object TvDataProviders {
    private val mediaKeywords = listOf(
        "youtube", "netflix", "hulu", "disney", "peacock", "crunchyroll",
        "amazonvideo", "wbd.stream", "spotify", "plex", "kodi", "twitch", "reelgood"
    )

    fun loadProfiles(context: Context, prefs: LauncherPrefs): List<ProfileInfo> {
        val found = mutableListOf<ProfileInfo>()
        runCatching {
            val am = AccountManager.get(context)
            val accounts = am.getAccountsByType("com.google")
            for (acct in accounts) {
                val display = acct.name.substringBefore("@").replaceFirstChar { it.uppercase() }
                found.add(ProfileInfo(name = display, email = acct.name))
            }
        }.onFailure { err ->
            Log.w("TvDataProviders", "AccountManager unavailable: ${err.message}")
        }
        if (found.isEmpty()) {
            found.add(ProfileInfo(name = prefs.getCustomProfileName(), email = "tv.local"))
        }
        return found
    }

    fun loadInstalledApps(context: Context, prefs: LauncherPrefs): List<InstalledApp> {
        val pm = context.packageManager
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
                val isMedia = mediaKeywords.any { pkg.contains(it, ignoreCase = true) }
                seen[pkg] = InstalledApp(
                    packageName = pkg,
                    label = label,
                    isMedia = isMedia,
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
}
