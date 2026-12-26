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

@Composable
internal fun PlayerChip(label: String, selected: Boolean = false, action: () -> Unit) {
    Row(Modifier.clip(pill).background(if (selected) Color.White else Color.White.copy(.10f))
        .clickable(onClick = action).heightIn(min = 38.dp).padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = if (selected) Color.Black else Color.White, fontSize = 14.sp,
            fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

@Composable
internal fun PlayerSheet(panel: PlaybackMenu, media: PlaybackInfo, dismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit) {
    val prefs = LocalContext.current.getSharedPreferences("library", 0)
    val side = panel == PlaybackMenu.Sources || panel == PlaybackMenu.Episodes
    val subtitles = panel == PlaybackMenu.Captions
    val left = subtitles || panel == PlaybackMenu.Audio || panel == PlaybackMenu.Details
    CompositionLocalProvider(LocalLiquidGlass provides prefs.getBoolean("liquid-glass", false),
        LocalAccent provides Color(prefs.getInt("accent-dark", 0xffffed00.toInt()))) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(if (left) .74f else .57f))
                .clickable(onClickLabel = "Close panel", onClick = dismiss))
            val wide = maxWidth > 560.dp
            if (wide && side) {
                Column(Modifier.align(Alignment.CenterStart).fillMaxWidth(.35f).safeDrawingPadding()
                    .padding(horizontal = 22.dp).verticalScroll(rememberScrollState())) {
                    Text("You're watching", color = muted, fontSize = 15.sp)
                    var failed by remember(media.logo) { mutableStateOf(false) }
                    if (media.logo != null && !failed) AsyncImage(media.logo, media.title,
                        Modifier.fillMaxWidth().height(82.dp).padding(vertical = 6.dp),
                        alignment = Alignment.CenterStart, contentScale = ContentScale.Fit, onError = { failed = true })
                    else Text(media.title, fontWeight = FontWeight.Bold, fontSize = 25.sp, lineHeight = 28.sp, maxLines = 2)
                    if (media.season >= 0) Text("S" + media.season + " E" + media.episode, color = muted)
                    media.episodeName?.let { Text(it, fontSize = 21.sp, fontWeight = FontWeight.SemiBold) }
                    Text(media.overview, Modifier.padding(top = 8.dp), color = muted, fontSize = 14.sp,
                        lineHeight = 18.sp, maxLines = 4, overflow = TextOverflow.Ellipsis)
                }
            }
            val shape = RoundedCornerShape(topStart = 22.dp, bottomStart = 22.dp)
            Column(Modifier.align(if (left) Alignment.CenterStart else Alignment.CenterEnd)
                .fillMaxHeight().fillMaxWidth(if (!wide || subtitles) 1f else if (side) .65f else .63f)
                .then(if (left) Modifier else Modifier.actionSurface(shape, Color(0xf51c1c1e)))
                .safeDrawingPadding().padding(horizontal = 20.dp, vertical = 8.dp)) {
                Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(panel.heading, Modifier.weight(1f), fontSize = 23.sp, fontWeight = FontWeight.Medium)
                    PlayerChip("Close", action = dismiss)
                }
                content()
            }
        }
    }
}

@Composable
private fun PlayerCard(selected: Boolean, action: () -> Unit, content: @Composable RowScope.() -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Row(Modifier.fillMaxWidth().clip(shape).background(Color.White.copy(.065f))
        .then(if (selected) Modifier.border(1.5.dp, Color.White, shape) else Modifier)
        .clickable(onClick = action).padding(10.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp), content = content)
}

