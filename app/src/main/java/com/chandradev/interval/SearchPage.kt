package com.chandradev.interval

import androidx.compose.animation.animateColorAsState
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.*
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal fun Modifier.topGlow() = drawBehind {
    drawRect(Brush.verticalGradient(listOf(Color(0xff14141c), ink, Color(0xff100e15))))
    drawRect(Brush.radialGradient(listOf(Color(0x80425975), Color.Transparent),
        center = Offset(size.width * .82f, size.height * .05f), radius = size.width * .86f))
    drawRect(Brush.radialGradient(listOf(Color(0x594d365b), Color.Transparent),
        center = Offset(size.width * .55f, size.height * .77f), radius = size.width))
    drawRect(Brush.radialGradient(listOf(Color(0x66a7424b), Color.Transparent),
        center = Offset(-size.width * .1f, size.height * .37f), radius = size.width * .9f))
}

@Composable
internal fun PageHeader(label: String, back: () -> Unit) {
    Spacer(Modifier.height(maxOf(40.dp, WindowInsets.statusBars.asPaddingValues().calculateTopPadding())))
    Row(Modifier.fillMaxWidth().height(58.dp).padding(start = 9.dp),
        verticalAlignment = Alignment.CenterVertically) {
        IconButton(back, Modifier.padding(end = 12.dp).size(40.dp).glass(CircleShape)) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", Modifier.size(23.dp)) }
        Text(label, fontSize = 19.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun SearchPage(library: Library, back: () -> Unit, onOpen: OpenTitle) {
    var query by rememberSaveable { mutableStateOf("") }
    var tab by rememberSaveable { mutableStateOf(SearchTab.All) }
    val request = when (tab) {
        SearchTab.All -> Discover(tv = null, query = query)
        SearchTab.Movies -> Discover(query = query)
        SearchTab.Shows -> Discover(tv = true, query = query)
        SearchTab.Upcoming -> Discover(feed = Feed.Upcoming)
        else -> null
    }
    val live = rememberResults(request)
    val scope = when (tab) {
        SearchTab.Watchlist -> library.saved
        SearchTab.Favorites -> library.favorites
        SearchTab.Watched -> library.watched
        else -> null
    }
    val matches = when {
        scope != null -> library.titles.filter { it.id in scope && it.name.contains(query.trim(), true) }
        live != null -> live.titles
        else -> library.titles.filter {
            (it.id in library.saved || it.id in library.favorites || it.id in library.watched) &&
                it.name.contains(query.trim(), true) && (tab == SearchTab.All || it.series == (tab == SearchTab.Shows))
        }
    }
    Column(Modifier.fillMaxSize().topGlow().imePadding()) {
        PageHeader("Search", back)
        SearchField(query, tab) { query = it }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup()
            .padding(horizontal = 13.dp, vertical = 5.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SearchTab.entries.filterNot { it == SearchTab.Upcoming }.forEach { item ->
                val active = tab == item
                Box(Modifier.height(37.dp).glass(pill, if (active) pink.copy(.28f) else Color.Transparent)
                    .selectable(active, role = Role.Tab) { tab = item }
                    .padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
                    Text(item.label, color = if (active) Color.White else muted,
                        fontWeight = FontWeight.Medium, fontSize = 13.sp)
                }
            }
        }
        HorizontalDivider(thickness = .7.dp, color = Color.White.copy(.09f))
        key(tab, query) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 145.dp)) {
                when {
                    matches.isEmpty() && live != null && (live.loading || live.message != null) -> Unit
                    matches.isEmpty() -> item {
                        Text(if (live == null && scope == null) "Connect TMDB in Profile to search beyond your library."
                            else if (query.isNotBlank()) "No matches in ${tab.label.lowercase()}."
                            else "Your ${tab.label.lowercase()} list is empty.",
                            modifier = Modifier.padding(20.dp), color = muted)
                        if (tab != SearchTab.All) GlassButton({ tab = SearchTab.All },
                            modifier = Modifier.padding(horizontal = 12.dp)) { Text("Search all titles") }
                    }
                    query.isNotBlank() || tab !in listOf(SearchTab.All, SearchTab.Movies, SearchTab.Shows) -> {
                        item { SearchHeading("${matches.size} ${if (matches.size == 1) "title" else "titles"}") }
                        items(matches, key = { it.id }) { title ->
                            SearchTile(title, library, onOpen, round = false,
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 9.dp))
                        }
                    }
                    else -> {
                        val picks = matches
                        val ranked = matches.filter { it.facts.score != null }
                            .sortedByDescending { it.facts.score?.toFloatOrNull() ?: 0f }
                        item {
                            SearchHeading(if (live == null) "Your library" else if (tab == SearchTab.All) "Trending this week" else "Popular", trending = true)
                            SearchRail(picks.take(6), 2, library, onOpen)
                        }
                        if (ranked.isNotEmpty() && library.showScores) item {
                            Spacer(Modifier.height(31.dp))
                            SearchHeading(when (tab) {
                                SearchTab.Shows -> "Top rated shows"
                                SearchTab.Movies -> "Top rated movies"
                                else -> "Top rated"
                            })
                            SearchRail(ranked, 3, library, onOpen)
                        }
                        item {
                            Spacer(Modifier.height(31.dp))
                            SearchHeading("Browse all")
                            SearchRail(matches, 2, library, onOpen, live)
                        }
                    }
                }
                if (live != null && (query.isNotBlank() || live.loading || live.message != null)) {
                    item { AutoResultsFooter(live) }
                }
            }
        }
    }
}

