package com.chandradev.interval

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import kotlinx.coroutines.flow.first

private val panel: Color @Composable get() = cardColor
private val grey = Color(0xff97979d)
private val corner = RoundedCornerShape(12.dp)

@Composable
private fun Modifier.searchSurface() = actionSurface(pill, Color(0xff212123))
    .border(1.dp, Color.White.copy(.10f), pill)

@Composable
internal fun SearchPage(library: Library, background: DockBackdrop?, back: () -> Unit, onOpen: OpenTitle,
    active: Boolean, detail: (DetailPage, Rect) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var editing by rememberSaveable { mutableStateOf(true) }
    val dock = LocalDockScroll.current
    val focus = LocalFocusManager.current
    val term = query.trim()
    val suggestions = matchingSearches(library.recentSearches, term)
    val duration = if (library.reduceMotion) 0 else 265
    var closing by remember { mutableStateOf(false) }
    val leave: () -> Unit = { focus.clearFocus(); closing = true }
    val results = remember { MutableTransitionState(false) }
    results.targetState = term.isNotEmpty() && !closing
    val entry = remember { MutableTransitionState(false) }
    entry.targetState = editing && !closing
    LaunchedEffect(closing) {
        if (closing) {
            snapshotFlow { entry.isIdle && !entry.currentState && results.isIdle && !results.currentState }.first { it }
            back()
        }
    }
    val finish: () -> Unit = {
        focus.clearFocus()
        if (term.isEmpty()) leave() else {
            library.updateSearch(term)
            editing = false
        }
    }
    DisposableEffect(dock) {
        dock.editSearch = { editing = true }
        onDispose { dock.editSearch = null }
    }
    SideEffect { dock.searchActive = editing && !closing }
    BackHandler(enabled = active) { if (!editing || term.isEmpty()) leave() else finish() }
    // Anchor the editor to the search shortcut, then let IME insets lift it with the keyboard.
    // Block touches to the page underneath without resizing its artwork for the IME.
    Box(Modifier.fillMaxSize().pointerInput(Unit) {
        awaitPointerEventScope { while (true) awaitPointerEvent() }
    }) {
        val searchArt = if (term.isEmpty()) background else rememberDockBackdrop()
        AnimatedVisibility(visibleState = results, enter = fadeIn(tween(duration * 2 / 3)),
            exit = fadeOut(tween(duration / 2))) {
            var lastTerm by remember { mutableStateOf(term) }
            if (term.isNotEmpty()) SideEffect { lastTerm = term }
            Box(Modifier.fillMaxSize().background(pageColor).dockSource(searchArt).imePadding()) {
                SearchResults(term.ifEmpty { lastTerm }, library, editing, leave, finish, { title, bounds ->
                    finish()
                    onOpen(title, bounds)
                }, { page, origin ->
                    finish()
                    detail(page, origin)
                })
            }
        }
        AnimatedVisibility(visibleState = entry, modifier = Modifier.align(Alignment.BottomCenter)
            .widthIn(max = 480.dp),
            enter = fadeIn(tween(duration / 2)), exit = fadeOut(tween(duration * 2 / 3))) {
            val expand = transition.animateFloat(transitionSpec = {
                tween(if (targetState == EnterExitState.Visible) duration else duration * 2 / 3,
                    easing = FastOutSlowInEasing)
            }, label = "Expand search from shortcut") { if (it == EnterExitState.Visible) 1f else 0f }
            CompositionLocalProvider(LocalGlassSource provides searchArt) {
                BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
                    val dockSize = dockDiameter(maxWidth)
                    // IME animates its own insets. Keep the editor above either the dock or the IME.
                    val anchor = WindowInsets.navigationBars.add(WindowInsets(bottom = dockSize + 10.dp))
                    Column(Modifier.fillMaxWidth().windowInsetsPadding(anchor.union(WindowInsets.ime)
                        .only(WindowInsetsSides.Bottom)).padding(bottom = 10.dp)) {
                        AnimatedVisibility(suggestions.isNotEmpty(),
                            enter = fadeIn(tween(duration, duration / 2)) + slideInVertically(tween(duration)) { it / 3 },
                            exit = fadeOut(tween(duration / 2))) {
                            LazyRow(Modifier.padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(suggestions, key = { it }) { previous ->
                                    Row(Modifier.searchSurface(), verticalAlignment = Alignment.CenterVertically) {
                                        Row(Modifier.clickable {
                                            query = previous
                                            library.updateSearch(previous)
                                            focus.clearFocus()
                                            editing = false
                                        }.padding(start = 12.dp, top = 9.dp, bottom = 9.dp),
                                            verticalAlignment = Alignment.CenterVertically) {
                                            Icon(Icons.Rounded.History, null, Modifier.size(16.dp), tint = grey)
                                            Text(previous, Modifier.padding(start = 6.dp).widthIn(max = 150.dp), color = Color.White,
                                                maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 14.sp)
                                        }
                                        Icon(Icons.Rounded.Close, "Remove $previous", Modifier.clickable {
                                            library.updateSearch(previous, remove = true)
                                        }.padding(10.dp).size(16.dp), tint = muted)
                                    }
                                }
                            }
                        }
                        SearchEditor(query, library.misc.quickKeyboard, { query = it }, finish, {
                            focus.clearFocus()
                            if (term.isEmpty()) leave() else editing = false
                        }, reveal = expand, reduceMotion = library.reduceMotion)
                    }
                }
            }
        }
    }
}

