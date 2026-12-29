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


@Composable
internal fun DiscoverTabContent(
    homeState: HomeUiState,
    allApps: List<InstalledApp>,
    theme: LauncherTheme,
    listState: androidx.compose.foundation.lazy.LazyListState = rememberLazyListState(),
    scrollToTopSignal: Long,
    watchedNormalized: Set<String> = emptySet(),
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
    fun canonicalMood(raw: String): String = when (raw.trim().lowercase(Locale.US)) {
        "science-fiction", "science fiction", "sci-fi & fantasy", "scifi" -> "Sci-Fi"
        "action & adventure" -> "Action"
        else -> raw.trim().replaceFirstChar { it.uppercase() }
    }

    fun canonicalPlatform(raw: String): String = when (raw.trim().lowercase(Locale.US)) {
        "max", "hbo max", "hbo" -> "HBO Max"
        "peacock", "peacock tv", "peacock premium" -> "Peacock TV"
        "prime", "prime video", "amazon prime", "amazon prime video", "amazon video" -> "Prime Video"
        "apple tv", "apple tv+" -> "Apple TV+"
        "disney", "disney+", "disney plus" -> "Disney+"
        "paramount", "paramount+", "paramount plus" -> "Paramount+"
        else -> raw.trim()
    }

    // Dynamic watch-based mood pills + expandable "+ More" hardcoded genre catalog (canonicalized so no duplicates!)
    var showMoreGenres by remember { mutableStateOf(false) }
    val hardcodedExtraGenres = listOf("Sci-Fi", "Thriller", "Anime", "Action", "Comedy", "Drama", "Horror", "Documentary", "Mystery", "Fantasy", "Crime", "Family", "Adventure")
    val personalMoods = remember(homeState.moviePicks) {
        val fromWatched = homeState.moviePicks
            .map { canonicalMood(it.genre.substringBefore(" /").substringBefore(",").trim()) }
            .filter { it.length in 3..15 && !it.equals("Movie", true) && !it.equals("Series", true) && !it.equals("TV Series", true) }
            .groupingBy { it }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
            .map { it.key }
            .take(UiConstants.DISCOVER_MAX_PERSONAL_MOODS)
        val defaults = listOf("Sci-Fi", "Thriller", "Action", "Comedy", "Drama")
        (listOf(UiConstants.DISCOVER_ALL_FILTER) + (fromWatched + defaults).distinctBy { it.lowercase(Locale.US) }.take(UiConstants.DISCOVER_MAX_PERSONAL_MOODS))
    }
    val visibleMoods = if (showMoreGenres) {
        (personalMoods + hardcodedExtraGenres).distinctBy { it.lowercase(Locale.US) }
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
            val aiFromHome = if (selectedMood == UiConstants.DISCOVER_ALL_FILTER) {
                homeState.moviePicks.filter { it.reason.startsWith(UiConstants.AI_REASON_BADGE_PREFIX) }
            } else {
                emptyList()
            }
            (liveSearchResults + aiFromHome).distinctBy { "${it.mediaType}:${it.title.lowercase(Locale.US)}" }
        } else {
            homeState.moviePicks
        }
    }
    val availablePlatforms = remember(sourceCatalog) {
        listOf(UiConstants.DISCOVER_ALL_FILTER) + sourceCatalog
            .map { canonicalPlatform(it.platform) }
            .filter { it.isNotBlank() }
            .distinctBy { it.lowercase(Locale.US) }
    }
    val filteredCatalog = remember(sourceCatalog, selectedMood, selectedPlatform, q, watchedNormalized) {
        sourceCatalog.filter { p ->
            // Exclude already-watched titles (local + Trakt.tv) from recommendations unless explicitly searching
            val notAlreadyWatched = q.isNotBlank() || !watchedNormalized.contains(TvDataProviders.normalizeWatchTitle(p.title))
            val moodOk = liveSearchResults.isNotEmpty() || selectedMood == UiConstants.DISCOVER_ALL_FILTER ||
                p.genre.contains(selectedMood, ignoreCase = true) ||
                (selectedMood.equals("Sci-Fi", true) && p.genre.contains("Science", ignoreCase = true)) ||
                p.reason.contains(selectedMood, ignoreCase = true) ||
                (selectedMood == "Thriller" && p.genre.contains("Mystery", ignoreCase = true))
            val platOk = selectedPlatform == UiConstants.DISCOVER_ALL_FILTER ||
                canonicalPlatform(p.platform).equals(canonicalPlatform(selectedPlatform), ignoreCase = true)
            val textOk = q.isBlank() || liveSearchResults.isNotEmpty() ||
                p.title.contains(q, ignoreCase = true) ||
                p.genre.contains(q, ignoreCase = true) ||
                p.platform.contains(q, ignoreCase = true)
            notAlreadyWatched && moodOk && platOk && textOk
        }
    }

    val aiTagged = filteredCatalog.filter { it.reason.startsWith(UiConstants.AI_REASON_BADGE_PREFIX) }
    val aiMovies = remember(aiTagged) { aiTagged.filter { MediaKind.isMovie(it.mediaType) }.shuffled() }
    val aiShows = remember(aiTagged) { aiTagged.filter { !MediaKind.isMovie(it.mediaType) }.shuffled() }
    val aiTitles = remember(aiTagged) { aiTagged.map { it.title.lowercase(Locale.US) }.toSet() }
    val movies = filteredCatalog.filter { MediaKind.isMovie(it.mediaType) && !aiTitles.contains(it.title.lowercase(Locale.US)) }
    val shows = filteredCatalog.filter { !MediaKind.isMovie(it.mediaType) && !aiTitles.contains(it.title.lowercase(Locale.US)) }
    var showSearchDialog by remember { mutableStateOf(false) }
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

        // Shimmer Skeleton Row while Discover is loading fresh catalog/AI picks (zero blank flash!)
        if (isSearching && aiMovies.isEmpty() && movies.isEmpty() && shows.isEmpty()) {
            item {
                Box(modifier = Modifier.padding(horizontal = 44.dp)) {
                    SectionTitle(
                        title = "Curating Your Streaming Picks...",
                        subtitle = "Matching titles included on your installed apps",
                        accent = theme.primaryGlow
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                CallixShimmerCardRow(count = 4, accent = theme.primaryGlow)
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
                    items(aiMovies, key = { "aim_${it.title}" }) { pick ->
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
                    items(aiShows, key = { "ais_${it.title}" }) { pick ->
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
                    items(movies, key = { "catm_${it.title}" }) { pick ->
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
                    items(shows, key = { "cats_${it.title}" }) { pick ->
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

