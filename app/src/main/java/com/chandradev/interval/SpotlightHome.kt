package com.chandradev.interval

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import kotlinx.coroutines.*
import java.time.LocalDate

internal enum class HomeShelf(val label: String, val shows: Boolean) {
    Films("Trending Movies", false), Series("Trending Shows", true),
    Cinema("Out in Theaters", false), Air("On The Air", true),
    Soon("Upcoming Movies", false), Premieres("Upcoming Shows", true);

    fun path(today: LocalDate, market: String): String = when (this) {
        Films -> "trending/movie/day?language=en-US"
        Series -> "trending/tv/day?language=en-US"
        Cinema -> "movie/now_playing?region=$market"
        Air -> "tv/on_the_air?timezone=${encoded(java.time.ZoneId.systemDefault().id)}"
        Soon -> "movie/upcoming?region=$market"
        Premieres -> "discover/tv?first_air_date.gte=${today.plusDays(1)}&first_air_date.lte=${today.plusDays(180)}&sort_by=popularity.desc&include_adult=false"
    }
}

internal enum class Directory(val label: String, val icon: ImageVector) {
    Year("Year", Icons.Rounded.CalendarMonth), Genre("Genre", Icons.Rounded.Category),
    Platform("Platform", Icons.Rounded.LiveTv), Collection("Collection", Icons.Rounded.Folder),
    Network("TV Network", Icons.Rounded.SettingsInputAntenna), Studio("Studio", Icons.Rounded.Apartment)
}

