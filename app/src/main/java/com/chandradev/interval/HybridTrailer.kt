package com.chandradev.interval

import android.view.TextureView
import android.util.Log
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.*
import org.json.JSONObject
import org.json.JSONTokener
import java.net.URI
import java.net.URL
import javax.net.ssl.HttpsURLConnection

internal data class TrailerStreams(val video: String, val audio: String? = null)

private fun JSONObject.streamUrl(): String? {
    if (has("drmFamilies") || has("signatureCipher") || has("cipher")) return null
    val url = text("url") ?: return null
    val uri = runCatching { URI(url) }.getOrNull() ?: return null
    return url.takeIf { uri.scheme == "https" && uri.host?.endsWith(".googlevideo.com") == true &&
        uri.userInfo == null && uri.port in listOf(-1, 443) && uri.path == "/videoplayback" }
}

internal fun trailerStreams(data: JSONObject, id: String): TrailerStreams? {
    if (!videoId.matches(id) || data.optJSONObject("videoDetails")?.text("videoId") != id ||
        data.optJSONObject("playabilityStatus")?.text("status") != "OK") return null
    val streams = data.optJSONObject("streamingData") ?: return null
    fun video(rows: List<JSONObject>) = rows.filter {
        it.optString("mimeType").startsWith("video/mp4") && it.optInt("height") in 1..1080
    }.sortedByDescending { it.optInt("height") }.firstNotNullOfOrNull { it.streamUrl() }

    video(streams.rows("formats").filter { it.has("audioQuality") })?.let { return TrailerStreams(it) }
    val tracks = streams.rows("adaptiveFormats")
    val picture = video(tracks) ?: return null
    val sound = tracks.filter { it.optString("mimeType").startsWith("audio/mp4") }
        .sortedWith(compareByDescending<JSONObject> { it.optJSONObject("audioTrack")?.optBoolean("audioIsDefault") == true }
            .thenByDescending { it.optInt("bitrate") })
        .firstNotNullOfOrNull { it.streamUrl() } ?: return null
    return TrailerStreams(picture, sound)
}

internal fun resolveTrailer(id: String): TrailerStreams? {
    require(videoId.matches(id))
    val request = URL("https://www.youtube.com/watch?v=$id").openConnection() as HttpsURLConnection
    return try {
        request.connectTimeout = 1800
        request.readTimeout = 2200
        request.instanceFollowRedirects = false
        request.useCaches = false
        if (request.responseCode != 200) return null
        val page = request.inputStream.bufferedReader().use { input ->
            val chars = CharArray(8192)
            val out = StringBuilder()
            while (out.length < 2_000_000) {
                val n = input.read(chars)
                if (n < 0) break
                out.append(chars, 0, n)
                if (out.indexOf("ytInitialPlayerResponse = ") >= 0 &&
                    out.indexOf("</script>", out.indexOf("ytInitialPlayerResponse = ")) >= 0) break
            }
            out.toString()
        }
        val raw = page.substringAfter("ytInitialPlayerResponse = ", "")
        if (raw.isBlank()) return null
        trailerStreams(JSONTokener(raw).nextValue() as? JSONObject ?: return null, id)
    } finally {
        request.disconnect()
    }
}

