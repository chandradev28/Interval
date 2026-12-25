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
import kotlinx.coroutines.*
import com.nuvio.app.features.player.*
import kotlinx.coroutines.CancellationException
import java.util.Locale

@Composable
private fun TrackRow(label: String, active: Boolean, count: Int? = null, source: String? = null,
    enabled: Boolean = true, action: () -> Unit) {
    val ink = if (active) Color.Black else Color.White
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
        .background(if (active) Color.White else Color.Transparent)
        .clickable(enabled = enabled, onClick = action).padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            if (source != null) Text(source, Modifier.background(ink.copy(.13f), pill)
                .padding(horizontal = 8.dp, vertical = 2.dp), color = ink, fontSize = 11.sp, lineHeight = 15.sp)
            Text(label, color = if (enabled) ink else muted, fontSize = 15.sp, lineHeight = 19.sp,
                maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
        if (count != null) Text(count.toString(), Modifier.background(ink.copy(.16f), pill)
            .padding(horizontal = 9.dp, vertical = 2.dp), color = ink, fontSize = 12.sp)
        else if (active) Icon(Icons.Rounded.Check, "Selected", tint = ink, modifier = Modifier.size(19.dp))
    }
}

@Composable
private fun Timing(c: CaptionState, second: Boolean) {
    val ms = if (second) c.secondDelay else c.offset
    fun adjust(value: Int, reset: Boolean = false) {
        val delay = value.coerceIn(-60000, 60000)
        if (second) c.secondDelay = delay else {
            c.manualOffset = !reset
            c.offset = delay
            c.synced = false
        }
    }
    Text(if (second) "Second Subtitle Delay" else "Subtitle Delay", fontSize = 15.sp)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween) {
        IconButton({ adjust(ms-50) }, Modifier.size(40.dp).background(Color.White.copy(.10f), pill)) {
            Icon(Icons.Rounded.Remove, "Earlier by 50 ms")
        }
        Text(String.format(Locale.US, "%+.3fs", ms / 1000.0), fontSize = 14.sp)
        IconButton({ adjust(ms+50) }, Modifier.size(40.dp).background(Color.White.copy(.10f), pill)) {
            Icon(Icons.Rounded.Add, "Later by 50 ms")
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        PlayerChip("Reset") { adjust(0, true) }
        if (!second && c.synced) Text("  Auto synced", color = muted, fontSize = 12.sp)
    }
}

