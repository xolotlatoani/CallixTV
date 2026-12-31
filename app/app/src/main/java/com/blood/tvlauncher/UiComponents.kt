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
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import coil.request.ImageRequest
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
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

/**
 * Tracks the last focused tile/button per tab so closing any modal or returning from a menu
 * restores focus directly back to the exact item the user was on.
 */
internal class FocusMemory {
    var activeTabKey: String = "HUB"
    var suppressCapture: Boolean = false
    private val tabRequesters = mutableMapOf<String, FocusRequester>()

    fun record(requester: FocusRequester) {
        if (!suppressCapture) {
            tabRequesters[activeTabKey] = requester
        }
    }

    fun restore(tabKey: String = activeTabKey) {
        runCatching { tabRequesters[tabKey]?.requestFocus() }
    }
}

internal val LocalFocusMemory = androidx.compose.runtime.compositionLocalOf { FocusMemory() }
internal val LocalAppOptionsHandler = androidx.compose.runtime.compositionLocalOf<(InstalledApp) -> Unit> { {} }

/**
 * Standardized CallixTV glass modal shell used across Personal Brief, Profile, Phone Setup,
 * and Data Sources so every pop-up shares the same futuristic 10-foot TV visual language.
 */
@Composable
internal fun CallixModal(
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
internal fun CallixBouncingLoader(
    label: String = "Loading details...",
    accent: Color = Color(0xFF8AB4F8),
    modifier: Modifier = Modifier
) {
    val inf = rememberInfiniteTransition(label = "bouncingDots")
    val dot1 by inf.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 520, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "d1"
    )
    val dot2 by inf.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 520, delayMillis = 150, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "d2"
    )
    val dot3 by inf.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 520, delayMillis = 300, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "d3"
    )
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            listOf(dot1, dot2, dot3).forEach { v ->
                Box(
                    modifier = Modifier
                        .size((9f + v * 5f).dp)
                        .clip(CircleShape)
                        .background(accent.copy(alpha = 0.45f + v * 0.55f))
                )
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = label,
            color = Color(0xFFCBD5E1),
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
internal fun CallixShimmerBox(
    modifier: Modifier = Modifier,
    shape: RoundedCornerShape = RoundedCornerShape(14.dp),
    accent: Color = Color(0xFF8AB4F8)
) {
    val inf = rememberInfiniteTransition(label = "shimmer")
    val shift by inf.animateFloat(
        initialValue = -0.5f,
        targetValue = 1.5f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1350, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "shimmerShift"
    )
    Box(
        modifier = modifier
            .clip(shape)
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.05f),
                        accent.copy(alpha = 0.16f),
                        Color.White.copy(alpha = 0.05f)
                    ),
                    start = Offset(shift * 420f, 0f),
                    end = Offset((shift + 0.65f) * 420f, 160f)
                )
            )
            .border(1.dp, Color.White.copy(alpha = 0.08f), shape)
    )
}

@Composable
internal fun CallixShimmerCardRow(
    count: Int = 4,
    cardWidth: androidx.compose.ui.unit.Dp = 276.dp,
    cardHeight: androidx.compose.ui.unit.Dp = 164.dp,
    accent: Color = Color(0xFF8AB4F8)
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 44.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        items(count) {
            CallixShimmerBox(
                modifier = Modifier.width(cardWidth).height(cardHeight),
                shape = RoundedCornerShape(16.dp),
                accent = accent
            )
        }
    }
}

@Composable
internal fun CallixCrossfadeImage(
    url: String,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    alpha: Float = 1f,
    decodeWidthPx: Int = 540,
    decodeHeightPx: Int = 320
) {
    val ctx = LocalContext.current
    val req = remember(url, decodeWidthPx, decodeHeightPx) {
        ImageRequest.Builder(ctx)
            .data(url)
            .size(decodeWidthPx, decodeHeightPx)
            .precision(coil.size.Precision.INEXACT)
            .allowRgb565(true)
            .crossfade(150)
            .build()
    }
    AsyncImage(
        model = req,
        contentDescription = contentDescription,
        contentScale = contentScale,
        alpha = alpha,
        modifier = modifier
    )
}

