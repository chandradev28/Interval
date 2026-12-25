package com.chandradev.interval

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.media3.common.C
import androidx.media3.common.TrackSelectionOverride
import coil3.compose.AsyncImage
import com.nuvio.app.features.player.*
import kotlinx.coroutines.CancellationException
import java.util.Locale

private fun language(code: String?) = code?.takeUnless { it.isBlank() || it == "und" }?.let {
    Locale.forLanguageTag(it).displayLanguage.ifBlank { it }
}
private fun channels(count: Int?) = when (count) {
    1 -> "Mono"
    2 -> "Stereo"
    6 -> "5.1"
    8 -> "7.1"
    else -> count?.takeIf { it > 0 }?.let { "$it channels" }
}
private fun codec(mime: String?) = when (val id = mime?.substringAfter('/')?.uppercase()) {
    "MP4A-LATM" -> "AAC"
    "AC3" -> "AC-3"
    "EAC3" -> "E-AC-3"
    else -> id
}

@Composable
private fun AudioRow(label: String, detail: String?, active: Boolean, select: () -> Unit) {
    val ink = if (active) Color.Black else Color.White
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(13.dp))
        .background(if (active) Color.White else Color.Transparent).clickable(onClick = select).padding(11.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, color = ink, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
            if (!detail.isNullOrBlank()) Text(detail, color = ink.copy(.72f), fontSize = 13.sp)
        }
        if (active) Icon(Icons.Rounded.Check, "Selected", tint = ink)
    }
}

@Composable
private fun Adjust(label: String, value: String, change: (Int) -> Unit, extra: @Composable () -> Unit) {
    Text(label, Modifier.padding(top = 12.dp, bottom = 5.dp), fontSize = 14.sp)
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(7.dp),
        verticalAlignment = Alignment.CenterVertically) {
        IconButton({ change(-1) }, Modifier.background(Color.White.copy(.1f), pill)) { Icon(Icons.Rounded.Remove, "Decrease $label") }
        Text(value, Modifier.background(Color.White.copy(.09f), pill).padding(horizontal = 14.dp, vertical = 9.dp), fontSize = 14.sp)
        IconButton({ change(1) }, Modifier.background(Color.White.copy(.1f), pill)) { Icon(Icons.Rounded.Add, "Increase $label") }
        extra()
    }
}

