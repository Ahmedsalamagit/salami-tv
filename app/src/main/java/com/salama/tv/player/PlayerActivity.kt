package com.salama.tv.player

import android.os.Bundle
import android.view.KeyEvent
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.annotation.OptIn
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory
import androidx.media3.ui.PlayerView
import com.salama.tv.SalamaApp
import com.salama.tv.data.LiveChannel
import com.salama.tv.data.LiveFilter
import com.salama.tv.data.PlayQueue
import com.salama.tv.data.QueueItem
import com.salama.tv.data.WatchProgress
import com.salama.tv.ui.theme.SalamaTheme
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlin.math.min

/**
 * Full-screen player.
 *
 * Reliability:
 *  - Network errors retry automatically with backoff (forever for live, 8 tries for VOD).
 *  - Live streams that drop or "end" (common with TS restreams) reconnect on their own.
 *  - Falling behind the live window jumps back to live instead of erroring.
 *  - Movies/episodes save your position every 10s and on exit.
 *
 * Remote:
 *  - Live: Up/Down or CH+/CH- = change channel, OK = channel info / controls.
 *  - VOD: Left/Right = skip 10s, OK = controls, next episode plays automatically.
 */
@OptIn(UnstableApi::class)
class PlayerActivity : ComponentActivity() {

    private val app get() = SalamaApp.instance
    private lateinit var player: ExoPlayer
    private lateinit var playerView: PlayerView

    private var isLive = false
    private var liveFormat = "ts"
    private var channels: List<LiveChannel> = emptyList()
    private var channelIndex = 0
    private var queue: PlayQueue? = null
    private var lastQueueIndex = 0

    private var retryCount = 0
    private var retryJob: Job? = null
    private var overlayJob: Job? = null
    private var saverJob: Job? = null
    private var started = false
    private var failed = false

    // Read by the Compose overlay.
    val overlay = mutableStateOf<OverlayInfo?>(null)
    val status = mutableStateOf<String?>(null)

