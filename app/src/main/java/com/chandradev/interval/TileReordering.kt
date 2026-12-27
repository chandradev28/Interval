package com.chandradev.interval

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch

// Measure each row independently so wrapped labels and large text can share a list.
internal class TileSlots(val from: Int, heights: IntArray, private val firstMovable: Int = 0) {
    private val height = heights[from]
    private val positions = IntArray(heights.size)
    init {
        for (i in from + 1..heights.lastIndex) positions[i] = positions[i - 1] + heights[i]
        for (i in from - 1 downTo 0) positions[i] = positions[i + 1] - heights[i]
    }
    fun clamp(distance: Float) = distance.coerceIn(positions[firstMovable].toFloat(), positions.last().toFloat())
    fun nearest(distance: Float) = (firstMovable..positions.lastIndex).minBy { kotlin.math.abs(positions[it] - distance) }
    fun shift(index: Int, to: Int): Float = when {
        index == from -> positions[to].toFloat()
        index in (from + 1)..to -> -height.toFloat()
        index in to until from -> height.toFloat()
        else -> 0f
    }
}

private class TileDrag(val slots: TileSlots, val start: Float) {
    var finger by mutableFloatStateOf(start)
    var distance by mutableFloatStateOf(0f)
    var target by mutableIntStateOf(slots.from)
    var settling by mutableStateOf(false)
    private var scrolled = 0f

    fun update(delta: Float = 0f, consumed: Float = 0f) {
        finger += delta
        scrolled += consumed
        distance = slots.clamp(finger - start + scrolled)
        target = slots.nearest(distance)
    }
}

@Composable
internal fun ReorderTiles(label: String, rows: List<Tile>, scroll: ScrollState, viewportY: Float, library: Library) {
    SortableRows(label, rows, scroll, viewportY, library,
        firstMovable = if (rows.firstOrNull() == Tile.Personal) 1 else 0,
        name = { it.label },
        color = { when (it.media) { true -> showColor; false -> movieColor; null -> sun } },
        reorder = { tile, step -> library.setContentChoices(library.content.move(tile, step)) }
    ) { tile, busy, duration, tint ->
        val icon = when (tile) {
            Tile.Personal -> Icons.Rounded.Psychology
            Tile.Guide -> Icons.Rounded.CalendarMonth
            else -> tile.directory?.icon ?: if (tile.media == true) Icons.Rounded.LiveTv else Icons.Rounded.Theaters
        }
        val inherited = tile !in mediaTiles && tile.media != null && tile.media !in library.content.kinds
        val enabled = tile !in library.content.hidden && !inherited
        Row(Modifier.weight(1f).toggleable(enabled, enabled = !inherited && !busy,
            role = Role.Switch) { library.setContentChoices(library.content.toggle(tile)) }
            .heightIn(min = 52.dp).padding(start = 15.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, Modifier.size(25.dp), tint = tint)
            Text(tile.label, Modifier.weight(1f).padding(start = 12.dp, end = 6.dp),
                color = if (inherited) pageMuted else pageText, fontSize = 17.sp, lineHeight = 22.sp)
            PreferenceSwitch(enabled, duration, tint)
        }
    }
}

@Composable
internal fun <T : Any> SortableRows(label: String, rows: List<T>, scroll: ScrollState, viewportY: Float,
    library: Library, name: (T) -> String, color: @Composable (T) -> androidx.compose.ui.graphics.Color,
    reorder: (T, Int) -> Unit, firstMovable: Int = 0,
    content: @Composable RowScope.(T, Boolean, Int, androidx.compose.ui.graphics.Color) -> Unit) {
    val heights = remember { mutableMapOf<T, Int>() }
    val drag = remember(rows) { mutableStateOf<TileDrag?>(null) }
    val haptic = LocalHapticFeedback.current
    val duration = if (library.reduceMotion) 0 else 170
    val edge = with(LocalDensity.current) { 64.dp.toPx() }
    val currentTop by rememberUpdatedState(viewportY)
    val active = drag.value
    LaunchedEffect(active, active?.target) {
        if (active != null && !active.settling) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }
    LaunchedEffect(active, edge) {
        if (active == null) return@LaunchedEffect
        var previous = withFrameNanos { it }
        while (!active.settling) {
            val now = withFrameNanos { it }
            val seconds = (now - previous).coerceAtMost(48_000_000L) / 1_000_000_000f
            previous = now
            val speed = when {
                active.finger < edge -> (active.finger - edge).coerceAtLeast(-edge)
                active.finger > scroll.viewportSize - edge -> (active.finger - scroll.viewportSize + edge).coerceAtMost(edge)
                else -> 0f
            }
            if (speed != 0f && !active.settling) {
                active.update(consumed = scroll.dispatchRawDelta(speed * 9f * seconds))
            }
        }
    }
    Text(label, Modifier.padding(start = 20.dp, top = 13.dp, bottom = 12.dp),
        fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = pageMuted)
    // Keep the gesture owner composed, including when its original position scrolls offscreen.
    val panel = RoundedCornerShape(26.dp)
    val liquid = LocalLiquidGlass.current
    Box(Modifier.fillMaxWidth()) {
        if (liquid) Box(Modifier.matchParentSize().actionSurface(panel, cardColor))
        else Box(Modifier.matchParentSize().background(cardColor, panel))
        TileRows(rows, drag, duration, heights, name, color, reorder, firstMovable, content) { currentTop }
    }
}

