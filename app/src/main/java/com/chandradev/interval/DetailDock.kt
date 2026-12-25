package com.chandradev.interval

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

internal val sun: Color @Composable get() = LocalAccent.current
internal val libraryShortcuts = listOf(Section.Watchlist, Section.Downloads, Section.Watched, Section.Favorites, Section.Calendar, Section.Explore)
private val graphite = Color(0xff202020)

@Composable
private fun Modifier.dockSurface() = if (LocalLiquidGlass.current) clip(pill).border(1.dp, glassRim, pill)
    else clip(pill).background(graphite)
        .border(1.dp, Brush.verticalGradient(listOf(Color(0xff474747), Color(0xff292929), Color(0xff393939))), pill)

// Observe consumed motion, including flings and horizontal rails, without taking any scroll distance.
internal class DockScroll : NestedScrollConnection {
    val movement = Channel<Unit>(Channel.CONFLATED)
    var settingsScroll: androidx.compose.foundation.ScrollState? = null
    var homeList: LazyListState? = null
    var editSearch: (() -> Unit)? = null
    var searchActive by mutableStateOf(false)

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (consumed != Offset.Zero) movement.trySend(Unit)
        return Offset.Zero
    }
}

internal val LocalDockScroll = staticCompositionLocalOf { DockScroll() }

