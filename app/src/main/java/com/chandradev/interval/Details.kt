package com.chandradev.interval

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.animation.core.animateFloatAsState
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import coil3.compose.AsyncImage
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource

internal val pink = Color(0xffff739c)
private val blue = Color(0xff179bff)
private val secondary = Color.White.copy(.73f)
private sealed interface DetailPage {
    data class Work(val title: Title) : DetailPage
    data class Person(val actor: Actor) : DetailPage
    data class Company(val studio: Studio, val shows: Boolean) : DetailPage
}

@Composable
internal fun Details(title: Title, library: Library, dismiss: () -> Unit, navigate: (Section) -> Unit) {
    val history = remember(title.id) { mutableStateListOf<DetailPage>(DetailPage.Work(title)) }
    val state = rememberSaveableStateHolder()
    val index = history.lastIndex
    val current = history[index]
    // Ignore late clicks from a page that has already been replaced.
    fun push(page: DetailPage) {
        if (history.lastOrNull() === current && page != current) history.add(page)
    }
    val close: () -> Unit = {
        if (history.lastOrNull() === current) {
            if (index > 0) {
                state.removeState(index)
                history.removeAt(index)
            } else dismiss()
        }
    }
    BackHandler(index > 0) { close() }
    val open: (Title) -> Unit = { next ->
        val cached = library.find(next.id)?.takeIf { it.tmdbId == next.tmdbId }
        push(DetailPage.Work(cached ?: next))
    }
    // Recreate the scroll, player and artwork layers even for Work -> Work.
    key(index, current) {
        state.SaveableStateProvider(index) {
            when (current) {
                is DetailPage.Work -> TitleDetails(current.title, library, close, navigate, open,
                    person = { push(DetailPage.Person(it)) },
                    studio = { push(DetailPage.Company(it, current.title.series)) })
                is DetailPage.Person -> PersonPage(current.actor, library, close, navigate, open)
                is DetailPage.Company -> StudioPage(current.studio, current.shows, library, close, navigate, open)
            }
        }
    }
}