@Composable
internal fun HybridTrailer(id: String, onPlaying: (Boolean) -> Unit, onPrompt: (Boolean) -> Unit, onFailure: () -> Unit, close: () -> Unit) {
    var source by remember(id) { mutableStateOf<TrailerStreams?>(null) }
    var fallback by remember(id) { mutableStateOf(false) }
    val finish by rememberUpdatedState(close)
    val show by rememberUpdatedState(onPlaying)
    val lifecycle = (LocalActivity.current as? ComponentActivity)?.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) finish()
        }
        lifecycle?.addObserver(observer)
        onDispose { lifecycle?.removeObserver(observer) }
    }
    LaunchedEffect(id) {
        val resolved = try {
            withTimeoutOrNull(3200) { withContext(Dispatchers.IO) { resolveTrailer(id) } }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("IntervalTrailer", "Resolver $id: ${e.javaClass.simpleName}")
            null
        }
        if (resolved == null) Log.i("IntervalTrailer", "$id: no direct stream, using embed")
        source = resolved
        fallback = resolved == null
    }
    if (fallback) {
        Trailer(id, onPlaying, onPrompt, onFailure, close)
        return
    }
    val streams = source ?: return
    val context = LocalContext.current
    val player = remember(streams) { runCatching { ExoPlayer.Builder(context).build() }.getOrNull() }
    if (player == null) {
        LaunchedEffect(streams) { fallback = true }
        return
    }
    var rendered by remember(streams) { mutableStateOf(false) }
    var muted by remember(streams) { mutableStateOf(true) }
    var paused by remember(streams) { mutableStateOf(false) }
    var ratio by remember(streams) { mutableFloatStateOf(16f / 9f) }
    var buffering by remember(player) { mutableStateOf(false) }
    fun recover(reason: String) {
        if (fallback) return
        Log.w("IntervalTrailer", "Native $id: $reason, trying embed")
        show(false)
        fallback = true
    }
    DisposableEffect(player) {
        var firstFrame = false
        fun confirm() {
            if (firstFrame && player.isPlaying && !rendered && !fallback) {
                rendered = true
                show(true)
            }
        }
        val listener = object : Player.Listener {
            override fun onRenderedFirstFrame() {
                firstFrame = true
                confirm()
            }
            override fun onIsPlayingChanged(isPlaying: Boolean) { confirm() }
            override fun onPlayerError(error: PlaybackException) { recover(error.errorCodeName) }
            override fun onPlaybackStateChanged(playbackState: Int) {
                buffering = playbackState == Player.STATE_BUFFERING
                if (playbackState == Player.STATE_ENDED && !fallback) finish()
            }
            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.height > 0 && videoSize.width > 0)
                    ratio = videoSize.width * videoSize.pixelWidthHeightRatio / videoSize.height
            }
        }
        player.addListener(listener)
        runCatching {
            player.volume = 0f
            if (streams.audio == null) {
                player.setMediaItem(MediaItem.fromUri(streams.video))
            } else {
                val factory = ProgressiveMediaSource.Factory(DefaultDataSource.Factory(context))
                player.setMediaSource(MergingMediaSource(
                    factory.createMediaSource(MediaItem.fromUri(streams.video)),
                    factory.createMediaSource(MediaItem.fromUri(streams.audio))
                ))
            }
            player.prepare()
            player.play()
        }.onFailure { recover(it.javaClass.simpleName) }
        onDispose {
            player.removeListener(listener)
            player.release()
        }
    }
    LaunchedEffect(player, rendered) {
        if (!rendered) { delay(6500); recover("first frame timeout") }
    }
    LaunchedEffect(player, rendered, buffering, paused) {
        if (rendered && buffering && !paused) { delay(10000); recover("buffer timeout") }
    }
    val opacity by animateFloatAsState(if (rendered) 1f else .01f, label = "Trailer fade")
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = opacity }, contentAlignment = Alignment.Center) {
        AndroidView(factory = { ctx -> TextureView(ctx).also { player.setVideoTextureView(it) } },
            modifier = Modifier.aspectRatio(ratio))
        if (rendered) Row(Modifier.align(Alignment.BottomEnd).padding(10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            IconButton({ paused = !paused; player.playWhenReady = !paused },
                Modifier.size(40.dp).glass(CircleShape, Color.Black.copy(.4f))) {
                Icon(if (paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause, if (paused) "Resume" else "Pause")
            }
            IconButton({ muted = !muted; player.volume = if (muted) 0f else 1f },
                Modifier.size(40.dp).glass(CircleShape, Color.Black.copy(.4f))) {
                Icon(if (muted) Icons.Rounded.VolumeOff else Icons.Rounded.VolumeUp, if (muted) "Unmute" else "Mute")
            }
        }
    }
}
