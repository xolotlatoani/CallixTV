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
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.ui.graphics.graphicsLayer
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
internal fun TopHudBar(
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
                    .graphicsLayer { scaleX = searchScale; scaleY = searchScale }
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
                    .graphicsLayer { scaleX = avatarScale; scaleY = avatarScale }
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
internal fun StockTabItem(
    label: String,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.06f else 1f, animationSpec = tween(150, easing = FastOutSlowInEasing), label = "tabScale")
    Column(
        modifier = Modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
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
internal fun HubTabContent(
    homeState: HomeUiState,
    becauseYouWatchedTitle: String,
    becauseYouWatchedPicks: List<MoviePick>,
    watchLaterPicks: List<MoviePick>,
    watchAgainPicks: List<MoviePick>,
    hasTraktLinked: Boolean,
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
    listState: androidx.compose.foundation.lazy.LazyListState = rememberLazyListState(),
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
                    val scale by animateFloatAsState(if (focused) 1.06f else 1f, animationSpec = tween(150, easing = FastOutSlowInEasing), label = "profScale")
                    Row(
                        modifier = Modifier
                            .graphicsLayer { scaleX = scale; scaleY = scale }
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
            val aiBriefs = homeState.insights.filter { it.tag.contains(UiConstants.AI_REASON_BADGE_PREFIX) }
            val activeAiBrief = if (aiBriefs.isNotEmpty()) aiBriefs[safeIdx % aiBriefs.size] else null
            val heroScale by animateFloatAsState(if (heroFocused) 1.015f else 1f, animationSpec = tween(160, easing = FastOutSlowInEasing), label = "heroScale")

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 44.dp)
                    .graphicsLayer { scaleX = heroScale; scaleY = heroScale }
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
                    CallixCrossfadeImage(
                        url = heroPoster,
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
                        if (calendarEvents.isNotEmpty()) {
                            Text(
                                text = "Next: ${calendarEvents[0].title} (${calendarEvents[0].timeLabel})",
                                color = TextMuted,
                                fontSize = 12.sp,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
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
                                    text = whyLine.removePrefix("${UiConstants.AI_REASON_BADGE_PREFIX} • ").trim(),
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

        // 3a. Watch Later / Trakt Watchlist Rail (two-way synced with Trakt.tv!)
        if (watchLaterPicks.isNotEmpty()) {
            item {
                Box(modifier = Modifier.padding(horizontal = 44.dp)) {
                    SectionTitle(
                        title = "Watch Later",
                        subtitle = if (hasTraktLinked) {
                            "${watchLaterPicks.size} saved • Two-way synced with Trakt.tv"
                        } else {
                            "${watchLaterPicks.size} saved to watch later"
                        },
                        accent = Color(0xFFED1C24)
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 44.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    items(watchLaterPicks, key = { "wl_${it.mediaType}_${it.title}" }) { pick ->
                        MoviePickCard(pick = pick, theme = theme, onClick = { onLaunchPick(pick) })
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

        // 4b. Watch Again Rail (Local watched history enhanced with Trakt.tv!)
        if (watchAgainPicks.isNotEmpty()) {
            item {
                Box(modifier = Modifier.padding(horizontal = 44.dp)) {
                    SectionTitle(
                        title = "Watch Again",
                        subtitle = if (hasTraktLinked) {
                            "${watchAgainPicks.size} favorites from your local history & Trakt.tv"
                        } else {
                            "${watchAgainPicks.size} titles from your local watch history"
                        },
                        accent = Color(0xFF4ADE80)
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 44.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    items(watchAgainPicks, key = { "wa_${it.mediaType}_${it.title}" }) { pick ->
                        MoviePickCard(pick = pick, theme = theme, onClick = { onLaunchPick(pick) })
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
                homeState.insights.filterNot { it.tag.contains(UiConstants.AI_REASON_BADGE_PREFIX) }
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


