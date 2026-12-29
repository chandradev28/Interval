package com.chandradev.interval

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.updateTransition
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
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

internal val pink = Color(0xffff739c)
private val secondary = Color.White.copy(.73f)
internal sealed interface DetailPage {
    data class Work(val title: Title) : DetailPage
    data class Franchise(val collection: MovieCollection) : DetailPage
    data class Person(val actor: Actor) : DetailPage
    data class Company(val studio: Studio, val shows: Boolean) : DetailPage
}

@Composable
internal fun Details(title: Title, library: Library, dismiss: () -> Unit, navigate: (Section) -> Unit) {
    DetailStack(DetailPage.Work(title), library, dismiss, navigate)
}

private class DetailEntry(val page: DetailPage, val origin: Rect, val depth: Int, val token: Int)

@Composable
internal fun DetailStack(initial: DetailPage, library: Library, dismiss: () -> Unit, navigate: (Section) -> Unit) {
    val history = remember(initial) { mutableStateListOf(DetailEntry(initial, Rect.Zero, 0, 0)) }
    var token by remember { mutableIntStateOf(0) }
    val state = rememberSaveableStateHolder()
    val top = history.last()
    fun pop(entry: DetailEntry) {
        if (history.lastOrNull() !== entry) return
        if (entry.depth == 0) dismiss() else {
            state.removeState(entry.token)
            history.removeAt(entry.depth)
        }
    }
    BackHandler(top.depth > 0) { pop(top) }
    val stack = updateTransition(top, label = "Detail history")
    stack.AnimatedContent(transitionSpec = {
        // On back, reveal the restored page underneath the returning card.
        (EnterTransition.None togetherWith ExitTransition.KeepUntilTransitionsFinished).apply {
            targetContentZIndex = targetState.depth.toFloat()
        }.using(null)
    }, contentKey = { it.token }) { entry ->
        val current = entry.page
        fun push(page: DetailPage, origin: Rect = Rect.Zero) {
            if (history.lastOrNull() === entry && page != current) {
                history.add(DetailEntry(page, origin, entry.depth + 1, ++token))
            }
        }
        val close = { pop(entry) }
        val open: OpenTitle = { next, bounds ->
            val cached = library.find(next.id)?.takeIf { it.tmdbId == next.tmdbId }
            push(DetailPage.Work(cached ?: next), bounds)
        }
        val opening = remember { entry.depth > stack.currentState.depth }
        val closing = entry.depth > top.depth
        DetailMotion((current as? DetailPage.Work)?.title, entry.origin, library, opening, closing) {
            state.SaveableStateProvider(entry.token) {
                when (current) {
                    is DetailPage.Work -> TitleDetails(current.title, library, close, navigate, open,
                        person = { actor, origin -> push(DetailPage.Person(actor), origin) },
                        studio = { push(DetailPage.Company(it, current.title.series)) },
                        franchise = { collection, origin -> push(DetailPage.Franchise(collection), origin) })
                    is DetailPage.Franchise -> FranchisePage(current.collection, library, close, navigate, open)
                    is DetailPage.Person -> PersonPage(current.actor, library, close, navigate, open)
                    is DetailPage.Company -> StudioPage(current.studio, current.shows, library, close, navigate, open)
                }
            }
        }
    }
}

