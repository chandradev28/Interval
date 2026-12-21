// SPDX-License-Identifier: GPL-3.0-only
package com.nuvio.app.features.player

import android.content.Context
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.*

internal class MpvController(context: Context, private val headers: Map<String,String>) :
    MpvSurfaceView(context, "gpu"), PlayerEngineController {
    override var speed = 1f
        private set
    override var isCurrentMediaItemSeekable = false
        private set

    override fun initOptions() {
        mpv.setOptionString("config", "no")
        mpv.setOptionString("gpu-context", "android")
        mpv.setOptionString("opengl-es", "yes")
        mpv.setOptionString("hwdec", "mediacodec-copy,auto-safe")
        mpv.setOptionString("ao", "audiotrack,opensles")
        mpv.setOptionString("keep-open", "yes")
        mpv.setOptionString("tls-verify", "yes")
        mpv.setOptionString("network-timeout", "12")
        mpv.setOptionString("load-scripts", "no")
        mpv.setOptionString("ytdl", "no")
        mpv.setOptionString("access-references", "no")
        mpv.setOptionString("sub-auto", "no")
        mpv.setOptionString("audio-file-auto", "no")
        headers["User-Agent"]?.let { mpv.setOptionString("user-agent", it) }
        headers["Referer"]?.let { mpv.setOptionString("referrer", it) }
        headers["Origin"]?.takeUnless { ',' in it }?.let { mpv.setOptionString("http-header-fields", "Origin: $it") }
    }
    override fun observeProperties() = Unit

    suspend fun load(url: String) {
        surfaceReady.await()
        withContext(mpvDispatcher) {
            if (!released.get()) mpv.command("loadfile", url, "replace")
        }
    }

    suspend fun readFrame() = withContext(mpvDispatcher) {
        if (released.get()) return@withContext null
        val ended = mpv.getPropertyBoolean("eof-reached") == true
        val position = mpv.getPropertyDouble("time-pos")
        val duration = mpv.getPropertyDouble("duration") ?: 0.0
        val ready = position != null && (mpv.getPropertyInt("width") ?: 0) > 0
        isCurrentMediaItemSeekable = mpv.getPropertyBoolean("seekable") == true
        val loading = !ready || mpv.getPropertyBoolean("paused-for-cache") == true
        PlayerPlaybackSnapshot(((position ?: 0.0) * 1000).toLong(), (duration * 1000).toLong(),
            !loading && !ended && mpv.getPropertyBoolean("pause") == false, ended, loading, ready)
    }

    override fun pause() = executeMpv { mpv.setPropertyBoolean("pause", true) }
    override fun play() = executeMpv { mpv.setPropertyBoolean("pause", false) }
    override fun seekTo(time: Long) = executeMpv { mpv.command("seek", (time / 1000.0).toString(), "absolute") }
    override fun setPlaybackSpeed(rate: Float) {
        speed = rate
        executeMpv { mpv.setPropertyDouble("speed", rate.toDouble()) }
    }
    fun cycle(track: String) = executeMpv { mpv.command("cycle", track) }
}

@Composable
internal fun MpvPlayerSurface(url: String, headers: Map<String,String>, modifier: Modifier,
    autoplay: Boolean, controller: (PlayerEngineController) -> Unit,
    snapshot: (PlayerPlaybackSnapshot) -> Unit, error: (String) -> Unit) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val view = remember(url) { MpvController(context, headers) }
    var foreground by remember { mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) }
    var ready by remember { mutableStateOf(false) }
    val publish by rememberUpdatedState(snapshot)
    val fail by rememberUpdatedState(error)
    DisposableEffect(view) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) foreground = true
            if (event == Lifecycle.Event.ON_PAUSE) { foreground = false; if (ready) view.pause() }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer); view.releaseMpv() }
    }
    LaunchedEffect(view) {
        try {
            view.initialize(context.filesDir.path, context.cacheDir.path)
            controller(view)
            ready = true
            if (withTimeoutOrNull(6000) { view.load(url); true } != true) {
                fail("Unable to start the video surface")
                return@LaunchedEffect
            }
            var stalled = 0
            while (isActive) {
                val frame = view.readFrame() ?: break
                publish(frame)
                stalled = if (foreground && frame.isLoading) stalled + 1 else 0
                if (stalled >= 60) {
                    fail("This source did not start in either player. Choose another stream.")
                    break
                }
                delay(250)
            }
        } catch (e: CancellationException) { throw e }
        catch (_: LinkageError) { fail("MPV is unavailable on this device.") }
        catch (_: Exception) { fail("Unable to play this stream in MPV.") }
    }
    LaunchedEffect(ready, foreground, autoplay) {
        if (ready) { if (foreground && autoplay) view.play() else view.pause() }
    }
    AndroidView(factory = { view }, modifier = modifier)
}
