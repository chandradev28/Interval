package com.chandradev.interval

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.core.view.*
import com.nuvio.app.features.player.*
import kotlinx.coroutines.delay

class StreamActivity : ComponentActivity() {
    companion object {
        internal fun intent(context: Context, name: String, key: String, stream: StreamChoice) =
            Intent(context, StreamActivity::class.java).putExtra("name", name).putExtra("key", key)
                .putExtra("url", stream.url).putExtra("headers", Bundle().apply {
                    stream.headers.forEach { (header, value) -> putString(header, value) }
                })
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
        val url = intent.getStringExtra("url") ?: return finish()
        val key = intent.getStringExtra("key") ?: return finish()
        val media = PlaybackInfo(intent)
        val headers = intent.getBundleExtra("headers") ?: Bundle()
        val source = TrailerPlaybackSource(url, headers = headers.keySet().associateWith { headers.getString(it).orEmpty() })
        val prefs = getSharedPreferences("library", MODE_PRIVATE)
        val viewing = getSharedPreferences("watch-time", MODE_PRIVATE)
        val engine = playbackEngine(prefs)
        enableEdgeToEdge()
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                val segments = produceState<EpisodeSegments?>(null, media) { value = episodeSegments(media) }
                var attempt by remember { mutableIntStateOf(0) }
                var mpv by remember { mutableStateOf(engine == Engine.MPV) }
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
                        if (!frame.rendered || frame.positionMs <= 0 && !frame.isEnded || frame.durationMs in 1L..30_000L) return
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
                    LaunchedEffect(state.error) {
                        if (engine == Engine.AUTO && !mpv && state.error != null) {
                            save()
                            mpv = true
                        }
                    }
                    TrailerPlayer(source.copy(mpv = mpv), state, false, null, {
                        save()
                        mpv = engine == Engine.MPV
                        attempt++
                    }, Modifier.fillMaxSize(), overlay = { buffering, failed ->
                        if (!inPopup) StreamControls(state, media, buffering, failed,
                            intro = segments.value?.intro, popup = ::popup, close = { save(); finish() }, choose = { next, auto ->
                                save()
                                choosing = true
                                setResult(if (complete()) RESULT_OK else RESULT_FIRST_USER,
                                    Intent().putExtra("auto", auto).putExtra("season", next.season).putExtra("episode", next.number))
                                finish()
                            })
                    })

                }
            }
        }
    }
}
