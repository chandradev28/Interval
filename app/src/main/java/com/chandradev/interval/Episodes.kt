package com.chandradev.interval

import coil3.compose.AsyncImage
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.draw.rotate
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.rounded.KeyboardArrowRight
import org.json.JSONObject
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun EpisodeTabs(episodes: Boolean, select: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().selectableGroup().glass(pill).padding(2.dp)) {
        listOf("Details", "Episodes").forEachIndexed { index, name ->
            val active = episodes == (index == 1)
            val color by animateColorAsState(if (active) Color.White.copy(.28f) else Color.Transparent,
                label = "Selected segment")
            Box(Modifier.weight(1f).heightIn(min = 30.dp).clip(pill).background(color, pill)
                .selectable(active, role = Role.Tab) { select(index == 1) },
                contentAlignment = Alignment.Center) {
                Text(name, fontSize = 14.sp, fontWeight = if (active) FontWeight.Medium else FontWeight.Normal)
            }
        }
    }
}


internal val episodeMuted = Color.White.copy(.67f)

@Composable
internal fun ExpandChevron(expanded: Boolean, reduced: Boolean) {
    val angle by animateFloatAsState(if (expanded) 90f else 0f, tween(if (reduced) 0 else 280), label = "Expand")
    Icon(Icons.Rounded.KeyboardArrowRight, if (expanded) "Collapse" else "Expand",
        Modifier.size(24.dp).rotate(angle), tint = episodeMuted)
}

