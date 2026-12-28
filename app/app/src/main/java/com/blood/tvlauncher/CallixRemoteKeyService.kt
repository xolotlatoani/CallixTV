package com.blood.tvlauncher

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.net.Uri
import android.util.Log
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import java.util.Locale

/**
 * Lightweight AccessibilityService (`canRetrieveWindowContent="false"`) that intercepts
 * dedicated TV remote streaming shortcut buttons (Netflix, Prime Video, YouTube, Vudu,
 * Hulu, Disney+, Peacock, Tubi, Sling, Google Play, etc.) BEFORE vendor global key
 * handlers (such as disabled SmartSense services) swallow or drop them.
 */
class CallixRemoteKeyService : AccessibilityService() {

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Intentionally unused: this service only filters hardware remote key events.
    }

    override fun onInterrupt() = Unit

    override fun onKeyEvent(event: KeyEvent): Boolean {
        val code = event.keyCode
        val scan = event.scanCode
        val name = KeyEvent.keyCodeToString(code).uppercase(Locale.US)
        val targetPkg = resolveStreamingPackage(code, scan, name)

        if (targetPkg != null) {
            if (event.action == KeyEvent.ACTION_DOWN) {
                Log.i("CallixRemoteKey", "Launching $targetPkg (code=$code scan=$scan name=$name)")
                launchTargetApp(targetPkg)
            }
            // Consume both DOWN and UP so Android doesn't forward the key to a disabled vendor receiver
            return true
        }

        if (event.action == KeyEvent.ACTION_DOWN && (code >= 180 || scan >= 240)) {
            Log.i("CallixRemoteKey", "Unhandled remote key: code=$code scan=$scan name=$name")
        }
        return super.onKeyEvent(event)
    }

    private fun resolveStreamingPackage(code: Int, scan: Int, name: String): String? = when {
        name.contains("NETFLIX") || code == 265 -> "com.netflix.ninja"
        name.contains("YOUTUBE") || code == 293 || scan == 245 -> "com.google.android.youtube.tv"
        name.contains("AMAZON") || name.contains("PRIME") || code == 295 || scan == 244 -> "com.amazon.amazonvideo.livingroom"
        name.contains("VUDU") || name.contains("FANDANGO") || scan == 258 -> "air.com.vudu.air.DownloaderTablet"
        name.contains("HULU") || code == 296 || scan == 248 || scan == 469 -> "com.hulu.livingroomplus"
        name.contains("DISNEY") || code == 607 || scan == 481 -> "com.disney.disneyplus"
        name.contains("PEACOCK") || code == 608 || scan == 483 -> "com.peacocktv.peacockandroid"
        name.contains("TUBI") || code == 606 || scan == 482 -> "com.tubitv"
        name.contains("SLING") || scan == 243 -> "com.sling"
        name.contains("GOOGLE_PLAY") || code == 303 || scan == 260 -> "com.android.vending"
        name.contains("HBO") || name.contains("HBOMAX") -> "com.wbd.stream"
        name.contains("PARAMOUNT") -> "com.cbs.ott"
        name.contains("APPLE") -> "com.apple.atve.androidtv.appletv"
        else -> null
    }

    private fun launchTargetApp(targetPkg: String) {
        val launchIntent = packageManager.getLeanbackLaunchIntentForPackage(targetPkg)
            ?: packageManager.getLaunchIntentForPackage(targetPkg)
        if (launchIntent != null) {
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            LauncherPrefs(this).recordLaunch(targetPkg)
            runCatching { startActivity(launchIntent) }
        } else {
            runCatching {
                startActivity(
                    Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$targetPkg"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }
    }
}
