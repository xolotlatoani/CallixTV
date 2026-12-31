package com.blood.tvlauncher

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

private const val SPORTS_GRID_COLUMNS = 2
private const val IPTV_GRID_COLUMNS = 3

@Composable
internal fun SportsTabContent(
    mode: LiveHubMode,
    onSelectMode: (LiveHubMode) -> Unit,
    events: List<SportsEvent>,
    isLoading: Boolean,
    selectedCategory: SportCategory,
    selectedTimeFilter: SportsTimeFilter,
    iptvChannels: List<IptvChannel>,
    iptvPlaylistCount: Int,
    isIptvIndexing: Boolean,
    selectedIptvCountry: IptvCountry,
    selectedIptvGroup: String,
    theme: LauncherTheme,
    listState: LazyListState = rememberLazyListState(),
    scrollToTopSignal: Long,
    onSelectCategory: (SportCategory) -> Unit,
    onSelectTimeFilter: (SportsTimeFilter) -> Unit,
    onRefresh: () -> Unit,
    onLaunchEvent: (SportsEvent) -> Unit,
    onSelectIptvCountry: (IptvCountry) -> Unit,
    onSelectIptvGroup: (String) -> Unit,
    onReindexIptv: () -> Unit,
    onOpenPhoneCastModal: () -> Unit,
    onPlayIptvChannel: (IptvChannel) -> Unit
) {
    LaunchedEffect(scrollToTopSignal) {
        if (scrollToTopSignal > 0L) listState.animateScrollToItem(0)
    }

    val filteredEvents = remember(events, selectedCategory, selectedTimeFilter) {
        events.filter { ev ->
            val catOk = selectedCategory == SportCategory.ALL || ev.category == selectedCategory
            val timeOk = when (selectedTimeFilter) {
                SportsTimeFilter.ALL -> true
                SportsTimeFilter.LIVE_ONLY -> ev.status == SportsEventStatus.LIVE
                SportsTimeFilter.UPCOMING -> ev.status == SportsEventStatus.UPCOMING
            }
            catOk && timeOk
        }
    }

    val liveEvents = remember(filteredEvents) { filteredEvents.filter { it.status == SportsEventStatus.LIVE } }
    val upcomingEvents = remember(filteredEvents) { filteredEvents.filter { it.status == SportsEventStatus.UPCOMING } }
    val finalEvents = remember(filteredEvents) { filteredEvents.filter { it.status == SportsEventStatus.FINAL } }

    val countryFilteredIptv = remember(iptvChannels, selectedIptvCountry) {
        if (selectedIptvCountry == IptvCountry.ALL) iptvChannels
        else iptvChannels.filter { it.countryCode.equals(selectedIptvCountry.code, ignoreCase = true) }
    }
    val iptvGroups = remember(countryFilteredIptv) {
        val counts = countryFilteredIptv.groupingBy { it.group }.eachCount()
        val topGroups = counts.entries
            .sortedWith(
                compareByDescending<Map.Entry<String, Int>> { it.key == IptvChannel.CAST_GROUP }
                    .thenByDescending { it.value }
            )
            .map { it.key }
            .take(12)
        listOf(IptvManager.ALL_GROUPS_FILTER) + topGroups
    }
    val filteredIptv = remember(countryFilteredIptv, selectedIptvGroup) {
        if (selectedIptvGroup == IptvManager.ALL_GROUPS_FILTER) countryFilteredIptv
        else countryFilteredIptv.filter { it.group.equals(selectedIptvGroup, ignoreCase = true) }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 8.dp, bottom = 36.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        // Mode Switcher + Filter Control Bar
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
                // Mode Toggle Row: Live Sports vs Live Streams / IPTV
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        for (m in LiveHubMode.entries) {
                            CyberPill(
                                label = m.displayName,
                                active = mode == m,
                                accent = theme.primaryGlow,
                                onClick = { onSelectMode(m) }
                            )
                        }
                    }
                    CyberPill(
                        label = "📡 Cast M3U8 / Add Playlist",
                        active = false,
                        accent = Color(0xFF22C55E),
                        onClick = onOpenPhoneCastModal
                    )
                }

                if (mode == LiveHubMode.SPORTS) {
                    // Row 1: Sport category filters
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(SportCategory.entries) { category ->
                            CyberPill(
                                label = "${category.icon} ${category.displayName}",
                                active = selectedCategory == category,
                                accent = theme.primaryGlow,
                                onClick = { onSelectCategory(category) }
                            )
                        }
                    }
                    // Row 2: Live / Upcoming filter + Refresh + Installed-App-Only indicator
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            for (tf in SportsTimeFilter.entries) {
                                val label = when (tf) {
                                    SportsTimeFilter.LIVE_ONLY -> "🔴 ${tf.displayName} (${liveEvents.size})"
                                    else -> tf.displayName
                                }
                                CyberPill(
                                    label = label,
                                    active = selectedTimeFilter == tf,
                                    accent = if (tf == SportsTimeFilter.LIVE_ONLY) Color(0xFFEF4444) else theme.secondaryGlow,
                                    onClick = { onSelectTimeFilter(tf) }
                                )
                            }
                            CyberPill(
                                label = if (isLoading) "Refreshing..." else "↻ Refresh",
                                active = false,
                                accent = theme.primaryGlow,
                                onClick = onRefresh
                            )
                        }
                        Text(
                            text = "Installed apps only • ${filteredEvents.size} matches",
                            color = TextMuted,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                } else {
                    // Row 1: Country Filter Pills (Mexico, US, Spain, UK, Canada, All)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(IptvCountry.entries) { country ->
                            CyberPill(
                                label = "${country.flag} ${country.displayName}",
                                active = selectedIptvCountry == country,
                                accent = Color(0xFF22C55E),
                                onClick = { onSelectIptvCountry(country) }
                            )
                        }
                    }
                    // Row 2: Dynamic Group Filters for selected country
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(iptvGroups) { grp ->
                            CyberPill(
                                label = grp,
                                active = selectedIptvGroup == grp,
                                accent = theme.secondaryGlow,
                                onClick = { onSelectIptvGroup(grp) }
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CyberPill(
                            label = if (isIptvIndexing) "Indexing Playlists..." else "↻ Re-Index $iptvPlaylistCount Playlists",
                            active = false,
                            accent = theme.primaryGlow,
                            onClick = onReindexIptv
                        )
                        Text(
                            text = "Native ExoPlayer HLS • ${filteredIptv.size} channels indexed",
                            color = TextMuted,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }

        if (mode == LiveHubMode.IPTV_STREAMS) {
            if (isIptvIndexing && iptvChannels.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 48.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CallixBouncingLoader(
                            label = "Auto-indexing M3U8 playlists...",
                            accent = theme.primaryGlow
                        )
                    }
                }
            } else if (filteredIptv.isEmpty()) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 44.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(GlassCard)
                            .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(18.dp))
                            .padding(24.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text("No channels indexed yet", color = TextBright, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        Text(
                            text = "Tap 'Cast M3U8 / Add Playlist' above to paste a live .m3u8 link or .m3u playlist URL from your phone.",
                            color = TextMuted,
                            fontSize = 12.5.sp
                        )
                    }
                }
            } else {
                val rows = filteredIptv.chunked(IPTV_GRID_COLUMNS)
                items(
                    items = rows,
                    key = { row -> row.firstOrNull()?.id ?: row.hashCode() },
                    contentType = { "iptv_row" }
                ) { rowChannels ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 44.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        for (ch in rowChannels) {
                            IptvChannelCard(
                                channel = ch,
                                theme = theme,
                                modifier = Modifier.weight(1f),
                                onClick = { onPlayIptvChannel(ch) }
                            )
                        }
                        repeat(IPTV_GRID_COLUMNS - rowChannels.size) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        } else if (isLoading && events.isEmpty()) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 48.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CallixBouncingLoader(
                        label = "Checking live games across your installed sports apps...",
                        accent = theme.primaryGlow
                    )
                }
            }
        } else if (filteredEvents.isEmpty()) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 44.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(GlassCard)
                        .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(18.dp))
                        .padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "No matching games on your installed apps right now",
                        color = TextBright,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "CallixTV only shows live & upcoming matches carried by streaming apps installed on this TV. Try switching to All Sports or All Matches.",
                        color = TextMuted,
                        fontSize = 12.5.sp
                    )
                }
            }
        } else {
            if (liveEvents.isNotEmpty()) {
                item {
                    Box(modifier = Modifier.padding(horizontal = 44.dp)) {
                        SectionTitle(
                            title = "Live Now",
                            subtitle = "${liveEvents.size} active on your apps",
                            accent = Color(0xFFEF4444)
                        )
                    }
                }
                val liveRows = liveEvents.chunked(SPORTS_GRID_COLUMNS)
                items(
                    items = liveRows,
                    key = { row -> "live_${row.firstOrNull()?.id ?: row.hashCode()}" },
                    contentType = { "sports_row" }
                ) { rowEvents ->
                    SportsCardRow(rowEvents = rowEvents, theme = theme, onLaunchEvent = onLaunchEvent)
                }
            }

            if (upcomingEvents.isNotEmpty()) {
                item {
                    Box(modifier = Modifier.padding(horizontal = 44.dp)) {
                        SectionTitle(
                            title = "Upcoming Matches",
                            subtitle = "Scheduled on your installed apps",
                            accent = theme.primaryGlow
                        )
                    }
                }
                val upRows = upcomingEvents.chunked(SPORTS_GRID_COLUMNS)
                items(
                    items = upRows,
                    key = { row -> "up_${row.firstOrNull()?.id ?: row.hashCode()}" },
                    contentType = { "sports_row" }
                ) { rowEvents ->
                    SportsCardRow(rowEvents = rowEvents, theme = theme, onLaunchEvent = onLaunchEvent)
                }
            }

            if (finalEvents.isNotEmpty()) {
                item {
                    Box(modifier = Modifier.padding(horizontal = 44.dp)) {
                        SectionTitle(
                            title = "Recent Finals",
                            subtitle = "Completed games",
                            accent = TextMuted
                        )
                    }
                }
                val finRows = finalEvents.chunked(SPORTS_GRID_COLUMNS)
                items(
                    items = finRows,
                    key = { row -> "fin_${row.firstOrNull()?.id ?: row.hashCode()}" },
                    contentType = { "sports_row" }
                ) { rowEvents ->
                    SportsCardRow(rowEvents = rowEvents, theme = theme, onLaunchEvent = onLaunchEvent)
                }
            }
        }
    }
}

