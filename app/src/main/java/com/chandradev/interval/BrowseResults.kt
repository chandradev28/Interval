package com.chandradev.interval

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

import kotlinx.coroutines.*
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity

private val descriptionColor = Color(0xff949498)

private fun BrowseQuery.description(name: String): String {
    val subject = when (type) {
        BrowseType.All -> "movies and shows"
        BrowseType.Movies -> "movies"
        BrowseType.Shows -> "shows"
    }
    val prefix = when {
        sort == BrowseSort.Release && ascending -> "Earliest"
        sort == BrowseSort.Release -> "Newest"
        ascending -> "Least popular"
        else -> "Most popular"
    }
    return when (kind) {
        Directory.Year -> "$prefix $subject released in $name."
        Directory.Genre -> "$prefix ${name.lowercase()} $subject."
        Directory.Network -> "$prefix shows on $name."
        Directory.Studio -> "$prefix $subject produced by $name."
        Directory.Platform -> "$prefix $subject streaming on $name."
        Directory.Collection -> error("Use CollectionDetail")
    }
}

@Composable
internal fun BrowseResults(base: BrowseQuery, name: String, library: Library, lift: PosterLift,
    onOpen: OpenTitle, active: Boolean, back: () -> Unit) {
    val api = LocalConnections.current
    val types = library.content.tabs.map { BrowseType.entries[it] }.filter { it in base.types }
        .filter { it != BrowseType.All || library.content.kinds.size > 1 }
    if (types.isEmpty()) {
        PageHeader(name, back)
        return
    }
    var type by rememberSaveable(types) { mutableStateOf(types.first()) }
    var sort by rememberSaveable { mutableStateOf(BrowseSort.Popular) }
    var ascending by rememberSaveable { mutableStateOf(false) }
    var rating by rememberSaveable { mutableIntStateOf(0) }
    var mature by rememberSaveable { mutableStateOf(false) }
    var hideWatched by rememberSaveable { mutableStateOf(false) }
    var columns by rememberSaveable { mutableIntStateOf(3) }
    val query = base.copy(type = type.takeIf { it in types } ?: types.first(), sort = sort, ascending = ascending, rating = rating, mature = mature)
    val brandKey = "${base.kind}/${base.id}"
    val brand = base.kind == Directory.Network || base.kind == Directory.Studio
    val list = rememberLazyListState()
    BindCollectionScroll(list)
    val pager = remember(query, api.revision) { BrowsePager(query) }
    var titles by remember(pager) { mutableStateOf(emptyList<Title>()) }
    var busy by remember(pager) { mutableStateOf(true) }
    var failed by remember(pager) { mutableStateOf(false) }
    var more by remember(pager) { mutableStateOf(true) }
    var batch by remember(pager) { mutableIntStateOf(0) }
    var emptyPages by remember(pager, hideWatched) { mutableIntStateOf(0) }
    LaunchedEffect(pager, batch) {
        busy = true
        failed = false
        try {
            val additions = pager.next(api::query)
            titles = titles + additions
            more = pager.more
            emptyPages = if (additions.all { hideWatched && it.id in library.watched }) emptyPages + 1 else 0
        } catch (e: CancellationException) { throw e } catch (_: Exception) { failed = true } finally { busy = false }
    }
    val watched = if (hideWatched) library.watched else emptySet()
    val visible = remember(titles, watched) { titles.filterNot { it.id in watched } }
    val rows = remember(visible, columns) { visible.chunked(columns) }
    val covers = remember(visible) { visible.take(8) }
    LazyColumn(Modifier.fillMaxSize().background(pageColor), state = list, contentPadding = PaddingValues(bottom = 180.dp)) {
        item("hero") {
            Box(Modifier.fillMaxWidth()) {
                if (covers.isNotEmpty()) BrowseHero(covers, active && !library.reduceMotion, onOpen)
                else Box(Modifier.fillMaxWidth().aspectRatio(1f).background(
                    Brush.verticalGradient(listOf(actionColor, Color.Black))), contentAlignment = Alignment.Center) {
                    if (busy) CircularProgressIndicator(Modifier.size(26.dp), color = sun, strokeWidth = 2.dp)
                    else Icon(base.kind.icon, null, Modifier.size(54.dp), tint = descriptionColor)
                }
                Row(Modifier.statusBarsPadding().fillMaxWidth().padding(horizontal = 14.dp, vertical = 5.dp),
                    horizontalArrangement = Arrangement.SpaceBetween) {
                    CollectionBack(back)
                    if (brand) {
                        val pinned = brandKey in library.pinnedBrands
                        IconButton({ library.pinBrand(brandKey, name) }, Modifier.size(44.dp).actionSurface(pill)) {
                            Icon(if (pinned) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                if (pinned) "Remove from favorites" else "Add to favorites", tint = if (pinned) showColor else sun)
                        }
                    }
                }
            }
        }
        item("caption") {
            Column(Modifier.padding(horizontal = 16.dp)) {
                Text(name, fontSize = 18.sp, color = pageText, fontWeight = FontWeight.Bold)
                Text(query.description(name), Modifier.padding(top = 6.dp, end = 26.dp), color = descriptionColor,
                    fontSize = 15.sp, lineHeight = 20.sp)
            }
        }
        item("controls") {
            BrowseControls(query, types, columns, hideWatched, { type = it }, { order, direction ->
                sort = order
                ascending = direction
            }, { columns = it }, { rating = it }, { mature = it }, { hideWatched = it })
        }
        items(rows, key = { it.first().id }) { row ->
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { title ->
                    key(title.id) {
                        val bounds = remember { mutableStateOf(Rect.Zero) }
                        Poster(title, Modifier.weight(1f).aspectRatio(2f / 3f)
                            .posterBounds(bounds).then(if (library.reduceMotion) Modifier else Modifier.liftable(title.id, lift))
                            .clip(RoundedCornerShape(8.dp)).semantics { contentDescription = title.name }
                            .clickable { if (lift.card == null) onOpen(title, bounds.value) }, RoundedCornerShape(8.dp))
                    }
                }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        item("paging") {
            Box(Modifier.fillMaxWidth().padding(18.dp), contentAlignment = Alignment.Center) {
                when {
                    failed -> TextButton({ batch++ }) { Text("Couldn’t load titles · Retry", color = sun) }
                    busy -> if (titles.isNotEmpty()) CircularProgressIndicator(Modifier.size(22.dp), color = sun, strokeWidth = 2.dp)
                        else Spacer(Modifier.height(22.dp))
                    more && emptyPages >= 3 -> TextButton({ batch++ }) { Text("Look for more titles", color = sun) }
                    more -> LaunchedEffect(Unit) { busy = true; batch++ }
                    visible.isEmpty() -> Text("No matching titles", color = descriptionColor)
                }
            }
        }
    }
}

@Composable
private fun BrowseHero(covers: List<Title>, animate: Boolean, open: OpenTitle) {
    var index by remember(covers) { mutableIntStateOf(0) }
    LaunchedEffect(covers, animate) {
        if (animate && covers.size > 1) while (isActive) {
            delay(7000)
            index = (index + 1) % covers.size
        }
    }
    Crossfade(covers[index], animationSpec = tween(if (animate) 650 else 0), label = "Featured artwork") {
        CompositionLocalProvider(LocalContentColor provides Color.White) { HomeHero(it, open) }
    }
}

private enum class BrowseMenu { Type, Sort, Direction, Filters, Size }

@Composable
private fun BrowseControls(
    query: BrowseQuery, types: List<BrowseType>, columns: Int, hideWatched: Boolean, setType: (BrowseType) -> Unit,
    setSort: (BrowseSort, Boolean) -> Unit, setSize: (Int) -> Unit, setRating: (Int) -> Unit,
    setMature: (Boolean) -> Unit, setUnseen: (Boolean) -> Unit
) {
    var menu by remember { mutableStateOf<BrowseMenu?>(null) }
    var pending by remember { mutableStateOf(query.sort) }
    val close = { menu = null }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        MenuAnchor(menu == BrowseMenu.Type, types.size, close, {
            ControlPill("Show ${query.type.label}", { menu = BrowseMenu.Type }) {
                Icon(query.type.symbol(), null, Modifier.size(16.dp), tint = sun)
            }
        }) {
            types.forEach { type ->
                MenuChoice(type.label, query.type == type, type.symbol(), when (type) {
                    BrowseType.All -> sun
                    BrowseType.Movies -> movieColor
                    BrowseType.Shows -> showColor
                }) { setType(type); close() }
            }
        }
        MenuAnchor(menu == BrowseMenu.Sort || menu == BrowseMenu.Direction, 2, close, {
            ControlPill("Sort by ${query.sort.label}", { menu = BrowseMenu.Sort }) {
                Icon(Icons.Rounded.Tune, null, Modifier.size(14.dp), tint = sun)
                Text(query.sort.label, fontSize = 12.sp, color = sun)
                DirectionArrow(query.ascending)
            }
        }) {
            if (menu == BrowseMenu.Direction) {
                listOf(false, true).forEach { up ->
                    val label = if (pending == BrowseSort.Popular) {
                        if (up) "Least popular" else "Most popular"
                    } else if (up) "Oldest first" else "Newest first"
                    MenuChoice(label, query.sort == pending && query.ascending == up,
                        if (up) Icons.Rounded.NorthEast else Icons.Rounded.SouthEast) { setSort(pending, up); close() }
                }
            } else BrowseSort.entries.forEach { order ->
                MenuChoice(order.label, false,
                    if (order != query.sort) null else if (query.ascending) Icons.Rounded.NorthEast else Icons.Rounded.SouthEast,
                    nested = true) { pending = order; menu = BrowseMenu.Direction }
            }
        }
        val filtered = query.mature || query.rating > 0 || hideWatched
        MenuAnchor(menu == BrowseMenu.Filters, 5, close, {
            ControlPill("Filters", { menu = BrowseMenu.Filters }) {
                Icon(Icons.Rounded.FilterAlt, null, Modifier.size(15.dp), tint = sun)
                Text(if (filtered) "Filters •" else "Filters", fontSize = 12.sp, color = sun)
            }
        }) {
            MenuChoice("Unwatched only", hideWatched, Icons.Rounded.VisibilityOff) { setUnseen(!hideWatched) }
            listOf(7, 8).forEach { score ->
                MenuChoice("Rated $score+ / 10", query.rating == score, Icons.Rounded.Star) {
                    setRating(if (query.rating == score) 0 else score)
                }
            }
            MenuChoice("Include mature", query.mature, Icons.Rounded.Visibility) { setMature(!query.mature) }
            MenuChoice("Reset filters", false, Icons.Rounded.Refresh) { setRating(0); setUnseen(false); setMature(false); close() }
        }
        MenuAnchor(menu == BrowseMenu.Size, 3, close, {
            ControlPill("Grid size", { menu = BrowseMenu.Size }) {
                Icon(gridIcon(columns), null, Modifier.size(16.dp), tint = sun)
            }
        }) {
            listOf(4 to "Compact Grid", 3 to "Medium Grid", 2 to "Large Grid").forEach { (count, label) ->
                MenuChoice(label, columns == count, gridIcon(count)) { setSize(count); close() }
            }
        }
    }
}

