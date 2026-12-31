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
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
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
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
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

internal val GlassCard = Color(0xD9161922)
internal val GlassCardFocused = Color(0xF2222736)
internal val TextBright = Color(0xFFF1F5F9)
internal val TextMuted = Color(0xFF9AA4B2)

internal enum class NavTab(val label: String) {
    HUB("For You"),
    DISCOVER("Discover"),
    SPORTS("Live Sports"),
    APPS("Apps"),
    SYSTEM("System")
}

class MainActivity : ComponentActivity() {
    private lateinit var prefs: LauncherPrefs
    private lateinit var bloodEngine: BloodWasmEngine
    private lateinit var gemini: GeminiPersonalizer
    private val externalTabSignal = mutableStateOf<Pair<NavTab, Long>?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = LauncherPrefs(this)
        bloodEngine = BloodWasmEngine(this)
        gemini = GeminiPersonalizer(applicationContext)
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
    val focusMemory = remember { FocusMemory() }
    val hubListState = rememberLazyListState()
    val discoverListState = rememberLazyListState()
    val sportsListState = rememberLazyListState()
    val appsListState = rememberLazyListState()
    val systemListState = rememberLazyListState()
    var sportsEvents by remember { mutableStateOf<List<SportsEvent>>(emptyList()) }
    var isSportsLoading by remember { mutableStateOf(false) }
    var selectedSportCategory by remember { mutableStateOf(SportCategory.ALL) }
    var selectedSportTimeFilter by remember { mutableStateOf(SportsTimeFilter.ALL) }
    var selectedLiveHubMode by remember { mutableStateOf(LiveHubMode.SPORTS) }
    var iptvChannels by remember { mutableStateOf<List<IptvChannel>>(emptyList()) }
    var isIptvIndexing by remember { mutableStateOf(false) }
    var selectedIptvCountry by remember { mutableStateOf(IptvCountry.ALL) }
    var selectedIptvGroup by remember { mutableStateOf(IptvManager.ALL_GROUPS_FILTER) }
    var activeIptvChannel by remember { mutableStateOf<IptvChannel?>(null) }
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
    var geminiCards by remember { mutableStateOf<List<InsightCard>>(prefs.getCachedGeminiCards()) }
    var geminiMoviePicks by remember { mutableStateOf<List<MoviePick>>(prefs.getCachedGeminiPicks()) }
    var geminiPersona by remember { mutableStateOf(prefs.getCachedGeminiPersona()) }
    var skipNextAutoGemini by remember { mutableStateOf(false) }
    var geminiJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var becauseYouWatchedTitle by remember { mutableStateOf("") }
    var becauseYouWatchedPicks by remember { mutableStateOf<List<MoviePick>>(emptyList()) }
    var appCategory by remember { mutableStateOf(AppCategory.ALL.code) }
    var pinMode by remember { mutableStateOf(false) }
    var clockText by remember { mutableStateOf("") }
    var dateText by remember { mutableStateOf("") }
    var homeState by remember { mutableStateOf(HomeUiState()) }
    var discoverPrompt by remember { mutableStateOf("") }
    var discoverMood by remember { mutableStateOf(UiConstants.DISCOVER_ALL_FILTER) }
    var discoverPlatform by remember { mutableStateOf(UiConstants.DISCOVER_ALL_FILTER) }
    var discoverPageSeed by remember { mutableIntStateOf(0) }
    var liveSearchResults by remember { mutableStateOf<List<MoviePick>>(emptyList()) }
    var isSearchingLive by remember { mutableStateOf(false) }
    var titleModalStack by remember { mutableStateOf<List<MoviePick>>(emptyList()) }
    val selectedPick = titleModalStack.lastOrNull()
    val previousModalPick = titleModalStack.dropLast(1).lastOrNull()
    fun openTitleModal(pick: MoviePick) {
        titleModalStack = listOf(pick)
    }
    fun pushTitleModal(pick: MoviePick) {
        titleModalStack = (titleModalStack + pick).takeLast(UiConstants.MODAL_STACK_MAX_DEPTH)
    }
    fun popTitleModal() {
        titleModalStack = if (titleModalStack.size > 1) titleModalStack.dropLast(1) else emptyList()
    }
    fun closeAllTitleModals() {
        titleModalStack = emptyList()
    }
    var selectedInsight by remember { mutableStateOf<InsightCard?>(null) }
    var selectedAppForOptions by remember { mutableStateOf<InstalledApp?>(null) }
    var youtubeVideos by remember { mutableStateOf<List<YouTubeVideoItem>>(emptyList()) }
    var youtubeChannels by remember { mutableStateOf<List<String>>(emptyList()) }
    var watchLaterPicks by remember { mutableStateOf<List<MoviePick>>(emptyList()) }
    var watchAgainPicks by remember { mutableStateOf<List<MoviePick>>(emptyList()) }
    var traktWatchedTitles by remember { mutableStateOf<List<String>>(prefs.getCachedTraktWatchedTitles()) }
    var traktPersonalRatings by remember { mutableStateOf<Map<String, Int>>(emptyMap()) }
    var traktWatchedMovieTitles by remember { mutableStateOf<List<String>>(emptyList()) }
    var traktWatchedShowTitles by remember { mutableStateOf<List<String>>(emptyList()) }
    var extraWatchHistory by remember { mutableStateOf<List<String>>(emptyList()) }
    var extraMovieHistory by remember { mutableStateOf<List<String>>(emptyList()) }
    var extraShowHistory by remember { mutableStateOf<List<String>>(emptyList()) }
    var oauthStatusMsg by remember { mutableStateOf<String?>(null) }
    var tmdbPendingAuth by remember { mutableStateOf<TmdbAuthStart?>(null) }
    var traktQrUrl by remember { mutableStateOf<String?>(null) }
    var phoneSetupUrl by remember { mutableStateOf<String?>(null) }
    var configVersion by remember { mutableIntStateOf(0) }
    var backgroundMode by remember { mutableStateOf(prefs.getBackgroundMode()) }
    var allowReviewSpoilers by remember { mutableStateOf(prefs.getAllowReviewSpoilers()) }
    var selectedGeminiModelId by remember { mutableStateOf(prefs.getGeminiModelId()) }
    var reasoningEffort by remember { mutableStateOf(prefs.getReasoningEffort()) }
    var availableGeminiModels by remember {
        mutableStateOf(prefs.getCachedGeminiModels().ifEmpty { listOf(GeminiModelOption.DEFAULT) })
    }
    var showSettings by remember { mutableStateOf(false) }
    var apiKeyDraft by remember { mutableStateOf(prefs.getGeminiApiKey()) }
    var tmdbKeyDraft by remember { mutableStateOf(prefs.getTmdbApiKey()) }
    var cityDraft by remember { mutableStateOf(prefs.getCityOverride()) }
    var profileNameDraft by remember { mutableStateOf(prefs.getCustomProfileName()) }

    val activeProfile = profiles.getOrElse(activeProfileIdx) {
        ProfileInfo(prefs.getCustomProfileName(), PrefKeys.LOCAL_PROFILE_EMAIL, false)
    }
    LaunchedEffect(activeProfile.email) {
        prefs.setActiveProfileEmail(activeProfile.email)
    }