@Composable
private fun TitleDetails(base: Title, library: Library, dismiss: () -> Unit,
    navigate: (Section) -> Unit, open: (Title) -> Unit, person: (Actor) -> Unit, studio: (Studio) -> Unit) {
    val haze = remember { HazeState() }
    val live = rememberEnrichment(base, library.market)
    val tmdb = live.data[Provider.TMDB]
    val tvdb = live.data[Provider.TVDB]
    val title = tmdb?.title ?: base
    val guide = tmdb?.guide
    val facts = title.facts
    LaunchedEffect(title) {
        withFrameNanos { }
        library.rememberTitle(title)
    }
    val ratings = live.data[Provider.MDBLIST]?.ratings.orEmpty()
    val trailers = guide?.trailers.orEmpty()
    var attempt by remember(trailers) { mutableIntStateOf(0) }
    val trailer = trailers.getOrNull(attempt)
    var requested by remember(trailers) { mutableStateOf(false) }
    var tapNeeded by remember(trailers) { mutableStateOf(false) }
    var playerVisible by remember(trailers) { mutableStateOf(false) }
    var unavailable by remember(trailers) { mutableStateOf(false) }
    var manual by remember(trailers) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val stopTrailer = {
        requested = false
        tapNeeded = false
        playerVisible = false
    }
    val localArt = facts.backdrop ?: title.posterUrl
    val backdrop = facts.backdropOverride ?: tmdb?.backdrop ?: localArt
    var art by remember(backdrop) { mutableStateOf(backdrop) }
    var progress by remember(title) { mutableStateOf(library.progress(title)) }
    var rating by remember(title) { mutableIntStateOf(library.rating(title.id)) }
    var episodes by rememberSaveable(title.id) { mutableStateOf(false) }
    val scroll = rememberScrollState()
    val dockScroll = remember { DockScroll() }
    val record: (Progress) -> Unit = {
        progress = it
        library.record(title.id, it)
    }
    val rate: (Int) -> Unit = {
        rating = it
        library.rate(title.id, it)
    }
    Surface(Modifier.fillMaxSize(), color = ink, contentColor = Color.White) {
        BoxWithConstraints(Modifier.fillMaxSize().nestedScroll(dockScroll)) {
            val width = minOf(maxWidth, 540.dp, maxHeight * .77f)
            val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
            val videoTop = topInset + 62.dp
            val videoHeight = (maxWidth * .5625f).coerceAtMost(maxHeight - videoTop).coerceAtLeast(200.dp)
            val canPlay = maxWidth >= 200.dp && maxHeight >= videoTop + videoHeight
            val heroHeight = if (canPlay && trailers.isNotEmpty()) maxOf(width * .78f, videoTop + videoHeight)
                else width * .78f
            val density = LocalDensity.current
            val heroPx = with(density) { heroHeight.toPx() }
            val headerPx = with(density) { videoTop.toPx() }
            val limit = with(density) { videoHeight.toPx() * .42f }
            val visible by remember(limit, scroll) { derivedStateOf { scroll.value < limit } }
            var logoHeight by remember { mutableIntStateOf(0) }
            LaunchedEffect(trailers, canPlay) {
                if (canPlay && trailers.isNotEmpty() && library.autoTrailers && !library.reduceMotion) {
                    delay(900)
                    if (!manual && visible) requested = true
                }
            }
            LaunchedEffect(visible, canPlay) { if (!visible || !canPlay) stopTrailer() }
            val playing = playerVisible && requested && visible && canPlay
            val posterAlpha by animateFloatAsState(if (playing) 0f else 1f, label = "Hero artwork")
            // Keep the live WebView out of the blur capture layer.
            Box(Modifier.fillMaxSize().then(if (requested) Modifier else Modifier.hazeSource(haze))) {
                Box(Modifier.fillMaxSize().then(if (requested) Modifier.hazeSource(haze) else Modifier)) {
                    AmbientArt(art)
                }
                val fadeHeader by remember(heroPx, headerPx, scroll) {
                    derivedStateOf { scroll.value > heroPx - headerPx }
                }
                Box(Modifier.fillMaxSize().graphicsLayer {
                    compositingStrategy = if (fadeHeader) CompositingStrategy.Offscreen else CompositingStrategy.Auto
                }.drawWithContent {
                    drawContent()
                    if (fadeHeader) {
                        drawRect(Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color.Black),
                            startY = headerPx - 15.dp.toPx(), endY = headerPx + 18.dp.toPx()
                        ), blendMode = BlendMode.DstIn)
                    }
                }.verticalScroll(scroll), contentAlignment = Alignment.TopCenter) {
                    Box(Modifier.fillMaxWidth().height(heroHeight).graphicsLayer { alpha = if (playing) posterAlpha else 1f }) {
                        HeroArt(title, art, width) { art = if (art != localArt) localArt else title.posterUrl }
                    }
                    if (requested && visible && canPlay && trailer != null) {
                        key(trailer) {
                            Box(Modifier.fillMaxWidth().padding(top = videoTop).height(videoHeight)) {
                                HybridTrailer(trailer, onPlaying = { playerVisible = it }, onPrompt = { tapNeeded = it }, onFailure = {
                                    tapNeeded = false
                                    playerVisible = false
                                    if (attempt < trailers.lastIndex) attempt++ else {
                                        unavailable = true
                                        stopTrailer()
                                    }
                                }, close = stopTrailer)
                                if (!playerVisible && !tapNeeded) {
                                    CircularProgressIndicator(Modifier.align(Alignment.Center).size(36.dp)
                                        .glass(CircleShape, Color.Black.copy(.45f)).padding(7.dp),
                                        color = Color.White, strokeWidth = 2.dp)
                                }
                            }
                        }
                    }
                    Column(Modifier.width(width).navigationBarsPadding().padding(bottom = 106.dp),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        Spacer(Modifier.height(heroHeight))
                        Box(Modifier.onSizeChanged { logoHeight = it.height }.graphicsLayer {
                            val distance = heroPx + logoHeight / 2f - scroll.value - headerPx
                            alpha = (distance / 32.dp.toPx()).coerceIn(0f, 1f)
                        }) {
                            TitleLogo(title, width, guide?.logo)
                        }
                        Metadata(title, progress, rating, library.showScores, tmdb?.tmdbScore, rate)
                        if (trailer != null) {
                            Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (canPlay) GlassButton({
                                    manual = true
                                    if (requested) stopTrailer() else scope.launch {
                                        scroll.animateScrollTo(0)
                                        unavailable = false
                                        attempt = 0
                                        requested = true
                                    }
                                }) {
                                    Text(when {
                                        playerVisible || tapNeeded -> "Show poster"
                                        requested -> "Cancel loading"
                                        unavailable -> "Retry trailer"
                                        else -> "▶  Play trailer"
                                    })
                                }
                            }
                        }
                        if (unavailable && !requested) Text("Trailer unavailable", color = muted, fontSize = 13.sp)
                        Spacer(Modifier.height(16.dp))
                        TrackingActions(title, library, progress, rating,
                            toggle = { record(progress.markAll(facts, !progress.watched, today())) },
                            clear = { rate(0) })
                        TasteButtons(title, library)
                        Column(Modifier.fillMaxWidth().padding(horizontal = 17.dp)) {
                            Spacer(Modifier.height(20.dp))
                            live.errors.values.distinct().forEach { reason ->
                                GlassButton({ live.retry++ }, Modifier.padding(bottom = 10.dp)) {
                                    Text("$reason  Retry", fontSize = 13.sp)
                                }
                            }
                            if (title.series) {
                                val count = guide?.seasons?.size?.takeIf { it > 0 } ?: facts.seasons.count { it > 0 }
                                EpisodeTabs(episodes, count > 1) { episodes = it }
                                Spacer(Modifier.height(19.dp))
                            }
                            if (episodes) {
                                EpisodeList(title, progress, tvdb, guide?.seasons.orEmpty(), library) { key ->
                                    record(progress.toggleEpisode(facts, key, today()))
                                }
                            } else {
                                val synopsis = tmdb?.overview?.takeIf { it.isNotBlank() } ?: tvdb?.overview ?: title.overview
                                if (synopsis.isNotBlank()) Synopsis(synopsis)
                                if (guide != null) Availability(guide, library.market)
                                if (library.showScores) {
                                    val scores = buildMap<String, String> {
                                        tmdb?.tmdbScore?.let { put("TMDB", "$it/5") }
                                        for ((source, value) in ratings) if (!containsKey(source)) put(source, value)
                                    }
                                    if (scores.isNotEmpty()) ExternalRatings(scores)
                                }
                                Production(guide?.studios.orEmpty(), if (title.series) null else facts.studio, studio)
                                live.data[Provider.MDBLIST]?.awards?.let { Awards(it, facts.imdb) }
                                Spacer(Modifier.height(18.dp))
                                Text("Details", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                                Spacer(Modifier.height(5.dp))
                                FactPanel(title, tmdb?.originalTitle, guide)
                                if (guide != null) {
                                    guide.collection?.let { CollectionRail(it, title, library, open) }
                                    Cast("Cast", guide.cast, person)
                                    Cast("Crew", guide.crew, person)
                                    MoreLikeThis(guide, library, open)
                                }
                            }
                        }
                    }
                }
            }
            val favorite = title.id in library.favorites
            Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 14.dp, vertical = 9.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically) {
                RoundAction(Icons.Rounded.KeyboardArrowDown, "Close details", Color.White, dismiss)
                Box(Modifier.weight(1f).padding(horizontal = 10.dp).height(44.dp).graphicsLayer {
                    val distance = scroll.value + headerPx - heroPx - logoHeight / 2f
                    alpha = (distance / 28.dp.toPx()).coerceIn(0f, 1f)
                }, contentAlignment = Alignment.Center) {
                    var fallback by remember(guide?.logo) { mutableStateOf(false) }
                    val logo = if (fallback) facts.logo else guide?.logo ?: facts.logo
                    if (logo != null) AsyncImage(logo, title.name,
                        Modifier.fillMaxSize(), contentScale = ContentScale.Fit,
                        onError = { fallback = true })
                }
                RoundAction(if (favorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    if (favorite) "Remove from favorites" else "Add to favorites",
                    if (favorite) pink else Color.White) { library.favorite(title.id) }
            }
            IntervalDock(haze, dockScroll, library, navigate)
        }
    }
}

