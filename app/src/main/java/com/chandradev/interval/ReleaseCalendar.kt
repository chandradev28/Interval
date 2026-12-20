package com.chandradev.interval

import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.*
import org.json.JSONObject
import java.time.LocalDate
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

internal enum class ReleaseKind(val label: String) {
    Movie("Movies"), Premiere("Seasons"), Episode("Episodes");

    val tint: Color @Composable get() = when (this) {
        Movie -> movieColor
        Premiere -> showColor
        Episode -> androidx.compose.ui.graphics.lerp(showColor, Color.White, .35f)
    }
}

internal data class Release(
    val title: Title, val day: LocalDate, val kind: ReleaseKind, val info: String,
    val airtime: ZonedDateTime? = null, val network: String? = null,
    val season: Int? = null, val episode: Int? = null, val episodeName: String? = null
)

private val dateLabel = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)
private val timeLabel = DateTimeFormatter.ofPattern("h:mm a z", Locale.ENGLISH)

internal fun seasonReleases(
    show: Title, season: Int, json: JSONObject, schedule: JSONObject? = null,
    zone: ZoneId = ZoneId.systemDefault()
): List<Release> {
    val times = schedule?.takeIf {
        it.optInt("tmdb") == show.tmdbId && it.optInt("season") == season
    }?.rows("episodes").orEmpty().associateBy { it.optInt("episode") }
    return json.rows("episodes").mapNotNull { ep ->
        val number = ep.optInt("episode_number")
        if (number <= 0 || ep.optInt("season_number", season) != season) return@mapNotNull null
        val raw = times[number]?.takeIf {
            it.optInt("tmdb") <= 0 || ep.optInt("id") <= 0 || it.optInt("tmdb") == ep.optInt("id")
        }?.text("air_date")
        val airtime = raw?.takeIf { 'T' in it }?.let { runCatching { Instant.parse(it).atZone(zone) }.getOrNull() }
        val date = airtime?.toLocalDate() ?: listOfNotNull(raw, ep.text("air_date")).firstNotNullOfOrNull {
            runCatching { LocalDate.parse(it) }.getOrNull()
        } ?: return@mapNotNull null
        val kind = if (number == 1) ReleaseKind.Premiere else ReleaseKind.Episode
        val info = "S${season}E$number" + (ep.text("name")?.let { " · $it" } ?: "")
        Release(show, date, kind, info, airtime, season = season, episode = number, episodeName = ep.text("name"))
    }
}

internal suspend fun Connections.showDates(title: Title, from: LocalDate, to: LocalDate): List<Release> {
    val id = title.tmdbId ?: return emptyList()
    val margin = if (enabled(Provider.MDBLIST)) 1L else 0L
    val show = query("tv/$id")
    val seasons = show.rows("seasons").filter { it.optInt("season_number") > 0 }.mapNotNull { season ->
        val date = runCatching { LocalDate.parse(season.text("air_date").orEmpty()) }.getOrNull()
        if (date == null || date > to.plusDays(margin)) null else date to season.optInt("season_number")
    }.sortedBy { it.first }
    // Include the season already in progress and every new season beginning in this window.
    val relevant = listOfNotNull(seasons.lastOrNull { it.first <= from.minusDays(margin) }) + seasons.filter { it.first > from.minusDays(margin) }
    val events = mutableListOf<Release>()
    for ((date, season) in relevant) {
        val rows = coroutineScope {
            val schedule = async { airDates(id, season) }
            val data = query("tv/$id/season/$season")
            seasonReleases(title, season, data, schedule.await())
        }
        if (date in from..to && rows.none { it.kind == ReleaseKind.Premiere })
            events.add(Release(title, date, ReleaseKind.Premiere, "Season $season premiere"))
        events.addAll(rows.filter { it.day in from..to })
    }
    val network = show.rows("networks").mapNotNull { it.text("name") }.distinct().joinToString(" · ").ifBlank { null }
    return events.map { it.copy(network = network) }
}

