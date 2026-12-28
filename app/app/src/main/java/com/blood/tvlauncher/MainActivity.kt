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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private val GlassCard = Color(0xD9161922)
private val GlassCardFocused = Color(0xF2222736)
private val TextBright = Color(0xFFF1F5F9)
private val TextMuted = Color(0xFF9AA4B2)

private enum class NavTab(val label: String) {
    HUB("For You"),
    DISCOVER("Discover"),
    APPS("Apps"),
    SYSTEM("System")
}

class MainActivity : ComponentActivity() {
    private lateinit var prefs: LauncherPrefs
    private lateinit var bloodEngine: BloodWasmEngine
    private val gemini = GeminiPersonalizer()
    private val externalTabSignal = mutableStateOf<Pair<NavTab, Long>?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = LauncherPrefs(this)
        bloodEngine = BloodWasmEngine(this)
        applyIntentExtras(intent)
        if (intent?.action == Intent.ACTION_ALL_APPS) {
            externalTabSignal.value = NavTab.APPS to System.currentTimeMillis()
        }

        setContent {
            var activeTheme by remember { mutableStateOf(prefs.getTheme()) }
            MaterialTheme(
                colorScheme = darkColorScheme(
                    background = activeTheme.bgBottom,
                    surface = GlassCard,
                    primary = activeTheme.primaryGlow,
                    secondary = activeTheme.secondaryGlow,
                    onBackground = TextBright,
                    onSurface = TextBright
                )
            ) {
                Surface(modifier = Modifier.fillMaxSize(), color = activeTheme.bgBottom) {
                    FuturisticBloodTvApp(
                        prefs = prefs,
                        bloodEngine = bloodEngine,
                        gemini = gemini,
                        theme = activeTheme,
                        externalTabSignal = externalTabSignal.value,
                        onThemeChange = {
                            prefs.setTheme(it)
                            activeTheme = it
                        }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        applyIntentExtras(intent)
        if (intent.action == Intent.ACTION_ALL_APPS) {
            externalTabSignal.value = NavTab.APPS to System.currentTimeMillis()
        } else if (intent.action == Intent.ACTION_MAIN || intent.hasCategory(Intent.CATEGORY_HOME)) {
            externalTabSignal.value = NavTab.HUB to System.currentTimeMillis()
        }
    }

    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        if (event.action == android.view.KeyEvent.ACTION_DOWN) {
            when (event.keyCode) {
                android.view.KeyEvent.KEYCODE_ALL_APPS,
                android.view.KeyEvent.KEYCODE_APP_SWITCH,
                android.view.KeyEvent.KEYCODE_MENU -> {
                    externalTabSignal.value = NavTab.APPS to System.currentTimeMillis()
                    return true
                }
            }
            if (handleStreamingShortcutKey(event)) {
                return true
            }
        }
        return super.dispatchKeyEvent(event)
    }

    private fun handleStreamingShortcutKey(event: android.view.KeyEvent): Boolean {
        val code = event.keyCode
        val scan = event.scanCode
        val name = android.view.KeyEvent.keyCodeToString(code).uppercase(Locale.US)

        val targetPkg: String? = when {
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

        if (targetPkg != null) {
            val launchIntent = packageManager.getLeanbackLaunchIntentForPackage(targetPkg)
                ?: packageManager.getLaunchIntentForPackage(targetPkg)
            if (launchIntent != null) {
                launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                prefs.recordLaunch(targetPkg)
                runCatching { startActivity(launchIntent) }
            } else {
                // App not installed — open its Play Store page cleanly
                runCatching {
                    startActivity(
                        Intent(Intent.ACTION_VIEW, android.net.Uri.parse("market://details?id=$targetPkg"))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
            }
            return true
        }
        return false
    }

    private fun applyIntentExtras(intent: Intent?) {
        intent?.getStringExtra("gemini_api_key")?.takeIf { it.isNotBlank() }?.let {
            prefs.setGeminiApiKey(it)
        }
        intent?.getStringExtra("tmdb_api_key")?.takeIf { it.isNotBlank() }?.let {
            prefs.setTmdbApiKey(it)
        }
        intent?.getStringExtra("city")?.takeIf { it.isNotBlank() }?.let {
            prefs.setCityOverride(it)
        }
        intent?.getStringExtra("profile_name")?.takeIf { it.isNotBlank() }?.let {
            prefs.setCustomProfileName(it)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FuturisticBloodTvApp(
    prefs: LauncherPrefs,
    bloodEngine: BloodWasmEngine,
    gemini: GeminiPersonalizer,
    theme: LauncherTheme,
    externalTabSignal: Pair<NavTab, Long>?,
    onThemeChange: (LauncherTheme) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var activeTab by remember { mutableStateOf(NavTab.HUB) }
    var scrollToTopSignal by remember { mutableLongStateOf(0L) }
    var lastBackPressMs by remember { mutableLongStateOf(0L) }
    var profiles by remember { mutableStateOf(TvDataProviders.loadProfiles(context, prefs)) }
    var activeProfileIdx by remember { mutableIntStateOf(0) }
    var weather by remember { mutableStateOf(WeatherInfo()) }
    var calendarEvents by remember { mutableStateOf<List<CalendarEvent>>(emptyList()) }
    var usageHistory by remember { mutableStateOf<List<String>>(emptyList()) }
    var telemetry by remember { mutableStateOf(SystemTelemetry()) }
    var rawApps by remember { mutableStateOf<List<InstalledApp>>(emptyList()) }
    var rawWatchNext by remember { mutableStateOf<List<WatchNextItem>>(emptyList()) }
    var geminiCards by remember { mutableStateOf<List<InsightCard>>(emptyList()) }
    var geminiMoviePicks by remember { mutableStateOf<List<MoviePick>>(emptyList()) }
    var geminiPersona by remember { mutableStateOf(GeminiViewerPersona()) }
    var becauseYouWatchedTitle by remember { mutableStateOf("") }
    var becauseYouWatchedPicks by remember { mutableStateOf<List<MoviePick>>(emptyList()) }
    var appCategory by remember { mutableStateOf("ALL") }
    var pinMode by remember { mutableStateOf(false) }
    var clockText by remember { mutableStateOf("") }
    var dateText by remember { mutableStateOf("") }
    var homeState by remember { mutableStateOf(HomeUiState()) }
    var discoverPrompt by remember { mutableStateOf("") }
    var discoverMood by remember { mutableStateOf("All") }
    var discoverPlatform by remember { mutableStateOf("All") }
    var discoverPageSeed by remember { mutableIntStateOf(0) }
    var liveSearchResults by remember { mutableStateOf<List<MoviePick>>(emptyList()) }
    var isSearchingLive by remember { mutableStateOf(false) }
    var selectedPick by remember { mutableStateOf<MoviePick?>(null) }
    var selectedInsight by remember { mutableStateOf<InsightCard?>(null) }
    var youtubeVideos by remember { mutableStateOf<List<YouTubeVideoItem>>(emptyList()) }
    var youtubeChannels by remember { mutableStateOf<List<String>>(emptyList()) }
    var extraWatchHistory by remember { mutableStateOf<List<String>>(emptyList()) }
    var oauthStatusMsg by remember { mutableStateOf<String?>(null) }
    var tmdbPendingAuth by remember { mutableStateOf<TmdbAuthStart?>(null) }
    var traktQrUrl by remember { mutableStateOf<String?>(null) }
    var phoneSetupUrl by remember { mutableStateOf<String?>(null) }
    var configVersion by remember { mutableIntStateOf(0) }
    var showSettings by remember { mutableStateOf(false) }
    var apiKeyDraft by remember { mutableStateOf(prefs.getGeminiApiKey()) }
    var tmdbKeyDraft by remember { mutableStateOf(prefs.getTmdbApiKey()) }
    var cityDraft by remember { mutableStateOf(prefs.getCityOverride()) }
    var profileNameDraft by remember { mutableStateOf(prefs.getCustomProfileName()) }

    val activeProfile = profiles.getOrElse(activeProfileIdx) {
        ProfileInfo(prefs.getCustomProfileName(), "tv.local", false)
    }
    LaunchedEffect(activeProfile.email) {
        prefs.setActiveProfileEmail(activeProfile.email)
    }

    fun switchToProfile(index: Int) {
        if (index == activeProfileIdx || index !in profiles.indices) return
        val nextProf = profiles[index]
        prefs.setActiveProfileEmail(nextProf.email)
        activeProfileIdx = index
        // Clear per-profile personalization state so everything reloads cleanly for the new user
        geminiCards = emptyList()
        geminiMoviePicks = emptyList()
        geminiPersona = GeminiViewerPersona()
        becauseYouWatchedTitle = ""
        becauseYouWatchedPicks = emptyList()
        youtubeVideos = emptyList()
        youtubeChannels = emptyList()
        extraWatchHistory = emptyList()
        configVersion++
    }

    // Native Android TV Google Account Picker (links already-signed-in TV Google account with 1 click)
    val accountPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val pickedName = result.data?.getStringExtra(AccountManager.KEY_ACCOUNT_NAME).orEmpty()
            if (pickedName.isNotBlank()) {
                prefs.setLinkedGoogleEmail(pickedName)
                prefs.setActiveProfileEmail(pickedName)
                val reloaded = TvDataProviders.loadProfiles(context, prefs)
                profiles = reloaded
                val targetIdx = reloaded.indexOfFirst { it.email.equals(pickedName, ignoreCase = true) }.coerceAtLeast(0)
                activeProfileIdx = targetIdx
                geminiCards = emptyList()
                geminiMoviePicks = emptyList()
                geminiPersona = GeminiViewerPersona()
                becauseYouWatchedTitle = ""
                becauseYouWatchedPicks = emptyList()
                youtubeVideos = emptyList()
                configVersion++
            }
        }
    }

    fun launchTvGoogleAccountPicker() {
        runCatching {
            val intent = AccountManager.newChooseAccountIntent(
                null,
                null,
                arrayOf("com.google"),
                null,
                null,
                null,
                null
            )
            accountPickerLauncher.launch(intent)
        }
    }

    // Home launcher Back-button behavior is registered below once phoneSetupServer is initialized

    // Live clock ticker
    LaunchedEffect(Unit) {
        val timeFmt = SimpleDateFormat("h:mm a", Locale.getDefault())
        val dayFmt = SimpleDateFormat("EEE, MMM d", Locale.getDefault())
        while (true) {
            val now = Date()
            clockText = timeFmt.format(now)
            dateText = dayFmt.format(now)
            delay(30_000L)
        }
    }

    fun recomputeWithBlood(
        apps: List<InstalledApp> = rawApps,
        watchNext: List<WatchNextItem> = rawWatchNext,
        wx: WeatherInfo = weather,
        cal: List<CalendarEvent> = calendarEvents,
        cards: List<InsightCard> = geminiCards,
        picks: List<MoviePick> = geminiMoviePicks,
        loading: Boolean = homeState.isGeminiLoading,
        err: String? = homeState.geminiError
    ) {
        scope.launch {
            val now = Calendar.getInstance()
            val computed = withContext(Dispatchers.Default) {
                bloodEngine.computeHomeState(
                    profile = activeProfile,
                    hour = now.get(Calendar.HOUR_OF_DAY),
                    minute = now.get(Calendar.MINUTE),
                    weather = wx,
                    calendar = cal,
                    apps = apps,
                    watchNext = watchNext,
                    geminiCards = cards,
                    moviePicks = picks,
                    categoryFilter = appCategory,
                    query = ""
                )
            }
            val watchedSet = prefs.getWatchedTitles(activeProfile.email).map { it.lowercase(Locale.US) }.toSet()
            val personalizedPicks = TvDataProviders.personalizeMoviePicksUpfront(
                picks = computed.moviePicks.filterNot { watchedSet.contains(it.title.lowercase(Locale.US)) },
                usageHistory = usageHistory,
                weather = wx,
                hour = now.get(Calendar.HOUR_OF_DAY)
            )
            val smartPinned = TvDataProviders.smartOrderPinnedApps(
                apps = computed.pinnedApps,
                usageHistory = usageHistory,
                hour = now.get(Calendar.HOUR_OF_DAY)
            )
            homeState = computed.copy(
                pinnedApps = smartPinned,
                moviePicks = personalizedPicks,
                isGeminiLoading = loading,
                geminiError = err
            )
            // Enrich Top Picks with real HD movie/show thumbnails & synopses asynchronously (uses TMDB when set!)
            val enriched = TvDataProviders.enrichMoviePicksWithArtwork(personalizedPicks, prefs.getTmdbApiKey())
            homeState = homeState.copy(moviePicks = enriched)
        }
    }

    fun runGeminiPersonalization(
        customPrompt: String? = null,
        interactiveOAuth: Boolean = false,
        apps: List<InstalledApp> = rawApps,
        watchNext: List<WatchNextItem> = rawWatchNext,
        wx: WeatherInfo = weather,
        cal: List<CalendarEvent> = calendarEvents,
        usage: List<String> = usageHistory
    ) {
        scope.launch {
            homeState = homeState.copy(isGeminiLoading = true, geminiError = null)
            val key = prefs.getGeminiApiKey()
            var oauth: String? = null
            if (key.isBlank() && activeProfile.isGoogleAccount) {
                val act = if (interactiveOAuth) context as? android.app.Activity else null
                val (tok, errMsg) = TvDataProviders.tryGetGoogleOAuthToken(context, activeProfile.email, act)
                oauth = tok
                if (errMsg != null) oauthStatusMsg = errMsg
            }
            if (key.isBlank() && oauth.isNullOrBlank()) {
                // Run purely locally with Blood wasm32 + HD artwork — never nag for an API key
                val filteredPicks = if (!customPrompt.isNullOrBlank()) {
                    val q = customPrompt.lowercase(Locale.US)
                    val base = homeState.moviePicks.ifEmpty { geminiMoviePicks }
                    val matched = base.filter { p ->
                        p.title.lowercase(Locale.US).contains(q) ||
                            p.genre.lowercase(Locale.US).contains(q) ||
                            p.platform.lowercase(Locale.US).contains(q) ||
                            p.reason.lowercase(Locale.US).contains(q) ||
                            (q.contains("sci-fi") && p.genre.contains("Sci-Fi", true)) ||
                            (q.contains("anime") && p.genre.contains("Anime", true)) ||
                            (q.contains("comedy") && p.genre.contains("Comedy", true)) ||
                            (q.contains("thriller") && (p.genre.contains("Thriller", true) || p.genre.contains("Mystery", true)))
                    }
                    if (matched.isNotEmpty()) matched else base
                } else {
                    geminiMoviePicks
                }
                recomputeWithBlood(
                    apps, watchNext, wx, cal, geminiCards, filteredPicks,
                    loading = false,
                    err = null
                )
                return@launch
            }
            val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
            val res = gemini.generatePersonalizedFeed(
                apiKey = key,
                oauthBearerToken = oauth,
                profile = activeProfile,
                hour = hour,
                weather = wx,
                calendar = cal,
                usageHistory = usage,
                apps = apps,
                watchNext = watchNext,
                youtubeLiked = youtubeVideos,
                youtubeChannels = youtubeChannels,
                extraHistory = extraWatchHistory,
                alreadyWatched = prefs.getWatchedTitles(activeProfile.email),
                customPrompt = customPrompt
            )
            res.onSuccess { bundle ->
                val curHour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
                val localCards = TvDataProviders.buildLocalPersonalInsights(
                    activeProfile, wx, cal, usage, telemetry, curHour, watchNext.size
                )
                // Layer Gemini AI insights ON TOP of our rich local TV brief cards (never drop Weather/Habits/Health!)
                val aiTaggedCards = bundle.insights.map { it.copy(tag = "✦ AI • ${it.tag}") }
                val mergedInsights = localCards + aiTaggedCards
                val mergedPicks = (bundle.moviePicks + geminiMoviePicks).distinctBy { it.title.lowercase(Locale.US) }
                geminiPersona = bundle.persona
                geminiCards = mergedInsights
                geminiMoviePicks = mergedPicks
                recomputeWithBlood(apps, watchNext, wx, cal, mergedInsights, mergedPicks, loading = false, err = null)
            }.onFailure { e ->
                recomputeWithBlood(apps, watchNext, wx, cal, geminiCards, geminiMoviePicks, loading = false, err = e.message)
            }
        }
    }

    val phoneSetupServer = remember {
        PhoneSetupServer(
            context = context,
            prefs = prefs,
            onConfigUpdated = {
                configVersion++
                scope.launch {
                    val freshWx = TvDataProviders.fetchWeather(context, prefs)
                    if (freshWx.condition.isNotBlank()) weather = freshWx
                    recomputeWithBlood(wx = weather)
                    if (prefs.getGeminiApiKey().isNotBlank()) {
                        runGeminiPersonalization(interactiveOAuth = false, wx = weather)
                    }
                }
            },
            onTriggerYouTubeConnect = {
                scope.launch {
                    oauthStatusMsg = "Connecting YouTube via TV Google Account..."
                    val (tok, err) = YouTubeAndOAuth.getYouTubeOAuthToken(context, activeProfile.email, context as? Activity)
                    if (!tok.isNullOrBlank()) {
                        YouTubeAndOAuth.fetchYouTubePersonalFeed(tok).onSuccess { vids ->
                            youtubeVideos = vids
                            oauthStatusMsg = "YouTube connected! Loaded ${vids.size} personal videos."
                        }.onFailure { e ->
                            oauthStatusMsg = e.message
                        }
                    } else {
                        oauthStatusMsg = err
                    }
                }
            }
        )
    }
    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose { phoneSetupServer.stop() }
    }

    // Remote Home / Apps button signal: ALWAYS closes any open modal, switches tab, and jumps to the very top!
    LaunchedEffect(externalTabSignal) {
        externalTabSignal?.let { (tab, ts) ->
            if (phoneSetupUrl != null || traktQrUrl != null) phoneSetupServer.stop()
            phoneSetupUrl = null
            traktQrUrl = null
            tmdbPendingAuth = null
            selectedPick = null
            selectedInsight = null
            showSettings = false
            activeTab = tab
            scrollToTopSignal = ts
        }
    }

    // Back-button behavior: 1st press closes any modal; pressing Back twice (even from a modal) scrolls to the top!
    BackHandler(enabled = true) {
        val now = System.currentTimeMillis()
        val hadOverlay = phoneSetupUrl != null || tmdbPendingAuth != null || traktQrUrl != null ||
            selectedPick != null || selectedInsight != null || showSettings
        if (hadOverlay) {
            if (phoneSetupUrl != null || traktQrUrl != null) phoneSetupServer.stop()
            phoneSetupUrl = null
            tmdbPendingAuth = null
            traktQrUrl = null
            selectedPick = null
            selectedInsight = null
            showSettings = false
            lastBackPressMs = now
        } else if (now - lastBackPressMs <= 1_800L) {
            lastBackPressMs = 0L
            scrollToTopSignal = now
        } else {
            lastBackPressMs = now
        }
    }

    LaunchedEffect(activeProfileIdx, appCategory) {
        // 1. Load local TV data immediately so apps, telemetry & hero appear in <200ms
        val loadedApps = withContext(Dispatchers.IO) { TvDataProviders.loadInstalledApps(context, prefs) }
        // Continue Watching shows ACTUAL movie/show/video titles only (captured via MediaSession, WatchNext, or launched picks)
        val sysWatchNext = withContext(Dispatchers.IO) { TvDataProviders.loadWatchNext(context) }
        val savedWatchNext = prefs.getSavedWatchNext()
        val watchedNorm = prefs.getWatchedTitles(activeProfile.email).map { TvDataProviders.normalizeWatchTitle(it) }.toSet()
        val loadedWatchNext = TvDataProviders.deduplicateWatchNext(sysWatchNext + savedWatchNext, watchedNorm)
        val loadedCal = withContext(Dispatchers.IO) { TvDataProviders.loadTodayCalendarEvents(context, activeProfile.email) }
        val loadedUsage = withContext(Dispatchers.IO) { TvDataProviders.loadRecentPlatformUsage(context, loadedApps) }
        val loadedTel = withContext(Dispatchers.IO) { TvDataProviders.loadTelemetry(context, loadedUsage) }

        rawApps = loadedApps
        rawWatchNext = loadedWatchNext
        calendarEvents = loadedCal
        usageHistory = loadedUsage
        telemetry = loadedTel

        val curHour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val localInsights = if (geminiCards.isEmpty()) {
            TvDataProviders.buildLocalPersonalInsights(activeProfile, weather, loadedCal, loadedUsage, loadedTel, curHour, loadedWatchNext.size)
        } else {
            geminiCards
        }
        recomputeWithBlood(loadedApps, loadedWatchNext, weather, loadedCal, localInsights, geminiMoviePicks)

        // 2. Fetch live weather asynchronously via native Android Location + NOAA NWS (no ipwho.is!)
        if (weather.condition.isBlank()) {
            scope.launch {
                val loadedWx = TvDataProviders.fetchWeather(context, prefs)
                if (loadedWx.condition.isNotBlank()) {
                    weather = loadedWx
                    val updatedInsights = if (geminiCards.isEmpty()) {
                        TvDataProviders.buildLocalPersonalInsights(activeProfile, loadedWx, loadedCal, loadedUsage, loadedTel, curHour, loadedWatchNext.size)
                    } else {
                        geminiCards
                    }
                    recomputeWithBlood(loadedApps, loadedWatchNext, loadedWx, loadedCal, updatedInsights, geminiMoviePicks)
                }
            }
        }

        // 3. Silently refresh Google real first name, YouTube OAuth feed + Subscriptions, TMDB Watchlist & Trakt history
        scope.launch {
            val collectedExtra = mutableListOf<String>()
            if (activeProfile.isGoogleAccount) {
                // Fetch real Google Account first name (given_name) if not cached yet
                if (prefs.getCachedGoogleFirstName(activeProfile.email).isBlank()) {
                    val givenName = YouTubeAndOAuth.fetchGoogleGivenName(context, activeProfile.email, null)
                    if (!givenName.isNullOrBlank()) {
                        prefs.setCachedGoogleFirstName(activeProfile.email, givenName)
                        profiles = TvDataProviders.loadProfiles(context, prefs)
                        recomputeWithBlood(loadedApps, loadedWatchNext, weather, loadedCal, localInsights, geminiMoviePicks)
                    }
                }
                val (ytTok, _) = YouTubeAndOAuth.getYouTubeOAuthToken(context, activeProfile.email, null)
                if (!ytTok.isNullOrBlank()) {
                    YouTubeAndOAuth.fetchYouTubePersonalFeed(ytTok).onSuccess { vids ->
                        youtubeVideos = vids
                    }
                    YouTubeAndOAuth.fetchYouTubeSubscriptions(ytTok).onSuccess { subs ->
                        youtubeChannels = subs
                    }
                }
            }
            val tmdbKey = prefs.getTmdbApiKey()
            val tmdbSid = prefs.getTmdbSessionId()
            if (tmdbKey.isNotBlank() && tmdbSid.isNotBlank()) {
                val fbPkg = loadedApps.firstOrNull { it.isMedia }?.packageName.orEmpty()
                YouTubeAndOAuth.fetchTmdbWatchlist(tmdbKey, tmdbSid, fbPkg).onSuccess { wl ->
                    if (wl.isNotEmpty()) {
                        collectedExtra.addAll(wl.map { it.title })
                        geminiMoviePicks = (wl + geminiMoviePicks).distinctBy { it.title.lowercase(Locale.US) }
                        recomputeWithBlood(loadedApps, loadedWatchNext, weather, loadedCal, localInsights, geminiMoviePicks)
                    }
                }
            }
            val traktToken = prefs.getTraktAccessToken(activeProfile.email)
            val traktUser = prefs.getTraktUsername(activeProfile.email)
            val traktCid = prefs.getTraktClientId(activeProfile.email)
            val fbMediaPkg = loadedApps.firstOrNull { it.isMedia && !it.packageName.contains("youtube", true) }?.packageName
                ?: loadedApps.firstOrNull { it.isMedia }?.packageName.orEmpty()
            if (traktToken.isNotBlank() && traktCid.isNotBlank()) {
                YouTubeAndOAuth.fetchTraktAuthenticatedHistory(traktToken, traktCid).onSuccess { hist ->
                    collectedExtra.addAll(hist)
                }
                YouTubeAndOAuth.fetchTraktAuthenticatedWatchlist(traktToken, traktCid, fbMediaPkg).onSuccess { traktWl ->
                    if (traktWl.isNotEmpty()) {
                        collectedExtra.addAll(traktWl.map { it.title })
                        val enrichedWl = TvDataProviders.enrichMoviePicksWithArtwork(traktWl, prefs.getTmdbApiKey())
                        geminiMoviePicks = (enrichedWl + geminiMoviePicks).distinctBy { it.title.lowercase(Locale.US) }
                        recomputeWithBlood(loadedApps, loadedWatchNext, weather, loadedCal, localInsights, geminiMoviePicks)
                    }
                }
            } else if (traktUser.isNotBlank() && traktCid.isNotBlank()) {
                YouTubeAndOAuth.fetchTraktRecentHistory(traktUser, traktCid).onSuccess { hist ->
                    collectedExtra.addAll(hist)
                }
            }
            if (collectedExtra.isNotEmpty()) {
                extraWatchHistory = collectedExtra.distinct()
            }
        }

        // 4. Automatically layer Gemini AI personalization + "Because You Watched" in the background (zero prompting!)
        val gKey = prefs.getGeminiApiKey()
        if (gKey.isNotBlank()) {
            runGeminiPersonalization(
                interactiveOAuth = false,
                apps = loadedApps,
                watchNext = loadedWatchNext,
                wx = weather,
                cal = loadedCal,
                usage = loadedUsage
            )
            // Prefer a real movie/TV show (not a short-form YouTube video) as the "Because You Watched" anchor
            val anchor = loadedWatchNext.firstOrNull { !it.appPackage.contains("youtube", ignoreCase = true) }
            if (anchor != null && anchor.title.isNotBlank()) {
                scope.launch {
                    gemini.generateBecauseYouWatchedPicks(gKey, anchor.title, anchor.subtitle, loadedApps, weather)
                        .onSuccess { followUps ->
                            if (followUps.isNotEmpty()) {
                                becauseYouWatchedTitle = anchor.title
                                becauseYouWatchedPicks = TvDataProviders.enrichMoviePicksWithArtwork(followUps, prefs.getTmdbApiKey())
                            }
                        }
                }
            }
        }
    }

    // Auto-populate Discover's non-AI Movies & TV Shows catalog on entry so all 4 rails are always rich
    LaunchedEffect(activeTab, activeProfileIdx) {
        if (activeTab == NavTab.DISCOVER && liveSearchResults.isEmpty() && discoverPrompt.isBlank()) {
            isSearchingLive = true
            val nextSeed = discoverPageSeed + 1
            discoverPageSeed = nextSeed
            val baseRaw = TvDataProviders.discoverByGenre(discoverMood, nextSeed, rawApps, prefs.getTmdbApiKey())
            val base = TvDataProviders.enrichMoviePicksWithArtwork(baseRaw, prefs.getTmdbApiKey())
            val aiPicks = homeState.moviePicks.filter { it.reason.startsWith("✦ AI") }
            liveSearchResults = (aiPicks + base).distinctBy { "${it.mediaType}:${it.title.lowercase(Locale.US)}" }
            isSearchingLive = false
        }
    }

    Box(
        modifier = Modifier.fillMaxSize()
    ) {
        // Live Cozy Weather Ambient Background (adapts to current weather + time of day)
        CozyWeatherBackground(
            weather = weather,
            hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY),
            theme = theme
        )

        Column(modifier = Modifier.fillMaxSize()) {
            // Top Futuristic HUD Bar
            TopHudBar(
                activeTab = activeTab,
                onTabSelect = { activeTab = it },
                theme = theme,
                profile = activeProfile,
                weather = weather,
                clockText = clockText,
                dateText = dateText,
                engineBadge = homeState.engineBadge,
                onGlobalSearchClick = {
                    val katnissVoice = Intent().apply {
                        setClassName(
                            "com.google.android.katniss",
                            "com.google.android.apps.tvsearch.voice.voiceinput.VoiceInputActivity"
                        )
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    val assist = Intent(Intent.ACTION_ASSIST).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    val launched = runCatching { context.startActivity(katnissVoice) }.isSuccess ||
                        runCatching { context.startActivity(assist) }.isSuccess
                    if (!launched) {
                        activeTab = NavTab.DISCOVER
                    }
                },
                onProfileClick = {
                    selectedInsight = InsightCard(
                        tag = "ACCOUNT",
                        title = activeProfile.name,
                        body = activeProfile.email
                    )
                }
            )

            // Active Tab Content
            when (activeTab) {
                NavTab.HUB -> HubTabContent(
                    homeState = homeState.copy(
                        hero = if (geminiPersona.heroTitle.isNotBlank()) {
                            homeState.hero.copy(
                                title = geminiPersona.heroTitle,
                                description = geminiPersona.heroSubtitle.ifBlank { geminiPersona.tonightPlan.ifBlank { homeState.hero.description } },
                                badge = if (geminiPersona.archetype.isNotBlank()) "✦ ${geminiPersona.archetype.uppercase()}" else homeState.hero.badge
                            )
                        } else homeState.hero
                    ),
                    becauseYouWatchedTitle = becauseYouWatchedTitle,
                    becauseYouWatchedPicks = becauseYouWatchedPicks,
                    youtubeVideos = youtubeVideos,
                    weather = weather,
                    usageHistory = usageHistory,
                    profile = activeProfile,
                    profiles = profiles,
                    activeProfileIdx = activeProfileIdx,
                    onSelectProfile = { idx -> switchToProfile(idx) },
                    onAddOrSwitchTvAccount = { launchTvGoogleAccountPicker() },
                    theme = theme,
                    telemetry = telemetry,
                    calendarEvents = calendarEvents,
                    scrollToTopSignal = scrollToTopSignal,
                    onHeroAction = {
                        val h = homeState.hero
                        if (h.actionIntentUri.isNotBlank() || h.actionPackage.isNotBlank()) {
                            TvDataProviders.launchWatchNext(
                                context,
                                prefs,
                                WatchNextItem("hero", h.title, "", h.actionPackage, h.actionIntentUri, h.posterUri, 0, 0)
                            )
                        } else {
                            activeTab = NavTab.DISCOVER
                        }
                    },
                    onOpenDiscover = { activeTab = NavTab.DISCOVER },
                    onRefreshGemini = { runGeminiPersonalization(interactiveOAuth = false) },
                    onLaunchPick = { pick -> selectedPick = pick },
                    onLaunchWatchNext = { item -> TvDataProviders.launchWatchNext(context, prefs, item) },
                    onLaunchApp = { app ->
                        TvDataProviders.launchApp(context, prefs, app.packageName)
                        val updated = TvDataProviders.loadInstalledApps(context, prefs)
                        rawApps = updated
                        recomputeWithBlood(apps = updated)
                    },
                    onLaunchYouTubeVideo = { vid ->
                        val ytPkg = rawApps.firstOrNull { it.packageName.contains("youtube.tv") }?.packageName
                        val intent = Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://www.youtube.com/watch?v=${vid.videoId}"))
                            .apply { if (!ytPkg.isNullOrBlank()) setPackage(ytPkg) }
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        runCatching { context.startActivity(intent) }
                    },
                    onInsightClick = { card ->
                        if (card.actionPackage.isNotBlank()) {
                            TvDataProviders.launchApp(context, prefs, card.actionPackage)
                        } else {
                            selectedInsight = card
                        }
                    }
                )

                NavTab.DISCOVER -> DiscoverTabContent(
                    homeState = homeState,
                    allApps = rawApps,
                    theme = theme,
                    scrollToTopSignal = scrollToTopSignal,
                    promptDraft = discoverPrompt,
                    selectedMood = discoverMood,
                    selectedPlatform = discoverPlatform,
                    liveSearchResults = liveSearchResults,
                    isSearching = isSearchingLive,
                    onPromptChange = { discoverPrompt = it },
                    onMoodSelect = { mood ->
                        discoverMood = mood
                        discoverPrompt = ""
                        discoverPlatform = "All"
                        val nextSeed = discoverPageSeed + 1
                        discoverPageSeed = nextSeed
                        scope.launch {
                            isSearchingLive = true
                            val baseRaw = TvDataProviders.discoverByGenre(mood, nextSeed, rawApps, prefs.getTmdbApiKey())
                            val base = TvDataProviders.enrichMoviePicksWithArtwork(baseRaw, prefs.getTmdbApiKey())
                            liveSearchResults = base
                            val gKey = prefs.getGeminiApiKey()
                            if (gKey.isNotBlank()) {
                                gemini.generateDiscoverPicks(gKey, mood, nextSeed, activeProfile, weather, usageHistory, rawApps)
                                    .onSuccess { aiPicks ->
                                        if (aiPicks.isNotEmpty()) {
                                            val enrichedAi = TvDataProviders.enrichMoviePicksWithArtwork(aiPicks, prefs.getTmdbApiKey())
                                            liveSearchResults = (enrichedAi + base).distinctBy { "${it.mediaType}:${it.title.lowercase(Locale.US)}" }
                                        }
                                    }
                            }
                            isSearchingLive = false
                        }
                    },
                    onRefreshDiscover = {
                        val nextSeed = discoverPageSeed + 1
                        discoverPageSeed = nextSeed
                        scope.launch {
                            isSearchingLive = true
                            if (discoverPrompt.isNotBlank()) {
                                val rawRes = TvDataProviders.searchLiveCatalog(discoverPrompt.trim(), rawApps, prefs.getTmdbApiKey())
                                liveSearchResults = TvDataProviders.enrichMoviePicksWithArtwork(rawRes, prefs.getTmdbApiKey())
                            } else {
                                val baseRaw = TvDataProviders.discoverByGenre(discoverMood, nextSeed, rawApps, prefs.getTmdbApiKey())
                                val base = TvDataProviders.enrichMoviePicksWithArtwork(baseRaw, prefs.getTmdbApiKey())
                                liveSearchResults = base
                                val gKey = prefs.getGeminiApiKey()
                                if (gKey.isNotBlank()) {
                                    gemini.generateDiscoverPicks(gKey, discoverMood, nextSeed, activeProfile, weather, usageHistory, rawApps)
                                        .onSuccess { aiPicks ->
                                            if (aiPicks.isNotEmpty()) {
                                                val enrichedAi = TvDataProviders.enrichMoviePicksWithArtwork(aiPicks, prefs.getTmdbApiKey())
                                                liveSearchResults = (enrichedAi + base).distinctBy { "${it.mediaType}:${it.title.lowercase(Locale.US)}" }
                                            }
                                        }
                                }
                            }
                            isSearchingLive = false
                        }
                    },
                    onPlatformSelect = { plat -> discoverPlatform = plat },
                    onRunSearch = { q ->
                        val trimmed = q.trim()
                        if (trimmed.isBlank()) {
                            liveSearchResults = emptyList()
                        } else {
                            scope.launch {
                                isSearchingLive = true
                                liveSearchResults = TvDataProviders.searchLiveCatalog(trimmed, rawApps, prefs.getTmdbApiKey())
                                isSearchingLive = false
                            }
                        }
                    },
                    onClearSearch = {
                        discoverPrompt = ""
                        discoverMood = "All"
                        discoverPlatform = "All"
                        liveSearchResults = emptyList()
                    },
                    onLaunchPick = { pick -> selectedPick = pick },
                    onLaunchApp = { app ->
                        TvDataProviders.launchApp(context, prefs, app.packageName)
                        val updated = TvDataProviders.loadInstalledApps(context, prefs)
                        rawApps = updated
                        recomputeWithBlood(apps = updated)
                    }
                )

                NavTab.APPS -> AppsTabContent(
                    homeState = homeState,
                    theme = theme,
                    scrollToTopSignal = scrollToTopSignal,
                    selectedCategory = appCategory,
                    pinMode = pinMode,
                    onCategoryChange = { appCategory = it },
                    onTogglePinMode = { pinMode = !pinMode },
                    onAppClick = { app ->
                        if (pinMode) {
                            prefs.togglePinned(app.packageName)
                            val updated = TvDataProviders.loadInstalledApps(context, prefs)
                            rawApps = updated
                            recomputeWithBlood(apps = updated)
                        } else {
                            TvDataProviders.launchApp(context, prefs, app.packageName)
                            val updated = TvDataProviders.loadInstalledApps(context, prefs)
                            rawApps = updated
                            recomputeWithBlood(apps = updated)
                        }
                    }
                )

                NavTab.SYSTEM -> SystemTabContent(
                    theme = theme,
                    scrollToTopSignal = scrollToTopSignal,
                    profile = activeProfile,
                    profilesCount = profiles.size,
                    telemetry = telemetry,
                    calendarCount = calendarEvents.size,
                    usageHistory = usageHistory,
                    hasApiKey = remember(configVersion) { prefs.getGeminiApiKey().isNotBlank() },
                    engineBadge = homeState.engineBadge,
                    onSelectTheme = onThemeChange,
                    onOpenSettings = {
                        apiKeyDraft = prefs.getGeminiApiKey()
                        tmdbKeyDraft = prefs.getTmdbApiKey()
                        cityDraft = prefs.getCityOverride()
                        profileNameDraft = prefs.getCustomProfileName()
                        showSettings = true
                    },
                    onOpenUsageAccess = { TvDataProviders.openUsageAccessSettings(context) },
                    onOpenAndroidSettings = { TvDataProviders.openAndroidSettings(context) },
                    onLinkGoogleAccount = { launchTvGoogleAccountPicker() },
                    oauthStatusMsg = oauthStatusMsg,
                    hasYouTubeConnected = youtubeVideos.isNotEmpty(),
                    hasTmdbSession = remember(configVersion) { prefs.getTmdbSessionId().isNotBlank() },
                    hasTraktLinked = remember(configVersion, activeProfile.email) { prefs.isTraktLinked(activeProfile.email) },
                    traktUsername = remember(configVersion, activeProfile.email) { prefs.getTraktUsername(activeProfile.email) },
                    onConnectYouTube = {
                        scope.launch {
                            oauthStatusMsg = "Connecting YouTube via TV Google Account..."
                            val (tok, err) = YouTubeAndOAuth.getYouTubeOAuthToken(context, activeProfile.email, context as? Activity)
                            if (!tok.isNullOrBlank()) {
                                YouTubeAndOAuth.fetchYouTubePersonalFeed(tok).onSuccess { vids ->
                                    youtubeVideos = vids
                                    oauthStatusMsg = "YouTube connected! Loaded ${vids.size} personal videos."
                                }.onFailure { e ->
                                    oauthStatusMsg = e.message
                                }
                            } else {
                                oauthStatusMsg = err
                            }
                        }
                    },
                    onConnectTmdbOAuth = {
                        if (prefs.getTmdbApiKey().isBlank()) {
                            // Open local Wi-Fi Phone Setup immediately so user sets it up on their phone!
                            phoneSetupUrl = phoneSetupServer.start()
                        } else {
                            scope.launch {
                                oauthStatusMsg = "Starting TMDB phone-approval OAuth..."
                                YouTubeAndOAuth.startTmdbPhoneOAuth(prefs.getTmdbApiKey()).onSuccess { start ->
                                    tmdbPendingAuth = start
                                    oauthStatusMsg = null
                                }.onFailure { e ->
                                    oauthStatusMsg = e.message
                                }
                            }
                        }
                    },
                    onConnectTrakt = {
                        traktQrUrl = "${phoneSetupServer.start()}/trakt-start"
                    },
                    onOpenPhoneSetup = {
                        phoneSetupUrl = phoneSetupServer.start()
                    },
                    onRefreshAll = {
                        profiles = TvDataProviders.loadProfiles(context, prefs)
                        runGeminiPersonalization(interactiveOAuth = false)
                    }
                )
            }
        }
    }

    // Standardized CallixModal: Trakt.tv OAuth 2.0 PKCE 1-Tap Sign-In (Client ID only, zero secret!)
    traktQrUrl?.let { qrUrl ->
        val isNowLinked = remember(configVersion, activeProfile.email) { prefs.isTraktLinked(activeProfile.email) }
        val linkedUser = remember(configVersion, activeProfile.email) { prefs.getTraktUsername(activeProfile.email) }
        CallixModal(
            badge = "TRAKT.TV • OAUTH PKCE",
            title = if (isNowLinked) "Trakt.tv Connected (@$linkedUser)" else "Sign In with Your Trakt.tv Account",
            accent = if (isNowLinked) Color(0xFF4ADE80) else Color(0xFFED1C24),
            onDismiss = {
                phoneSetupServer.stop()
                traktQrUrl = null
            },
            actions = {
                CyberPill(
                    label = if (isNowLinked) "Done" else "Cancel",
                    active = isNowLinked,
                    accent = if (isNowLinked) Color(0xFF4ADE80) else Color.White.copy(alpha = 0.25f)
                ) {
                    phoneSetupServer.stop()
                    traktQrUrl = null
                }
            }
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(22.dp), verticalAlignment = Alignment.CenterVertically) {
                QrCodeBox(content = qrUrl, sizeDp = 172)
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    HudChip(
                        if (isNowLinked) "✓ LINKED (@$linkedUser)" else "1-TAP PKCE • NO API KEY",
                        if (isNowLinked) Color(0xFF4ADE80) else Color(0xFFED1C24)
                    )
                    Text(
                        text = if (isNowLinked) {
                            "Signed in for ${activeProfile.name}! Your watched Netflix, HBO Max, Hulu, Disney+, Prime & Plex history now personalizes Gemini recommendations."
                        } else {
                            "Scan this QR code with your phone (same Wi-Fi). It opens Trakt.tv directly — sign in to your existing account and tap Authorize to connect ${activeProfile.name} automatically."
                        },
                        color = Color(0xFFCBD5E1),
                        fontSize = 13.sp,
                        lineHeight = 18.sp
                    )
                    Text(
                        text = qrUrl,
                        color = theme.primaryGlow,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }

    // Standardized CallixModal: Phone Setup QR (connect Gemini AI, YouTube & TMDB from your phone!)
    phoneSetupUrl?.let { url ->
        CallixModal(
            badge = "PHONE SETUP • WI-FI",
            title = "Set Up CallixTV From Your Phone",
            accent = theme.primaryGlow,
            onDismiss = {
                phoneSetupServer.stop()
                phoneSetupUrl = null
            },
            actions = {
                CyberPill(
                    label = "Done",
                    active = true,
                    accent = theme.primaryGlow,
                    onClick = {
                        phoneSetupServer.stop()
                        phoneSetupUrl = null
                    }
                )
            }
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(22.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                QrCodeBox(content = url, sizeDp = 172)
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        HudChip(
                            if (prefs.getGeminiApiKey().isNotBlank()) "✓ GEMINI" else "GEMINI",
                            if (prefs.getGeminiApiKey().isNotBlank()) Color(0xFF4ADE80) else Color(0xFFC084FC)
                        )
                        HudChip(
                            if (prefs.getTmdbSessionId().isNotBlank()) "✓ TMDB" else "TMDB",
                            if (prefs.getTmdbSessionId().isNotBlank()) Color(0xFF4ADE80) else theme.secondaryGlow
                        )
                        HudChip(
                            if (youtubeVideos.isNotEmpty()) "✓ YOUTUBE" else "YOUTUBE",
                            if (youtubeVideos.isNotEmpty()) Color(0xFF4ADE80) else Color(0xFFFF0033)
                        )
                        HudChip(
                            if (prefs.isTraktLinked(activeProfile.email)) "✓ TRAKT" else "TRAKT",
                            if (prefs.isTraktLinked(activeProfile.email)) Color(0xFF4ADE80) else Color(0xFFED1C24)
                        )
                    }
                    Text(
                        text = "Scan with your phone camera (same Wi-Fi) to configure Gemini AI for ${activeProfile.name}, connect YouTube, and 1-tap sign in to TMDB:",
                        color = Color(0xFFCBD5E1),
                        fontSize = 13.sp,
                        lineHeight = 18.sp
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(GlassCard)
                            .border(1.dp, theme.secondaryGlow.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = url,
                            color = theme.secondaryGlow,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                    Text(
                        text = "Changes sync straight to your TV in real time — zero remote typing.",
                        color = TextMuted,
                        fontSize = 12.sp
                    )
                }
            }
        }
    }

    // TMDB Phone-Approval OAuth Modal (approve on your phone, zero typing on TV!)
    tmdbPendingAuth?.let { pending ->
        AlertDialog(
            onDismissRequest = { tmdbPendingAuth = null },
            containerColor = Color(0xFF121622),
            title = { Text("Connect TMDB on Your Phone", color = TextBright) },
            text = {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    QrCodeBox(content = pending.approveUrl, sizeDp = 160)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "1. Scan this QR code on your phone and tap Approve on TMDB:",
                            color = TextMuted,
                            fontSize = 13.sp
                        )
                        Text(
                            text = pending.approveUrl,
                            color = theme.secondaryGlow,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "2. Then click \"I Approved It\" below to sync your Watchlist.",
                            color = TextMuted,
                            fontSize = 13.sp
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = theme.primaryGlow),
                    onClick = {
                        val tok = pending.requestToken
                        tmdbPendingAuth = null
                        scope.launch {
                            YouTubeAndOAuth.completeTmdbPhoneOAuth(prefs.getTmdbApiKey(), tok).onSuccess { sid ->
                                prefs.setTmdbSessionId(sid)
                                oauthStatusMsg = "TMDB Watchlist connected!"
                                val fbPkg = rawApps.firstOrNull { it.isMedia }?.packageName.orEmpty()
                                YouTubeAndOAuth.fetchTmdbWatchlist(prefs.getTmdbApiKey(), sid, fbPkg).onSuccess { wl ->
                                    if (wl.isNotEmpty()) {
                                        geminiMoviePicks = (wl + geminiMoviePicks).distinctBy { it.title.lowercase(Locale.US) }
                                        recomputeWithBlood(picks = geminiMoviePicks)
                                    }
                                }
                            }.onFailure { e ->
                                oauthStatusMsg = e.message
                            }
                        }
                    }
                ) {
                    Text("I Approved It", color = Color.Black, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { tmdbPendingAuth = null }) {
                    Text("Cancel", color = TextMuted)
                }
            }
        )
    }

    // Standardized CallixModal for Personal Brief & Profile Cards
    selectedInsight?.let { card ->
        val tag = card.tag.uppercase(Locale.US)
        val modalAccent = when {
            tag.contains("WEATHER") -> Color(0xFFFFB86C)
            tag.contains("HABIT") -> theme.primaryGlow
            tag.contains("HEALTH") -> Color(0xFF4ADE80)
            tag.contains("CALENDAR") -> Color(0xFF38BDF8)
            else -> theme.secondaryGlow
        }
        CallixModal(
            badge = tag,
            title = card.title,
            accent = modalAccent,
            onDismiss = { selectedInsight = null },
            actions = {
                when {
                    tag.contains("WEATHER") -> {
                        CyberPill(
                            label = "↻ Refresh Weather",
                            active = true,
                            accent = modalAccent,
                            onClick = {
                                selectedInsight = null
                                scope.launch {
                                    val fresh = TvDataProviders.fetchWeather(context, prefs)
                                    if (fresh.condition.isNotBlank()) {
                                        weather = fresh
                                        recomputeWithBlood(wx = fresh)
                                    }
                                }
                            }
                        )
                    }
                    tag.contains("ACCOUNT") -> {
                        CyberPill(
                            label = "Switch Account",
                            active = true,
                            accent = modalAccent,
                            onClick = {
                                selectedInsight = null
                                launchTvGoogleAccountPicker()
                            }
                        )
                    }
                    tag.contains("VIBE") -> {
                        CyberPill(
                            label = "✦ Explore Discover",
                            active = true,
                            accent = modalAccent,
                            onClick = {
                                selectedInsight = null
                                activeTab = NavTab.DISCOVER
                            }
                        )
                    }
                    else -> {
                        CyberPill(
                            label = "Done",
                            active = true,
                            accent = modalAccent,
                            onClick = { selectedInsight = null }
                        )
                    }
                }
                CyberPill(
                    label = "Close",
                    active = false,
                    accent = Color.White.copy(alpha = 0.3f),
                    onClick = { selectedInsight = null }
                )
            }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    when {
                        tag.contains("WEATHER") -> {
                            // Hero Temperature & Condition Glass Card
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(modalAccent.copy(alpha = 0.12f))
                                    .border(1.dp, modalAccent.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                                    .padding(16.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text(
                                        text = if (weather.condition.isNotBlank()) "${weather.tempF}°" else "--°",
                                        fontSize = 46.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = TextBright
                                    )
                                    Column(modifier = Modifier.padding(bottom = 6.dp)) {
                                        Text(
                                            text = weather.condition.ifBlank { "Loading..." },
                                            fontSize = 16.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = TextBright
                                        )
                                        Text(
                                            text = weather.city.ifBlank { "Local Area" },
                                            fontSize = 12.sp,
                                            color = modalAccent,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    HudChip("LIVE NOAA", modalAccent)
                                }
                            }

                            // Visual Low / High Temperature Range Bar
                            if (weather.condition.isNotBlank()) {
                                val span = (weather.highF - weather.lowF).coerceAtLeast(1)
                                val pos = ((weather.tempF - weather.lowF).toFloat() / span.toFloat()).coerceIn(0.12f, 0.95f)
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(GlassCard)
                                        .border(1.dp, Color.White.copy(alpha = 0.1f), RoundedCornerShape(12.dp))
                                        .padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text("TODAY'S RANGE", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = TextMuted, letterSpacing = 1.sp)
                                        Text("Low ${weather.lowF}°F  •  High ${weather.highF}°F", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = TextBright)
                                    }
                                    LinearProgressIndicator(
                                        progress = { pos },
                                        modifier = Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(4.dp)),
                                        color = modalAccent,
                                        trackColor = Color.White.copy(alpha = 0.14f)
                                    )
                                }
                            }

                            // Ambient Backdrop Status Strip
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(GlassCard)
                                        .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(12.dp))
                                        .padding(12.dp)
                                ) {
                                    Text("COZY BACKDROP", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = modalAccent)
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text("Live-Synced & Rotating", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = TextBright)
                                }
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(GlassCard)
                                        .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(12.dp))
                                        .padding(12.dp)
                                ) {
                                    Text("LOCATION SOURCE", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = theme.secondaryGlow)
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text("Auto-Detected From TV", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = TextBright, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }

                        tag.contains("HABIT") -> {
                            val parsed = usageHistory.map { line ->
                                val name = line.substringBefore(" (")
                                val mins = Regex("\\((\\d+)m").find(line)?.groupValues?.get(1)?.toLongOrNull() ?: 1L
                                name to mins
                            }
                            val totalMins = parsed.sumOf { it.second }.coerceAtLeast(1L)
                            val maxMins = (parsed.maxOfOrNull { it.second } ?: 1L).coerceAtLeast(1L)
                            val totalLbl = if (totalMins >= 60L) "${totalMins / 60}h ${totalMins % 60}m" else "${totalMins}m"

                            if (parsed.isEmpty()) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(GlassCard)
                                        .padding(16.dp)
                                ) {
                                    Text("No viewing history recorded yet. Watch your favorite apps to populate live 7-day charts.", color = TextMuted, fontSize = 13.sp)
                                }
                            } else {
                                // KPI Summary Row
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(modalAccent.copy(alpha = 0.14f))
                                            .border(1.dp, modalAccent.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                                            .padding(12.dp)
                                    ) {
                                        Text("7-DAY TOTAL", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = modalAccent, letterSpacing = 1.sp)
                                        Text(totalLbl, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = TextBright)
                                    }
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(GlassCard)
                                            .border(1.dp, Color.White.copy(alpha = 0.1f), RoundedCornerShape(12.dp))
                                            .padding(12.dp)
                                    ) {
                                        Text("#1 FAVORITE", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = theme.secondaryGlow, letterSpacing = 1.sp)
                                        Text(parsed.first().first, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = TextBright, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }

                                // Proportional Bar Chart
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(GlassCard)
                                        .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(12.dp))
                                        .padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    for ((appName, mins) in parsed.take(5)) {
                                        val frac = (mins.toFloat() / maxMins.toFloat()).coerceIn(0.08f, 1f)
                                        val sharePct = ((mins * 100L) / totalMins).coerceIn(1L, 100L)
                                        val timeLbl = if (mins >= 60L) "${mins / 60}h ${mins % 60}m" else "${mins}m"
                                        val barColor = platformAccentColor(appName, modalAccent)
                                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                                Text(appName, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = TextBright)
                                                Text("$timeLbl  ($sharePct%)", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = barColor)
                                            }
                                            LinearProgressIndicator(
                                                progress = { frac },
                                                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                                                color = barColor,
                                                trackColor = Color.White.copy(alpha = 0.12f)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        tag.contains("HEALTH") -> {
                            val ramFrac = if (telemetry.ramTotalMb > 0) (telemetry.ramUsedMb.toFloat() / telemetry.ramTotalMb.toFloat()).coerceIn(0f, 1f) else 0.5f
                            val ramPct = (ramFrac * 100).toInt()
                            val stUsed = (telemetry.storageTotalGb - telemetry.storageFreeGb).coerceAtLeast(0f)
                            val stFrac = if (telemetry.storageTotalGb > 0f) (stUsed / telemetry.storageTotalGb).coerceIn(0f, 1f) else 0.4f
                            val stFreePct = ((1f - stFrac) * 100).toInt()

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(GlassCard)
                                    .border(1.dp, Color(0xFF38BDF8).copy(alpha = 0.3f), RoundedCornerShape(12.dp))
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("MEMORY (RAM)", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color(0xFF38BDF8), letterSpacing = 1.sp)
                                    Text("${telemetry.ramUsedMb} / ${telemetry.ramTotalMb} MB ($ramPct%)", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TextBright)
                                }
                                LinearProgressIndicator(
                                    progress = { ramFrac },
                                    modifier = Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(4.dp)),
                                    color = Color(0xFF38BDF8),
                                    trackColor = Color.White.copy(alpha = 0.12f)
                                )
                            }

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(GlassCard)
                                    .border(1.dp, modalAccent.copy(alpha = 0.3f), RoundedCornerShape(12.dp))
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("INTERNAL STORAGE", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = modalAccent, letterSpacing = 1.sp)
                                    Text(String.format(Locale.US, "%.1f / %.1f GB free (%d%%)", telemetry.storageFreeGb, telemetry.storageTotalGb, stFreePct), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TextBright)
                                }
                                LinearProgressIndicator(
                                    progress = { stFrac },
                                    modifier = Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(4.dp)),
                                    color = modalAccent,
                                    trackColor = Color.White.copy(alpha = 0.12f)
                                )
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                HudChip("AD-FREE OS", modalAccent)
                                HudChip("FAST MODE", theme.primaryGlow)
                                HudChip("BLOOD WASM", theme.secondaryGlow)
                            }
                        }