    private val json = Json { ignoreUnknownKeys = true }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        player = buildPlayer()
        playerView = PlayerView(this).apply {
            player = this@PlayerActivity.player
            useController = true
            controllerShowTimeoutMs = 3500
            controllerAutoShow = false
            setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
            setShowSubtitleButton(true)
            setKeepContentOnPlayerReset(true)
            keepScreenOn = true
            isFocusable = true
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }
        val overlayView = ComposeView(this).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent { SalamaTheme { PlayerOverlay(this@PlayerActivity.overlay.value, this@PlayerActivity.status.value) } }
            isFocusable = false
            isFocusableInTouchMode = false
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }
        setContentView(FrameLayout(this).apply {
            setBackgroundColor(android.graphics.Color.BLACK)
            addView(playerView)
            addView(overlayView)
        })
        playerView.requestFocus()

        lifecycleScope.launch {
            liveFormat = app.prefs.liveFormat.first()
            start()
        }
    }

    private fun buildPlayer(): ExoPlayer {
        val dataSource = OkHttpDataSource.Factory(app.http).setUserAgent(app.userAgent)
        val extractors = DefaultExtractorsFactory()
            .setTsExtractorFlags(
                DefaultTsPayloadReaderFactory.FLAG_ALLOW_NON_IDR_KEYFRAMES or
                    DefaultTsPayloadReaderFactory.FLAG_DETECT_ACCESS_UNITS
            )
            .setConstantBitrateSeekingEnabled(true)
        val mediaSources = DefaultMediaSourceFactory(dataSource, extractors)
            .setLoadErrorHandlingPolicy(DefaultLoadErrorHandlingPolicy(6))
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                /* minBufferMs = */ 20_000,
                /* maxBufferMs = */ 60_000,
                /* bufferForPlaybackMs = */ 1_500,
                /* bufferForPlaybackAfterRebufferMs = */ 4_000,
            )
            .build()
        val renderers = DefaultRenderersFactory(this).setEnableDecoderFallback(true)
        return ExoPlayer.Builder(this, renderers)
            .setMediaSourceFactory(mediaSources)
            .setLoadControl(loadControl)
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),
                true,
            )
            .setHandleAudioBecomingNoisy(true)
            .setSeekBackIncrementMs(10_000)
            .setSeekForwardIncrementMs(10_000)
            .build()
            .apply {
                addListener(listener)
                playWhenReady = true
            }
    }

    // ------------------------------------------------------------------ start

    private suspend fun start() {
        if (intent.getStringExtra(Playback.EXTRA_MODE) == Playback.MODE_LIVE) {
            isLive = true
            playerView.setShowFastForwardButton(false)
            playerView.setShowRewindButton(false)
            playerView.setShowNextButton(false)
            playerView.setShowPreviousButton(false)
            val filter = intent.getStringExtra(Playback.EXTRA_FILTER) ?: LiveFilter.ALL
            val streamId = intent.getIntExtra(Playback.EXTRA_STREAM_ID, -1)
            val all = runCatching { app.repo.liveChannels() }.getOrDefault(emptyList())
            channels = LiveFilter.apply(filter, all, app.prefs.favorites.first(), app.prefs.recentChannels.first())
            if (channels.none { it.streamId == streamId }) channels = all
            channelIndex = channels.indexOfFirst { it.streamId == streamId }.coerceAtLeast(0)
            if (channels.isEmpty()) {
                finish()
                return
            }
            playChannel(channelIndex)
        } else {
            val q = intent.getStringExtra(Playback.EXTRA_QUEUE)
                ?.let { runCatching { json.decodeFromString(PlayQueue.serializer(), it) }.getOrNull() }
            if (q == null || q.items.isEmpty()) {
                finish()
                return
            }
            queue = q
            lastQueueIndex = q.startIndex
            player.setMediaItems(q.items.map { it.toMediaItem() }, q.startIndex, q.startPositionMs)
            player.prepare()
            showVodInfo()
            saverJob = lifecycleScope.launch {
                while (isActive) {
                    delay(10_000)
                    if (player.isPlaying) saveProgress()
                }
            }
        }
        started = true
    }

    private fun QueueItem.toMediaItem(): MediaItem = MediaItem.Builder()
        .setUri(url)
        .setMediaId(progressKey)
        .setMediaMetadata(MediaMetadata.Builder().setTitle(title).setSubtitle(subtitle).build())
        .apply { if (url.endsWith(".m3u8")) setMimeType(MimeTypes.APPLICATION_M3U8) }
        .build()

    // ------------------------------------------------------------------ live

    private fun playChannel(index: Int, userInitiated: Boolean = true) {
        if (channels.isEmpty()) return
        channelIndex = ((index % channels.size) + channels.size) % channels.size
        val ch = channels[channelIndex]
        retryJob?.cancel()
        if (userInitiated) {
            retryCount = 0
            failed = false
            status.value = null
        }
        val url = app.repo.liveUrl(ch.streamId, liveFormat)
        val item = MediaItem.Builder()
            .setUri(url)
            .setMediaId("live:${ch.streamId}")
            .setMediaMetadata(MediaMetadata.Builder().setTitle(ch.name).build())
            .apply { if (liveFormat == "m3u8") setMimeType(MimeTypes.APPLICATION_M3U8) }
            .build()
        player.setMediaItem(item)
        player.prepare()
        player.play()
        if (userInitiated) {
            showChannelInfo(ch)
            app.appScope.launch { app.prefs.pushRecentChannel(ch.streamId) }
        }
    }

    private fun showChannelInfo(ch: LiveChannel) {
        overlayJob?.cancel()
        overlay.value = OverlayInfo(number = ch.num.takeIf { it > 0 }, title = ch.name, image = ch.icon, isLive = true)
        overlayJob = lifecycleScope.launch {
            val epg = app.repo.shortEpg(ch.streamId)
            val now = System.currentTimeMillis()
            overlay.value = overlay.value?.copy(
                now = epg.firstOrNull { it.startMs <= now },
                next = epg.firstOrNull { it.startMs > now },
            )
            delay(5_000)
            overlay.value = null
        }
    }

    // ------------------------------------------------------------------ vod

    private fun showVodInfo() {
        val item = queue?.items?.getOrNull(player.currentMediaItemIndex) ?: return
        overlayJob?.cancel()
        overlay.value = OverlayInfo(number = null, title = item.title, subtitle = item.subtitle, image = null, isLive = false)
        overlayJob = lifecycleScope.launch {
            delay(4_000)
            overlay.value = null
        }
    }

    private fun saveProgress(index: Int = player.currentMediaItemIndex, finished: Boolean = false) {
        if (isLive) return
        val item = queue?.items?.getOrNull(index) ?: return
        val duration = player.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: return
        val position = if (finished) duration else player.currentPosition
        if (!finished && position < 10_000) return
        val p = WatchProgress(
            key = item.progressKey,
            type = item.type,
            id = item.id,
            title = item.title,
            subtitle = item.subtitle,
            image = item.image,
            positionMs = position,
            durationMs = duration,
            updatedAt = System.currentTimeMillis(),
            seriesId = item.seriesId,
            season = item.season,
            ext = item.ext,
        )
        app.appScope.launch { app.prefs.saveProgress(p) }
    }

    // ------------------------------------------------------------------ errors

    private val listener = object : Player.Listener {
        override fun onPlayerError(error: PlaybackException) {
            if (error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
                player.seekToDefaultPosition()
                player.prepare()
                return
            }
            scheduleRetry(error.errorCodeName)
        }

        override fun onPlaybackStateChanged(state: Int) {
            when (state) {
                Player.STATE_READY -> {
                    retryCount = 0
                    failed = false
                    status.value = null
                }
                Player.STATE_ENDED -> {
                    if (isLive) {
                        scheduleRetry("stream ended")
                    } else {
                        saveProgress(finished = true)
                        finish()
                    }
                }
                else -> Unit
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            if (isLive) return
            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
                // The previous episode finished; drop it from Continue Watching.
                val prev = queue?.items?.getOrNull(lastQueueIndex)
                if (prev != null) app.appScope.launch { app.prefs.removeProgress(prev.progressKey) }
            }
            lastQueueIndex = player.currentMediaItemIndex
            showVodInfo()
        }
    }

    private fun scheduleRetry(reason: String) {
        retryJob?.cancel()
        val maxRetries = if (isLive) Int.MAX_VALUE else 8
        if (retryCount >= maxRetries) {
            failed = true
            status.value = "Couldn't play this ($reason). Press OK to try again."
            return
        }
        val waitMs = min(1_000L shl min(retryCount, 4), 15_000L)
        retryCount++
        status.value = "Reconnecting…" + if (retryCount > 1) " (attempt $retryCount)" else ""
        retryJob = lifecycleScope.launch {
            delay(waitMs)
            if (isLive) {
                playChannel(channelIndex, userInitiated = false)
            } else {
                player.prepare() // keeps the current position
                player.play()
            }
        }
    }

    private fun manualRetry() {
        retryCount = 0
        failed = false
        status.value = null
        if (isLive) playChannel(channelIndex) else {
            player.prepare()
            player.play()
        }
    }

    // ------------------------------------------------------------------ remote

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) {
            val controls = playerView.isControllerFullyVisible
            when (event.keyCode) {
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                    if (failed) {
                        manualRetry()
                        return true
                    }
                    if (isLive && !controls && overlay.value == null) {
                        channels.getOrNull(channelIndex)?.let { showChannelInfo(it) }
                        return true
                    }
                }
                KeyEvent.KEYCODE_CHANNEL_UP -> if (isLive) {
                    playChannel(channelIndex + 1); return true
                }
                KeyEvent.KEYCODE_CHANNEL_DOWN -> if (isLive) {
                    playChannel(channelIndex - 1); return true
                }
                KeyEvent.KEYCODE_DPAD_UP -> if (isLive && !controls) {
                    playChannel(channelIndex - 1); return true
                }
                KeyEvent.KEYCODE_DPAD_DOWN -> if (isLive && !controls) {
                    playChannel(channelIndex + 1); return true
                }
                KeyEvent.KEYCODE_DPAD_LEFT -> if (!isLive && !controls) {
                    player.seekBack(); playerView.showController(); return true
                }
                KeyEvent.KEYCODE_DPAD_RIGHT -> if (!isLive && !controls) {
                    player.seekForward(); playerView.showController(); return true
                }
                KeyEvent.KEYCODE_BACK -> if (controls) {
                    playerView.hideController(); return true
                }
            }
        }
        return playerView.dispatchKeyEvent(event) || super.dispatchKeyEvent(event)
    }

    // ------------------------------------------------------------------ lifecycle

    override fun onStart() {
        super.onStart()
        if (started) {
            if (isLive) playChannel(channelIndex, userInitiated = false) else player.play()
        }
    }

    override fun onStop() {
        super.onStop()
        saveProgress()
        retryJob?.cancel()
        if (isLive) player.stop() else player.pause() // free the connection slot while hidden
    }

    override fun onDestroy() {
        saverJob?.cancel()
        player.removeListener(listener)
        player.release()
        super.onDestroy()
    }
}
