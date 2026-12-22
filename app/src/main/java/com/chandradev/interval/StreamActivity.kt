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
        enableEdgeToEdge()
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                var attempt by remember { mutableIntStateOf(0) }
                var mpv by remember { mutableStateOf(false) }
                androidx.compose.runtime.key(attempt, mpv) {
                    val state = remember {
                        TrailerPlaybackState().apply {
                            snapshot = PlayerPlaybackSnapshot(positionMs = prefs.getLong("position-$key", 0L))
                        }
                    }
                    fun save() {
                        val frame = state.snapshot
                        if (!frame.rendered) return
                        prefs.edit().putLong("position-$key", if (frame.isEnded) 0L else frame.positionMs)
                            .putLong("duration-$key",frame.durationMs).apply()
                        if (frame.isEnded && !isFinishing) setResult(RESULT_OK)
                    }
                    DisposableEffect(state) {
                        persist = { save() }
                        onDispose { save(); persist = null }
                    }
                    LaunchedEffect(state) { while (true) { delay(5000); save() } }
                    LaunchedEffect(state.snapshot.isEnded) { if (state.snapshot.isEnded) save() }
                    LaunchedEffect(state.error) {
                        if (!mpv && state.error != null) {
                            save()
                            mpv = true
                        }
                    }
                    TrailerPlayer(source.copy(mpv = mpv), state, false, null, {
                        save()
                        mpv = false
                        attempt++
                    }, Modifier.fillMaxSize(), overlay = { buffering, failed ->
                        if (!inPopup) StreamControls(state, media, buffering, failed,
                            popup = ::popup, close = { finish() }, choose = { next, auto ->
                                save()
                                setResult(if (state.snapshot.isEnded) RESULT_OK else RESULT_FIRST_USER,
                                    Intent().putExtra("auto", auto).putExtra("season", next.season).putExtra("episode", next.number))
                                finish()
                            })
                    })

                }
            }
        }
    }
}
