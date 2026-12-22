// SPDX-License-Identifier: GPL-3.0-only
// Android binding adapted from NuvioMobile PlayerEngine.android.kt. See NUVIO.md.
package com.nuvio.app.features.player

import android.view.ViewGroup
import android.view.TextureView
import android.view.Surface
import android.graphics.SurfaceTexture
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.ui.Alignment
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.*
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.*
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.delay

internal data class TrailerPlaybackSource(val videoUrl: String, val audioUrl: String? = null,
    val headers: Map<String, String> = emptyMap(), val mpv: Boolean = false)
internal data class PlayerPlaybackSnapshot(val positionMs: Long = 0, val durationMs: Long = 0,
    val isPlaying: Boolean = false, val isEnded: Boolean = false, val isLoading: Boolean = true,
    val rendered: Boolean = false)
internal interface PlayerEngineController {
    val exo: ExoPlayer? get() = null
    val isCurrentMediaItemSeekable: Boolean
    val speed: Float
    fun setPlaybackSpeed(rate: Float)
    fun play()
    fun pause()
    fun seekTo(time: Long)
}

private class MediaController(override val exo: ExoPlayer) : PlayerEngineController {
    override val isCurrentMediaItemSeekable get() = exo.isCurrentMediaItemSeekable
    override val speed get() = exo.playbackParameters.speed
    override fun setPlaybackSpeed(rate: Float) = exo.setPlaybackSpeed(rate)
    override fun play() = exo.play()
    override fun pause() = exo.pause()
    override fun seekTo(time: Long) = exo.seekTo(time)
}

@Composable
internal fun EnterImmersivePlayerMode(keepScreenAwake: Boolean) {
    val view = LocalView.current
    DisposableEffect(view, keepScreenAwake) {
        val previous = view.keepScreenOn
        view.keepScreenOn = keepScreenAwake
        onDispose { view.keepScreenOn = previous }
    }
}