@Composable
internal fun EpisodeList(title: Title, progress: Progress, tvdb: Enrichment?, guide: Guide?,
    library: Library, play: (EpisodeId) -> Unit, toggle: (String) -> Unit) {
    val counts = title.facts.seasons
    val regular = remember(counts, guide) {
        val art = guide?.seasons.orEmpty().associateBy { it.number }
        counts.mapIndexedNotNull { i, count ->
            val number = i + 1
            val season = art[number] ?: if (count > 0) SeasonArt(number, "Season $number", null, null) else null
            season?.copy(count = count)
        }
    }
    val seasons = listOfNotNull(guide?.specials) + regular
    if (seasons.isEmpty()) {
        Text("Episode information is not available yet.", color = muted)
        return
    }
    val show = title.tmdbId
    if (show != null && library.showScores && regular.any { it.count > 0 }) {
        key(show, LocalConnections.current.revision) {
            EpisodeRatingsPanel(title, show, regular.filter { it.count > 0 }, progress, library.reduceMotion, toggle)
        }
    }
    Text("All Episodes", Modifier.padding(top = 17.dp, bottom = 10.dp),
        fontSize = 22.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold)
    var selected by rememberSaveable(title.id) { mutableIntStateOf(regular.singleOrNull()?.number ?: -1) }
    BackHandler(selected >= 0) { selected = -1 }
    for (item in seasons) key(item.number) {
        val expanded = selected == item.number
        val total = item.count
        val watched = remember(progress, item) {
            (1..total).count { "S${item.number}E$it" in progress.episodes }
        }
        val motion = if (library.reduceMotion) Modifier else Modifier.animateContentSize(tween(340))
        Column(Modifier.fillMaxWidth().glass(RoundedCornerShape(21.dp)).then(motion)) {
            Row(Modifier.fillMaxWidth().clickable { selected = if (expanded) -1 else item.number }
                .padding(12.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                var failed by remember(item.poster) { mutableStateOf(false) }
                AsyncImage(if (failed) title.posterUrl else item.poster ?: title.posterUrl, item.name,
                    Modifier.size(70.dp, 105.dp).clip(RoundedCornerShape(10.dp)).coverBorder(RoundedCornerShape(10.dp)).cardDepth(CardKind.Posters, RoundedCornerShape(10.dp)).background(ink.copy(.35f)),
                    contentScale = ContentScale.Crop, onError = { failed = true })
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(item.name, Modifier.weight(1f, fill = false), fontSize = 20.sp, lineHeight = 24.sp,
                            fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        ExpandChevron(expanded, library.reduceMotion)
                    }
                    Text(if (total > 0) "$watched/$total watched" else "Upcoming",
                        Modifier.padding(top = 3.dp), fontSize = 14.sp, lineHeight = 18.sp, color = episodeMuted)
                }
            }
            if (expanded && total > 0) {
                HorizontalDivider(Modifier.padding(horizontal = 12.dp), thickness = .6.dp, color = Color.White.copy(.22f))
                val primary = seasonRows(Provider.TMDB, show, item.number)
                val fallback = if (item.number == 0) null else seasonRows(Provider.TVDB,
                    title.facts.tvdbId ?: tvdb?.seriesId, item.number)
                var limit by rememberSaveable { mutableIntStateOf(25) }
                for (number in 1..minOf(total, limit)) {
                    val id = EpisodeId(item.number, number)
                    val first = primary?.optJSONObject(number.toString())
                    val second = fallback?.optJSONObject(number.toString())
                    EpisodeRow(id, title, first, second, id.key in progress.episodes, library, { play(id) }) { toggle(id.key) }
                    if (number < total) HorizontalDivider(Modifier.padding(start = 12.dp),
                        thickness = .5.dp, color = Color.White.copy(.10f))
                }
                if (limit < total) TextButton({ limit += 25 }, Modifier.fillMaxWidth()) {
                    Text("Show next ${minOf(25, total - limit)} episodes", color = Color.White)
                }
                Spacer(Modifier.height(5.dp))
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun EpisodeRow(id: EpisodeId, title: Title, first: JSONObject?, second: JSONObject?,
    watched: Boolean, library: Library, play: () -> Unit, toggle: () -> Unit) {
    fun field(name: String) = first?.text(name) ?: second?.text(name)
    val image = library.misc.episodeStill(watched, field("image"))
    val name = field("name")
    val date = episodeDate(field("date"))
    val overview = field("overview")
    var expanded by rememberSaveable(id.key) { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().clickable(onClickLabel = "Find streams", onClick = play).padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        var failed by remember(image) { mutableStateOf(false) }
        val fallback = title.facts.backdrop ?: title.posterUrl
        Box(Modifier.fillMaxWidth(.395f).aspectRatio(16f / 9f).clip(RoundedCornerShape(6.dp)).coverBorder(RoundedCornerShape(6.dp)).cardDepth(CardKind.Episodes, RoundedCornerShape(6.dp))
            .background(ink.copy(.45f))) {
            key(image) {
                AsyncImage(if (failed) fallback else image ?: fallback, "Episode ${id.number} watched",
                    Modifier.matchParentSize(), contentScale = ContentScale.Crop, onError = { failed = true })
            }
            if (watched) Icon(Icons.Rounded.CheckCircle, null,
                Modifier.align(Alignment.BottomEnd).padding(4.dp).size(21.dp).background(ink.copy(.78f), CircleShape),
                tint = Color(0xff77e9bd))
        }
        Column(Modifier.weight(1f)) {
            Text("Episode ${id.number}", fontSize = 13.sp, lineHeight = 16.sp, color = episodeMuted)
            if (name != null) Text(name, fontSize = 16.sp, lineHeight = 19.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (date != null) Text(date, fontSize = 12.sp, lineHeight = 16.sp, color = episodeMuted)
        }
        IconButton({ expanded = true }, Modifier.size(38.dp)) {
            Icon(Icons.Rounded.MoreHoriz, "Episode details and watched status", tint = episodeMuted)
        }
    }
    if (expanded) ActionSheet({ expanded = false }, title = { Text(name ?: id.key) }, text = {
        Text(listOfNotNull(id.key, date).joinToString(" · "), color = muted)
        if (overview != null) Text(overview, Modifier.padding(top = 12.dp), lineHeight = 22.sp)
    }, confirmButton = {
        GlassButton({ toggle(); expanded = false }) { Text(if (watched) "Mark unwatched" else "Mark watched") }
    })
}

@Composable
internal fun seasonRows(provider: Provider, series: Int?, season: Int): org.json.JSONObject? {
    val connections = LocalConnections.current
    if (series == null || !connections.enabled(provider)) return null
    return key(provider, series, season, connections.revision) {
        var rows by remember { mutableStateOf<org.json.JSONObject?>(null) }
        var attempt by remember { mutableIntStateOf(0) }
        var failure by remember { mutableStateOf<String?>(null) }
        LaunchedEffect(attempt) {
            failure = null
            try {
                rows = connections.season(provider, series, season)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                failure = providerHint(e)
            }
        }
        failure?.let { reason ->
            GlassButton({ attempt++ }, Modifier.padding(top = 8.dp)) {
                Text("$reason  Retry", fontSize = 13.sp)
            }
        }
        rows
    }
}