@Composable
private fun RoundAction(icon: ImageVector, label: String, tint: Color, action: () -> Unit) {
    IconButton(action, Modifier.size(44.dp).glass(CircleShape, Color.Black.copy(.24f))) {
        Icon(icon, label, tint = tint, modifier = Modifier.size(24.dp))
    }
}

@Composable
private fun Metadata(title: Title, progress: Progress, rating: Int, showScores: Boolean,
    tmdbScore: String?, rate: (Int) -> Unit) {
    val facts = title.facts
    Text(facts.date, fontSize = 14.sp, lineHeight = 20.sp, color = secondary)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(title.genre.substringBefore(", "), fontSize = 14.sp, lineHeight = 20.sp, color = secondary)
        if (showScores) (tmdbScore ?: facts.score)?.let {
            Spacer(Modifier.width(6.dp))
            Icon(Icons.Rounded.Star, "Audience score", Modifier.size(16.dp), tint = Color(0xff1395ad))
            Text(it, fontSize = 14.sp, color = secondary)
        }
    }
    if (!title.series && progress.watched) {
        Text(progress.date?.let { "Watched • $it" } ?: "Watched", fontSize = 14.sp, lineHeight = 20.sp,
            color = secondary)
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        for (star in 1..5) {
            Box(Modifier.width(20.dp).height(25.dp).clickable(role = Role.Button) { rate(star) },
                contentAlignment = Alignment.Center) {
                Icon(if (star <= rating) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                    "Rate $star out of 5", tint = blue, modifier = Modifier.size(19.dp))
            }
        }
    }
    if (facts.tagline.isNotBlank()) Text(facts.tagline, fontStyle = FontStyle.Italic, fontSize = 14.sp, lineHeight = 20.sp,
        color = secondary, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 20.dp))
}

