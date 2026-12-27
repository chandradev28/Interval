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
        mpv.setOptionString("tls-ca-file", java.io.File(context.filesDir, "cacert.pem").absolutePath)
        mpv.setOptionString("network-timeout", "30")
        mpv.setOptionString("load-scripts", "no")
        mpv.setOptionString("ytdl", "no")
        mpv.setOptionString("access-references", "no")
        mpv.setOptionString("sub-auto", "no")
        mpv.setOptionString("audio-file-auto", "no")
        mpv.setOptionString("user-agent", headers["User-Agent"] ?: PLAYBACK_AGENT)
        headers["Referer"]?.let { mpv.setOptionString("referrer", it) }
        val fields = headers.filterKeys { it != "User-Agent" && it != "Referer" }
            .map { (name, value) -> "$name: $value".replace("\\", "\\\\").replace(",", "\\,") }
        if (fields.isNotEmpty()) mpv.setOptionString("http-header-fields", fields.joinToString(","))
    }
    override fun observeProperties() = Unit

    suspend fun load(url: String) {
        surfaceReady.await()
        withContext(mpvDispatcher) {
            // Java file URIs use file:/path, which libmpv treats as a relative path.
            val path = if (url.startsWith("file:")) java.io.File(java.net.URI(url)).absolutePath else url
            if (!released.get()) mpv.command("loadfile", path, "replace")
        }
    }

    suspend fun unavailable() = withContext(mpvDispatcher) {
        !released.get() && mpv.getPropertyBoolean("idle-active") == true
    }

    suspend fun readFrame() = withContext(mpvDispatcher) {
        if (released.get()) return@withContext null
        val ended = mpv.getPropertyBoolean("eof-reached") == true
        val position = mpv.getPropertyDouble("time-pos")
        val duration = mpv.getPropertyDouble("duration") ?: 0.0
        val ready = position != null && (mpv.getPropertyInt("width") ?: 0) > 0
        isCurrentMediaItemSeekable = mpv.getPropertyBoolean("seekable") == true
        val buffering = !ended && mpv.getPropertyBoolean("paused-for-cache") == true
        val seeking = !ended && mpv.getPropertyBoolean("seeking") == true
        val loading = !ended && (!ready || buffering || seeking)
        PlayerPlaybackSnapshot(((position ?: 0.0) * 1000).toLong(), (duration * 1000).toLong(),
            !loading && !ended && mpv.getPropertyBoolean("pause") == false, ended, loading, ready, buffering, seeking)
    }

    override fun pause() = executeMpv { mpv.setPropertyBoolean("pause", true) }
    override fun play() = executeMpv { mpv.setPropertyBoolean("pause", false) }
    override fun seekTo(time: Long) = executeMpv { mpv.command("seek", (time / 1000.0).toString(), "absolute+exact") }
    override fun setPlaybackSpeed(rate: Float) {
        speed = rate
        executeMpv { mpv.setPropertyDouble("speed", rate.toDouble()) }
    }
    fun captionStyle(size: Int, lift: Int, font: String, color: Int, background: Int, bold: Boolean,
        shadow: Int, alpha: Int, outline: Int, edge: Int, strip: Boolean, styled: Boolean) = executeMpv {
        fun hex(argb: Int) = "#%08X".format(argb)
        mpv.setPropertyString("sub-font", when (font) {
            "Monospace" -> "monospace"
            "Serif" -> "serif"
            else -> "sans-serif"
        })
        mpv.setPropertyString("sub-color", hex(color))
        mpv.setPropertyString("sub-back-color", hex(background))
        mpv.setPropertyBoolean("sub-bold", bold)
        mpv.setPropertyDouble("sub-shadow-offset", shadow / 2.0)
        mpv.setPropertyString("sub-shadow-color", hex((alpha * 255 / 100) shl 24))
        mpv.setPropertyDouble("sub-border-size", outline.toDouble())
        mpv.setPropertyString("sub-border-color", hex(edge))
        mpv.setPropertyDouble("sub-font-size", size * 2.0)
        mpv.setPropertyDouble("sub-pos", 100.0 - lift / 3.5)
        mpv.setPropertyBoolean("sub-filter-sdh", strip)
        mpv.setPropertyString("sub-ass-override", if (styled) "no" else "force")
    }
    fun subtitleTiming(ms: Int, secondId: Int?, secondMs: Int) = executeMpv {
        mpv.setPropertyDouble("sub-delay", ms / 1000.0)
        mpv.setPropertyString("secondary-sid", secondId?.toString() ?: "no")
        mpv.setPropertyDouble("secondary-sub-delay", secondMs / 1000.0)
        mpv.setPropertyBoolean("secondary-sub-visibility", secondId != null)
    }
    fun captionsVisible(visible: Boolean) = executeMpv { mpv.setPropertyBoolean("sub-visibility", visible) }
    fun crop(enabled: Boolean) = executeMpv { mpv.setPropertyDouble("panscan", if (enabled) 1.0 else 0.0) }
    fun select(kind: String, id: Int?) = executeMpv {
        mpv.setPropertyString(if (kind == "audio") "aid" else "sid", id?.toString() ?: "no")
    }
    data class Track(val id: Int, val label: String, val selected: Boolean, val language: String?, val forced: Boolean)
    suspend fun tracks(kind: String) = withContext(mpvDispatcher) {
        if (released.get()) return@withContext emptyList<Track>()
        (0 until (mpv.getPropertyInt("track-list/count") ?: 0)).mapNotNull { index ->
            val prefix = "track-list/$index/"
            if (mpv.getPropertyString(prefix + "type") != kind) return@mapNotNull null
            val id = mpv.getPropertyInt(prefix + "id") ?: return@mapNotNull null
            val label = listOfNotNull(mpv.getPropertyString(prefix + "lang"), mpv.getPropertyString(prefix + "title"),
                mpv.getPropertyString(prefix + "codec")).joinToString(" · ").ifBlank { "Track $id" }
            Track(id, label, mpv.getPropertyBoolean(prefix + "selected") == true,
                mpv.getPropertyString(prefix + "lang"), mpv.getPropertyBoolean(prefix + "forced") == true)
        }
    }
    fun applyMix(mix: com.chandradev.interval.AudioMix) = executeMpv {
        mpv.setPropertyDouble("audio-delay", mix.delayMs / 1000.0)
        val filters = mutableListOf<String>()
        if (mix.night > 0) filters += "lavfi=[acompressor=threshold=0.125:ratio=" + (2 * mix.night) +
            ":attack=5:release=200:makeup=" + (1 + mix.compression * 2) + "]"
        if (mix.db != 0) filters += "lavfi=[volume=" + mix.gain + "]"
        mpv.setPropertyString("af", filters.joinToString(","))
    }
    suspend fun info() = withContext(mpvDispatcher) {
        if (released.get()) emptyMap() else listOf("video-format", "width", "height", "audio-codec-name",
            "audio-params/channel-count", "audio-params/samplerate", "current-tracks/audio/lang",
            "video-params/gamma", "video-params/pixelformat", "video-params/dolby-vision-profile",
            "current-tracks/audio/title")
            .associateWith { mpv.getPropertyString(it) }
    }
    fun cycle(track: String) = executeMpv { mpv.command("cycle", track) }
}

