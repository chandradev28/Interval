package com.chandradev.interval

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import coil3.compose.AsyncImage
import kotlinx.coroutines.*

internal enum class LibraryShelf(val label: String, val icon: ImageVector) {
    All("All", Icons.Rounded.VideoLibrary),
    Later("For Later", Icons.Rounded.LowPriority),
    Queue("In Queue", Icons.Rounded.PlaylistPlay),
    Watched("Watched", Icons.Rounded.LibraryAddCheck),
    GaveUp("Gave Up", Icons.Rounded.DeleteForever),
    Paused("Paused", Icons.Rounded.Pause);

    val inactive get() = this == Paused || this == GaveUp
}

internal fun libraryShelf(choice: LibraryShelf?, watched: Boolean, started: Boolean, member: Boolean): LibraryShelf? =
    if (!member) null else choice ?: when {
        watched -> LibraryShelf.Watched
        started -> LibraryShelf.Queue
        else -> LibraryShelf.Later
    }

private data class LibraryEntry(val title: Title, val status: LibraryShelf)

// Only use online actor credits to match IDs already in the local library.
@Composable
private fun actorMatches(term: String): Set<Pair<Boolean, Int>> {
    val api = LocalConnections.current
    var matches by remember(term, api.revision) { mutableStateOf(emptySet<Pair<Boolean, Int>>()) }
    LaunchedEffect(term, api.revision) {
        if (term.length < 2 || !api.enabled(Provider.TMDB)) return@LaunchedEffect
        delay(350)
        try {
            val people = api.query("search/person?query=" + encoded(term) + "&include_adult=false")
                .rows("results").filter { it.optInt("id") > 0 }.take(4)
            for (person in people) launch {
                try {
                    val cast = api.query("person/" + person.getInt("id") + "/combined_credits").rows("cast")
                    matches = matches + cast.mapNotNull { row ->
                        val series = when (row.text("media_type")) {
                            "tv" -> true
                            "movie" -> false
                            else -> return@mapNotNull null
                        }
                        series to row.optInt("id")
                    }
                } catch (e: CancellationException) { throw e } catch (_: Exception) { /* Local search still works. */ }
            }
        } catch (e: CancellationException) { throw e } catch (_: Exception) { /* Keep local matches offline. */ }
    }
    return matches
}

