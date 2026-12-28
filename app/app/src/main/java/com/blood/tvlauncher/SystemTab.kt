package com.blood.tvlauncher

import android.accounts.AccountManager
import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.delay
import java.util.Locale


internal data class DataSourceDetail(
    val title: String,
    val badge: String,
    val summary: String,
    val collected: String,
    val staysLocal: String,
    val externalEndpoints: String,
    val controls: String
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SystemTabContent(
    theme: LauncherTheme,
    scrollToTopSignal: Long,
    profile: ProfileInfo,
    profilesCount: Int,
    telemetry: SystemTelemetry,
    calendarCount: Int,
    usageHistory: List<String>,
    hasApiKey: Boolean,
    engineBadge: String,
    onSelectTheme: (LauncherTheme) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenUsageAccess: () -> Unit,
    onOpenAndroidSettings: () -> Unit,
    onLinkGoogleAccount: () -> Unit,
    oauthStatusMsg: String?,
    hasYouTubeConnected: Boolean,
    hasTmdbSession: Boolean,
    hasTraktLinked: Boolean,
    traktUsername: String,
    backgroundMode: BackgroundMode,
    allowReviewSpoilers: Boolean,
    availableGeminiModels: List<GeminiModelOption>,
    selectedGeminiModelId: String,
    onSelectBackgroundMode: (BackgroundMode) -> Unit,
    onToggleReviewSpoilers: () -> Unit,
    onSelectGeminiModel: (GeminiModelOption) -> Unit,
    onConnectYouTube: () -> Unit,
    onConnectTmdbOAuth: () -> Unit,
    onConnectTrakt: () -> Unit,
    onOpenPhoneSetup: () -> Unit,
    onRefreshAll: () -> Unit
) {
    val ramFrac = if (telemetry.ramTotalMb > 0) (telemetry.ramUsedMb.toFloat() / telemetry.ramTotalMb.toFloat()).coerceIn(0f, 1f) else 0.5f
    val stUsed = (telemetry.storageTotalGb - telemetry.storageFreeGb).coerceAtLeast(0f)
    val stFrac = if (telemetry.storageTotalGb > 0f) (stUsed / telemetry.storageTotalGb).coerceIn(0f, 1f) else 0.4f

    val dataSources = listOf(
        DataSourceDetail(
            title = "Location & Geocoding",
            badge = "ON-DEVICE",
            summary = "Native Android LocationManager + Google Geocoder (zero third-party IP trackers)",
            collected = "Coarse TV coordinates (latitude/longitude) and city name via Android's built-in Network Location Provider & Geocoder.",
            staysLocal = "Your exact coordinates and city are never stored in any cloud database or sent to analytics/IP-tracking services.",
            externalEndpoints = "None for geolocation (handled natively by Android TV OS; coordinates are only sent to NOAA/Open-Meteo to fetch local weather).",
            controls = "Toggle anytime in Android TV Settings → Location or revoke ACCESS_COARSE_LOCATION."
        ),
        DataSourceDetail(
            title = "Live Weather & Backdrop",
            badge = "NOAA LIVE",
            summary = "Official U.S. National Weather Service (api.weather.gov) + Open-Meteo international fallback",
            collected = "Current temperature, high/low forecast, and weather condition for your TV's local area.",
            staysLocal = "Cozy weather scenes are rendered 100% locally on your TV GPU via Compose Canvas — no images or user IDs are tracked.",
            externalEndpoints = "api.weather.gov (NOAA NWS) or api.open-meteo.com (outside U.S.) — anonymous lat/lon forecast lookup only.",
            controls = "Refreshes automatically; tap Weather in Personal Brief to refresh manually."
        ),
        DataSourceDetail(
            title = "Discover Movies & TV",
            badge = if (hasTmdbSession) "TMDB SYNCED" else "HYBRID",
            summary = "TMDB API when configured, plus Blood wasm32 local catalog & iTunes/TVMaze artwork",
            collected = "Selected mood filters (e.g. Thriller, Sci-Fi), search queries, and optional TMDB Watchlist titles.",
            staysLocal = "Catalog ranking and matching against your installed streaming apps happen locally inside the Blood wasm32 engine.",
            externalEndpoints = "itunes.apple.com, api.tvmaze.com, and api.themoviedb.org (only when TMDB is configured).",
            controls = "Configure or disconnect TMDB anytime in System → Setup From Phone (QR)."
        ),
        DataSourceDetail(
            title = "Continue Watching",
            badge = "ON-DEVICE",
            summary = "MediaCaptureService (MediaSessionManager) + TvContract WatchNext + launched titles",
            collected = "Active playback title, show/channel subtitle, left-off timestamp, progress %, and cached thumbnail artwork.",
            staysLocal = "100% stored in private on-device SharedPreferences and app cache on your TV. Never uploaded anywhere.",
            externalEndpoints = "None — 100% on-device Android MediaSession & TvProvider APIs.",
            controls = "Manage Notification Access for CallixTV in Android TV Settings."
        ),
        DataSourceDetail(
            title = "Watch Habits (7-Day)",
            badge = "LOCAL ONLY",
            summary = "Android UsageStatsManager — processed locally, never leaves your TV",
            collected = "Aggregate 7-day foreground time per installed media app (e.g. YouTube, HBO Max, Prime Video).",
            staysLocal = "Computed on-device to render your Personal Brief bar chart and rank Play Next picks. Only summarized app names are shared if you explicitly enable Gemini AI.",
            externalEndpoints = "None — 100% on-device UsageStatsManager.",
            controls = "Grant or revoke Usage Access anytime in Android TV Settings."
        ),
        DataSourceDetail(
            title = "Account & Calendar",
            badge = "ON-DEVICE",
            summary = "Android AccountManager + CalendarContract.Instances (next 36 hours)",
            collected = "Your TV's signed-in Google account display name/email and upcoming calendar event titles & times (next 36h).",
            staysLocal = "Read strictly on-device to personalize your greeting, profile badge, and Calendar Brief card. Never transmitted to any third-party server.",
            externalEndpoints = "None — 100% local Android AccountManager & CalendarContract.",
            controls = "Switch accounts via Link TV Google Account or revoke READ_CALENDAR / GET_ACCOUNTS."
        ),
        DataSourceDetail(
            title = "Installed Apps & Search",
            badge = "ON-DEVICE",
            summary = "Android PackageManager (LEANBACK_LAUNCHER + LAUNCHER) + Global Google Assist",
            collected = "List of installed TV apps, banners/icons, pinned favorites, and local launch counts.",
            staysLocal = "All app indexing, pinning, and sorting runs locally inside CallixTV's Blood wasm32 engine.",
            externalEndpoints = "None — Global Search hands off directly to Android TV's built-in Google Assistant (Katniss).",
            controls = "Pin/unpin favorites in the Apps tab; uninstall or manage apps in Android Settings."
        ),
        DataSourceDetail(
            title = "Optional Gemini AI",
            badge = if (hasApiKey) "ACTIVE" else "OPTIONAL",
            summary = "Google Gemini API (v1/interactions • $selectedGeminiModelId) via Phone QR setup",
            collected = "When enabled: your first name, local weather, installed streaming app names, and top 7-day app summary to generate tailored picks.",
            staysLocal = "Your Gemini API key is stored locally on your TV only (`store: false` is sent on every API call so Google does not store interaction state).",
            externalEndpoints = "generativelanguage.googleapis.com/v1/interactions (ONLY when you configure a Gemini API key).",
            controls = "Completely optional — configure or clear anytime via Setup From Phone (QR)."
        )
    )
    var selectedDataSource by remember { mutableStateOf<DataSourceDetail?>(null) }
    val listState = rememberLazyListState()
    LaunchedEffect(scrollToTopSignal) {
        if (scrollToTopSignal > 0L) {
            selectedDataSource = null
            listState.animateScrollToItem(0)
        }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 44.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp)
    ) {
        // 1. APPEARANCE & ATMOSPHERE (Well-structured glass settings card: Theme + AI/Weather Background Style)
        item {
            SectionTitle(
                title = "Appearance & Atmosphere",
                subtitle = "Customize CallixTV's color accent and ambient living-room background",
                accent = theme.primaryGlow
            )
            Spacer(modifier = Modifier.height(10.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(GlassCard)
                    .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(18.dp))
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("COLOR THEME", color = theme.primaryGlow, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.2.sp)
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        for (t in LauncherTheme.entries) {
                            CyberPill(
                                label = t.displayName,
                                active = t == theme,
                                accent = t.primaryGlow,
                                onClick = { onSelectTheme(t) }
                            )
                        }
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("BACKGROUND ATMOSPHERE", color = theme.secondaryGlow, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.2.sp)
                        Text(backgroundMode.subtitle, color = TextMuted, fontSize = 11.sp)
                    }
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        for (mode in BackgroundMode.entries) {
                            CyberPill(
                                label = mode.displayName,
                                active = mode == backgroundMode,
                                accent = if (mode == BackgroundMode.AI_VIBE) Color(0xFFC084FC) else theme.secondaryGlow,
                                onClick = { onSelectBackgroundMode(mode) }
                            )
                        }
                    }
                }
            }
        }

        // 2. ACCOUNTS, SYNC & CONNECTIONS (Structured glass card)
        item {
            SectionTitle(
                title = "Accounts, Sync & Connections",
                subtitle = "Connect from your phone via QR, link accounts, or force a fresh Trakt + AI sync",
                accent = theme.secondaryGlow
            )
            Spacer(modifier = Modifier.height(10.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(GlassCard)
                    .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(18.dp))
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (!oauthStatusMsg.isNullOrBlank()) {
                    Text(oauthStatusMsg, color = theme.secondaryGlow, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                }
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CyberPill("Setup From Phone (QR)", true, theme.primaryGlow, onOpenPhoneSetup)
                    CyberPill("Link TV Google Account", false, theme.secondaryGlow, onLinkGoogleAccount)
                    CyberPill(
                        if (hasYouTubeConnected) "✓ YouTube Connected" else "Connect YouTube",
                        hasYouTubeConnected,
                        Color(0xFFFF0033),
                        onConnectYouTube
                    )
                    CyberPill(
                        if (hasTmdbSession) "✓ TMDB Synced" else "Connect TMDB",
                        hasTmdbSession,
                        theme.secondaryGlow,
                        onConnectTmdbOAuth
                    )
                    CyberPill(
                        if (hasTraktLinked) "✓ Trakt (@${traktUsername.ifBlank { "Linked" }})" else "Sign In with Trakt",
                        hasTraktLinked,
                        Color(0xFFED1C24),
                        onConnectTrakt
                    )
                    CyberPill(
                        "↻ Sync Trakt & Refresh AI",
                        false,
                        Color(0xFFC084FC),
                        onRefreshAll
                    )
                }
            }
        }

        // 2b. AI MODEL, REVIEWS & DEVICE PREFERENCES (Structured glass card)
        item {
            SectionTitle(
                title = "AI Model, Reviews & Device Preferences",
                subtitle = "Choose your Gemini model, control spoiler protection, and open Android TV settings",
                accent = Color(0xFFFBBF24)
            )
            Spacer(modifier = Modifier.height(10.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(GlassCard)
                    .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(18.dp))
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val activeModel = availableGeminiModels.firstOrNull { it.modelId.equals(selectedGeminiModelId, ignoreCase = true) }
                        ?: GeminiModelOption(selectedGeminiModelId, selectedGeminiModelId, "Live Gemini API model")
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("GEMINI AI MODEL (LIVE)", color = Color(0xFFC084FC), fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.2.sp)
                        Text(
                            "${activeModel.modelId}${if (activeModel.subtitle.isNotBlank()) " • ${activeModel.subtitle}" else ""}",
                            color = TextMuted,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val displayModels = if (availableGeminiModels.isEmpty()) listOf(GeminiModelOption.DEFAULT) else availableGeminiModels
                        for (m in displayModels) {
                            CyberPill(
                                label = m.displayName,
                                active = m.modelId.equals(selectedGeminiModelId, ignoreCase = true),
                                accent = Color(0xFFC084FC),
                                onClick = { onSelectGeminiModel(m) }
                            )
                        }
                    }
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CyberPill(
                        label = if (allowReviewSpoilers) "⚠️ Review Spoilers: Allowed" else "🛡️ Review Spoilers: Hidden",
                        active = !allowReviewSpoilers,
                        accent = if (allowReviewSpoilers) Color(0xFFFBBF24) else Color(0xFF4ADE80),
                        onClick = onToggleReviewSpoilers
                    )
                    CyberPill("Android TV Settings", false, Color.White.copy(alpha = 0.25f), onOpenAndroidSettings)
                }
            }
        }

        // 3. INFO-ONLY AT BOTTOM (FEATURE-RICH): Live Account & Hardware Telemetry Dashboards
        item {
            SectionTitle(
                title = "Live System & Account Telemetry",
                subtitle = "Real-time hardware health, profile sync & runtime engine",
                accent = Color(0xFF4ADE80)
            )
            Spacer(modifier = Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                // Account & Sync Status Dashboard Card (D-pad focusable so remote can scroll down to it)
                var acctFocused by remember { mutableStateOf(false) }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(18.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(theme.secondaryGlow.copy(alpha = if (acctFocused) 0.18f else 0.10f), GlassCard)
                            )
                        )
                        .border(if (acctFocused) 2.dp else 1.dp, if (acctFocused) Color.White else theme.secondaryGlow.copy(alpha = 0.25f), RoundedCornerShape(18.dp))
                        .onFocusChanged { acctFocused = it.isFocused }
                        .focusable()
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("ACCOUNT & PERSONALIZATION", color = theme.secondaryGlow, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.2.sp)
                        HudChip(if (profile.isGoogleAccount) "GOOGLE LINKED" else "LOCAL", if (profile.isGoogleAccount) Color(0xFF4ADE80) else theme.secondaryGlow)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(CircleShape)
                                .background(theme.secondaryGlow.copy(alpha = 0.22f))
                                .border(1.5.dp, theme.secondaryGlow, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(profile.name.take(1).uppercase(), fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = TextBright)
                        }
                        Column {
                            Text(profile.name, color = TextBright, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                            Text(profile.email, color = TextMuted, fontSize = 12.sp)
                        }
                    }
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        HudChip("$profilesCount TV Acct", theme.primaryGlow)
                        HudChip("$calendarCount Events", Color(0xFF38BDF8))
                        HudChip(if (hasApiKey) "✓ Gemini" else "Local AI", if (hasApiKey) Color(0xFF4ADE80) else TextMuted)
                        if (hasTraktLinked) HudChip("✓ Trakt (@$traktUsername)", Color(0xFF4ADE80))
                    }
                    Text(
                        text = "Top 7-Day Apps: ${if (usageHistory.isEmpty()) "None recorded yet" else usageHistory.take(3).joinToString(" • ")}",
                        color = TextMuted,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Hardware Telemetry & Blood WASM Engine Card (D-pad focusable for smooth TV scrolling)
                var hwFocused by remember { mutableStateOf(false) }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(18.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(theme.primaryGlow.copy(alpha = if (hwFocused) 0.18f else 0.10f), GlassCard)
                            )
                        )
                        .border(if (hwFocused) 2.dp else 1.dp, if (hwFocused) Color.White else theme.primaryGlow.copy(alpha = 0.25f), RoundedCornerShape(18.dp))
                        .onFocusChanged { hwFocused = it.isFocused }
                        .focusable()
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(11.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("HARDWARE & ENGINE", color = theme.primaryGlow, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.2.sp)
                        HudChip(engineBadge, theme.primaryGlow)
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("RAM USAGE", fontSize = 11.sp, color = TextMuted, fontWeight = FontWeight.SemiBold)
                            Text("${telemetry.ramUsedMb} / ${telemetry.ramTotalMb} MB (${(ramFrac * 100).toInt()}%)", fontSize = 12.sp, color = TextBright, fontWeight = FontWeight.Bold)
                        }
                        LinearProgressIndicator(
                            progress = { ramFrac },
                            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                            color = Color(0xFF38BDF8),
                            trackColor = Color.White.copy(alpha = 0.12f)
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("INTERNAL STORAGE", fontSize = 11.sp, color = TextMuted, fontWeight = FontWeight.SemiBold)
                            Text(String.format(Locale.US, "%.2f / %.2f GB free", telemetry.storageFreeGb, telemetry.storageTotalGb), fontSize = 12.sp, color = Color(0xFF4ADE80), fontWeight = FontWeight.Bold)
                        }
                        LinearProgressIndicator(
                            progress = { stFrac },
                            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                            color = Color(0xFF4ADE80),
                            trackColor = Color.White.copy(alpha = 0.12f)
                        )
                    }

                    Text("Most Watched App This Week: ${telemetry.topPlatformThisWeek}", color = TextMuted, fontSize = 12.sp)
                }
            }
        }

        // 4. INFO-ONLY AT VERY BOTTOM (FEATURE-RICH): Data Sources & Transparency Grid
        item {
            SectionTitle(
                title = "Data Sources & Transparency",
                subtitle = "Click any source to see what it reads locally, what stays on your TV & how to control it",
                accent = theme.secondaryGlow
            )
            Spacer(modifier = Modifier.height(12.dp))
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                for (pair in dataSources.chunked(2)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        for (src in pair) {
                            val title = src.title
                            val badge = src.badge
                            val desc = src.summary
                            val badgeColor = when (badge) {
                                "ON-DEVICE", "LOCAL ONLY" -> Color(0xFF4ADE80)
                                "NOAA LIVE" -> Color(0xFFFFB86C)
                                "TMDB SYNCED", "ACTIVE" -> theme.primaryGlow
                                else -> theme.secondaryGlow
                            }
                            var srcFocused by remember { mutableStateOf(false) }
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(if (srcFocused) GlassCardFocused else GlassCard)
                                    .border(if (srcFocused) 2.dp else 1.dp, if (srcFocused) Color.White else badgeColor.copy(alpha = 0.22f), RoundedCornerShape(14.dp))
                                    .onFocusChanged { srcFocused = it.isFocused }
                                    .focusable()
                                    .clickable { selectedDataSource = src }
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(title, color = TextBright, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(badgeColor.copy(alpha = 0.16f))
                                            .border(1.dp, badgeColor.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                                            .padding(horizontal = 8.dp, vertical = 2.dp)
                                    ) {
                                        Text(badge, color = badgeColor, fontSize = 9.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.8.sp)
                                    }
                                }
                                Text(desc, color = TextMuted, fontSize = 12.sp, lineHeight = 16.sp)
                            }
                        }
                    }
                }
            }
        }
    }

    // Standardized Feature-Rich Data Source & Privacy Inspector Modal
    selectedDataSource?.let { src ->
        val badgeColor = when (src.badge) {
            "ON-DEVICE", "LOCAL ONLY" -> Color(0xFF4ADE80)
            "NOAA LIVE" -> Color(0xFFFFB86C)
            "TMDB SYNCED", "ACTIVE" -> theme.primaryGlow
            else -> theme.secondaryGlow
        }
        val isPureLocal = src.badge == "ON-DEVICE" || src.badge == "LOCAL ONLY"
        CallixModal(
            badge = "TRANSPARENCY  •  ${src.badge}",
            title = src.title,
            accent = badgeColor,
            onDismiss = { selectedDataSource = null },
            actions = {
                CyberPill(
                    label = "Got It",
                    active = true,
                    accent = badgeColor,
                    onClick = { selectedDataSource = null }
                )
            }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                // 1. 3-Column Privacy Telemetry KPI Strip
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(badgeColor.copy(alpha = 0.12f))
                            .border(1.dp, badgeColor.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                            .padding(11.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(if (isPureLocal) "100% LOCAL" else "DIRECT API", fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = badgeColor)
                        Text("Processing", fontSize = 10.sp, color = TextMuted)
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF4ADE80).copy(alpha = 0.10f))
                            .border(1.dp, Color(0xFF4ADE80).copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                            .padding(11.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text("ZERO", fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFF4ADE80))
                        Text("Cloud Storage", fontSize = 10.sp, color = TextMuted)
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(GlassCard)
                            .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(12.dp))
                            .padding(11.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text("NO TRACKERS", fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = TextBright)
                        Text("Telemetry", fontSize = 10.sp, color = TextMuted)
                    }
                }

                // 2. 2-Column Structured Read vs. Stays-Local Cards
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(GlassCard)
                            .border(1.dp, theme.primaryGlow.copy(alpha = 0.25f), RoundedCornerShape(14.dp))
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text("WHAT THIS FEATURE READS", color = theme.primaryGlow, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.sp)
                        Text(src.collected, color = TextBright, fontSize = 12.sp, lineHeight = 17.sp)
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xFF4ADE80).copy(alpha = 0.10f))
                            .border(1.dp, Color(0xFF4ADE80).copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text("STAYS 100% ON YOUR TV", color = Color(0xFF4ADE80), fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.sp)
                        Text(src.staysLocal, color = TextBright, fontSize = 12.sp, lineHeight = 17.sp)
                    }
                }

                // 3. External Network & Controls Bar
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(GlassCard)
                        .border(1.dp, badgeColor.copy(alpha = 0.28f), RoundedCornerShape(14.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("EXTERNAL NETWORK REQUESTS", color = badgeColor, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.sp)
                    Text(src.externalEndpoints, color = Color(0xFFCBD5E1), fontSize = 12.sp, lineHeight = 17.sp)
                    Text("Your Control: ${src.controls}", color = TextMuted, fontSize = 11.sp)
                }
            }
        }
    }
}


