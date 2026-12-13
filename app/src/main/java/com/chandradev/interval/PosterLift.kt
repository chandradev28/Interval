package com.chandradev.interval

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalHapticFeedback
import kotlinx.coroutines.launch

internal class LiftedCard(val id: String, val origin: Offset) {
    var drag by mutableStateOf(Offset.Zero)
    var released by mutableStateOf(false)
    val pop = Animatable(0f)
    val travel = Animatable(1f)
}

internal class PosterLift(val layer: GraphicsLayer) {
    var card by mutableStateOf<LiftedCard?>(null)
}

@Composable
internal fun rememberPosterLift(): PosterLift {
    val layer = rememberGraphicsLayer()
    val lift = remember(layer) { PosterLift(layer) }
    val card = lift.card
    LaunchedEffect(card, card?.released) {
        if (card == null) return@LaunchedEffect
        if (!card.released) {
            card.pop.animateTo(1f, spring(dampingRatio = .69f, stiffness = 440f))
        } else {
            val settle = spring<Float>(dampingRatio = .84f, stiffness = 380f)
            val shrink = launch { card.pop.animateTo(0f, settle) }
            card.travel.animateTo(0f, settle)
            shrink.join()
            if (lift.card === card) lift.card = null
        }
    }
    return lift
}

// Draw the actual card above the entire screen, outside the lazy list's clipping bounds.
internal fun Modifier.liftOverlay(lift: PosterLift) = drawWithContent {
    drawContent()
    lift.card?.let { card ->
        val amount = card.pop.value.coerceAtLeast(0f)
        val position = card.origin + card.drag * card.travel.value
        lift.layer.apply {
            translationX = position.x
            translationY = position.y
            scaleX = 1f + .36f * amount
            scaleY = scaleX
            alpha = 1f - .31f * amount
        }
        drawLayer(lift.layer)
    }
}

@Composable
internal fun Modifier.liftable(id: String, lift: PosterLift): Modifier {
    val haptic = LocalHapticFeedback.current
    val origin = remember(id) { mutableStateOf(Offset.Zero) }
    DisposableEffect(id, lift) {
        onDispose { if (lift.card?.id == id) lift.card = null }
    }
    return this
        .onGloballyPositioned { origin.value = it.positionInRoot() }
        .pointerInput(id, lift) {
            var held: LiftedCard? = null
            fun release() {
                held?.released = true
                held = null
            }
            detectDragGesturesAfterLongPress(
                onDragStart = {
                    if (lift.card == null) {
                        held = LiftedCard(id, origin.value)
                        lift.card = held
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    }
                },
                onDragEnd = ::release,
                onDragCancel = ::release,
                onDrag = { change, delta ->
                    held?.let {
                        change.consume()
                        it.drag += delta
                    }
                }
            )
        }
        .drawWithContent {
            if (lift.card?.id == id) {
                lift.layer.record { this@drawWithContent.drawContent() }
            } else {
                drawContent()
            }
        }
}
