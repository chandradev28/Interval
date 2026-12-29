package com.chandradev.interval

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.unit.Dp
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
private val dockCurve = CubicBezierEasing(.23f, .84f, .24f, 1f)
internal fun dockDiameter(width: Dp) = (width * .194f).coerceIn(54.dp, 72.dp)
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
            while (withTimeoutOrNull(620L) { scroll.movement.receive() } != null) {
                // Keep the dock compact through the last frame of a fling.
            }
            compact = false
        }
    }
    val editing = section == Section.Search && scroll.searchActive
    val reduced = library.reduceMotion
    val dockReveal = animateFloatAsState(if (keyboardOpen) 0f else 1f,
        tween(if (reduced) 0 else if (keyboardOpen) 115 else 230, easing = dockCurve), label = "Keyboard dock")
    if (keyboardOpen && dockReveal.value == 0f) return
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
    val guide = section == Section.Guide && !library.misc.keepTabs
    val compactLabel = pageLabel ?: when (section) {
        Section.Statistics -> "Statistics"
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
        animationSpec = tween(if (reduced) 0 else if (compact) 295 else 380, easing = dockCurve),
        label = "Compact navigation"
    )
    val collapse = if (guide) 1f else animatedCollapse
    val detailProgress = LocalDetailProgress.current
    BoxWithConstraints(Modifier.align(Alignment.BottomCenter).graphicsLayer {
        val reveal = dockReveal.value
        alpha = reveal * (((detailProgress?.value ?: 1f) - .72f) / .28f).coerceIn(0f, 1f)
        translationY = (1f - reveal) * 24.dp.toPx()
    }.navigationBarsPadding().padding(bottom = 9.dp)
        .widthIn(max = 480.dp).fillMaxWidth().padding(horizontal = if (guide) 28.dp else 20.dp)) {
        val diameter = if (guide) 48.dp else dockDiameter(maxWidth)
        val fullWidth = maxWidth - diameter - 8.dp
        val button = diameter * .79f
        if (showSearch && !editing && collapse < .82f) Box(Modifier.align(Alignment.TopEnd)
            .graphicsLayer {
                alpha = (1f - collapse / .82f).coerceIn(0f, 1f)
                scaleX = 1f - collapse * .34f
                scaleY = scaleX
                translationY = collapse * button.toPx() * .72f
            }.padding(end = (diameter - button) / 2)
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
                val selected = when (section) {
                    Section.Home -> 0
                    Section.FullLibrary -> 1
                    Section.Statistics -> 2
                    Section.Profile -> 3
                    else -> if (section != null && section in libraryShortcuts) 1 else -1
                }
                if (collapse < .78f) {
                    val tabWidth = (fullWidth - 20.dp) / 4.26f
                    val tabIndex = remember { mutableIntStateOf(selected.coerceAtLeast(0)) }
                    SideEffect { if (selected >= 0) tabIndex.intValue = selected }
                    val offset by animateFloatAsState(when (tabIndex.intValue) {
                        1 -> 1f; 2 -> 2f; 3 -> 3.22f; else -> 0f
                    }, tween(if (reduced) 0 else 280, easing = dockCurve), label = "Selected tab position")
                    val span by animateFloatAsState(when (tabIndex.intValue) {
                        2 -> 1.22f; 3 -> 1.04f; else -> 1f
                    }, tween(if (reduced) 0 else 250), label = "Selected tab width")
                    val highlight by animateFloatAsState(if (selected < 0) 0f else 1f,
                        tween(if (reduced) 0 else 170), label = "Tab highlight")
                    Box(Modifier.wrapContentWidth(Alignment.Start, unbounded = true).width(fullWidth)
                        .fillMaxHeight().graphicsLayer {
                            alpha = (1f - collapse / .78f).coerceIn(0f, 1f)
                            transformOrigin = TransformOrigin(0f, .5f)
                            scaleX = 1f - collapse * .36f
                            scaleY = 1f - collapse * .22f
                        }.padding(horizontal = 10.dp)) {
                        Box(Modifier.offset(x = tabWidth * offset).width(tabWidth * span).fillMaxHeight()
                            .padding(vertical = 3.dp).background(Color.Black.copy(.72f * highlight), pill))
                        Row(Modifier.fillMaxSize()) {
                            DockItem("Home", active = selected == 0, reduced = reduced, action = home)
                            Box(Modifier.weight(1f)) {
                                Row {
                                    DockItem("Library", active = selected == 1, reduced = reduced) {
                                        if (section == Section.FullLibrary) menu = true else navigate(Section.FullLibrary)
                                    }
                                }
                                LibraryMenu(menu, { menu = false }, navigate)
                            }
                            DockItem("Statistics", 1.22f, selected == 2, reduced) { navigate(Section.Statistics) }
                            DockItem("Profile", 1.04f, selected == 3, reduced) { navigate(Section.Profile) }
                        }
                    }
                }
                if (collapse > .36f) {
                    Box(Modifier.size(diameter).clickable(role = Role.Button, onClick = currentPage)
                        .semantics { contentDescription = compactLabel }.graphicsLayer {
                            alpha = ((collapse - .36f) / .64f).coerceIn(0f, 1f)
                            scaleX = .68f + .32f * alpha
                            scaleY = scaleX
                        }, contentAlignment = Alignment.Center) {
                        val tint = if (guide || section == Section.Spotlight) Color.White else sun
                        if (compactIcon != null) Icon(compactIcon, null, Modifier.size(28.dp), tint = tint)
                        else DockGlyph(compactLabel, tint)
                    }
                }
            }
            Box(Modifier.size(diameter).dockSurface().clickable(role = Role.Button) {
                val list = scroll.homeList
                if (section == Section.Spotlight && list != null) scope.launch { list.animateScrollToItem(0) }
                else navigate(Section.Spotlight)
            }.semantics { contentDescription = "Discover" }, contentAlignment = Alignment.Center) {
                DockGlass(backdrop)
                val goggles by animateColorAsState(if (section == Section.Spotlight || section == null || guide ||
                    section == Section.Directory || section == Section.Search) sun else Color.White,
                    tween(if (reduced) 0 else 180), label = "Discover tint")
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
private fun RowScope.DockItem(label: String, weight: Float = 1f, active: Boolean, reduced: Boolean, action: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val pop by animateFloatAsState(if (pressed && !reduced) .86f else 1f,
        tween(if (reduced) 0 else if (pressed) 85 else 205, easing = dockCurve), label = "Tab press")
    val tint by animateColorAsState(if (active) sun else Color.White, tween(if (reduced) 0 else 155), label = "Tab color")
    Column(Modifier.weight(weight).fillMaxHeight().padding(vertical = 3.dp).clip(pill)
        .graphicsLayer { scaleX = pop; scaleY = pop }
        .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = action),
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
