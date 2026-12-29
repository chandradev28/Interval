package com.chandradev.interval

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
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
                .putExtra("youtube", stream.youtube).putExtra("filename", stream.filename)
                .putStringArrayListExtra("badgeMetadata", ArrayList(stream.badgeMetadata))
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
    private val hub by lazy { TrackingStore.get(applicationContext) }
    private val trackingSession by lazy { intent.playbackTracker(intent.getStringExtra("key").orEmpty(), hub) }
    private var externalPending = false

    private var savedPosition: Pair<Long, Boolean>? = null
    private fun saveProgress(key: String, position: Long, duration: Long, done: Boolean) {
        if (savedPosition == (position to done)) return
        savedPosition = position to done
        val id = key.substringBeforeLast(':')
        val edit = getSharedPreferences("library", MODE_PRIVATE).edit()
        if (duration > 0) edit.putLong("duration-$key", duration)
        edit.putLong("position-$key", if (done) 0L else position)
            .putString("cw-key-$id", key.substringAfterLast(':'))
            .putString("cw-source-$id", intent.getStringExtra("sourceId"))
            .putString("cw-stream-$id", intent.getStringExtra("streamId"))
            .putLong("cw-time-$id", System.currentTimeMillis())
            .remove("cw-hidden-$id").apply()
    }

    private val externalPlayer = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        externalPending = false
        val key = intent.getStringExtra("key")
        val progress = runCatching { result.data?.playerReturn(result.resultCode == RESULT_OK, hub.threshold) }.getOrNull()
        if (key != null && progress != null) {
            val done = progress.completed
            saveProgress(key, progress.position, progress.duration, done)
            trackingSession.sample(PlayerPlaybackSnapshot(progress.position, progress.duration, rendered = true,
                isLoading = false, isEnded = done), done, hub.threshold, closing = true)
            if (done) setResult(RESULT_OK)
        }
        finish()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("external-pending", externalPending)
        super.onSaveInstanceState(outState)
    }

    override fun finish() {
        persist?.invoke()
        super.finish()
    }

    override fun onPause() {
        if (!isInPictureInPictureMode) persist?.invoke()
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
        val remote = intent.getDoubleExtra("remotePercent", 0.0).takeIf {
            it > 0 && it < 100 && intent.getLongExtra("remoteTime", 0) > prefs.getLong("cw-time-" + key.substringBeforeLast(':'), 0)
        }
        val duration = prefs.getLong("duration-$key", 0L)
        val localPosition = if (intent.getLongExtra("completedAt", -1L) >=
            prefs.getLong("cw-time-" + key.substringBeforeLast(':'), 0L)) 0L else prefs.getLong("position-$key", 0L)
        val initialPosition = if (remote == null) localPosition else (duration * remote / 100).toLong()
        val youtube = intent.getBooleanExtra("youtube", false) && videoId.matches(url)
        val options = playerOptions(prefs)
        externalPending = savedInstanceState?.getBoolean("external-pending") == true
        if (externalPending) return
        if (options.external && savedInstanceState == null && original.headers.keys.none(::credentialHeader)) {
            try {
                val target = if (youtube) Intent(Intent.ACTION_VIEW, android.net.Uri.parse(watchTrailerUrl(url)))
                    else externalVideo(original, intent.getStringExtra("name") ?: media.title,
                        initialPosition, media.captions)
                externalPending = true
                try {
                    externalPlayer.launch(target)
                } catch (e: android.content.ActivityNotFoundException) {
                    // Some players only register video/*, including for HLS and DASH.
                    if (youtube || target.type == "video/*") throw e
                    externalPlayer.launch(target.setDataAndType(target.data, "video/*"))
                }
                return
            } catch (_: RuntimeException) {
                externalPending = false
                android.widget.Toast.makeText(this, "No compatible player found. Playing in Interval.",
                    android.widget.Toast.LENGTH_SHORT).show()
            }
        }
        // Only Media3 handles separate YouTube audio or origin-scoped credentials.
        fun needsMedia3(source: TrailerPlaybackSource) = youtube || source.headers.keys.any(::credentialHeader)
        val metadata = listOfNotNull(media.detail, intent.getStringExtra("filename")).joinToString(" ")
        fun primary(source: TrailerPlaybackSource) = options.initialEngine(
            intent.getBooleanExtra("anime", false), metadata, needsMedia3(source))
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
                var engine by remember { mutableStateOf(primary(original)) }
                var remoteApplied by remember { mutableStateOf(remote == null) }
                var previousError by remember { mutableStateOf<String?>(null) }
                androidx.compose.runtime.key(attempt, engine) {
                    val state = remember {
                        TrailerPlaybackState().apply {
                            snapshot = PlayerPlaybackSnapshot(positionMs = when {
                                !remoteApplied -> 0L
                                savedPosition == null -> localPosition
                                else -> prefs.getLong("position-$key", 0L)
                            })
                        }
                    }
                    TrackViewing(state, viewing, key, media.title)
                    var choosing by remember { mutableStateOf(false) }
                    fun complete() = with(state.snapshot) {
                        finishedPlayback(positionMs, durationMs, isEnded, segments.value?.credits, hub.threshold)
                    }
                    LaunchedEffect(state, state.canSeek, state.snapshot.durationMs, state.snapshot.rendered) {
                        if (!remoteApplied && remote != null && state.canSeek && state.snapshot.durationMs > 0) {
                            state.seekTo((state.snapshot.durationMs * remote / 100.0).toLong())
                            remoteApplied = true
                        } else if (!remoteApplied && state.snapshot.rendered) {
                            delay(5000)
                            if (!state.canSeek) {
                                remoteApplied = true
                                android.widget.Toast.makeText(this@StreamActivity,
                                    "This stream cannot seek to your saved progress.", android.widget.Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                    fun save(closing: Boolean = false) {
                        if (!remoteApplied) return
                        val frame = state.snapshot
                        trackingSession.sample(frame, complete(), hub.threshold, closing)
                        if (frame.seeking || !frame.rendered || frame.positionMs <= 0 && !frame.isEnded || frame.durationMs in 1L..30_000L) return
                        val done = complete()
                        saveProgress(key, frame.positionMs, frame.durationMs, done)
                        if (!choosing) setResult(if (done) RESULT_OK else RESULT_CANCELED)
                    }
                    DisposableEffect(state) {
                        persist = { save(true) }
                        onDispose { save(true); persist = null }
                    }
                    LaunchedEffect(state) { while (true) { delay(5000); save() } }
                    LaunchedEffect(state, state.snapshot.isPlaying, state.snapshot.isEnded, state.snapshot.buffering, remoteApplied) {
                        if (remoteApplied) save()
                    }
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
                                        media.imdb, episodeFromKey(key.substringAfterLast(':')), prefs.plugins(), media.tmdb)
                                }
                            } catch (e: CancellationException) { throw e }
                            catch (_: Exception) { null }
                            triedRenewal = true
                            if (replacement != null) {
                                source = TrailerPlaybackSource(replacement.url, headers = replacement.headers,
                                    mimeType = replacement.mimeType)
                                if (needsMedia3(source)) engine = Engine.MEDIA3
                                attempt++
                                return@LaunchedEffect
                            }
                        }
                        options.fallback(engine, previousError != null, needsMedia3(source))?.let { alternate ->
                            previousError = state.error
                            engine = alternate
                        }
                    }
                    if (renew) Opening(media, "Refreshing link…")
                    else TrailerPlayer(source.copy(mpv = engine == Engine.MPV), state, false,
                        previousError?.let { first -> state.error?.let { second -> "$first\n$second" } }, {
                        save()
                        previousError = null
                        triedRenewal = false
                        engine = primary(source)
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