                        tag.contains("ACCOUNT") -> {
                            val hasGeminiLinked = remember(configVersion, activeProfile.email) { prefs.getGeminiApiKey(activeProfile.email).isNotBlank() }
                            val hasTmdbLinked = remember(configVersion) { prefs.getTmdbSessionId().isNotBlank() }
                            val hasTraktLinked = remember(configVersion, activeProfile.email) { prefs.isTraktLinked(activeProfile.email) }
                            val totalWatchMins = usageHistory.sumOf { line ->
                                Regex("\\((\\d+)m").find(line)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
                            }
                            val watchLbl = if (totalWatchMins >= 60L) "${totalWatchMins / 60}h" else "${totalWatchMins}m"
                            val aiInsightCards = homeState.insights.filter { it.tag.contains("AI", ignoreCase = true) }
                            val aiPicksList = homeState.moviePicks.filter { it.reason.startsWith("✦ AI") }
                            val topGenres = (if (aiPicksList.isNotEmpty()) aiPicksList else homeState.moviePicks)
                                .map { it.genre.substringBefore(" /").trim() }
                                .filter { it.isNotBlank() }
                                .groupingBy { it }
                                .eachCount()
                                .entries
                                .sortedByDescending { it.value }
                                .take(3)
                                .map { it.key }

                            // 2-Column Side-by-Side Layout so EVERYTHING fits cleanly with ZERO top/bottom cut-off!
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                // Left Column: Identity + Connected Badges + 2x2 KPI Grid
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(modalAccent.copy(alpha = 0.12f))
                                            .border(1.dp, modalAccent.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                                            .padding(12.dp),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(44.dp)
                                                .clip(CircleShape)
                                                .background(modalAccent.copy(alpha = 0.25f))
                                                .border(2.dp, modalAccent, CircleShape),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(activeProfile.name.take(1).uppercase(), fontSize = 19.sp, fontWeight = FontWeight.ExtraBold, color = TextBright)
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(activeProfile.name, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = TextBright, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(activeProfile.email, fontSize = 11.sp, color = TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }

                                    FlowRow(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        HudChip(if (activeProfile.isGoogleAccount) "GOOGLE" else "LOCAL", if (activeProfile.isGoogleAccount) Color(0xFF4ADE80) else modalAccent)
                                        HudChip(if (hasGeminiLinked) "✦ GEMINI" else "LOCAL AI", if (hasGeminiLinked) Color(0xFFC084FC) else TextMuted)
                                        if (hasTmdbLinked) HudChip("✓ TMDB", theme.secondaryGlow)
                                        if (youtubeVideos.isNotEmpty()) HudChip("✓ YT", Color(0xFFFF0033))
                                        if (hasTraktLinked) HudChip("✓ TRAKT", Color(0xFF4ADE80))
                                    }

                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Column(
                                            modifier = Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(GlassCard).padding(9.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally
                                        ) {
                                            Text("${homeState.totalApps}", fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = theme.primaryGlow)
                                            Text("Apps", fontSize = 10.sp, color = TextMuted)
                                        }
                                        Column(
                                            modifier = Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(GlassCard).padding(9.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally
                                        ) {
                                            Text(watchLbl, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFF4ADE80))
                                            Text("7d Watch", fontSize = 10.sp, color = TextMuted)
                                        }
                                    }
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Column(
                                            modifier = Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(GlassCard).padding(9.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally
                                        ) {
                                            Text("${homeState.playNext.size}", fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = theme.secondaryGlow)
                                            Text("Resume", fontSize = 10.sp, color = TextMuted)
                                        }
                                        Column(
                                            modifier = Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(GlassCard).padding(9.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally
                                        ) {
                                            Text("${calendarEvents.size}", fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFF38BDF8))
                                            Text("Events 36h", fontSize = 10.sp, color = TextMuted)
                                        }
                                    }
                                }

                                // Right Column: Gemini Viewer Profile (or Local Viewing Summary for non-Gemini users)
                                Column(
                                    modifier = Modifier
                                        .weight(1.15f)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(if (hasGeminiLinked) Color(0xFFC084FC).copy(alpha = 0.12f) else GlassCard)
                                        .border(1.dp, if (hasGeminiLinked) Color(0xFFC084FC).copy(alpha = 0.35f) else Color.White.copy(alpha = 0.10f), RoundedCornerShape(14.dp))
                                        .padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = when {
                                            hasGeminiLinked && geminiPersona.archetype.isNotBlank() -> "✦ ${geminiPersona.archetype.uppercase()}"
                                            hasGeminiLinked -> "✦ GEMINI VIEWER PROFILE"
                                            else -> "VIEWING SUMMARY"
                                        },
                                        color = if (hasGeminiLinked) Color(0xFFC084FC) else theme.secondaryGlow,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        letterSpacing = 1.sp
                                    )
                                    if (hasGeminiLinked && geminiPersona.summary.isNotBlank()) {
                                        Text(geminiPersona.summary, color = TextBright, fontSize = 12.sp, lineHeight = 16.sp, maxLines = 4, overflow = TextOverflow.Ellipsis)
                                    } else if (hasGeminiLinked && aiInsightCards.isNotEmpty()) {
                                        Text("${aiInsightCards.first().title}: ${aiInsightCards.first().body}", color = TextBright, fontSize = 12.sp, lineHeight = 16.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                                    } else if (!hasGeminiLinked) {
                                        Text("Personalized locally with Blood wasm32 using your 7-day TV habits. Connect optional Gemini AI via Phone QR for deeper viewer insights.", color = Color(0xFFCBD5E1), fontSize = 12.sp, lineHeight = 16.sp)
                                    }
                                    if (hasGeminiLinked && geminiPersona.tonightPlan.isNotBlank()) {
                                        Text("Tonight: ${geminiPersona.tonightPlan}", color = Color(0xFFE2E8F0), fontSize = 11.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    }
                                    if (topGenres.isNotEmpty()) {
                                        Text("Top Genres: ${topGenres.joinToString(" • ")}", color = theme.primaryGlow, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    if (usageHistory.isNotEmpty()) {
                                        Text("Top Apps: ${usageHistory.take(3).joinToString(" • ")}", color = Color(0xFFCBD5E1), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    if (weather.city.isNotBlank()) {
                                        Text("TV Area: ${weather.city} (${weather.tempF}°F)", color = Color(0xFFFFB86C), fontSize = 11.sp, maxLines = 1)
                                    }
                                }
                            }
                        }

                        tag.contains("CALENDAR") -> {
                            if (calendarEvents.isEmpty()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(Color(0xFF4ADE80).copy(alpha = 0.12f))
                                        .border(1.dp, Color(0xFF4ADE80).copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                                        .padding(16.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    HudChip("36H CLEAR", Color(0xFF4ADE80))
                                    Text("No upcoming events — uninterrupted movie & show time ahead.", color = TextBright, fontSize = 13.sp)
                                }
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    for (ev in calendarEvents) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(GlassCard)
                                                .border(1.dp, modalAccent.copy(alpha = 0.25f), RoundedCornerShape(12.dp))
                                                .padding(12.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(ev.title, color = TextBright, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                                if (ev.location.isNotBlank()) {
                                                    Text(ev.location, color = TextMuted, fontSize = 11.sp)
                                                }
                                            }
                                            HudChip(ev.timeLabel, modalAccent)
                                        }
                                    }
                                }
                            }
                        }

                        else -> {
                            // Morning / Afternoon / Evening Vibe rich panel
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (weather.condition.isNotBlank()) {
                                    HudChip("${weather.tempF}°F ${weather.condition}", Color(0xFFFFB86C))
                                }
                                if (telemetry.topPlatformThisWeek.isNotBlank()) {
                                    HudChip("TOP: ${telemetry.topPlatformThisWeek}", theme.primaryGlow)
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(modalAccent.copy(alpha = 0.10f))
                                    .border(1.dp, modalAccent.copy(alpha = 0.3f), RoundedCornerShape(12.dp))
                                    .padding(14.dp)
                            ) {
                                Text(card.body, color = TextBright, fontSize = 14.sp)
                            }
                            Text(
                                text = "Play Next & Discover are automatically ranked for this vibe.",
                                color = TextMuted,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
        }
    }

    // Full-Bleed Cinematic Title Detail Modal (Backdrop Artwork + Content Rating/Advisories + Expandable Description + Watch)
    selectedPick?.let { pick ->
        var resolvedPoster by remember(pick.title) { mutableStateOf(pick.posterUrl) }
        var resolvedOverview by remember(pick.title) { mutableStateOf(pick.overview) }
        var contentRating by remember(pick.title) { mutableStateOf("") }
        var ratingAdvisory by remember(pick.title) { mutableStateOf("") }
        var trailerUrl by remember(pick.title) { mutableStateOf("") }
        var providerInfo by remember(pick.title) { mutableStateOf<WatchProviderInfo?>(null) }
        var isWatched by remember(pick.title) { mutableStateOf(prefs.isTitleWatched(pick.title, activeProfile.email)) }
        var expandDesc by remember(pick.title) { mutableStateOf(false) }

        LaunchedEffect(pick.title) {
            val tmdbKey = prefs.getTmdbApiKey()
            if (resolvedPoster.isBlank() || resolvedOverview.isBlank()) {
                val (fetchedArt, fetchedDesc) = TvDataProviders.fetchMediaArtworkAndInfo(pick.title, tmdbKey)
                if (resolvedPoster.isBlank() && fetchedArt.isNotBlank()) resolvedPoster = fetchedArt
                if (resolvedOverview.isBlank() && fetchedDesc.isNotBlank()) resolvedOverview = fetchedDesc
            }
            val (cert, adv) = TvDataProviders.fetchTitleContentRating(pick.title, pick.mediaType, tmdbKey)
            contentRating = cert
            ratingAdvisory = adv
            trailerUrl = TvDataProviders.fetchTrailerUrl(pick.title, pick.year, pick.mediaType, tmdbKey)
            providerInfo = TvDataProviders.fetchWatchProviderDetails(pick.title, pick.mediaType, tmdbKey, rawApps)
        }

        val effectivePlatform = providerInfo?.platform?.ifBlank { pick.platform } ?: pick.platform
        val effectivePackage = providerInfo?.actionPackage?.ifBlank { pick.actionPackage } ?: pick.actionPackage
        val effectiveAccess = (providerInfo?.accessType?.ifBlank { pick.accessType } ?: pick.accessType).uppercase(Locale.US)
        val isRentOrBuy = effectiveAccess.contains("RENT") || effectiveAccess.contains("BUY")
        val platformColor = platformAccentColor(effectivePlatform, theme.secondaryGlow)
        val ratingOutOf10 = String.format(Locale.US, "%.1f", (pick.matchPct.coerceIn(70L, 99L) / 10.0))
        val ratingColor = when (contentRating.uppercase(Locale.US)) {
            "R", "NC-17", "TV-MA" -> Color(0xFFF87171)
            "PG-13", "TV-14" -> Color(0xFFFBBF24)
            "PG", "TV-PG", "G", "TV-G", "TV-Y", "TV-Y7" -> Color(0xFF4ADE80)
            else -> TextMuted
        }
        val watchLabel = when {
            isRentOrBuy -> "▶ Rent / Buy on $effectivePlatform"
            effectivePlatform.equals("TMDB", true) || effectivePlatform.equals("Watchlist", true) || effectivePlatform.equals("Watch on TV", true) || effectivePlatform.isBlank() -> "▶ Watch on TV"
            else -> "▶ Watch on $effectivePlatform"
        }

        androidx.compose.ui.window.Dialog(
            onDismissRequest = { selectedPick = null },
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
        ) {
            // Fixed height prevents Android Dialog window remeasure flash when expanding full description!
            Box(
                modifier = Modifier
                    .width(760.dp)
                    .height(500.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(Color(0xFF0A0E18))
                    .border(1.5.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(24.dp))
            ) {
                // Full-bleed HD Artwork Backdrop filling the entire modal
                if (resolvedPoster.isNotBlank()) {
                    AsyncImage(
                        model = resolvedPoster,
                        contentDescription = pick.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.matchParentSize()
                    )
                }
                // Horizontal + Vertical Cinematic Dark Scrim for effortless couch readability
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(
                            Brush.horizontalGradient(
                                colorStops = arrayOf(
                                    0.0f to Color(0xF5080B14),
                                    0.58f to Color(0xDD080B14),
                                    1.0f to Color(0x66080B14)
                                )
                            )
                        )
                )
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(
                            Brush.verticalGradient(
                                colorStops = arrayOf(
                                    0.0f to Color(0x44080B14),
                                    0.65f to Color(0xAA080B14),
                                    1.0f to Color(0xF2080B14)
                                )
                            )
                        )
                )

                // Foreground Content (fixed-height Column so toggling Full Description never flashes the backdrop!)
                val descText = resolvedOverview.ifBlank { "Loading full description..." }
                val isLongDesc = descText.length > 160
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(28.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                    // 1. Metadata & Rating Badges Row
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        HudChip(effectivePlatform.uppercase(), platformColor)
                        when {
                            isRentOrBuy -> HudChip("💲 $effectiveAccess", Color(0xFFFBBF24))
                            effectiveAccess == "INCLUDED" -> HudChip("✓ INCLUDED", Color(0xFF4ADE80))
                            effectiveAccess == "FREE" -> HudChip("✓ FREE", Color(0xFF38BDF8))
                        }
                        HudChip("★ $ratingOutOf10 / 10", Color(0xFFFACC15))
                        HudChip("${pick.matchPct}% MATCH", Color(0xFF4ADE80))
                        if (contentRating.isNotBlank()) {
                            HudChip(contentRating, ratingColor)
                        }
                    }

                    // 2. Title & Basic Info
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = pick.title,
                            color = TextBright,
                            fontSize = 28.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${pick.year}  •  ${pick.genre}  •  ${if (pick.mediaType.equals("MOVIE", true)) "Movie" else "TV Series"}",
                            color = Color(0xFFCBD5E1),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }

                    // 3. Availability (Included vs Rent/Buy) & Content Rating Strip
                    providerInfo?.let { prov ->
                        val availColor = if (isRentOrBuy) Color(0xFFFBBF24) else Color(0xFF4ADE80)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth(0.78f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(availColor.copy(alpha = 0.14f))
                                .border(1.dp, availColor.copy(alpha = 0.38f), RoundedCornerShape(10.dp))
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                if (isRentOrBuy) "RENT / BUY" else "INCLUDED",
                                color = availColor,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 1.sp
                            )
                            Text(prov.detailLine, color = TextBright, fontSize = 12.sp, lineHeight = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    if (ratingAdvisory.isNotBlank()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth(0.78f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(ratingColor.copy(alpha = 0.14f))
                                .border(1.dp, ratingColor.copy(alpha = 0.38f), RoundedCornerShape(10.dp))
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("RATING", color = ratingColor, fontSize = 9.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.sp)
                            Text(ratingAdvisory, color = TextBright, fontSize = 12.sp, lineHeight = 16.sp)
                        }
                    }

                    // 4. Why It Matched You Callout
                    if (pick.reason.isNotBlank()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth(0.78f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(theme.primaryGlow.copy(alpha = 0.16f))
                                .border(1.dp, theme.primaryGlow.copy(alpha = 0.38f), RoundedCornerShape(10.dp))
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text("WHY IT MATCHED YOU", color = theme.primaryGlow, fontSize = 9.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.sp)
                            Text(pick.reason, color = TextBright, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }

                    // 5. Scrollable / Expandable Full Description (D-pad Up/Down scrollable when expanded!)
                    val descScrollState = rememberScrollState()
                    var descFocused by remember { mutableStateOf(false) }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth(0.84f)
                            .weight(1f, fill = false)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (descFocused && expandDesc) Color.White.copy(alpha = 0.08f) else Color.Transparent)
                            .border(
                                width = if (descFocused && expandDesc) 1.5.dp else 0.dp,
                                color = if (descFocused && expandDesc) theme.secondaryGlow else Color.Transparent,
                                shape = RoundedCornerShape(10.dp)
                            )
                            .onFocusChanged { descFocused = it.isFocused }
                            .onPreviewKeyEvent { ev ->
                                if (expandDesc && ev.nativeKeyEvent.action == android.view.KeyEvent.ACTION_DOWN) {
                                    when (ev.nativeKeyEvent.keyCode) {
                                        android.view.KeyEvent.KEYCODE_DPAD_DOWN -> {
                                            if (descScrollState.value < descScrollState.maxValue) {
                                                scope.launch {
                                                    descScrollState.animateScrollTo((descScrollState.value + 110).coerceAtMost(descScrollState.maxValue))
                                                }
                                                true
                                            } else false
                                        }
                                        android.view.KeyEvent.KEYCODE_DPAD_UP -> {
                                            if (descScrollState.value > 0) {
                                                scope.launch {
                                                    descScrollState.animateScrollTo((descScrollState.value - 110).coerceAtLeast(0))
                                                }
                                                true
                                            } else false
                                        }
                                        else -> false
                                    }
                                } else false
                            }
                            .then(if (expandDesc) Modifier.focusable() else Modifier)
                            .verticalScroll(descScrollState)
                            .padding(horizontal = if (expandDesc) 8.dp else 0.dp, vertical = if (expandDesc) 6.dp else 0.dp)
                    ) {
                        if (expandDesc && descScrollState.maxValue > 0) {
                            Text(
                                text = if (descFocused) "▲▼ Press Up / Down to scroll description" else "▲ Focus here to scroll full description",
                                color = theme.secondaryGlow,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                        }
                        Text(
                            text = descText,
                            color = Color(0xFFE2E8F0),
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            maxLines = if (expandDesc) Int.MAX_VALUE else 3,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    }

                    // 6. Action Buttons Row (Watch + Trailer + Full Description + Play Next + Close)
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CyberPill(
                            label = watchLabel,
                            active = true,
                            accent = theme.primaryGlow,
                            onClick = {
                                // Don't prematurely add to Continue Watching on click — MediaCaptureService adds it once >= 10% is watched!
                                selectedPick = null
                                if (effectivePackage.isNotBlank()) {
                                    TvDataProviders.launchTitleOrSearch(context, prefs, pick.copy(actionPackage = effectivePackage, platform = effectivePlatform))
                                }
                            }
                        )
                        CyberPill(
                            label = "🎬 Trailer",
                            active = false,
                            accent = Color(0xFFFF0033),
                            onClick = {
                                val url = trailerUrl.ifBlank {
                                    "https://www.youtube.com/results?search_query=${android.net.Uri.encode("${pick.title} ${pick.year} official trailer")}"
                                }
                                val mainEmail = profiles.firstOrNull { it.isGoogleAccount }?.email ?: activeProfile.email
                                TvDataProviders.launchTrailer(context, url, pick.title, mainEmail)
                            }
                        )
                        if (isLongDesc) {
                            CyberPill(
                                label = if (expandDesc) "▲ Less" else "▼ Full Description",
                                active = expandDesc,
                                accent = theme.secondaryGlow,
                                onClick = { expandDesc = !expandDesc }
                            )
                        }
                        CyberPill(
                            label = if (isWatched) "✓ Watched" else "Mark Watched",
                            active = isWatched,
                            accent = Color(0xFF4ADE80),
                            onClick = {
                                if (isWatched) {
                                    prefs.unmarkTitleWatched(pick.title, activeProfile.email)
                                    isWatched = false
                                } else {
                                    prefs.markTitleWatched(pick.title, activeProfile.email)
                                    isWatched = true
                                    rawWatchNext = rawWatchNext.filterNot {
                                        TvDataProviders.normalizeWatchTitle(it.title) == TvDataProviders.normalizeWatchTitle(pick.title)
                                    }
                                    recomputeWithBlood(watchNext = rawWatchNext)
                                }
                            }
                        )
                        CyberPill(
                            label = "+ Play Next",
                            active = false,
                            accent = theme.secondaryGlow,
                            onClick = {
                                val newItem = WatchNextItem(
                                    id = "saved_${System.currentTimeMillis()}",
                                    title = pick.title,
                                    subtitle = "${pick.platform} • ${pick.genre}",
                                    appPackage = pick.actionPackage,
                                    intentUri = "",
                                    posterUri = resolvedPoster,
                                    progressPct = 10L,
                                    lastEngagedMs = System.currentTimeMillis()
                                )
                                prefs.addSavedWatchNext(newItem)
                                val updatedWn = TvDataProviders.deduplicateWatchNext(listOf(newItem) + rawWatchNext)
                                rawWatchNext = updatedWn
                                recomputeWithBlood(watchNext = updatedWn)
                                selectedPick = null
                            }
                        )
                        CyberPill(
                            label = "Close",
                            active = false,
                            accent = Color.White.copy(alpha = 0.3f),
                            onClick = { selectedPick = null }
                        )
                    }
                }
            }
        }
    }

    if (showSettings) {
        AlertDialog(
            onDismissRequest = { showSettings = false },
            containerColor = Color(0xFF10172A),
            title = { Text("Launcher • Location & Optional Keys", color = TextBright) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = cityDraft,
                        onValueChange = { cityDraft = it },
                        label = { Text("Weather City Override (optional, e.g. Atlanta, GA)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = tmdbKeyDraft,
                        onValueChange = { tmdbKeyDraft = it },
                        label = { Text("TMDB API Key (optional for Discover catalog)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = apiKeyDraft,
                        onValueChange = { apiKeyDraft = it },
                        label = { Text("Gemini API Key (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = theme.primaryGlow),
                    onClick = {
                        prefs.setCityOverride(cityDraft)
                        prefs.setTmdbApiKey(tmdbKeyDraft)
                        prefs.setGeminiApiKey(apiKeyDraft)
                        showSettings = false
                        scope.launch {
                            val freshWx = TvDataProviders.fetchWeather(context, prefs)
                            if (freshWx.condition.isNotBlank()) {
                                weather = freshWx
                                recomputeWithBlood(wx = freshWx)
                            }
                        }
                    }
                ) {
                    Text("Save", color = Color.Black, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showSettings = false }) {
                    Text("Cancel", color = TextMuted)
                }
            }
        )
    }
}

@Composable
private fun TopHudBar(
    activeTab: NavTab,
    onTabSelect: (NavTab) -> Unit,
    theme: LauncherTheme,
    profile: ProfileInfo,
    weather: WeatherInfo,
    clockText: String,
    dateText: String,
    engineBadge: String,
    onGlobalSearchClick: () -> Unit,
    onProfileClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 44.dp, vertical = 16.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Left: Stock Google TV-style Global Search icon + clean navigation tabs
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            var searchFocused by remember { mutableStateOf(false) }
            val searchScale by animateFloatAsState(if (searchFocused) 1.12f else 1f, label = "gsScale")
            Box(
                modifier = Modifier
                    .scale(searchScale)
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(if (searchFocused) Color.White.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.08f))
                    .border(
                        width = if (searchFocused) 2.dp else 1.dp,
                        color = if (searchFocused) Color.White else Color.White.copy(alpha = 0.18f),
                        shape = CircleShape
                    )
                    .onFocusChanged { searchFocused = it.isFocused }
                    .focusable()
                    .clickable { onGlobalSearchClick() },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "⌕",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextBright,
                    maxLines = 1,
                    softWrap = false
                )
            }
            Spacer(modifier = Modifier.width(4.dp))
            for (tab in NavTab.entries) {
                val isSelected = tab == activeTab
                StockTabItem(
                    label = tab.label,
                    selected = isSelected,
                    accent = theme.primaryGlow,
                    onClick = { onTabSelect(tab) }
                )
            }
        }

        // Right: Uncluttered Weather + Profile Avatar + Crisp Single-Line Clock
        Row(
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (weather.condition.isNotBlank()) {
                Text(
                    text = "${weather.tempF}°  ${weather.condition}",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = TextMuted,
                    maxLines = 1,
                    softWrap = false
                )
            }

            // Compact Account Avatar Circle (like stock Google TV)
            var avatarFocused by remember { mutableStateOf(false) }
            val avatarScale by animateFloatAsState(if (avatarFocused) 1.12f else 1f, label = "avScale")
            Box(
                modifier = Modifier
                    .scale(avatarScale)
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(theme.primaryGlow.copy(alpha = 0.25f))
                    .border(
                        width = if (avatarFocused) 2.dp else 1.dp,
                        color = if (avatarFocused) Color.White else theme.primaryGlow.copy(alpha = 0.7f),
                        shape = CircleShape
                    )
                    .onFocusChanged { avatarFocused = it.isFocused }
                    .focusable()
                    .clickable { onProfileClick() },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = profile.name.take(1).uppercase(),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextBright,
                    maxLines = 1,
                    softWrap = false
                )
            }

            // Clean, crisp, non-wrapping TV Clock
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = clockText.ifBlank { "--:--" },
                    fontSize = 21.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextBright,
                    maxLines = 1,
                    softWrap = false
                )
                Text(
                    text = dateText,
                    fontSize = 11.sp,
                    color = TextMuted,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

@Composable
private fun StockTabItem(
    label: String,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.06f else 1f, label = "tabScale")
    Column(
        modifier = Modifier
            .scale(scale)
            .clip(RoundedCornerShape(18.dp))
            .background(
                when {
                    focused -> Color.White.copy(alpha = 0.18f)
                    selected -> Color.White.copy(alpha = 0.08f)
                    else -> Color.Transparent
                }
            )
            .border(
                width = if (focused) 1.5.dp else 0.dp,
                color = if (focused) Color.White else Color.Transparent,
                shape = RoundedCornerShape(18.dp)
            )
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 7.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = label,
            fontSize = 14.sp,
            fontWeight = if (selected || focused) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected || focused) TextBright else TextMuted,
            maxLines = 1,
            softWrap = false
        )
        if (selected) {
            Spacer(modifier = Modifier.height(2.dp))
            Box(
                modifier = Modifier
                    .width(20.dp)
                    .height(2.dp)
                    .clip(RoundedCornerShape(1.dp))
                    .background(accent)
            )
        }
    }
}

@Composable
private fun HubTabContent(
    homeState: HomeUiState,
    becauseYouWatchedTitle: String,
    becauseYouWatchedPicks: List<MoviePick>,
    youtubeVideos: List<YouTubeVideoItem>,
    weather: WeatherInfo,
    usageHistory: List<String>,
    profile: ProfileInfo,
    profiles: List<ProfileInfo>,
    activeProfileIdx: Int,
    onSelectProfile: (Int) -> Unit,
    onAddOrSwitchTvAccount: () -> Unit,
    theme: LauncherTheme,
    telemetry: SystemTelemetry,
    calendarEvents: List<CalendarEvent>,
    scrollToTopSignal: Long,
    onHeroAction: () -> Unit,
    onOpenDiscover: () -> Unit,
    onRefreshGemini: () -> Unit,
    onLaunchPick: (MoviePick) -> Unit,
    onLaunchWatchNext: (WatchNextItem) -> Unit,
    onLaunchApp: (InstalledApp) -> Unit,
    onLaunchYouTubeVideo: (YouTubeVideoItem) -> Unit,
    onInsightClick: (InsightCard) -> Unit
) {
    val listState = rememberLazyListState()
    LaunchedEffect(scrollToTopSignal) {
        if (scrollToTopSignal > 0L) listState.animateScrollToItem(0)
    }
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 4.dp, bottom = 36.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        // 0. Quick Multi-User Profile Switcher Strip (Right Above the For You Hero Banner)
        item {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 44.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                items(profiles.indices.toList()) { idx ->
                    val p = profiles[idx]
                    val isSelected = idx == activeProfileIdx
                    val shortName = p.name.substringBefore(' ').ifBlank { p.name }
                    var focused by remember { mutableStateOf(false) }
                    val scale by animateFloatAsState(if (focused) 1.06f else 1f, label = "profScale")
                    Row(
                        modifier = Modifier
                            .scale(scale)
                            .clip(RoundedCornerShape(22.dp))
                            .background(
                                when {
                                    focused -> theme.primaryGlow.copy(alpha = 0.30f)
                                    isSelected -> theme.primaryGlow.copy(alpha = 0.16f)
                                    else -> GlassCard
                                }
                            )
                            .border(
                                width = if (focused) 2.dp else 1.dp,
                                color = if (focused) Color.White else if (isSelected) theme.primaryGlow else Color.White.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(22.dp)
                            )
                            .onFocusChanged { focused = it.isFocused }
                            .focusable()
                            .clickable { onSelectProfile(idx) }
                            .padding(start = 6.dp, end = 14.dp, top = 5.dp, bottom = 5.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(if (isSelected) theme.primaryGlow else Color.White.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = shortName.take(1).uppercase(),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = if (isSelected) Color.Black else TextBright
                            )
                        }
                        Text(
                            text = if (isSelected) "$shortName  ●" else shortName,
                            fontSize = 12.sp,
                            fontWeight = if (isSelected || focused) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSelected || focused) TextBright else TextMuted,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
                item {
                    CyberPill(
                        label = "+ Switch / Add Profile",
                        active = false,
                        accent = theme.secondaryGlow,
                        onClick = onAddOrSwitchTvAccount
                    )
                }
            }
        }

        // 1. Welcome Back Hero Banner — Fresh Shuffled 3 Rotating Picks + Explicit AI "Why"
        item {
            val heroSessionSeed = remember(profile.email) { System.currentTimeMillis() }
            val featuredPicks = remember(homeState.moviePicks, heroSessionSeed) {
                val withArt = homeState.moviePicks.filter { it.posterUrl.isNotBlank() }
                val pool = if (withArt.size >= 3) withArt else homeState.moviePicks
                pool.shuffled(java.util.Random(heroSessionSeed)).take(3)
            }
            var heroPickIdx by remember { mutableIntStateOf(0) }
            var heroFocused by remember { mutableStateOf(false) }

            // Auto-rotate on its own every 8s when the user isn't actively focused on the Hero Banner
            LaunchedEffect(featuredPicks.size, heroFocused) {
                if (featuredPicks.size > 1 && !heroFocused) {
                    while (true) {
                        delay(8_000L)
                        heroPickIdx = (heroPickIdx + 1) % featuredPicks.size
                    }
                }
            }
            val safeIdx = if (featuredPicks.isNotEmpty()) heroPickIdx % featuredPicks.size else 0
            val activePick = featuredPicks.getOrNull(safeIdx)
            val firstName = profile.name.substringBefore(' ').ifBlank { profile.name }
            val welcomeGreetings = listOf(
                "Welcome back, $firstName",
                "Glad you're back, $firstName",
                "Ready to watch, $firstName"
            )
            val welcomeLine = welcomeGreetings[safeIdx % welcomeGreetings.size]
            val aiBriefs = homeState.insights.filter { it.tag.contains("✦ AI") }
            val activeAiBrief = if (aiBriefs.isNotEmpty()) aiBriefs[safeIdx % aiBriefs.size] else null
            val heroScale by animateFloatAsState(if (heroFocused) 1.015f else 1f, label = "heroScale")

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 44.dp)
                    .scale(heroScale)
                    .height(212.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(
                        Brush.horizontalGradient(
                            listOf(
                                Color(0xFF171C29),
                                Color(0xFF121724),
                                theme.primaryGlow.copy(alpha = 0.14f)
                            )
                        )
                    )
                    .border(
                        width = if (heroFocused) 2.5.dp else 1.dp,
                        color = if (heroFocused) Color.White else Color.White.copy(alpha = 0.12f),
                        shape = RoundedCornerShape(20.dp)
                    )
                    .onFocusChanged { heroFocused = it.isFocused }
                    .onPreviewKeyEvent { ev ->
                        if (ev.nativeKeyEvent.action == android.view.KeyEvent.ACTION_DOWN && featuredPicks.size > 1) {
                            when (ev.nativeKeyEvent.keyCode) {
                                android.view.KeyEvent.KEYCODE_DPAD_RIGHT -> {
                                    heroPickIdx = (safeIdx + 1) % featuredPicks.size
                                    true
                                }
                                android.view.KeyEvent.KEYCODE_DPAD_LEFT -> {
                                    heroPickIdx = (safeIdx - 1 + featuredPicks.size) % featuredPicks.size
                                    true
                                }
                                else -> false
                            }
                        } else {
                            false
                        }
                    }
                    .focusable()
                    .clickable {
                        if (activePick != null) onLaunchPick(activePick) else onHeroAction()
                    }
            ) {
                val heroPoster = activePick?.posterUrl?.ifBlank { homeState.hero.posterUri }
                    ?: homeState.hero.posterUri
                if (heroPoster.isNotBlank()) {
                    AsyncImage(
                        model = heroPoster,
                        contentDescription = activePick?.title ?: homeState.hero.title,
                        contentScale = ContentScale.Crop,
                        alpha = 0.44f,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.horizontalGradient(
                                    colors = listOf(
                                        Color(0xF20B0E17),
                                        Color(0xC80B0E17),
                                        Color(0x400B0E17)
                                    )
                                )
                            )
                    )
                }

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 28.dp, vertical = 20.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    // Top Row: Always-on Welcome Back Greeting + Telemetry
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val heroBadgeText = if (homeState.hero.badge.equals("CONTINUE WATCHING", ignoreCase = true) || homeState.hero.badge.isBlank()) {
                            "✦ TOP PICK"
                        } else {
                            homeState.hero.badge
                        }
                        Text(
                            text = "$welcomeLine  •  $heroBadgeText",
                            color = theme.primaryGlow,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.9.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val rightMeta = if (calendarEvents.isNotEmpty()) {
                            "Next: ${calendarEvents[0].title} (${calendarEvents[0].timeLabel})"
                        } else {
                            String.format(Locale.US, "RAM %d/%d MB  •  %.1f GB free", telemetry.ramUsedMb, telemetry.ramTotalMb, telemetry.storageFreeGb)
                        }
                        Text(
                            text = rightMeta,
                            color = TextMuted,
                            fontSize = 12.sp,
                            maxLines = 1,
                            softWrap = false
                        )
                    }

                    // Middle: Featured Instant-Watch Pick Headline & Match Details
                    Column {
                        Text(
                            text = activePick?.title ?: homeState.hero.title,
                            color = TextBright,
                            fontSize = 31.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        val subtitleLine = if (activePick != null) {
                            "${activePick.platform}  •  ${activePick.matchPct}% Match  •  ${activePick.year} ${activePick.genre}"
                        } else {
                            homeState.hero.description
                        }
                        Text(
                            text = subtitleLine,
                            color = Color(0xFFCBD5E1),
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val whyLine = when {
                            activePick != null && activePick.reason.isNotBlank() -> activePick.reason
                            activeAiBrief != null -> "${activeAiBrief.title}: ${activeAiBrief.body}"
                            else -> ""
                        }
                        if (whyLine.isNotBlank()) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color(0xFFC084FC).copy(alpha = 0.14f))
                                    .border(1.dp, Color(0xFFC084FC).copy(alpha = 0.35f), RoundedCornerShape(10.dp))
                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text("✦ WHY", color = Color(0xFFC084FC), fontSize = 10.sp, fontWeight = FontWeight.ExtraBold)
                                Text(
                                    text = whyLine.removePrefix("✦ AI • ").trim(),
                                    color = TextBright,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    // Bottom: Clean Watch Hint + 3-Dot Carousel Indicator
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(20.dp))
                                    .background(if (heroFocused) theme.primaryGlow else theme.primaryGlow.copy(alpha = 0.24f))
                                    .border(1.dp, theme.primaryGlow, RoundedCornerShape(20.dp))
                                    .padding(horizontal = 16.dp, vertical = 7.dp)
                            ) {
                                Text(
                                    text = if (activePick != null) "▶  Watch Now" else "▶  ${homeState.hero.actionLabel}",
                                    color = if (heroFocused) Color.Black else TextBright,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            if (featuredPicks.size > 1) {
                                Text(
                                    text = if (heroFocused) "◄  Press Left / Right to switch picks  ►" else "Pick ${safeIdx + 1} of ${featuredPicks.size}",
                                    color = if (heroFocused) TextBright else TextMuted,
                                    fontSize = 12.sp,
                                    fontWeight = if (heroFocused) FontWeight.SemiBold else FontWeight.Normal
                                )
                            }
                        }

                        if (featuredPicks.size > 1) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                for (i in featuredPicks.indices) {
                                    Box(
                                        modifier = Modifier
                                            .width(if (i == safeIdx) 22.dp else 7.dp)
                                            .height(6.dp)
                                            .clip(RoundedCornerShape(3.dp))
                                            .background(
                                                if (i == safeIdx) theme.primaryGlow else Color.White.copy(alpha = 0.30f)
                                            )
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 2. Favorite Apps Row (Stock Android TV layout right under Hero)
        item {
            Box(modifier = Modifier.padding(horizontal = 44.dp)) {
                val (autoModeLabel, _) = remember { TvDataProviders.resolveAutoWatchMode() }
                SectionTitle(
                    title = "Your Apps",
                    subtitle = "Smart-ordered for $autoModeLabel • customize in Apps",
                    accent = theme.primaryGlow
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            LazyRow(
                contentPadding = PaddingValues(horizontal = 44.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                items(homeState.pinnedApps, key = { it.packageName }) { app ->
                    AppTile(
                        app = app,
                        theme = theme,
                        pinMode = false,
                        modifier = Modifier.width(164.dp),
                        onClick = { onLaunchApp(app) }
                    )
                }
            }
        }

        // 3. Continue Watching (Based on what you were previously watching)
        item {
            Box(modifier = Modifier.padding(horizontal = 44.dp)) {
                SectionTitle(
                    title = "Continue Watching",
                    subtitle = if (homeState.playNext.isEmpty()) {
                        "Shows, movies & streaming apps you recently watched appear here"
                    } else {
                        "Based on what you were previously watching (${homeState.playNext.size} ready to resume)"
                    },
                    accent = theme.secondaryGlow
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            if (homeState.playNext.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 44.dp, vertical = 6.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(GlassCard.copy(alpha = 0.7f))
                        .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(16.dp))
                        .padding(18.dp)
                ) {
                    Text(
                        text = "Play a video in YouTube / YouTube Music or launch any movie or show below — its exact title, left-off timestamp, and thumbnail will appear here automatically.",
                        color = TextMuted,
                        fontSize = 13.sp
                    )
                }
            } else {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 44.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    items(homeState.playNext, key = { it.id }) { item ->
                        val appIcon = homeState.apps.firstOrNull { it.packageName == item.appPackage }
                        WatchNextCard(
                            item = item,
                            appBanner = appIcon?.banner ?: appIcon?.icon,
                            theme = theme,
                            onClick = { onLaunchWatchNext(item) }
                        )
                    }
                }
            }
        }

        // 3b. Zero-Click AI "Because You Watched..." Row
        if (becauseYouWatchedTitle.isNotBlank() && becauseYouWatchedPicks.isNotEmpty()) {
            item {
                Box(modifier = Modifier.padding(horizontal = 44.dp)) {
                    SectionTitle(
                        title = "✦ Because You Watched \"$becauseYouWatchedTitle\"",
                        subtitle = "Auto-curated follow-up picks across your streaming apps",
                        accent = Color(0xFFC084FC)
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 44.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    items(becauseYouWatchedPicks) { pick ->
                        MoviePickCard(pick = pick, theme = theme, onClick = { onLaunchPick(pick) })
                    }
                }
            }
        }

        // 4. Play Next • Expanded Cross-Platform Recommendations (12+ picks with HD thumbnails)
        item {
            Box(modifier = Modifier.padding(horizontal = 44.dp)) {
                val (autoModeLabel, _) = remember { TvDataProviders.resolveAutoWatchMode() }
                SectionTitle(
                    title = "Play Next  •  Recommended For You",
                    subtitle = homeState.geminiError ?: "$autoModeLabel • ${homeState.moviePicks.size} picks matched to your apps & habits",
                    accent = theme.primaryGlow
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            LazyRow(
                contentPadding = PaddingValues(horizontal = 44.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                items(homeState.moviePicks) { pick ->
                    MoviePickCard(pick = pick, theme = theme, onClick = { onLaunchPick(pick) })
                }
            }
        }

        // 4b. Personal YouTube Feed (when YouTube OAuth is connected)
        if (youtubeVideos.isNotEmpty()) {
            item {
                Box(modifier = Modifier.padding(horizontal = 44.dp)) {
                    SectionTitle(
                        title = "From Your YouTube",
                        subtitle = "${youtubeVideos.size} personal videos via YouTube Data API v3 OAuth",
                        accent = Color(0xFFFF0033)
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 44.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    items(youtubeVideos, key = { it.videoId }) { vid ->
                        MoviePickCard(
                            pick = MoviePick(
                                title = vid.title,
                                year = "YouTube",
                                genre = vid.channelTitle,
                                mediaType = "VIDEO",
                                platform = "YouTube",
                                matchPct = 99L,
                                reason = "From your YouTube account",
                                posterUrl = vid.thumbnailUrl
                            ),
                            theme = theme,
                            onClick = { onLaunchYouTubeVideo(vid) }
                        )
                    }
                }
            }
        }

        // 5. Gemini Personal Brief & Account Insights
        item {
            Box(modifier = Modifier.padding(horizontal = 44.dp)) {
                SectionTitle(
                    title = "Personal Brief & Account Intelligence",
                    subtitle = "Weather, synced Google Calendar & watch habits",
                    accent = theme.secondaryGlow
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            val localOnlyInsights = remember(homeState.insights) {
                homeState.insights.filterNot { it.tag.contains("✦ AI") }
            }
            LazyRow(
                contentPadding = PaddingValues(horizontal = 44.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                items(localOnlyInsights) { card ->
                    RichInsightWidget(
                        card = card,
                        weather = weather,
                        usageHistory = usageHistory,
                        telemetry = telemetry,
                        calendarEvents = calendarEvents,
                        profile = profile,
                        theme = theme,
                        onClick = { onInsightClick(card) }
                    )
                }
            }
        }
    }
}

@Composable
private fun DiscoverTabContent(
    homeState: HomeUiState,
    allApps: List<InstalledApp>,
    theme: LauncherTheme,
    scrollToTopSignal: Long,
    promptDraft: String,
    selectedMood: String,
    selectedPlatform: String,
    liveSearchResults: List<MoviePick>,
    isSearching: Boolean,
    onPromptChange: (String) -> Unit,
    onMoodSelect: (String) -> Unit,
    onRefreshDiscover: () -> Unit,
    onPlatformSelect: (String) -> Unit,
    onRunSearch: (String) -> Unit,
    onClearSearch: () -> Unit,
    onLaunchPick: (MoviePick) -> Unit,
    onLaunchApp: (InstalledApp) -> Unit
) {
    // Dynamic watch-based mood pills + expandable "+ More" hardcoded genre catalog
    var showMoreGenres by remember { mutableStateOf(false) }
    val hardcodedExtraGenres = listOf("Sci-Fi", "Thriller", "Anime", "Action", "Comedy", "Drama", "Horror", "Documentary", "Mystery", "Fantasy", "Crime", "Family", "Adventure")
    val personalMoods = remember(homeState.moviePicks) {
        val fromWatched = homeState.moviePicks
            .map { it.genre.substringBefore(" /").substringBefore(",").trim() }
            .filter { it.length in 3..15 && !it.equals("Movie", true) && !it.equals("Series", true) && !it.equals("TV Series", true) }
            .groupingBy { it }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
            .map { it.key }
            .take(5)
        val defaults = listOf("Sci-Fi", "Thriller", "Action", "Comedy", "Drama")
        (listOf("All") + (fromWatched + defaults).distinct().take(5))
    }
    val visibleMoods = if (showMoreGenres) {
        (personalMoods + hardcodedExtraGenres).distinct()
    } else {
        personalMoods
    }

    val q = promptDraft.trim()
    val matchingApps = remember(q, allApps) {
        if (q.isBlank()) emptyList()
        else allApps.filter { it.label.contains(q, ignoreCase = true) || it.packageName.contains(q, ignoreCase = true) }
    }

    val sourceCatalog = remember(liveSearchResults, homeState.moviePicks, q, selectedMood) {
        if (q.isNotBlank() && liveSearchResults.isNotEmpty()) {
            liveSearchResults
        } else if (liveSearchResults.isNotEmpty()) {
            val aiFromHome = if (selectedMood == "All") {
                homeState.moviePicks.filter { it.reason.startsWith("✦ AI") }
            } else {
                emptyList()
            }
            (liveSearchResults + aiFromHome).distinctBy { "${it.mediaType}:${it.title.lowercase(Locale.US)}" }
        } else {
            homeState.moviePicks
        }
    }
    val availablePlatforms = remember(sourceCatalog) {
        listOf("All") + sourceCatalog.map { it.platform }.distinct()
    }
    val filteredCatalog = remember(sourceCatalog, selectedMood, selectedPlatform, q) {
        sourceCatalog.filter { p ->
            val moodOk = liveSearchResults.isNotEmpty() || selectedMood == "All" ||
                p.genre.contains(selectedMood, ignoreCase = true) ||
                p.reason.contains(selectedMood, ignoreCase = true) ||
                (selectedMood == "Thriller" && p.genre.contains("Mystery", ignoreCase = true))
            val platOk = selectedPlatform == "All" || p.platform.equals(selectedPlatform, ignoreCase = true)
            val textOk = q.isBlank() || liveSearchResults.isNotEmpty() ||
                p.title.contains(q, ignoreCase = true) ||
                p.genre.contains(q, ignoreCase = true) ||
                p.platform.contains(q, ignoreCase = true)
            moodOk && platOk && textOk
        }
    }

    val aiTagged = filteredCatalog.filter { it.reason.startsWith("✦ AI") }
    val aiMovies = remember(aiTagged) { aiTagged.filter { it.mediaType.equals("MOVIE", ignoreCase = true) }.shuffled() }
    val aiShows = remember(aiTagged) { aiTagged.filter { !it.mediaType.equals("MOVIE", ignoreCase = true) }.shuffled() }
    val aiTitles = remember(aiTagged) { aiTagged.map { it.title.lowercase(Locale.US) }.toSet() }
    val movies = filteredCatalog.filter { it.mediaType.equals("MOVIE", ignoreCase = true) && !aiTitles.contains(it.title.lowercase(Locale.US)) }
    val shows = filteredCatalog.filter { !it.mediaType.equals("MOVIE", ignoreCase = true) && !aiTitles.contains(it.title.lowercase(Locale.US)) }
    var showSearchDialog by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    LaunchedEffect(scrollToTopSignal) {
        if (scrollToTopSignal > 0L) {
            showSearchDialog = false
            listState.animateScrollToItem(0)
        }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 8.dp, bottom = 36.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        // Sleek Stock-Future Filter Chips FIRST (so DPAD_DOWN never pops up the keyboard!)
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 44.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(GlassCard)
                    .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(20.dp))
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Row 1: Dynamic Personal Mood Chips + "+ More" Hardcoded Genres (lands here first on DPAD_DOWN)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(visibleMoods) { mood ->
                        CyberPill(
                            label = mood,
                            active = selectedMood == mood,
                            accent = theme.primaryGlow,
                            onClick = { onMoodSelect(mood) }
                        )
                    }
                    item {
                        CyberPill(
                            label = if (showMoreGenres) "− Less" else "+ More Genres",
                            active = showMoreGenres,
                            accent = Color(0xFFC084FC),
                            onClick = { showMoreGenres = !showMoreGenres }
                        )
                    }
                }

                // Row 2: Installed Platform Filter Chips
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(availablePlatforms) { plat ->
                        CyberPill(
                            label = if (plat == "All") "All Platforms" else plat,
                            active = selectedPlatform == plat,
                            accent = theme.secondaryGlow,
                            onClick = { onPlatformSelect(plat) }
                        )
                    }
                }

                // Row 3: Clickable Search Button (keyboard ONLY opens when you explicitly click Search!)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CyberPill(
                        label = when {
                            isSearching -> "⌕  Loading fresh picks..."
                            q.isNotBlank() -> "⌕  Search: \"$q\" (click to edit)"
                            else -> "⌕  Search movies, TV shows, or your apps..."
                        },
                        active = q.isNotBlank(),
                        accent = theme.primaryGlow,
                        onClick = { showSearchDialog = true }
                    )
                    CyberPill(
                        label = if (isSearching) "↻  Refreshing..." else "↻  Refresh Picks",
                        active = false,
                        accent = theme.secondaryGlow,
                        onClick = onRefreshDiscover
                    )
                    if (promptDraft.isNotBlank() || selectedMood != "All" || selectedPlatform != "All") {
                        CyberPill(
                            label = "✕  Reset",
                            active = false,
                            accent = Color.White.copy(alpha = 0.3f),
                            onClick = onClearSearch
                        )
                    }
                }
            }
        }

        // Matching Installed Apps (when searching)
        if (matchingApps.isNotEmpty()) {
            item {
                Box(modifier = Modifier.padding(horizontal = 44.dp)) {
                    SectionTitle(
                        title = "Matching Apps (${matchingApps.size})",
                        subtitle = "Installed on your TV",
                        accent = theme.secondaryGlow
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 44.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    items(matchingApps, key = { it.packageName }) { app ->
                        AppTile(
                            app = app,
                            theme = theme,
                            pinMode = false,
                            modifier = Modifier.width(156.dp),
                            onClick = { onLaunchApp(app) }
                        )
                    }
                }
            }
        }

        // 1. AI Recommended Movies (shown when Gemini is active; cleanly skipped for non-Gemini users)
        if (aiMovies.isNotEmpty()) {
            item {
                Box(modifier = Modifier.padding(horizontal = 44.dp)) {
                    SectionTitle(
                        title = "✦ AI Recommended Movies",
                        subtitle = "${aiMovies.size} Gemini AI movies tailored to your watch habits & $selectedMood mood",
                        accent = Color(0xFFC084FC)
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 44.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    items(aiMovies) { pick ->
                        MoviePickCard(pick = pick, theme = theme, onClick = { onLaunchPick(pick) })
                    }
                }
            }
        }

        // 2. AI Recommended TV Shows (shown when Gemini is active)
        if (aiShows.isNotEmpty()) {
            item {
                Box(modifier = Modifier.padding(horizontal = 44.dp)) {
                    SectionTitle(
                        title = "✦ AI Recommended TV Shows",
                        subtitle = "${aiShows.size} Gemini AI series & anime tailored to your watch habits & $selectedMood mood",
                        accent = Color(0xFFC084FC)
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 44.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    items(aiShows) { pick ->
                        MoviePickCard(pick = pick, theme = theme, onClick = { onLaunchPick(pick) })
                    }
                }
            }
        }

        // 3. Movies For You (Catalog / Non-AI — works seamlessly even without Gemini!)
        if (movies.isNotEmpty()) {
            item {
                Box(modifier = Modifier.padding(horizontal = 44.dp)) {
                    SectionTitle(
                        title = if (q.isNotBlank() && liveSearchResults.isNotEmpty()) "Movies matching \"$q\"" else "Movies For You",
                        subtitle = "${movies.size} movies • $selectedMood • $selectedPlatform",
                        accent = theme.primaryGlow
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 44.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    items(movies) { pick ->
                        MoviePickCard(pick = pick, theme = theme, onClick = { onLaunchPick(pick) })
                    }
                }
            }
        }

        // TV Shows & Series Rail
        if (shows.isNotEmpty()) {
            item {
                Box(modifier = Modifier.padding(horizontal = 44.dp)) {
                    SectionTitle(
                        title = if (q.isNotBlank() && liveSearchResults.isNotEmpty()) "TV Shows matching \"$q\"" else "TV Shows & Series For You",
                        subtitle = "${shows.size} shows & anime • $selectedMood • $selectedPlatform",
                        accent = theme.secondaryGlow
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 44.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    items(shows) { pick ->
                        MoviePickCard(pick = pick, theme = theme, onClick = { onLaunchPick(pick) })
                    }
                }
            }
        }

        if (aiMovies.isEmpty() && aiShows.isEmpty() && movies.isEmpty() && shows.isEmpty() && matchingApps.isEmpty() && !isSearching) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(GlassCard)
                        .border(1.dp, Color.White.copy(alpha = 0.1f), RoundedCornerShape(16.dp))
                        .padding(24.dp)
                ) {
                    Text(
                        text = "No matches for \"$selectedMood\" on \"$selectedPlatform\". Click Reset or Search to query live movies & TV shows.",
                        color = TextMuted,
                        fontSize = 14.sp
                    )
                }
            }
        }
    }

    if (showSearchDialog) {
        AlertDialog(
            onDismissRequest = { showSearchDialog = false },
            containerColor = Color(0xFF121622),
            title = { Text("Search Movies, Shows & Apps", color = TextBright) },
            text = {
                OutlinedTextField(
                    value = promptDraft,
                    onValueChange = onPromptChange,
                    placeholder = { Text("Type a title, genre, or app name...") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = theme.primaryGlow),
                    onClick = {
                        showSearchDialog = false
                        onRunSearch(promptDraft)
                    }
                ) {
                    Text("Search", color = Color.Black, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showSearchDialog = false }) {
                    Text("Cancel", color = TextMuted)
                }
            }
        )
    }
}

@Composable
private fun AppsTabContent(
    homeState: HomeUiState,
    theme: LauncherTheme,
    scrollToTopSignal: Long,
    selectedCategory: String,
    pinMode: Boolean,
    onCategoryChange: (String) -> Unit,
    onTogglePinMode: () -> Unit,
    onAppClick: (InstalledApp) -> Unit
) {
    val cats = listOf("ALL", "STREAMING", "MUSIC", "SYSTEM")
    val listState = rememberLazyListState()
    LaunchedEffect(scrollToTopSignal) {
        if (scrollToTopSignal > 0L) listState.animateScrollToItem(0)
    }
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 36.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    for (c in cats) {
                        CyberPill(
                            label = c,
                            active = selectedCategory == c,
                            accent = theme.primaryGlow,
                            onClick = { onCategoryChange(c) }
                        )
                    }
                }
                CyberPill(
                    label = if (pinMode) "★ Pin Mode: ON (Click app to pin)" else "☆ Pin Favorites",
                    active = pinMode,
                    accent = theme.secondaryGlow,
                    onClick = onTogglePinMode
                )
            }
        }

        val rows = homeState.apps.chunked(5)
        items(rows) { rowApps ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                for (app in rowApps) {
                    AppTile(
                        app = app,
                        theme = theme,
                        pinMode = pinMode,
                        modifier = Modifier.weight(1f),
                        onClick = { onAppClick(app) }
                    )
                }
                repeat(5 - rowApps.size) { Spacer(modifier = Modifier.weight(1f)) }
            }
        }
    }
}

private data class DataSourceDetail(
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
private fun SystemTabContent(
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
            summary = "Google Gemini API (v1/interactions • gemini-3.5-flash-lite) via Phone QR setup",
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
        // 1. CLICKABLE CONTROLS FIRST: Visual Theme Picker
        item {
            SectionTitle(
                title = "Futuristic Visual Theme",
                subtitle = "Changes ambient glow and focus accents live",
                accent = theme.primaryGlow
            )
            Spacer(modifier = Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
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

        // 2. CLICKABLE CONTROLS: Phone Setup, OAuth & System Actions
        item {
            SectionTitle(
                title = "Connections & Setup",
                subtitle = "Configure keys from your phone via QR code or manage TV accounts",
                accent = theme.secondaryGlow
            )
            Spacer(modifier = Modifier.height(10.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (!oauthStatusMsg.isNullOrBlank()) {
                    Text(oauthStatusMsg, color = theme.secondaryGlow, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                }
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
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
                    CyberPill("Android Settings", false, Color.White.copy(alpha = 0.25f), onOpenAndroidSettings)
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

/**
 * Standardized CallixTV glass modal shell used across Personal Brief, Profile, Phone Setup,
 * and Data Sources so every pop-up shares the same futuristic 10-foot TV visual language.
 */
@Composable
private fun CallixModal(
    badge: String,
    title: String,
    accent: Color,
    onDismiss: () -> Unit,
    actions: @Composable () -> Unit,
    content: @Composable () -> Unit
) {
    androidx.compose.ui.window.Dialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .width(740.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color(0xFF101626),
                            Color(0xFF0A0E18)
                        )
                    )
                )
                .border(1.5.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(24.dp))
        ) {
            // Subtle top-right ambient accent glow matching the card's color
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.horizontalGradient(
                            listOf(Color.Transparent, accent.copy(alpha = 0.08f))
                        )
                    )
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(26.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(accent)
                        )
                        Text(
                            text = badge,
                            color = accent,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 1.4.sp
                        )
                    }
                    Text(
                        text = title,
                        color = TextBright,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 430.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    content()
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    actions()
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(title: String, subtitle: String, accent: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(
            modifier = Modifier
                .width(4.dp)
                .height(24.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(accent)
        )
        Column {
            Text(title, fontSize = 19.sp, fontWeight = FontWeight.Bold, color = TextBright)
            if (subtitle.isNotBlank()) {
                Text(subtitle, fontSize = 12.sp, color = TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun HudChip(text: String, accent: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .background(GlassCard)
            .border(1.dp, accent.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
            .padding(horizontal = 11.dp, vertical = 5.dp)
    ) {
        Text(
            text = text,
            fontSize = 11.sp,
            color = TextBright,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun CyberPill(
    label: String,
    active: Boolean,
    accent: Color,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.07f else 1f, label = "pillScale")
    Box(
        modifier = Modifier
            .scale(scale)
            .clip(RoundedCornerShape(20.dp))
            .background(
                when {
                    focused -> accent.copy(alpha = 0.35f)
                    active -> accent.copy(alpha = 0.22f)
                    else -> GlassCard
                }
            )
            .border(
                width = if (focused) 2.dp else 1.dp,
                color = if (focused) Color.White else if (active) accent else Color.White.copy(alpha = 0.18f),
                shape = RoundedCornerShape(20.dp)
            )
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            .clickable { onClick() }
            .padding(horizontal = 15.dp, vertical = 8.dp)
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            fontWeight = if (active || focused) FontWeight.Bold else FontWeight.Medium,
            color = TextBright
        )
    }
}

@Composable
private fun MoviePickCard(
    pick: MoviePick,
    theme: LauncherTheme,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.06f else 1f, label = "pickScale")
    val platformColor = platformAccentColor(pick.platform, theme.secondaryGlow)

    Box(
        modifier = modifier
            .scale(scale)
            .width(276.dp)
            .height(164.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(if (focused) GlassCardFocused else GlassCard)
            .border(
                width = if (focused) 2.5.dp else 1.dp,
                color = if (focused) Color.White else Color.White.copy(alpha = 0.14f),
                shape = RoundedCornerShape(16.dp)
            )
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            .clickable { onClick() }
    ) {
        // Real HD movie/show thumbnail backdrop
        if (pick.posterUrl.isNotBlank()) {
            AsyncImage(
                model = pick.posterUrl,
                contentDescription = pick.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
        // Stock-inspired dark cinematic gradient scrim for crisp couch readability
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.Black.copy(alpha = 0.35f),
                            Color.Black.copy(alpha = 0.55f),
                            Color(0xEE0B0E17)
                        )
                    )
                )
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            val cardRentOrBuy = pick.accessType.contains("RENT", ignoreCase = true) || pick.accessType.contains("BUY", ignoreCase = true)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(platformColor.copy(alpha = 0.85f))
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = pick.platform.uppercase(),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White,
                            letterSpacing = 0.7.sp,
                            maxLines = 1
                        )
                    }
                    if (cardRentOrBuy) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color(0xFFD97706).copy(alpha = 0.92f))
                                .padding(horizontal = 6.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = "💲 RENT/BUY",
                                fontSize = 9.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White,
                                maxLines = 1
                            )
                        }
                    }
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color.Black.copy(alpha = 0.65f))
                        .padding(horizontal = 7.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = "${pick.matchPct}% MATCH",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF4ADE80)
                    )
                }
            }
            Column {
                Text(
                    text = pick.title,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextBright,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${pick.year} • ${pick.genre}",
                    fontSize = 11.sp,
                    color = theme.secondaryGlow,
                    maxLines = 1
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = pick.reason,
                    fontSize = 11.sp,
                    color = Color(0xFFCBD5E1),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

private fun platformAccentColor(platform: String, fallback: Color): Color {
    val p = platform.lowercase(Locale.US)
    return when {
        p.contains("netflix") -> Color(0xFFE50914)
        p.contains("disney") -> Color(0xFF1D4ED8)
        p.contains("hulu") -> Color(0xFF1CE783)
        p.contains("max") -> Color(0xFF6366F1)
        p.contains("crunchy") -> Color(0xFFF97316)
        p.contains("prime") -> Color(0xFF00A8E1)
        p.contains("youtube") -> Color(0xFFFF0033)
        p.contains("peacock") -> Color(0xFFFACC15)
        else -> fallback
    }
}

@Composable
private fun RichInsightWidget(
    card: InsightCard,
    weather: WeatherInfo,
    usageHistory: List<String>,
    telemetry: SystemTelemetry,
    calendarEvents: List<CalendarEvent>,
    profile: ProfileInfo,
    theme: LauncherTheme,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.06f else 1f, label = "widgetScale")
    val tag = card.tag.uppercase(Locale.US)
    val accent = when {
        tag.contains("WEATHER") -> Color(0xFFFFB86C)
        tag.contains("HABIT") -> theme.primaryGlow
        tag.contains("HEALTH") -> Color(0xFF4ADE80)
        tag.contains("CALENDAR") -> Color(0xFF38BDF8)
        else -> theme.secondaryGlow
    }

    Column(
        modifier = Modifier
            .scale(scale)
            .width(310.dp)
            .height(156.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(
                Brush.linearGradient(
                    listOf(
                        accent.copy(alpha = if (focused) 0.22f else 0.11f),
                        if (focused) GlassCardFocused else GlassCard
                    )
                )
            )
            .border(
                width = if (focused) 2.5.dp else 1.dp,
                color = if (focused) Color.White else accent.copy(alpha = 0.35f),
                shape = RoundedCornerShape(18.dp)
            )
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            .clickable { onClick() }
            .padding(16.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = card.tag,
                fontSize = 10.sp,
                fontWeight = FontWeight.ExtraBold,
                color = accent,
                letterSpacing = 1.3.sp
            )
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(accent)
            )
        }

        when {
            tag.contains("WEATHER") && weather.condition.isNotBlank() -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "${weather.tempF}°",
                            fontSize = 36.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = TextBright
                        )
                        Column(modifier = Modifier.padding(bottom = 4.dp)) {
                            Text(weather.condition, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = TextBright, maxLines = 1)
                            Text(weather.city, fontSize = 11.sp, color = TextMuted, maxLines = 1)
                        }
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("L ${weather.lowF}°", fontSize = 11.sp, color = TextMuted)
                        Text("Cozy Backdrop Active", fontSize = 10.sp, color = accent)
                        Text("H ${weather.highF}°", fontSize = 11.sp, color = TextMuted)
                    }
                    val span = (weather.highF - weather.lowF).coerceAtLeast(1)
                    val pos = ((weather.tempF - weather.lowF).toFloat() / span.toFloat()).coerceIn(0.15f, 0.95f)
                    LinearProgressIndicator(
                        progress = { pos },
                        modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)),
                        color = accent,
                        trackColor = Color.White.copy(alpha = 0.14f)
                    )
                }
            }

            tag.contains("HABIT") && usageHistory.isNotEmpty() -> {
                val parsed = usageHistory.take(3).map { line ->
                    val name = line.substringBefore(" (")
                    val mins = Regex("\\((\\d+)m").find(line)?.groupValues?.get(1)?.toLongOrNull() ?: 1L
                    name to mins
                }
                val maxMins = (parsed.maxOfOrNull { it.second } ?: 1L).coerceAtLeast(1L)
                Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    for ((appName, mins) in parsed) {
                        val frac = (mins.toFloat() / maxMins.toFloat()).coerceIn(0.12f, 1f)
                        val timeLbl = if (mins >= 60L) "${mins / 60}h ${mins % 60}m" else "${mins}m"
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(appName, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = TextBright, maxLines = 1)
                                Text(timeLbl, fontSize = 11.sp, color = accent, fontWeight = FontWeight.Bold)
                            }
                            LinearProgressIndicator(
                                progress = { frac },
                                modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)),
                                color = accent,
                                trackColor = Color.White.copy(alpha = 0.12f)
                            )
                        }
                    }
                }
            }

            tag.contains("HEALTH") -> {
                val ramFrac = if (telemetry.ramTotalMb > 0) (telemetry.ramUsedMb.toFloat() / telemetry.ramTotalMb.toFloat()).coerceIn(0f, 1f) else 0.5f
                val stUsed = (telemetry.storageTotalGb - telemetry.storageFreeGb).coerceAtLeast(0f)
                val stFrac = if (telemetry.storageTotalGb > 0f) (stUsed / telemetry.storageTotalGb).coerceIn(0f, 1f) else 0.4f
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("OPTIMAL • AD-FREE OS", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = accent)
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("RAM", fontSize = 11.sp, color = TextMuted)
                            Text("${telemetry.ramUsedMb} / ${telemetry.ramTotalMb} MB", fontSize = 11.sp, color = TextBright)
                        }
                        LinearProgressIndicator(
                            progress = { ramFrac },
                            modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)),
                            color = Color(0xFF38BDF8),
                            trackColor = Color.White.copy(alpha = 0.12f)
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("STORAGE", fontSize = 11.sp, color = TextMuted)
                            Text(String.format(Locale.US, "%.1f GB free", telemetry.storageFreeGb), fontSize = 11.sp, color = accent)
                        }
                        LinearProgressIndicator(
                            progress = { stFrac },
                            modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)),
                            color = accent,
                            trackColor = Color.White.copy(alpha = 0.12f)
                        )
                    }
                }
            }

            tag.contains("ACCOUNT") -> {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(accent.copy(alpha = 0.25f))
                            .border(1.5.dp, accent, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(profile.name.take(1).uppercase(), fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = TextBright)
                    }
                    Column {
                        Text(profile.name, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = TextBright, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(profile.email, fontSize = 11.sp, color = TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Text(
                    text = if (profile.isGoogleAccount) "● TV Google Account Linked • Click for Profile" else "Click to link TV Google Account",
                    fontSize = 11.sp,
                    color = accent,
                    maxLines = 1
                )
            }

            else -> {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(card.title, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = TextBright, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(card.body, fontSize = 12.sp, color = TextMuted, maxLines = 3, overflow = TextOverflow.Ellipsis)
                }
                Text(
                    text = if (calendarEvents.isNotEmpty() && tag.contains("CALENDAR")) calendarEvents.first().timeLabel else "Click for details",
                    fontSize = 11.sp,
                    color = accent
                )
            }
        }
    }
}