private fun BrowseType.symbol() = when (this) {
    BrowseType.All -> Icons.Rounded.Dashboard
    BrowseType.Movies -> Icons.Rounded.Theaters
    BrowseType.Shows -> Icons.Rounded.LiveTv
}

private fun gridIcon(columns: Int) = when (columns) {
    4 -> Icons.Rounded.Apps
    3 -> Icons.Rounded.ViewModule
    else -> Icons.Rounded.GridView
}

@Composable
private fun DirectionArrow(up: Boolean) {
    Icon(if (up) Icons.Rounded.NorthEast else Icons.Rounded.SouthEast, null, Modifier.size(13.dp), tint = sun)
}

@Composable
private fun ControlPill(label: String, click: () -> Unit, content: @Composable RowScope.() -> Unit) {
    Box(Modifier.height(44.dp).semantics { contentDescription = label }.clickable(onClick = click),
        contentAlignment = Alignment.Center) {
        Row(Modifier.actionSurface(pill).border(1.dp, Color.White.copy(.10f), pill)
            .heightIn(min = 26.dp).widthIn(min = 44.dp).padding(horizontal = 11.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically, content = content)
    }
}

@Composable
private fun MenuAnchor(expanded: Boolean, rows: Int, close: () -> Unit, control: @Composable () -> Unit,
    content: @Composable ColumnScope.() -> Unit) {
    var top by remember { mutableFloatStateOf(0f) }
    val height = (rows * 42 + 20).dp
    val above = with(LocalDensity.current) { top > height.toPx() }
    Box(Modifier.onGloballyPositioned { top = it.positionInWindow().y }) {
        control()
        DropdownMenu(expanded, close, offset = DpOffset(0.dp, if (above) -height - 9.dp else 0.dp),
            shape = RoundedCornerShape(32.dp), containerColor = actionColor,
            tonalElevation = 0.dp, shadowElevation = 12.dp, border = BorderStroke(1.dp, Color.White.copy(.1f))) {
            Column(Modifier.width(250.dp).padding(vertical = 2.dp), content = content)
        }
    }
}

@Composable
private fun MenuChoice(label: String, checked: Boolean, icon: ImageVector?, tint: Color = sun,
    nested: Boolean = false, choose: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = choose).heightIn(min = 42.dp).padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(26.dp), contentAlignment = Alignment.CenterStart) {
            if (checked) Icon(Icons.Rounded.Check, "Selected", Modifier.size(16.dp), tint = Color.White)
        }
        if (icon != null) {
            Icon(icon, null, Modifier.size(22.dp), tint = tint)
            Spacer(Modifier.width(12.dp))
        }
        Text(label, Modifier.weight(1f), fontSize = 17.sp, color = Color.White)
        if (nested) Icon(Icons.Rounded.ChevronRight, null, Modifier.size(20.dp), tint = Color.White)
    }
}