@Composable
private fun TitleDetails(base: Title, library: Library, dismiss: () -> Unit,
    navigate: (Section) -> Unit, open: OpenTitle, person: (Actor, Rect) -> Unit, studio: (Studio) -> Unit,
    franchise: (MovieCollection, Rect) -> Unit) {
    val live = rememberEnrichment(base, library.releaseRegion, library.contentLanguage)
    val tmdb = live.data[Provider.TMDB]
    val tvdb = live.data[Provider.TVDB]
    val original = tmdb?.title ?: base
    val guide = tmdb?.guide
    val regional = guide?.releases?.dates(library.releasePolicy)
    val title = remember(original, regional) { original.regionalDate(regional?.theatrical) }
    val facts = title.facts
    LaunchedEffect(title, guide?.cast) {
        withFrameNanos { }
        library.rememberTitle(original)
        guide?.let { library.rememberCast(original.id, it.cast) }
    }
    val ratings = live.data[Provider.MDBLIST]?.ratings.orEmpty()
    val trailers = guide?.trailers.orEmpty()
    var attempt by remember(trailers) { mutableIntStateOf(0) }
    val trailer = trailers.getOrNull(attempt)
    var requested by remember(trailers) { mutableStateOf(false) }
    var tapNeeded by remember(trailers) { mutableStateOf(false) }
    var playerVisible by remember(trailers) { mutableStateOf(false) }
    var unavailable by remember(trailers) { mutableStateOf(false) }
    val request = remember(base.id) { library.continuing.consume(base.id) }
    var direct by rememberSaveable(base.id) { mutableStateOf(request != null) }
    var previewDismissed by rememberSaveable(base.id) { mutableStateOf(request != null) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val stopTrailer = {
        requested = false
        tapNeeded = false
        playerVisible = false
    }
    val localArt = facts.backdrop ?: title.posterUrl
    val landscape = facts.backdropOverride ?: tmdb?.backdrop ?: localArt
    val backdrop = guide?.portrait ?: landscape
    var art by remember(backdrop) { mutableStateOf(backdrop) }
    val progress = library.progress(title)
    var rating by remember(title, library.trackingRevision) { mutableIntStateOf(library.rating(title.id)) }
    var episodes by rememberSaveable(title.id) { mutableStateOf(request != null && request.key == null) }
    val scroll = rememberScrollState()
    val dockScroll = remember { DockScroll() }
    val dockArt = rememberDockBackdrop(frosted = true)
    var streamKey by rememberSaveable(title.id) { mutableStateOf(request?.key) }
    val play: (EpisodeId?) -> Unit = { episode ->
        direct = false
        previewDismissed = true
        stopTrailer()
        streamKey = episode?.key ?: "movie"
    }
    val initial = if (title.series) firstEpisode(facts.seasons, guide?.specials?.count ?: 0) else null
    val record: (Progress) -> Unit = {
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
            val heroHeight = if (canPlay) maxOf(width * .86f, videoTop + videoHeight) else width * .86f
            val density = LocalDensity.current
            val heroPx = with(density) { heroHeight.toPx() }
            val headerPx = with(density) { videoTop.toPx() }
            val limit = with(density) { videoHeight.toPx() * .42f }
            val visible by remember(limit, scroll) { derivedStateOf { scroll.value < limit } }
            var logoHeight by remember { mutableIntStateOf(0) }
            LaunchedEffect(trailers, canPlay) {
                if (canPlay && trailers.isNotEmpty() && library.autoTrailers && !library.reduceMotion) {
                    delay(900)
                    if (!previewDismissed && visible) requested = true
                }
            }
            LaunchedEffect(visible, canPlay) { if (!visible || !canPlay) stopTrailer() }
            Box(Modifier.fillMaxSize().dockSource(dockArt)) {
                val ambient = rememberDockBackdrop()
                Box(Modifier.fillMaxSize().dockSource(ambient)) { AmbientArt(art, poster = true) }
                CompositionLocalProvider(LocalGlassSource provides ambient, LocalPosterGlass provides true) {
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
                    }.pullReturn(library.reduceMotion).verticalScroll(scroll), contentAlignment = Alignment.TopCenter) {
                        Box(Modifier.fillMaxWidth().height(heroHeight)) {
                            HeroArt(title, art, art == guide?.portrait) {
                                art = if (art != landscape) landscape else title.posterUrl
                            }
                        }
                        if (requested && visible && canPlay && trailer != null) {
                            key(trailer) {
                                Box(Modifier.fillMaxWidth().padding(top = videoTop).height(videoHeight)) {
                                    HybridTrailer(trailer, onPlaying = { playerVisible = it }, onPrompt = { tapNeeded = it }, onFailure = {
                                        tapNeeded = false
                                        playerVisible = false
                                        if (!previewDismissed && attempt < minOf(2, trailers.lastIndex)) attempt++ else {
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
                        Column(Modifier.width(width).navigationBarsPadding().padding(bottom = 166.dp),
                            horizontalAlignment = Alignment.CenterHorizontally) {
                            Spacer(Modifier.height(heroHeight))
                            Box(Modifier.onSizeChanged { logoHeight = it.height }.graphicsLayer {
                                val distance = heroPx + logoHeight / 2f - scroll.value - headerPx
                                alpha = (distance / 32.dp.toPx()).coerceIn(0f, 1f)
                            }) {
                                TitleLogo(title, width, guide?.logo)
                            }
                            Metadata(title, progress, library.showScores, tmdb?.tmdbScore)
                            Spacer(Modifier.height(16.dp))
                            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                                verticalAlignment = Alignment.CenterVertically) {
                                Row(Modifier.glass(pill).clickable(role = Role.Button) {
                                    play(initial)
                                }.heightIn(min = 48.dp).padding(horizontal = 13.dp),
                                    verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Rounded.PlayArrow, null, Modifier.size(21.dp))
                                    Text(initial?.let { "Play S${it.season} E${it.number}" } ?: "Play",
                                        fontSize = 15.sp, fontWeight = FontWeight.SemiBold, fontFamily = outfit)
                                }
                                TrackingActions(title, library, progress, rating,
                                    toggle = { record(progress.markAll(facts, !progress.watched, today())) },
                                    rate = rate)
                            }
                            if (requested) {
                                TextButton({ previewDismissed = true; stopTrailer() }) {
                                    Text(if (playerVisible || tapNeeded) "Show poster" else "Cancel loading", color = Color.White)
                                }
                            }
                            if (unavailable && !requested) Text("Preview unavailable", color = muted, fontSize = 13.sp)
                            Column(Modifier.fillMaxWidth().padding(horizontal = 17.dp)) {
                                Spacer(Modifier.height(20.dp))
                                live.errors.values.distinct().forEach { reason ->
                                    GlassButton({ live.retry++ }, Modifier.padding(bottom = 10.dp)) {
                                        Text("$reason  Retry", fontSize = 13.sp)
                                    }
                                }
                                if (title.series) {
                                    EpisodeTabs(episodes) { episodes = it }
                                    Spacer(Modifier.height(19.dp))
                                }
                                if (episodes) {
                                    EpisodeList(title, progress, tvdb, guide, library, play) { key ->
                                        record(progress.toggleEpisode(facts, key, today()))
                                    }
                                } else {
                                    val synopsis = tmdb?.overview?.takeIf { it.isNotBlank() } ?: tvdb?.overview ?: title.overview
                                    if (synopsis.isNotBlank()) Synopsis(synopsis)
                                    val scores = buildMap<String, String> {
                                        if (library.showScores) {
                                            (tmdb?.tmdbScore ?: facts.score)?.let { put("TMDB", "$it/5") }
                                            for ((source, value) in ratings) if (!containsKey(source)) put(source, value)
                                        }
                                    }
                                    FactPanel(title, tmdb?.originalTitle, guide, scores, library, regional, studio)
                                    live.data[Provider.MDBLIST]?.awards?.let { Awards(it, facts.imdb) }
                                    if (guide != null) {
                                        ReviewRail(guide.reviews)
                                        PeopleRail(guide, person)
                                        TrailerRail(guide) { video ->
                                            previewDismissed = true
                                            stopTrailer()
                                            context.startActivity(TrailerActivity.intentFor(context, video,
                                                guide.videoNames[video] ?: title.name))
                                        }
                                        RelatedRail(guide.related, library, open)
                                        guide.collection?.let { FranchiseArt(it, title, library, franchise) }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            CompositionLocalProvider(LocalGlassSource provides dockArt, LocalPosterGlass provides true) {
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
            }
            IntervalDock(dockScroll, library, navigate, backdrop = dockArt,
                pageIcon = if (title.series) Icons.Rounded.LiveTv else Icons.Rounded.Theaters,
                pageLabel = if (title.series) "TV show" else "Movie",
                pageAction = { scope.launch { scroll.animateScrollTo(0) } })
            streamKey?.let { selected ->
                val episode = if (selected == "movie") initial else
                    EpisodeId(selected.substringAfter("S").substringBefore("E").toInt(), selected.substringAfter("E").toInt())
                StreamResults(title, guide, episode, tvdb?.seriesId, library, onEpisode = play,
                    request = request.takeIf { direct }, close = { direct = false; streamKey = null })
            }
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
private fun Metadata(title: Title, progress: Progress, showScores: Boolean, tmdbScore: String?) {
    val facts = title.facts
    val date = if (!title.series && facts.runtime != null) "${facts.date} · ${facts.runtime}" else facts.date
    Text(date, fontSize = 14.sp, lineHeight = 19.sp, color = secondary)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(title.genre.substringBefore(", "), fontSize = 14.sp, lineHeight = 19.sp, color = secondary)
        if (showScores) (tmdbScore ?: facts.score)?.let {
            Spacer(Modifier.width(7.dp))
            Icon(Icons.Rounded.Star, "Audience score", Modifier.size(15.dp), tint = Color(0xff57bec8))
            Text(it, fontSize = 14.sp, color = secondary)
        }
    }
    if (progress.watched && !title.series) {
        Text(progress.date?.let { "Watched · $it" } ?: "Watched", fontSize = 14.sp, color = secondary)
    }
    if (facts.tagline.isNotBlank()) Text(facts.tagline, fontStyle = FontStyle.Italic, fontSize = 14.sp,
        lineHeight = 20.sp, color = secondary, textAlign = TextAlign.Center,
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 3.dp))
}

@Composable
private fun TrackingActions(title: Title, library: Library, progress: Progress, rating: Int,
    toggle: () -> Unit, rate: (Int) -> Unit) {
    var manage by rememberSaveable(title.id) { mutableStateOf(false) }
    val saved = library.isInLibrary(title.id)
    var picker by remember(title.id) { mutableStateOf(false) }
    val label = library.shelf(title)?.titleLabel(title.series) ?: "Add to Library"
    Box {
        Row(Modifier.glass(pill).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f, fill = false).clickable(role = Role.Button) {
                picker = true
            }.padding(start = 12.dp, end = 2.dp, top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(if (saved) Icons.Rounded.Check else Icons.Rounded.Add, null, Modifier.size(19.dp))
                Text(label, fontSize = 16.sp, fontWeight = FontWeight.Medium)
            }
            IconButton({ manage = true }, Modifier.size(40.dp)) {
                Icon(Icons.Rounded.KeyboardArrowDown, "Tracking options", Modifier.size(19.dp))
            }
        }
        LibraryStatusMenu(title, library, picker, { picker = false }, onPoster = true)
        ActionMenu(manage, { manage = false }) {
            ActionItem(if (saved) Icons.Rounded.BookmarkRemove else Icons.Rounded.BookmarkAdd,
                if (saved) "Remove from library" else "Add to library") {
                if (saved) library.removeFromLibrary(title) else picker = true
                manage = false
            }
            ActionItem(if (progress.watched) Icons.Rounded.VisibilityOff else Icons.Rounded.CheckCircleOutline,
                when {
                    progress.watched -> "Mark unwatched"
                    title.series -> "Mark up to date"
                    else -> "Mark watched"
                }) { toggle(); manage = false }
            ActionItem(Icons.Rounded.ThumbUp, "Like", selected = title.id in library.liked) {
                library.respond(title, true)
            }
            ActionItem(Icons.Rounded.ThumbDown, "Dislike", selected = title.id in library.disliked) {
                library.respond(title, false)
            }
            HorizontalDivider(Modifier.padding(horizontal = 24.dp, vertical = 6.dp), color = Color.White.copy(.10f))
            Text("Your rating", Modifier.padding(start = 28.dp, top = 4.dp), color = secondary, fontSize = 14.sp)
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                for (star in 1..5) {
                    IconButton({ rate(star) }, Modifier.weight(1f)) {
                        Icon(if (star <= rating) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                            "Rate $star out of 5", tint = sun)
                    }
                }
            }
            if (rating > 0) ActionItem(Icons.Rounded.Clear, "Clear rating") { rate(0) }
        }
    }
}

@Composable
internal fun Synopsis(overview: String) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    var overflow by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().glass(androidx.compose.foundation.shape.RoundedCornerShape(14.dp))
        .animateContentSize().padding(horizontal = 15.dp, vertical = 14.dp)) {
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