@Composable
internal fun PlayerTracks(engine: PlayerEngineController?, mix: AudioMix, update: (AudioMix) -> Unit, dismiss: () -> Unit) {
    val prefs = LocalContext.current.getSharedPreferences("library", 0)
    var keep by remember { mutableStateOf(prefs.contains("saved-gain")) }
    val exo = engine?.exo
    Column(Modifier.verticalScroll(rememberScrollState())) {
        if (engine is MpvController) {
            val tracks by produceState<List<MpvController.Track>?>(null, engine) { value = engine.tracks("audio") }
            if (tracks?.isEmpty() == true) Text("No audio tracks", color = muted)
            tracks.orEmpty().forEach { track ->
                AudioRow(track.label, language(track.language), track.selected) { engine.select("audio", track.id); dismiss() }
            }
        } else if (exo != null) {
            val groups = exo.currentTracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
            if (groups.isEmpty()) Text("No audio tracks", color = muted)
            for (group in groups) for (i in 0 until group.length) {
                if (!group.isTrackSupported(i)) continue
                val f = group.getTrackFormat(i)
                val name = language(f.language) ?: f.label ?: "Track " + (i+1)
                AudioRow(listOfNotNull(name, channels(f.channelCount), codec(f.sampleMimeType)).joinToString(" · "),
                    f.label ?: name, group.isTrackSelected(i)) {
                    exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon()
                        .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
                        .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, i)).build()
                    dismiss()
                }
            }
            if (groups.isNotEmpty()) AudioRow("Automatic", null,
                exo.trackSelectionParameters.overrides.keys.none { it.type == C.TRACK_TYPE_AUDIO }) {
                exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon()
                    .clearOverridesOfType(C.TRACK_TYPE_AUDIO).setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false).build()
                dismiss()
            }
        }
        Adjust("Audio Delay", String.format(Locale.US, "%.3fs", mix.delayMs / 1000.0),
            { update(mix.copy(delayMs = (mix.delayMs + it * 50).coerceIn(-3000, 3000))) }) {
            PlayerChip("Reset") { update(mix.copy(delayMs = 0)) }
        }
        Adjust("Amplification", mix.db.toString() + " dB", {
            val db = (mix.db + it).coerceIn(-12, 12)
            update(mix.copy(db = db))
            if (keep) prefs.edit().putInt("saved-gain", db).apply()
        }) {
            PlayerChip("Keep for next videos", keep) {
                keep = !keep
                if (keep) prefs.edit().putInt("saved-gain", mix.db).apply()
                else prefs.edit().remove("saved-gain").apply()
            }
        }
        Text("Night Mode", Modifier.padding(top = 12.dp, bottom = 5.dp), fontSize = 14.sp)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            listOf("Off", "Light", "Medium", "Strong").forEachIndexed { index, name ->
                PlayerChip(name, mix.night == index) { update(mix.copy(night = index)) }
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun Readout(title: String, vararg fields: Pair<String, String?>) {
    Text(title, Modifier.padding(top = 12.dp), fontSize = 12.sp, letterSpacing = 1.sp, color = muted)
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(19.dp)) {
        for ((key, value) in fields) Column {
            Text(key, fontSize = 13.sp, color = muted)
            Text(value ?: "—", fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
internal fun SourceDetails(media: PlaybackInfo, engine: PlayerEngineController?) {
    val native by produceState<Map<String,String?>>(emptyMap(), engine) {
        if (engine is MpvController) value = engine.info()
    }
    val video = engine?.exo?.videoFormat
    val audio = engine?.exo?.audioFormat
    val width = video?.width?.takeIf { it > 0 }?.toString() ?: native["width"]
    val height = video?.height?.takeIf { it > 0 }?.toString() ?: native["height"]
    val rate = audio?.sampleRate ?: native["audio-params/samplerate"]?.toIntOrNull()
    Column(Modifier.verticalScroll(rememberScrollState())) {
        Text("SOURCE", fontSize = 12.sp, color = muted, letterSpacing = 1.sp)
        Text(listOfNotNull(media.provider, media.detail.lineSequence().firstOrNull()).distinct().joinToString(" · "),
            fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
        Text(media.detail.substringAfter('\n', "").trim(), color = muted, fontSize = 14.sp, lineHeight = 18.sp)
        Readout("PLAYBACK", "Player Engine" to if (engine is MpvController) "MPV" else "ExoPlayer",
            "Source" to if (media.sourceId == OFFLINE_SOURCE) "Offline" else "Stream")
        Readout("VIDEO", "Codec" to codec(video?.sampleMimeType ?: native["video-format"]),
            "Resolution" to if (width != null && height != null) "$width × $height" else null)
        Readout("AUDIO", "Codec" to codec(audio?.sampleMimeType ?: native["audio-codec-name"]),
            "Channels" to channels(audio?.channelCount ?: native["audio-params/channel-count"]?.toIntOrNull()),
            "Sample Rate" to rate?.takeIf { it > 0 }?.let { (it/1000.0).toString().removeSuffix(".0") + " kHz" },
            "Language" to language(audio?.language ?: native["current-tracks/audio/lang"]))
        Text(media.title, Modifier.padding(top = 16.dp), fontWeight = FontWeight.SemiBold)
        if (media.subtitle.isNotBlank()) Text(media.subtitle, color = muted)
        Text(media.overview, Modifier.padding(vertical = 8.dp), fontSize = 14.sp)
    }
}
