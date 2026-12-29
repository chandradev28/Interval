package com.chandradev.interval

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage

private const val movieRail = "Movie Franchises"
private const val showRail = "TV Show Collections"
private val filmSets = featuredFranchises.map { CollectionSource(movieId = it) }
private val tvSets = ShowCollection.entries.map { CollectionSource(shows = it) }

@Composable
internal fun CollectionBrowser(library: Library, lift: PosterLift, onOpen: OpenTitle, back: () -> Unit, active: Boolean) {
    var expanded by rememberSaveable { mutableStateOf<Boolean?>(null) }
    var selection by rememberSaveable { mutableStateOf<String?>(null) }
    val selected = selection?.let { CollectionSource.restore(it) }
    val state = rememberSaveableStateHolder()
    val focus = LocalFocusManager.current
    val choose: (CollectionSource) -> Unit = {
        focus.clearFocus()
        selection = it.key
    }
    val close: () -> Unit = {
        when {
            selected != null -> selection = null
            expanded != null -> {
                state.removeState("index")
                expanded = null
            }
            else -> back()
        }
    }
    BackHandler(enabled = active && (selected != null || expanded != null), onBack = close)
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (!LocalConnections.current.enabled(Provider.TMDB)) {
            Column(Modifier.fillMaxWidth().statusBarsPadding()) {
                CollectionHeader("Browse Collections", close)
                Text("Connect TMDB in Settings to browse collections.", Modifier.padding(16.dp), color = profileGrey)
            }
        } else if (selected != null) {
            key(selected.key) { CollectionDetail(selected, library, lift, onOpen, close) }
        } else if (expanded != null) {
            state.SaveableStateProvider("index") {
                CollectionIndex(expanded == true, library, close, choose)
            }
        } else state.SaveableStateProvider("rails") {
            CollectionRails(library, close, { expanded = it }, choose)
        }
    }
}

@Composable
private fun CollectionHeader(title: String, back: () -> Unit) {
    Box(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 5.dp).heightIn(min = 44.dp),
        contentAlignment = Alignment.Center) {
        Box(Modifier.align(Alignment.CenterStart)) { CollectionBack(back) }
        Text(title, Modifier.padding(horizontal = 44.dp), fontSize = 18.sp, fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center, color = Color.White)
    }
}