@Composable
private fun SportsCardRow(
    rowEvents: List<SportsEvent>,
    theme: LauncherTheme,
    onLaunchEvent: (SportsEvent) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 44.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        for (event in rowEvents) {
            SportsEventCard(
                event = event,
                theme = theme,
                modifier = Modifier.weight(1f),
                onClick = { onLaunchEvent(event) }
            )
        }
        repeat(SPORTS_GRID_COLUMNS - rowEvents.size) {
            Spacer(modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun SportsEventCard(
    event: SportsEvent,
    theme: LauncherTheme,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val focusMemory = LocalFocusMemory.current
    val focusReq = remember { FocusRequester() }
    val scale by animateFloatAsState(
        targetValue = if (focused) 1.03f else 1f,
        animationSpec = tween(140, easing = FastOutSlowInEasing),
        label = "sportsCardScale"
    )
    val isLive = event.status == SportsEventStatus.LIVE
    val statusColor = when (event.status) {
        SportsEventStatus.LIVE -> Color(0xFFEF4444)
        SportsEventStatus.UPCOMING -> theme.secondaryGlow
        SportsEventStatus.FINAL -> TextMuted
    }
    val appColor = platformAccentColor(event.matchedAppLabel, theme.primaryGlow)
    val subColor = if (event.requiresAddOn) Color(0xFFF59E0B) else Color(0xFF4ADE80)

    Column(
        modifier = modifier
            .focusRequester(focusReq)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(RoundedCornerShape(16.dp))
            .background(if (focused) GlassCardFocused else GlassCard)
            .border(
                width = if (focused) 2.dp else 1.dp,
                color = if (focused) Color.White else if (isLive) Color(0xFFEF4444).copy(alpha = 0.45f) else Color.White.copy(alpha = 0.14f),
                shape = RoundedCornerShape(16.dp)
            )
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) focusMemory.record(focusReq)
            }
            .focusable()
            .clickable { onClick() }
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Top row: League + Status + App Badge
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isLive) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(Color(0xFFEF4444))
                    )
                }
                Text(
                    text = "${event.category.icon} ${event.league.shortLabel.uppercase(Locale.US)}",
                    color = theme.secondaryGlow,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.8.sp,
                    maxLines = 1,
                    softWrap = false
                )
                Text(
                    text = "•  ${event.statusDetail}",
                    color = statusColor,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(appColor.copy(alpha = 0.88f))
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            ) {
                Text(
                    text = "▶ ${event.matchedAppLabel.uppercase(Locale.US)}",
                    color = Color.White,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }

        // Middle: Matchup with Team Logos & Scores (or Event Title for UFC/F1/Tennis)
        if (event.awayTeam.isNotBlank() && event.homeTeam.isNotBlank()) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                TeamScoreRow(
                    name = event.awayTeam,
                    logoUrl = event.awayLogoUrl,
                    score = if (event.status != SportsEventStatus.UPCOMING) event.awayScore else ""
                )
                TeamScoreRow(
                    name = event.homeTeam,
                    logoUrl = event.homeLogoUrl,
                    score = if (event.status != SportsEventStatus.UPCOMING) event.homeScore else ""
                )
            }
        } else {
            Text(
                text = event.title,
                color = TextBright,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }

        // Bottom: Subscription requirement + Broadcast network info
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(subColor.copy(alpha = 0.16f))
                    .border(1.dp, subColor.copy(alpha = 0.45f), RoundedCornerShape(6.dp))
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            ) {
                Text(
                    text = if (event.requiresAddOn) "➕ ${event.subscriptionNote}" else "✓ ${event.subscriptionNote}",
                    color = subColor,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (event.broadcastNetworks.isNotEmpty()) {
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = event.broadcastNetworks.take(2).joinToString(" • "),
                    color = TextMuted,
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun TeamScoreRow(
    name: String,
    logoUrl: String,
    score: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (logoUrl.isNotBlank()) {
                CallixCrossfadeImage(
                    url = logoUrl,
                    contentDescription = name,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size(26.dp)
                )
            }
            Text(
                text = name,
                color = TextBright,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (score.isNotBlank()) {
            Text(
                text = score,
                color = TextBright,
                fontSize = 18.sp,
                fontWeight = FontWeight.ExtraBold
            )
        }
    }
}

@Composable
private fun IptvChannelCard(
    channel: IptvChannel,
    theme: LauncherTheme,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val focusMemory = LocalFocusMemory.current
    val focusReq = remember { FocusRequester() }
    val scale by animateFloatAsState(
        targetValue = if (focused) 1.04f else 1f,
        animationSpec = tween(140, easing = FastOutSlowInEasing),
        label = "iptvCardScale"
    )
    val badgeColor = if (channel.isCastFromPhone) Color(0xFF22C55E) else theme.secondaryGlow

    Row(
        modifier = modifier
            .focusRequester(focusReq)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .height(78.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (focused) GlassCardFocused else GlassCard)
            .border(
                width = if (focused) 2.dp else 1.dp,
                color = if (focused) Color.White else Color.White.copy(alpha = 0.14f),
                shape = RoundedCornerShape(14.dp)
            )
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) focusMemory.record(focusReq)
            }
            .focusable()
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Color.White.copy(alpha = 0.08f)),
            contentAlignment = Alignment.Center
        ) {
            if (channel.logoUrl.isNotBlank()) {
                CallixCrossfadeImage(
                    url = channel.logoUrl,
                    contentDescription = channel.name,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size(38.dp)
                )
            } else {
                Text(
                    text = if (channel.isCastFromPhone) "📡" else "📺",
                    fontSize = 20.sp
                )
            }
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = channel.name,
                color = TextBright,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(5.dp))
                        .background(badgeColor.copy(alpha = 0.18f))
                        .padding(horizontal = 6.dp, vertical = 1.dp)
                ) {
                    Text(
                        text = channel.group.uppercase(Locale.US),
                        color = badgeColor,
                        fontSize = 8.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
                Text(
                    text = "▶ Play",
                    color = if (focused) Color.White else TextMuted,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
            }
        }
    }
}
