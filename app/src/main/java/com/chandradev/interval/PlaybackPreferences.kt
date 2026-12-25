package com.chandradev.interval

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import androidx.media3.common.C
import androidx.media3.common.TrackSelectionOverride
import com.nuvio.app.features.player.*
import java.util.Locale

internal enum class Engine(val label: String) { AUTO("Automatic"), MEDIA3("Media3 • ExoPlayer"), MPV("MPV") }
internal fun playbackEngine(prefs: SharedPreferences) =
    Engine.entries.firstOrNull { it.name == prefs.getString("engine", null) } ?: Engine.AUTO

internal val captionColors = linkedMapOf("White" to Color.White, "Yellow" to Color.Yellow,
    "Cyan" to Color.Cyan, "Green" to Color(0xff97ff97), "Peach" to Color(0xffffbd96))
private val languages = listOf("en","hi","ta","te","ml","kn","bn","mr","pa","ur","ja","ko","zh","ar","es","fr","de","it","pt","ru")
    .associateWith { Locale.forLanguageTag(it).getDisplayLanguage(Locale.ENGLISH) }

internal fun languageMatches(language: String, label: String?): Boolean {
    if (label.isNullOrBlank() || language.isBlank()) return false
    val locale = Locale.forLanguageTag(language)
    val code = label.trim().substringBefore(" ").substringBefore('-').substringBefore('_')
    return code.equals(language, true) || code.equals(locale.getDisplayLanguage(Locale.ENGLISH), true) ||
        runCatching { locale.isO3Language.equals(code, true) }.getOrDefault(false)
}

@Composable
internal fun SubtitleText(c: CaptionState, text: String, modifier: Modifier = Modifier) {
    Text(text, modifier.background(Color.Black.copy(alpha = c.opacity / 100f), RoundedCornerShape(4.dp))
        .padding(horizontal = 7.dp, vertical = 1.dp),
        color = c.color, fontFamily = if (c.mono) FontFamily.Monospace else outfit,
        textAlign = TextAlign.Center, fontSize = c.size.sp, lineHeight = (c.size + 4).sp,
        fontWeight = if (c.bold) FontWeight.Bold else FontWeight.Normal,
        style = LocalTextStyle.current.copy(shadow = if (c.shadow) Shadow(Color.Black,
            androidx.compose.ui.geometry.Offset(1f, 2f), 4f) else null))
}

@Composable
private fun ChoiceRow(label: String, selected: String, options: Map<String, String>, choose: (String) -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Box {
        Row(Modifier.fillMaxWidth().clickable { menu = true }.heightIn(min = 56.dp).padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), fontSize = 16.sp)
            Text(options[selected].orEmpty(), color = accentText, fontSize = 15.sp)
            Icon(Icons.Rounded.UnfoldMore, null, tint = accentText, modifier = Modifier.size(18.dp))
        }
        ActionMenu(menu, { menu = false }) {
            options.forEach { (key, value) ->
                ActionItem(Icons.Rounded.ClosedCaption, value, selected == key) { menu = false; choose(key) }
            }
        }
    }
}

