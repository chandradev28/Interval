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

internal val movieColor: Color @Composable get() = LocalMediaColors.current.movie
internal val showColor: Color @Composable get() = LocalMediaColors.current.show
@Composable
internal fun Title.accent() = if (series) showColor else movieColor
internal fun Title.releaseDay(): LocalDate? =
    runCatching { LocalDate.parse(facts.date, DateTimeFormatter.ofPattern("MMM d, uuuu", Locale.ENGLISH)) }.getOrNull()
internal fun LocalDate.shortDay(): String = format(DateTimeFormatter.ofPattern("d MMM uuuu", Locale.ENGLISH))

@Composable
internal fun TrackerHome(library: Library, navigate: (Section) -> Unit, onOpen: OpenTitle, browse: (String) -> Unit) {
    val kinds = library.content.kinds
    if (kinds.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            GlassButton({ navigate(Section.Settings) }) { Text("Choose what you track in Content") }
        }
        return
    }
    var selectedType by rememberSaveable { mutableIntStateOf(0) }
    val type = selectedType.takeIf { it in library.content.tabs } ?: 0
    val preferShows = if (type == 0) kinds.first() else type == 2
    val connections = LocalConnections.current
    val list = rememberLazyListState()
    val dock = LocalDockScroll.current
    DisposableEffect(list, dock) {
        dock.homeList = list
        onDispose { if (dock.homeList === list) dock.homeList = null }
    }
    val titles = library.titles.filter { type == 0 || it.series == (type == 2) }
    val tracked = titles.filter { it.id in library.saved || it.id in library.favorites ||
        it.id in library.watched || library.progress(it).episodes.isNotEmpty() }
    val queue = tracked.filter { it.id !in library.watched && (it.id in library.saved ||
        it.id in library.favorites || library.progress(it).episodes.isNotEmpty()) }
    val recent = tracked.filter { it.id in library.watched || library.progress(it).episodes.isNotEmpty() }
        .sortedWith(compareByDescending<Title> { library.lastViewed(it.id) }.thenByDescending { library.progress(it).date?.let { date ->
            runCatching { LocalDate.parse(date, DateTimeFormatter.ofPattern("MMM d, uuuu", Locale.ENGLISH)) }.getOrNull()
        } })
    val recommendation = rememberResults(if (tracked.isEmpty())
        Discover(tv = preferShows, shelf = if (preferShows) HomeShelf.Series else HomeShelf.Films) else null)
    val hero = queue.firstOrNull() ?: recent.firstOrNull() ?: recommendation?.titles?.firstOrNull()
    SideEffect { dock.feature = hero }
    val day = LocalDate.now()
    val policy = library.releasePolicy
    val films = tracked.filterNot { it.series }
    var dates by remember(policy, connections.releaseCache.revision) { mutableStateOf(emptyMap<String, FilmDates>()) }
    var checkingMovies by remember { mutableStateOf(false) }
    var missingDates by remember { mutableStateOf(false) }
    LaunchedEffect(films.map { it.id }, policy, connections.revision, connections.releaseCache.revision) {
        checkingMovies = connections.enabled(Provider.TMDB) && films.isNotEmpty()
        missingDates = false
        if (checkingMovies) {
            missingDates = connections.loadFilmDates(films, policy) { dates = dates + it } > 0
            checkingMovies = false
        }
    }
    val futureFilms = films.flatMap { film ->
        val info = dates[film.id] ?: FilmDates(film.releaseDay(), null, null)
        info.events(film).filter { it.day >= day }
    }
    val shows = tracked.filter { it.series && it.tmdbId != null }
    var next by remember { mutableStateOf(emptyList<Pair<Title, LocalDate>>()) }
    var loading by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(shows.map { it.id }, day, connections.revision) {
        next = emptyList()
        failed = false
        if (connections.enabled(Provider.TMDB)) {
            loading = true
            for (batch in shows.chunked(3)) {
                next = next + batch.map { show -> async {
                    try {
                        val data = connections.query("tv/${show.tmdbId}")
                        val date = data.optJSONObject("next_episode_to_air")?.text("air_date") ?: data.text("first_air_date")
                        date?.let { LocalDate.parse(it) }?.takeIf { it >= day }?.let { show to it }
                    } catch (e: CancellationException) { throw e } catch (_: Exception) {
                        failed = true
                        null
                    }
                } }.awaitAll().filterNotNull()
            }
        }
        loading = false
    }
    val releases = (futureFilms + next.filter { it.first in shows }.map {
        Release(it.first, it.second, ReleaseKind.Episode, "")
    }).sortedBy { it.day }
    Box(Modifier.fillMaxSize().background(pageColor)) {
        val homeArt = rememberDockBackdrop()
        LazyColumn(Modifier.fillMaxSize().dockSource(homeArt), state = list, contentPadding = PaddingValues(bottom = 190.dp)) {
            item {
                if (hero != null) CompositionLocalProvider(LocalContentColor provides Color.White) { HomeHero(hero, onOpen) }
                else Box(Modifier.fillMaxWidth().height(260.dp).topGlow(), contentAlignment = Alignment.Center) {
                    when {
                        recommendation?.loading == true -> CircularProgressIndicator(color = sun)
                        recommendation?.message != null -> GlassButton(recommendation::retry) { Text("Retry") }
                        else -> GlassButton({ navigate(Section.Settings) }) { Text("Connect TMDB in Settings") }
                    }
                }
            }
            item {
                Row(Modifier.padding(start = 6.dp, top = 16.dp, bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    val icons = listOf(Icons.Rounded.GridView, Icons.Rounded.Theaters, Icons.Rounded.LiveTv)
                    library.content.tabs.forEach { i ->
                        val label = listOf("All", "Movies", "Shows")[i]
                        val tint = when (i) { 1 -> movieColor; 2 -> showColor; else -> pageText }
                        Row(Modifier.actionSurface(pill, if (type == i) tint.copy(if (i == 0) .25f else .58f) else cardColor)
                            .border(1.dp, Color.White.copy(.14f), pill).clickable { selectedType = i }
                            .padding(horizontal = 13.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(icons[i], null, Modifier.size(17.dp))
                            Text(label, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }
            for (tv in kinds) {
                val group = queue.filter { it.series == tv }
                if (type != 0 && tv != (type == 2)) continue
                item(if (tv) "shows" else "movies") {
                    HomeHeading(if (tv) "Shows" else "Movies") {
                        if (group.isEmpty()) browse(if (tv) HomeShelf.Series.name else HomeShelf.Films.name)
                        else navigate(Section.Watchlist)
                    }
                    if (group.isNotEmpty()) BoxWithConstraints(Modifier.fillMaxWidth()) {
                        val cardWidth = minOf(510.dp, maxWidth - 12.dp)
                        LazyRow(contentPadding = PaddingValues(horizontal = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(group, key = { it.id }) { work ->
                                LandscapeCard(work, Modifier.width(cardWidth), onOpen, dates[work.id]?.theatrical?.year?.toString() ?: work.year.takeIf { it > 0 }?.toString()) {
                                    library.record(work.id, library.progress(work).markAll(work.facts, true, today()))
                                }
                            }
                        }
                    }
                }
            }
            item {
                HomeHeading("Releases") { navigate(Section.Calendar) }
                if (releases.isEmpty()) Column(Modifier.fillMaxWidth().padding(vertical = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Rounded.EventBusy, null, Modifier.size(49.dp), tint = Color.Gray)
                    Spacer(Modifier.height(18.dp))
                    Text(when { loading || checkingMovies -> "Checking releases"; failed || missingDates -> "Schedule unavailable"; else -> "Nothing Scheduled" },
                        fontSize = 21.sp, fontWeight = FontWeight.SemiBold)
                    Text(when { loading || checkingMovies -> "Checking your library…"; failed || missingDates -> "Open Calendar to retry."; else -> "No upcoming releases." },
                        fontSize = 19.sp, color = Color.Gray)
                } else LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(horizontal = 6.dp)) {
                    items(releases) { event ->
                        val prefix = if (event.info.isBlank()) "" else "Digital · "
                        LandscapeCard(event.title, Modifier.width(210.dp), onOpen, prefix + event.day.shortDay())
                    }
                }
            }
            item {
                HomeHeading("Recently Watched") { navigate(Section.Watched) }
                if (recent.isEmpty()) Text("No watch history yet.", Modifier.padding(start = 8.dp), color = pageMuted)
                else LazyRow(horizontalArrangement = Arrangement.spacedBy(9.dp), contentPadding = PaddingValues(horizontal = 6.dp)) {
                    items(recent, key = { it.id }) { work -> LandscapeCard(work, Modifier.width(171.dp), onOpen, library.shelfDate(work)) }
                }
            }
        }
        IconButton({ navigate(Section.Settings) }, Modifier.statusBarsPadding().padding(start = 17.dp, top = 8.dp)
            .size(48.dp).actionSurface(CircleShape, source = homeArt)) {
            Icon(Icons.Rounded.Settings, "Settings", Modifier.size(25.dp), tint = sun)
        }
    }
}

@Composable
private fun HomeHeading(name: String, action: () -> Unit) {
    Row(Modifier.padding(start = 6.dp, top = 18.dp, bottom = 6.dp).clickable(onClick = action).height(44.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(name, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
        Icon(Icons.Rounded.ChevronRight, null, Modifier.size(20.dp), tint = Color.Gray)
    }
}

@Composable
internal fun HomeHero(title: Title, onOpen: OpenTitle) {
    val connections = LocalConnections.current
    val cached = remember(title.id, connections.revision) { connections.heroArtwork.get(title.id) }
    var portrait by remember(title.id, connections.revision) { mutableStateOf(cached?.first) }
    var logo by remember(title.id, connections.revision) { mutableStateOf(cached?.second) }
    LaunchedEffect(title.id, connections.revision) {
        if (cached == null && title.tmdbId != null && connections.enabled(Provider.TMDB)) {
            val type = if (title.series) "tv" else "movie"
            try {
                val data = connections.query("$type/${title.tmdbId}/images?include_image_language=en,null")
                portrait = data.rows("posters").firstOrNull { it.isNull("iso_639_1") }?.image("file_path","w780")
                logo = data.rows("logos").firstOrNull { it.text("iso_639_1") == "en" &&
                    it.text("file_path")?.endsWith(".png") == true }?.image("file_path","w500")
                connections.heroArtwork.put(title.id, portrait to logo)
            } catch (e: CancellationException) { throw e } catch (_: Exception) { /* cached title artwork */ }
        }
    }
    val bounds = remember { mutableStateOf(Rect.Zero) }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val width = maxWidth.coerceAtMost(520.dp)
        Box(Modifier.fillMaxWidth().height(width * 1.02f).posterBounds(bounds).clickable { onOpen(title, bounds.value) },
            contentAlignment = Alignment.BottomCenter) {
            AsyncImage(portrait ?: title.facts.backdrop ?: title.posterUrl, title.name, Modifier.matchParentSize(),
                alignment = Alignment.TopCenter, contentScale = ContentScale.Crop)
            Box(Modifier.matchParentSize().background(Brush.verticalGradient(0f to Color.Black.copy(.33f),
                .23f to Color.Transparent, .58f to Color.Transparent, .97f to Color.Black)))
            Box(Modifier.padding(bottom = 28.dp)) { TitleLogo(title, width * .78f, logo) }
        }
    }
}

@Composable
private fun LandscapeCard(title: Title, modifier: Modifier, onOpen: OpenTitle, subtitle: String? = null,
    complete: (() -> Unit)? = null) {
    val bounds = remember(title.id) { mutableStateOf(Rect.Zero) }
    Box(modifier.aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp))
        .coverBorder(RoundedCornerShape(12.dp)).background(ink)
        .posterBounds(bounds).clickable { onOpen(title, bounds.value) }, contentAlignment = Alignment.BottomStart) {
        AsyncImage(title.facts.backdrop ?: title.posterUrl, title.name, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
        if (subtitle != null || complete != null) Row(Modifier.fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(.94f))))
            .padding(start = 7.dp, end = 4.dp, top = 26.dp, bottom = 7.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title.name, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                subtitle?.let { Text(it, fontSize = 13.sp, color = muted) }
            }
            if (complete != null) IconButton(complete) {
                Icon(Icons.Rounded.RadioButtonUnchecked, "Mark watched", Modifier.size(34.dp), tint = Color.White.copy(.74f))
            }
        }
    }
}
