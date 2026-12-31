package com.blood.tvlauncher

import android.view.KeyEvent
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.delay

private const val PLAYER_HUD_AUTO_HIDE_MS = 4_500L
private const val STREAM_CONNECT_TIMEOUT_MS = 12_000
private const val STREAM_READ_TIMEOUT_MS = 15_000
private const val STREAM_USER_AGENT = "CallixTV/1.0 (AndroidTV)"
private const val LIVE_MIN_BUFFER_MS = 15_000
private const val LIVE_MAX_BUFFER_MS = 45_000
private const val LIVE_START_PLAYBACK_BUFFER_MS = 1_500
private const val LIVE_REBUFFER_PLAYBACK_BUFFER_MS = 2_500
private const val LIVE_TARGET_OFFSET_MS = 6_000L
private const val LIVE_MIN_OFFSET_MS = 3_000L
private const val LIVE_MAX_OFFSET_MS = 15_000L

@OptIn(UnstableApi::class)
@Composable
internal fun LiveStreamPlayerDialog(
    channel: IptvChannel,
    allChannels: List<IptvChannel>,
    theme: LauncherTheme,
    onSwitchChannel: (IptvChannel) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var isBuffering by remember { mutableStateOf(true) }
    var isActuallyPlaying by remember { mutableStateOf(false) }
    var isPaused by remember { mutableStateOf(false) }
    var isBehindLive by remember { mutableStateOf(false) }
    var playerError by remember { mutableStateOf<String?>(null) }
    var showHud by remember { mutableStateOf(true) }
    var hudPing by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val playerFocusReq = remember { FocusRequester() }

    val httpFactory = remember {
        DefaultHttpDataSource.Factory()
            .setUserAgent(STREAM_USER_AGENT)
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(STREAM_CONNECT_TIMEOUT_MS)
            .setReadTimeoutMs(STREAM_READ_TIMEOUT_MS)
    }

    val hlsFactory = remember(httpFactory) {
        HlsMediaSource.Factory(httpFactory)
            .setAllowChunklessPreparation(true)
    }

    val exoPlayer = remember(context) {
        val trackSelector = DefaultTrackSelector(context).apply {
            setParameters(
                buildUponParameters()
                    .setAllowVideoMixedMimeTypeAdaptiveness(true)
                    .setAllowVideoNonSeamlessAdaptiveness(true)
                    .setAllowAudioMixedMimeTypeAdaptiveness(true)
            )
        }
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                LIVE_MIN_BUFFER_MS,
                LIVE_MAX_BUFFER_MS,
                LIVE_START_PLAYBACK_BUFFER_MS,
                LIVE_REBUFFER_PLAYBACK_BUFFER_MS
            )
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()
        ExoPlayer.Builder(context)
            .setTrackSelector(trackSelector)
            .setLoadControl(loadControl)
            .setMediaSourceFactory(DefaultMediaSourceFactory(httpFactory))
            .build()
            .apply {
                playWhenReady = true
            }
    }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                when (playbackState) {
                    Player.STATE_BUFFERING -> if (!exoPlayer.isPlaying) isBuffering = true
                    Player.STATE_READY -> {
                        isBuffering = false
                        playerError = null
                    }
                    Player.STATE_ENDED, Player.STATE_IDLE -> {
                        isBuffering = false
                    }
                }
            }

            override fun onRenderedFirstFrame() {
                isBuffering = false
                isActuallyPlaying = true
                playerError = null
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                isActuallyPlaying = isPlaying
                if (isPlaying) {
                    isBuffering = false
                    playerError = null
                }
                isPaused = !isPlaying && exoPlayer.playbackState == Player.STATE_READY
            }

            override fun onPlayerError(error: PlaybackException) {
                if (error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
                    // Automatically snap back to live edge instead of failing!
                    isBehindLive = false
                    isBuffering = true
                    exoPlayer.seekToDefaultPosition()
                    exoPlayer.prepare()
                    return
                }
                isBuffering = false
                playerError = error.localizedMessage ?: "Unable to play this stream (offline or geo-blocked)."
                showHud = true
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    LaunchedEffect(channel.streamUrl) {
        isBuffering = true
        isActuallyPlaying = false
        isPaused = false
        isBehindLive = false
        playerError = null
        showHud = true
        hudPing = System.currentTimeMillis()
        val mediaItem = MediaItem.Builder()
            .setUri(channel.streamUrl)
            .setLiveConfiguration(
                MediaItem.LiveConfiguration.Builder()
                    .setTargetOffsetMs(LIVE_TARGET_OFFSET_MS)
                    .setMinOffsetMs(LIVE_MIN_OFFSET_MS)
                    .setMaxOffsetMs(LIVE_MAX_OFFSET_MS)
                    .build()
            )
            .build()
        if (channel.streamUrl.contains(".m3u8", ignoreCase = true)) {
            exoPlayer.setMediaSource(hlsFactory.createMediaSource(mediaItem))
        } else {
            exoPlayer.setMediaItem(mediaItem)
        }
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
        delay(UiConstants.MODAL_INITIAL_FOCUS_DELAY_MS)
        runCatching { playerFocusReq.requestFocus() }
    }

    LaunchedEffect(hudPing, isPaused, playerError) {
        if (!isPaused && playerError == null) {
            delay(PLAYER_HUD_AUTO_HIDE_MS)
            showHud = false
        }
    }

    fun stepChannel(delta: Int) {
        if (allChannels.size <= 1) return
        val idx = allChannels.indexOfFirst { it.streamUrl == channel.streamUrl }.takeIf { it >= 0 } ?: 0
        val nextIdx = (idx + delta + allChannels.size) % allChannels.size
        onSwitchChannel(allChannels[nextIdx])
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .focusRequester(playerFocusReq)
                .focusable()
                .onPreviewKeyEvent { ev ->
                    if (ev.nativeKeyEvent.action == KeyEvent.ACTION_DOWN) {
                        showHud = true
                        hudPing = System.currentTimeMillis()
                        when (ev.nativeKeyEvent.keyCode) {
                            KeyEvent.KEYCODE_DPAD_CENTER,
                            KeyEvent.KEYCODE_ENTER,
                            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                                if (exoPlayer.isPlaying) {
                                    exoPlayer.pause()
                                    isPaused = true
                                    isBehindLive = true
                                } else {
                                    exoPlayer.play()
                                    isPaused = false
                                }
                                true
                            }
                            KeyEvent.KEYCODE_DPAD_RIGHT,
                            KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                                exoPlayer.seekToDefaultPosition()
                                exoPlayer.play()
                                isPaused = false
                                isBehindLive = false
                                true
                            }
                            KeyEvent.KEYCODE_DPAD_UP,
                            KeyEvent.KEYCODE_CHANNEL_UP -> {
                                stepChannel(-1)
                                true
                            }
                            KeyEvent.KEYCODE_DPAD_DOWN,
                            KeyEvent.KEYCODE_CHANNEL_DOWN -> {
                                stepChannel(1)
                                true
                            }
                            KeyEvent.KEYCODE_BACK -> {
                                onDismiss()
                                true
                            }
                            else -> false
                        }
                    } else false
                }
        ) {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        useController = false
                        keepScreenOn = true
                        player = exoPlayer
                    }
                },
                update = { view ->
                    view.player = exoPlayer
                },
                modifier = Modifier.fillMaxSize()
            )

            if (isBuffering && !isActuallyPlaying && playerError == null) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CallixBouncingLoader(
                        label = "Connecting to ${channel.name}...",
                        accent = theme.primaryGlow
                    )
                }
            }

            if (playerError != null) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(
                        modifier = Modifier
                            .clip(RoundedCornerShape(18.dp))
                            .background(Color(0xE60B0F1A))
                            .border(1.5.dp, Color(0xFFEF4444).copy(alpha = 0.6f), RoundedCornerShape(18.dp))
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("Stream Unavailable", color = Color(0xFFF87171), fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        Text(playerError.orEmpty(), color = Color(0xFFCBD5E1), fontSize = 13.sp)
                        Text("Press ▲ / ▼ to try another channel, or Back to exit", color = TextMuted, fontSize = 11.5.sp)
                    }
                }
            }

            // Auto-hiding top & bottom overlay HUD
            AnimatedVisibility(
                visible = showHud,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.fillMaxSize()
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    // Top bar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.TopStart)
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color(0xDD060912), Color.Transparent)
                                )
                            )
                            .padding(horizontal = 36.dp, vertical = 24.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (channel.logoUrl.isNotBlank()) {
                                CallixCrossfadeImage(
                                    url = channel.logoUrl,
                                    contentDescription = channel.name,
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(Color.White.copy(alpha = 0.08f))
                                        .padding(4.dp)
                                )
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = channel.name,
                                    color = TextBright,
                                    fontSize = 22.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${channel.group}  •  ${channel.sourceName.ifBlank { "Live HLS Stream" }}",
                                    color = theme.secondaryGlow,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                        val pillColor = when {
                            isPaused || isBehindLive -> Color(0xFFFBBF24)
                            else -> Color(0xFFEF4444)
                        }
                        val pillText = when {
                            isPaused -> "PAUSED  •  ▶ LIVE"
                            isBehindLive -> "BEHIND LIVE  •  ▶ LIVE"
                            else -> "LIVE"
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(99.dp))
                                .background(Color.Black.copy(alpha = 0.65f))
                                .border(1.dp, pillColor, RoundedCornerShape(99.dp))
                                .padding(horizontal = 12.dp, vertical = 5.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(pillColor)
                            )
                            Text(
                                text = pillText,
                                color = Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 1.sp
                            )
                        }
                    }

                    // Bottom remote guide
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.BottomStart)
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color.Transparent, Color(0xDD060912))
                                )
                            )
                            .padding(horizontal = 36.dp, vertical = 22.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "OK: Play / Pause   •   ▶: Jump to Live   •   ▲ ▼: Surf Channels   •   Back: Exit",
                            color = Color(0xFFCBD5E1),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = "Media3 HLS Native Player",
                            color = TextMuted,
                            fontSize = 11.sp
                        )
                    }
                }
            }
        }
    }
}