@Composable
internal fun BoxScope.IntervalDock(
    scroll: DockScroll, library: Library, navigate: (Section) -> Unit,
    section: Section? = null, showSearch: Boolean = true,
    pageIcon: ImageVector? = null, pageLabel: String? = null, pageAction: (() -> Unit)? = null,
    backdrop: DockBackdrop? = null
) {
    val keyboardOpen = WindowInsets.ime.asPaddingValues().calculateBottomPadding() > 0.dp
    var compact by remember(scroll) { mutableStateOf(false) }
    LaunchedEffect(scroll) {
        for (event in scroll.movement) {
            compact = true
            while (withTimeoutOrNull(480L) { scroll.movement.receive() } != null) {
                // Keep the dock compact through the last frame of a fling.
            }
            compact = false
        }
    }
    if (keyboardOpen || (section == Section.Search && scroll.searchActive)) return
    val scope = rememberCoroutineScope()
    val home: () -> Unit = {
        val list = scroll.homeList
        if (section == Section.Home && list != null) {
            scope.launch { list.animateScrollToItem(0) }
        } else navigate(Section.Home)
    }
    val search: () -> Unit = {
        val edit = scroll.editSearch
        if (section == Section.Search && edit != null) edit()
        else navigate(Section.Search)
    }
    var menu by remember { mutableStateOf(false) }
    var stats by remember { mutableStateOf(false) }
    val guide = section == Section.Guide && !library.misc.keepTabs
    val compactLabel = pageLabel ?: when (section) {
        Section.Profile -> "Profile"
        Section.Settings -> "Settings"
        Section.Search -> "Search"
        Section.Calendar -> "Calendar"
        Section.Guide -> "Profile"
        Section.FullLibrary, Section.Downloads, Section.Watchlist, Section.Watched, Section.Favorites, Section.Explore, Section.Upcoming -> "Library"
        Section.Directory -> "Browse"
        else -> "Home"
    }
    val compactIcon = pageIcon ?: when (compactLabel) {
        "Search" -> Icons.Rounded.Search
        "Settings" -> Icons.Rounded.Settings
        "Calendar" -> Icons.Rounded.CalendarMonth
        "Browse" -> Icons.Rounded.GridView
        else -> null
    }
    val currentPage: () -> Unit = pageAction ?: {
        val list = scroll.homeList
        val settings = scroll.settingsScroll
        when {
            guide -> navigate(Section.Profile)
            compactLabel == "Search" -> search()
            compactLabel == "Settings" && settings != null -> { scope.launch { settings.animateScrollTo(0) } }
            section == Section.FullLibrary -> menu = true
            compactLabel == "Library" -> navigate(Section.FullLibrary)
            compactLabel == "Home" -> home()
            list != null -> { scope.launch { list.animateScrollToItem(0) } }
            compactLabel == "Profile" -> navigate(Section.Profile)
            else -> compact = false
        }
        Unit
    }
    val animatedCollapse by animateFloatAsState(
        if (compact && !menu && !library.misc.keepTabs) 1f else 0f,
        animationSpec = tween(if (library.reduceMotion) 0 else if (compact) 440 else 560),
        label = "Compact navigation"
    )
    val collapse = if (guide) 1f else animatedCollapse
    BoxWithConstraints(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 9.dp)
        .widthIn(max = 480.dp).fillMaxWidth().padding(horizontal = if (guide) 28.dp else 20.dp)) {
        val diameter = if (guide) 48.dp else (maxWidth * .194f).coerceIn(54.dp, 72.dp)
        val fullWidth = maxWidth - diameter - 8.dp
        val button = diameter * .79f
        if (showSearch && collapse < .5f) Box(Modifier.align(Alignment.TopEnd)
            .graphicsLayer { alpha = 1f - collapse * 2f }.padding(end = (diameter - button) / 2)
            .size(button).dockSurface().clickable(role = Role.Button, onClick = search),
            contentAlignment = Alignment.Center) {
            DockGlass(backdrop)
            val tint = if (section == Section.Search) sun else Color.White
            Canvas(Modifier.size(button * .42f).semantics { contentDescription = "Search" }) {
                val w = size.width
                drawCircle(tint, w * .305f, Offset(w * .37f, w * .37f), style = Stroke(w * .12f))
                drawLine(tint, Offset(w * .59f, w * .59f), Offset(w * .93f, w * .93f), w * .12f, StrokeCap.Round)
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = if (showSearch && !guide) button + 11.dp else 0.dp),
            horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(lerp(fullWidth, diameter, collapse)).height(diameter).dockSurface(),
                contentAlignment = Alignment.CenterStart) {
                DockGlass(backdrop)
                if (collapse < .5f) {
                    Row(Modifier.wrapContentWidth(Alignment.Start, unbounded = true).width(fullWidth)
                        .graphicsLayer { alpha = 1f - collapse * 2f }
                        .padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        DockItem("Home", action = home)
                        Box(Modifier.weight(1f)) {
                            Row {
                                DockItem("Library", active = section == Section.FullLibrary) {
                                    if (section == Section.FullLibrary) menu = true else navigate(Section.FullLibrary)
                                }
                            }
                            LibraryMenu(menu, { menu = false }, navigate)
                        }
                        DockItem("Statistics", 1.22f) { stats = true }
                        DockItem("Profile", 1.04f) { navigate(Section.Profile) }
                    }
                } else {
                    Box(Modifier.fillMaxSize().clickable(role = Role.Button, onClick = currentPage)
                        .semantics { contentDescription = compactLabel }.graphicsLayer { alpha = collapse * 2f - 1f },
                        contentAlignment = Alignment.Center) {
                        if (compactIcon != null) Icon(compactIcon, null, Modifier.size(28.dp), tint = sun)
                        else DockGlyph(compactLabel, if (guide) Color.White else sun)
                    }
                }
            }
            Box(Modifier.size(diameter).dockSurface().clickable(role = Role.Button) {
                val list = scroll.homeList
                if (section == Section.Spotlight && list != null) scope.launch { list.animateScrollToItem(0) }
                else navigate(Section.Spotlight)
            }.semantics { contentDescription = "Discover" }, contentAlignment = Alignment.Center) {
                DockGlass(backdrop)
                val goggles = if (section == Section.FullLibrary || collapse >= .5f && section != Section.Spotlight && !guide) Color.White else sun
                Canvas(Modifier.size(diameter * if (guide) .60f else .48f)) {
                    scale(size.width / 32f, pivot = Offset.Zero) {
                        for (x in listOf(7.5f, 24.5f)) {
                            val inner = if (x < 16f) x + 1f else x - 1f
                            drawRoundRect(goggles, Offset(inner - 3f, 4f), Size(6f, 4f), CornerRadius(1.8f))
                            drawRoundRect(goggles, Offset(inner - 4.5f, 9f), Size(9f, 10f), CornerRadius(2f))
                            drawCircle(goggles, 7.5f, Offset(x, 20.5f))
                            drawCircle(graphite, 4.6f, Offset(x, 20.5f))
                        }
                        drawLine(goggles, Offset(11f, 15f), Offset(21f, 15f), 4f)
                    }
                }
            }
        }
    }
    if (stats) {
        val series = library.titles.count { it.series && it.id in library.watched }
        val films = library.titles.count { !it.series && it.id in library.watched }
        ActionSheet(onDismissRequest = { stats = false }, title = { Text("Statistics") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    listOf("Movies watched" to films, "Shows completed" to series,
                        "Watchlist" to library.saved.size, "Favorites" to library.favorites.size
                    ).forEach { (name, count) ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Text(name, Modifier.weight(1f), fontSize = 15.sp)
                            Text(count.toString(), color = sun, fontSize = 20.sp)
                        }
                    }
                }
            }, confirmButton = { GlassButton({ stats = false }) { Text("Done") } })
    }

}

