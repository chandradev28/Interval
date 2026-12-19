package com.chandradev.interval

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import kotlinx.coroutines.*
import java.util.Locale

private fun Double.pretty() = String.format(Locale.US, "%.2f", this)
private fun ratingColor(score: Double) = when {
    score >= 9 -> Color(0xff11ad72)
    score >= 8 -> Color(0xff28ca5e)
    score >= 7 -> Color(0xffd4bf42)
    score >= 6 -> Color(0xfffa9744)
    else -> Color(0xffef6864)
}

@Composable
private fun CreditLink(credit: GraphCredit?, onReady: () -> Unit = {}) {
    val uri = LocalUriHandler.current
    if (credit == null) Text("TMDB", color = episodeMuted, fontSize = 12.sp)
    else Row(Modifier.clickable { uri.openUri(credit.url) }.padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        AsyncImage(credit.icon, null, Modifier.size(19.dp), onSuccess = { onReady() })
        Text("Series Graph", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
internal fun EpisodeRatingsPanel(title: Title, show: Int, seasons: List<SeasonArt>, progress: Progress,
    reduced: Boolean, toggle: (String) -> Unit) {
    val connections = LocalConnections.current
    val graph = connections.enabled(Provider.SERIESGRAPH)
    val tmdb = connections.enabled(Provider.TMDB)
    if (!graph && !tmdb) return
    var expanded by rememberSaveable { mutableStateOf(true) }
    var scores by remember { mutableStateOf(emptyMap<EpisodeId, EpisodeScore>()) }
    var busy by remember { mutableStateOf(true) }
    var issue by remember { mutableStateOf<String?>(null) }
    var retry by remember { mutableIntStateOf(0) }
    var selected by remember { mutableStateOf<EpisodeId?>(null) }
    val counts = seasons.associate { it.number to it.count }
    LaunchedEffect(show, counts, retry) {
        busy = true
        issue = null
        val primary = if (!graph) emptyMap() else try {
            connections.ratingsForShow(show).scores
        } catch (e: CancellationException) { throw e } catch (e: Exception) {
            if (e !is ProviderFailure || !e.hint.contains("404"))
                issue = if (tmdb) "Series Graph unavailable. Using TMDB." else providerHint(e)
            emptyMap()
        }
        val found = primary.filterKeys { it.number <= (counts[it.season] ?: 0) }.toMutableMap()
        scores = found.toMap()
        if (tmdb) {
            val missing = seasons.filter { season ->
                (1..season.count).any { EpisodeId(season.number, it) !in found }
            }
            for (batch in missing.chunked(2)) {
                val extras = batch.map { season -> async {
                    try {
                        val data = connections.season(Provider.TMDB, show, season.number)
                        mergeSeasonScores(season.number, season.count, primary, data)
                    } catch (e: CancellationException) { throw e } catch (_: Exception) {
                        issue = "Some season ratings could not load."
                        emptyMap()
                    }
                } }.awaitAll()
                extras.forEach { found.putAll(it) }
                scores = found.toMap()
            }
        }
        busy = false
    }
    val average = remember(scores) { scores.values.map { it.value }.average() }
    val credit = scores.values.firstNotNullOfOrNull { it.credit }
    val mixed = credit != null && scores.values.any { it.credit == null }
    val motion = if (reduced) Modifier else Modifier.animateContentSize(tween(320))
    Column(Modifier.fillMaxWidth().glass(RoundedCornerShape(21.dp)).then(motion)) {
        Row(Modifier.fillMaxWidth().clickable { expanded = !expanded }.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Episode Ratings", fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 24.sp)
                    ExpandChevron(expanded, reduced)
                }
                Text(when {
                    busy -> "Loading episode ratings…"
                    scores.isEmpty() -> "No ratings yet"
                    scores.size == 1 -> "1 episode rated"
                    else -> "${scores.size} episodes rated"
                }, color = episodeMuted, fontSize = 14.sp, lineHeight = 19.sp)
                if (scores.isNotEmpty() && !expanded) CreditLink(credit)
            }
            if (scores.isNotEmpty()) Text(average.pretty(), Modifier.background(ratingColor(average),
                RoundedCornerShape(11.dp)).padding(horizontal = 12.dp, vertical = 6.dp),
                fontWeight = FontWeight.Bold, fontSize = 18.sp)
        }
        if (expanded) {
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth(), color = Color.White.copy(.7f))
            issue?.let { message ->
                Text("$message  Retry", Modifier.clickable(enabled = !busy) { retry++ }.padding(12.dp),
                    fontSize = 13.sp, color = lavender)
            }
            if (scores.isNotEmpty()) {
                HorizontalDivider(Modifier.padding(horizontal = 12.dp), color = Color.White.copy(.18f))
                RatingGrid(title.name, seasons, scores, credit, mixed, busy) { selected = it }
            }
        }
    }
    selected?.let { id ->
        val score = scores[id] ?: return@let
        val watched = id.key in progress.episodes
        GlassDialog({ selected = null }, title = { Text(id.key) }, text = {
            val row = seasonRows(Provider.TMDB, show, id.season)?.optJSONObject(id.number.toString())
            row?.text("name")?.let { Text(it, fontSize = 18.sp, fontWeight = FontWeight.SemiBold) }
            episodeDate(row?.text("date"))?.let { Text(it, color = muted, fontSize = 13.sp) }
            Row(Modifier.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("${score.value.pretty()}/10", fontWeight = FontWeight.SemiBold)
                CreditLink(score.credit)
            }
            Text(if (score.votes == 1) "1 vote" else "${score.votes} votes", fontSize = 13.sp, color = muted)
            row?.text("overview")?.let { Text(it, Modifier.padding(top = 10.dp), lineHeight = 21.sp) }
        }, confirmButton = {
            GlassButton({ toggle(id.key); selected = null }) { Text(if (watched) "Mark unwatched" else "Mark watched") }
        })
    }
}