@Composable
private fun TrackingActions(
    title: Title, library: Library, progress: Progress, rating: Int,
    toggle: () -> Unit, clear: () -> Unit
) {
    var menu by remember { mutableStateOf(false) }
    val label = when {
        title.series && progress.watched && title.facts.ongoing -> "Up To Date"
        progress.watched -> "Watched"
        title.series -> "Mark up to date"
        else -> "Mark watched"
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.glass(pill).clickable(role = Role.Button, onClick = toggle)
            .heightIn(min = 44.dp).padding(horizontal = 22.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            val icon = when {
                !progress.watched -> Icons.Rounded.RadioButtonUnchecked
                title.series -> Icons.Rounded.CheckCircle
                else -> Icons.Rounded.LibraryAddCheck
            }
            Icon(icon, null, Modifier.size(19.dp))
            Text(label, fontSize = 16.sp, fontWeight = FontWeight.Medium)
        }
        Box {
            IconButton({ menu = true }, Modifier.size(44.dp).glass(CircleShape)) {
                Icon(Icons.Rounded.MoreHoriz, "More actions", Modifier.size(19.dp))
            }
            GlassMenu(menu, { menu = false }) {
                GlassItem(text = {
                    Text(if (title.id in library.saved) "Remove from watchlist" else "Add to watchlist")
                }, onClick = {
                    library.toggleBookmark(title)
                    menu = false
                })
                if (rating > 0) GlassItem(text = { Text("Clear rating") }, onClick = {
                    clear()
                    menu = false
                })
                if (progress.watched) GlassItem(text = { Text("Mark unwatched") }, onClick = {
                    toggle()
                    menu = false
                })
            }
        }
    }
}

