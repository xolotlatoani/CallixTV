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

        if (event.action == KeyEvent.ACTION_DOWN &&
            (code >= RemoteKeyCodes.UNHANDLED_KEYCODE_LOG_THRESHOLD || scan >= RemoteKeyCodes.UNHANDLED_SCANCODE_LOG_THRESHOLD)
        ) {
            Log.i("CallixRemoteKey", "Unhandled remote key: code=$code scan=$scan name=$name")
        }
        return super.onKeyEvent(event)
    }

    private fun resolveStreamingPackage(code: Int, scan: Int, name: String): String? = when {
        name.contains("NETFLIX") || code == RemoteKeyCodes.KEYCODE_NETFLIX -> StreamingPackage.NETFLIX.packageName
        name.contains("YOUTUBE") || code == RemoteKeyCodes.KEYCODE_YOUTUBE || scan == RemoteKeyCodes.SCAN_YOUTUBE -> StreamingPackage.YOUTUBE.packageName
        name.contains("AMAZON") || name.contains("PRIME") || code == RemoteKeyCodes.KEYCODE_AMAZON_PRIME || scan == RemoteKeyCodes.SCAN_AMAZON_PRIME -> StreamingPackage.PRIME_VIDEO.packageName
        name.contains("VUDU") || name.contains("FANDANGO") || scan == RemoteKeyCodes.SCAN_VUDU -> StreamingPackage.VUDU.packageName
        name.contains("HULU") || code == RemoteKeyCodes.KEYCODE_HULU || scan == RemoteKeyCodes.SCAN_HULU_PRIMARY || scan == RemoteKeyCodes.SCAN_HULU_ALT -> StreamingPackage.HULU.packageName
        name.contains("DISNEY") || code == RemoteKeyCodes.KEYCODE_DISNEY_PLUS || scan == RemoteKeyCodes.SCAN_DISNEY_PLUS -> StreamingPackage.DISNEY_PLUS.packageName
        name.contains("PEACOCK") || code == RemoteKeyCodes.KEYCODE_PEACOCK || scan == RemoteKeyCodes.SCAN_PEACOCK -> StreamingPackage.PEACOCK.packageName
        name.contains("TUBI") || code == RemoteKeyCodes.KEYCODE_TUBI || scan == RemoteKeyCodes.SCAN_TUBI -> StreamingPackage.TUBI.packageName
        name.contains("SLING") || scan == RemoteKeyCodes.SCAN_SLING -> StreamingPackage.SLING.packageName
        name.contains("GOOGLE_PLAY") || code == RemoteKeyCodes.KEYCODE_GOOGLE_PLAY || scan == RemoteKeyCodes.SCAN_GOOGLE_PLAY -> StreamingPackage.GOOGLE_PLAY.packageName
        name.contains("HBO") || name.contains("HBOMAX") -> StreamingPackage.HBO_MAX.packageName
        name.contains("PARAMOUNT") -> StreamingPackage.PARAMOUNT_PLUS.packageName
        name.contains("APPLE") -> StreamingPackage.APPLE_TV.packageName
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
                    Intent(Intent.ACTION_VIEW, Uri.parse("${NetworkConfig.PLAY_STORE_MARKET_URI_PREFIX}$targetPkg"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }
    }
}
