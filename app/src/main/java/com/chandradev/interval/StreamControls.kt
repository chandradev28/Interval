package com.chandradev.interval

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.media3.common.C
import androidx.media3.common.TrackSelectionOverride
import coil3.compose.AsyncImage
import com.nuvio.app.features.player.*
import kotlinx.coroutines.delay

internal class PlaybackInfo(intent: Intent) {
    val sourceId = intent.getStringExtra("sourceId")
    val streamId = intent.getStringExtra("streamId")
    val provider = intent.getStringExtra("provider")
    val tmdb = intent.getIntExtra("tmdb", 0)
    val tvdb = intent.getIntExtra("tvdb", 0)
    val backdrop = intent.getStringExtra("backdrop")
    val watched = intent.getStringArrayListExtra("watched").orEmpty().toSet()
    val episodeName = intent.getStringExtra("episodeName")
    val imdb = intent.getStringExtra("imdb")
    val captions = intent.getStringArrayListExtra("captions").orEmpty().map { CaptionLink(it.substringBefore("\n"), it.substringAfter("\n")) }
    val title = intent.getStringExtra("title").orEmpty()
    val logo = intent.getStringExtra("logo")
    val art = intent.getStringExtra("art")
    val overview = intent.getStringExtra("overview").orEmpty()
    val detail = intent.getStringExtra("detail").orEmpty()
    val reduceMotion = intent.getBooleanExtra("reduceMotion", false)
    val season = intent.getIntExtra("season", -1)
    val episode = intent.getIntExtra("episode", 0)
    val subtitle = if (season < 0) "" else listOfNotNull("S$season E$episode",
        intent.getStringExtra("episodeName")).joinToString("  •  ")
    val counts = intArrayOf(intent.getIntExtra("specials", 0)) + (intent.getIntArrayExtra("seasons") ?: intArrayOf())
    val seasons = counts.indices.filter { counts[it] > 0 }
    val next = nextEpisode(counts, season, episode)
}

internal fun nextEpisode(counts: IntArray, season: Int, episode: Int): EpisodeId? {
    val seasons = counts.indices.filter { counts[it] > 0 }
    return when {
        season !in seasons || episode !in 1..counts[season] -> null
        episode < counts[season] -> EpisodeId(season, episode + 1)
        season == 0 -> null
        else -> seasons.firstOrNull { it > season }?.let { EpisodeId(it, 1) }
    }
}

internal fun playbackMessage(frame: PlayerPlaybackSnapshot, opening: Boolean): String? = when {
    frame.isEnded -> null
    frame.buffering -> "Buffering…"
    frame.seeking -> "Seeking…"
    opening -> "Opening stream…"
    else -> null
}

// Two distinct beats followed by a rest. The transition always has different start and end values.
internal fun heartbeat(phase: Float): Float {
    fun beat(center: Float, width: Float): Float {
        val x = (1f - kotlin.math.abs(phase - center) / width).coerceIn(0f, 1f)
        return x * x * (3f - 2f * x)
    }
    return maxOf(beat(.14f, .14f), beat(.38f, .14f) * .7f)
}