@Composable
internal fun SearchEditor(query: String, autoFocus: Boolean, change: (String) -> Unit, submit: () -> Unit,
    close: () -> Unit, inLibrary: Boolean = false, reveal: State<Float>? = null, reduceMotion: Boolean = false) {
    val requester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val window = LocalWindowInfo.current
    LaunchedEffect(autoFocus) {
        if (!autoFocus) return@LaunchedEffect
        snapshotFlow { window.isWindowFocused }.first { it }
        withFrameNanos { }
        requester.requestFocus()
        withFrameNanos { }
        keyboard?.show()
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        BasicTextField(query, change, Modifier.weight(1f).focusRequester(requester).graphicsLayer {
            // Keep the editor and its cursor at their final size while the pill unfolds from the right.
            val progress = reveal?.value ?: 1f
            clip = progress < 1f
            if (clip) {
                shape = androidx.compose.foundation.shape.GenericShape { area, _ ->
                    val radius = area.height / 2f
                    val left = (area.width - area.height).coerceAtLeast(0f) * (1f - progress)
                    addRoundRect(androidx.compose.ui.geometry.RoundRect(
                        Rect(left, 0f, area.width, area.height), androidx.compose.ui.geometry.CornerRadius(radius)))
                }
            }
        }.searchSurface()
            .heightIn(min = if (inLibrary) 44.dp else 50.dp).padding(horizontal = if (inLibrary) 12.dp else 20.dp),
            singleLine = true, cursorBrush = SolidColor(sun),
            textStyle = TextStyle(color = Color.White, fontFamily = outfit, fontSize = 16.sp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { submit() }),
            decorationBox = { input ->
                Row(Modifier.graphicsLayer {
                    alpha = (((reveal?.value ?: 1f) - .48f) / .52f).coerceIn(0f, 1f)
                }, verticalAlignment = Alignment.CenterVertically) {
                    if (inLibrary) {
                        Icon(Icons.Rounded.Search, null, Modifier.size(20.dp), tint = Color.White)
                        Spacer(Modifier.width(7.dp))
                    }
                    Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                        if (query.isEmpty()) Text(if (inLibrary) "Search by title or actor…" else "Search by title or actor",
                            color = Color(0xff96969b), fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        input()
                    }
                    AnimatedVisibility(query.isNotEmpty(),
                        enter = if (reduceMotion) EnterTransition.None else fadeIn() + scaleIn(),
                        exit = if (reduceMotion) ExitTransition.None else fadeOut() + scaleOut()) {
                        IconButton({ change(""); requester.requestFocus(); keyboard?.show() }, Modifier.size(32.dp)) {
                            Icon(Icons.Rounded.Cancel, "Clear search", Modifier.size(18.dp), tint = muted)
                        }
                    }
                }
            })
        SearchClose(Modifier.size(if (inLibrary) 44.dp else 50.dp).graphicsLayer {
            rotationZ = -45f * (1f - (reveal?.value ?: 1f))
        }, if (inLibrary) sun else Color.White, close)
    }
}