@Composable
internal fun SpotlightHome(library: Library, lift: PosterLift, onOpen: OpenTitle,
    navigate: (Section) -> Unit, browse: (String) -> Unit) {
    if (!LocalConnections.current.enabled(Provider.TMDB)) {
        Box(Modifier.fillMaxSize().background(pageColor), contentAlignment = Alignment.Center) {
            GlassButton({ navigate(Section.Settings) }) { Text("Connect TMDB to explore") }
        }
        return
    }
    val list = rememberLazyListState()
    val dock = LocalDockScroll.current
    DisposableEffect(list, dock) {
        dock.homeList = list
        onDispose { if (dock.homeList === list) dock.homeList = null }
    }
    val enabled = library.content.visible
    val kinds = library.content.kinds
    val personal = Tile.Personal in enabled
    val rows = linkedMapOf<HomeShelf, Results>()
    val requested = enabled.mapNotNull { it.shelf } + if (personal || enabled.any { it.directory != null })
        kinds.map { if (it) HomeShelf.Series else HomeShelf.Films } else emptyList()
    for (shelf in requested.distinct()) {
        val data = key(shelf.name) {
            rememberResults(Discover(tv = shelf.shows, shelf = shelf, market = library.releaseRegion))
        }
        if (data != null) rows[shelf] = data
    }
    val artwork = rows.values.flatMap { it.titles.take(6) }.filter { it.poster.isNotEmpty() }.distinctBy { it.id }
    val picks = if (personal) kinds.map { tv ->
        val taste = key(tv) { rememberTaste(library, tv) }
        val candidates = rows[if (tv) HomeShelf.Series else HomeShelf.Films]?.titles.orEmpty()
        rankedPicks(candidates, taste, library.watched + library.disliked)
    } else emptyList()
    val features = remember(picks) { spotlightTitles(picks.getOrNull(0).orEmpty(), picks.getOrNull(1).orEmpty()) }
    LazyColumn(Modifier.fillMaxSize().background(pageColor), state = list,
        contentPadding = PaddingValues(bottom = 186.dp)) {
        if (enabled.firstOrNull() != Tile.Personal) item("inset") { Spacer(Modifier.statusBarsPadding().height(16.dp)) }
        if (enabled.isEmpty()) item {
            GlassButton({ navigate(Section.Settings) }, Modifier.padding(16.dp)) { Text("Choose sections in Content") }
        }
        for (tile in enabled) item(tile.name) {
            val shelf = tile.shelf
            val kind = tile.directory
            when {
                tile == Tile.Personal -> {
                    if (features.isNotEmpty()) CompositionLocalProvider(LocalContentColor provides Color.White) {
                Spotlight(features, library.reduceMotion, onOpen)
            }
                    else Box(Modifier.fillMaxWidth().statusBarsPadding().height(160.dp), contentAlignment = Alignment.Center) {
                        when {
                            rows.values.any { it.loading } -> CircularProgressIndicator(color = sun)
                            rows.values.any { it.message != null } -> GlassButton({ rows.values.forEach { it.retry() } }) { Text("Reload Home") }
                            else -> Text("No new picks today", color = pageMuted)
                        }
                    }
                }
                shelf != null -> rows[shelf]?.let { data ->
                    Row(Modifier.padding(start = 16.dp).clickable { browse(shelf.name) }.heightIn(min = 44.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(shelf.label, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                        Icon(Icons.Rounded.ChevronRight, "View all", Modifier.size(20.dp), tint = Color.Gray)
                    }
                    BoxWithConstraints(Modifier.fillMaxWidth()) {
                        val titles = data.titles.filterNot { library.hideWatched && it.id in library.watched }
                        val fraction = when (library.posterSize) {
                            PosterSize.Small -> .26f
                            PosterSize.Medium -> .31f
                            PosterSize.Large -> .345f
                        }
                        val width = minOf(maxWidth, 530.dp) * fraction
                        if (titles.isEmpty()) {
                            Box(Modifier.fillMaxWidth().height(width * 1.5f), contentAlignment = Alignment.Center) {
                                when {
                                    data.loading -> CircularProgressIndicator(Modifier.size(24.dp), color = sun)
                                    data.message != null -> GlassButton(data::retry) { Text("Retry · ${shelf.label}") }
                                    else -> Text(if (data.titles.isEmpty()) "No titles listed" else "All titles watched", color = pageMuted)
                                }
                            }
                        } else LazyRow(contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            itemsIndexed(titles, key = { _, t -> t.id }) { i, title ->
                                val bounds = remember(title.id) { mutableStateOf(Rect.Zero) }
                                val drag = if (library.reduceMotion) Modifier else Modifier.liftable("${shelf.name}-${title.id}", lift)
                                Box(Modifier.width(width).aspectRatio(2f / 3f).posterBounds(bounds).then(drag)
                                    .clip(RoundedCornerShape(library.posterRadius.coerceIn(0, 10).dp))
                                    .semantics { contentDescription = title.name }
                                    .clickable { if (lift.card == null) onOpen(title, bounds.value) }) {
                                    Poster(title, Modifier.fillMaxSize(), RoundedCornerShape(library.posterRadius.coerceIn(0, 10).dp))
                                    if (title.poster.isBlank()) Text(title.name, Modifier.align(Alignment.BottomStart).padding(8.dp), fontSize = 13.sp)
                                    if (shelf == HomeShelf.Films || shelf == HomeShelf.Series) {
                                        Box(Modifier.matchParentSize().background(Brush.verticalGradient(0f to Color.Black.copy(.48f), .25f to Color.Transparent)))
                                        Text("${i+1}", Modifier.padding(start = 8.dp, top = 3.dp), fontWeight = FontWeight.Bold,
                                            color = Color(0xffffcd7b), fontSize = 21.sp)
                                    }
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(23.dp))
                }
                kind != null -> {
                    val images = List(4) { artwork.getOrNull((kind.ordinal * 4 + it) % artwork.size.coerceAtLeast(1))?.posterUrl }.filterNotNull()
                    BrowseCard(kind, images, library, library.reduceMotion) { browse(kind.name) }
                }
                tile == Tile.Guide -> GuideCard { navigate(Section.Guide) }
            }
        }
    }
}

internal fun spotlightTitles(films: List<Title>, shows: List<Title>): List<Title> =
    (0..3).flatMap { listOfNotNull(films.getOrNull(it), shows.getOrNull(it)) }
        .filter { it.poster.isNotBlank() }.distinctBy { it.id }.take(7)

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Spotlight(titles: List<Title>, reduced: Boolean, onOpen: OpenTitle) {
    val list = rememberLazyListState()
    val dock = LocalDockScroll.current
    val dragging by list.interactionSource.collectIsDraggedAsState()
    val activeIndex by remember(list) {
        derivedStateOf {
            val first = list.firstVisibleItemIndex
            val size = list.layoutInfo.visibleItemsInfo.firstOrNull()?.size ?: 0
            if (size > 0 && list.firstVisibleItemScrollOffset > size / 2) first + 1 else first
        }
    }
    SideEffect { dock.feature = titles.getOrNull(activeIndex) ?: titles.firstOrNull() }
    LaunchedEffect(titles, reduced, dragging) {
        if (reduced || dragging || titles.size < 2) return@LaunchedEffect
        while (isActive) {
            delay(7000)
            if (!list.isScrollInProgress) list.animateScrollToItem((activeIndex + 1) % titles.size)
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
        val cardWidth = minOf(maxWidth * .90f, 432.dp)
        LazyRow(Modifier.fillMaxWidth().height(cardWidth * 1.54f), state = list,
            flingBehavior = rememberSnapFlingBehavior(list),
            contentPadding = PaddingValues(horizontal = (maxWidth - cardWidth) / 2),
            horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            items(titles, key = { it.id }) { title ->
                val bounds = remember(title.id) { mutableStateOf(Rect.Zero) }
                FeatureArtwork(title, Modifier.width(cardWidth).fillMaxHeight().posterBounds(bounds)
                    .clickable { onOpen(title, bounds.value) })
            }
        }
        Row(Modifier.padding(bottom = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            repeat(titles.size) { i ->
                val active = i == activeIndex
                val size by animateDpAsState(if (active) 23.dp else 6.dp, tween(if (reduced) 0 else 220), label = "Feature dot")
                Box(Modifier.size(size, 6.dp).background(if (active) Color.White else Color.DarkGray, pill))
            }
        }
    }
}

@Composable
internal fun FeatureArtwork(title: Title, modifier: Modifier, search: Boolean = false) {
    val connections = LocalConnections.current
    var cover by remember(title.id) { mutableStateOf<String?>(null) }
    var logo by remember(title.id) { mutableStateOf<String?>(null) }
    LaunchedEffect(title.id, connections.revision) {
        if (title.tmdbId == null || !connections.enabled(Provider.TMDB)) return@LaunchedEffect
        val type = if (title.series) "tv" else "movie"
        try {
            val images = connections.query("$type/${title.tmdbId}/images?include_image_language=en,null")
            cover = images.rows("posters").firstOrNull { it.isNull("iso_639_1") }?.image("file_path", "w780")
            logo = images.rows("logos").firstOrNull { it.text("iso_639_1") == "en" &&
                it.text("file_path")?.endsWith(".png") == true }?.image("file_path", "w500")
        } catch (e: CancellationException) { throw e } catch (_: Exception) { /* use title art */ }
    }
    BoxWithConstraints(modifier) {
        val artWidth = maxWidth.coerceAtMost(480.dp)
        AsyncImage(cover ?: title.posterUrl, title.name, Modifier.matchParentSize(),
            contentScale = ContentScale.Crop, alignment = Alignment.TopCenter,
            onError = { cover = null })
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(
            0f to Color.Black.copy(.35f), .24f to Color.Transparent, .47f to Color.Transparent,
            .76f to Color.Black.copy(if (search) .52f else .84f), 1f to Color.Black)))
        Column(Modifier.align(Alignment.BottomCenter).padding(bottom = if (search) 32.dp else 58.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            TitleLogo(title, artWidth, logo)
            if (title.overview.isNotBlank()) Text(title.overview, Modifier.padding(top = 9.dp, start = 15.dp, end = 15.dp),
                fontSize = if (search) 17.sp else 15.sp, lineHeight = if (search) 21.sp else 18.sp,
                textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun BrowseCard(kind: Directory, posters: List<String>, library: Library, reduced: Boolean, action: () -> Unit) {
    val input = remember { MutableInteractionSource() }
    val pressed by input.collectIsPressedAsState()
    val spread by animateFloatAsState(if (pressed && !reduced) 1.3f else 1f, label = "Fan")
    val branding = kind in listOf(Directory.Network, Directory.Studio, Directory.Platform)
    val pins = remember(kind, library.pinnedBrands) {
        if (kind == Directory.Network) library.pinnedBrands.mapNotNull {
            if (it.startsWith("Network/")) it.substringAfter('/').toIntOrNull() else null
        } else emptyList()
    }
    val movieCollection = kind == Directory.Collection && false in library.content.kinds
    val logos = if (branding || movieCollection) previewImages(kind, library.market, pins, library.content.kinds.firstOrNull() == true) else emptyList()
    val images = if (logos.size >= 3) logos.take(4) else posters
    Row(Modifier.padding(horizontal = 16.dp, vertical = 5.dp).fillMaxWidth().height(96.dp)
        .clip(RoundedCornerShape(17.dp)).background(cardColor)
        .clickable(interactionSource = input, indication = null, role = Role.Button, onClick = action)
        .padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(48.dp).background(sun.copy(.12f), RoundedCornerShape(13.dp)),
            contentAlignment = Alignment.Center) {
            Icon(kind.icon, null, Modifier.size(24.dp), tint = accentText)
        }
        Text("Browse by\n${kind.label}", Modifier.weight(1f).padding(start = 12.dp),
            fontWeight = FontWeight.SemiBold, fontSize = 17.sp, lineHeight = 21.sp, maxLines = 3)
        Box(Modifier.width(114.dp), contentAlignment = Alignment.Center) {
            images.forEachIndexed { i, image ->
                val index = i - (images.size - 1) / 2f
                val logo = branding && logos.size >= 3
                Box(Modifier.offset(x = (index * 21 * spread).dp).graphicsLayer {
                    rotationZ = index * 10f * spread
                    translationY = kotlin.math.abs(index) * 2.dp.toPx()
                    shadowElevation = 5.dp.toPx()
                    shape = RoundedCornerShape(7.dp)
                    clip = true
                }.size(50.dp, 74.dp).background(if (logo && kind != Directory.Platform) Color.White else Color.Black)) {
                    AsyncImage(image, null, Modifier.fillMaxSize().padding(if (logo) 4.dp else 0.dp),
                        contentScale = if (logo) ContentScale.Fit else ContentScale.Crop)
                }
            }
        }
    }
}

@Composable
private fun GuideCard(action: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp)
        .clip(RoundedCornerShape(17.dp)).background(cardColor).clickable(onClick = action)
        .padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("TV Guide", fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            Text("Episodes and premieres", color = pageMuted, fontSize = 13.sp)
        }
        val logos = previewImages(Directory.Network)
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            repeat(3) { line ->
                Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    Box(Modifier.size(30.dp, 18.dp).clip(RoundedCornerShape(3.dp)).background(Color.White),
                        contentAlignment = Alignment.Center) {
                        val image = logos.getOrNull(line)
                        if (image != null) AsyncImage(image, null, Modifier.fillMaxSize().padding(2.dp))
                        else Icon(Icons.Rounded.Tv, null, Modifier.size(14.dp), tint = ink)
                    }
                    for (i in 0..2) Box(Modifier.size(if (i == 1) 34.dp else 22.dp, 18.dp)
                        .background(if (i == listOf(1,0,1)[line]) sun else sun.copy(.15f), RoundedCornerShape(4.dp)))
                }
            }
        }
    }
}