@Composable
internal fun BufferingArt(media: PlaybackInfo, message: String, compact: Boolean = false) {
    val phase = if (media.reduceMotion) null else rememberInfiniteTransition(label = "Heartbeat")
        .animateFloat(0f, 1f, infiniteRepeatable(tween(1260, easing = LinearEasing)), label = "Beat phase")
    Box(if (compact) Modifier.fillMaxWidth() else Modifier.fillMaxSize().background(Color.Black),
        contentAlignment = Alignment.Center) {
        if (!compact) {
            AsyncImage(media.art, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
            Box(Modifier.matchParentSize().background(Color.Black.copy(.62f)))
        }
        var loaded by remember(media.logo) { mutableStateOf(false) }
        Column(horizontalAlignment = Alignment.CenterHorizontally,
            modifier = if (compact) Modifier.background(Color.Black.copy(.62f), RoundedCornerShape(20.dp))
                .padding(horizontal = 20.dp, vertical = 8.dp) else Modifier) {
            val bounds = if (compact) Modifier.size(124.dp, 42.dp)
                else Modifier.fillMaxWidth(.46f).fillMaxHeight(.38f)
            Box(bounds.graphicsLayer {
                scaleX = 1f + .13f * heartbeat(phase?.value ?: 0f)
                scaleY = scaleX
            }, contentAlignment = Alignment.Center) {
                if (!loaded) Text(media.title, color = Color.White, fontWeight = FontWeight.Bold,
                    fontFamily = outfit, fontSize = if (compact) 15.sp else 26.sp, maxLines = 2,
                    overflow = TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                AsyncImage(media.logo, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit,
                    onSuccess = { loaded = true }, onError = { loaded = false })
            }
            Text(message, Modifier.padding(top = if (compact) 6.dp else 22.dp).graphicsLayer {
                val beat = heartbeat(phase?.value ?: 0f)
                scaleX = 1f + beat * .10f
                scaleY = scaleX
                alpha = if (phase == null) 1f else .63f + beat * .37f
            }, fontFamily = outfit, fontSize = if (compact) 13.sp else 15.sp,
                color = Color.White, letterSpacing = .7.sp)
        }
    }
}

internal enum class PlaybackMenu(val heading: String) {
    Sources("Sources"), Audio("Audio Tracks"), Captions("Subtitles"), Episodes("Episodes"), Speed("Playback speed"),
    Details("Details"), Quality("Video quality")
}

@Composable
private fun Control(icon: ImageVector, label: String, action: () -> Unit) {
    IconButton(onClick = action) { Icon(icon, label, tint = Color.White, modifier = Modifier.size(24.dp)) }
}

@Composable
internal fun StreamControls(state: TrailerPlaybackState, media: PlaybackInfo, opening: Boolean,
    failed: Boolean, intro: LongRange?, popup: () -> Unit, switch: (StreamAddon, StreamChoice) -> Unit, close: () -> Unit, choose: (EpisodeId, Boolean) -> Unit) {
    val prefs = androidx.compose.ui.platform.LocalContext.current.getSharedPreferences("library", 0)
    val captions = remember(media) { CaptionState(prefs) }
    InitialCaptions(captions, state, media)
    var autoplay by remember { mutableStateOf(prefs.getBoolean("autoplayNext", true)) }
    var shown by remember { mutableStateOf(true) }
    var expanded by rememberSaveable { mutableStateOf(false) }
    var locked by remember { mutableStateOf(false) }
    var panel by remember { mutableStateOf<PlaybackMenu?>(null) }
    var mix by remember { mutableStateOf(AudioMix(db = prefs.getInt("saved-gain", 0))) }
    val controller = state.controller
    LaunchedEffect(controller, mix) {
        controller?.processor?.mix = mix
        (controller as? MpvController)?.applyMix(mix)
    }
    if (panel != null) DisposableEffect(state) {
        state.panelOpen = true
        onDispose { state.panelOpen = false }
    }
    val frame = state.snapshot
    val position = state.displayPositionMs
    val buffering = opening && !frame.rendered
    val message = playbackMessage(frame, buffering)
    var waiting by remember { mutableStateOf(false) }
    LaunchedEffect(message != null) {
        if (message != null) delay(280)
        waiting = message != null
    }
    val scrubbing = state.scrubPositionMs != null
    LaunchedEffect(shown, frame.isPlaying, scrubbing, panel, locked, expanded) {
        if (shown && frame.isPlaying && !scrubbing && panel == null) {
            delay(3200)
            shown = false
        }
    }
    BackHandler(panel != null || locked) { if (panel != null) panel = null else locked = false }
    ProvideTextStyle(LocalTextStyle.current.copy(fontFamily = outfit, color = Color.White)) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val metrics = PlayerLayoutMetrics.fromWidth(maxWidth)
            val small = maxHeight < 300.dp
            if (!failed && !buffering) {
                CaptionOverlay(captions, state)
            }
            if (!failed && message != null) {
                if (buffering) BufferingArt(media, message)
                else if (waiting && !scrubbing) Box(Modifier.align(Alignment.Center)) {
                    BufferingArt(media, message, compact = true)
                }
            }
            if (!failed && !buffering && panel == null) {
                if (locked) Box(Modifier.fillMaxSize().clickable { shown = !shown })
                else GestureSurface(state) { shown = !shown }
            }
            AnimatedVisibility(visible = panel == null && (shown || !frame.isPlaying || scrubbing || buffering || failed),
                enter = fadeIn(), exit = fadeOut()) {
                Box(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = metrics.horizontalPadding)) {
                    Row(Modifier.align(Alignment.TopEnd), verticalAlignment = Alignment.CenterVertically) {
                        if (!failed && !buffering) Control(if (locked) Icons.Rounded.LockOpen else Icons.Rounded.Lock,
                            if (locked) "Unlock" else "Lock controls") { locked = !locked; shown = true }
                        if (!locked || failed || buffering) Control(Icons.Rounded.ArrowBack, "Back to streams", close)
                    }
                    if (!failed && !buffering && !locked) {
                        if (message == null || !waiting || scrubbing) CenterControls(frame, metrics,
                            { state.seekTo(position - PlayerDoubleTapSeekStepMs) },
                            { state.seekTo(position + PlayerDoubleTapSeekStepMs) },
                            { shown = true; state.togglePlayback() },
                            Modifier.align(Alignment.Center).padding(bottom = if (small) 42.dp else 56.dp))
                        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                            .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(.71f))))) {
                            Text(media.title, fontSize = if (small) 17.sp else 22.sp, fontWeight = FontWeight.SemiBold,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (media.subtitle.isNotEmpty()) Text(media.subtitle, fontSize = 14.sp, color = muted,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                            PlayerSeekBar(frame.durationMs, position, metrics, { state.scrubPositionMs = it },
                                { state.seekTo(state.scrubPositionMs ?: it) }, showTimes = false,
                                seekable = state.canSeek, scrubbing = scrubbing || frame.seeking)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                                    Row(Modifier.weight(1f, fill = false).horizontalScroll(rememberScrollState())) {
                                        media.next?.let { next -> Control(Icons.Rounded.SkipNext, "Next episode") { choose(next, false) } }
                                        Control(Icons.Rounded.ClosedCaption, "Subtitles") { panel = PlaybackMenu.Captions }
                                        Control(Icons.Rounded.Speaker, "Audio") { panel = PlaybackMenu.Audio }
                                        Control(Icons.Rounded.CloudQueue, "Sources") { panel = PlaybackMenu.Sources }
                                        if (media.season >= 0 && media.seasons.isNotEmpty()) Control(Icons.Rounded.VideoLibrary, "Episodes") { panel = PlaybackMenu.Episodes }
                                        val duration = if (media.reduceMotion) 0 else 200
                                        AnimatedVisibility(
                                            visible = expanded,
                                            enter = expandHorizontally(tween(duration), expandFrom = Alignment.Start) + fadeIn(tween(duration)),
                                            exit = shrinkHorizontally(tween(duration), shrinkTowards = Alignment.Start) + fadeOut(tween(duration))
                                        ) {
                                            Row {
                                                Control(Icons.Rounded.Speed, "Speed") { panel = PlaybackMenu.Speed }
                                                Control(if (state.cropped) Icons.Rounded.FitScreen else Icons.Rounded.CropFree,
                                                    if (state.cropped) "Fit screen" else "Crop to fill") { state.cropped = !state.cropped }
                                                Control(Icons.Rounded.PictureInPictureAlt, "Picture in picture", popup)
                                                Control(Icons.Rounded.Info, "Details") { panel = PlaybackMenu.Details }
                                                if (state.controller?.exo != null) Control(Icons.Rounded.HighQuality, "Video quality") { panel = PlaybackMenu.Quality }
                                            }
                                        }
                                    }
                                    Control(
                                        if (expanded) Icons.Rounded.ChevronLeft else Icons.Rounded.ChevronRight,
                                        if (expanded) "Collapse player options" else "Expand player options"
                                    ) { expanded = !expanded }
                                }
                                Text(formatPlaybackTime(position) + " / " + formatPlaybackTime(frame.durationMs),
                                    fontSize = 13.sp, modifier = Modifier.padding(start = 6.dp))
                            }
                        }
                    }
                }
            }
            if (!locked && !failed && !buffering && panel == null) {
                if (position in (intro ?: LongRange.EMPTY)) {
                    GlassButton({ state.seekTo(intro!!.last + 1) },
                        Modifier.align(Alignment.CenterEnd).padding(end = 28.dp)) { Text("Skip intro") }
                }
                if (frame.isEnded && autoplay) media.next?.let { next ->
                    var remaining by remember { mutableIntStateOf(8) }
                    LaunchedEffect(next) {
                        while (remaining > 0) { delay(1000); remaining-- }
                        choose(next, true)
                    }
                    Row(Modifier.align(Alignment.Center).background(actionColor, pill).padding(horizontal = 12.dp)) {
                        TextButton({ choose(next, true) }) { Text("Play " + next.key + " in " + remaining, color = sun) }
                        TextButton({ autoplay = false }) { Text("Cancel", color = Color.White) }
                    }
                }
            }
            panel?.let { current ->
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterEnd) {
                    PlaybackPanel(current, state, media, captions, mix, { mix = it }, switch, autoplay, {
                        autoplay = !autoplay
                        prefs.edit().putBoolean("autoplayNext", autoplay).apply()
                    }, { panel = null; shown = true }) { choose(it, false) }
                }
            }
        }
    }
}