@Composable
internal fun PlatformPlayerSurface(sourceUrl: String, sourceAudioUrl: String?, headers: Map<String,String>,
    modifier: Modifier, playWhenReady: Boolean, useMpv: Boolean, cropped: Boolean, onControllerReady: (PlayerEngineController) -> Unit,
    onSnapshot: (PlayerPlaybackSnapshot) -> Unit, onError: (String) -> Unit) {
    if (useMpv) {
        MpvPlayerSurface(sourceUrl, headers, modifier, playWhenReady, cropped, onControllerReady, onSnapshot, onError)
        return
    }
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val pipCapable = androidx.activity.compose.LocalActivity.current is com.chandradev.interval.StreamActivity
    val pauseEvent = if (pipCapable) Lifecycle.Event.ON_STOP else Lifecycle.Event.ON_PAUSE
    val resumeEvent = if (pipCapable) Lifecycle.Event.ON_START else Lifecycle.Event.ON_RESUME
    val snapshot by rememberUpdatedState(onSnapshot)
    val fail by rememberUpdatedState(onError)
    val player = remember(sourceUrl, sourceAudioUrl, headers) {
        val renderersFactory = DefaultRenderersFactory(context).setEnableDecoderFallback(true)
        val loadControl = DefaultLoadControl.Builder()
            .setTargetBufferBytes(100 * 1024 * 1024)
            .setBufferDurationsMs(DefaultLoadControl.DEFAULT_MIN_BUFFER_MS, 70_000,
                DefaultLoadControl.DEFAULT_BUFFER_FOR_PLAYBACK_MS, 5_000).build()
        ExoPlayer.Builder(context, renderersFactory).setLoadControl(loadControl).build()
    }
    val trailer = androidx.activity.compose.LocalActivity.current is com.chandradev.interval.TrailerActivity
    var ratio by remember(player) { mutableFloatStateOf(16f / 9f) }
    var rendered by remember(player) { mutableStateOf(false) }
    var foreground by remember(lifecycle) { mutableStateOf(lifecycle.currentState.isAtLeast(if (pipCapable) Lifecycle.State.STARTED else Lifecycle.State.RESUMED)) }
    DisposableEffect(player, lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == pauseEvent) {
                foreground = false
                player.pause()
            } else if (event == resumeEvent) foreground = true
        }
        lifecycle.addObserver(observer)
        val listener = object : Player.Listener {
            override fun onRenderedFirstFrame() { if (!trailer) rendered = true }
            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0)
                    ratio = videoSize.width * videoSize.pixelWidthHeightRatio / videoSize.height
            }
            override fun onPlayerError(error: PlaybackException) { fail(error.errorCodeName) }
        }
        if (trailer) player.volume = 0f
        player.addListener(listener)
        onControllerReady(MediaController(player))
        runCatching {
            val http = DefaultHttpDataSource.Factory().setDefaultRequestProperties(headers)
            val factory = DefaultMediaSourceFactory(http)
            val video = factory.createMediaSource(MediaItem.fromUri(sourceUrl))
            player.setAudioAttributes(AudioAttributes.DEFAULT, true)
            player.setHandleAudioBecomingNoisy(true)
            player.setMediaSource(if (sourceAudioUrl == null) video else MergingMediaSource(video,
                factory.createMediaSource(MediaItem.fromUri(sourceAudioUrl))))
            player.prepare()
        }.onFailure { fail("Unable to load this stream") }
        onDispose {
            lifecycle.removeObserver(observer)
            player.removeListener(listener)
            player.release()
        }
    }
    LaunchedEffect(player, foreground, playWhenReady) { player.playWhenReady = foreground && playWhenReady }
    LaunchedEffect(player, rendered, foreground) {
        if (!rendered && foreground) {
            delay(15000)
            if (!rendered) fail("No video frame received. Try another source.")
        }
    }
    LaunchedEffect(player) {
        var bufferingSince = 0L
        while (true) {
            if (foreground && player.playWhenReady && player.playbackState == Player.STATE_BUFFERING) {
                val now = android.os.SystemClock.elapsedRealtime()
                if (bufferingSince == 0L) bufferingSince = now
                if (now - bufferingSince > 20000L) {
                    fail("Buffering timed out. Retry or choose another source.")
                    break
                }
            } else bufferingSince = 0L
            snapshot(PlayerPlaybackSnapshot(player.currentPosition, player.duration.coerceAtLeast(0L),
                player.isPlaying, player.playbackState == Player.STATE_ENDED,
                player.playbackState == Player.STATE_BUFFERING || (!rendered && player.playbackState != Player.STATE_READY),
                rendered))
            delay(250)
        }
    }
    if (trailer) {
        // A codec can report first frame before Compose can display the surface.
        // Wait for the texture consumer, including after surface recreation.
        Box(modifier, contentAlignment = Alignment.Center) {
            AndroidView(factory = { ctx ->
                TextureView(ctx).apply {
                    surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                        private var output: Surface? = null
                        override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) {
                            output = Surface(texture).also { player.setVideoSurface(it) }
                        }
                        override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) = Unit
                        override fun onSurfaceTextureUpdated(texture: SurfaceTexture) {
                            if (!rendered && output != null && !player.isReleased) {
                                rendered = true
                                player.volume = 1f
                            }
                        }
                        override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
                            if (!player.isReleased) {
                                player.volume = 0f
                                player.clearVideoSurface(output)
                                rendered = false
                            }
                            output?.release()
                            output = null
                            return true
                        }
                    }
                }
            }, modifier = Modifier.aspectRatio(ratio))
        }
        return
    }
    AndroidView(modifier = modifier, factory = { ctx ->
        PlayerView(ctx).apply {
            layoutParams = ViewGroup.LayoutParams(-1, -1)
            useController = false
            isClickable = false
        }
    }, update = {
        it.player = player
        it.resizeMode = if (cropped) androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_ZOOM
            else androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT
    }, onReset = null, onRelease = { it.player = null })
}
