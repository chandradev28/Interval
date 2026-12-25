package com.chandradev.interval

import android.content.Context
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.media3.common.C
import androidx.media3.common.TrackSelectionOverride
import com.nuvio.app.features.player.*
import java.util.Locale

internal val captionColors = linkedMapOf("White" to Color.White, "Yellow" to Color.Yellow,
    "Cyan" to Color.Cyan, "Green" to Color(0xff97ff97), "Peach" to Color(0xffffbd96), "Black" to Color.Black,
    "Red" to Color(0xffff5151), "Blue" to Color(0xff229dff), "Pink" to Color(0xffff75be))
internal val languages = listOf("en","hi","ta","te","ml","kn","bn","mr","pa","ur","ja","ko","zh","ar","es","fr","de","it","pt","ru")
    .associateWith { Locale.forLanguageTag(it).getDisplayLanguage(Locale.ENGLISH) }

internal fun languageMatches(language: String, label: String?): Boolean {
    if (label.isNullOrBlank() || language.isBlank()) return false
    val locale = Locale.forLanguageTag(language)
    val code = label.trim().substringBefore(" ").substringBefore('-').substringBefore('_')
    return code.equals(language, true) || code.equals(locale.getDisplayLanguage(Locale.ENGLISH), true) ||
        runCatching { locale.isO3Language.equals(code, true) }.getOrDefault(false)
}

@Composable
internal fun DownloadPreferences() {
    val prefs = LocalContext.current.getSharedPreferences("library", Context.MODE_PRIVATE)
    var wifi by remember { mutableStateOf(prefs.getBoolean("wifi-download", false)) }
    SettingsGroup("Downloads") {
        Preference("Unmetered networks only", wifi) {
            wifi = !wifi
            prefs.edit().putBoolean("wifi-download", wifi).apply()
        }
    }
    SettingsHint("Applies to new downloads. Manage saved videos in Library → Downloads.")
}

// Resolve the initial choice once per playback, so buffering never overrides a manual selection.
@Composable
internal fun InitialCaptions(c: CaptionState, state: TrailerPlaybackState, media: PlaybackInfo) {
    val engine = state.controller ?: return
    val ready = state.snapshot.rendered
    LaunchedEffect(engine, ready) {
        if (!ready || c.initialized) return@LaunchedEffect
        c.initialized = true
        val player = engine.exo
        val mpv = engine as? MpvController
        val audio = player?.audioFormat?.language ?: mpv?.tracks("audio")?.firstOrNull { it.selected }?.language
        val forced = c.mode == "forced" || c.forced && c.preferred.firstOrNull()?.let { languageMatches(it, audio) } == true
        val off = c.mode == "off"
        val type = C.TRACK_TYPE_TEXT
        val tracks = if (off) emptyList() else mpv?.tracks("sub").orEmpty().filter { !forced || it.forced }
        val options = player?.currentTracks?.groups.orEmpty().filter { it.type == type }.flatMap { group ->
            (0 until group.length).mapNotNull { i ->
                val format = group.getTrackFormat(i)
                if (!group.isTrackSupported(i) || forced && format.selectionFlags and C.SELECTION_FLAG_FORCED == 0) null
                else (format.language ?: format.label) to TrackSelectionOverride(group.mediaTrackGroup, i)
            }
        }
        fun select(id: Int?, track: TrackSelectionOverride?) {
            mpv?.select("sub", id)
            if (player != null) {
                val params = player.trackSelectionParameters.buildUpon().clearOverridesOfType(type)
                    .setTrackTypeDisabled(type, track == null)
                if (track != null) params.setOverrideForType(track)
                player.trackSelectionParameters = params.build()
            }
        }
        if (c.manual) return@LaunchedEffect
        if (off) { select(null, null); return@LaunchedEffect }
        val links = media.captions.toMutableList()
        if (!forced && c.preferred.isNotEmpty() && links.none { it.url.startsWith("file:") ||
                languageMatches(c.preferred.first(), it.label) } && tracks.none { languageMatches(c.preferred.first(), it.language) } &&
                options.none { languageMatches(c.preferred.first(), it.first) }) {
            val ep = if (media.season < 0) null else EpisodeId(media.season, media.episode)
            kotlinx.coroutines.withTimeoutOrNull(4000) {
                addCaptionSources(readAddons(c.prefs.getString("stream-addons", "[]").orEmpty()), media.imdb, ep, links)
            }
        }
        suspend fun external(link: CaptionLink): Boolean {
            if (c.manual) return true
            return try {
                val data = loadCaptions(link)
                if (!c.manual) c.use(link, data)
                true
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) { false }
        }
        val local = links.firstOrNull { it.url.startsWith("file:") }
        if (!forced && local != null && external(local)) return@LaunchedEffect
        for (language in c.preferred) {
            if (c.manual) return@LaunchedEffect
            val native = tracks.firstOrNull { languageMatches(language, it.language) }
            val exo = options.firstOrNull { languageMatches(language, it.first) }?.second
            if (native != null || exo != null) select(native?.id, exo)
            if (!forced) for (link in links.filter { it != local && languageMatches(language, it.label) }.take(2)) {
                if (external(link)) return@LaunchedEffect
            }
            if (native != null || exo != null) return@LaunchedEffect
        }
        if (!c.manual && (forced || c.preferred.isNotEmpty())) {
            if (forced && c.preferred.isEmpty()) select(tracks.firstOrNull()?.id, options.firstOrNull()?.second)
            else select(null, null)
        }
    }
}