@Composable
internal fun PlaybackPreferences() {
    val prefs = LocalContext.current.getSharedPreferences("library", Context.MODE_PRIVATE)
    var engine by remember { mutableStateOf(playbackEngine(prefs)) }
    var wifi by remember { mutableStateOf(prefs.getBoolean("wifi-download", false)) }
    val c = remember { CaptionState(prefs) }
    SettingsGroup("Playback Engine") {
        Engine.entries.forEach { value ->
            SettingsOption(value.label, engine == value) {
                engine = value
                prefs.edit().putString("engine", value.name).apply()
            }
        }
    }
    SettingsHint("Automatic starts with Media3 and tries MPV if playback fails. Applies to streams and downloads.")
    SettingsGroup("Downloads") {
        Preference("Unmetered networks only", wifi) {
            wifi = !wifi
            prefs.edit().putBoolean("wifi-download", wifi).apply()
        }
    }
    SettingsHint("Applies to new downloads. Manage saved videos in Library → Downloads.")
    SettingsGroup("Subtitles") {
        ChoiceRow("Default tracks", c.mode, mapOf("auto" to "Automatic", "forced" to "Forced only", "off" to "Off")) {
            c.mode = it; c.save()
        }
        ChoiceRow("Language", c.language, mapOf("" to "Player default") + languages) {
            c.language = it; c.save()
        }
    }
    SettingsHint("Forced tracks translate selected dialogue. You can switch tracks during playback.")
    SettingsGroup("Subtitle Appearance") {
        Box(Modifier.fillMaxWidth().height(118.dp).background(Brush.linearGradient(listOf(
            Color(0xff192536), Color(0xff705354), Color(0xff192535)))), contentAlignment = Alignment.Center) {
            SubtitleText(c, "One more episode.")
        }
        ChoiceRow("Text color", c.tone, captionColors.keys.associateWith { it }) { c.tone = it; c.save() }
        ChoiceRow("Size", c.size.toString(), (16..32 step 4).associate { "$it" to "$it sp" }) { c.size = it.toInt(); c.save() }
        ChoiceRow("Background", c.opacity.toString(), listOf(0, 25, 50, 75, 100).associate { "$it" to "$it%" }) {
            c.opacity = it.toInt(); c.save()
        }
        ChoiceRow("Bottom margin", c.lift.toString(), (0..96 step 24).associate { "$it" to "$it dp" }) {
            c.lift = it.toInt(); c.save()
        }
        Preference("Bold", c.bold) { c.bold = !c.bold; c.save() }
        Preference("Monospace", c.mono) { c.mono = !c.mono; c.save() }
        Preference("Text shadow", c.shadow) { c.shadow = !c.shadow; c.save() }
        SettingsLink(Icons.Rounded.Restore, "Reset appearance", movieColor, last = true) { c.restore() }
    }
    SettingsHint("Appearance applies to text subtitles. Image-based tracks retain their original artwork.")
}

// Resolve the initial choice once per playback, so buffering never overrides a manual selection.
@Composable
internal fun InitialCaptions(c: CaptionState, state: TrailerPlaybackState, media: PlaybackInfo) {
    val engine = state.controller ?: return
    val ready = state.snapshot.rendered
    LaunchedEffect(engine, ready) {
        if (!ready || c.initialized) return@LaunchedEffect
        c.initialized = true
        val forced = c.mode == "forced"
        val off = c.mode == "off"
        val local = media.captions.firstOrNull { it.url.startsWith("file:") }
        if (!forced && !off) {
            val track = local ?: media.captions.firstOrNull { languageMatches(c.language, it.label) }
            if (track != null) {
                try {
                    val lines = loadCaptions(track)
                    if (!c.manual) { c.cues = lines; c.link = track }
                    return@LaunchedEffect
                } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                catch (_: Exception) { /* Fall back to the embedded tracks. */ }
            }
            if (c.language.isBlank()) return@LaunchedEffect
        }
        if (c.manual) return@LaunchedEffect
        if (engine is MpvController) {
            val tracks = engine.tracks("sub").filter { !forced || it.forced }
            val match = tracks.firstOrNull { languageMatches(c.language, it.language) }
            if (!c.manual) engine.select("sub", if (off) null else (match ?: tracks.firstOrNull().takeIf { forced })?.id)
        } else engine.exo?.let { player ->
            val type = C.TRACK_TYPE_TEXT
            val options = player.currentTracks.groups.filter { it.type == type }.flatMap { group ->
                (0 until group.length).mapNotNull { i ->
                    val format = group.getTrackFormat(i)
                    if (!group.isTrackSupported(i) || forced && format.selectionFlags and C.SELECTION_FLAG_FORCED == 0) null
                    else format.language to TrackSelectionOverride(group.mediaTrackGroup, i)
                }
            }
            val match = options.firstOrNull { languageMatches(c.language, it.first) } ?: options.firstOrNull().takeIf { forced }
            val params = player.trackSelectionParameters.buildUpon().clearOverridesOfType(type)
                .setTrackTypeDisabled(type, off || match == null)
            if (!off && match != null) params.setOverrideForType(match.second)
            player.trackSelectionParameters = params.build()
        }
    }
}
