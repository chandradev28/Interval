package com.chandradev.interval

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.size.Precision

// Small decoded artwork also gives older phones a soft field of color without RenderEffect.
@Composable
internal fun AmbientArt(url: String, poster: Boolean = false) {
    val context = LocalContext.current
    if (poster) {
        val liquid = LocalLiquidGlass.current
        val request = remember(url, context, liquid) {
            val samples = if (android.os.Build.VERSION.SDK_INT < 31) 10 else if (liquid) 96 else 48
            ImageRequest.Builder(context).data(url).size(samples, samples * 2)
                .precision(Precision.EXACT).build()
        }
        val saturation = remember { ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(1.55f) }) }
        Box(Modifier.fillMaxSize().background(ink).clipToBounds()) {
            AsyncImage(request, null, Modifier.fillMaxSize().graphicsLayer {
                scaleX = 1.13f
                scaleY = 1.13f
            }.blur(if (liquid) 13.dp else 27.dp), contentScale = ContentScale.FillBounds,
                colorFilter = saturation, filterQuality = FilterQuality.Medium)
            Box(Modifier.matchParentSize().background(Brush.verticalGradient(
                0f to Color.Black.copy(.53f), .36f to Color.Black.copy(.58f),
                .68f to Color.Black.copy(.43f), 1f to Color.Black.copy(.61f))))
        }
        return
    }
    val request = remember(url, context) {
        ImageRequest.Builder(context).data(url).memoryCacheKey("ambient:$url")
            .size(14, 24).precision(Precision.EXACT).build()
    }
    Box(Modifier.fillMaxSize().background(ink)) {
        AsyncImage(request, null, Modifier.fillMaxSize().graphicsLayer { scaleX = 1.6f }.blur(30.dp),
            contentScale = ContentScale.FillBounds, filterQuality = FilterQuality.Medium)
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(
            0f to Color.Black.copy(.26f), .41f to Color.Black.copy(.64f),
            .71f to Color.Black.copy(.38f), 1f to Color.Black.copy(.49f)
        )))
    }
}

@Composable
internal fun HeroArt(title: Title, url: String, portrait: Boolean, fallback: () -> Unit) {
    AsyncImage(
        model = url, contentDescription = null, contentScale = ContentScale.Crop,
        alignment = if (portrait || url == title.posterUrl) Alignment.TopCenter else Alignment.Center,
        onError = { if (url != title.posterUrl) fallback() },
        modifier = Modifier.fillMaxSize()
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                drawRect(Brush.verticalGradient(
                    0f to Color.Black.copy(.19f), .21f to Color.Transparent,
                    .72f to Color.Transparent, 1f to Color.Black.copy(.35f)
                ))
                drawRect(Brush.verticalGradient(.69f to Color.Black, 1f to Color.Transparent),
                    blendMode = BlendMode.DstIn)
            }
    )
}

@Composable
internal fun TitleLogo(title: Title, width: Dp, liveLogo: String?) {
    val url = liveLogo ?: title.facts.logo
    var loaded by remember(url) { mutableStateOf(false) }
    val knight = title.id == "tv-224372"
    val spider = title.id == "movie-969681"
    val height = width * when {
        knight -> .165f
        spider -> .217f
        else -> .24f
    }
    Box(Modifier.fillMaxWidth().height(height).clipToBounds(), contentAlignment = Alignment.Center) {
        if (!loaded) {
            Text(title.name, fontSize = if (title.name.length > 24) 23.sp else 29.sp,
                fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center, lineHeight = 28.sp, maxLines = 3,
                modifier = Modifier.padding(horizontal = 18.dp))
        }
        if (url != null) {
            // The series logo includes a small subtitle below the two-line wordmark.
            AsyncImage(url, if (loaded) title.name else null,
                modifier = Modifier.fillMaxWidth(if (knight) .835f else .89f).fillMaxHeight(),
                alignment = if (knight) BiasAlignment(0f, -.32f) else Alignment.Center,
                contentScale = if (liveLogo == null && (knight || spider)) ContentScale.Crop else ContentScale.Fit,
                onSuccess = { loaded = true }, onError = { loaded = false })
        }
    }
}
