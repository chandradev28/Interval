// SPDX-License-Identifier: GPL-3.0-only
// Android binding adapted from NuvioMobile PlayerEngine.android.kt. See NUVIO.md.
package com.nuvio.app.features.player

import android.view.ViewGroup
import android.view.SurfaceView
import android.view.PixelCopy
import android.os.Handler
import android.os.Looper
import android.graphics.Bitmap
import com.nuvio.app.features.trailer.LetterboxDetector
import com.nuvio.app.features.trailer.LetterboxTracker
import kotlinx.coroutines.suspendCancellableCoroutine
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
import com.chandradev.interval.AudioActivity
import com.chandradev.interval.PlayerAudio
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.TeeAudioProcessor
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.*
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.delay

internal data class TrailerPlaybackSource(val videoUrl: String, val audioUrl: String? = null,
    val headers: Map<String, String> = emptyMap(), val mpv: Boolean = false, val mimeType: String? = null)
internal data class PlayerPlaybackSnapshot(val positionMs: Long = 0, val durationMs: Long = 0,
    val isPlaying: Boolean = false, val isEnded: Boolean = false, val isLoading: Boolean = true,
    val rendered: Boolean = false, val buffering: Boolean = false, val seeking: Boolean = false)
internal class CaptionClock {
    @Volatile var delayMs = 0
}

internal interface PlayerEngineController {
    val captionClock: CaptionClock? get() = null
    fun secondTextSource(): androidx.media3.exoplayer.source.MediaSource? = null
    val processor: PlayerAudio? get() = null
    val activity: AudioActivity? get() = null
    val view: PlayerView? get() = null
    val exo: ExoPlayer? get() = null
    val isCurrentMediaItemSeekable: Boolean
    val speed: Float
    fun setPlaybackSpeed(rate: Float)
    fun play()
    fun pause()
    fun seekTo(time: Long)
}