@Composable
internal fun PlayerSources(media: PlaybackInfo, switch: (StreamAddon, StreamChoice) -> Unit) {
    val prefs = LocalContext.current.getSharedPreferences("library", 0)
    var refresh by remember { mutableIntStateOf(0) }
    val sources = remember(media, refresh) {
        val episode = if (media.season < 0) null else EpisodeId(media.season, media.episode)
        readAddons(prefs.getString("stream-addons", "[]").orEmpty()).filter { it.enabled }.mapNotNull { addon ->
            addon.endpoint(episode != null, media.imdb.orEmpty(), episode)?.let { addon to it }
        }
    }
    val results = remember(refresh) { mutableStateMapOf<StreamAddon, List<StreamChoice>>() }
    val errors = remember(refresh) { mutableStateMapOf<StreamAddon, String>() }
    var selected by remember { mutableStateOf<StreamAddon?>(null) }
    for ((addon, endpoint) in sources) LaunchedEffect(endpoint, refresh) {
        try { results[addon] = loadStreams(endpoint) }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { errors[addon] = addonError(e) }
    }
    Text(media.subtitle.ifBlank { media.title }, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    LazyRow(Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        item { IconButton({ refresh++; selected = null }, Modifier.size(38.dp)) { Icon(Icons.Rounded.Refresh, "Refresh sources") } }
        item { PlayerChip("All", selected == null) { selected = null } }
        items(sources) { (addon, _) -> PlayerChip(addon.name, selected == addon) { selected = addon } }
    }
    key(selected, refresh) {
        LazyColumn(verticalArrangement = Arrangement.spacedBy(9.dp)) {
            if (sources.isEmpty()) item { Text("No enabled add-ons support this title.", color = muted) }
            for ((addon, _) in sources) {
                if (selected != null && selected != addon) continue
                val batch = results[addon]
                if (batch.isNullOrEmpty()) item {
                    Text(addon.name + " · " + (errors[addon] ?: if (batch == null) "Loading…" else "No streams"), color = muted)
                } else items(batch) { stream ->
                    val current = media.sourceId == sourceId(addon.manifest) && stream.identity() == media.streamId
                    PlayerCard(current, { switch(addon, stream) }) {
                        Column(Modifier.weight(1f)) {
                            Text(stream.name, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                            if (stream.description.isNotBlank()) Text(stream.description, color = muted, fontSize = 13.sp, lineHeight = 18.sp)
                        }
                        Column(Modifier.width(75.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            addon.logo?.let { AsyncImage(it, null, Modifier.size(28.dp)) }
                            Text(addon.name, color = muted, fontSize = 12.sp, maxLines = 2)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun PlayerEpisodes(media: PlaybackInfo, autoplay: Boolean, toggleAuto: () -> Unit,
    dismiss: () -> Unit, choose: (EpisodeId) -> Unit) {
    val context = LocalContext.current
    val api = remember { Connections(context.applicationContext) }
    val hide = context.getSharedPreferences("library", 0).getBoolean("hide-unwatched-stills", false)
    var season by remember { mutableIntStateOf(media.season) }
    LazyRow(state = rememberLazyListState(media.seasons.indexOf(season).coerceAtLeast(0)),
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(media.seasons) { n -> PlayerChip(if (n == 0) "Specials" else "Season $n", season == n) { season = n } }
    }
    key(season) {
        val rows by produceState<org.json.JSONObject?>(null) {
            for ((provider, id) in listOf(Provider.TMDB to media.tmdb, Provider.TVDB to media.tvdb)) {
                if (id <= 0 || !api.enabled(provider) || season == 0 && provider == Provider.TVDB) continue
                try {
                    val data = api.season(provider, id, season)
                    if (data.length() > 0) { value = data; break }
                } catch (e: CancellationException) { throw e } catch (_: Exception) { continue }
            }
        }
        LazyColumn(Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(9.dp),
            state = rememberLazyListState(if (season == media.season) (media.episode-1).coerceAtLeast(0) else 0)) {
            items(media.counts.getOrNull(season) ?: 0) { index ->
                val episode = EpisodeId(season, index + 1)
                val current = season == media.season && index + 1 == media.episode
                val data = rows?.optJSONObject((index+1).toString())
                val still = data?.text("image")?.takeUnless { hide && episode.key !in media.watched }
                PlayerCard(current, { if (current) dismiss() else choose(episode) }) {
                    Box(Modifier.fillMaxWidth(.30f).aspectRatio(1.48f).clip(RoundedCornerShape(10.dp)).background(Color.Black)) {
                        AsyncImage(still ?: media.backdrop, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                        Text("S$season E" + (index+1), Modifier.align(Alignment.BottomStart).padding(5.dp)
                            .background(Color.Black.copy(.75f), pill).padding(horizontal = 7.dp), fontSize = 12.sp)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(data?.text("name") ?: (if (current) media.episodeName else null) ?: "Episode " + (index+1),
                            maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                        displayDate(data?.text("date"))?.let { Text(it, color = muted, fontSize = 12.sp) }
                        data?.text("overview")?.let { Text(it, maxLines = 2, overflow = TextOverflow.Ellipsis,
                            fontSize = 13.sp, lineHeight = 17.sp, color = muted) }
                    }
                }
            }
            item { Preference("Autoplay next episode", autoplay, toggleAuto) }
        }
    }
}
