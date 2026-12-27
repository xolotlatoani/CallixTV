package com.blood.tvlauncher

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar

private val BgDark = Color(0xFF0A0D16)
private val CardBg = Color(0xFF141B2D)
private val CardBgFocused = Color(0xFF1D2842)
private val AccentRed = Color(0xFFE53935)
private val AccentCyan = Color(0xFF38BDF8)
private val TextPrimary = Color(0xFFF8FAFC)
private val TextSecondary = Color(0xFF94A3B8)

class MainActivity : ComponentActivity() {
    private lateinit var prefs: LauncherPrefs
    private lateinit var bloodEngine: BloodWasmEngine
    private val gemini = GeminiPersonalizer()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = LauncherPrefs(this)
        bloodEngine = BloodWasmEngine(this)
        applyIntentExtras(intent)

        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    background = BgDark,
                    surface = CardBg,
                    primary = AccentRed,
                    secondary = AccentCyan,
                    onBackground = TextPrimary,
                    onSurface = TextPrimary
                )
            ) {
                Surface(modifier = Modifier.fillMaxSize(), color = BgDark) {
                    BloodTvHomeScreen(
                        prefs = prefs,
                        bloodEngine = bloodEngine,
                        gemini = gemini
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        applyIntentExtras(intent)
    }

    private fun applyIntentExtras(intent: Intent?) {
        intent?.getStringExtra("gemini_api_key")?.takeIf { it.isNotBlank() }?.let {
            prefs.setGeminiApiKey(it)
        }
        intent?.getStringExtra("profile_name")?.takeIf { it.isNotBlank() }?.let {
            prefs.setCustomProfileName(it)
        }
    }
}

@Composable
private fun BloodTvHomeScreen(
    prefs: LauncherPrefs,
    bloodEngine: BloodWasmEngine,
    gemini: GeminiPersonalizer
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var profiles by remember { mutableStateOf(TvDataProviders.loadProfiles(context, prefs)) }
    var activeProfileIdx by remember { mutableIntStateOf(0) }
    var rawApps by remember { mutableStateOf<List<InstalledApp>>(emptyList()) }
    var rawWatchNext by remember { mutableStateOf<List<WatchNextItem>>(emptyList()) }
    var geminiCards by remember { mutableStateOf<List<InsightCard>>(emptyList()) }
    var appFilter by remember { mutableStateOf("ALL") } // ALL, MEDIA
    var homeState by remember { mutableStateOf(HomeUiState()) }
    var showSettings by remember { mutableStateOf(false) }
    var apiKeyDraft by remember { mutableStateOf(prefs.getGeminiApiKey()) }
    var profileNameDraft by remember { mutableStateOf(prefs.getCustomProfileName()) }

    val activeProfile = profiles.getOrElse(activeProfileIdx) {
        ProfileInfo(prefs.getCustomProfileName(), "tv.local")
    }

    fun recomputeWithBlood(
        apps: List<InstalledApp> = rawApps,
        watchNext: List<WatchNextItem> = rawWatchNext,
        cards: List<InsightCard> = geminiCards,
        loading: Boolean = homeState.isGeminiLoading,
        err: String? = homeState.geminiError
    ) {
        scope.launch {
            val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
            val filteredInput = if (appFilter == "MEDIA") apps.filter { it.isMedia } else apps
            val computed = withContext(Dispatchers.Default) {
                bloodEngine.computeHomeState(
                    profile = activeProfile,
                    hour = hour,
                    apps = filteredInput,
                    watchNext = watchNext,
                    geminiCards = cards,
                    query = ""
                )
            }
            homeState = computed.copy(isGeminiLoading = loading, geminiError = err)
        }
    }

    fun refreshGemini(apps: List<InstalledApp> = rawApps, watchNext: List<WatchNextItem> = rawWatchNext) {
        val key = prefs.getGeminiApiKey()
        if (key.isBlank()) {
            geminiCards = emptyList()
            recomputeWithBlood(apps, watchNext, emptyList(), loading = false, err = null)
            return
        }
        scope.launch {
            homeState = homeState.copy(isGeminiLoading = true, geminiError = null)
            val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
            val res = gemini.generatePersonalCards(
                apiKey = key,
                profile = activeProfile,
                hour = hour,
                apps = apps,
                watchNext = watchNext
            )
            res.onSuccess { cards ->
                geminiCards = cards
                recomputeWithBlood(apps, watchNext, cards, loading = false, err = null)
            }.onFailure { e ->
                recomputeWithBlood(apps, watchNext, geminiCards, loading = false, err = e.message)
            }
        }
    }

    LaunchedEffect(activeProfileIdx, appFilter) {
        val loadedApps = withContext(Dispatchers.IO) { TvDataProviders.loadInstalledApps(context, prefs) }
        val loadedWatchNext = withContext(Dispatchers.IO) { TvDataProviders.loadWatchNext(context) }
        rawApps = loadedApps
        rawWatchNext = loadedWatchNext
        recomputeWithBlood(loadedApps, loadedWatchNext, geminiCards)
        if (prefs.getGeminiApiKey().isNotBlank() && geminiCards.isEmpty()) {
            refreshGemini(loadedApps, loadedWatchNext)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xFF101628), BgDark, Color(0xFF07090F))
                )
            )
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 40.dp, vertical = 28.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp)
        ) {
            // 1. Header Bar
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = homeState.greeting,
                            fontSize = 32.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = homeState.subtitle,
                            fontSize = 15.sp,
                            color = TextSecondary
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(20.dp))
                                .background(Color(0xFF1E1420))
                                .border(1.dp, AccentRed.copy(alpha = 0.6f), RoundedCornerShape(20.dp))
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = homeState.engineBadge,
                                fontSize = 12.sp,
                                color = Color(0xFFFF8A80),
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        TvPillButton(
                            label = "Profile: ${activeProfile.name}",
                            onClick = {
                                if (profiles.size > 1) {
                                    activeProfileIdx = (activeProfileIdx + 1) % profiles.size
                                    geminiCards = emptyList()
                                } else {
                                    showSettings = true
                                }
                            }
                        )

                        TvPillButton(
                            label = if (homeState.isGeminiLoading) "Gemini..." else "Refresh Gemini",
                            accent = AccentCyan,
                            onClick = { refreshGemini() }
                        )

                        TvPillButton(
                            label = "Settings",
                            onClick = {
                                apiKeyDraft = prefs.getGeminiApiKey()
                                profileNameDraft = prefs.getCustomProfileName()
                                showSettings = true
                            }
                        )
                    }
                }
            }

            // 2. Gemini Personalized Insights Rail
            item {
                SectionHeader(
                    title = "For You  •  Gemini Personal Brief",
                    subtitle = homeState.geminiError ?: if (prefs.getGeminiApiKey().isBlank()) {
                        "Add a Gemini API key in Settings for live personalized insights"
                    } else {
                        "Tailored for ${activeProfile.name}"
                    }
                )
                Spacer(modifier = Modifier.height(12.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    items(homeState.insights) { card ->
                        InsightCardView(
                            card = card,
                            onClick = {
                                if (card.actionPackage.isNotBlank()) {
                                    TvDataProviders.launchApp(context, prefs, card.actionPackage)
                                } else if (prefs.getGeminiApiKey().isBlank()) {
                                    showSettings = true
                                }
                            }
                        )
                    }
                }
            }

            // 3. Play Next Rail
            item {
                SectionHeader(
                    title = "Play Next",
                    subtitle = if (homeState.playNext.isEmpty()) {
                        "Pending playback titles from YouTube, Netflix, Hulu & Disney+ will appear here"
                    } else {
                        "${homeState.playNext.size} pending titles ranked by Blood"
                    }
                )
                Spacer(modifier = Modifier.height(12.dp))
                if (homeState.playNext.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(CardBg.copy(alpha = 0.6f))
                            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(16.dp))
                            .padding(20.dp)
                    ) {
                        Text(
                            text = "No pending Play Next titles reported yet. Start watching a show in a supported streaming app, or check TV channel permissions.",
                            color = TextSecondary,
                            fontSize = 14.sp
                        )
                    }
                } else {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        items(homeState.playNext, key = { it.id }) { item ->
                            WatchNextCardView(
                                item = item,
                                onClick = { TvDataProviders.launchWatchNext(context, prefs, item) }
                            )
                        }
                    }
                }
            }

            // 4. Browse Apps Section
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SectionHeader(
                        title = "Apps",
                        subtitle = "${homeState.apps.size} apps • ranked by Blood"
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        TvPillButton(
                            label = "All Apps",
                            accent = if (appFilter == "ALL") AccentRed else Color.White.copy(alpha = 0.25f),
                            onClick = { appFilter = "ALL" }
                        )
                        TvPillButton(
                            label = "Media Only",
                            accent = if (appFilter == "MEDIA") AccentRed else Color.White.copy(alpha = 0.25f),
                            onClick = { appFilter = "MEDIA" }
                        )
                    }
                }
                Spacer(modifier = Modifier.height(14.dp))
                val rows = homeState.apps.chunked(5)
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    for (rowApps in rows) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            for (app in rowApps) {
                                AppTileView(
                                    app = app,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        TvDataProviders.launchApp(context, prefs, app.packageName)
                                        val updated = TvDataProviders.loadInstalledApps(context, prefs)
                                        rawApps = updated
                                        recomputeWithBlood(updated, rawWatchNext, geminiCards)
                                    }
                                )
                            }
                            repeat(5 - rowApps.size) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSettings) {
        AlertDialog(
            onDismissRequest = { showSettings = false },
            containerColor = Color(0xFF151C2E),
            title = { Text("Blood TV Settings", color = TextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "Configure your profile name and Gemini API key (uses gemini-3.5-flash-lite via v1/interactions).",
                        color = TextSecondary,
                        fontSize = 13.sp
                    )
                    OutlinedTextField(
                        value = profileNameDraft,
                        onValueChange = { profileNameDraft = it },
                        label = { Text("Profile Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = apiKeyDraft,
                        onValueChange = { apiKeyDraft = it },
                        label = { Text("Gemini API Key") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = AccentRed),
                    onClick = {
                        prefs.setCustomProfileName(profileNameDraft.ifBlank { "Living Room" })
                        prefs.setGeminiApiKey(apiKeyDraft)
                        profiles = TvDataProviders.loadProfiles(context, prefs)
                        activeProfileIdx = 0
                        geminiCards = emptyList()
                        showSettings = false
                        refreshGemini()
                    }
                ) {
                    Text("Save & Personalize")
                }
            },
            dismissButton = {
                TextButton(onClick = { showSettings = false }) {
                    Text("Cancel", color = TextSecondary)
                }
            }
        )
    }
}

@Composable
private fun SectionHeader(title: String, subtitle: String) {
    Column {
        Text(
            text = title,
            fontSize = 20.sp,
            fontWeight = FontWeight.SemiBold,
            color = TextPrimary
        )
        if (subtitle.isNotBlank()) {
            Text(
                text = subtitle,
                fontSize = 13.sp,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun TvPillButton(
    label: String,
    accent: Color = Color.White.copy(alpha = 0.25f),
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.07f else 1f, label = "pillScale")
    Box(
        modifier = Modifier
            .scale(scale)
            .clip(RoundedCornerShape(22.dp))
            .background(if (focused) CardBgFocused else CardBg)
            .border(
                width = if (focused) 2.dp else 1.dp,
                color = if (focused) Color.White else accent,
                shape = RoundedCornerShape(22.dp)
            )
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 9.dp)
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = TextPrimary
        )
    }
}

@Composable
private fun InsightCardView(card: InsightCard, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.05f else 1f, label = "insightScale")
    Column(
        modifier = Modifier
            .scale(scale)
            .width(300.dp)
            .height(132.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(if (focused) CardBgFocused else CardBg)
            .border(
                width = if (focused) 2.5.dp else 1.dp,
                color = if (focused) AccentCyan else Color.White.copy(alpha = 0.1f),
                shape = RoundedCornerShape(16.dp)
            )
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            .clickable { onClick() }
            .padding(16.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = card.tag,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = AccentCyan,
            letterSpacing = 1.sp
        )
        Text(
            text = card.title,
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
            color = TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = card.body,
            fontSize = 13.sp,
            color = TextSecondary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun WatchNextCardView(item: WatchNextItem, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.05f else 1f, label = "wnScale")
    Column(
        modifier = Modifier
            .scale(scale)
            .width(240.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(if (focused) CardBgFocused else CardBg)
            .border(
                width = if (focused) 2.5.dp else 1.dp,
                color = if (focused) AccentRed else Color.White.copy(alpha = 0.1f),
                shape = RoundedCornerShape(16.dp)
            )
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            .clickable { onClick() }
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(126.dp)
                .background(Color(0xFF1E293B)),
            contentAlignment = Alignment.Center
        ) {
            if (item.posterUri.isNotBlank()) {
                AsyncImage(
                    model = item.posterUri,
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Text(
                    text = item.title.take(2).uppercase(),
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Bold,
                    color = AccentCyan
                )
            }
        }
        if (item.progressPct > 0) {
            LinearProgressIndicator(
                progress = { (item.progressPct / 100f).coerceIn(0f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp),
                color = AccentRed,
                trackColor = Color.White.copy(alpha = 0.15f)
            )
        }
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = item.title,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = item.subtitle,
                fontSize = 12.sp,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun AppTileView(
    app: InstalledApp,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.06f else 1f, label = "appScale")
    val bitmap = remember(app.packageName) {
        (app.banner ?: app.icon)?.toSafeBitmap()
    }

    Column(
        modifier = modifier
            .scale(scale)
            .height(112.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (focused) CardBgFocused else CardBg)
            .border(
                width = if (focused) 2.5.dp else 1.dp,
                color = if (focused) Color.White else Color.White.copy(alpha = 0.09f),
                shape = RoundedCornerShape(14.dp)
            )
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            .clickable { onClick() }
            .padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = app.label,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .height(52.dp)
                    .fillMaxWidth()
            )
        } else {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(AccentRed.copy(alpha = 0.2f)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = app.label.take(1).uppercase(),
                    color = TextPrimary,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = app.label,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private fun Drawable.toSafeBitmap(): Bitmap? = runCatching {
    if (this is BitmapDrawable && bitmap != null) return bitmap
    val w = intrinsicWidth.coerceIn(64, 320)
    val h = intrinsicHeight.coerceIn(64, 180)
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    setBounds(0, 0, canvas.width, canvas.height)
    draw(canvas)
    bmp
}.getOrNull()
