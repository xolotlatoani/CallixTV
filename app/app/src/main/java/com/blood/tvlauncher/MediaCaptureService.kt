package com.blood.tvlauncher

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.service.notification.NotificationListenerService
import android.util.Log
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

/**
 * Android [NotificationListenerService] that monitors active [MediaSessionManager] sessions
 * to capture real Continue Watching metadata (exact title, artist/show subtitle, left-off
 * timestamp, progress percentage, and cached artwork thumbnail) across streaming apps.
 */
class MediaCaptureService : NotificationListenerService() {
    private var sessionManager: MediaSessionManager? = null
    private val activeCallbacks = mutableMapOf<String, Pair<MediaController, MediaController.Callback>>()
    private val lastBitmapFpByPkg = mutableMapOf<String, Pair<String, Int>>()
    private lateinit var prefs: LauncherPrefs

    private val sessionsListener = MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
        syncControllers(controllers.orEmpty())
    }

    override fun onCreate() {
        super.onCreate()
        prefs = LauncherPrefs(this)
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        Log.i("MediaCaptureService", "Notification/MediaSession listener connected")
        val sm = getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager ?: return
        sessionManager = sm
        val cn = ComponentName(this, MediaCaptureService::class.java)
        runCatching {
            sm.addOnActiveSessionsChangedListener(sessionsListener, cn)
            syncControllers(sm.getActiveSessions(cn))
        }.onFailure { err ->
            Log.e("MediaCaptureService", "Failed to attach session listener", err)
        }
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        cleanupControllers()
        runCatching { sessionManager?.removeOnActiveSessionsChangedListener(sessionsListener) }
    }

    override fun onDestroy() {
        super.onDestroy()
        cleanupControllers()
        runCatching { sessionManager?.removeOnActiveSessionsChangedListener(sessionsListener) }
    }

    private fun cleanupControllers() {
        for ((_, pair) in activeCallbacks) {
            runCatching { pair.first.unregisterCallback(pair.second) }
        }
        activeCallbacks.clear()
    }

    private fun syncControllers(controllers: List<MediaController>) {
        val currentTokens = controllers.map { it.sessionToken.toString() }.toSet()
        val toRemove = activeCallbacks.keys.filter { it !in currentTokens }
        for (key in toRemove) {
            activeCallbacks.remove(key)?.let { (ctrl, cb) ->
                runCatching { ctrl.unregisterCallback(cb) }
            }
        }

        for (ctrl in controllers) {
            val tokenKey = ctrl.sessionToken.toString()
            captureSnapshot(ctrl)
            if (!activeCallbacks.containsKey(tokenKey)) {
                val cb = object : MediaController.Callback() {
                    override fun onMetadataChanged(metadata: MediaMetadata?) {
                        captureSnapshot(ctrl)
                    }

                    override fun onPlaybackStateChanged(state: PlaybackState?) {
                        captureSnapshot(ctrl)
                    }
                }
                ctrl.registerCallback(cb)
                activeCallbacks[tokenKey] = ctrl to cb
            }
        }
    }

    private fun captureSnapshot(ctrl: MediaController) {
        val meta = ctrl.metadata ?: return
        val title = meta.getString(MediaMetadata.METADATA_KEY_TITLE)?.trim().orEmpty()
        if (title.isBlank()) return

        val pkg = ctrl.packageName.orEmpty()
        if (pkg == packageName) return
        val pkgLower = pkg.lowercase(Locale.US)
        // Never track YouTube Kids (dedicated app or kids package) in Continue Watching / History
        if (pkgLower.contains("tvkids") || pkgLower.contains("youtubekids") || pkgLower.contains("youtube.kids")) return

        val durationMs = meta.getLong(MediaMetadata.METADATA_KEY_DURATION).coerceAtLeast(0L)
        val subtitleRaw = meta.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)?.trim().orEmpty()
            .ifBlank { meta.getString(MediaMetadata.METADATA_KEY_ARTIST)?.trim().orEmpty() }
            .ifBlank { meta.getString(MediaMetadata.METADATA_KEY_ALBUM)?.trim().orEmpty() }

        // Also skip YouTube Kids profile / kids nursery channels played inside YouTube TV
        val combinedKidsCheck = "$title $subtitleRaw".lowercase(Locale.US)
        if (pkgLower.contains("youtube") && (
                combinedKidsCheck.contains("youtube kids") ||
                    combinedKidsCheck.contains("cocomelon") ||
                    combinedKidsCheck.contains("blippi") ||
                    combinedKidsCheck.contains("ms rachel") ||
                    combinedKidsCheck.contains("baby shark") ||
                    combinedKidsCheck.contains("pinkfong") ||
                    combinedKidsCheck.contains("super simple songs") ||
                    combinedKidsCheck.contains("little baby bum") ||
                    combinedKidsCheck.contains("nursery rhymes") ||
                    combinedKidsCheck.contains("peppa pig") ||
                    combinedKidsCheck.contains("paw patrol") ||
                    combinedKidsCheck.contains("pbs kids") ||
                    combinedKidsCheck.contains("nick jr") ||
                    combinedKidsCheck.contains("disney junior")
                )
        ) {
            return
        }

        // Never track trailers, teasers, clips, or anything played right after clicking "Trailer"
        if (TvDataProviders.isTrailerTitle(title, subtitleRaw)) return
        val normTitle = TvDataProviders.normalizeWatchTitle(title)
        val lastTrailer = prefs.getLastTrailerTitle()
        val matchesLaunchedTrailer = lastTrailer.isNotBlank() &&
            (normTitle == lastTrailer || normTitle.contains(lastTrailer) || lastTrailer.contains(normTitle))
        if (prefs.isWithinTrailerWindow() && (pkg.contains("youtube", ignoreCase = true) || durationMs in 1L..300_000L || matchesLaunchedTrailer)) {
            return
        }

        val posMs = ctrl.playbackState?.position?.coerceAtLeast(0L) ?: 0L
        val pct = if (durationMs > 0L) ((posMs * 100L) / durationMs).coerceIn(0L, 100L) else 0L

        // Detect whether a YouTube playback is an actual Movie / TV Show (vs. regular YouTube video)
        val isYouTube = pkg.contains("youtube", ignoreCase = true)
        val isYouTubeMovieOrShow = isYouTube && (
            subtitleRaw.contains("YouTube Movies", ignoreCase = true) ||
                subtitleRaw.contains("Movies & TV", ignoreCase = true) ||
                subtitleRaw.contains("Full Movie", ignoreCase = true) ||
                Regex("\\b(S\\d{1,2}E\\d{1,3}|Season\\s+\\d+|Episode\\s+\\d+)\\b", RegexOption.IGNORE_CASE)
                    .containsMatchIn("$title $subtitleRaw") ||
                durationMs >= 4_500_000L // >= 75 min feature-length film
            )

        // Only auto-mark as Already Watched once the user finishes >= 80% of a real show/movie (> 8 min)
        if (durationMs >= 480_000L && pct >= 80L) {
            // Treat YouTube Movies/TV shows just like Netflix/Max/Hulu; ignore regular YouTube videos for movie/TV history
            if (!isYouTube || isYouTubeMovieOrShow) {
                prefs.markTitleWatched(title)
                val email = prefs.getActiveProfileEmail()
                val token = prefs.getTraktAccessToken(email)
                val cid = prefs.getTraktClientId(email)
                if (token.isNotBlank() && cid.isNotBlank()) {
                    kotlin.concurrent.thread(isDaemon = true, name = "TraktAutoScrobble") {
                        val ok = YouTubeAndOAuth.syncTitleToTraktHistorySync(token, cid, title)
                        Log.i("MediaCaptureService", "Auto-scrobbled '$title' to Trakt.tv: ok=$ok")
                    }
                }
            }
            return
        }

        // Only add to Continue Watching once at least 10% of the title has been watched (avoids accidental clicks!)
        val reachedThreshold = if (durationMs > 0L) pct >= 10L else posMs >= 120_000L
        if (!reachedThreshold) {
            return
        }

        val timePart = when {
            posMs > 0L && durationMs > 0L -> "Left off at ${formatTime(posMs)} / ${formatTime(durationMs)}"
            posMs > 0L -> "Left off at ${formatTime(posMs)}"
            else -> "Recently played"
        }
        val appShort = runCatching {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
        }.getOrDefault(pkg.substringAfterLast('.'))

        val fullSubtitle = buildString {
            append(appShort)
            if (subtitleRaw.isNotBlank()) {
                append(" • ")
                append(subtitleRaw.take(28))
            }
            append(" • ")
            append(timePart)
        }

        // Exact thumbnail: prefer URI, else persist the exact MediaMetadata Bitmap locally
        var posterUri = meta.getString(MediaMetadata.METADATA_KEY_ART_URI)?.trim().orEmpty()
            .ifBlank { meta.getString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI)?.trim().orEmpty() }
            .ifBlank { meta.getString(MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI)?.trim().orEmpty() }

        if (posterUri.isBlank()) {
            val bmp = meta.getBitmap(MediaMetadata.METADATA_KEY_ART)
                ?: meta.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
                ?: meta.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
            if (bmp != null) {
                val fp = bitmapFingerprint(bmp)
                val prev = lastBitmapFpByPkg[pkg]
                // If a different title arrives with the exact same bitmap as the previous video, skip saving stale art!
                val isStaleFromPreviousTitle = prev != null && prev.first != normTitle && prev.second == fp
                if (!isStaleFromPreviousTitle) {
                    lastBitmapFpByPkg[pkg] = normTitle to fp
                    posterUri = saveThumbBitmap(pkg, title, bmp)
                }
            }
        }

        val item = WatchNextItem(
            id = "media_${pkg}_${title.hashCode()}",
            title = title,
            subtitle = fullSubtitle,
            appPackage = pkg,
            intentUri = "",
            posterUri = posterUri,
            progressPct = pct,
            lastEngagedMs = System.currentTimeMillis()
        )
        prefs.addSavedWatchNext(item)
        Log.i("MediaCaptureService", "Captured: $title ($fullSubtitle) thumb=${posterUri.isNotBlank()}")
    }

    private fun bitmapFingerprint(bmp: Bitmap): Int {
        val w = bmp.width.coerceAtLeast(1)
        val h = bmp.height.coerceAtLeast(1)
        var hash = w * 31 + h
        val steps = 4
        for (ix in 1..steps) {
            for (iy in 1..steps) {
                val px = bmp.getPixel((w * ix) / (steps + 1), (h * iy) / (steps + 1))
                hash = hash * 31 + px
            }
        }
        return hash
    }

    private fun saveThumbBitmap(pkg: String, title: String, bmp: Bitmap): String {
        return runCatching {
            val dir = File(filesDir, "thumbs").apply { mkdirs() }
            val prefix = "thumb_${(pkg + TvDataProviders.normalizeWatchTitle(title)).hashCode().toUInt()}_"
            dir.listFiles { f -> f.name.startsWith(prefix) }?.forEach { runCatching { it.delete() } }
            val file = File(dir, "${prefix}${System.currentTimeMillis()}.jpg")
            FileOutputStream(file).use { out ->
                bmp.compress(Bitmap.CompressFormat.JPEG, 88, out)
            }
            file.toURI().toString()
        }.getOrDefault("")
    }

    private fun formatTime(ms: Long): String {
        val totalSec = ms / 1000L
        val h = totalSec / 3600L
        val m = (totalSec % 3600L) / 60L
        val s = totalSec % 60L
        return if (h > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", h, m, s)
        } else {
            String.format(Locale.US, "%d:%02d", m, s)
        }
    }
}