@Composable
private fun <T : Any> TileRows(rows: List<T>, drag: MutableState<TileDrag?>, duration: Int,
    heights: MutableMap<T, Int>, name: (T) -> String, color: @Composable (T) -> androidx.compose.ui.graphics.Color,
    reorder: (T, Int) -> Unit, firstMovable: Int,
    content: @Composable RowScope.(T, Boolean, Int, androidx.compose.ui.graphics.Color) -> Unit,
    viewportTop: () -> Float) {
    val active = drag.value
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxWidth()) {
        rows.forEachIndexed { index, tile ->
            key(tile) {
                val tint = color(tile)
                val moving = active?.slots?.from == index
                val lift by animateFloatAsState(if (moving && active?.settling == false) 1f else 0f,
                    tween(duration), label = "Tile lift")
                val shift by animateFloatAsState(if (active == null || moving) 0f else active.slots.shift(index, active.target),
                    tween(duration), label = "Make room")
                val shape = if (moving) RoundedCornerShape(19.dp) else RoundedCornerShape(
                    if (index == 0) 26.dp else 0.dp, if (index == 0) 26.dp else 0.dp,
                    if (index == rows.lastIndex) 26.dp else 0.dp, if (index == rows.lastIndex) 26.dp else 0.dp)
                val handleY = remember { mutableFloatStateOf(0f) }
                fun move(step: Int): Boolean {
                    reorder(tile, step)
                    return true
                }
                Box(Modifier.fillMaxWidth().onSizeChanged { heights[tile] = it.height }
                    .zIndex(if (moving) 1f else 0f).graphicsLayer {
                        translationY = when { active == null -> 0f; moving -> active.distance; else -> shift }
                        scaleX = 1f + .025f * lift
                        scaleY = 1f + .04f * lift
                        shadowElevation = 13.dp.toPx() * lift
                        this.shape = shape
                    }.clip(shape).background(cardColor.copy(if (moving) 1f else 0f))
                    .background(tint.copy(if (moving) .15f else 0f))) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        content(tile, active != null, duration, tint)
                        if (index < firstMovable) {
                            Box(Modifier.size(48.dp, 52.dp), contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.PushPin, "Pinned at the top", Modifier.size(19.dp), tint = pageMuted)
                            }
                        } else Box(Modifier.size(48.dp, 52.dp).onGloballyPositioned { handleY.floatValue = it.positionInRoot().y }
                            .semantics {
                                contentDescription = "Reorder ${name(tile)}"
                                stateDescription = "${index + 1} of ${rows.size}"
                                customActions = buildList {
                                    if (index > firstMovable) add(CustomAccessibilityAction("Move up") { move(-1) })
                                    if (index < rows.lastIndex) add(CustomAccessibilityAction("Move down") { move(1) })
                                }
                            }.pointerInput(rows, index, duration) {
                                detectVerticalDragGestures(
                                    onDragStart = { point ->
                                        val sizes = IntArray(rows.size) { heights[rows[it]] ?: 0 }
                                        if (drag.value == null && sizes.all { it > 0 }) {
                                            drag.value = TileDrag(TileSlots(index, sizes, firstMovable), handleY.floatValue + point.y - viewportTop())
                                        }
                                    },
                                    onDragCancel = { if (drag.value?.slots?.from == index) drag.value = null },
                                    onDragEnd = {
                                        val d = drag.value
                                        if (d != null && d.slots.from == index && !d.settling) {
                                            d.settling = true
                                            scope.launch(start = CoroutineStart.UNDISPATCHED) {
                                                try {
                                                    val end = d.slots.shift(index, d.target)
                                                    if (duration > 0) animate(d.distance, end, animationSpec = tween(duration)) { value, _ ->
                                                        d.distance = value
                                                    }
                                                } finally {
                                                    // A completed drop survives leaving during the settling animation.
                                                    if (drag.value === d) {
                                                        if (index != d.target) move(d.target - index)
                                                        drag.value = null
                                                    }
                                                }
                                            }
                                        }
                                    }
                                ) { change, delta ->
                                    change.consume()
                                    drag.value?.takeIf { it.slots.from == index && !it.settling }?.update(delta)
                                }
                            }, contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.Menu, null, Modifier.size(24.dp), tint = if (moving) tint else accentText)
                        }
                    }
                    if (index < rows.lastIndex && !moving) Box(Modifier.align(Alignment.BottomCenter)) { SettingsDivider(52) }
                }
            }
        }
    }
}