@Composable
internal fun CaptionOptions(c: CaptionState, state: TrailerPlaybackState, media: PlaybackInfo) {
    val engine = state.controller ?: return
    var settings by remember { mutableStateOf(false) }
    if (settings) {
        androidx.activity.compose.BackHandler { settings = false }
        Column(Modifier.verticalScroll(rememberScrollState())) {
            PlayerChip("Back to tracks") { settings = false }
            SubtitleSettings(c)
        }
        return
    }
    var second by remember { mutableStateOf(false) }
    var language by remember(second) { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(true) }
    var pending by remember { mutableStateOf<Job?>(null) }
    val scope = rememberCoroutineScope()
    val embedded by produceState(emptyList<SubtitleTrack>(), engine) { value = builtInTracks(engine) }
    val links = remember(media) { mutableStateListOf<CaptionLink>().apply {
        addAll((media.captions + listOfNotNull(c.link, c.second?.link)).distinctBy { it.url })
    } }
    LaunchedEffect(media) {
        val episode = if (media.season < 0) null else EpisodeId(media.season, media.episode)
        addCaptionSources(readAddons(c.prefs.getString("stream-addons","[]").orEmpty()), media.imdb, episode, links)
        loading = false
    }
    val all = remember(embedded, links.toList()) {
        embedded + links.mapIndexed { i, link ->
            val label = link.label.substringBefore(" · ")
            val source = if (link.url.startsWith("file:")) "Downloaded" else
                link.label.substringAfter(" · ", media.provider ?: "Add-on")
            val lang = subtitleLanguage(label)
            SubtitleTrack(link.url, lang, (if (lang == "Other") label else lang) + " · " + (i+1), source, link = link)
        }
    }
    val primary = c.link?.url ?: c.chosen ?: embedded.firstOrNull { it.selected }?.key
    val current = if (second) c.second?.key else primary
    val other = if (second) primary else c.second?.key
    var preferred by remember { mutableStateOf(c.preferredOnly && c.preferred.isNotEmpty()) }
    val groups = all.filter { track -> !preferred || track.key == current ||
        track.link?.url?.startsWith("file:") == true || c.preferred.any { subtitleLanguage(it) == track.language }
    }.groupBy { it.language }
    val active = language?.takeIf { it in groups } ?: all.firstOrNull { it.key == current }?.language
        ?: c.preferred.map(::subtitleLanguage).firstOrNull { it in groups } ?: groups.keys.firstOrNull()
    fun select(track: SubtitleTrack?) {
        pending?.cancel()
        message = ""
        if (track?.key != null && track.key == other) {
            message = "Already selected in the other row."
            return
        }
        val slot = second
        fun commit(data: CaptionData?) {
            if (slot) c.secondaryTrack(track, data)
            else {
                c.manual = true
                if (track?.link != null && data != null) c.use(track.link, data)
                else {
                    c.reset()
                    c.chosen = track?.key ?: "off"
                    selectPrimary(engine, track)
                    if (track == null) c.secondaryTrack(null)
                }
            }
            message = ""
        }
        if (track?.link == null) commit(null)
        else pending = scope.launch {
            message = "Loading track…"
            try {
                val data = loadCaptions(track.link)
                ensureActive()
                commit(data)
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { message = "Couldn’t load this track. Try another." }
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val narrow = maxWidth < 560.dp
        var page by remember { mutableIntStateOf(0) }
        Column {
            if (narrow) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("Languages", "Subtitles", "Style").forEachIndexed { i, title ->
                    PlayerChip(title, page == i) { page = i }
                }
            }
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                if (!narrow || page == 0) Column(Modifier.weight(.29f)) {
                    Text("Languages", color = muted, fontSize = 14.sp)
                    LazyColumn(Modifier.padding(top = 5.dp)) {
                        if (preferred) item { PlayerChip("Show all languages") { preferred = false } }
                        items(groups.keys.toList(), key = { it }) { name ->
                            TrackRow(name, name == active, groups[name]?.size) {
                                language = name
                                if (narrow) page = 1
                            }
                        }
                        if (loading) item { Text("Finding subtitles…", color = muted, fontSize = 13.sp) }
                        else if (groups.isEmpty()) item { Text("No tracks available", color = muted) }
                    }
                }
                if (!narrow || page == 1) Column(Modifier.weight(.41f)) {
                    if (!narrow) Text("Subtitles", color = muted, fontSize = 14.sp)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        PlayerChip("Primary", !second) { pending?.cancel(); message = ""; second = false }
                        PlayerChip("Second", second) {
                            pending?.cancel()
                            if (primary == null || primary == "off") message = "Select a primary track first."
                            else { message = ""; second = true }
                        }
                    }
                    if (message.isNotBlank()) Text(message, color = sun, fontSize = 13.sp)
                    key(active, second) {
                        LazyColumn(Modifier.padding(top = 5.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            item { TrackRow("Off", current == null || current == "off") { select(null) } }
                            items(groups[active].orEmpty(), key = { it.key }) { track ->
                                TrackRow(track.name, track.key == current, source = when {
                                    !track.supported -> "Unsupported"
                                    track.key == other -> if (second) "Primary" else "Second"
                                    else -> track.source
                                }, enabled = track.supported) { select(track) }
                            }
                        }
                    }
                }
                if (!narrow || page == 2) Column(Modifier.weight(.30f).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Style", color = muted, fontSize = 14.sp)
                    Timing(c, second)
                    PlayerChip("All subtitle settings") { settings = true }
                    SubtitleAppearance(c, compact = true)
                }
            }
        }
    }
}