@Composable
internal fun Option(label: String, selected: Boolean, select: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = select).heightIn(min = 46.dp).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), color = if (selected) sun else Color.White, fontSize = 16.sp)
        if (selected) Icon(Icons.Rounded.Check, "Selected", tint = sun)
    }
}

@Composable
private fun PlaybackPanel(panel: PlaybackMenu, state: TrailerPlaybackState, media: PlaybackInfo,
    captions: CaptionState, mix: AudioMix, update: (AudioMix) -> Unit, switch: (StreamAddon, StreamChoice) -> Unit, autoplay: Boolean, toggleAuto: () -> Unit,
    dismiss: () -> Unit, choose: (EpisodeId) -> Unit) {
    val engine = state.controller
    PlayerSheet(panel, media, dismiss) {
        when (panel) {
            PlaybackMenu.Details -> SourceDetails(media, engine)
            PlaybackMenu.Sources -> PlayerSources(media, switch)
            PlaybackMenu.Audio -> PlayerTracks(engine, mix, update, dismiss)
            PlaybackMenu.Captions -> CaptionOptions(captions, state, media, dismiss)
            PlaybackMenu.Episodes -> PlayerEpisodes(media, autoplay, toggleAuto, dismiss, choose)
            PlaybackMenu.Speed -> LazyColumn {
                items(listOf(.5f, .75f, 1f, 1.25f, 1.5f, 1.75f, 2f)) { rate ->
                    Option("$rate×", engine?.speed == rate) { engine?.setPlaybackSpeed(rate); dismiss() }
                }
            }
            else -> if (engine != null) TrackPanel(engine, panel, dismiss = dismiss)
        }
    }
}