    fun switchToProfile(index: Int) {
        if (index == activeProfileIdx || index !in profiles.indices) return
        val nextProf = profiles[index]
        prefs.setActiveProfileEmail(nextProf.email)
        activeProfileIdx = index
        // Restore this profile's cached Gemini picks/cards/persona — never auto-call Gemini on profile switch!
        skipNextAutoGemini = true
        geminiJob?.cancel()
        geminiCards = prefs.getCachedGeminiCards(nextProf.email)
        geminiMoviePicks = prefs.getCachedGeminiPicks(nextProf.email)
        geminiPersona = prefs.getCachedGeminiPersona(nextProf.email)
        becauseYouWatchedTitle = ""
        becauseYouWatchedPicks = emptyList()
        youtubeVideos = emptyList()
        youtubeChannels = emptyList()
        watchLaterPicks = emptyList()
        watchAgainPicks = emptyList()
        traktWatchedTitles = prefs.getCachedTraktWatchedTitles(nextProf.email)
        traktPersonalRatings = emptyMap()
        traktWatchedMovieTitles = emptyList()
        traktWatchedShowTitles = emptyList()
        extraWatchHistory = emptyList()
        extraMovieHistory = emptyList()
        extraShowHistory = emptyList()
        liveSearchResults = emptyList()
        rawWatchNext = emptyList()
        closeAllTitleModals()
        selectedInsight = null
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
                geminiPersona = prefs.getCachedGeminiPersona(pickedName)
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
                arrayOf(NetworkConfig.GOOGLE_ACCOUNT_TYPE),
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
        val timeFmt = SimpleDateFormat(UiConstants.TIME_FORMAT_CLOCK, Locale.getDefault())
        val dayFmt = SimpleDateFormat(UiConstants.TIME_FORMAT_DATE, Locale.getDefault())
        while (true) {
            val now = Date()
            clockText = timeFmt.format(now)
            dateText = dayFmt.format(now)
            delay(UiConstants.CLOCK_REFRESH_INTERVAL_MS)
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
            val watchedSet = (prefs.getWatchedTitles(activeProfile.email) + traktWatchedTitles)
                .map { TvDataProviders.normalizeWatchTitle(it) }
                .filter { it.isNotBlank() }
                .toSet()
            val personalizedPicks = TvDataProviders.personalizeMoviePicksUpfront(
                picks = computed.moviePicks
                    .filter { it.title.isNotBlank() }
                    .filterNot { watchedSet.contains(TvDataProviders.normalizeWatchTitle(it.title)) }
                    .map { pick ->
                        val safeMatch = if (pick.matchPct > 0L) {
                            pick.matchPct.coerceIn(WatchThresholds.MIN_DISPLAY_MATCH_PCT, WatchThresholds.MAX_DISPLAY_MATCH_PCT)
                        } else {
                            WatchThresholds.DEFAULT_MATCH_PCT
                        }
                        if (safeMatch == pick.matchPct) pick else pick.copy(matchPct = safeMatch)
                    },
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
            val enrichedRaw = TvDataProviders.enrichMoviePicksWithArtwork(personalizedPicks, prefs.getTmdbApiKey(), apps)
            // Drop recommendations whose live TMDB check shows an uninstalled service (e.g. FuboTV)
            val enriched = enrichedRaw.filterNot { ContentAccessType.fromRaw(it.accessType) == ContentAccessType.EXTRA_SUB }
                .ifEmpty { enrichedRaw }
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
    ): kotlinx.coroutines.Job {
        geminiJob?.cancel()
        val targetProfileEmail = activeProfile.email
        val job = scope.launch {
            homeState = homeState.copy(isGeminiLoading = true, geminiError = null)
            val key = prefs.getGeminiApiKey(targetProfileEmail)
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
            val localWatched = prefs.getWatchedTitles(activeProfile.email)
            val movieWatched = (localWatched + traktWatchedMovieTitles.ifEmpty { traktWatchedTitles }).distinct()
            val showWatched = (localWatched + traktWatchedShowTitles.ifEmpty { traktWatchedTitles }).distinct()
            val movieHist = extraMovieHistory.ifEmpty { extraWatchHistory }
            val showHist = extraShowHistory.ifEmpty { extraWatchHistory }
            val fallbacks = availableGeminiModels.map { it.modelId }
            val thinking = reasoningEffort.apiValue

            // Run Movies (+ Persona/Cards) and TV Shows as two lean, parallel calls so each finishes ~2x faster
            // and updates the UI progressively as soon as it arrives!
            val movieDef = async {
                gemini.generatePersonalizedFeed(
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
                    extraHistory = movieHist,
                    alreadyWatched = movieWatched,
                    customPrompt = customPrompt,
                    modelId = selectedGeminiModelId,
                    fallbackModelIds = fallbacks,
                    thinkingLevel = thinking
                )
            }
            val tvDef = async {
                gemini.generateTvShowFeed(
                    apiKey = key,
                    oauthBearerToken = oauth,
                    profile = activeProfile,
                    hour = hour,
                    weather = wx,
                    usageHistory = usage,
                    apps = apps,
                    watchNext = watchNext,
                    showHistory = showHist,
                    watchedShows = showWatched,
                    modelId = selectedGeminiModelId,
                    fallbackModelIds = fallbacks,
                    thinkingLevel = thinking
                )
            }

            // Commit TV Shows immediately if they arrive first, and Movies + Persona as soon as they arrive
            val tvPicksRes = tvDef.await()
            if (!prefs.getActiveProfileEmail().equals(targetProfileEmail, ignoreCase = true)) return@launch
            tvPicksRes.onSuccess { tvPicks ->
                if (tvPicks.isNotEmpty()) {
                    val mergedTv = (tvPicks + geminiMoviePicks).distinctBy { "${it.mediaType}:${it.title.lowercase(Locale.US)}" }
                    geminiMoviePicks = mergedTv
                    recomputeWithBlood(apps, watchNext, wx, cal, geminiCards, mergedTv, loading = true, err = null)
                }
            }
            val movieRes = movieDef.await()
            if (!prefs.getActiveProfileEmail().equals(targetProfileEmail, ignoreCase = true)) return@launch
            movieRes.onSuccess { bundle ->
                val curHour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
                val localCards = TvDataProviders.buildLocalPersonalInsights(
                    activeProfile, wx, cal, usage, telemetry, curHour, watchNext.size
                )
                val aiTaggedCards = bundle.insights.map { it.copy(tag = "${UiConstants.AI_REASON_BADGE_PREFIX} • ${it.tag}") }
                val mergedInsights = localCards + aiTaggedCards
                val tvPicks = tvPicksRes.getOrDefault(emptyList())
                val mergedPicks = (bundle.moviePicks + tvPicks + geminiMoviePicks)
                    .distinctBy { "${it.mediaType}:${it.title.lowercase(Locale.US)}" }
                geminiPersona = bundle.persona
                prefs.setCachedGeminiPersona(bundle.persona, activeProfile.email)
                geminiCards = mergedInsights
                prefs.setCachedGeminiCards(mergedInsights, activeProfile.email)
                geminiMoviePicks = mergedPicks
                prefs.setCachedGeminiPicks(mergedPicks, activeProfile.email)
                recomputeWithBlood(apps, watchNext, wx, cal, mergedInsights, mergedPicks, loading = false, err = null)
            }.onFailure { e ->
                val tvErr = tvPicksRes.exceptionOrNull()?.message
                recomputeWithBlood(apps, watchNext, wx, cal, geminiCards, geminiMoviePicks, loading = false, err = e.message ?: tvErr)
            }
        }
        geminiJob = job
        return job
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
            },
            onCastStream = { channel ->
                scope.launch {
                    phoneSetupUrl = null
                    traktQrUrl = null
                    activeIptvChannel = channel
                    iptvChannels = (listOf(channel) + iptvChannels.filterNot { it.streamUrl == channel.streamUrl })
                }
            },
            onIptvPlaylistsUpdated = {
                scope.launch {
                    isIptvIndexing = true
                    iptvChannels = IptvManager.indexAllPlaylists(prefs.getIptvPlaylists(), prefs.getCastIptvStreams(), selectedIptvCountry)
                    isIptvIndexing = false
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
            closeAllTitleModals()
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
            if (titleModalStack.size > 1) {
                popTitleModal()
                lastBackPressMs = now
                return@BackHandler
            }
            if (phoneSetupUrl != null || traktQrUrl != null) phoneSetupServer.stop()
            phoneSetupUrl = null
            tmdbPendingAuth = null
            traktQrUrl = null
            closeAllTitleModals()
            selectedInsight = null
            showSettings = false
            lastBackPressMs = now
        } else if (now - lastBackPressMs <= UiConstants.DOUBLE_BACK_SCROLL_TOP_WINDOW_MS) {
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
        val cachedTraktWatched = prefs.getCachedTraktWatchedTitles(activeProfile.email)
        if (cachedTraktWatched.isNotEmpty() && traktWatchedTitles.isEmpty()) {
            traktWatchedTitles = cachedTraktWatched
        }
        val watchedNorm = (prefs.getWatchedTitles(activeProfile.email) + cachedTraktWatched)
            .map { TvDataProviders.normalizeWatchTitle(it) }
            .filter { it.isNotBlank() }
            .toSet()
        val loadedWatchNext = TvDataProviders.deduplicateWatchNext(sysWatchNext + savedWatchNext, watchedNorm)
        val localWatchlist = prefs.getWatchlistPicks(activeProfile.email)
            .filterNot { watchedNorm.contains(TvDataProviders.normalizeWatchTitle(it.title)) }
        watchLaterPicks = localWatchlist
        val fbPkgInit = loadedApps.firstOrNull { it.isMedia && !it.packageName.contains("youtube", true) }?.packageName
            ?: loadedApps.firstOrNull { it.isMedia }?.packageName.orEmpty()
        val localWatchedPicks = prefs.getWatchedTitles(activeProfile.email).shuffled().take(UiConstants.WATCH_AGAIN_LOCAL_SEED_LIMIT).map { title ->
            MoviePick(
                title = title,
                year = "Watched",
                genre = "Watched Before",
                mediaType = MediaKind.MOVIE.apiValue,
                platform = "Watch Again",
                matchPct = WatchThresholds.WATCH_AGAIN_MATCH_PCT,
                reason = "From your local watch history",
                actionPackage = fbPkgInit
            )
        }
        if (localWatchedPicks.isNotEmpty()) {
            scope.launch {
                val enrichedLocal = TvDataProviders.enrichMoviePicksWithArtwork(localWatchedPicks, prefs.getTmdbApiKey())
                watchAgainPicks = (enrichedLocal + watchAgainPicks).distinctBy { TvDataProviders.normalizeWatchTitle(it.title) }.take(20)
            }
        }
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
        // Run inside LaunchedEffect's own coroutine scope (launch, NOT outer scope.launch) so switching profiles
        // immediately cancels any in-flight Trakt/YouTube/Gemini work for the previous profile (zero cross-pollination!).
        val scopedProfileEmail = activeProfile.email
        launch {
            val collectedExtra = mutableListOf<String>()
            val collectedMovies = mutableListOf<String>()
            val collectedShows = mutableListOf<String>()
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
                val personalRatings = YouTubeAndOAuth.fetchTraktPersonalRatings(traktToken, traktCid)
                traktPersonalRatings = personalRatings
                YouTubeAndOAuth.fetchTraktWatchedPicks(traktToken, traktCid, fbMediaPkg).onSuccess { traktWatched ->
                    if (traktWatched.isNotEmpty()) {
                        val titles = traktWatched.map { it.title }
                        traktWatchedTitles = titles
                        traktWatchedMovieTitles = traktWatched.filter { it.mediaType.equals("MOVIE", true) }.map { it.title }
                        traktWatchedShowTitles = traktWatched.filter { !it.mediaType.equals("MOVIE", true) }.map { it.title }
                        prefs.setCachedTraktWatchedTitles(titles, activeProfile.email)
                        // Rich taste entries split by Movie vs TV Show so each Gemini call only gets relevant data!
                        traktWatched.forEach { item ->
                            val r = personalRatings[TvDataProviders.normalizeWatchTitle(item.title)]
                            val rStr = if (r != null) " [Rated $r/10]" else ""
                            val firstSentence = item.overview.substringBefore(". ").trim().take(120)
                            val desc = if (firstSentence.isNotBlank()) " — $firstSentence." else ""
                            val line = "• ${item.title} (${item.year}, ${item.genre})$rStr$desc"
                            collectedExtra.add(line)
                            if (item.mediaType.equals("MOVIE", true)) collectedMovies.add(line) else collectedShows.add(line)
                        }
                        val enrichedWatched = TvDataProviders.enrichMoviePicksWithArtwork(traktWatched.shuffled().take(18), prefs.getTmdbApiKey())
                        watchAgainPicks = (watchAgainPicks + enrichedWatched)
                            .distinctBy { TvDataProviders.normalizeWatchTitle(it.title) }
                            .shuffled()
                            .take(20)
                        recomputeWithBlood(loadedApps, loadedWatchNext, weather, loadedCal, localInsights, geminiMoviePicks)
                    }
                }
                YouTubeAndOAuth.fetchTraktAuthenticatedWatchlist(traktToken, traktCid, fbMediaPkg).onSuccess { traktWl ->
                    if (traktWl.isNotEmpty()) {
                        traktWl.take(60).forEach { item ->
                            val firstSentence = item.overview.substringBefore(". ").trim().take(120)
                            val desc = if (firstSentence.isNotBlank()) " — $firstSentence." else ""
                            val line = "• [Watchlist] ${item.title} (${item.year}, ${item.genre})$desc"
                            collectedExtra.add(line)
                            if (item.mediaType.equals("MOVIE", true)) collectedMovies.add(line) else collectedShows.add(line)
                        }
                        val enrichedWl = TvDataProviders.enrichMoviePicksWithArtwork(traktWl, prefs.getTmdbApiKey())
                        val allWatchedNorm = (prefs.getWatchedTitles(activeProfile.email) + traktWatchedTitles)
                            .map { TvDataProviders.normalizeWatchTitle(it) }.toSet()
                        watchLaterPicks = (watchLaterPicks + enrichedWl)
                            .distinctBy { TvDataProviders.normalizeWatchTitle(it.title) }
                            .filterNot { allWatchedNorm.contains(TvDataProviders.normalizeWatchTitle(it.title)) }
                        geminiMoviePicks = (enrichedWl + geminiMoviePicks).distinctBy { it.title.lowercase(Locale.US) }
                        recomputeWithBlood(loadedApps, loadedWatchNext, weather, loadedCal, localInsights, geminiMoviePicks)
                    }
                }
            } else if (traktUser.isNotBlank() && traktCid.isNotBlank()) {
                YouTubeAndOAuth.fetchTraktRecentHistory(traktUser, traktCid).onSuccess { hist ->
                    traktWatchedTitles = hist
                    collectedExtra.addAll(hist)
                }
            }
            if (collectedExtra.isNotEmpty()) {
                extraWatchHistory = collectedExtra.distinct()
            }
            if (collectedMovies.isNotEmpty()) extraMovieHistory = collectedMovies.distinct()
            if (collectedShows.isNotEmpty()) extraShowHistory = collectedShows.distinct()

            // 4. After Trakt/TMDB/YouTube finish loading, fetch live Gemini models and run AI ONLY on launch
            // (never automatically on profile switch — switching profiles uses cached Gemini data until manual refresh!)
            val wasProfileSwitch = skipNextAutoGemini
            skipNextAutoGemini = false
            val gKey = prefs.getGeminiApiKey(activeProfile.email)
            if (gKey.isNotBlank()) {
                gemini.fetchAvailableModels(gKey).onSuccess { liveModels ->
                    if (liveModels.isNotEmpty()) {
                        availableGeminiModels = liveModels
                        prefs.setCachedGeminiModels(liveModels)
                        if (liveModels.none { it.modelId.equals(selectedGeminiModelId, ignoreCase = true) }) {
                            selectedGeminiModelId = liveModels.first().modelId
                            prefs.setGeminiModelId(selectedGeminiModelId)
                        }
                    }
                }
                if (!wasProfileSwitch) {
                    val mainAiJob = runGeminiPersonalization(
                        interactiveOAuth = false,
                        apps = loadedApps,
                        watchNext = loadedWatchNext,
                        wx = weather,
                        cal = loadedCal,
                        usage = loadedUsage
                    )
                    // Wait for the main feed call to finish before running "Because You Watched"
                    mainAiJob.join()
                    val anchor = loadedWatchNext.firstOrNull { !it.appPackage.contains("youtube", ignoreCase = true) }
                    if (anchor != null && anchor.title.isNotBlank()) {
                        gemini.generateBecauseYouWatchedPicks(
                            gKey,
                            anchor.title,
                            anchor.subtitle,
                            loadedApps,
                            weather,
                            selectedGeminiModelId,
                            availableGeminiModels.map { it.modelId },
                            reasoningEffort.apiValue
                        ).onSuccess { followUps ->
                            if (followUps.isNotEmpty()) {
                                becauseYouWatchedTitle = anchor.title
                                becauseYouWatchedPicks = TvDataProviders.enrichMoviePicksWithArtwork(followUps, prefs.getTmdbApiKey(), loadedApps)
                            }
                        }
                    }
                }
            }
        }
    }

    // Refresh live Gemini model list whenever user opens System tab or updates their API key
    LaunchedEffect(activeTab, configVersion, activeProfile.email) {
        if (activeTab == NavTab.SYSTEM) {
            val gKey = prefs.getGeminiApiKey(activeProfile.email)
            if (gKey.isNotBlank()) {
                gemini.fetchAvailableModels(gKey).onSuccess { liveModels ->
                    if (liveModels.isNotEmpty()) {
                        availableGeminiModels = liveModels
                        prefs.setCachedGeminiModels(liveModels)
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
            val aiPicks = homeState.moviePicks.filter { it.reason.startsWith(UiConstants.AI_REASON_BADGE_PREFIX) }
            liveSearchResults = (aiPicks + base).distinctBy { "${it.mediaType}:${it.title.lowercase(Locale.US)}" }
            isSearchingLive = false
        }
    }

    // Auto-populate Live Sports & IPTV playlists when opening the Sports/Live tab
    LaunchedEffect(activeTab, selectedLiveHubMode, rawApps.size) {
        if (activeTab == NavTab.SPORTS) {
            if (selectedLiveHubMode == LiveHubMode.SPORTS && sportsEvents.isEmpty() && rawApps.isNotEmpty() && !isSportsLoading) {
                isSportsLoading = true
                sportsEvents = SportsDataProvider.fetchInstalledAppSports(rawApps)
                isSportsLoading = false
            }
            if (selectedLiveHubMode == LiveHubMode.IPTV_STREAMS && iptvChannels.isEmpty() && !isIptvIndexing) {
                isIptvIndexing = true
                iptvChannels = IptvManager.indexAllPlaylists(prefs.getIptvPlaylists(), prefs.getCastIptvStreams(), selectedIptvCountry)
                isIptvIndexing = false
            }
        }
    }

    // Track active tab & modal state so closing ANY modal or returning to a tab restores exact focus!
    val anyModalOpen = selectedPick != null || selectedInsight != null || selectedAppForOptions != null || activeIptvChannel != null || phoneSetupUrl != null ||
        traktQrUrl != null || tmdbPendingAuth != null || showSettings
    focusMemory.activeTabKey = activeTab.name
    focusMemory.suppressCapture = anyModalOpen
    var wasModalOpen by remember { mutableStateOf(false) }
    LaunchedEffect(anyModalOpen) {
        if (wasModalOpen && !anyModalOpen) {
            delay(70)
            focusMemory.restore(activeTab.name)
        }
        wasModalOpen = anyModalOpen
    }
    LaunchedEffect(activeTab) {
        delay(60)
        if (!anyModalOpen) focusMemory.restore(activeTab.name)
    }

    androidx.compose.runtime.CompositionLocalProvider(
        LocalFocusMemory provides focusMemory,
        LocalAppOptionsHandler provides { app -> selectedAppForOptions = app }
    ) {
    Box(
        modifier = Modifier.fillMaxSize()
    ) {
        // Live Cozy Weather / AI Mood / Hearth / Aurora Ambient Background (pauses while modal is open for 60fps UI!)
        CozyWeatherBackground(
            weather = weather,
            hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY),
            theme = theme,
            backgroundMode = backgroundMode,
            aiVibeHint = "${geminiPersona.archetype} ${geminiPersona.tonightPlan}",
            paused = anyModalOpen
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

            // Active Tab Content with smooth Shield-TV-style Crossfade transition
            androidx.compose.animation.Crossfade(
                targetState = activeTab,
                animationSpec = tween(140, easing = FastOutSlowInEasing),
                label = "tabCrossfade",
                modifier = Modifier.weight(1f)
            ) { currentTab ->
            when (currentTab) {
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
                    watchLaterPicks = watchLaterPicks,
                    watchAgainPicks = watchAgainPicks,
                    hasTraktLinked = remember(configVersion, activeProfile.email) { prefs.isTraktLinked(activeProfile.email) },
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
                    listState = hubListState,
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
                    onLaunchPick = { pick -> openTitleModal(pick) },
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
                    listState = discoverListState,
                    scrollToTopSignal = scrollToTopSignal,
                    watchedNormalized = remember(configVersion, activeProfile.email, traktWatchedTitles, watchAgainPicks) {
                        (prefs.getWatchedTitles(activeProfile.email) + traktWatchedTitles)
                            .map { TvDataProviders.normalizeWatchTitle(it) }
                            .filter { it.isNotBlank() }
                            .toSet()
                    },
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
                            val existingAi = homeState.moviePicks.filter { it.reason.startsWith(UiConstants.AI_REASON_BADGE_PREFIX) }
                            liveSearchResults = (existingAi + base).distinctBy { "${it.mediaType}:${it.title.lowercase(Locale.US)}" }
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
                                val existingAi = homeState.moviePicks.filter { it.reason.startsWith(UiConstants.AI_REASON_BADGE_PREFIX) }
                                liveSearchResults = (existingAi + base).distinctBy { "${it.mediaType}:${it.title.lowercase(Locale.US)}" }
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
                    onLaunchPick = { pick -> openTitleModal(pick) },
                    onLaunchApp = { app ->
                        TvDataProviders.launchApp(context, prefs, app.packageName)
                        val updated = TvDataProviders.loadInstalledApps(context, prefs)
                        rawApps = updated
                        recomputeWithBlood(apps = updated)
                    }
                )

                NavTab.SPORTS -> SportsTabContent(
                    mode = selectedLiveHubMode,
                    onSelectMode = { selectedLiveHubMode = it },
                    events = sportsEvents,
                    isLoading = isSportsLoading,
                    selectedCategory = selectedSportCategory,
                    selectedTimeFilter = selectedSportTimeFilter,
                    iptvChannels = iptvChannels,
                    iptvPlaylistCount = prefs.getIptvPlaylists().count { it.enabled },
                    isIptvIndexing = isIptvIndexing,
                    selectedIptvCountry = selectedIptvCountry,
                    selectedIptvGroup = selectedIptvGroup,
                    theme = theme,
                    listState = sportsListState,
                    scrollToTopSignal = scrollToTopSignal,
                    onSelectCategory = { selectedSportCategory = it },
                    onSelectTimeFilter = { selectedSportTimeFilter = it },
                    onRefresh = {
                        scope.launch {
                            isSportsLoading = true
                            sportsEvents = SportsDataProvider.fetchInstalledAppSports(rawApps)
                            isSportsLoading = false
                        }
                    },
                    onLaunchEvent = { ev ->
                        if (ev.matchedAppPackage.isNotBlank()) {
                            TvDataProviders.launchApp(context, prefs, ev.matchedAppPackage)
                            val updated = TvDataProviders.loadInstalledApps(context, prefs)
                            rawApps = updated
                            recomputeWithBlood(apps = updated)
                        }
                    },
                    onSelectIptvCountry = { country ->
                        selectedIptvCountry = country
                        selectedIptvGroup = IptvManager.ALL_GROUPS_FILTER
                        val alreadyHasCountry = country == IptvCountry.ALL ||
                            iptvChannels.any { it.countryCode.equals(country.code, ignoreCase = true) }
                        if (!alreadyHasCountry && !isIptvIndexing) {
                            scope.launch {
                                isIptvIndexing = true
                                iptvChannels = IptvManager.indexAllPlaylists(prefs.getIptvPlaylists(), prefs.getCastIptvStreams(), country)
                                isIptvIndexing = false
                            }
                        }
                    },
                    onSelectIptvGroup = { selectedIptvGroup = it },
                    onReindexIptv = {
                        scope.launch {
                            isIptvIndexing = true
                            iptvChannels = IptvManager.indexAllPlaylists(prefs.getIptvPlaylists(), prefs.getCastIptvStreams(), selectedIptvCountry)
                            isIptvIndexing = false
                        }
                    },
                    onOpenPhoneCastModal = {
                        phoneSetupUrl = "${phoneSetupServer.start()}#iptv"
                    },
                    onPlayIptvChannel = { ch ->
                        activeIptvChannel = ch
                    }
                )

                NavTab.APPS -> AppsTabContent(
                    homeState = homeState,
                    theme = theme,
                    listState = appsListState,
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
                    listState = systemListState,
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
                    backgroundMode = backgroundMode,
                    allowReviewSpoilers = allowReviewSpoilers,
                    availableGeminiModels = availableGeminiModels,
                    selectedGeminiModelId = selectedGeminiModelId,
                    reasoningEffort = reasoningEffort,
                    onSelectBackgroundMode = { mode ->
                        backgroundMode = mode
                        prefs.setBackgroundMode(mode)
                    },
                    onToggleReviewSpoilers = {
                        val next = !allowReviewSpoilers
                        allowReviewSpoilers = next
                        prefs.setAllowReviewSpoilers(next)
                    },
                    onSelectGeminiModel = { model ->
                        selectedGeminiModelId = model.modelId
                        prefs.setGeminiModelId(model.modelId)
                        oauthStatusMsg = "Switched AI model to ${model.displayName} — refreshing recommendations..."
                        runGeminiPersonalization(interactiveOAuth = false)
                    },
                    onSelectReasoningEffort = { effort ->
                        reasoningEffort = effort
                        prefs.setReasoningEffort(effort)
                        oauthStatusMsg = "Reasoning effort set to ${effort.displayName} (${effort.subtitle}) — refreshing AI..."
                        runGeminiPersonalization(interactiveOAuth = false)
                    },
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
                        scope.launch {
                            oauthStatusMsg = "Syncing Trakt.tv history, Watchlist & refreshing Gemini AI..."
                            profiles = TvDataProviders.loadProfiles(context, prefs)
                            val collected = mutableListOf<String>()
                            val collectedMovies = mutableListOf<String>()
                            val collectedShows = mutableListOf<String>()
                            val traktTok = prefs.getTraktAccessToken(activeProfile.email)
                            val traktCid = prefs.getTraktClientId(activeProfile.email)
                            val traktUser = prefs.getTraktUsername(activeProfile.email)
                            val fbPkg = rawApps.firstOrNull { it.isMedia && !it.packageName.contains("youtube", true) }?.packageName
                                ?: rawApps.firstOrNull { it.isMedia }?.packageName.orEmpty()
                            if (traktTok.isNotBlank() && traktCid.isNotBlank()) {
                                val personalRatings = YouTubeAndOAuth.fetchTraktPersonalRatings(traktTok, traktCid)
                                traktPersonalRatings = personalRatings
                                YouTubeAndOAuth.fetchTraktWatchedPicks(traktTok, traktCid, fbPkg).onSuccess { watched ->
                                    if (watched.isNotEmpty()) {
                                        val titles = watched.map { it.title }
                                        traktWatchedTitles = titles
                                        traktWatchedMovieTitles = watched.filter { it.mediaType.equals("MOVIE", true) }.map { it.title }
                                        traktWatchedShowTitles = watched.filter { !it.mediaType.equals("MOVIE", true) }.map { it.title }
                                        prefs.setCachedTraktWatchedTitles(titles, activeProfile.email)
                                        watched.forEach { item ->
                                            val r = personalRatings[TvDataProviders.normalizeWatchTitle(item.title)]
                                            val rStr = if (r != null) " [Rated $r/10]" else ""
                                            val firstSentence = item.overview.substringBefore(". ").trim().take(120)
                                            val desc = if (firstSentence.isNotBlank()) " — $firstSentence." else ""
                                            val line = "• ${item.title} (${item.year}, ${item.genre})$rStr$desc"
                                            collected.add(line)
                                            if (item.mediaType.equals("MOVIE", true)) collectedMovies.add(line) else collectedShows.add(line)
                                        }
                                        val enrichedWatched = TvDataProviders.enrichMoviePicksWithArtwork(watched.shuffled().take(18), prefs.getTmdbApiKey())
                                        watchAgainPicks = (enrichedWatched + watchAgainPicks)
                                            .distinctBy { TvDataProviders.normalizeWatchTitle(it.title) }
                                            .shuffled()
                                            .take(20)
                                    }
                                }
                                YouTubeAndOAuth.fetchTraktAuthenticatedWatchlist(traktTok, traktCid, fbPkg).onSuccess { wl ->
                                    if (wl.isNotEmpty()) {
                                        wl.take(60).forEach { item ->
                                            val firstSentence = item.overview.substringBefore(". ").trim().take(120)
                                            val desc = if (firstSentence.isNotBlank()) " — $firstSentence." else ""
                                            val line = "• [Watchlist] ${item.title} (${item.year}, ${item.genre})$desc"
                                            collected.add(line)
                                            if (item.mediaType.equals("MOVIE", true)) collectedMovies.add(line) else collectedShows.add(line)
                                        }
                                        val enrichedWl = TvDataProviders.enrichMoviePicksWithArtwork(wl, prefs.getTmdbApiKey())
                                        val allWatchedNorm = (prefs.getWatchedTitles(activeProfile.email) + traktWatchedTitles)
                                            .map { TvDataProviders.normalizeWatchTitle(it) }.toSet()
                                        watchLaterPicks = (enrichedWl + prefs.getWatchlistPicks(activeProfile.email))
                                            .distinctBy { TvDataProviders.normalizeWatchTitle(it.title) }
                                            .filterNot { allWatchedNorm.contains(TvDataProviders.normalizeWatchTitle(it.title)) }
                                    }
                                }
                            } else if (traktUser.isNotBlank() && traktCid.isNotBlank()) {
                                YouTubeAndOAuth.fetchTraktRecentHistory(traktUser, traktCid).onSuccess { hist ->
                                    traktWatchedTitles = hist
                                    collected.addAll(hist)
                                }
                            }
                            if (collected.isNotEmpty()) {
                                extraWatchHistory = collected.distinct()
                            }
                            if (collectedMovies.isNotEmpty()) extraMovieHistory = collectedMovies.distinct()
                            if (collectedShows.isNotEmpty()) extraShowHistory = collectedShows.distinct()
                            // Refresh live available Gemini models alongside Trakt & AI sync
                            val gKeyRefresh = prefs.getGeminiApiKey(activeProfile.email)
                            if (gKeyRefresh.isNotBlank()) {
                                gemini.fetchAvailableModels(gKeyRefresh).onSuccess { liveModels ->
                                    if (liveModels.isNotEmpty()) {
                                        availableGeminiModels = liveModels
                                        prefs.setCachedGeminiModels(liveModels)
                                    }
                                }
                            }
                            // Reset previous Gemini picks so Gemini generates a completely fresh batch from the latest Trakt data
                            geminiMoviePicks = emptyList()
                            geminiCards = emptyList()
                            liveSearchResults = emptyList()
                            runGeminiPersonalization(interactiveOAuth = false)
                            oauthStatusMsg = "Synced ${traktWatchedTitles.size} watched & ${watchLaterPicks.size} watchlist titles — Gemini AI refreshed!"
                        }
                    }
                )
            }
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
                            val aiPicksList = homeState.moviePicks.filter { it.reason.startsWith(UiConstants.AI_REASON_BADGE_PREFIX) }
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

                                // Right Column: Scrollable Gemini Viewer Profile (shows 100% of text, never cut off!)
                                val personaScroll = rememberScrollState()
                                var personaFocused by remember { mutableStateOf(false) }
                                Column(
                                    modifier = Modifier
                                        .weight(1.18f)
                                        .heightIn(max = 265.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(if (hasGeminiLinked) Color(0xFFC084FC).copy(alpha = if (personaFocused) 0.18f else 0.12f) else GlassCard)
                                        .border(
                                            width = if (personaFocused) 2.dp else 1.dp,
                                            color = if (personaFocused) Color.White else if (hasGeminiLinked) Color(0xFFC084FC).copy(alpha = 0.35f) else Color.White.copy(alpha = 0.10f),
                                            shape = RoundedCornerShape(14.dp)
                                        )
                                        .onFocusChanged { personaFocused = it.isFocused }
                                        .onPreviewKeyEvent { ev ->
                                            if (ev.nativeKeyEvent.action == android.view.KeyEvent.ACTION_DOWN) {
                                                when (ev.nativeKeyEvent.keyCode) {
                                                    android.view.KeyEvent.KEYCODE_DPAD_DOWN -> {
                                                        if (personaScroll.value < personaScroll.maxValue) {
                                                            scope.launch {
                                                                personaScroll.animateScrollTo((personaScroll.value + 90).coerceAtMost(personaScroll.maxValue))
                                                            }
                                                            true
                                                        } else false
                                                    }
                                                    android.view.KeyEvent.KEYCODE_DPAD_UP -> {
                                                        if (personaScroll.value > 0) {
                                                            scope.launch {
                                                                personaScroll.animateScrollTo((personaScroll.value - 90).coerceAtLeast(0))
                                                            }
                                                            true
                                                        } else false
                                                    }
                                                    else -> false
                                                }
                                            } else false
                                        }
                                        .focusable()
                                        .verticalScroll(personaScroll)
                                        .padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(7.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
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
                                            letterSpacing = 1.sp,
                                            modifier = Modifier.weight(1f)
                                        )
                                        if (personaScroll.maxValue > 0) {
                                            Text(
                                                text = if (personaFocused) "▲▼ Scroll" else "▲▼",
                                                color = Color(0xFFC084FC),
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                    val activeGeminiDisplayName = availableGeminiModels
                                        .firstOrNull { it.modelId.equals(selectedGeminiModelId, ignoreCase = true) }
                                        ?.displayName
                                        ?: selectedGeminiModelId.replace("-", " ").replaceFirstChar { it.uppercase() }
                                    if (hasGeminiLinked && geminiPersona.summary.isNotBlank()) {
                                        Text(geminiPersona.summary, color = TextBright, fontSize = 12.sp, lineHeight = 17.sp)
                                    } else if (hasGeminiLinked && homeState.isGeminiLoading) {
                                        Text("✦ Analyzing your Trakt history & watch habits with $activeGeminiDisplayName...", color = Color(0xFFE2E8F0), fontSize = 12.sp, lineHeight = 17.sp)
                                    } else if (hasGeminiLinked && !homeState.geminiError.isNullOrBlank()) {
                                        Text(homeState.geminiError.orEmpty(), color = Color(0xFFFBBF24), fontSize = 11.5.sp, lineHeight = 16.sp)
                                    } else if (hasGeminiLinked && aiInsightCards.isNotEmpty()) {
                                        Text("${aiInsightCards.first().title}: ${aiInsightCards.first().body}", color = TextBright, fontSize = 12.sp, lineHeight = 17.sp)
                                    } else if (hasGeminiLinked) {
                                        Text("Tap 'Sync Trakt & Refresh AI' in System to build your personalized viewer bio with $activeGeminiDisplayName.", color = Color(0xFFCBD5E1), fontSize = 12.sp, lineHeight = 17.sp)
                                    } else {
                                        Text("Personalized locally with Blood wasm32 using your 7-day TV habits. Connect optional Gemini AI via Phone QR for deeper viewer insights.", color = Color(0xFFCBD5E1), fontSize = 12.sp, lineHeight = 17.sp)
                                    }
                                    if (hasGeminiLinked && geminiPersona.tonightPlan.isNotBlank()) {
                                        Text("Tonight: ${geminiPersona.tonightPlan}", color = Color(0xFFE2E8F0), fontSize = 11.5.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium)
                                    }
                                    if (topGenres.isNotEmpty()) {
                                        Text("Top Genres: ${topGenres.joinToString(" • ")}", color = theme.primaryGlow, fontSize = 11.5.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                    if (usageHistory.isNotEmpty()) {
                                        Text("Top Apps: ${usageHistory.take(4).joinToString(" • ")}", color = Color(0xFFCBD5E1), fontSize = 11.5.sp, lineHeight = 16.sp)
                                    }
                                    if (weather.city.isNotBlank()) {
                                        Text("TV Area: ${weather.city} (${weather.tempF}°F)", color = Color(0xFFFFB86C), fontSize = 11.5.sp)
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
        var reviewsBundle by remember(pick.title) { mutableStateOf<MediaReviewsBundle?>(null) }
        var showReviewsView by remember(pick.title) { mutableStateOf(false) }
        var moreLikeThisPicks by remember(pick.title, pick.mediaType) { mutableStateOf<List<MoviePick>>(emptyList()) }
        var isLoadingMoreLikeThis by remember(pick.title, pick.mediaType) { mutableStateOf(false) }
        var showMoreLikeThisView by remember(pick.title, pick.mediaType) { mutableStateOf(false) }
        var isModalDetailsLoading by remember(pick.title) { mutableStateOf(true) }
        var isWatched by remember(pick.title, traktWatchedTitles) {
            val norm = TvDataProviders.normalizeWatchTitle(pick.title)
            val allWatched = prefs.getWatchedTitles(activeProfile.email) + traktWatchedTitles + prefs.getCachedTraktWatchedTitles(activeProfile.email)
            mutableStateOf(
                prefs.isTitleWatched(pick.title, activeProfile.email) ||
                    allWatched.any { TvDataProviders.normalizeWatchTitle(it) == norm }
            )
        }
        var inWatchlist by remember(pick.title, watchLaterPicks) {
            val norm = TvDataProviders.normalizeWatchTitle(pick.title)
            mutableStateOf(
                prefs.isTitleInWatchlist(pick.title, activeProfile.email) ||
                    watchLaterPicks.any { TvDataProviders.normalizeWatchTitle(it.title) == norm }
            )
        }
        var expandDesc by remember(pick.title) { mutableStateOf(false) }
        var onDemandAiReason by remember(pick.title, pick.mediaType) { mutableStateOf("") }
        var isAiReasonLoading by remember(pick.title, pick.mediaType) { mutableStateOf(false) }
        val pickNormKey = remember(pick.title) { TvDataProviders.normalizeWatchTitle(pick.title) }
        var userTraktRating by remember(pick.title, traktPersonalRatings) { mutableStateOf(traktPersonalRatings[pickNormKey]) }
        var showRatingPicker by remember(pick.title) { mutableStateOf(false) }
        var ratingSyncMsg by remember(pick.title) { mutableStateOf("") }
        val isTvShow = !pick.mediaType.equals("MOVIE", ignoreCase = true)
        var showSeasonsPicker by remember(pick.title) { mutableStateOf(false) }
        var showSeasonsList by remember(pick.title) { mutableStateOf<List<Int>>(emptyList()) }
        var watchedSeasonsSet by remember(pick.title) { mutableStateOf<Set<Int>>(emptySet()) }
        var seasonSyncMsg by remember(pick.title) { mutableStateOf("") }
        var isLoadingSeasons by remember(pick.title) { mutableStateOf(false) }

        // Fetch all modal details in parallel and commit together in ONE atomic update (zero jumping/flashing!)
        LaunchedEffect(pick.title) {
            isModalDetailsLoading = true
            val tmdbKey = prefs.getTmdbApiKey()
            coroutineScope {
                val artDef = async {
                    if (resolvedPoster.isBlank() || resolvedOverview.isBlank()) {
                        TvDataProviders.fetchMediaArtworkAndInfo(pick.title, tmdbKey)
                    } else null
                }
                val ratingDef = async { TvDataProviders.fetchTitleContentRating(pick.title, pick.mediaType, tmdbKey) }
                val trailerDef = async { TvDataProviders.fetchTrailerUrl(pick.title, pick.year, pick.mediaType, tmdbKey) }
                val provDef = async { TvDataProviders.fetchWatchProviderDetails(pick.title, pick.mediaType, tmdbKey, rawApps) }
                val revDef = async {
                    val traktCid = prefs.getTraktClientId(activeProfile.email)
                    val traktRev = YouTubeAndOAuth.fetchTraktReviewsAndRating(traktCid, pick.title, pick.mediaType, allowReviewSpoilers)
                    if (traktRev != null && traktRev.reviews.isNotEmpty()) {
                        traktRev
                    } else {
                        val tmdbRev = TvDataProviders.fetchTmdbReviewsFallback(pick.title, pick.mediaType, tmdbKey)
                        when {
                            tmdbRev != null && tmdbRev.reviews.isNotEmpty() -> tmdbRev.copy(
                                communityScore = traktRev?.communityScore ?: tmdbRev.communityScore,
                                voteCount = if (traktRev != null && traktRev.voteCount > 0) traktRev.voteCount else tmdbRev.voteCount
                            )
                            traktRev != null -> traktRev
                            else -> tmdbRev
                        }
                    }
                }

                val artRes = artDef.await()
                val (cert, adv) = ratingDef.await()
                val trl = trailerDef.await()
                val prov = provDef.await()
                val rev = revDef.await()

                if (artRes != null) {
                    if (resolvedPoster.isBlank() && artRes.first.isNotBlank()) resolvedPoster = artRes.first
                    if (resolvedOverview.isBlank() && artRes.second.isNotBlank()) resolvedOverview = artRes.second
                }
                contentRating = cert
                ratingAdvisory = adv
                trailerUrl = trl
                providerInfo = prov
                reviewsBundle = rev
                isModalDetailsLoading = false
                // Fetch "More Like This" similar movies/shows in parallel without blocking modal reveal
                launch {
                    isLoadingMoreLikeThis = true
                    val stackExcluded = titleModalStack.map { TvDataProviders.normalizeWatchTitle(it.title) }.toSet()
                    moreLikeThisPicks = TvDataProviders.fetchMoreLikeThis(
                        title = pick.title,
                        mediaType = pick.mediaType,
                        tmdbApiKey = tmdbKey,
                        installedApps = rawApps,
                        excludeNormalized = stackExcluded,
                        localCatalogFallback = homeState.moviePicks
                    )
                    isLoadingMoreLikeThis = false
                }
                // On-demand personalized AI "Why It Matched You" when clicking a non-AI title (non-blocking!)
                val gKey = prefs.getGeminiApiKey(activeProfile.email)
                val alreadyHasUniqueAiReason = pick.reason.trim().startsWith(UiConstants.AI_REASON_BADGE_PREFIX)
                if (gKey.isNotBlank() && !alreadyHasUniqueAiReason) {
                    isAiReasonLoading = true
                    gemini.generateTitleMatchInsight(
                        apiKey = gKey,
                        title = pick.title,
                        year = pick.year,
                        genre = pick.genre,
                        mediaType = pick.mediaType,
                        overview = resolvedOverview.ifBlank { pick.overview },
                        persona = geminiPersona,
                        profileName = activeProfile.name,
                        profileEmail = activeProfile.email,
                        weather = weather,
                        modelId = selectedGeminiModelId,
                        fallbackModelIds = availableGeminiModels.map { it.modelId },
                        thinkingLevel = reasoningEffort.apiValue
                    ).onSuccess { insight ->
                        if (insight.isNotBlank()) onDemandAiReason = "${UiConstants.AI_REASON_BADGE_PREFIX} • $insight"
                    }
                    isAiReasonLoading = false
                }
            }
        }

        val effectivePlatform = providerInfo?.platform?.ifBlank { pick.platform } ?: pick.platform
        val effectivePackage = providerInfo?.actionPackage?.ifBlank { pick.actionPackage } ?: pick.actionPackage
        val effectiveAccessType = ContentAccessType.fromRaw(providerInfo?.accessType?.ifBlank { pick.accessType } ?: pick.accessType)
        val isRentOrBuy = effectiveAccessType.isRentOrBuy
        val isAddOn = effectiveAccessType == ContentAccessType.ADD_ON
        val isExtraSub = effectiveAccessType == ContentAccessType.EXTRA_SUB
        val platformColor = platformAccentColor(effectivePlatform, theme.secondaryGlow)
        val ratingOutOf10 = reviewsBundle?.communityScore?.let {
            String.format(Locale.US, "%.1f", it)
        } ?: String.format(Locale.US, "%.1f", (pick.matchPct.coerceIn(WatchThresholds.MIN_DISPLAY_MATCH_PCT, WatchThresholds.MAX_DISPLAY_MATCH_PCT) / 10.0))
        val ratingSourceSuffix = reviewsBundle?.source?.takeIf { it.isNotBlank() && reviewsBundle?.communityScore != null }
            ?.let { " ($it)" } ?: ""
        val ratingColor = when (contentRating.uppercase(Locale.US)) {
            "R", "NC-17", "TV-MA" -> Color(0xFFF87171)
            "PG-13", "TV-14" -> Color(0xFFFBBF24)
            "PG", "TV-PG", "G", "TV-G", "TV-Y", "TV-Y7" -> Color(0xFF4ADE80)
            else -> TextMuted
        }
        val watchLabel = when {
            isRentOrBuy -> "▶ Rent / Buy on $effectivePlatform"
            isAddOn -> "▶ Open Add-On ($effectivePlatform)"
            isExtraSub -> "▶ Open $effectivePlatform"
            effectivePlatform.equals("TMDB", true) || effectivePlatform.equals("Watchlist", true) || effectivePlatform.equals("Watch on TV", true) || effectivePlatform.isBlank() -> "▶ Watch on TV"
            else -> "▶ Watch on $effectivePlatform"
        }

        val watchButtonFocusRequester = remember(pick.title) { androidx.compose.ui.focus.FocusRequester() }
        val reviewsFocusRequester = remember(pick.title) { androidx.compose.ui.focus.FocusRequester() }
        val moreLikeThisFirstFocus = remember(pick.title, pick.mediaType) { androidx.compose.ui.focus.FocusRequester() }
        val reviewsPillFocusRequester = remember(pick.title) { androidx.compose.ui.focus.FocusRequester() }
        val moreLikeThisPillFocusRequester = remember(pick.title, pick.mediaType) { androidx.compose.ui.focus.FocusRequester() }
        val ratePillFocusRequester = remember(pick.title) { androidx.compose.ui.focus.FocusRequester() }
        val watchedPillFocusRequester = remember(pick.title) { androidx.compose.ui.focus.FocusRequester() }
        LaunchedEffect(pick.title) {
            delay(UiConstants.MODAL_INITIAL_FOCUS_DELAY_MS)
            runCatching { watchButtonFocusRequester.requestFocus() }
        }
        LaunchedEffect(showReviewsView) {
            if (showReviewsView) {
                delay(UiConstants.MODAL_INITIAL_FOCUS_DELAY_MS)
                runCatching { reviewsFocusRequester.requestFocus() }
            }
        }
        LaunchedEffect(showMoreLikeThisView, moreLikeThisPicks.size) {
            if (showMoreLikeThisView && moreLikeThisPicks.isNotEmpty()) {
                delay(UiConstants.MODAL_INITIAL_FOCUS_DELAY_MS)
                runCatching { moreLikeThisFirstFocus.requestFocus() }
            }
        }

        androidx.compose.ui.window.Dialog(
            onDismissRequest = {
                when {
                    showReviewsView -> {
                        showReviewsView = false
                        scope.launch {
                            delay(UiConstants.MODAL_INITIAL_FOCUS_DELAY_MS)
                            runCatching { reviewsPillFocusRequester.requestFocus() }
                        }
                    }
                    showMoreLikeThisView -> {
                        showMoreLikeThisView = false
                        scope.launch {
                            delay(UiConstants.MODAL_INITIAL_FOCUS_DELAY_MS)
                            runCatching { moreLikeThisPillFocusRequester.requestFocus() }
                        }
                    }
                    showRatingPicker -> {
                        showRatingPicker = false
                        scope.launch {
                            delay(UiConstants.MODAL_INITIAL_FOCUS_DELAY_MS)
                            runCatching { ratePillFocusRequester.requestFocus() }
                        }
                    }
                    showSeasonsPicker -> {
                        showSeasonsPicker = false
                        scope.launch {
                            delay(UiConstants.MODAL_INITIAL_FOCUS_DELAY_MS)
                            runCatching { watchedPillFocusRequester.requestFocus() }
                        }
                    }
                    else -> popTitleModal()
                }
            },
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
        ) {
            // Spacious cinema modal with generous breathing room
            Box(
                modifier = Modifier
                    .width(UiConstants.MODAL_WIDTH_DP.dp)
                    .height(UiConstants.MODAL_HEIGHT_DP.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(Color(0xFF0A0E18))
                    .border(1.5.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(24.dp))
            ) {
                // Full-bleed HD Artwork Backdrop filling the entire modal with smooth crossfade
                if (resolvedPoster.isNotBlank()) {
                    CallixCrossfadeImage(
                        url = resolvedPoster,
                        contentDescription = pick.title,
                        contentScale = ContentScale.Crop,
                        decodeWidthPx = 1080,
                        decodeHeightPx = 640,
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
                val isLongDesc = descText.length > UiConstants.LONG_DESCRIPTION_CHAR_THRESHOLD
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 24.dp, vertical = 20.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                    // 1. Clean Cinema Header: Title on left, Back/Close on right
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Text(
                                text = pick.title,
                                color = TextBright,
                                fontSize = 26.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            // Compact single-ribbon metadata + inline status badges (keeps 100% of info, zero clutter!)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "${pick.year}  •  ${pick.genre}  •  ${if (MediaKind.isMovie(pick.mediaType)) MediaKind.MOVIE.displayLabel else MediaKind.SERIES.displayLabel}",
                                    color = Color(0xFFCBD5E1),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.padding(top = 2.dp, end = 4.dp)
                                )
                                HudChip(effectivePlatform.uppercase(), platformColor)
                                when (effectiveAccessType) {
                                    ContentAccessType.ADD_ON -> HudChip(ContentAccessType.ADD_ON.badgeLabel, Color(0xFFF59E0B))
                                    ContentAccessType.EXTRA_SUB -> HudChip(ContentAccessType.EXTRA_SUB.badgeLabel, Color(0xFFA855F7))
                                    ContentAccessType.RENT_OR_BUY -> HudChip(ContentAccessType.RENT_OR_BUY.badgeLabel, Color(0xFFFBBF24))
                                    ContentAccessType.INCLUDED -> HudChip(ContentAccessType.INCLUDED.badgeLabel, Color(0xFF4ADE80))
                                    ContentAccessType.FREE -> HudChip(ContentAccessType.FREE.badgeLabel, Color(0xFF38BDF8))
                                    ContentAccessType.UNKNOWN -> Unit
                                }
                                HudChip("★ $ratingOutOf10/10$ratingSourceSuffix", Color(0xFFFACC15))
                                HudChip("${pick.matchPct}% MATCH", Color(0xFF4ADE80))
                                if (contentRating.isNotBlank()) {
                                    HudChip(contentRating, ratingColor)
                                }
                            }
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (previousModalPick != null) {
                                CyberPill(
                                    label = "← Back (${titleModalStack.size - 1})",
                                    active = false,
                                    accent = theme.secondaryGlow,
                                    onClick = { popTitleModal() }
                                )
                            }
                            CyberPill(
                                label = "✕ Close",
                                active = false,
                                accent = Color.White.copy(alpha = 0.35f),
                                onClick = { closeAllTitleModals() }
                            )
                        }
                    }

                    // 3-5. Smooth Zero-Jump Transition: show bouncing loader until all metadata settles, then crossfade cleanly!
                    AnimatedContent(
                        targetState = Triple(isModalDetailsLoading, showReviewsView, showMoreLikeThisView),
                        transitionSpec = { fadeIn(tween(240)) togetherWith fadeOut(tween(150)) },
                        modifier = Modifier.weight(1f),
                        label = "modalDetailsTransition"
                    ) { (loading, viewingReviews, viewingMoreLikeThis) ->
                        if (loading) {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center
                            ) {
                                CallixBouncingLoader(
                                    label = "Checking streaming apps, ratings & Trakt reviews...",
                                    accent = theme.primaryGlow
                                )
                            }
                        } else if (viewingMoreLikeThis) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth(0.98f)
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color.Black.copy(alpha = 0.34f))
                                    .border(1.dp, theme.primaryGlow.copy(alpha = 0.32f), RoundedCornerShape(12.dp))
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "MORE LIKE \"${pick.title.uppercase(Locale.US)}\"",
                                        color = theme.primaryGlow,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        letterSpacing = 1.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        text = if (previousModalPick != null) "Back returns to ${previousModalPick.title}" else "Select any title to explore",
                                        color = TextMuted,
                                        fontSize = 10.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (isLoadingMoreLikeThis && moreLikeThisPicks.isEmpty()) {
                                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                        CallixBouncingLoader(label = "Finding similar titles...", accent = theme.primaryGlow)
                                    }
                                } else if (moreLikeThisPicks.isEmpty()) {
                                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                        Text("No similar titles found right now.", color = TextMuted, fontSize = 13.sp)
                                    }
                                } else {
                                    LazyRow(
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        contentPadding = PaddingValues(vertical = 4.dp)
                                    ) {
                                        items(moreLikeThisPicks.size) { idx ->
                                            val related = moreLikeThisPicks[idx]
                                            var relFocused by remember { mutableStateOf(false) }
                                            val relScale by animateFloatAsState(
                                                targetValue = if (relFocused) 1.05f else 1f,
                                                animationSpec = tween(150),
                                                label = "relatedCardScale"
                                            )
                                            Column(
                                                modifier = Modifier
                                                    .width(176.dp)
                                                    .graphicsLayer { scaleX = relScale; scaleY = relScale }
                                                    .then(if (idx == 0) Modifier.focusRequester(moreLikeThisFirstFocus) else Modifier)
                                                    .clip(RoundedCornerShape(12.dp))
                                                    .background(Color(0xFF101626).copy(alpha = 0.92f))
                                                    .border(
                                                        width = if (relFocused) 2.dp else 1.dp,
                                                        color = if (relFocused) Color.White else Color.White.copy(alpha = 0.14f),
                                                        shape = RoundedCornerShape(12.dp)
                                                    )
                                                    .onFocusChanged { relFocused = it.isFocused }
                                                    .clickable { pushTitleModal(related) }
                                                    .focusable()
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .height(102.dp)
                                                        .background(Color(0xFF162036))
                                                ) {
                                                    if (related.posterUrl.isNotBlank()) {
                                                        CallixCrossfadeImage(
                                                            url = related.posterUrl,
                                                            contentDescription = related.title,
                                                            contentScale = ContentScale.Crop,
                                                            modifier = Modifier.fillMaxSize()
                                                        )
                                                    }
                                                    Box(
                                                        modifier = Modifier
                                                            .fillMaxSize()
                                                            .background(
                                                                Brush.verticalGradient(
                                                                    listOf(Color.Transparent, Color(0xCC090D16))
                                                                )
                                                            )
                                                    )
                                                    Text(
                                                        text = related.platform.uppercase(Locale.US),
                                                        color = Color.White,
                                                        fontSize = 9.sp,
                                                        fontWeight = FontWeight.ExtraBold,
                                                        modifier = Modifier
                                                            .align(Alignment.TopStart)
                                                            .padding(6.dp)
                                                            .clip(RoundedCornerShape(6.dp))
                                                            .background(platformAccentColor(related.platform, theme.secondaryGlow).copy(alpha = 0.85f))
                                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                                    )
                                                }
                                                Column(
                                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 7.dp),
                                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                                ) {
                                                    Text(
                                                        text = related.title,
                                                        color = TextBright,
                                                        fontSize = 12.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Text(
                                                        text = "${related.year}  •  ★ ${String.format(Locale.US, "%.1f", related.matchPct / 10.0)}",
                                                        color = TextMuted,
                                                        fontSize = 10.sp,
                                                        maxLines = 1
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        } else if (viewingReviews) {
                            val revList = reviewsBundle?.reviews.orEmpty()
                            val revScroll = rememberScrollState()
                            var revFocused by remember { mutableStateOf(false) }
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth(0.96f)
                                    .fillMaxSize()
                                    .focusRequester(reviewsFocusRequester)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color.Black.copy(alpha = 0.32f))
                                    .border(if (revFocused) 1.5.dp else 1.dp, if (revFocused) theme.secondaryGlow else Color.White.copy(alpha = 0.14f), RoundedCornerShape(12.dp))
                                    .onFocusChanged { revFocused = it.isFocused }
                                    .onPreviewKeyEvent { ev ->
                                        if (ev.nativeKeyEvent.action == android.view.KeyEvent.ACTION_DOWN) {
                                            when (ev.nativeKeyEvent.keyCode) {
                                                android.view.KeyEvent.KEYCODE_DPAD_DOWN -> {
                                                    if (revScroll.value < revScroll.maxValue) {
                                                        scope.launch { revScroll.animateScrollTo((revScroll.value + UiConstants.MODAL_SCROLL_STEP_PX).coerceAtMost(revScroll.maxValue)) }
                                                        true
                                                    } else false
                                                }
                                                android.view.KeyEvent.KEYCODE_DPAD_UP -> {
                                                    if (revScroll.value > 0) {
                                                        scope.launch { revScroll.animateScrollTo((revScroll.value - UiConstants.MODAL_SCROLL_STEP_PX).coerceAtLeast(0)) }
                                                        true
                                                    } else false
                                                }
                                                else -> false
                                            }
                                        } else false
                                    }
                                    .focusable()
                                    .verticalScroll(revScroll)
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = if (allowReviewSpoilers) "COMMUNITY REVIEWS • SPOILERS ALLOWED" else "SPOILER-FREE COMMUNITY REVIEWS",
                                        color = theme.secondaryGlow,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        letterSpacing = 1.sp
                                    )
                                    Text("▲▼ Focus & Press Up/Down to scroll", color = TextMuted, fontSize = 10.sp)
                                }
                                if (revList.isEmpty()) {
                                    Text("No community reviews found for this title yet.", color = TextMuted, fontSize = 13.sp)
                                } else {
                                    for (r in revList) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(Color.White.copy(alpha = 0.06f))
                                                .padding(10.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                                Text(r.author, color = TextBright, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                                r.rating?.let { HudChip("★ $it/10", Color(0xFFFACC15)) }
                                                HudChip(r.source.uppercase(), if (r.source == "Trakt") Color(0xFFED1C24) else theme.secondaryGlow)
                                                if (r.isSpoiler) HudChip("SPOILER", Color(0xFFFBBF24))
                                            }
                                            Text(r.text, color = Color(0xFFE2E8F0), fontSize = 12.sp, lineHeight = 17.sp)
                                        }
                                    }
                                }
                            }
                        } else {
                            val detailsScrollState = rememberScrollState()
                            var detailsFocused by remember { mutableStateOf(false) }
                            val cleanReason = pick.reason.trim().removeSuffix("…").removeSuffix("...").trim()
                            val cleanDesc = descText.trim()
                            val isDuplicateOfOverview = cleanReason.isNotBlank() && cleanDesc.isNotBlank() && (
                                cleanDesc.startsWith(cleanReason.take(UiConstants.DUPLICATE_OVERVIEW_PREFIX_LEN), ignoreCase = true) ||
                                cleanDesc.contains(cleanReason, ignoreCase = true) ||
                                cleanReason.startsWith(cleanDesc.take(UiConstants.DUPLICATE_OVERVIEW_PREFIX_LEN), ignoreCase = true)
                            )
                            val canScrollDetails = detailsScrollState.maxValue > 0
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (detailsFocused && canScrollDetails) Color.White.copy(alpha = 0.06f) else Color.Transparent)
                                    .border(
                                        width = if (detailsFocused && canScrollDetails) 1.5.dp else 0.dp,
                                        color = if (detailsFocused && canScrollDetails) theme.secondaryGlow else Color.Transparent,
                                        shape = RoundedCornerShape(10.dp)
                                    )
                                    .onFocusChanged { detailsFocused = it.isFocused }
                                    .onPreviewKeyEvent { ev ->
                                        if (canScrollDetails && ev.nativeKeyEvent.action == android.view.KeyEvent.ACTION_DOWN) {
                                            when (ev.nativeKeyEvent.keyCode) {
                                                android.view.KeyEvent.KEYCODE_DPAD_DOWN -> {
                                                    if (detailsScrollState.value < detailsScrollState.maxValue) {
                                                        scope.launch {
                                                            detailsScrollState.animateScrollTo((detailsScrollState.value + 110).coerceAtMost(detailsScrollState.maxValue))
                                                        }
                                                        true
                                                    } else false
                                                }
                                                android.view.KeyEvent.KEYCODE_DPAD_UP -> {
                                                    if (detailsScrollState.value > 0) {
                                                        scope.launch {
                                                            detailsScrollState.animateScrollTo((detailsScrollState.value - 110).coerceAtLeast(0))
                                                        }
                                                        true
                                                    } else false
                                                }
                                                else -> false
                                            }
                                        } else false
                                    }
                                    .then(if (canScrollDetails) Modifier.focusable() else Modifier)
                                    .verticalScroll(detailsScrollState)
                                    .padding(horizontal = if (detailsFocused && canScrollDetails) 6.dp else 0.dp, vertical = 2.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (canScrollDetails) {
                                    Text(
                                        text = if (detailsFocused) "▲▼ Press Up / Down to read full details" else "▲ Focus here to scroll & read full details",
                                        color = theme.secondaryGlow,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                // Only show an availability warning banner when an extra Add-On, separate sub, or Rent/Buy is required!
                                providerInfo?.takeIf { isAddOn || isExtraSub || isRentOrBuy }?.let { prov ->
                                    val availColor = when {
                                        isAddOn -> Color(0xFFF59E0B)
                                        isExtraSub -> Color(0xFFA855F7)
                                        else -> Color(0xFFFBBF24)
                                    }
                                    val availTag = when {
                                        isAddOn -> "ADD-ON CHANNEL"
                                        isExtraSub -> "EXTRA SUB"
                                        else -> "RENT / BUY"
                                    }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth(0.98f)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(availColor.copy(alpha = 0.10f))
                                            .padding(horizontal = 10.dp, vertical = 5.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.Top
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .padding(top = 2.dp)
                                                .width(3.dp)
                                                .height(14.dp)
                                                .clip(RoundedCornerShape(2.dp))
                                                .background(availColor)
                                        )
                                        Text(
                                            text = "$availTag  •  ${prov.detailLine}",
                                            color = Color(0xFFE2E8F0),
                                            fontSize = 11.5.sp,
                                            lineHeight = 15.sp
                                        )
                                    }
                                }
                                // Clean, compact advisory line (zero heavy double-box clutter)
                                if (ratingAdvisory.isNotBlank() && !ratingAdvisory.contains("not listed", ignoreCase = true)) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth(0.98f)
                                            .padding(vertical = 2.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(7.dp)
                                                .clip(CircleShape)
                                                .background(ratingColor)
                                        )
                                        Text(
                                            text = ratingAdvisory,
                                            color = Color(0xFFCBD5E1),
                                            fontSize = 12.sp,
                                            lineHeight = 17.sp
                                        )
                                    }
                                }
                                // Spacious full TMDB overview first, followed by sleek left-accent AI match callout
                                Text(
                                    text = descText,
                                    color = TextBright,
                                    fontSize = 14.sp,
                                    lineHeight = 21.sp,
                                    modifier = Modifier.fillMaxWidth(0.98f)
                                )
                                val effectiveMatchReason = when {
                                    pick.reason.isNotBlank() && !isDuplicateOfOverview -> pick.reason.trim()
                                    onDemandAiReason.isNotBlank() -> onDemandAiReason
                                    else -> ""
                                }
                                if (effectiveMatchReason.isNotBlank() || isAiReasonLoading) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth(0.98f)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(theme.primaryGlow.copy(alpha = 0.12f))
                                            .padding(horizontal = 12.dp, vertical = 9.dp),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        verticalAlignment = Alignment.Top
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .width(3.dp)
                                                .height(34.dp)
                                                .clip(RoundedCornerShape(2.dp))
                                                .background(theme.primaryGlow)
                                        )
                                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Text("WHY IT MATCHED YOU", color = theme.primaryGlow, fontSize = 9.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.sp)
                                            Text(
                                                text = if (effectiveMatchReason.isNotBlank()) effectiveMatchReason else "✦ Personalizing why this matches your taste...",
                                                color = if (effectiveMatchReason.isNotBlank()) Color(0xFFE2E8F0) else TextMuted,
                                                fontSize = 12.5.sp,
                                                lineHeight = 18.sp,
                                                fontWeight = FontWeight.Medium
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    }

                    // 5a. Compact "More Like This" horizontal strip right at the bottom of the Details view
                    if (!isModalDetailsLoading && !showReviewsView && !showMoreLikeThisView && !showRatingPicker && !showSeasonsPicker && moreLikeThisPicks.isNotEmpty()) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "MORE LIKE THIS",
                                    color = theme.secondaryGlow,
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    letterSpacing = 1.sp
                                )
                                var expandSimFocused by remember { mutableStateOf(false) }
                                Text(
                                    text = "See All (${moreLikeThisPicks.size}) →",
                                    color = if (expandSimFocused) Color.White else theme.secondaryGlow,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .focusRequester(moreLikeThisPillFocusRequester)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(if (expandSimFocused) theme.secondaryGlow.copy(alpha = 0.30f) else Color.Transparent)
                                        .onFocusChanged { expandSimFocused = it.isFocused }
                                        .clickable {
                                            showMoreLikeThisView = true
                                            showReviewsView = false
                                            showRatingPicker = false
                                            showSeasonsPicker = false
                                        }
                                        .focusable()
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(moreLikeThisPicks) { related ->
                                    var stripFocused by remember { mutableStateOf(false) }
                                    Row(
                                        modifier = Modifier
                                            .width(UiConstants.MORE_LIKE_THIS_CARD_WIDTH_DP.dp)
                                            .height(48.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(if (stripFocused) theme.primaryGlow.copy(alpha = 0.24f) else Color.White.copy(alpha = 0.08f))
                                            .border(
                                                width = if (stripFocused) 1.5.dp else 1.dp,
                                                color = if (stripFocused) Color.White else Color.White.copy(alpha = 0.14f),
                                                shape = RoundedCornerShape(10.dp)
                                            )
                                            .onFocusChanged { stripFocused = it.isFocused }
                                            .clickable { pushTitleModal(related) }
                                            .focusable()
                                            .padding(4.dp),
                                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(width = 50.dp, height = 40.dp)
                                                .clip(RoundedCornerShape(7.dp))
                                                .background(Color(0xFF162036))
                                        ) {
                                            if (related.posterUrl.isNotBlank()) {
                                                CallixCrossfadeImage(
                                                    url = related.posterUrl,
                                                    contentDescription = related.title,
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier.fillMaxSize()
                                                )
                                            }
                                        }
                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(1.dp)
                                        ) {
                                            Text(
                                                text = related.title,
                                                color = TextBright,
                                                fontSize = 10.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "${related.year} • ${related.platform}",
                                                color = TextMuted,
                                                fontSize = 9.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 5b. Inline Trakt 1-10 Star Rating Picker (when opened via "★ Rate" pill)
                    if (showRatingPicker) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0xFF141B2E).copy(alpha = 0.92f))
                                .border(1.dp, Color(0xFFFACC15).copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "RATE ON TRAKT (1–10)",
                                    color = Color(0xFFFACC15),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    letterSpacing = 1.sp
                                )
                                if (ratingSyncMsg.isNotBlank()) {
                                    Text(ratingSyncMsg, color = Color(0xFF4ADE80), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                for (score in 1..10) {
                                    CyberPill(
                                        label = "$score★",
                                        active = userTraktRating == score,
                                        accent = Color(0xFFFACC15),
                                        onClick = {
                                            userTraktRating = score
                                            traktPersonalRatings = traktPersonalRatings + (pickNormKey to score)
                                            ratingSyncMsg = "Saving $score/10 to Trakt..."
                                            val tok = prefs.getTraktAccessToken(activeProfile.email)
                                            val cid = prefs.getTraktClientId(activeProfile.email)
                                            scope.launch {
                                                val ok = YouTubeAndOAuth.syncTraktRating(tok, cid, pick.title, pick.mediaType, score)
                                                ratingSyncMsg = if (ok) "✓ Rated $score/10 on Trakt!" else "Saved locally (Trakt sync failed)"
                                            }
                                        }
                                    )
                                }
                                if (userTraktRating != null) {
                                    CyberPill(
                                        label = "Clear",
                                        active = false,
                                        accent = Color(0xFFF87171),
                                        onClick = {
                                            userTraktRating = null
                                            traktPersonalRatings = traktPersonalRatings - pickNormKey
                                            ratingSyncMsg = "Removing rating..."
                                            val tok = prefs.getTraktAccessToken(activeProfile.email)
                                            val cid = prefs.getTraktClientId(activeProfile.email)
                                            scope.launch {
                                                val ok = YouTubeAndOAuth.syncTraktRating(tok, cid, pick.title, pick.mediaType, 0)
                                                ratingSyncMsg = if (ok) "Rating removed from Trakt" else "Cleared locally"
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }

                    // 5c. Inline TV Show Season / Whole Show Watched Picker
                    if (isTvShow && showSeasonsPicker) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0xFF141B2E).copy(alpha = 0.92f))
                                .border(1.dp, Color(0xFF4ADE80).copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "MARK WATCHED (SEASON OR WHOLE SHOW)",
                                    color = Color(0xFF4ADE80),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    letterSpacing = 1.sp
                                )
                                if (seasonSyncMsg.isNotBlank()) {
                                    Text(seasonSyncMsg, color = Color(0xFF4ADE80), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                } else if (isLoadingSeasons) {
                                    Text("Loading seasons...", color = TextMuted, fontSize = 11.sp)
                                }
                            }
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                CyberPill(
                                    label = if (isWatched) "✓ Whole Show Watched" else "Mark Whole Show",
                                    active = isWatched,
                                    accent = Color(0xFF4ADE80),
                                    onClick = {
                                        val traktTok = prefs.getTraktAccessToken(activeProfile.email)
                                        val traktCid = prefs.getTraktClientId(activeProfile.email)
                                        val norm = TvDataProviders.normalizeWatchTitle(pick.title)
                                        if (isWatched) {
                                            prefs.unmarkTitleWatched(pick.title, activeProfile.email)
                                            val updatedTrakt = traktWatchedTitles.filterNot { TvDataProviders.normalizeWatchTitle(it) == norm }
                                            traktWatchedTitles = updatedTrakt
                                            prefs.setCachedTraktWatchedTitles(updatedTrakt, activeProfile.email)
                                            watchAgainPicks = watchAgainPicks.filterNot { TvDataProviders.normalizeWatchTitle(it.title) == norm }
                                            isWatched = false
                                            watchedSeasonsSet = emptySet()
                                            seasonSyncMsg = "Removed whole show from watched"
                                            if (traktTok.isNotBlank() && traktCid.isNotBlank()) {
                                                scope.launch {
                                                    YouTubeAndOAuth.syncTitleToTraktHistory(traktTok, traktCid, pick.title, pick.mediaType, remove = true)
                                                }
                                            }
                                        } else {
                                            prefs.markTitleWatched(pick.title, activeProfile.email)
                                            prefs.removeTitleFromWatchlist(pick.title, activeProfile.email)
                                            watchLaterPicks = watchLaterPicks.filterNot { TvDataProviders.normalizeWatchTitle(it.title) == norm }
                                            val watchedPick = pick.copy(
                                                platform = effectivePlatform.ifBlank { "Watch Again" },
                                                actionPackage = effectivePackage,
                                                posterUrl = resolvedPoster,
                                                overview = resolvedOverview,
                                                reason = "Watched before • Rewatch anytime"
                                            )
                                            watchAgainPicks = (listOf(watchedPick) + watchAgainPicks)
                                                .distinctBy { TvDataProviders.normalizeWatchTitle(it.title) }
                                                .take(24)
                                            inWatchlist = false
                                            isWatched = true
                                            watchedSeasonsSet = showSeasonsList.toSet()
                                            rawWatchNext = rawWatchNext.filterNot { TvDataProviders.normalizeWatchTitle(it.title) == norm }
                                            recomputeWithBlood(watchNext = rawWatchNext)
                                            seasonSyncMsg = "✓ Whole show marked watched!"
                                            if (traktTok.isNotBlank() && traktCid.isNotBlank()) {
                                                scope.launch {
                                                    YouTubeAndOAuth.syncTitleToTraktHistory(traktTok, traktCid, pick.title, pick.mediaType, remove = false)
                                                    YouTubeAndOAuth.syncTitleToTraktWatchlist(traktTok, traktCid, pick.title, pick.mediaType, remove = true)
                                                }
                                            }
                                        }
                                    }
                                )
                                for (seasonNum in showSeasonsList.take(WatchThresholds.MAX_SEASON_PILLS_DISPLAYED)) {
                                    val sWatched = watchedSeasonsSet.contains(seasonNum)
                                    CyberPill(
                                        label = if (sWatched) "✓ S$seasonNum" else "S$seasonNum",
                                        active = sWatched,
                                        accent = Color(0xFF38BDF8),
                                        onClick = {
                                            val nextMark = !sWatched
                                            watchedSeasonsSet = if (nextMark) watchedSeasonsSet + seasonNum else watchedSeasonsSet - seasonNum
                                            if (showSeasonsList.isNotEmpty() && watchedSeasonsSet.containsAll(showSeasonsList)) {
                                                isWatched = true
                                            } else if (!nextMark) {
                                                isWatched = false
                                            }
                                            seasonSyncMsg = if (nextMark) "Marking Season $seasonNum on Trakt..." else "Removing Season $seasonNum..."
                                            val tok = prefs.getTraktAccessToken(activeProfile.email)
                                            val cid = prefs.getTraktClientId(activeProfile.email)
                                            scope.launch {
                                                val ok = YouTubeAndOAuth.syncTraktSeasonWatchedStatus(tok, cid, pick.title, seasonNum, nextMark)
                                                seasonSyncMsg = when {
                                                    ok && nextMark -> "✓ Season $seasonNum marked watched on Trakt!"
                                                    ok && !nextMark -> "Season $seasonNum removed from Trakt history"
                                                    else -> "Sign in with Trakt to sync per-season progress"
                                                }
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }

                    // 6. Action Buttons Row (Single sleek horizontal row — zero two-line wrap!)
                    LazyRow(
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        item {
                            CyberPill(
                                label = watchLabel,
                                active = true,
                                accent = theme.primaryGlow,
                                focusRequester = watchButtonFocusRequester,
                                onClick = {
                                    // Don't prematurely add to Continue Watching on click — MediaCaptureService adds it once >= 10% is watched!
                                    closeAllTitleModals()
                                    if (effectivePackage.isNotBlank()) {
                                        TvDataProviders.launchTitleOrSearch(context, prefs, pick.copy(actionPackage = effectivePackage, platform = effectivePlatform))
                                    }
                                }
                            )
                        }
                        if (showMoreLikeThisView) {
                            item {
                                CyberPill(
                                    label = "← Details",
                                    active = true,
                                    accent = theme.secondaryGlow,
                                    onClick = { showMoreLikeThisView = false }
                                )
                            }
                        }
                        item {
                            CyberPill(
                                label = "🎬 Trailer",
                                active = false,
                                accent = Color(0xFFFF0033),
                                onClick = {
                                    val url = trailerUrl.ifBlank {
                                        "${NetworkConfig.YOUTUBE_TRAILER_SEARCH_BASE_URL}${android.net.Uri.encode("${pick.title} ${pick.year} official trailer")}"
                                    }
                                    val mainEmail = profiles.firstOrNull { it.isGoogleAccount }?.email ?: activeProfile.email
                                    TvDataProviders.launchTrailer(context, url, pick.title, mainEmail)
                                }
                            )
                        }
                        val reviewCount = reviewsBundle?.reviews?.size ?: 0
                        val totalReviews = reviewsBundle?.totalReviewCount ?: reviewCount
                        if (reviewCount > 0) {
                            val revBadgeText = if (totalReviews > reviewCount) "$reviewCount/$totalReviews" else "$reviewCount"
                            item {
                                CyberPill(
                                    label = if (showReviewsView) "← Details" else "💬 Reviews ($revBadgeText)",
                                    active = showReviewsView,
                                    accent = Color(0xFFFACC15),
                                    focusRequester = reviewsPillFocusRequester,
                                    onClick = {
                                        showReviewsView = !showReviewsView
                                        if (showReviewsView) {
                                            showMoreLikeThisView = false
                                            showRatingPicker = false
                                            showSeasonsPicker = false
                                        }
                                    }
                                )
                            }
                        }
                        if (prefs.getTraktAccessToken(activeProfile.email).isNotBlank()) {
                            item {
                                CyberPill(
                                    label = userTraktRating?.let { "★ $it/10" } ?: "★ Rate",
                                    active = showRatingPicker || userTraktRating != null,
                                    accent = Color(0xFFFACC15),
                                    focusRequester = ratePillFocusRequester,
                                    onClick = {
                                        showRatingPicker = !showRatingPicker
                                        if (showRatingPicker) {
                                            showReviewsView = false
                                            showMoreLikeThisView = false
                                            showSeasonsPicker = false
                                        }
                                    }
                                )
                            }
                        }
                        item {
                            CyberPill(
                                label = when {
                                    isWatched -> "✓ Watched"
                                    isTvShow && watchedSeasonsSet.isNotEmpty() -> "✓ ${watchedSeasonsSet.size}S Watched"
                                    isTvShow -> "Watched ▾"
                                    else -> "Watched"
                                },
                                active = isWatched || showSeasonsPicker || watchedSeasonsSet.isNotEmpty(),
                                accent = Color(0xFF4ADE80),
                                focusRequester = watchedPillFocusRequester,
                            onClick = {
                                if (isTvShow) {
                                    val opening = !showSeasonsPicker
                                    showSeasonsPicker = opening
                                    if (opening) {
                                        showRatingPicker = false
                                        if (showSeasonsList.isEmpty()) {
                                            val tok = prefs.getTraktAccessToken(activeProfile.email)
                                            val cid = prefs.getTraktClientId(activeProfile.email)
                                            if (cid.isNotBlank()) {
                                                isLoadingSeasons = true
                                                scope.launch {
                                                    val (seasons, completed) = YouTubeAndOAuth.fetchTraktShowSeasonsProgress(tok, cid, pick.title)
                                                    showSeasonsList = seasons
                                                    watchedSeasonsSet = completed
                                                    if (seasons.isNotEmpty() && completed.containsAll(seasons)) {
                                                        isWatched = true
                                                    }
                                                    isLoadingSeasons = false
                                                }
                                            }
                                        }
                                    }
                                    return@CyberPill
                                }
                                val traktTok = prefs.getTraktAccessToken(activeProfile.email)
                                val traktCid = prefs.getTraktClientId(activeProfile.email)
                                val norm = TvDataProviders.normalizeWatchTitle(pick.title)
                                if (isWatched) {
                                    prefs.unmarkTitleWatched(pick.title, activeProfile.email)
                                    val updatedTrakt = traktWatchedTitles.filterNot { TvDataProviders.normalizeWatchTitle(it) == norm }
                                    traktWatchedTitles = updatedTrakt
                                    prefs.setCachedTraktWatchedTitles(updatedTrakt, activeProfile.email)
                                    watchAgainPicks = watchAgainPicks.filterNot { TvDataProviders.normalizeWatchTitle(it.title) == norm }
                                    isWatched = false
                                    if (traktTok.isNotBlank() && traktCid.isNotBlank()) {
                                        scope.launch {
                                            YouTubeAndOAuth.syncTitleToTraktHistory(traktTok, traktCid, pick.title, pick.mediaType, remove = true)
                                        }
                                    }
                                } else {
                                    prefs.markTitleWatched(pick.title, activeProfile.email)
                                    prefs.removeTitleFromWatchlist(pick.title, activeProfile.email)
                                    watchLaterPicks = watchLaterPicks.filterNot { TvDataProviders.normalizeWatchTitle(it.title) == norm }
                                    val watchedPick = pick.copy(
                                        platform = effectivePlatform.ifBlank { "Watch Again" },
                                        actionPackage = effectivePackage,
                                        posterUrl = resolvedPoster,
                                        overview = resolvedOverview,
                                        reason = "Watched before • Rewatch anytime"
                                    )
                                    watchAgainPicks = (listOf(watchedPick) + watchAgainPicks)
                                        .distinctBy { TvDataProviders.normalizeWatchTitle(it.title) }
                                        .take(24)
                                    inWatchlist = false
                                    isWatched = true
                                    rawWatchNext = rawWatchNext.filterNot { TvDataProviders.normalizeWatchTitle(it.title) == norm }
                                    recomputeWithBlood(watchNext = rawWatchNext)
                                    if (traktTok.isNotBlank() && traktCid.isNotBlank()) {
                                        scope.launch {
                                            YouTubeAndOAuth.syncTitleToTraktHistory(traktTok, traktCid, pick.title, pick.mediaType, remove = false)
                                        }
                                    }
                                }
                            }
                        )
                        }
                        item {
                            CyberPill(
                                label = if (inWatchlist) "✓ Watchlist" else "+ Watch Later",
                                active = inWatchlist,
                                accent = Color(0xFFED1C24),
                                onClick = {
                                val enrichedPick = pick.copy(
                                    platform = effectivePlatform,
                                    actionPackage = effectivePackage,
                                    posterUrl = resolvedPoster,
                                    overview = resolvedOverview,
                                    accessType = effectiveAccessType.code
                                )
                                val traktTok = prefs.getTraktAccessToken(activeProfile.email)
                                val traktCid = prefs.getTraktClientId(activeProfile.email)
                                if (inWatchlist) {
                                    prefs.removeTitleFromWatchlist(pick.title, activeProfile.email)
                                    watchLaterPicks = watchLaterPicks.filterNot {
                                        TvDataProviders.normalizeWatchTitle(it.title) == TvDataProviders.normalizeWatchTitle(pick.title)
                                    }
                                    inWatchlist = false
                                    if (traktTok.isNotBlank() && traktCid.isNotBlank()) {
                                        scope.launch {
                                            YouTubeAndOAuth.syncTitleToTraktWatchlist(traktTok, traktCid, pick.title, pick.mediaType, remove = true)
                                        }
                                    }
                                } else {
                                    prefs.addTitleToWatchlist(enrichedPick, activeProfile.email)
                                    watchLaterPicks = (listOf(enrichedPick) + watchLaterPicks)
                                        .distinctBy { TvDataProviders.normalizeWatchTitle(it.title) }
                                    inWatchlist = true
                                    if (traktTok.isNotBlank() && traktCid.isNotBlank()) {
                                        scope.launch {
                                            YouTubeAndOAuth.syncTitleToTraktWatchlist(traktTok, traktCid, pick.title, pick.mediaType, remove = false)
                                        }
                                    }
                                }
                            }
                        )
                        }
                    }
                }
            }
        }
    }

    // Native Full-Screen Media3 ExoPlayer for Cast M3U8 & Indexed IPTV Channels
    activeIptvChannel?.let { playingChannel ->
        val channelPool = remember(iptvChannels, selectedIptvCountry, selectedIptvGroup) {
            val byCountry = if (selectedIptvCountry == IptvCountry.ALL) iptvChannels
            else iptvChannels.filter { it.countryCode.equals(selectedIptvCountry.code, ignoreCase = true) }
            if (selectedIptvGroup == IptvManager.ALL_GROUPS_FILTER) byCountry
            else byCountry.filter { it.group.equals(selectedIptvGroup, ignoreCase = true) }
        }.ifEmpty { listOf(playingChannel) }
        LiveStreamPlayerDialog(
            channel = playingChannel,
            allChannels = channelPool,
            theme = theme,
            onSwitchChannel = { nextCh -> activeIptvChannel = nextCh },
            onDismiss = { activeIptvChannel = null }
        )
    }

    // Standardized CallixModal: Long-Press App Options (Open, Pin, Clear Cache/Data, Uninstall)
    selectedAppForOptions?.let { app ->
        val modalOpenedAtMs = remember(app.packageName) { android.os.SystemClock.elapsedRealtime() }
        fun isAccidentalRelease(): Boolean = (android.os.SystemClock.elapsedRealtime() - modalOpenedAtMs) < UiConstants.MODAL_ACTION_RELEASE_GUARD_MS
        CallixModal(
            badge = "APP OPTIONS  •  ${app.category}",
            title = app.label,
            accent = theme.primaryGlow,
            onDismiss = { selectedAppForOptions = null },
            actions = {
                CyberPill(
                    label = "Close",
                    active = false,
                    accent = Color.White.copy(alpha = 0.3f),
                    onClick = { if (!isAccidentalRelease()) selectedAppForOptions = null }
                )
            }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = app.packageName,
                    color = TextMuted,
                    fontSize = 12.sp
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CyberPill(
                        label = "▶ Open App",
                        active = true,
                        accent = theme.primaryGlow,
                        onClick = {
                            if (isAccidentalRelease()) return@CyberPill
                            selectedAppForOptions = null
                            TvDataProviders.launchApp(context, prefs, app.packageName)
                            val updated = TvDataProviders.loadInstalledApps(context, prefs)
                            rawApps = updated
                            recomputeWithBlood(apps = updated)
                        }
                    )
                    CyberPill(
                        label = if (app.isPinned) "★ Unpin Favorite" else "☆ Pin to Favorites",
                        active = app.isPinned,
                        accent = theme.secondaryGlow,
                        onClick = {
                            if (isAccidentalRelease()) return@CyberPill
                            prefs.togglePinned(app.packageName)
                            val updated = TvDataProviders.loadInstalledApps(context, prefs)
                            rawApps = updated
                            recomputeWithBlood(apps = updated)
                            selectedAppForOptions = updated.firstOrNull { it.packageName == app.packageName }
                        }
                    )
                    CyberPill(
                        label = "🧹 Clear Cache / Data",
                        active = false,
                        accent = Color(0xFFFBBF24),
                        onClick = {
                            if (isAccidentalRelease()) return@CyberPill
                            selectedAppForOptions = null
                            runCatching {
                                context.startActivity(
                                    Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                        data = android.net.Uri.parse("package:${app.packageName}")
                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    }
                                )
                            }
                        }
                    )
                    CyberPill(
                        label = "🗑️ Uninstall",
                        active = false,
                        accent = Color(0xFFF87171),
                        onClick = {
                            if (isAccidentalRelease()) return@CyberPill
                            selectedAppForOptions = null
                            runCatching {
                                context.startActivity(
                                    Intent(Intent.ACTION_DELETE, android.net.Uri.parse("package:${app.packageName}")).apply {
                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    }
                                )
                            }
                        }
                    )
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
}