@Composable
private fun LibraryMenu(open: Boolean, close: () -> Unit, navigate: (Section) -> Unit) {
    ActionMenu(open, close) {
        libraryShortcuts.forEach { section ->
            val icon = when (section) {
                Section.Downloads -> Icons.Rounded.Download
                Section.Watchlist -> Icons.Rounded.BookmarkBorder
                Section.Watched -> Icons.Rounded.CheckCircleOutline
                Section.Favorites -> Icons.Rounded.FavoriteBorder
                Section.Calendar -> Icons.Rounded.CalendarMonth
                else -> Icons.Rounded.Explore
            }
            ActionItem(icon, section.label, onClick = {
                close()
                navigate(section)
            })
        }
    }
}

@Composable
private fun RowScope.DockItem(label: String, weight: Float = 1f, active: Boolean = false, action: () -> Unit) {
    val tint = if (active) sun else Color.White
    Column(Modifier.weight(weight).fillMaxHeight().padding(vertical = 3.dp).clip(pill)
        .background(if (active) Color.Black.copy(.72f) else Color.Transparent).clickable(role = Role.Button, onClick = action),
        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        DockGlyph(label, tint)
        Text(label, color = tint, fontSize = 10.sp, lineHeight = 13.sp, fontWeight = FontWeight.Medium,
            maxLines = 1, softWrap = false)
    }
}

@Composable
private fun DockGlyph(label: String, tint: Color = Color.White) {
    Canvas(Modifier.size(29.dp).clipToBounds()) {
        val white = tint
        scale(size.width / 32f, pivot = Offset.Zero) {
            when (label) {
                "Home" -> {
                    for ((x, y) in listOf(9f to 8f, 13f to 5f, 19f to 5f, 23f to 8f, 16f to 8f))
                        drawCircle(white, 4.1f, Offset(x,y))
                    drawRoundRect(white, Offset(5.5f, 13f), Size(21f, 2f), CornerRadius(1f))
                    drawPath(Path().apply {
                        moveTo(6f,16f); lineTo(26f,16f); lineTo(23.5f,29f)
                        quadraticTo(23f,31f,21f,31f); lineTo(11f,31f); quadraticTo(9f,31f,8.5f,29f); close()
                    }, white)
                    for (x in listOf(11f,21f)) drawLine(graphite, Offset(x,16f), Offset(16f+(x-16f)*.68f,31f),1.1f)
                }
                "Library" -> {
                    for (x in listOf(5f,16f,27f)) {
                        drawLine(white, Offset(x, if (x == 16f) 4f else 6f),
                            Offset(16f + (x-16f)*.72f,14f),7.5f,StrokeCap.Round)
                    }
                    drawRoundRect(graphite, Offset(0f,12f), Size(32f,19f), CornerRadius(4f))
                    drawRoundRect(white, Offset(1f,14f), Size(30f,16f), CornerRadius(4f))
                    drawLine(graphite, Offset(6f,23f), Offset(26f,23f),1.2f)
                    drawCircle(graphite,2.6f,Offset(18f,23f)); drawCircle(white,1.8f,Offset(18f,23f))
                }
                "Statistics" -> {
                    drawCircle(white, 13f, Offset(16f, 16f))
                    drawLine(graphite,Offset(16f,2f),Offset(16f,30f),2f)
                    drawLine(graphite,Offset(16f,16f),Offset(30f,16f),2f)
                }
                "Profile" -> {
                    drawCircle(white, 11.8f, Offset(16f, 16f), style = Stroke(2.2f))
                    drawCircle(white,4.5f,Offset(16f,13f))
                    drawOval(white,Offset(8f,20f),Size(16f,8f))
                }
            }
        }
    }
}