@Composable
private fun SearchClose(modifier: Modifier, tint: Color, close: () -> Unit) {
    Box(modifier.searchSurface().clickable(role = Role.Button, onClick = close),
        contentAlignment = Alignment.Center) {
        Icon(Icons.Rounded.Close, "Close", Modifier.size(28.dp), tint = tint)
    }
}

@Composable
private fun SearchResults(term: String, library: Library, editing: Boolean, back: () -> Unit,
    submit: () -> Unit, onOpen: OpenTitle, detail: (DetailPage, Rect) -> Unit) {
    var picked by rememberSaveable { mutableIntStateOf(0) }
    val tabs = library.content.tabs
    val tab = picked.takeIf { it in tabs } ?: 0
    val scope = if (tab == 0 && tabs.size == 2) tabs.last() else tab
    val online = LocalConnections.current.enabled(Provider.TMDB)
    val endpoint = when (scope) { 1 -> "movie"; 2 -> "tv"; else -> "multi" }
    val people = if (online) searchPages<SearchPerson>("person", term, { it.searchPerson() }, { it.actor.id ?: it.actor.name }) else null
    val franchises = if (online && scope != 2) searchPages<SearchCollection>("collection", term, { it.searchCollection() }, { it.collection.id }) else null
    val titles = if (online) searchPages<SearchWork>(endpoint, term, {
        it.searchWork(if (scope == 0) it.text("media_type") else endpoint)
    }, { it.title.id }) else null
    val works = if (titles == null || (titles.error != null && titles.items.isEmpty())) {
        library.titles.filter { (it.id in library.saved || it.id in library.watched || it.id in library.favorites) &&
            it.name.contains(term, true) && (tab == 0 || it.series == (tab == 2)) }
            .map { SearchWork(it, null, 0) }
    } else titles.items
    val cast = people?.items.orEmpty().filter { person ->
        scope == 0 || person.known.isEmpty() || person.known.any { it.title.series == (scope == 2) }
    }
    val exactMovie = titles?.items?.firstOrNull {
        !it.title.series && it.title.name.equals(term, ignoreCase = true)
    }?.title?.tmdbId
    val related = matchedFranchise(exactMovie)
    val collections = (franchises?.items.orEmpty() + listOfNotNull(related)).distinctBy { it.collection.id }
    val matches = works.filter { it.title.series in library.content.kinds }.ifEmpty {
        if (titles?.loading == true || titles?.more == true) emptyList()
        else cast.firstOrNull()?.known.orEmpty().filter { scope == 0 || it.title.series == (scope == 2) }.distinctBy { it.title.id }
    }
    val batches = listOfNotNull(people, franchises, titles)
    val list = key(term, tab) { rememberLazyListState() }
    val scrolling = list.isScrollInProgress
    val motion = !library.reduceMotion
    val loading = batches.any { it.loading }
    val placeholders = loading && matches.isEmpty()
    LaunchedEffect(scrolling) { if (editing && scrolling) submit() }
    LazyColumn(Modifier.fillMaxSize().statusBarsPadding().pullReturn(!motion), state = list,
        contentPadding = PaddingValues(top = 4.dp, bottom = if (editing) 94.dp else 178.dp)) {
        item("controls") {
            SearchClose(Modifier.padding(start = 16.dp).size(44.dp), sun, back)
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 13.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(tabs) { index ->
                    val active = tab == index
                    val tint = listOf(sun, movieColor, showColor)[index]
                    val background by animateColorAsState(if (active) tint.copy(.57f) else cardColor,
                        tween(if (library.reduceMotion) 0 else 180), label = "Search type")
                    Row(Modifier.actionSurface(pill, background).border(1.dp, Color.White.copy(.13f), pill)
                        .clickable(role = Role.Tab) { picked = index }.heightIn(min = 28.dp).padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(listOf(Icons.Rounded.GridView, Icons.Rounded.Theaters, Icons.Rounded.LiveTv)[index],
                            null, Modifier.size(16.dp))
                        Text(listOf("All", "Movies", "Shows")[index], fontSize = 13.sp,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal)
                    }
                }
            }
        }
        if (cast.isNotEmpty()) item("people") {
            ResultRail("Cast & Crew", term, cast, people, { "person-${it.actor.id}" }) { person ->
                ResultHighlight(person.actor.photo, person.actor.role.orEmpty().uppercase(), person.actor.name,
                    person.known.filter { it.title.series in library.content.kinds }.joinToString(", ") { it.title.name }, true) { detail(DetailPage.Person(person.actor), it) }
            }
        }
        if (collections.isNotEmpty()) item("collections") {
            ResultRail("Franchises", term, collections, franchises, { "collection-${it.collection.id}" }) { hit ->
                ResultHighlight(hit.collection.poster, "MOVIE FRANCHISE", hit.collection.name,
                    hit.summary, false, footer = {
                        if (library.misc.collectionProgress) {
                            val source = CollectionSource(movieId = hit.collection.id)
                            rememberCollection(source).info?.let { CollectionProgress(it.titles, library, movieColor) }
                        }
                    }) { detail(DetailPage.Franchise(hit.collection), it) }
            }
        }
        if (!online) item { Text("Searching your library", Modifier.padding(16.dp), color = grey) }
        items(matches, key = { "work-${it.title.id}" }) { result ->
            Box(if (motion) Modifier.animateItem(fadeInSpec = tween(210), placementSpec = tween(240)) else Modifier) {
                WorkResult(result, library, onOpen) { library.updateSearch(term) }
            }
        }
        if (titles != null && titles.more && titles.error == null && !titles.loading) item("next") { NextPage(titles) }
        if (placeholders) item("loading-cards") {
            Box(if (motion) Modifier.animateItem(fadeInSpec = null, fadeOutSpec = tween(130)) else Modifier) {
                SearchPlaceholders(motion)
            }
        } else if (loading) item {
            Box(Modifier.fillMaxWidth().padding(22.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.size(24.dp), color = sun, strokeWidth = 2.dp)
            }
        } else if (batches.any { it.error != null }) item {
            Text("Some results couldn’t load. Tap to retry.", Modifier.clickable {
                batches.filter { it.error != null }.forEach { it.attempt++ }
            }.padding(16.dp), color = sun)
        } else if (matches.isEmpty() && cast.isEmpty() && collections.isEmpty() && titles?.more != true) item {
            Text("No matches for “$term”", Modifier.padding(20.dp), color = grey)
        }
    }
}

