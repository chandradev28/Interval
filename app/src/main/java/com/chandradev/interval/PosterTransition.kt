package com.chandradev.interval

import androidx.compose.animation.*
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.spring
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
import androidx.compose.ui.unit.toSize

internal typealias OpenTitle = (Title, Rect) -> Unit

internal fun Modifier.posterBounds(target: MutableState<Rect>) = onGloballyPositioned {
    target.value = Rect(it.positionInRoot(), it.size.toSize())
}

// The two layouts share one coordinate system. Scale uniformly so the artwork never stretches.
@Composable
internal fun PosterTransition(
    id: String?, bounds: Rect, library: Library, dismiss: () -> Unit, navigate: (Section) -> Unit
) {
    val reduce = library.reduceMotion || bounds.isEmpty
    AnimatedVisibility(visible = id != null,
        enter = if (reduce) fadeIn(tween(120)) else EnterTransition.None,
        exit = if (reduce) fadeOut(tween(100)) else ExitTransition.None
    ) {
        val title = remember { library.find(id) } ?: return@AnimatedVisibility
        val amount by transition.animateFloat(
            transitionSpec = {
                if (reduce) tween(100)
                else if (targetState == EnterExitState.Visible) spring(dampingRatio = .74f, stiffness = 245f)
                else tween(240)
            }, label = "Expand tapped poster"
        ) { if (it == EnterExitState.Visible) 1f else 0f }
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val origin = remember { bounds }
            val animate = !reduce && !origin.isEmpty
            val posterRatio = if (animate) origin.height / origin.width else 1f
            val previewHeight = maxWidth * posterRatio
            Box(Modifier.fillMaxSize().graphicsLayer { alpha = amount.coerceIn(0f, 1f) }
                .background(Color.Black.copy(.55f)))
            Box(Modifier.fillMaxSize().graphicsLayer {
                if (animate) {
                    val startScale = origin.width / size.width
                    val remaining = (1f - amount).coerceIn(0f, 1f)
                    scaleX = startScale + (1f - startScale) * amount
                    scaleY = scaleX
                    translationX = (origin.center.x - size.width / 2) * remaining
                    translationY = (origin.center.y - size.height / 2) * remaining
                    val inset = (size.height - size.width * posterRatio).coerceAtLeast(0f) * remaining / 2
                    val radius = library.posterRadius.dp.toPx() * remaining / scaleX.coerceAtLeast(.1f)
                    clip = remaining > 0f
                    shape = GenericShape { area, _ ->
                        addRoundRect(RoundRect(Rect(0f, inset, area.width, area.height - inset), CornerRadius(radius)))
                    }
                }
            }) {
                Details(title, library, dismiss, navigate)
                if (animate && amount < .80f) {
                    Poster(title, Modifier.align(Alignment.Center).fillMaxWidth()
                        .height(previewHeight).graphicsLayer {
                            alpha = ((.8f - amount) / .52f).coerceIn(0f, 1f)
                        })
                }
            }
        }
    }
}
