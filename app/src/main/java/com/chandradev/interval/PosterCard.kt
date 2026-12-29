package com.chandradev.interval

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage

internal val LocalPosterStyle = compositionLocalOf { PosterStyle() }
internal val PosterStyle.shape get() = if (radius == 100) RoundedCornerShape(50) else RoundedCornerShape(radius.dp)

// Draw after the artwork, inside its existing outline. No bitmap copies or blur passes.
@Composable
internal fun Modifier.cardDepth(kind: CardKind, shape: Shape, depth: CardDepth = LocalPosterStyle.current.depth): Modifier {
    if (!depth.applies(kind)) return this
    return drawWithCache {
        val outline = shape.createOutline(size, layoutDirection, this)
        val reach = (size.height * depth.coverage / 100f).coerceAtLeast(1f)
        val light = Color.White.copy(alpha = depth.edge / 100f)
        val edge = Brush.verticalGradient(listOf(light, light.copy(alpha = light.alpha * .68f),
            if (depth.coverage == 100) light.copy(alpha = light.alpha * .45f) else Color.Transparent),
            endY = reach)
        val sheen = Brush.verticalGradient(listOf(Color.White.copy(alpha = depth.sheen / 100f),
            Color.Transparent), endY = (size.height * .42f).coerceAtLeast(1f))
        val stroke = Stroke((depth.thickness / 10f).dp.toPx() * 2)
        onDrawWithContent {
            drawContent()
            if (depth.sheen > 0) drawOutline(outline, sheen)
            if (depth.edge > 0) drawOutline(outline, edge, style = stroke)
        }
    }
}

// Compact list rows reserve room for the title, date and actions alongside the image.
@Composable
internal fun Modifier.posterThumbnail(baseWidth: Int): Modifier {
    val style = LocalPosterStyle.current
    val scale = (style.width / PosterSize.Medium.width.toFloat()).coerceIn(.6f, 1.38f)
    return width((baseWidth * scale).dp).aspectRatio(style.ratio)
}

@Composable
internal fun Poster(title: Title, modifier: Modifier, borderShape: Shape = LocalPosterStyle.current.shape,
    fallback: String? = null, onSourceError: (() -> Unit)? = null) {
    val style = LocalPosterStyle.current
    val branded = style.landscape && style.logo
    val images = remember(title, style.source, style.landscape, branded, fallback) {
        style.images(title, fallback)
    }
    var index by remember(images) { mutableIntStateOf(0) }
    val image = images.getOrNull(index)
    Box(modifier.clip(borderShape).coverBorder(borderShape).cardDepth(CardKind.Posters, borderShape)
        .background(Color(0xff25252a)).semantics { contentDescription = title.name },
        contentAlignment = Alignment.Center) {
        if (image != null) key(image) {
            AsyncImage(image, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop,
                onError = {
                    if (onSourceError != null && image == title.customPoster(style.source)) onSourceError()
                    if (images.getOrNull(index) == image) index++
                })
        }
        if (branded && image != null && image == title.facts.backdrop) {
            PosterLogo(title)
        } else if (image == null || (style.landscape && image == title.posterUrl)) {
            PosterName(title.name)
        }
    }
}

@Composable
private fun BoxScope.PosterLogo(title: Title) {
    val connections = LocalConnections.current
    val logo by produceState(title.facts.logo, title.id, connections) {
        if (value == null) value = connections.heroImages(title).second
    }
    var loaded by remember(logo) { mutableStateOf(false) }
    Box(Modifier.matchParentSize().background(Brush.verticalGradient(
        listOf(Color.Transparent, Color.Black.copy(.56f)))))
    if (logo != null) AsyncImage(logo, null, Modifier.align(Alignment.BottomCenter)
        .fillMaxWidth(.76f).fillMaxHeight(.46f).padding(bottom = 5.dp),
        contentScale = ContentScale.Fit, onSuccess = { loaded = true })
    if (!loaded) PosterName(title.name)
}

@Composable
private fun BoxScope.PosterName(name: String) {
    Text(name, Modifier.align(Alignment.BottomCenter).fillMaxWidth()
        .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(.88f))))
        .padding(horizontal = 4.dp, vertical = 6.dp), fontFamily = outfit, fontWeight = FontWeight.SemiBold,
        textAlign = TextAlign.Center, color = Color.White, fontSize = 12.sp, lineHeight = 14.sp,
        maxLines = 2, overflow = TextOverflow.Ellipsis)
}