@Composable
private fun SearchPlaceholders(motion: Boolean) {
    val entry = remember { MutableTransitionState(!motion).apply { targetState = true } }
    AnimatedVisibility(visibleState = entry, enter = fadeIn(tween(225, 130)) +
        slideInVertically(tween(310, 110)) { it / 6 }) {
        val pulse = if (motion) rememberInfiniteTransition(label = "Searching").animateFloat(
            .45f, .88f, infiniteRepeatable(tween(760), RepeatMode.Reverse), label = "Result skeleton") else null
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
            .graphicsLayer { alpha = pulse?.value ?: 1f }, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            repeat(3) {
                Row(Modifier.fillMaxWidth().background(cardColor, corner).padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    val fill = pageText.copy(.12f)
                    Box(Modifier.posterThumbnail(90).background(fill, LocalPosterStyle.current.shape))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        for (width in listOf(.33f, .75f, 1f, .56f)) {
                            Box(Modifier.fillMaxWidth(width).height(10.dp).background(fill, pill))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NextPage(batch: SearchBatch<*>) {
    LaunchedEffect(batch, batch.page) {
        if (batch.more && batch.error == null && !batch.loading) {
            batch.loading = true
            batch.page++
        }
    }
}

@Composable
private fun <T> ResultRail(label: String, term: String, entries: List<T>, batch: SearchBatch<T>?,
    id: (T) -> String, card: @Composable (T) -> Unit) {
    Text(label, Modifier.padding(start = 32.dp, top = 6.dp, bottom = 10.dp), fontSize = 22.sp,
        fontWeight = FontWeight.SemiBold, lineHeight = 26.sp)
    key(term) {
        LazyRow(Modifier.padding(bottom = 10.dp), contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(entries, key = id) { entry -> card(entry) }
            if (batch != null && batch.more && !batch.loading && batch.error == null)
                item { NextPage(batch) }
        }
    }
}

@Composable
private fun ResultHighlight(image: String?, type: String, name: String, description: String,
    person: Boolean, footer: @Composable () -> Unit = {}, action: (Rect) -> Unit) {
    val origin = remember { mutableStateOf(Rect.Zero) }
    Row(Modifier.width(278.dp).heightIn(min = if (person) 108.dp else 130.dp)
        .posterBounds(origin).actionSurface(corner, panel).clickable { action(origin.value) }.padding(16.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(if (person) 70.dp else 54.dp, if (person) 70.dp else 82.dp)
            .clip(RoundedCornerShape(8.dp)).then(if (person) Modifier else Modifier.coverBorder(RoundedCornerShape(8.dp)))
            .cardDepth(if (person) CardKind.Cast else CardKind.Posters, RoundedCornerShape(8.dp))
            .background(Color(0xff373739)), contentAlignment = Alignment.Center) {
            Icon(if (person) Icons.Rounded.Person else Icons.Rounded.Theaters, null, tint = grey)
            if (image != null) AsyncImage(image, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop,
                alignment = if (person) androidx.compose.ui.BiasAlignment(0f, -.45f) else Alignment.Center)
        }
        Column(Modifier.weight(1f)) {
            Text(type, color = if (person) showColor else movieColor, fontSize = 12.sp, lineHeight = 16.sp,
                fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(name, fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold, maxLines = 2,
                overflow = TextOverflow.Ellipsis)
            if (description.isNotBlank()) Text(description, fontSize = 14.sp, lineHeight = 18.sp,
                color = grey, maxLines = 2, overflow = TextOverflow.Ellipsis)
            footer()
        }
    }
}

@Composable
private fun WorkResult(result: SearchWork, library: Library, onOpen: OpenTitle, onSave: () -> Unit) {
    val work = result.title
    val bounds = remember(work.id) { mutableStateOf(Rect.Zero) }
    val tint = work.accent()
    var picker by remember(work.id) { mutableStateOf(false) }
    val saved = library.isInLibrary(work.id)
    Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth().actionSurface(corner, panel).clickable { onOpen(work, bounds.value) }.padding(16.dp),
        verticalAlignment = Alignment.Bottom) {
        Poster(work, Modifier.posterThumbnail(90).posterBounds(bounds))
        Column(Modifier.weight(1f).padding(start = 10.dp, end = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Icon(if (work.series) Icons.Rounded.LiveTv else Icons.Rounded.Theaters, null, Modifier.size(18.dp), tint = tint)
                Text(if (work.series) "TV Show" else "Movie", color = tint, fontSize = 15.sp)
            }
            Text(work.name, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, lineHeight = 22.sp,
                maxLines = 3, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(work.releaseDay()?.shortDay() ?: work.year.takeIf { it > 0 }?.toString() ?: "Date TBA",
                    color = grey, fontSize = 14.sp)
                Spacer(Modifier.width(4.dp))
                Icon(Icons.Rounded.Public, null, Modifier.size(12.dp), tint = grey)
            }
            if (library.showScores && result.score != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Star, null, Modifier.size(14.dp), tint = tint)
                    Text(" ${result.score}", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Text(" / 10 (${result.votes})", color = grey, fontSize = 13.sp, maxLines = 1,
                        overflow = TextOverflow.Ellipsis)
                }
            }
        }
        Box(Modifier.size(39.dp).clip(CircleShape).background(tint).border(1.dp, Color.White.copy(.20f), CircleShape)
            .clickable(role = Role.Button) {
                picker = true
            }, contentAlignment = Alignment.Center) {
            Icon(if (saved) Icons.Rounded.Check else Icons.Rounded.Add,
                "Library status for ${work.name}", Modifier.size(20.dp))
            LibraryStatusMenu(work, library, picker, { picker = false }, onSave)
        }
    }
}