@Composable
internal fun FullLibraryPage(library: Library, open: OpenTitle) {
    var shelf by rememberSaveable { mutableStateOf(LibraryShelf.All) }
    var picked by rememberSaveable { mutableIntStateOf(0) }
    var editing by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val focus = LocalFocusManager.current
    val close = { focus.clearFocus(); editing = false; query = "" }
    BackHandler(editing && LocalHeroActive.current) { close() }
    val tabs = library.content.tabs
    val tab = picked.takeIf { it in tabs } ?: 0
    val term = query.trim()
    val credits = actorMatches(if (LocalHeroActive.current) term else "")
    val titles = library.titles
    val entries = remember(titles, library.saved, library.favorites, library.liked, library.watched, library.continuing.revision) {
        titles.mapNotNull { title ->
            library.shelf(title)?.let { LibraryEntry(title, it) }
        }.sortedByDescending { maxOf(library.actionTime(it.title.id, "saved"), library.lastViewed(it.title.id)) }
    }
    val results = entries.filter { entry ->
        val title = entry.title
        (shelf == LibraryShelf.All || shelf == entry.status) && (tab == 0 || title.series == (tab == 2)) &&
            (term.isEmpty() || title.name.contains(term, true) || library.castNames(title.id).any { it.contains(term, true) } ||
                title.tmdbId?.let { (title.series to it) in credits } == true)
    }
    ProvideTextStyle(LocalTextStyle.current.copy(fontFamily = outfit)) {
        Column(Modifier.fillMaxSize().background(pageColor).statusBarsPadding().imePadding()
            .padding(horizontal = 16.dp)) {
            Box(Modifier.fillMaxWidth().height(52.dp), contentAlignment = Alignment.Center) {
                AnimatedContent(editing, transitionSpec = {
                    val ms = if (library.reduceMotion) 0 else 225
                    (fadeIn(tween(ms)) + expandHorizontally(tween(ms), expandFrom = Alignment.End))
                        .togetherWith(fadeOut(tween(ms / 2))).using(null)
                }, label = "Library search") { editor ->
                    if (editor) SearchEditor(query, true, { query = it }, { focus.clearFocus() }, close,
                        inLibrary = true, reduceMotion = library.reduceMotion)
                    else LibraryHeader(shelf, results.size, { shelf = it }, { editing = true })
                }
            }
            LazyRow(Modifier.padding(top = 9.dp, bottom = 3.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(tabs) { index ->
                    val selected = tab == index
                    val color = listOf(sun, movieColor, showColor)[index]
                    Row(Modifier.actionSurface(pill, if (selected) color.copy(.56f) else cardColor)
                        .border(1.dp, Color.White.copy(.13f), pill).clickable(role = Role.Tab) { picked = index }
                        .heightIn(min = 28.dp).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(listOf(Icons.Rounded.GridView, Icons.Rounded.Theaters, Icons.Rounded.LiveTv)[index],
                            null, Modifier.size(16.dp))
                        Text(listOf("All", "Movies", "Shows")[index], fontSize = 13.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
                    }
                }
            }
            if (results.isEmpty()) {
                Text(when {
                    term.isNotEmpty() -> "No matching titles in this library."
                    entries.isEmpty() -> "Save a movie or show to see it here."
                    else -> "No items on this shelf."
                }, Modifier.padding(vertical = 24.dp), color = pageMuted)
            } else key(shelf, tab, term) {
                LazyVerticalGrid(columns = GridCells.Fixed(2), modifier = Modifier.pullReturn(library.reduceMotion),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp), contentPadding = PaddingValues(bottom = 110.dp)) {
                    items(results, key = { it.title.id }) { entry -> LibraryPoster(entry, library, open) }
                }
            }
        }
    }
}

@Composable
private fun LibraryHeader(shelf: LibraryShelf, count: Int, select: (LibraryShelf) -> Unit, search: () -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val rotation by animateFloatAsState(if (expanded) 180f else 0f, label = "Library menu")
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box {
            Column(Modifier.clickable(role = Role.Button) { expanded = true }.heightIn(min = 44.dp),
                verticalArrangement = Arrangement.Center) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    Text(if (shelf == LibraryShelf.All) "Full Library" else shelf.label,
                        fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 19.sp)
                    Icon(Icons.Rounded.KeyboardArrowDown, "Choose shelf",
                        Modifier.size(18.dp).background(cardColor, pill).rotate(rotation), tint = pageMuted)
                }
                Text(count.toString() + if (count == 1) " Item" else " Items",
                    fontSize = 13.sp, lineHeight = 16.sp, color = pageMuted)
            }
            ShelfMenu(expanded, shelf, { expanded = false }, select)
        }
        Spacer(Modifier.weight(1f))
        IconButton(search, Modifier.size(44.dp).actionSurface(pill, actionColor)
            .border(1.dp, Color.White.copy(.11f), pill)) {
            Icon(Icons.Rounded.Search, "Search library", Modifier.size(26.dp), tint = Color.White)
        }
    }
}

@Composable
private fun ShelfMenu(expanded: Boolean, current: LibraryShelf,
    close: () -> Unit, select: (LibraryShelf) -> Unit) {
    ActionMenu(expanded, close, overlap = true) {
        for (option in LibraryShelf.entries) {
            Row(Modifier.fillMaxWidth().clickable(role = Role.RadioButton) { close(); select(option) }
                .heightIn(min = 42.dp).padding(start = 19.dp, end = 16.dp),
                verticalAlignment = Alignment.CenterVertically) {
                if (current == option) Icon(Icons.Rounded.Check, "Selected", Modifier.size(16.dp), tint = Color.White)
                else Spacer(Modifier.width(16.dp))
                Icon(option.icon, null, Modifier.padding(start = 7.dp).size(22.dp), tint = sun)
                Text(option.label, Modifier.padding(start = 14.dp), fontSize = 17.sp,
                    fontFamily = outfit, color = Color.White)
            }
        }
    }
}

internal fun LibraryShelf.titleLabel(series: Boolean) = when (this) {
    LibraryShelf.Queue -> "Up Next"
    LibraryShelf.Watched -> if (series) "Up To Date" else label
    else -> label
}

// On the details poster the menu grows up from the action row and stays centered on the artwork.
private object PosterMenuPosition : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection,
        popupContentSize: IntSize): IntOffset {
        val y = (anchorBounds.bottom - popupContentSize.height)
            .coerceIn(0, (windowSize.height - popupContentSize.height).coerceAtLeast(0))
        return IntOffset((windowSize.width - popupContentSize.width) / 2, y)
    }
}