@Composable
internal fun MpvPlayerSurface(url: String, headers: Map<String,String>, modifier: Modifier,
    autoplay: Boolean, cropped: Boolean, controller: (PlayerEngineController) -> Unit,
    snapshot: (PlayerPlaybackSnapshot) -> Unit, error: (String) -> Unit) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val pipCapable = androidx.activity.compose.LocalActivity.current is com.chandradev.interval.StreamActivity
    val pauseEvent = if (pipCapable) Lifecycle.Event.ON_STOP else Lifecycle.Event.ON_PAUSE
    val resumeEvent = if (pipCapable) Lifecycle.Event.ON_START else Lifecycle.Event.ON_RESUME
    val view = remember(url) { MpvController(context, headers) }
    var foreground by remember { mutableStateOf(lifecycle.currentState.isAtLeast(if (pipCapable) Lifecycle.State.STARTED else Lifecycle.State.RESUMED)) }
    var ready by remember { mutableStateOf(false) }
    val playing by rememberUpdatedState(autoplay)
    val publish by rememberUpdatedState(snapshot)
    val fail by rememberUpdatedState(error)
    DisposableEffect(view) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == resumeEvent) foreground = true
            if (event == pauseEvent) { foreground = false; if (ready) view.pause() }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer); view.releaseMpv() }
    }
    LaunchedEffect(view) {
        try {
            if (!url.startsWith("file:")) withContext(Dispatchers.IO) {
                // libmpv's TLS backend needs a PEM path, not an Android asset URI.
                val target = java.io.File(context.filesDir, "cacert.pem")
                val temp = java.io.File.createTempFile("mpv-ca", ".pem", context.filesDir)
                try {
                    context.assets.open("cacert.pem").use { src -> temp.outputStream().use { src.copyTo(it) } }
                    java.nio.file.Files.move(temp.toPath(), target.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
                } finally { temp.delete() }
            }
            view.initialize(context.filesDir.path, context.cacheDir.path)
            controller(view)
            ready = true
            if (withTimeoutOrNull(6000) { view.load(url); true } != true) {
                fail("Unable to start the video surface")
                return@LaunchedEffect
            }
            var stalledSince: Long? = null
            while (isActive) {
                val frame = view.readFrame() ?: break
                publish(frame)
                val now = android.os.SystemClock.elapsedRealtime()
                stalledSince = if (foreground && frame.isLoading && (!frame.rendered || playing))
                    stalledSince ?: now else null
                if (now - (stalledSince ?: now) >= 1500 && view.unavailable()) {
                    fail("MPV could not open this source. Try another stream.")
                    break
                }
                if (now - (stalledSince ?: now) >= 40000) {
                    fail("Stream timed out. Retry or choose another source.")
                    break
                }
                delay(if (frame.isLoading) 100L else 250L)
            }
        } catch (e: CancellationException) { throw e }
        catch (_: LinkageError) { fail("MPV is unavailable on this device.") }
        catch (_: Exception) { fail("Unable to play this stream in MPV.") }
    }
    LaunchedEffect(ready, foreground, autoplay) {
        if (ready) { if (foreground && autoplay) view.play() else view.pause() }
    }
    LaunchedEffect(ready, cropped) { if (ready) view.crop(cropped) }
    AndroidView(factory = { view }, modifier = modifier)
}
