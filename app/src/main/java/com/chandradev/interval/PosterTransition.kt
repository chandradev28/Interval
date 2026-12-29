package com.chandradev.interval

import androidx.compose.animation.*
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.dp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.toSize

internal typealias OpenTitle = (Title, Rect) -> Unit

internal fun Modifier.posterBounds(target: MutableState<Rect>) = onGloballyPositioned {
    target.value = Rect(it.positionInRoot(), it.size.toSize())
}

// Match the reference's fast pickup, soft landing and quicker reverse.
internal val LocalDetailProgress = compositionLocalOf<State<Float>?> { null }
private val expandCurve = CubicBezierEasing(.18f, .82f, .22f, 1f)
private val returnCurve = CubicBezierEasing(.24f, .76f, .23f, 1f)

internal data class CardFrame(val scale: Float, val x: Float, val y: Float, val insetX: Float, val insetY: Float)

// Crop the full page to the tapped rect, including wide landscape cards. Never stretch text or art.
internal fun cardFrame(origin: Rect, width: Float, height: Float, progress: Float): CardFrame {
    val left = 1f - progress.coerceIn(0f, 1f)
    if (origin.isEmpty || width <= 0f || height <= 0f || left == 0f) return CardFrame(1f, 0f, 0f, 0f, 0f)
    val start = maxOf(origin.width / width, origin.height / height)
    val scale = start * left + (1f - left)
    return CardFrame(scale, (origin.center.x - width / 2) * left, (origin.center.y - height / 2) * left,
        (width * start - origin.width).coerceAtLeast(0f) * left / (2 * scale),
        (height * start - origin.height).coerceAtLeast(0f) * left / (2 * scale))
}

@Composable
internal fun PosterTransition(
    id: String?, bounds: Rect, library: Library, dismiss: () -> Unit, navigate: (Section) -> Unit
) {
    AnimatedVisibility(visible = id != null, enter = EnterTransition.None, exit = ExitTransition.None) {
        // Retain the final non-null selection through exit, including an interrupted close.
        val last = remember { mutableStateOf(id) }
        if (id != null) SideEffect { last.value = id }
        val selection = id ?: last.value
        val title = remember(selection) { library.find(selection) }
        if (title != null) key(selection) {
            val origin = remember { bounds }
            DetailMotion(title, origin, library) { Details(title, library, dismiss, navigate) }
        }
    }
}

@Composable
internal fun AnimatedVisibilityScope.DetailMotion(
    title: Title?, origin: Rect, library: Library, opening: Boolean = true, closing: Boolean = true,
    content: @Composable () -> Unit
) {
    val reduce = library.reduceMotion
    val anchored = !reduce && !origin.isEmpty
    val amount = transition.animateFloat(transitionSpec = {
        when {
            reduce -> tween(0)
            targetState == EnterExitState.Visible -> tween(385, easing = expandCurve)
            else -> tween(295, easing = returnCurve)
        }
    }, label = "Poster to details") { state ->
        when (state) {
            EnterExitState.PreEnter -> if (opening) 0f else 1f
            EnterExitState.PostExit -> if (closing) 0f else 1f
            EnterExitState.Visible -> 1f
        }
    }
    val corner = library.posterRadius
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.matchParentSize().graphicsLayer { alpha = amount.value * .28f }.background(Color.Black))
        Box(Modifier.fillMaxSize().graphicsLayer {
            val progress = amount.value
            if (anchored) {
                val frame = cardFrame(origin, size.width, size.height, progress)
                scaleX = frame.scale
                scaleY = frame.scale
                translationX = frame.x
                translationY = frame.y
                clip = progress < 1f
                if (clip) {
                    val radius = (minOf(corner.dp.toPx(), minOf(origin.width, origin.height) / 2f) + 12.dp.toPx() * progress) * (1f - progress) / frame.scale
                    shape = GenericShape { area, _ ->
                        addRoundRect(RoundRect(Rect(frame.insetX, frame.insetY,
                            area.width - frame.insetX, area.height - frame.insetY), CornerRadius(radius)))
                    }
                }
            } else {
                alpha = progress
                translationY = if (reduce) 0f else 20.dp.toPx() * (1f - progress)
            }
        }) {
            val parent = LocalDetailProgress.current
            val reveal = if (parent == null) amount else remember(parent, amount) {
                derivedStateOf { minOf(parent.value, amount.value) }
            }
            CompositionLocalProvider(LocalDetailProgress provides reveal) { content() }
            // Keep the thumbnail over the first frames while detail artwork decodes.
            if (anchored && title != null && (origin.height > origin.width || library.posters.landscape) &&
                remember { derivedStateOf { amount.value < .55f } }.value) {
                Poster(title, Modifier.align(Alignment.Center).fillMaxWidth()
                    .aspectRatio(origin.width / origin.height).graphicsLayer {
                        alpha = ((.55f - amount.value) / .42f).coerceIn(0f, 1f)
                    })
            }
        }
        if (transition.currentState != transition.targetState) {
            // Don't hand a second tap through to the list or dock mid-transition.
            Box(Modifier.matchParentSize().pointerInput(Unit) {
                awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } }
            })
        }
    }
}
