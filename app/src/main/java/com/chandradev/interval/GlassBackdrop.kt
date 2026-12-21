package com.chandradev.interval

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.CornerRadius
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
internal fun rememberDockBackdrop(frosted: Boolean = false): DockBackdrop? {
    if (!LocalLiquidGlass.current && !(frosted && Build.VERSION.SDK_INT >= 31)) return null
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

// The provider only wraps siblings drawn after the source. Sampling a parent
// that also contains the lens would feed the lens back into its own backdrop.
internal val LocalGlassSource = compositionLocalOf<DockBackdrop?> { null }

@Composable
internal fun Modifier.liquidLens(source: DockBackdrop?, shape: Shape): Modifier {
    if (source == null) return this
    val liquid = LocalLiquidGlass.current
    val lens = rememberGraphicsLayer()
    var position by remember(source) { mutableStateOf(Offset.Zero) }
    return onGloballyPositioned { position = it.positionInRoot() }.drawWithCache {
        // A fully expanded season can be many screens tall. Bound GPU allocations.
        if (size.minDimension <= 0f || size.height > 3200f || size.width > 4096f) {
            return@drawWithCache onDrawBehind { }
        }
        val outline = shape.createOutline(size, layoutDirection, this)
        val radius = (outline as? Outline.Rounded)?.roundRect?.topLeftCornerRadius?.x
            ?: if (shape == pill) size.minDimension * .5f else 0f
        val bevel = if (liquid) minOf(18.dp.toPx(), size.minDimension * .29f) else 0f
        val blur = if (liquid) minOf(3.dp.toPx(), size.minDimension * .08f) else 18.dp.toPx()
        val effect = if (Build.VERSION.SDK_INT >= 33 && bevel > 0f)
            runCatching { LensShader.effect(size.width, size.height, radius, bevel, blur) }.getOrNull()
        else null
        lens.renderEffect = effect ?: if (Build.VERSION.SDK_INT >= 31 && blur > 0f)
            BlurEffect(blur, blur, TileMode.Clamp) else null
        // Android 8–12 can still bend the live background using concentric
        // magnified bands. No screen grabs, readbacks or per-frame bitmaps.
        val bands = if (effect != null || bevel <= 0f) emptyList() else (1..4).map { step ->
            val inset = bevel * step / 4f
            val corner = (radius - inset).coerceAtLeast(0f)
            Path().apply {
                addRoundRect(RoundRect(inset, inset, size.width - inset, size.height - inset, CornerRadius(corner)))
            }
        }
        onDrawBehind {
            val delta = source.origin - position
            lens.record {
                fun sample(amount: Float) {
                    val zoomX = 1f + amount / size.width.coerceAtLeast(1f)
                    val zoomY = 1f + amount / size.height.coerceAtLeast(1f)
                    scale(zoomX, zoomY, center) {
                        translate(delta.x, delta.y) { drawLayer(source.layer) }
                    }
                }
                if (bands.isEmpty()) sample(0f) else {
                    sample(bevel)
                    bands.forEachIndexed { index, band ->
                        clipPath(band) { sample(bevel * (3 - index) * .25f) }
                    }
                }
            }
            drawLayer(lens)
        }
    }
}

@Composable
internal fun BoxScope.DockGlass(source: DockBackdrop?) {
    if (!LocalLiquidGlass.current) {
        if (source != null) Box(Modifier.matchParentSize().liquidLens(source, pill)
            .background(Color(0x98141519)).background(glassSheen))
        return
    }
    val opacity = when {
        source == null -> .72f
        Build.VERSION.SDK_INT < 31 -> .62f
        else -> .39f
    }
    Box(Modifier.matchParentSize().liquidLens(source, pill)
        .background(Color(0xff101015).copy(opacity)).background(glassSheen))
}