@Composable
internal fun TrackPanel(engine: PlayerEngineController, panel: PlaybackMenu, filter: CaptionState? = null, dismiss: () -> Unit) {
    val captions = panel == PlaybackMenu.Captions
    val type = when (panel) {
        PlaybackMenu.Captions -> C.TRACK_TYPE_TEXT
        PlaybackMenu.Audio -> C.TRACK_TYPE_AUDIO
        else -> C.TRACK_TYPE_VIDEO
    }
    val player = engine.exo
    if (engine is MpvController) {
        val kind = if (captions) "sub" else "audio"
        val tracks by produceState<List<MpvController.Track>?>(null, engine, kind) {
            value = engine.tracks(kind)
        }
        LazyColumn {
            if (captions) item { Option("Off", tracks?.none { it.selected } == true) { engine.select(kind, null); dismiss() } }
            if (tracks?.isEmpty() == true) item { Text("No embedded tracks", Modifier.padding(14.dp), color = muted) }
            items(tracks.orEmpty().filter { filter?.visible(it.language ?: it.label) != false }) { track ->
                Option(track.label, track.selected) { engine.select(kind, track.id); dismiss() }
            }
        }
    } else if (player != null) {
        val groups = player.currentTracks.groups.filter { it.type == type }
        LazyColumn {
            item {
                Option(if (captions) "Off" else "Automatic",
                    if (captions) groups.none { it.isSelected } else player.trackSelectionParameters.overrides.keys.none { it.type == type }) {
                    player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                        .clearOverridesOfType(type).setTrackTypeDisabled(type, captions).build()
                    dismiss()
                }
            }
            if (groups.isEmpty()) item { Text("No embedded tracks", Modifier.padding(14.dp), color = muted) }
            for (group in groups) for (i in 0 until group.length) {
                if (!group.isTrackSupported(i)) continue
                val format = group.getTrackFormat(i)
                if (filter?.visible(format.language ?: format.label) == false) continue
                val label = listOfNotNull(format.label, format.language, format.height.takeIf { it > 0 }?.let { "${it}p" },
                    format.sampleMimeType?.substringAfter('/')).distinct().joinToString(" · ")
                item {
                    Option(label.ifBlank { "Track " + (i + 1) }, group.isTrackSelected(i)) {
                        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                            .setTrackTypeDisabled(type, false).setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, i)).build()
                        dismiss()
                    }
                }
            }
        }
    }
}
