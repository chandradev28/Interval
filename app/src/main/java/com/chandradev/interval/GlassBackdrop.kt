package com.chandradev.interval

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.dp

// Only the page is recorded. Its floating controls are siblings, never part of the source.
internal class DockBackdrop(val layer: GraphicsLayer) {
    var origin by mutableStateOf(Offset.Zero)
}

@Composable
internal fun rememberDockBackdrop(): DockBackdrop? {
    if (!LocalLiquidGlass.current || Build.VERSION.SDK_INT < 31) return null
    val layer = rememberGraphicsLayer()
    return remember(layer) { DockBackdrop(layer) }
}

internal fun Modifier.dockSource(source: DockBackdrop?): Modifier {
    if (source == null) return this
    return onGloballyPositioned { source.origin = it.positionInRoot() }.drawWithContent {
        source.layer.record { this@drawWithContent.drawContent() }
        drawLayer(source.layer)
    }
}

@Composable
internal fun BoxScope.DockGlass(source: DockBackdrop?) {
    if (!LocalLiquidGlass.current) return
    if (source != null) {
        var position by remember { mutableStateOf(Offset.Zero) }
        // Blur just the small area behind this control. Keep the icon and text sharp.
        Box(Modifier.matchParentSize().onGloballyPositioned { position = it.positionInRoot() }
            .graphicsLayer {
                val radius = 9.dp.toPx()
                renderEffect = BlurEffect(radius, radius, TileMode.Clamp)
                clip = true
            }.drawBehind {
                val offset = source.origin - position
                scale(1.06f, 1.06f, center) {
                    translate(offset.x, offset.y) { drawLayer(source.layer) }
                }
            })
    }
    Box(Modifier.matchParentSize().background(Color(0xff101015).copy(if (source == null) .74f else .59f))
        .background(glassSheen))
}
