package com.chandradev.interval

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

// Only take downward drag left over at the top edge. Horizontal rails and ordinary
// scroll/fling consumption are left to the list and the navigation dock.
internal fun resistedPull(current: Float, delta: Float, limit: Float): Float {
    if (limit <= 0f) return 0f
    return (current + delta * .48f * (1f - current / limit)).coerceIn(0f, limit)
}

private class PullReturn(val limit: Float, val scope: CoroutineScope) : NestedScrollConnection {
    var offset by mutableFloatStateOf(0f)
    private var rebound: Job? = null

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if (source != NestedScrollSource.UserInput || offset <= 0f || available.y >= 0f) return Offset.Zero
        rebound?.cancel()
        val change = maxOf(-offset, available.y)
        offset += change
        return Offset(0f, change)
    }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (source != NestedScrollSource.UserInput || available.y <= 0f) return Offset.Zero
        rebound?.cancel()
        offset = resistedPull(offset, available.y, limit)
        return Offset(0f, available.y)
    }

    override suspend fun onPreFling(available: Velocity): Velocity {
        settle()
        return Velocity.Zero
    }

    fun settle() {
        if (offset <= 0f || rebound?.isActive == true) return
        rebound = scope.launch {
            animate(offset, 0f, animationSpec = spring(dampingRatio = .86f, stiffness = 245f)) { v, _ ->
                offset = v.coerceAtLeast(0f)
            }
        }
    }
}

internal fun Modifier.pullReturn(reduced: Boolean, edge: Color = Color.Transparent): Modifier =
    if (reduced) this else composed {
        val scope = rememberCoroutineScope()
        val limit = with(LocalDensity.current) { 180.dp.toPx() }
        val pull = remember(scope, limit) { PullReturn(limit, scope) }
        clipToBounds().drawBehind {
            if (edge != Color.Transparent && pull.offset > 0f) drawRect(edge, size = Size(size.width, pull.offset + 1f))
        }.pointerInput(pull) {
            // Also settle cancelled drags that never generate a fling.
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent()
                    if (event.changes.none { it.pressed }) pull.settle()
                }
            }
        }.nestedScroll(pull).graphicsLayer { translationY = pull.offset }
    }