@Composable
private fun SearchField(query: String, tab: SearchTab, change: (String) -> Unit) {
    val requester = remember { FocusRequester() }
    val dock = LocalDockScroll.current
    DisposableEffect(dock, requester) {
        dock.searchField = requester
        onDispose { if (dock.searchField === requester) dock.searchField = null }
    }
    val hint = when (tab) {
        SearchTab.Movies -> "Search for 'Gunmaaster G9'"
        SearchTab.Shows -> "Search for 'Breaking Bad'"
        else -> "Search movies and shows"
    }
    GlassSearchField(query, hint, Modifier.focusRequester(requester)
        .padding(start = 16.dp, end = 16.dp, top = 5.dp, bottom = 9.dp), change)
}

@Composable
internal fun GlassSearchField(query: String, hint: String, modifier: Modifier, change: (String) -> Unit) {
    val focus = LocalFocusManager.current
    var focused by remember { mutableStateOf(false) }
    val accent by animateColorAsState(if (focused) pink else lavender, label = "Search accent")
    val tint by animateColorAsState(if (focused) lavender.copy(.12f) else Color.Black.copy(.14f),
        label = "Search glass")
    BasicTextField(query, change, singleLine = true,
        textStyle = TextStyle(fontSize = 15.sp, fontFamily = outfit, color = Color.White),
        cursorBrush = SolidColor(lavender),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
        modifier = modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused }
            .glass(pill, tint).heightIn(min = 46.dp),
        decorationBox = { input ->
            Row(Modifier.padding(start = 13.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Search, null, Modifier.size(21.dp), tint = accent)
                Spacer(Modifier.width(10.dp))
                Box(Modifier.weight(1f)) {
                    if (query.isEmpty()) Text(hint, color = muted, fontSize = 15.sp, maxLines = 1)
                    input()
                }
                if (query.isNotEmpty()) IconButton({ change("") }, Modifier.size(40.dp)) {
                    Icon(Icons.Rounded.Close, "Clear search", Modifier.size(24.dp)
                        .background(Color.White.copy(.14f), CircleShape).padding(4.dp))
                }
            }
        })
}

@Composable
private fun SearchHeading(label: String, trending: Boolean = false) {
    Row(Modifier.padding(start = 16.dp, top = 15.dp, bottom = 16.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if (trending) {
            Icon(Icons.AutoMirrored.Rounded.TrendingUp, null, Modifier.size(21.dp)
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    drawRect(Brush.horizontalGradient(listOf(Color(0xffff8da0), lavender)), blendMode = BlendMode.SrcIn)
                })
            Spacer(Modifier.width(9.dp))
        }
        Text(label, color = Color(0xfff7f1f4), fontSize = 17.sp, lineHeight = 21.sp,
            fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun SearchRail(titles: List<Title>, rows: Int, library: Library, onOpen: OpenTitle, more: Results? = null) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(horizontal = 16.dp)) {
        items(titles.chunked(rows), key = { it.first().id }) { group ->
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                group.forEach { title ->
                    SearchTile(title, library, onOpen, round = rows == 3,
                        modifier = Modifier.width(if (rows == 3) 210.dp else 196.dp))
                }
            }
        }
        if (more != null && more.more && !more.loading && more.message == null)
            item { AutoResultsFooter(more) }
    }
}

@Composable
private fun SearchTile(title: Title, library: Library, onOpen: OpenTitle, round: Boolean, modifier: Modifier) {
    val source = remember(title.id) { mutableStateOf(Rect.Zero) }
    val tracked = library.find(title.id) ?: title
    val progress = library.progress(tracked)
    Row(modifier.glass().clickable { onOpen(title, source.value) }.padding(8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Poster(title, Modifier.size(60.dp).clip(if (round) CircleShape else library.posterShape)
            .posterBounds(source))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title.name, fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium,
                maxLines = if (round) 2 else 1, overflow = TextOverflow.Ellipsis)
            val score = title.facts.score.takeIf { library.showScores }
            val caption = if (progress.watched) "Watched  ·  ${title.year}" else tracked.caption(progress)
            Text(if (score == null) caption else "★ $score  ·  $caption",
                style = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontFamily = outfit,
                    fontWeight = FontWeight.Medium,
                    brush = if (round) SolidColor(muted) else Brush.horizontalGradient(
                        listOf(Color(0xffffd3e1), lavender))),
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