@Composable
private fun InsightCardTile(card: InsightCard, theme: LauncherTheme, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.05f else 1f, label = "insightScale")
    Column(
        modifier = Modifier
            .scale(scale)
            .width(290.dp)
            .height(126.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(if (focused) GlassCardFocused else GlassCard)
            .border(
                width = if (focused) 2.5.dp else 1.dp,
                color = if (focused) theme.secondaryGlow else Color.White.copy(alpha = 0.12f),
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
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            color = theme.secondaryGlow,
            letterSpacing = 1.2.sp
        )
        Text(
            text = card.title,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            color = TextBright,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = card.body,
            fontSize = 12.sp,
            color = TextMuted,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun WatchNextCard(
    item: WatchNextItem,
    appBanner: Drawable?,
    theme: LauncherTheme,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.05f else 1f, label = "wnScale")
    val fallbackBmp = remember(item.appPackage) { appBanner?.toSafeBitmap() }
    Column(
        modifier = Modifier
            .scale(scale)
            .width(240.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(if (focused) GlassCardFocused else GlassCard)
            .border(
                width = if (focused) 2.5.dp else 1.dp,
                color = if (focused) Color.White else Color.White.copy(alpha = 0.12f),
                shape = RoundedCornerShape(16.dp)
            )
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            .clickable { onClick() }
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(122.dp)
                .background(Color(0xFF172033)),
            contentAlignment = Alignment.Center
        ) {
            if (item.posterUri.isNotBlank()) {
                AsyncImage(
                    model = item.posterUri,
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else if (fallbackBmp != null) {
                Image(
                    bitmap = fallbackBmp.asImageBitmap(),
                    contentDescription = item.title,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize().padding(16.dp)
                )
            } else {
                Text(
                    text = item.title.take(2).uppercase(),
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                    color = theme.secondaryGlow
                )
            }
        }
        if (item.progressPct > 0) {
            LinearProgressIndicator(
                progress = { (item.progressPct / 100f).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(4.dp),
                color = theme.primaryGlow,
                trackColor = Color.White.copy(alpha = 0.15f)
            )
        }
        Column(modifier = Modifier.padding(12.dp)) {
            Text(item.title, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = TextBright, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(item.subtitle, fontSize = 12.sp, color = TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun AppTile(
    app: InstalledApp,
    theme: LauncherTheme,
    pinMode: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.06f else 1f, label = "appScale")
    val bitmap = remember(app.packageName) { (app.banner ?: app.icon)?.toSafeBitmap() }

    Box(
        modifier = modifier
            .scale(scale)
            .height(114.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(if (focused) GlassCardFocused else GlassCard)
            .border(
                width = if (focused) 2.5.dp else 1.dp,
                color = if (focused) Color.White else if (app.isPinned) theme.primaryGlow.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.10f),
                shape = RoundedCornerShape(16.dp)
            )
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            .clickable { onClick() }
            .padding(12.dp)
    ) {
        if (app.isPinned || pinMode) {
            Text(
                text = if (app.isPinned) "★" else "☆",
                color = if (app.isPinned) theme.primaryGlow else TextMuted,
                fontSize = 13.sp,
                modifier = Modifier.align(Alignment.TopEnd)
            )
        }
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            if (bitmap != null) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = app.label,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.height(50.dp).fillMaxWidth()
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(theme.primaryGlow.copy(alpha = 0.25f)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(app.label.take(1).uppercase(), color = TextBright, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = app.label,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = TextBright,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun CozyWeatherBackground(
    weather: WeatherInfo,
    hour: Int,
    theme: LauncherTheme
) {
    val cond = weather.condition.lowercase(Locale.US)
    val isNight = hour < 6 || hour >= 19
    val isGoldenHour = hour in 16..18 || hour in 6..8

    // Rotate cozy weather scene variation on launch and every 45 seconds so the atmosphere evolves gently
    var sceneVariant by remember { mutableIntStateOf((System.currentTimeMillis() / 45_000L % 4L).toInt()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(45_000L)
            sceneVariant = (sceneVariant + 1) % 4
        }
    }

    val infinite = rememberInfiniteTransition(label = "cozyWeather")
    val drift by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 18000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "weatherDrift"
    )
    val breathe by infinite.animateFloat(
        initialValue = 0.85f,
        targetValue = 1.15f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 6500, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "hearthBreathe"
    )

    val (rawSkyTop, rawSkyMid, rawSkyBottom, rawWarmGlow) = when {
        cond.contains("fog") -> when (sceneVariant) {
            0 -> listOf(Color(0xFF151B28), Color(0xFF1F2633), Color(0xFF121016), Color(0xFFFFB26B)) // Misty Cabin Hearth
            1 -> listOf(Color(0xFF111D24), Color(0xFF1A2930), Color(0xFF0E1316), Color(0xFFFF9E64)) // Twilight Pine Fog
            2 -> listOf(Color(0xFF1A1624), Color(0xFF24202E), Color(0xFF120F16), Color(0xFFFFC478)) // Warm Lantern Mist
            else -> listOf(Color(0xFF141822), Color(0xFF232533), Color(0xFF110E14), Color(0xFFFF8F5A)) // Ember Mist Loft
        }
        cond.contains("rain") || cond.contains("shower") || cond.contains("thunder") -> when (sceneVariant) {
            0 -> listOf(Color(0xFF0C1524), Color(0xFF142136), Color(0xFF0D0F18), Color(0xFFFFA952)) // Rainy Loft Window
            1 -> listOf(Color(0xFF0B1920), Color(0xFF12262E), Color(0xFF0C1116), Color(0xFFFF9650)) // Midnight Storm Hearth
            2 -> listOf(Color(0xFF141224), Color(0xFF1D1B32), Color(0xFF0D0C14), Color(0xFFFFB86C)) // Amber Cafe Rain
            else -> listOf(Color(0xFF0D1420), Color(0xFF182438), Color(0xFF121018), Color(0xFFFFC982)) // Candlelit Drizzle
        }
        cond.contains("snow") -> when (sceneVariant) {
            0 -> listOf(Color(0xFF101B2E), Color(0xFF1C2C45), Color(0xFF111522), Color(0xFFFFC078)) // Snowy Chalet
            1 -> listOf(Color(0xFF0E1826), Color(0xFF16273B), Color(0xFF141118), Color(0xFFFF9D5C)) // Winter Fireplace
            2 -> listOf(Color(0xFF0C1E28), Color(0xFF142D38), Color(0xFF0D141C), Color(0xFF7CE8D8)) // Arctic Cozy Aurora
            else -> listOf(Color(0xFF16192C), Color(0xFF21263D), Color(0xFF121118), Color(0xFFFFB46E)) // Frost & Cedar Glow
        }
        cond.contains("cloud") || cond.contains("overcast") -> when (sceneVariant) {
            0 -> listOf(if (isNight) Color(0xFF101522) else Color(0xFF182235), Color(0xFF1B2333), Color(0xFF0E1018), Color(0xFFFFB870))
            1 -> listOf(Color(0xFF151926), Color(0xFF212432), Color(0xFF110F14), Color(0xFFFF9B6A))
            2 -> listOf(Color(0xFF111C24), Color(0xFF1B2830), Color(0xFF0E1115), Color(0xFFFFC680))
            else -> listOf(Color(0xFF191624), Color(0xFF262030), Color(0xFF120F16), Color(0xFFFFA560))
        }
        isGoldenHour -> when (sceneVariant) {
            0 -> listOf(Color(0xFF1A1626), Color(0xFF2B1E2A), Color(0xFF100E16), Color(0xFFFF9E5E))
            1 -> listOf(Color(0xFF1F1622), Color(0xFF312126), Color(0xFF120E14), Color(0xFFFFB36B))
            2 -> listOf(Color(0xFF16192A), Color(0xFF282030), Color(0xFF100F18), Color(0xFFFF8E53))
            else -> listOf(Color(0xFF211722), Color(0xFF342228), Color(0xFF130E14), Color(0xFFFFC074))
        }
        isNight -> when (sceneVariant) {
            0 -> listOf(Color(0xFF090D1A), Color(0xFF11192E), Color(0xFF0A0B12), Color(0xFFFFB067))
            1 -> listOf(Color(0xFF0C0A1C), Color(0xFF16132E), Color(0xFF0B0A12), Color(0xFFFF9C64))
            2 -> listOf(Color(0xFF08121B), Color(0xFF10202E), Color(0xFF090D12), Color(0xFFFFBE76))
            else -> listOf(Color(0xFF100C1A), Color(0xFF1C1628), Color(0xFF0C0A10), Color(0xFFFFA45C))
        }
        else -> when (sceneVariant) {
            0 -> listOf(Color(0xFF122036), Color(0xFF192840), Color(0xFF0E131D), Color(0xFFFFC178))
            1 -> listOf(Color(0xFF142230), Color(0xFF1C2D3B), Color(0xFF10151C), Color(0xFFFFAB68))
            2 -> listOf(Color(0xFF161E33), Color(0xFF20293E), Color(0xFF0F121A), Color(0xFFFFCC80))
            else -> listOf(Color(0xFF121C2E), Color(0xFF1D283A), Color(0xFF101219), Color(0xFFFFB46E))
        }
    }

    val skyTop by androidx.compose.animation.animateColorAsState(rawSkyTop, tween(3500), label = "skyTop")
    val skyMid by androidx.compose.animation.animateColorAsState(rawSkyMid, tween(3500), label = "skyMid")
    val skyBottom by androidx.compose.animation.animateColorAsState(rawSkyBottom, tween(3500), label = "skyBottom")
    val warmGlow by androidx.compose.animation.animateColorAsState(rawWarmGlow, tween(3500), label = "warmGlow")

    val hearthX = when (sceneVariant) {
        0 -> 0.16f
        1 -> 0.82f
        2 -> 0.48f
        else -> 0.28f
    }

    Canvas(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(skyTop, skyMid, skyBottom)))
    ) {
        val w = size.width
        val h = size.height

        // Rich Dual-Layer Cozy Warm Hearth / Indoor Lamp Glow (clearly visible even on foggy/cloudy nights!)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(warmGlow.copy(alpha = 0.34f * breathe), warmGlow.copy(alpha = 0.12f), Color.Transparent),
                center = Offset(w * hearthX, h * 0.96f),
                radius = w * 0.58f
            ),
            radius = w * 0.58f,
            center = Offset(w * hearthX, h * 0.96f)
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFFFFD699).copy(alpha = 0.22f * breathe), Color.Transparent),
                center = Offset(w * hearthX, h * 1.02f),
                radius = w * 0.26f
            ),
            radius = w * 0.26f,
            center = Offset(w * hearthX, h * 1.02f)
        )

        // Gentle warm cozy firelight / lamp motes rising softly near the hearth glow
        for (m in 0 until 14) {
            val mx = w * hearthX + kotlin.math.sin((drift * 6.28f + m * 1.3f).toDouble()).toFloat() * (w * 0.22f)
            val my = h * (1.0f - ((drift + m * 0.08f) % 0.65f))
            drawCircle(
                color = warmGlow.copy(alpha = 0.28f),
                radius = 1.8f + (m % 3) * 1.0f,
                center = Offset(mx.coerceIn(0f, w), my)
            )
        }

        // Subtle atmospheric moon / sky glow from opposite upper corner
        val skyGlowX = if (hearthX > 0.5f) 0.16f else 0.85f
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(theme.primaryGlow.copy(alpha = 0.14f), Color.Transparent),
                center = Offset(w * skyGlowX, h * 0.14f),
                radius = w * 0.42f
            ),
            radius = w * 0.42f,
            center = Offset(w * skyGlowX, h * 0.14f)
        )

        when {
            cond.contains("fog") || cond.contains("cloud") || cond.contains("overcast") -> {
                for (i in 0 until 6) {
                    val shift = ((drift + i * 0.19f + sceneVariant * 0.13f) % 1f) * (w * 1.4f) - w * 0.2f
                    val cy = h * (0.18f + i * 0.14f)
                    val radius = w * (0.28f + (i % 3) * 0.08f)
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(Color(0x22DCE6F7), Color.Transparent),
                            center = Offset(shift, cy),
                            radius = radius
                        ),
                        radius = radius,
                        center = Offset(shift, cy)
                    )
                }
            }
            cond.contains("rain") || cond.contains("shower") || cond.contains("thunder") -> {
                for (i in 0 until 36) {
                    val x = ((i * 73f + sceneVariant * 41f) % w)
                    val y = (((drift * 3f + i * 0.07f) % 1f) * h)
                    drawLine(
                        color = Color(0x38A5C8FF),
                        start = Offset(x, y),
                        end = Offset(x - 10f, y + 26f),
                        strokeWidth = 1.6f
                    )
                }
            }
            cond.contains("snow") -> {
                for (i in 0 until 32) {
                    val x = ((i * 89f + sceneVariant * 37f + kotlin.math.sin((drift * 6.28f + i).toDouble()).toFloat() * 18f) % w)
                    val y = (((drift + i * 0.09f) % 1f) * h)
                    drawCircle(
                        color = Color(0x55E2ECFF),
                        radius = 2.5f + (i % 3) * 1.2f,
                        center = Offset(x.coerceIn(0f, w), y)
                    )
                }
            }
            else -> {
                for (i in 0 until 26) {
                    val x = ((i * 97f + sceneVariant * 53f) % w)
                    val y = ((i * 53f + sceneVariant * 29f) % (h * 0.55f))
                    val alpha = if (isNight) 0.35f else 0.14f
                    drawCircle(
                        color = Color.White.copy(alpha = alpha),
                        radius = 1.4f + (i % 2) * 1.0f,
                        center = Offset(x, y)
                    )
                }
            }
        }
    }
}

@Composable
private fun QrCodeBox(content: String, sizeDp: Int = 160) {
    val bmp = remember(content) {
        runCatching {
            val sizePx = 360
            val matrix = com.google.zxing.MultiFormatWriter().encode(
                content,
                com.google.zxing.BarcodeFormat.QR_CODE,
                sizePx,
                sizePx
            )
            val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
            for (x in 0 until sizePx) {
                for (y in 0 until sizePx) {
                    bitmap.setPixel(x, y, if (matrix[x, y]) android.graphics.Color.BLACK else android.graphics.Color.WHITE)
                }
            }
            bitmap
        }.getOrNull()
    }
    Box(
        modifier = Modifier
            .size(sizeDp.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White)
            .padding(10.dp),
        contentAlignment = Alignment.Center
    ) {
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = "QR Code",
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
            )
        }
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