@Composable
internal fun Synopsis(overview: String) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    var overflow by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().glass().animateContentSize().padding(horizontal = 15.dp, vertical = 14.dp)) {
        Box {
            Text(overview, fontSize = 16.sp, lineHeight = 21.sp, maxLines = if (expanded) Int.MAX_VALUE else 3,
                onTextLayout = { if (!expanded) overflow = it.hasVisualOverflow },
                modifier = Modifier.fillMaxWidth().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawWithContent {
                        drawContent()
                        if (!expanded && overflow) {
                            drawRect(Brush.verticalGradient(.54f to Color.Black, 1f to Color.Black.copy(.2f)),
                                blendMode = BlendMode.DstIn)
                            val last = 21.sp.toPx()
                            drawRect(Brush.horizontalGradient(.73f to Color.Black, .86f to Color.Transparent),
                                topLeft = Offset(0f, size.height - last), blendMode = BlendMode.DstIn)
                        }
                    })
            if (overflow && !expanded) {
                Text("More", Modifier.align(Alignment.BottomEnd).clickable { expanded = true },
                    fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            }
        }
        if (expanded) {
            Text("Less", Modifier.align(Alignment.End)
                .clickable { expanded = false }.padding(top = 4.dp),
                fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        }
    }
}

@Composable
private fun ExternalRatings(ratings: Map<String, String>) {
    Spacer(Modifier.height(18.dp))
    Text("Ratings", fontWeight = FontWeight.SemiBold)
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for ((source, score) in ratings) {
            RatingMark(source, score)
        }
    }
}

@Composable
private fun FactPanel(title: Title, originalTitle: String?, guide: Guide?) {
    val facts = title.facts
    Column(Modifier.fillMaxWidth().glass()) {
        FactRow(Icons.Rounded.DateRange, if (title.series) "First Air Date" else "Release Date", facts.date)
        if (originalTitle != null && originalTitle != title.name) {
            FactRow(Icons.Rounded.LocalMovies, "Original Title", originalTitle)
        }
        if (title.series && facts.seasons.isNotEmpty()) {
            val count = facts.seasons.size
            val status = if (guide != null) "" else if (facts.ongoing) " · Returning series" else " · Ended"
            FactRow(Icons.Rounded.Tv, "Show Status",
                "$count ${if (count == 1) "Season" else "Seasons"} · ${facts.episodes.size} Episodes$status")
        }
        if (title.series) facts.studio?.let {
            FactRow(Icons.Rounded.Business, "Original TV Network", it)
        }
        facts.runtime?.let {
            FactRow(Icons.Rounded.Schedule, if (title.series) "Episode Runtime" else "Runtime", it)
        }
        guide?.info?.forEach { (name, value) ->
            FactRow(when (name) {
                "Languages", "Country" -> Icons.Rounded.Language
                "Next episode" -> Icons.Rounded.DateRange
                else -> Icons.Rounded.Theaters
            }, name, value)
        }
        if (guide == null) title.listing?.let {
            FactRow(Icons.Rounded.Language, "Languages", it.languages.joinToString(", "))
            FactRow(Icons.Rounded.Theaters, "Certificate", it.certificate)
        }
        FactRow(Icons.Rounded.LocalMovies, "Genre", title.genre)
    }
}

@Composable
private fun FactRow(icon: ImageVector, heading: String, value: String) {
    Row(Modifier.fillMaxWidth().heightIn(min = 62.dp).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Icon(icon, null, Modifier.size(20.dp))
        Column {
            Text(heading, fontSize = 14.sp, lineHeight = 18.sp)
            Text(value, fontSize = 13.sp, lineHeight = 17.sp, color = secondary)
        }
    }
    HorizontalDivider(Modifier.padding(start = 50.dp), thickness = .5.dp, color = Color.White.copy(.14f))
}