@Composable
internal fun SectionTitle(title: String, subtitle: String, accent: Color) {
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
internal fun HudChip(text: String, accent: Color) {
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
internal fun CyberPill(
    label: String,
    active: Boolean,
    accent: Color,
    onClick: () -> Unit
) = CyberPill(
    label = label,
    active = active,
    accent = accent,
    focusRequester = null,
    onClick = onClick
)

@Composable
internal fun CyberPill(
    label: String,
    active: Boolean,
    accent: Color,
    focusRequester: FocusRequester?,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val focusMemory = LocalFocusMemory.current
    val focusReq = focusRequester ?: remember { FocusRequester() }
    val scale by animateFloatAsState(if (focused) 1.07f else 1f, animationSpec = tween(150, easing = FastOutSlowInEasing), label = "pillScale")
    Box(
        modifier = Modifier
            .focusRequester(focusReq)
            .graphicsLayer { scaleX = scale; scaleY = scale }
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
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) focusMemory.record(focusReq)
            }
            .focusable()
            .clickable { onClick() }
            .padding(horizontal = 15.dp, vertical = 8.dp)
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            fontWeight = if (active || focused) FontWeight.Bold else FontWeight.Medium,
            color = TextBright,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
internal fun MoviePickCard(
    pick: MoviePick,
    theme: LauncherTheme,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val focusMemory = LocalFocusMemory.current
    val focusReq = remember { FocusRequester() }
    val scale by animateFloatAsState(if (focused) 1.06f else 1f, animationSpec = tween(150, easing = FastOutSlowInEasing), label = "pickScale")
    val platformColor = platformAccentColor(pick.platform, theme.secondaryGlow)

    Box(
        modifier = modifier
            .focusRequester(focusReq)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .width(276.dp)
            .height(164.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(if (focused) GlassCardFocused else GlassCard)
            .border(
                width = if (focused) 2.5.dp else 1.dp,
                color = if (focused) Color.White else Color.White.copy(alpha = 0.14f),
                shape = RoundedCornerShape(16.dp)
            )
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) focusMemory.record(focusReq)
            }
            .focusable()
            .clickable { onClick() }
    ) {
        // Real HD movie/show thumbnail backdrop with smooth crossfade
        if (pick.posterUrl.isNotBlank()) {
            CallixCrossfadeImage(
                url = pick.posterUrl,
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
            val cardAccess = ContentAccessType.fromRaw(pick.accessType)
            val cardRentOrBuy = cardAccess.isRentOrBuy
            val cardAddOn = cardAccess == ContentAccessType.ADD_ON
            val cardExtraSub = cardAccess == ContentAccessType.EXTRA_SUB
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f, fill = false),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .clip(RoundedCornerShape(6.dp))
                            .background(platformColor.copy(alpha = 0.85f))
                            .padding(horizontal = 7.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = pick.platform.uppercase(),
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White,
                            letterSpacing = 0.5.sp,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (cardRentOrBuy || cardAddOn || cardExtraSub) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(
                                    when {
                                        cardAddOn -> Color(0xFFF59E0B).copy(alpha = 0.92f)
                                        cardExtraSub -> Color(0xFF7C3AED).copy(alpha = 0.90f)
                                        else -> Color(0xFFD97706).copy(alpha = 0.92f)
                                    }
                                )
                                .padding(horizontal = 7.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = when {
                                    cardAddOn -> "➕ ADD-ON"
                                    cardExtraSub -> "EXTRA SUB"
                                    else -> "💲 RENT/BUY"
                                },
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White,
                                letterSpacing = 0.5.sp,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.width(6.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color.Black.copy(alpha = 0.65f))
                        .padding(horizontal = 7.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = "${pick.matchPct}% MATCH",
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color(0xFF4ADE80),
                        letterSpacing = 0.5.sp,
                        maxLines = 1,
                        softWrap = false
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

internal fun platformAccentColor(platform: String, fallback: Color): Color {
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
internal fun RichInsightWidget(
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
    val scale by animateFloatAsState(if (focused) 1.06f else 1f, animationSpec = tween(150, easing = FastOutSlowInEasing), label = "widgetScale")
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
            .graphicsLayer { scaleX = scale; scaleY = scale }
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
internal fun InsightCardTile(card: InsightCard, theme: LauncherTheme, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.05f else 1f, animationSpec = tween(150, easing = FastOutSlowInEasing), label = "insightScale")
    Column(
        modifier = Modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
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
internal fun WatchNextCard(
    item: WatchNextItem,
    appBanner: Drawable?,
    theme: LauncherTheme,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.05f else 1f, animationSpec = tween(150, easing = FastOutSlowInEasing), label = "wnScale")
    val fallbackBmp = remember(item.appPackage) { appBanner?.toSafeBitmap() }
    Column(
        modifier = Modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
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
                CallixCrossfadeImage(
                    url = item.posterUri,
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

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun AppTile(
    app: InstalledApp,
    theme: LauncherTheme,
    pinMode: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    var longPressHandled by remember { mutableStateOf(false) }
    var lastLongPressMs by remember { mutableLongStateOf(0L) }
    val focusMemory = LocalFocusMemory.current
    val onAppOptions = LocalAppOptionsHandler.current
    val focusReq = remember { FocusRequester() }
    val scale by animateFloatAsState(if (focused) 1.06f else 1f, animationSpec = tween(150, easing = FastOutSlowInEasing), label = "appScale")
    val bitmap = remember(app.packageName) { (app.banner ?: app.icon)?.toSafeBitmap() }

    Box(
        modifier = modifier
            .focusRequester(focusReq)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .height(114.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(if (focused) GlassCardFocused else GlassCard)
            .border(
                width = if (focused) 2.5.dp else 1.dp,
                color = if (focused) Color.White else if (app.isPinned) theme.primaryGlow.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.10f),
                shape = RoundedCornerShape(16.dp)
            )
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) focusMemory.record(focusReq)
            }
            .onPreviewKeyEvent { ev ->
                val native = ev.nativeKeyEvent
                val isSelectKey = native.keyCode == android.view.KeyEvent.KEYCODE_DPAD_CENTER ||
                    native.keyCode == android.view.KeyEvent.KEYCODE_ENTER ||
                    native.keyCode == android.view.KeyEvent.KEYCODE_NUMPAD_ENTER
                when {
                    native.action == android.view.KeyEvent.ACTION_DOWN && native.keyCode == android.view.KeyEvent.KEYCODE_MENU -> {
                        lastLongPressMs = android.os.SystemClock.elapsedRealtime()
                        onAppOptions(app)
                        true
                    }
                    native.action == android.view.KeyEvent.ACTION_DOWN && isSelectKey && (native.isLongPress || native.repeatCount >= 1) -> {
                        if (!longPressHandled) {
                            longPressHandled = true
                            lastLongPressMs = android.os.SystemClock.elapsedRealtime()
                            onAppOptions(app)
                        }
                        true
                    }
                    native.action == android.view.KeyEvent.ACTION_UP && isSelectKey && longPressHandled -> {
                        longPressHandled = false
                        true
                    }
                    else -> false
                }
            }
            .focusable()
            .combinedClickable(
                onClick = {
                    val now = android.os.SystemClock.elapsedRealtime()
                    if (!longPressHandled && (now - lastLongPressMs) > UiConstants.LONG_PRESS_CLICK_COOLDOWN_MS) onClick()
                },
                onLongClick = {
                    longPressHandled = true
                    lastLongPressMs = android.os.SystemClock.elapsedRealtime()
                    onAppOptions(app)
                }
            )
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
internal fun CozyWeatherBackground(
    weather: WeatherInfo,
    hour: Int,
    theme: LauncherTheme,
    backgroundMode: BackgroundMode = BackgroundMode.LIVE_WEATHER,
    aiVibeHint: String = "",
    paused: Boolean = false
) {
    val cond = weather.condition.lowercase(Locale.US)
    val vibeLower = aiVibeHint.lowercase(Locale.US)
    val isNight = hour < 6 || hour >= 19
    val isGoldenHour = hour in 16..18 || hour in 6..8

    // Rotate cozy weather scene variation on launch and every 45 seconds so the atmosphere evolves gently
    var sceneVariant by remember { mutableIntStateOf((System.currentTimeMillis() / 45_000L % 4L).toInt()) }
    LaunchedEffect(paused) {
        if (paused) return@LaunchedEffect
        while (true) {
            delay(45_000L)
            sceneVariant = (sceneVariant + 1) % 4
        }
    }

    val driftState = if (paused) {
        remember { mutableStateOf(0.25f) }
    } else {
        val infinite = rememberInfiniteTransition(label = "cozyWeather")
        infinite.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 18000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "weatherDrift"
        )
    }
    val breatheState = if (paused) {
        remember { mutableStateOf(1.0f) }
    } else {
        val infinite = rememberInfiniteTransition(label = "cozyBreathe")
        infinite.animateFloat(
            initialValue = 0.85f,
            targetValue = 1.15f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 6500, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "hearthBreathe"
        )
    }

    val (rawSkyTop, rawSkyMid, rawSkyBottom, rawWarmGlow) = when (backgroundMode) {
        BackgroundMode.DEEP_MINIMAL -> listOf(Color(0xFF070A12), Color(0xFF0B101C), Color(0xFF06080E), theme.primaryGlow)
        BackgroundMode.COZY_HEARTH -> listOf(Color(0xFF1A1012), Color(0xFF281714), Color(0xFF140B0A), Color(0xFFFF9A4A))
        BackgroundMode.AURORA_NIGHT -> listOf(Color(0xFF07131E), Color(0xFF0D2430), Color(0xFF080E16), Color(0xFF5EEAD4))
        BackgroundMode.AI_VIBE -> when {
            vibeLower.contains("sci-fi") || vibeLower.contains("cyber") || vibeLower.contains("space") ->
                listOf(Color(0xFF0A1024), Color(0xFF141E3D), Color(0xFF090C18), Color(0xFF38BDF8))
            vibeLower.contains("thriller") || vibeLower.contains("noir") || vibeLower.contains("mystery") ->
                listOf(Color(0xFF140C1E), Color(0xFF231533), Color(0xFF0D0A14), Color(0xFFC084FC))
            vibeLower.contains("comedy") || vibeLower.contains("family") || vibeLower.contains("cozy") ->
                listOf(Color(0xFF1B1522), Color(0xFF2A1F28), Color(0xFF120E14), Color(0xFFFFB86C))
            else ->
                listOf(Color(0xFF101326), Color(0xFF1B1E38), Color(0xFF0B0D18), Color(0xFFC084FC))
        }
        BackgroundMode.LIVE_WEATHER -> when {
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
            .graphicsLayer()
            .background(Brush.verticalGradient(listOf(skyTop, skyMid, skyBottom)))
    ) {
        val drift = driftState.value
        val breathe = breatheState.value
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

        // Distinct live weather or ambient scene elements clearly readable from the couch
        when (backgroundMode) {
            BackgroundMode.DEEP_MINIMAL -> Unit
            BackgroundMode.COZY_HEARTH -> {
                // Extra warm rising embers across the lower hearth
                for (e in 0 until 24) {
                    val ex = w * (0.15f + (e * 0.037f) % 0.70f) + kotlin.math.sin((drift * 6.28f + e).toDouble()).toFloat() * 34f
                    val ey = h * (1.0f - ((drift * 1.4f + e * 0.07f) % 0.85f))
                    drawCircle(
                        color = Color(0xFFFFB26B).copy(alpha = 0.42f),
                        radius = 2.0f + (e % 3) * 1.2f,
                        center = Offset(ex.coerceIn(0f, w), ey)
                    )
                }
            }
            BackgroundMode.AURORA_NIGHT -> {
                // Flowing northern lights ribbons + twinkling stars
                for (r in 0 until 4) {
                    val rx = ((drift * 0.6f + r * 0.27f) % 1f) * (w * 1.4f) - w * 0.2f
                    val ry = h * (0.16f + r * 0.10f)
                    val ribbonColor = if (r % 2 == 0) Color(0x4A34D399) else Color(0x44818CF8)
                    drawOval(
                        brush = Brush.radialGradient(
                            colors = listOf(ribbonColor, Color.Transparent),
                            center = Offset(rx, ry),
                            radius = w * 0.36f
                        ),
                        topLeft = Offset(rx - w * 0.36f, ry - h * 0.14f),
                        size = androidx.compose.ui.geometry.Size(w * 0.72f, h * 0.28f)
                    )
                }
                for (i in 0 until 36) {
                    val x = ((i * 83f + sceneVariant * 53f) % w)
                    val y = ((i * 47f + sceneVariant * 29f) % (h * 0.58f))
                    val twinkle = 0.35f + 0.45f * kotlin.math.abs(kotlin.math.sin((drift * 6.28f + i * 0.9f).toDouble()).toFloat())
                    drawCircle(color = Color.White.copy(alpha = twinkle), radius = 1.5f + (i % 3) * 0.8f, center = Offset(x, y))
                }
            }
            BackgroundMode.AI_VIBE -> {
                // Flowing AI neural aura orbs matched to Gemini's viewer archetype & tonight vibe
                for (k in 0 until 5) {
                    val ox = ((drift * 0.5f + k * 0.22f) % 1f) * (w * 1.3f) - w * 0.15f
                    val oy = h * (0.20f + (k % 3) * 0.22f)
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(warmGlow.copy(alpha = 0.24f), Color.Transparent),
                            center = Offset(ox, oy),
                            radius = w * 0.26f
                        ),
                        radius = w * 0.26f,
                        center = Offset(ox, oy)
                    )
                }
            }
            BackgroundMode.LIVE_WEATHER -> when {
            cond.contains("fog") || cond.contains("mist") || cond.contains("haze") -> {
                // Soft hazy moon/sun halo diffused through mist
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0x55E2EEFF), Color(0x22C5D8F5), Color.Transparent),
                        center = Offset(w * skyGlowX, h * 0.18f),
                        radius = w * 0.24f
                    ),
                    radius = w * 0.24f,
                    center = Offset(w * skyGlowX, h * 0.18f)
                )
                // Layered horizontal drifting fog/mist banks across mid & lower screen
                for (i in 0 until 8) {
                    val shift = ((drift * (0.7f + (i % 3) * 0.25f) + i * 0.17f + sceneVariant * 0.11f) % 1f) * (w * 1.6f) - w * 0.3f
                    val cy = h * (0.24f + i * 0.095f)
                    val rx = w * (0.38f + (i % 3) * 0.10f)
                    val ry = h * (0.14f + (i % 2) * 0.06f)
                    drawOval(
                        brush = Brush.radialGradient(
                            colors = listOf(Color(0x4ADCE8FA), Color(0x1EC8DAEE), Color.Transparent),
                            center = Offset(shift, cy),
                            radius = rx
                        ),
                        topLeft = Offset(shift - rx, cy - ry),
                        size = androidx.compose.ui.geometry.Size(rx * 2f, ry * 2f)
                    )
                }
            }
            cond.contains("rain") || cond.contains("shower") || cond.contains("thunder") -> {
                // Dark raincloud canopy at top + crisp angled rain streaks
                for (c in 0 until 5) {
                    val cx = ((drift * 0.5f + c * 0.23f) % 1f) * (w * 1.4f) - w * 0.2f
                    drawOval(
                        brush = Brush.radialGradient(
                            colors = listOf(Color(0x3694B4DB), Color.Transparent),
                            center = Offset(cx, h * 0.10f),
                            radius = w * 0.28f
                        ),
                        topLeft = Offset(cx - w * 0.28f, -h * 0.06f),
                        size = androidx.compose.ui.geometry.Size(w * 0.56f, h * 0.28f)
                    )
                }
                for (i in 0 until 56) {
                    val x = ((i * 59f + sceneVariant * 41f) % w)
                    val y = (((drift * 3.4f + i * 0.053f) % 1f) * h)
                    drawLine(
                        color = Color(0x6AB8D8FF),
                        start = Offset(x, y),
                        end = Offset(x - 12f, y + 32f),
                        strokeWidth = 2.1f
                    )
                }
            }
            cond.contains("snow") || cond.contains("flurr") || cond.contains("ice") -> {
                for (i in 0 until 50) {
                    val x = ((i * 71f + sceneVariant * 37f + kotlin.math.sin((drift * 6.28f + i).toDouble()).toFloat() * 24f) % w)
                    val y = (((drift * 1.3f + i * 0.067f) % 1f) * h)
                    drawCircle(
                        color = Color(0x8AEBF4FF),
                        radius = 2.8f + (i % 4) * 1.3f,
                        center = Offset(x.coerceIn(0f, w), y)
                    )
                }
            }
            cond.contains("cloud") || cond.contains("overcast") -> {
                // Soft glowing moon/sun peeking behind drifting cloud banks
                drawCircle(
                    color = if (isNight) Color(0x66E8F0FF) else Color(0x66FFE299),
                    radius = w * 0.032f,
                    center = Offset(w * skyGlowX, h * 0.16f)
                )
                for (i in 0 until 7) {
                    val shift = ((drift * 0.65f + i * 0.18f + sceneVariant * 0.13f) % 1f) * (w * 1.5f) - w * 0.25f
                    val cy = h * (0.14f + (i % 4) * 0.12f)
                    val rx = w * (0.30f + (i % 3) * 0.08f)
                    val ry = h * (0.11f + (i % 2) * 0.05f)
                    drawOval(
                        brush = Brush.radialGradient(
                            colors = listOf(Color(0x44DAE6F8), Color(0x18B8CBE8), Color.Transparent),
                            center = Offset(shift, cy),
                            radius = rx
                        ),
                        topLeft = Offset(shift - rx, cy - ry),
                        size = androidx.compose.ui.geometry.Size(rx * 2f, ry * 2f)
                    )
                }
            }
            isNight -> {
                // Clear starry night with visible moon & soft halo
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0x55E8F0FF), Color(0x18A5C8FF), Color.Transparent),
                        center = Offset(w * skyGlowX, h * 0.16f),
                        radius = w * 0.16f
                    ),
                    radius = w * 0.16f,
                    center = Offset(w * skyGlowX, h * 0.16f)
                )
                drawCircle(
                    color = Color(0xDDF4F8FF),
                    radius = w * 0.026f,
                    center = Offset(w * skyGlowX, h * 0.16f)
                )
                for (i in 0 until 40) {
                    val x = ((i * 83f + sceneVariant * 53f) % w)
                    val y = ((i * 47f + sceneVariant * 29f) % (h * 0.58f))
                    val twinkle = 0.35f + 0.45f * kotlin.math.abs(kotlin.math.sin((drift * 6.28f + i * 0.9f).toDouble()).toFloat())
                    drawCircle(
                        color = Color.White.copy(alpha = twinkle),
                        radius = 1.5f + (i % 3) * 0.9f,
                        center = Offset(x, y)
                    )
                }
            }
            else -> {
                // Sunny / Clear daytime golden sun glow
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0x77FFE099), Color(0x28FFB86C), Color.Transparent),
                        center = Offset(w * skyGlowX, h * 0.15f),
                        radius = w * 0.32f
                    ),
                    radius = w * 0.32f,
                    center = Offset(w * skyGlowX, h * 0.15f)
                )
            }
        }
        }
    }
}

@Composable
internal fun QrCodeBox(content: String, sizeDp: Int = 160) {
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

internal fun Drawable.toSafeBitmap(): Bitmap? = runCatching {
    if (this is BitmapDrawable && bitmap != null) return bitmap
    val w = intrinsicWidth.coerceIn(64, 320)
    val h = intrinsicHeight.coerceIn(64, 180)
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    setBounds(0, 0, canvas.width, canvas.height)
    draw(canvas)
    bmp
}.getOrNull()