@Composable
private fun StatusPopup(onPoster: Boolean, close: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    if (!onPoster) {
        ActionMenu(true, close, content = content)
        return
    }
    Popup(PosterMenuPosition, onDismissRequest = close, properties = PopupProperties(focusable = true)) {
        val shape = RoundedCornerShape(30.dp)
        val reveal = remember { androidx.compose.animation.core.Animatable(.92f) }
        LaunchedEffect(Unit) { reveal.animateTo(1f, androidx.compose.animation.core.tween(150)) }
        Column(Modifier.width(250.dp).scale(reveal.value).clip(shape)
            .background(actionColor.copy(if (LocalLiquidGlass.current) .91f else 1f))
            .border(1.dp, Color.White.copy(.10f), shape).verticalScroll(rememberScrollState())
            .padding(vertical = 9.dp), content = content)
    }
}

@Composable
internal fun LibraryStatusMenu(title: Title, library: Library, expanded: Boolean, close: () -> Unit,
    onSelected: () -> Unit = {}, onPoster: Boolean = false) {
    if (!expanded) return
    val current = library.shelf(title)
    StatusPopup(onPoster, close) {
        for (option in listOf(LibraryShelf.Later, LibraryShelf.Queue, LibraryShelf.GaveUp,
            LibraryShelf.Paused, LibraryShelf.Watched)) {
            val complete = option == LibraryShelf.Watched
            if (complete) HorizontalDivider(Modifier.padding(horizontal = 24.dp, vertical = 10.dp),
                color = Color.White.copy(.10f))
            Row(Modifier.fillMaxWidth().clickable(role = Role.Button) {
                close()
                if (current != option) {
                    library.moveToShelf(title, option)
                    onSelected()
                }
            }.heightIn(min = 42.dp).padding(horizontal = 26.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Icon(if (complete) Icons.Rounded.CheckCircle else option.icon, null, Modifier.size(22.dp),
                    tint = if (complete) Color(0xFF32D469) else title.accent())
                Text(option.titleLabel(title.series), Modifier.weight(1f).padding(start = 14.dp),
                    fontFamily = outfit, fontSize = 17.sp, color = Color.White)
                if (option == current) Icon(Icons.Rounded.Check, "Selected", Modifier.size(17.dp), tint = Color.White)
            }
        }
        if (current != null) ActionItem(Icons.Rounded.BookmarkRemove, "Remove from Library", destructive = true) {
            close()
            library.removeFromLibrary(title)
            onSelected()
        }
    }
}

@Composable
private fun LibraryPoster(entry: LibraryEntry, library: Library, open: OpenTitle) {
    val title = entry.title
    val bounds = remember { mutableStateOf(Rect.Zero) }
    var menu by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(8.dp)
    val date = if (library.misc.completionDates && entry.status == LibraryShelf.Watched)
        library.progress(title).date else null
    var removing by remember(title.id) { mutableStateOf(false) }
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    val removeMenu = {
        if (!library.reduceMotion) haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
        removing = true
    }
    val scale by animateFloatAsState(if (removing) .96f else 1f,
        animationSpec = androidx.compose.animation.core.tween(if (library.reduceMotion) 0 else 150), label = "Library poster press")
    Column(Modifier.fillMaxWidth().scale(scale).combinedClickable(
        onClick = { open(title, bounds.value) }, onLongClick = removeMenu,
        onLongClickLabel = "Manage " + title.name)) {
        Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f).posterBounds(bounds)
            .clip(shape).background(cardColor).coverBorder(shape)) {
            AsyncImage(title.posterUrl, title.name, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
            Box {
                Box(Modifier.size(38.dp).combinedClickable(role = Role.Button, onClick = { menu = true },
                    onLongClick = removeMenu, onLongClickLabel = "Manage " + title.name).padding(3.dp)) {
                    Icon(entry.status.icon, entry.status.label + " · Change status",
                        Modifier.size(22.dp).background(Color.Black.copy(.38f), pill).padding(3.dp), tint = Color.White)
                }
                ActionMenu(removing, { removing = false }) {
                    ActionItem(Icons.Rounded.BookmarkRemove, "Remove from Library", destructive = true) {
                        removing = false
                        library.removeFromLibrary(title)
                    }
                }
                LibraryStatusMenu(title, library, menu, { menu = false })
            }
        }
        Text(title.name, Modifier.padding(top = 4.dp), fontSize = 13.sp, lineHeight = 16.sp,
            fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        val subtitle = date ?: title.releaseDay()?.shortDay() ?: title.year.takeIf { it > 0 }?.toString()
        if (subtitle != null) Text(subtitle, fontSize = 12.sp, lineHeight = 17.sp, color = pageMuted)
    }
}