private class MediaController(override val exo: ExoPlayer, override val activity: AudioActivity, override val processor: PlayerAudio,
    override val captionClock: CaptionClock) : PlayerEngineController {
    var textSource: (() -> androidx.media3.exoplayer.source.MediaSource)? = null
    override fun secondTextSource() = textSource?.invoke()
    override var view: PlayerView? = null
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
    mimeType: String?, onExpired: () -> Unit, modifier: Modifier, playWhenReady: Boolean, useMpv: Boolean, cropped: Boolean, onControllerReady: (PlayerEngineController) -> Unit,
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
    val activity = remember(sourceUrl, sourceAudioUrl, headers) { AudioActivity() }
    val clock = remember(activity) { CaptionClock() }
    val audio = remember(activity) { PlayerAudio() }
    val player = remember(sourceUrl, sourceAudioUrl, headers) {
        val renderersFactory = object : DefaultRenderersFactory(context) {
            override fun buildTextRenderers(ctx: android.content.Context, output: androidx.media3.exoplayer.text.TextOutput,
                looper: Looper, mode: Int, out: ArrayList<Renderer>) {
                val start = out.size
                super.buildTextRenderers(ctx, output, looper, mode, out)
                if (pipCapable) for (i in start until out.size) {
                    out[i] = object : ForwardingRenderer(out[i]) {
                        override fun render(positionUs: Long, elapsedRealtimeUs: Long) =
                            super.render(positionUs - clock.delayMs * 1000L, elapsedRealtimeUs)
                    }
                }
            }
            override fun buildAudioSink(ctx: android.content.Context, floatOutput: Boolean, playbackParams: Boolean): AudioSink {
                if (!pipCapable) return requireNotNull(super.buildAudioSink(ctx, floatOutput, playbackParams))
                val sink = DefaultAudioSink.Builder(ctx).setAudioProcessors(arrayOf(TeeAudioProcessor(activity), audio)).build()
                return object : ForwardingAudioSink(sink) {
                    override fun getCurrentPositionUs(sourceEnded: Boolean): Long =
                        audio.mix.positionUs(super.getCurrentPositionUs(sourceEnded))
                }
            }
        }.setEnableDecoderFallback(true)
        val loadControl = DefaultLoadControl.Builder()
            .setTargetBufferBytes(100 * 1024 * 1024)
            .setBufferDurationsMs(15_000, 60_000,
                1_500, 3_000).build()
        ExoPlayer.Builder(context, renderersFactory).setLoadControl(loadControl).build()
    }
    val trailer = androidx.activity.compose.LocalActivity.current is com.chandradev.interval.TrailerActivity
    val format = remember(player) { PlaybackFormat(sourceUrl) }
    val controller = remember(player) { MediaController(player, activity, audio, clock) }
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
        val http: DataSource.Factory = if (trailer) DefaultHttpDataSource.Factory()
            .setDefaultRequestProperties(headers).setConnectTimeoutMs(12000).setReadTimeoutMs(20000)
            else playbackHttp(sourceUrl, headers)
        val factory = when {
            sourceUrl.startsWith("file:") -> DefaultMediaSourceFactory(androidx.media3.datasource.FileDataSource.Factory())
            trailer -> DefaultMediaSourceFactory(http)
            else -> DefaultMediaSourceFactory(DataSource.Factory { format.observe(http.createDataSource()) })
        }
        fun item(mime: String?) = factory.createMediaSource(
            MediaItem.Builder().setUri(sourceUrl).setMimeType(mime).build())
        controller.textSource = {
            val plain = if (sourceUrl.startsWith("file:")) DefaultMediaSourceFactory(androidx.media3.datasource.FileDataSource.Factory())
                else DefaultMediaSourceFactory(http)
            plain.createMediaSource(MediaItem.Builder().setUri(sourceUrl).setMimeType(format.manifest ?: mimeType).build())
        }
        var retried = false
        val listener = object : Player.Listener {
            override fun onRenderedFirstFrame() { if (!trailer) rendered = true }
            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0)
                    ratio = videoSize.width * videoSize.pixelWidthHeightRatio / videoSize.height
            }
            override fun onPlayerError(error: PlaybackException) {
                if (trailer) {
                    fail(error.errorCodeName)
                    return
                }
                val status = generateSequence<Throwable>(error) { it.cause }.take(10)
                    .filterIsInstance<HttpDataSource.InvalidResponseCodeException>().firstOrNull()?.responseCode
                if (status in listOf(401, 403, 404, 410)) onExpired()
                val detected = format.manifest
                if (status == null && !rendered && !retried && detected != null && detected != mimeType) {
                    retried = true
                    runCatching {
                        player.setMediaSource(item(detected))
                        player.prepare()
                    }.onSuccess { return }
                }
                fail(sourceFailure(error, format.webPage))
            }
        }
        if (trailer) player.volume = 0f
        player.addListener(listener)
        onControllerReady(controller)
        runCatching {
            val video = item(mimeType)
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
        if (!rendered && foreground && trailer) {
            delay(15000L)
            if (!rendered) fail("No video frame received. Try another source.")
        }
    }
    LaunchedEffect(player) {
        var bufferingSince = 0L
        var lastBuffered = -1L
        while (true) {
            val buffering = player.playbackState == Player.STATE_BUFFERING
            if (foreground && (player.playWhenReady || !rendered) && (buffering || !rendered && !trailer)) {
                val now = android.os.SystemClock.elapsedRealtime()
                val buffered = player.bufferedPosition
                if (bufferingSince == 0L || buffering && buffered > lastBuffered) bufferingSince = now
                lastBuffered = buffered
                if (now - bufferingSince > 40000L) {
                    fail(if (buffering) "Stream stopped buffering. Retry or choose another source." else "No video frame received.")
                    break
                }
            } else bufferingSince = 0L
            activity.position = player.currentPosition
            snapshot(PlayerPlaybackSnapshot(player.currentPosition, player.duration.coerceAtLeast(0L),
                player.isPlaying, player.playbackState == Player.STATE_ENDED,
                buffering || (!rendered && player.playbackState != Player.STATE_READY),
                rendered, buffering = buffering))
            delay(if (buffering) 100L else 250L)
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
    var barZoom by remember(player) { mutableFloatStateOf(1f) }
    LaunchedEffect(rendered, player) {
        if (!rendered) return@LaunchedEffect
        val tracker = LetterboxTracker()
        repeat(32) {
            delay(LetterboxDetector.SAMPLE_INTERVAL_MS)
            val surface = controller.view?.videoSurfaceView as? SurfaceView ?: return@repeat
            if (!surface.holder.surface.isValid || !player.isPlaying) return@repeat
            val sample = sampleBars(surface) ?: return@repeat
            val zoom = tracker.onSample(sample) ?: return@repeat
            barZoom = zoom
            return@LaunchedEffect
        }
    }
    AndroidView(modifier = modifier, factory = { ctx ->
        PlayerView(ctx).apply {
            layoutParams = ViewGroup.LayoutParams(-1, -1)
            useController = false
            isClickable = false
        }
    }, update = {
        controller.view = it
        it.player = player
        val display = it.videoSurfaceView
        if (display != null && display.width > 0 && display.height > 0) {
            val zoom = if (cropped) 1f else minOf(barZoom, maxOf(1f, it.width.toFloat()/display.width))
            display.scaleX = zoom
            display.scaleY = zoom
        }
        it.resizeMode = if (cropped) androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_ZOOM
            else androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT
    }, onReset = null, onRelease = { it.player = null })
}

private suspend fun sampleBars(surface: SurfaceView): Float? = suspendCancellableCoroutine { result ->
    val bitmap = Bitmap.createBitmap(64,120,Bitmap.Config.ARGB_8888)
    try {
        PixelCopy.request(surface, bitmap, { status ->
            val bar = if (status == PixelCopy.SUCCESS) {
                val pixels = IntArray(64*120)
                bitmap.getPixels(pixels,0,64,0,0,64,120)
                LetterboxDetector.detectBar(pixels,64,120)
            } else null
            bitmap.recycle()
            result.resumeWith(Result.success(bar))
        }, Handler(Looper.getMainLooper()))
    } catch (_: IllegalArgumentException) {
        bitmap.recycle()
        result.resumeWith(Result.success(null))
    }
}