@Composable
internal fun ReleaseCalendar(library: Library, onOpen: OpenTitle) {
    var epoch by rememberSaveable { mutableLongStateOf(LocalDate.now().toEpochDay()) }
    val day = LocalDate.ofEpochDay(epoch)
    val month = day.withDayOfMonth(1)
    var expanded by rememberSaveable { mutableStateOf(false) }
    var mine by rememberSaveable { mutableStateOf(false) }
    val policy = library.releasePolicy
    val kinds = library.content.kinds
    var filter by rememberSaveable(kinds) { mutableStateOf<ReleaseKind?>(null) }
    val connections = LocalConnections.current
    var revision by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(600000); revision++ } }
    val tracked = if (mine) library.titles.filter { it.tmdbId != null && (it.id in library.saved ||
        it.id in library.favorites || it.id in library.liked || it.id in library.watched ||
        (it.series && library.progress(it).episodes.isNotEmpty())) } else emptyList()
    val start = if (mine) month else day
    val end = if (mine) month.plusMonths(1).minusDays(1) else day
    val zone = ZoneId.systemDefault()
    val source = listOf(zone, start, mine, policy, kinds, connections.releaseCache.revision, tracked.map { it.id }.sorted(), connections.revision)
    var page by remember(source) { mutableIntStateOf(1) }
    var events by remember(source) { mutableStateOf(emptyList<Release>()) }
    var busy by remember(source) { mutableStateOf(true) }
    var more by remember(source) { mutableStateOf(false) }
    var issue by remember(source) { mutableStateOf(false) }
    LaunchedEffect(source, page, revision) {
        busy = true
        issue = false
        more = false
        delay(200)
        val found = mutableListOf<Release>()
        fun publish() { events = found.distinct() }
        try {
            val shows = mutableListOf<Title>()
            if (mine) {
                shows.addAll(tracked.filter { it.series })
                for (film in tracked.filterNot { it.series }) {
                    try {
                        connections.releaseInfo(film, policy).events(film).forEach {
                            if (it.day in start..end) found.add(it)
                        }
                    } catch (e: CancellationException) { throw e } catch (_: Exception) { issue = true }
                }
            } else {
                if (page > 1) found.addAll(events)
                for (tv in kinds) {
                    val type = if (tv) "tv" else "movie"
                    val field = if (tv) "air_date" else "release_date"
                    val area = if (tv) "" else "&region=${policy.region}&with_release_type=3|2|1"
                    try {
                        val margin = if (tv && connections.enabled(Provider.MDBLIST)) 1L else 0L
                        val data = connections.query("discover/$type?$field.gte=${day.minusDays(margin)}" +
                            "&$field.lte=${day.plusDays(margin)}$area&sort_by=popularity.desc&include_adult=false&page=$page")
                        more = more || page < minOf(500, data.optInt("total_pages"))
                        for (row in data.rows("results")) {
                            val title = row.asTitle(tv) ?: continue
                            if (tv) shows.add(title)
                            else found.add(Release(title, day, ReleaseKind.Movie, policy.region))
                        }
                        publish()
                    } catch (e: CancellationException) { throw e } catch (_: Exception) { issue = true }
                }
            }
            publish()
            for (batch in shows.chunked(3)) {
                val rows = batch.map { show -> async {
                    try { connections.showDates(show, start, end) }
                    catch (e: CancellationException) { throw e } catch (_: Exception) { issue = true; emptyList<Release>() }
                } }.awaitAll()
                found.addAll(rows.flatten())
                publish()
            }
        } finally { busy = false }
    }
    val selected = events.filter { it.day == day && (filter == null || it.kind == filter) }
        .sortedBy { it.airtime?.toInstant() ?: Instant.MAX }
    val markers = remember(events) { events.groupBy { it.day }.mapValues { (_, rows) -> rows.map { it.kind }.distinct() } }
    val pretty = day.format(DateTimeFormatter.ofPattern("EEEE, d MMM", Locale.ENGLISH))
    val list = androidx.compose.foundation.lazy.rememberLazyListState()
    val dock = LocalDockScroll.current
    DisposableEffect(list, dock) {
        dock.homeList = list
        onDispose { if (dock.homeList === list) dock.homeList = null }
    }
    LaunchedEffect(day, mine, filter) { list.scrollToItem(0) }
    LazyColumn(Modifier.fillMaxSize(), state = list,
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 145.dp, top = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Column(Modifier.fillMaxWidth().glass().animateContentSize(tween(360)).padding(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton({ epoch = (if (expanded) day.minusMonths(1) else day.minusWeeks(1)).toEpochDay() }) {
                        Icon(Icons.Rounded.ChevronLeft, "Previous")
                    }
                    Row(Modifier.weight(1f).clickable { expanded = !expanded }.padding(vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        AnimatedContent(month, label = "Calendar month") {
                            Text(it.format(DateTimeFormatter.ofPattern("MMM yyyy", Locale.ENGLISH)),
                                fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Icon(if (expanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown, "Toggle month")
                    }
                    Text("Today", Modifier.glass(pill).clickable { epoch = LocalDate.now().toEpochDay() }
                        .padding(horizontal = 10.dp, vertical = 7.dp), fontSize = 13.sp)
                    IconButton({ epoch = (if (expanded) day.plusMonths(1) else day.plusWeeks(1)).toEpochDay() }) {
                        Icon(Icons.Rounded.ChevronRight, "Next")
                    }
                }
                Row {
                    listOf("M","T","W","T","F","S","S").forEach {
                        Box(Modifier.weight(1f).padding(vertical = 5.dp), contentAlignment = Alignment.Center) {
                            Text(it, fontSize = 12.sp, color = pageMuted)
                        }
                    }
                }
                val anchor = if (expanded) month else day
                val first = anchor.minusDays(anchor.dayOfWeek.value - 1L)
                val weeks = if (expanded) (month.lengthOfMonth() + month.dayOfWeek.value + 5) / 7 else 1
                repeat(weeks) { week ->
                    Row {
                        repeat(7) { offset ->
                            val date = first.plusDays(week * 7L + offset)
                            val active = date == day
                            val tint by animateColorAsState(if (active) pink else Color.Transparent, tween(260), label = "Selected day")
                            Column(Modifier.weight(1f).clip(pill).clickable { epoch = date.toEpochDay() },
                                horizontalAlignment = Alignment.CenterHorizontally) {
                                Box(Modifier.size(35.dp).background(tint, CircleShape), contentAlignment = Alignment.Center) {
                                    Text(date.dayOfMonth.toString(), fontWeight = FontWeight.SemiBold, fontSize = 15.sp,
                                        color = when {
                                            active -> ink
                                            date == LocalDate.now() -> pink
                                            date.month == day.month -> pageText
                                            else -> pageMuted.copy(.5f)
                                        })
                                }
                                Row(Modifier.height(9.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                    markers[date].orEmpty().forEach {
                                        Box(Modifier.size(4.dp).background(it.tint, CircleShape))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                FilterPill("All", !mine && filter == null) { mine = false; filter = null }
                FilterPill("My library", mine) { mine = !mine }
                kinds.flatMap { if (it) listOf(ReleaseKind.Premiere, ReleaseKind.Episode) else listOf(ReleaseKind.Movie) }.forEach { kind ->
                    FilterPill(kind.label, filter == kind) { filter = if (filter == kind) null else kind }
                }
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(pretty, Modifier.weight(1f), fontWeight = FontWeight.SemiBold, fontSize = 20.sp)
                IconButton({ page = 1; revision++ }) { Icon(Icons.Rounded.Refresh, "Refresh schedule", tint = lavender) }
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth(), color = pink)
            if (issue) Text("Some dates could not load. Tap refresh to retry.", color = pageMuted)
            if (!busy && !issue && selected.isEmpty())
                Text(if (mine && tracked.isEmpty()) "Save movies or follow shows to see their releases here."
                    else "No releases listed for this day in this selection.", color = pageMuted)
        }
        items(selected) { event ->
            val bounds = remember(event) { mutableStateOf(Rect.Zero) }
            Row(Modifier.fillMaxWidth().glass().clickable { onOpen(event.title, bounds.value) }.padding(10.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Poster(event.title, Modifier.width(68.dp).aspectRatio(2f / 3f).clip(library.posterShape).posterBounds(bounds), library.posterShape)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(when (event.kind) {
                        ReleaseKind.Movie -> "Movie release"
                        ReleaseKind.Premiere -> "Season premiere"
                        ReleaseKind.Episode -> "Episode"
                    }, color = event.kind.tint, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    Text(event.title.name, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                    if (event.info.isNotBlank()) Text(event.info, color = pageMuted, fontSize = 14.sp, lineHeight = 18.sp)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Rounded.CalendarMonth, null, Modifier.size(15.dp), tint = muted)
                        Text(event.day.format(dateLabel), fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    }
                    event.network?.let { Text(it, fontSize = 13.sp, color = lavender) }
                    event.airtime?.let { local ->
                        Row(Modifier.glass(pill, event.kind.tint.copy(.10f)).padding(horizontal = 9.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            Icon(Icons.Rounded.Schedule, null, Modifier.size(15.dp), tint = event.kind.tint)
                            Text(local.format(timeLabel), fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }
                Icon(Icons.Rounded.ChevronRight, null, tint = muted)
            }
        }
        if (more && !busy) item { GlassButton({ busy = true; page++ }) { Text("More releases") } }
    }
}
