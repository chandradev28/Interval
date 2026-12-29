package com.chandradev.interval

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import kotlinx.coroutines.*
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ContinueCard(item: ContinueItem, library: Library, open: OpenTitle, modifier: Modifier) {
    val title = item.title
    val episode = item.episode
    val store = library.continuing
    val progress = library.progress(title)
    val api = LocalConnections.current
    val bounds = remember { mutableStateOf(Rect.Zero) }
    var menu by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    var metadata by remember(item.playbackKey) { mutableStateOf<org.json.JSONObject?>(null) }
    LaunchedEffect(item.playbackKey, api.revision) {
        if (episode == null) return@LaunchedEffect
        for ((provider, id) in listOf(Provider.TMDB to title.tmdbId, Provider.TVDB to title.facts.tvdbId)) {
            if (id == null || !api.enabled(provider) || provider == Provider.TVDB && episode.season == 0) continue
            try {
                metadata = api.season(provider, id, episode.season).optJSONObject(episode.number.toString())
                if (metadata != null) break
            } catch (e: CancellationException) { throw e } catch (_: Exception) { continue }
        }
    }
    val date = metadata?.text("date")?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
    val upcoming = date?.isAfter(LocalDate.now()) == true
    val art = library.misc.episodeStill(item.key in progress.episodes, metadata?.text("image"))
        ?: title.facts.backdrop ?: title.posterUrl
    val accent = title.accent()
    val label = when {
        upcoming -> date?.shortDay().orEmpty()
        item.upNext -> "Up Next"
        item.remotePercent != null -> "${item.remotePercent.toInt()}% watched"
        item.duration > item.position -> ((item.duration - item.position + 59999) / 60000).toString() + " min left"
        else -> "Resume"
    }
    fun launch(auto: Boolean = true, episodes: Boolean = false) {
        menu = false
        if (!upcoming || episodes) store.request(item, auto, episodes)
        open(title, bounds.value)
    }
    Box(modifier) {
        val shape = RoundedCornerShape(14.dp)
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(shape).coverBorder(shape).cardDepth(CardKind.Continue, shape)
            .background(ink).posterBounds(bounds)
            .combinedClickable(onClick = { launch() }, onLongClick = { menu = true },
                onLongClickLabel = "Manage " + title.name)) {
            AsyncImage(art, title.name, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
            Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(
                Color.Black.copy(.28f), Color.Transparent, Color.Black.copy(.95f)))))
            Text(label, Modifier.align(Alignment.TopEnd).padding(9.dp)
                .background(Color.Black.copy(.72f), CircleShape).padding(horizontal = 9.dp, vertical = 4.dp),
                fontSize = 12.sp, lineHeight = 15.sp, color = Color.White, fontWeight = FontWeight.Medium)
            Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (upcoming) Icons.Rounded.Schedule else Icons.Rounded.PlayArrow, null,
                        Modifier.size(24.dp), tint = Color.White)
                    Spacer(Modifier.width(4.dp))
                    val logo = title.facts.logo
                    var failed by remember(logo) { mutableStateOf(false) }
                    if (logo != null && !failed) AsyncImage(logo, title.name, Modifier.width(132.dp).height(38.dp),
                        alignment = Alignment.CenterStart, onError = { failed = true })
                    else Text(title.name, color = Color.White, fontWeight = FontWeight.SemiBold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (episode != null) Text(listOfNotNull("S" + episode.season + " E" + episode.number,
                    metadata?.text("name")).joinToString(" · "), color = Color.White, fontSize = 13.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                if ((item.duration > 0 || item.remotePercent != null) && !item.upNext) {
                    Spacer(Modifier.height(7.dp))
                    Box(Modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(Color.White.copy(.32f))) {
                        Box(Modifier.fillMaxHeight().fillMaxWidth((item.remotePercent?.toFloat()?.div(100f) ?: item.position.toFloat() / item.duration).coerceIn(0f, 1f))
                            .background(accent))
                    }
                }
            }
        }
        ActionMenu(menu, { menu = false }) {
            if (!upcoming) {
                ActionItem(Icons.Rounded.PlayArrow, if (item.upNext) "Play next" else "Resume") { launch() }
                if (!item.upNext) ActionItem(Icons.Rounded.Replay, "Start over") { store.restart(item); launch() }
                ActionItem(Icons.Rounded.Cloud, "Change source") { launch(auto = false) }
            }
            if (episode != null) ActionItem(Icons.Rounded.List, "Episodes") { launch(auto = false, episodes = true) }
            ActionItem(Icons.Rounded.Info, "View details") { menu = false; open(title, bounds.value) }
            if (!upcoming) ActionItem(Icons.Rounded.Check, "Mark watched") {
                menu = false
                when {
                    episode == null -> library.record(title.id, progress.markAll(title.facts, true, today()))
                    item.key in progress.episodes -> store.restart(item)
                    episode.season == 0 || item.key in title.facts.episodes ->
                        library.record(title.id, progress.toggleEpisode(title.facts, item.key, today()))
                    else -> launch(auto = false, episodes = true)
                }
            }
            ActionItem(Icons.Rounded.Close, "Remove from Continue Watching") { menu = false; store.hide(item, false) }
            ActionItem(Icons.Rounded.Delete, "Reset progress", destructive = true) { menu = false; confirm = true }
        }
    }
    if (confirm) ActionSheet({ confirm = false }, { Text("Reset progress?") },
        { Text("Clear saved playback positions for " + title.name + "? Your watched history will stay intact.") },
        { TextButton({ confirm = false; store.hide(item, true) }) { Text("Reset") } },
        { TextButton({ confirm = false }) { Text("Cancel") } })
}
