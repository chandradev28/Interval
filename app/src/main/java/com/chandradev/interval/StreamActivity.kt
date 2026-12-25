package com.chandradev.interval

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.core.view.*
import com.nuvio.app.features.player.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull

class StreamActivity : ComponentActivity() {
    companion object {
        internal fun intent(context: Context, name: String, key: String, stream: StreamChoice) =
            Intent(context, StreamActivity::class.java).putExtra("name", name).putExtra("key", key)
                .putExtra("youtube", stream.youtube)
                .putExtra("mimeType", stream.mimeType).putExtra("url", stream.url).putExtra("headers", Bundle().apply {
                    stream.headers.forEach { (header, value) -> putString(header, value) }
                })
    }

    @Composable
    private fun Opening(media: PlaybackInfo, message: String) {
        Box(Modifier.fillMaxSize()) {
            BufferingArt(media, message)
            IconButton({ finish() }, Modifier.align(Alignment.TopEnd).safeDrawingPadding()) {
                Icon(Icons.Rounded.ArrowBack, "Back to streams", tint = Color.White)
            }
        }
    }

    private var inPopup by mutableStateOf(false)

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: android.content.res.Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        inPopup = isInPictureInPictureMode
    }

    private fun popup() {
        val params = android.app.PictureInPictureParams.Builder().setAspectRatio(android.util.Rational(16, 9)).build()
        if (!runCatching { enterPictureInPictureMode(params) }.getOrDefault(false))
            android.widget.Toast.makeText(this, "Picture-in-picture is unavailable. Check your app permissions.", android.widget.Toast.LENGTH_LONG).show()
    }

    private var persist: (() -> Unit)? = null

    override fun finish() {
        persist?.invoke()
        super.finish()
    }

    override fun onPause() {
        persist?.invoke()
        super.onPause()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val intent = this.intent
        val url = intent.getStringExtra("url") ?: return finish()
        val key = intent.getStringExtra("key") ?: return finish()
        val media = PlaybackInfo(intent)
        val headers = intent.getBundleExtra("headers") ?: Bundle()
        val original = TrailerPlaybackSource(url, mimeType = intent.getStringExtra("mimeType"),
            headers = headers.keySet().associateWith { headers.getString(it).orEmpty() })
        val prefs = getSharedPreferences("library", MODE_PRIVATE)
        val viewing = getSharedPreferences("watch-time", MODE_PRIVATE)
        val youtube = intent.getBooleanExtra("youtube", false) && videoId.matches(url)
        // An extracted YouTube source may require separate audio and video tracks.
        val engine = if (youtube || original.headers.keys.any(::credentialHeader)) Engine.MEDIA3 else playbackEngine(prefs)
        fun embed() {
            startActivity(TrailerActivity.intentFor(this, url, media.title).putExtra("embedOnly", true))
            finish()
        }
        enableEdgeToEdge()
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                val segments = produceState<EpisodeSegments?>(null, media) { value = episodeSegments(media) }
                var source by remember { mutableStateOf(original) }
                if (youtube && source == original) {
                    Opening(media, "Opening stream…")
                    LaunchedEffect(url) {
                        val streams = try {
                            withTimeoutOrNull(8500) {
                                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { resolveTrailer(url) }
                            }
                        } catch (e: CancellationException) { throw e }
                        catch (_: Exception) { null }
                        if (streams == null) embed()
                        else source = TrailerPlaybackSource(streams.video, streams.audio)
                    }
                    return@MaterialTheme
                }
                var triedRenewal by remember { mutableStateOf(false) }
                var attempt by remember { mutableIntStateOf(0) }
                var mpv by remember { mutableStateOf(engine == Engine.MPV) }
                var previousError by remember { mutableStateOf<String?>(null) }
                androidx.compose.runtime.key(attempt, mpv) {
                    val state = remember {
                        TrailerPlaybackState().apply {
                            snapshot = PlayerPlaybackSnapshot(positionMs = prefs.getLong("position-$key", 0L))
                        }
                    }
                    TrackViewing(state, viewing, key, media.title)
                    var choosing by remember { mutableStateOf(false) }
                    fun complete() = with(state.snapshot) {
                        finishedPlayback(positionMs, durationMs, isEnded, segments.value?.credits)
                    }
                    fun save() {
                        val frame = state.snapshot
                        if (frame.seeking || !frame.rendered || frame.positionMs <= 0 && !frame.isEnded || frame.durationMs in 1L..30_000L) return
                        val id = key.substringBeforeLast(':')
                        val done = complete()
                        prefs.edit().putLong("position-$key", if (done) 0L else frame.positionMs)
                            .putLong("duration-$key", frame.durationMs)
                            .putString("cw-key-$id", key.substringAfterLast(':'))
                            .putString("cw-source-$id", intent.getStringExtra("sourceId"))
                            .putString("cw-stream-$id", intent.getStringExtra("streamId"))
                            .putLong("cw-time-$id", System.currentTimeMillis())
                            .remove("cw-hidden-$id").apply()
                        if (!choosing) setResult(if (done) RESULT_OK else RESULT_CANCELED)
                    }
                    DisposableEffect(state) {
                        persist = { save() }
                        onDispose { save(); persist = null }
                    }
                    LaunchedEffect(state) { while (true) { delay(5000); save() } }
                    LaunchedEffect(state.snapshot.isEnded) { if (state.snapshot.isEnded) save() }
                    val renew = state.error != null && state.linkExpired && !triedRenewal
                    LaunchedEffect(state.error) {
                        if (state.error == null) return@LaunchedEffect
                        save()
                        if (youtube) {
                            embed()
                        } else if (renew) {
                            val replacement = try {
                                withTimeoutOrNull(12000) {
                                    renewStream(prefs.getString("stream-addons", "[]").orEmpty(),
                                        intent.getStringExtra("sourceId"), intent.getStringExtra("streamId"),
                                        media.imdb, episodeFromKey(key.substringAfterLast(':')))
                                }
                            } catch (e: CancellationException) { throw e }
                            catch (_: Exception) { null }
                            triedRenewal = true
                            if (replacement != null) {
                                if (replacement.headers.keys.any(::credentialHeader)) mpv = false
                                source = TrailerPlaybackSource(replacement.url, headers = replacement.headers,
                                    mimeType = replacement.mimeType)
                                attempt++
                            }
                        } else if (previousError == null && !state.linkExpired &&
                            (mpv || engine == Engine.AUTO && source.headers.keys.none(::credentialHeader))) {
                            previousError = state.error
                            mpv = !mpv
                        }
                    }
                    if (renew) Opening(media, "Refreshing link…")
                    else TrailerPlayer(source.copy(mpv = mpv), state, false,
                        previousError?.let { first -> state.error?.let { second -> "$first\n$second" } }, {
                        save()
                        previousError = null
                        triedRenewal = false
                        mpv = engine == Engine.MPV && source.headers.keys.none(::credentialHeader)
                        attempt++
                    }, Modifier.fillMaxSize(), overlay = { opening, failed ->
                        if (!inPopup) StreamControls(state, media, opening, failed,
                            intro = segments.value?.intro, popup = ::popup, switch = { addon, stream ->
                                save()
                                val replacement = StreamActivity.intent(this, media.title, key, stream)
                                val updated = Intent(intent).putExtras(replacement)
                                    .putExtra("sourceId", sourceId(addon.manifest)).putExtra("streamId", stream.identity())
                                    .putExtra("provider", addon.name)
                                    .putExtra("detail", listOf(stream.name, stream.description).joinToString("\n"))
                                    .putStringArrayListExtra("captions", ArrayList(stream.subtitles.map { it.encode() }))
                                setIntent(updated)
                                recreate()
                            }, close = { save(); finish() }, choose = { next, auto ->
                                save()
                                choosing = true
                                setResult(if (complete()) RESULT_OK else RESULT_FIRST_USER,
                                    Intent().putExtra("sourceId", media.sourceId).putExtra("auto", auto).putExtra("season", next.season).putExtra("episode", next.number))
                                finish()
                            })
                    })

                }
            }
        }
    }
}
