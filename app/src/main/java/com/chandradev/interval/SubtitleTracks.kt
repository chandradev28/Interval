package com.chandradev.interval

import androidx.compose.foundation.Image
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.media3.common.*
import androidx.media3.exoplayer.ExoPlayer
import com.nuvio.app.features.player.*
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.abs

internal fun List<LineCue>.lineAt(ms: Long): LineCue? {
    val index = binarySearchBy(ms) { it.start }
    return getOrNull(if (index < 0) -index - 2 else index)?.takeIf { ms < it.end }
}

private val languageNames by lazy {
    buildMap {
        for (code in Locale.getISOLanguages()) {
            val locale = Locale.forLanguageTag(code)
            val name = locale.getDisplayLanguage(Locale.ENGLISH)
            put(code, name)
            put(name.lowercase(), name)
            runCatching { put(locale.isO3Language, name) }
        }
        put("gre", "Greek")
        put("fre", "French")
        put("ger", "German")
        put("chi", "Chinese")
        put("dut", "Dutch")
    }
}

internal fun subtitleLanguage(raw: String?): String {
    val label = raw.orEmpty().substringBefore(" · ").trim().lowercase()
    val code = label.substringBefore(' ').substringBefore('-').substringBefore('_')
    return languageNames[label] ?: languageNames[code] ?: when (code) {
        "", "und", "unknown", "subtitle" -> "Other"
        else -> if (code.length == 3 && code.all { it.isLetter() })
            Locale.forLanguageTag(code).getDisplayLanguage(Locale.ENGLISH) else "Other"
    }
}

internal data class SubtitleTrack(val key: String, val language: String, val name: String, val source: String,
    val link: CaptionLink? = null, val mpvId: Int? = null, val exo: TrackSelectionOverride? = null,
    val selected: Boolean = false, val supported: Boolean = true)

internal suspend fun builtInTracks(engine: PlayerEngineController): List<SubtitleTrack> {
    if (engine is MpvController) return engine.tracks("sub").map {
        SubtitleTrack("mpv:" + it.id, subtitleLanguage(it.language), it.label, "Built-in",
            mpvId = it.id, selected = it.selected)
    }
    val groups = engine.exo?.currentTracks?.groups.orEmpty()
    return buildList {
        for ((groupIndex, group) in groups.withIndex()) {
            if (group.type != C.TRACK_TYPE_TEXT) continue
            for (i in 0 until group.length) {
                val f = group.getTrackFormat(i)
                val lang = subtitleLanguage(f.language ?: f.label)
                val flags = listOfNotNull(f.label ?: lang,
                    f.sampleMimeType?.substringAfter('/')?.removePrefix("x-")?.uppercase(),
                    "Forced".takeIf { f.selectionFlags and C.SELECTION_FLAG_FORCED != 0 },
                    "SDH".takeIf { f.roleFlags and C.ROLE_FLAG_DESCRIBES_MUSIC_AND_SOUND != 0 })
                add(SubtitleTrack("exo:$groupIndex:$i", lang, flags.distinct().joinToString(" · "), "Built-in",
                    exo = TrackSelectionOverride(group.mediaTrackGroup, i), selected = group.isTrackSelected(i),
                    supported = group.isTrackSupported(i)))
            }
        }
    }
}

internal fun selectPrimary(engine: PlayerEngineController, track: SubtitleTrack?) {
    if (engine is MpvController) engine.select("sub", track?.mpvId)
    val player = engine.exo ?: return
    val params = player.trackSelectionParameters.buildUpon().clearOverridesOfType(C.TRACK_TYPE_TEXT)
        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, track == null)
    track?.exo?.let { params.setOverrideForType(it) }
    player.trackSelectionParameters = params.build()
}

// A second embedded track needs its own text renderer. Never decode a second audio/video stream.
@Composable
internal fun SecondaryEmbedded(engine: PlayerEngineController, track: SubtitleTrack, c: CaptionState,
    state: TrailerPlaybackState, modifier: Modifier) {
    val context = LocalContext.current.applicationContext
    val main = engine.exo ?: return
    val override = track.exo ?: return
    val reader = remember(main, override) {
        ExoPlayer.Builder(context).build().apply {
            volume = 0f
            trackSelectionParameters = trackSelectionParameters.buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true).setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true)
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false).setOverrideForType(override).build()
        }
    }
    var cues by remember(reader) { mutableStateOf(emptyList<androidx.media3.common.text.Cue>()) }
    DisposableEffect(reader) {
        val listener = object : Player.Listener {
            override fun onCues(group: androidx.media3.common.text.CueGroup) { cues = group.cues }
            override fun onPlayerError(error: PlaybackException) {
                android.widget.Toast.makeText(context, "Second track unavailable. Try an add-on subtitle.", android.widget.Toast.LENGTH_LONG).show()
                c.secondaryTrack(null)
            }
        }
        reader.addListener(listener)
        engine.secondTextSource()?.let {
            reader.setMediaSource(it, (main.currentPosition - c.secondDelay).coerceAtLeast(0))
            reader.prepare()
        }
        onDispose { reader.removeListener(listener); reader.release() }
    }
    LaunchedEffect(reader, c.secondDelay, state.seekSerial) {
        while (true) {
            val target = main.currentPosition - c.secondDelay
            if (abs(reader.currentPosition - target.coerceAtLeast(0)) > 220 && reader.playbackState == Player.STATE_READY)
                reader.seekTo(target.coerceAtLeast(0))
            reader.playbackParameters = main.playbackParameters
            reader.playWhenReady = main.isPlaying && target >= 0
            delay(200)
        }
    }
    if (state.snapshot.positionMs < c.secondDelay) return
    cues.firstOrNull()?.bitmap?.let { Image(it.asImageBitmap(), null, modifier) }
        ?: SubtitleText(c, cues.mapNotNull { it.text }.joinToString("\n"), modifier)
}
