package com.chandradev.interval

import android.view.TextureView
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

// Only use an immediately playable, combined audio + video stream for this exact ID.
// Encrypted, restricted and unsupported formats stay with the official embedded player.
internal fun directTrailer(data: JSONObject, id: String): String? {
    if (!videoId.matches(id) || data.optJSONObject("videoDetails")?.text("videoId") != id ||
        data.optJSONObject("playabilityStatus")?.text("status") != "OK") return null
    return data.optJSONObject("streamingData")?.rows("formats").orEmpty()
        .filter { it.optString("mimeType").startsWith("video/mp4") && !it.has("drmFamilies") &&
            it.optInt("height") in 1..1080 && it.has("audioQuality") }
        .sortedByDescending { it.optInt("height") }
        .mapNotNull { it.text("url") }
        .firstOrNull { raw ->
            val uri = runCatching { URI(raw) }.getOrNull()
            uri != null && uri.scheme == "https" && uri.host?.endsWith(".googlevideo.com") == true &&
                uri.userInfo == null && uri.port in listOf(-1, 443) && uri.path == "/videoplayback"
        }
}

private fun resolveTrailer(id: String): String? {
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
        directTrailer(JSONTokener(raw).nextValue() as? JSONObject ?: return null, id)
    } finally {
        request.disconnect()
    }
}

@Composable
internal fun HybridTrailer(id: String, onAvailable: () -> Unit, onFailure: () -> Unit, close: () -> Unit) {
    var source by remember(id) { mutableStateOf<String?>(null) }
    var fallback by remember(id) { mutableStateOf(false) }
    val finish by rememberUpdatedState(close)
    val show by rememberUpdatedState(onAvailable)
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
        } catch (_: Exception) { null }
        source = resolved
        fallback = resolved == null
    }
    if (fallback) {
        Trailer(id, onAvailable, onFailure, close)
        return
    }
    val url = source ?: return
    val context = LocalContext.current
    val player = remember(url) { runCatching { ExoPlayer.Builder(context).build() }.getOrNull() }
    if (player == null) {
        LaunchedEffect(url) { fallback = true }
        return
    }
    var rendered by remember(url) { mutableStateOf(false) }
    var muted by remember(url) { mutableStateOf(true) }
    var paused by remember(url) { mutableStateOf(false) }
    var ratio by remember(url) { mutableFloatStateOf(16f / 9f) }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onRenderedFirstFrame() {
                rendered = true
                show()
            }
            override fun onPlayerError(error: PlaybackException) { fallback = true }
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED) finish()
            }
            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.height > 0 && videoSize.width > 0)
                    ratio = videoSize.width * videoSize.pixelWidthHeightRatio / videoSize.height
            }
        }
        player.addListener(listener)
        runCatching {
            player.volume = 0f
            player.setMediaItem(MediaItem.fromUri(url))
            player.prepare()
            player.play()
        }.onFailure { fallback = true }
        onDispose {
            player.removeListener(listener)
            player.release()
        }
    }
    LaunchedEffect(player, rendered) {
        if (!rendered) { delay(6000); fallback = true }
    }
    val opacity by animateFloatAsState(if (rendered) 1f else 0f, label = "Trailer fade")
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