@Composable
private fun CollectionRails(library: Library, back: () -> Unit,
    expand: (Boolean) -> Unit, choose: (CollectionSource) -> Unit) {
    var picked by rememberSaveable { mutableIntStateOf(0) }
    val tab = picked.takeIf { it in library.content.tabs } ?: 0
    val list = rememberLazyListState()
    val filmList = rememberLazyListState()
    val showList = rememberLazyListState()
    BindCollectionScroll(list)
    LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), state = list, contentPadding = PaddingValues(bottom = 188.dp)) {
        item("header") {
            CollectionHeader("Browse Collections", back)
            LazyRow(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(library.content.tabs) { i ->
                    val tint = listOf(sun, movieColor, showColor)[i]
                    val active = tab == i
                    val background by animateColorAsState(if (active) tint.copy(.56f) else Color(0xff212123),
                        tween(if (library.reduceMotion) 0 else 190), label = "Collection filter")
                    Row(Modifier.actionSurface(pill, background).border(1.dp, Color.White.copy(.14f), pill)
                        .semantics { selected = active }.clickable(role = Role.Tab) { picked = i }
                        .heightIn(min = 28.dp).padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                        Icon(listOf(Icons.Rounded.GridView, Icons.Rounded.Theaters, Icons.Rounded.LiveTv)[i],
                            null, Modifier.size(16.dp))
                        Text(listOf("All", "Movies", "Shows")[i], fontSize = 13.sp,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal)
                    }
                }
            }
        }
        for (tv in library.content.kinds) {
            if (tab != 0 && tv != (tab == 2)) continue
            item(if (tv) "shows" else "movies") {
                val tint = if (tv) showColor else movieColor
                Row(Modifier.padding(start = 16.dp, top = 21.dp, bottom = 3.dp)
                    .clip(pill).clickable(role = Role.Button) { expand(tv) }.heightIn(min = 44.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (tv) Icons.Rounded.LiveTv else Icons.Rounded.Theaters, null, Modifier.size(23.dp), tint = tint)
                    Text(if (tv) showRail else movieRail, Modifier.padding(start = 9.dp),
                        fontSize = 20.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold)
                    Icon(Icons.Rounded.ChevronRight, "View all", Modifier.size(22.dp), tint = profileGrey)
                }
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val width = (maxWidth - 32.dp).coerceIn(1.dp, 356.dp)
                    LazyRow(state = if (tv) showList else filmList, contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(if (tv) tvSets else filmSets, key = { it.key }) { source ->
                            CollectionCard(source, width, library, choose)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CollectionIndex(tv: Boolean, library: Library, back: () -> Unit, choose: (CollectionSource) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val term = query.trim()
    val list = key(term) { rememberLazyListState() }
    BindCollectionScroll(list)
    val results = if (!tv && term.isNotEmpty()) searchPages<SearchCollection>("collection", term,
        { it.searchCollection() }, { it.collection.id }) else null
    val entries = when {
        tv -> tvSets.filter { it.shows?.title?.contains(term, true) == true }
        results != null -> results.items.map { CollectionSource(movieId = it.collection.id) }
        else -> filmSets
    }
    Column(Modifier.fillMaxSize().statusBarsPadding().imePadding()) {
        CollectionHeader(if (tv) showRail else movieRail, back)
        GlassSearchField(query, "Search collections", Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) { query = it }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val width = (maxWidth - 32.dp).coerceIn(1.dp, 420.dp)
            LazyColumn(Modifier.fillMaxSize(), state = list, horizontalAlignment = Alignment.CenterHorizontally,
                contentPadding = PaddingValues(top = 6.dp, bottom = 186.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                items(entries, key = { it.key }) { source ->
                    CollectionCard(source, width, library, choose)
                }
                item {
                    when {
                        results?.loading == true -> CircularProgressIndicator(Modifier.size(24.dp), color = movieColor)
                        results != null && results.error != null -> TextButton({ results.attempt++ }) {
                            Text("Couldn’t load collections · Retry", color = sun)
                        }
                        results != null && results.more -> LaunchedEffect(results, results.page) {
                            if (!results.loading) {
                                results.loading = true
                                results.page++
                            }
                        }
                        entries.isEmpty() -> Text("No matching collections", color = profileGrey)
                    }
                }
            }
        }
    }
}

@Composable
private fun CollectionCard(source: CollectionSource, width: Dp, library: Library, choose: (CollectionSource) -> Unit) {
    val reduced = library.reduceMotion
    val state = rememberCollection(source)
    val tv = source.shows != null
    val tint = if (tv) showColor else movieColor
    val info = state.info
    val input = remember { MutableInteractionSource() }
    val pressed by input.collectIsPressedAsState()
    val press by animateFloatAsState(if (pressed && !reduced) 1f else 0f, tween(160), label = "Poster spread")
    val shape = RoundedCornerShape(12.dp)
    val height = maxOf(144.dp, width * .457f)
    val reveal by animateFloatAsState(if (info == null && !reduced) 0f else 1f,
        tween(if (reduced) 0 else 280), label = "Collection artwork")
    Box(Modifier.size(width, height).graphicsLayer {
        scaleX = 1f - press * .025f
        scaleY = scaleX
    }.actionSurface(shape, Color(0xff202020))
        .background(Brush.linearGradient(listOf(tint.copy(.15f), Color.Transparent, Color.Transparent)))
        .border(1.dp, Color.White.copy(.12f), shape)
        .clickable(interactionSource = input, indication = null, role = Role.Button, enabled = info != null) { choose(source) }) {
        if (info == null) {
            Box(Modifier.align(Alignment.Center)) { CollectionStatus(state, tint) }
        } else {
            Column(Modifier.fillMaxHeight().fillMaxWidth(.426f).padding(start = 12.dp, top = 12.dp, bottom = 21.dp)) {
                Box(Modifier.size(26.dp).background(tint.copy(.13f), RoundedCornerShape(6.dp)),
                    contentAlignment = Alignment.Center) {
                    Icon(if (tv) Icons.Rounded.LiveTv else Icons.Rounded.Theaters, null, Modifier.size(19.dp), tint = tint)
                }
                Text(info.name, Modifier.padding(top = 7.dp).weight(1f), color = Color.White,
                    fontSize = 17.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold,
                    maxLines = 3, overflow = TextOverflow.Ellipsis)
                if (library.misc.collectionProgress) CollectionProgress(info.titles, library, tint)
                else Text(collectionCount(info.titles.size, tv), color = profileGrey, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            }
            val posters = info.covers.ifEmpty { listOfNotNull(info.poster) }
            val style = library.posters
            val posterWidth = minOf(height * .577f, library.posterWidth)
            val coverShape = style.shape
            posters.forEachIndexed { index, url ->
                val left = when (posters.size) {
                    1 -> .61f
                    2 -> .505f + .207f * index
                    else -> .435f + .179f * index
                }
                val top = if (style.landscape) .32f + index * .10f else when (index) { 0 -> .133f; 1 -> .267f; else -> .20f }
                Box(Modifier.offset(x = width * left, y = height * top).width(posterWidth).aspectRatio(style.ratio)
                    .graphicsLayer {
                        alpha = reveal
                        translationY = (1f - reveal) * 12.dp.toPx() - (index + 1) * 3.dp.toPx() * press
                        translationX = (index - 1) * 5.dp.toPx() * press - index * (1f - reveal) * 10.dp.toPx()
                        shadowElevation = 8.dp.toPx()
                        this.shape = coverShape
                        clip = true
                    }.background(charcoal)) {
                    val fallback = info.poster ?: info.backdrop
                    val work = info.titles.firstOrNull { it.posterUrl == url }
                    if (work != null) {
                        Poster(work, Modifier.matchParentSize(), fallback = fallback)
                    } else {
                        var failed by remember(url) { mutableStateOf(false) }
                        Box(Modifier.matchParentSize().coverBorder(coverShape)
                            .cardDepth(CardKind.Posters, coverShape), contentAlignment = Alignment.Center) {
                            Icon(if (tv) Icons.Rounded.LiveTv else Icons.Rounded.Theaters, null, tint = tint)
                            AsyncImage(if (failed) fallback else url, null, Modifier.matchParentSize(),
                                contentScale = ContentScale.Crop, onError = { failed = true })
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun CollectionProgress(titles: List<Title>, library: Library, tint: Color) {
    if (titles.isEmpty()) return
    val finished = titles.count { it.id in library.watched }
    Text("$finished / ${titles.size} watched", color = Color.White.copy(.82f), fontSize = 12.sp,
        lineHeight = 16.sp, fontWeight = FontWeight.Medium)
    Box(Modifier.padding(top = 4.dp).fillMaxWidth().height(4.dp).clip(pill).background(Color.White.copy(.17f))) {
        if (finished > 0) Box(Modifier.fillMaxHeight().fillMaxWidth(finished.toFloat() / titles.size).background(tint))
    }
}