@Composable
private fun RatingGrid(name: String, seasons: List<SeasonArt>, scores: Map<EpisodeId, EpisodeScore>,
    credit: GraphCredit?, mixed: Boolean, busy: Boolean, choose: (EpisodeId) -> Unit) {
    val layer = rememberGraphicsLayer()
    var iconLoaded by remember(credit) { mutableStateOf(credit == null) }
    var offset by rememberSaveable { mutableIntStateOf(0) }
    var start by rememberSaveable { mutableIntStateOf(1) }
    val first = offset.coerceIn(0, seasons.lastIndex)
    val visible = seasons.drop(first).take(5)
    val last = visible.maxOf { it.count }
    val from = if (start > last) 1 else start
    val to = minOf(from + 11, last)
    val best = remember(scores) { scores.maxByOrNull { it.value.value } }
    val worst = remember(scores) { scores.minByOrNull { it.value.value } }
    val means = remember(scores) { scores.entries.groupBy { it.key.season }
        .mapValues { (_, group) -> group.map { it.value.value }.average() } }
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        ShareRatings(layer, name, credit, !busy && iconLoaded)
        Spacer(Modifier.weight(1f))
        if (seasons.size > 5) {
            IconButton({ offset = maxOf(first - 5, 0); start = 1 }, enabled = first > 0) {
                Icon(Icons.Rounded.ChevronLeft, "Previous seasons")
            }
            Text("Seasons ${visible.first().number}–${visible.last().number}", fontSize = 13.sp)
            IconButton({ offset = first + 5; start = 1 }, enabled = first + 5 < seasons.size) {
                Icon(Icons.Rounded.ChevronRight, "Next seasons")
            }
        }
    }
    Column(Modifier.fillMaxWidth().drawWithContent {
        layer.record {
            drawRect(ink)
            this@drawWithContent.drawContent()
        }
        drawContent()
    }.padding(horizontal = 12.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(name, Modifier.weight(1f), fontSize = 14.sp, maxLines = 2, fontWeight = FontWeight.Medium)
            CreditLink(credit) { iconLoaded = true }
            if (mixed) Text(" + TMDB", fontSize = 11.sp, color = episodeMuted)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Avg", Modifier.width(37.dp), color = episodeMuted, fontSize = 12.sp)
            for (season in visible) Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("S${season.number}", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                Text(means[season.number]?.pretty() ?: "—", fontSize = 12.sp, color = episodeMuted)
            }
        }
        for (number in from..to) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("E$number", Modifier.width(37.dp), color = episodeMuted, fontSize = 12.sp)
                for (season in visible) {
                    val id = EpisodeId(season.number, number)
                    val score = scores[id]
                    val color = when {
                        number > season.count -> Color.Transparent
                        score == null -> Color.White.copy(.08f)
                        else -> ratingColor(score.value)
                    }
                    Box(Modifier.weight(1f).height(32.dp).background(color, RoundedCornerShape(7.dp))
                        .clickable(enabled = score != null) { choose(id) }
                        .semantics { contentDescription = "${id.key} ${score?.value?.pretty() ?: "Unrated"}" },
                        contentAlignment = Alignment.Center) {
                        if (number <= season.count) Text(score?.value?.pretty() ?: "—", fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold, color = if (score != null) ink else episodeMuted)
                    }
                }
            }
        }
        if (best != null && worst != null && best.key != worst.key) {
            Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                for ((label, entry) in listOf("Highest" to best, "Lowest" to worst)) {
                    Column(Modifier.weight(1f).clickable { choose(entry.key) }.padding(vertical = 4.dp)) {
                        Text(label, fontSize = 12.sp, color = episodeMuted)
                        Text("${entry.key.key} · ${entry.value.value.pretty()}", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
    }
    if (last > 12) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically) {
        IconButton({ start = from - 12 }, enabled = from > 1) { Icon(Icons.Rounded.ChevronLeft, "Earlier episodes") }
        Text("Episodes $from–$to of $last", fontSize = 13.sp)
        IconButton({ start = to + 1 }, enabled = to < last) { Icon(Icons.Rounded.ChevronRight, "Later episodes") }
    }
    Spacer(Modifier.height(8.dp))
}
