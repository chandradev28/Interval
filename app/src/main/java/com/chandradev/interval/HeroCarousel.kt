package com.chandradev.interval

import android.content.Context
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.BitmapImage
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first

internal const val HERO_PERIOD_MS = 5_000L
private const val HERO_FADE_MS = 750
internal val LocalHeroActive = compositionLocalOf { true }

// Keep the decoded pair together. A handoff never starts a second image request.
private class HeroFrame(val title: Title, val art: ImageBitmap?, val logo: ImageBitmap?)

internal suspend fun Connections.heroImages(title: Title): Pair<String?, String?> {
    heroArtwork.get(title.id)?.let { return it }
    if (title.tmdbId == null || !enabled(Provider.TMDB)) return null to null
    return try {
        val type = if (title.series) "tv" else "movie"
        val images = query("$type/${title.tmdbId}/images?include_image_language=en,null")
        val cover = images.rows("posters").firstOrNull { it.isNull("iso_639_1") }?.image("file_path", "w780")
        val logo = images.rows("logos").firstOrNull { it.text("iso_639_1") == "en" &&
            it.text("file_path")?.endsWith(".png") == true }?.image("file_path", "w500")
        (cover to logo).also { heroArtwork.put(title.id, it) }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null to null
    }
}

private suspend fun Context.decodeHero(url: String?, width: Int, height: Int): ImageBitmap? {
    if (url.isNullOrBlank()) return null
    val request = ImageRequest.Builder(this).data(url).size(width, height).build()
    val result = SingletonImageLoader.get(this).execute(request) as? SuccessResult
    return (result?.image as? BitmapImage)?.bitmap?.asImageBitmap()
}

private suspend fun Connections.prepareHero(context: Context, title: Title, tall: Boolean): HeroFrame = coroutineScope {
    // Begin decoding the catalog image while waiting for optional clean artwork.
    val fallback = if (tall) listOf(title.posterUrl, title.facts.backdrop) else listOf(title.facts.backdrop, title.posterUrl)
    val backup = async {
        fallback.distinct().firstNotNullOfOrNull { url ->
            withTimeoutOrNull(3000) { context.decodeHero(url, 1080, 1440) }
        }
    }
    val (portrait, wordmark) = withTimeoutOrNull(1400) { heroImages(title) } ?: (null to null)
    val logo = async { withTimeoutOrNull(1800) { context.decodeHero(wordmark ?: title.facts.logo, 500, 240) } }
    val art = withTimeoutOrNull(2400) { context.decodeHero(portrait, 1080, 1440) } ?: backup.await()
    backup.cancel()
    HeroFrame(title, art, logo.await())
}

// Start after the visible title, wrap in either direction, and never retry the visible frame.
internal fun heroCandidates(ids: List<String>, current: String?, backwards: Boolean): List<String> {
    if (current == null || current !in ids) return ids
    val start = ids.indexOf(current)
    val step = if (backwards) -1 else 1
    return (1 until ids.size).map { ids[(start + step * it).mod(ids.size)] }
}

@Composable
internal fun HeroCarousel(
    titles: List<Title>, reduced: Boolean, onOpen: OpenTitle, spotlight: Boolean = false,
    overCollectionArt: Boolean = false
) {
    val covers = remember(titles) { titles.asSequence().distinctBy { it.id }.take(12).toList() }
    if (covers.isEmpty()) return
    val ids = covers.map { it.id }
    val api = LocalConnections.current
    val context = LocalContext.current
    val active = LocalHeroActive.current && LocalWindowInfo.current.isWindowFocused
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    var dragging by remember { mutableStateOf(false) }
    var savedId by rememberSaveable { mutableStateOf<String?>(null) }
    var current by remember { mutableStateOf<HeroFrame?>(null) }
    var incoming by remember { mutableStateOf<HeroFrame?>(null) }
    var step by remember { mutableIntStateOf(0) }
    val elapsed = remember { mutableFloatStateOf(0f) }
    val blend = remember { mutableFloatStateOf(0f) }
    val frame = current?.takeIf { it.title.id in ids }
    val reveal = remember { Animatable(0f) }
    LaunchedEffect(frame != null, reduced) {
        if (frame == null) reveal.snapTo(0f)
        else if (reduced) reveal.snapTo(1f)
        else reveal.animateTo(1f, tween(350))
    }
    val target = incoming?.takeIf { frame != null && it.title.id in ids }
    val start = covers.find { it.id == savedId } ?: covers.first()
    val backwards = step < 0
    val canRotate = covers.size > 1 && frame != null
    val advance: (Int) -> Unit = { direction ->
        if (canRotate && incoming == null) step = direction
    }

    LaunchedEffect(ids, frame, api.revision, active, backwards) {
        if (target != null) return@LaunchedEffect
        if (incoming != null) {
            // The result set changed during a transition. Discard the obsolete destination.
            incoming = null
            blend.floatValue = 0f
            step = 0
        }
        if (frame == null) {
            step = 0
            current = api.prepareHero(context, start, spotlight)
            savedId = start.id
            return@LaunchedEffect
        }
        if (!active || !canRotate) return@LaunchedEffect
        val candidates = heroCandidates(ids, frame.title.id, backwards)
        while (isActive) {
            for (id in candidates) {
                val next = api.prepareHero(context, covers.first { it.id == id }, spotlight)
                if (next.art == null) continue
                // Manual navigation and the timer both wait here for the same prepared frame.
                snapshotFlow { if (dragging || pressed) 0 else step }.first { it != 0 }
                if (backwards == (step < 0)) incoming = next
                return@LaunchedEffect
            }
            delay(HERO_PERIOD_MS)
        }
    }
    // The incoming frame becomes current without changing the timer key. This
    // counts the fade inside the interval and resets on swipe or returning to the page.
    LaunchedEffect(target ?: frame, active, pressed, dragging, canRotate) {
        if (active && canRotate && !pressed && !dragging) {
            elapsed.floatValue = 0f
            if (spotlight && !reduced) {
                val startTime = withFrameNanos { it }
                while (elapsed.floatValue < 1f) {
                    elapsed.floatValue = withFrameNanos { now ->
                        ((now - startTime) / (HERO_PERIOD_MS * 1_000_000f)).coerceIn(0f, 1f)
                    }
                }
            } else delay(HERO_PERIOD_MS)
            if (step == 0) advance(1)
        }
    }
    LaunchedEffect(target) {
        val next = target ?: return@LaunchedEffect
        if (!reduced) {
            animate(0f, 1f, animationSpec = tween(HERO_FADE_MS, easing = FastOutSlowInEasing)) { value, _ ->
                blend.floatValue = value
            }
        }
        current = next
        savedId = next.title.id
        incoming = null
        step = 0
        blend.floatValue = 0f
    }

    val showingTarget by remember { derivedStateOf { blend.floatValue >= .5f } }
    val shown = (if (showingTarget) target else frame)?.title ?: start
    val bounds = remember { mutableStateOf(Rect.Zero) }
    val swipe = if (!canRotate) Modifier else Modifier.pointerInput(ids) {
        var distance = 0f
        detectHorizontalDragGestures(
            onDragStart = { dragging = true; distance = 0f },
            onDragCancel = { dragging = false },
            onDragEnd = {
                dragging = false
                if (distance > 28.dp.toPx()) advance(-1)
                if (distance < -28.dp.toPx()) advance(1)
            }
        ) { _, dx -> distance += dx }
    }
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
        val width = maxWidth
        val height = if (spotlight) minOf(width * 1.48f, 760.dp) else minOf(width, 520.dp) * 1.02f
        Box(Modifier.size(width, height).clipToBounds().posterBounds(bounds)
            .then(swipe).clickable(interactionSource = interaction, indication = null, enabled = frame != null) {
                onOpen(shown, bounds.value)
            }
            .semantics {
                contentDescription = shown.name
                if (canRotate) customActions = listOf(
                    CustomAccessibilityAction("Previous title") { advance(-1); true },
                    CustomAccessibilityAction("Next title") { advance(1); true }
                )
            }) {
            if (frame != null) {
                HeroLayer(frame, spotlight, Modifier.matchParentSize().graphicsLayer { alpha = reveal.value })
            } else if (!overCollectionArt) {
                CircularProgressIndicator(Modifier.align(Alignment.Center).size(24.dp), color = sun, strokeWidth = 2.dp)
            }
            // One opaque base throughout the fade avoids a dark flash at the midpoint.
            if (target != null) HeroLayer(target, spotlight, Modifier.matchParentSize().graphicsLayer {
                alpha = blend.floatValue
                scaleX = 1f + .035f * (1f - alpha)
                scaleY = scaleX
            })
        }
        if (spotlight && ids.size > 1) {
            Row(Modifier.padding(bottom = 24.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ids.forEach { id ->
                    val selected = id == (target ?: frame)?.title?.id
                    val dotWidth by animateDpAsState(if (selected) 27.dp else 7.dp, tween(if (reduced) 0 else 220), label = "Feature dot")
                    Box(Modifier.size(dotWidth, 7.dp).drawBehind {
                        val radius = androidx.compose.ui.geometry.CornerRadius(size.height / 2)
                        drawRoundRect(Color.White.copy(.43f), cornerRadius = radius)
                        if (selected) {
                            val fill = if (reduced) 1f else elapsed.floatValue
                            drawRoundRect(Color.White, size = size.copy(width = size.height + (size.width - size.height) * fill),
                                cornerRadius = radius)
                        }
                    })
                }
            }
        }
    }
}

@Composable
private fun HeroLayer(frame: HeroFrame, spotlight: Boolean, modifier: Modifier) {
    val title = frame.title
    BoxWithConstraints(modifier.background(Color.Black).clearAndSetSemantics {}) {
        frame.art?.let {
            Image(it, null, Modifier.matchParentSize(), alignment = Alignment.TopCenter, contentScale = ContentScale.Crop)
        }
        val shade = if (spotlight) Brush.verticalGradient(
            0f to Color.Black.copy(.35f), .24f to Color.Transparent, .47f to Color.Transparent,
            .76f to Color.Black.copy(.84f), 1f to Color.Black
        ) else Brush.verticalGradient(0f to Color.Black.copy(.33f), .23f to Color.Transparent,
            .58f to Color.Transparent, .97f to Color.Black)
        Box(Modifier.matchParentSize().background(shade))
        val width = minOf(maxWidth, 520.dp)
        Column(Modifier.align(Alignment.BottomCenter).padding(bottom = if (spotlight) 62.dp else 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            if (frame.logo != null) {
                Image(frame.logo, null, Modifier.width(width * .91f).height(width * if (spotlight) .24f else .19f),
                    contentScale = ContentScale.Fit)
            } else {
                Text(title.name, Modifier.padding(horizontal = 18.dp), color = Color.White,
                    fontSize = if (title.name.length > 24) 23.sp else 29.sp, fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Serif, textAlign = TextAlign.Center, lineHeight = 28.sp, maxLines = 3)
            }
            if (spotlight && title.overview.isNotBlank()) {
                Text(title.overview, Modifier.padding(top = 9.dp, start = 15.dp, end = 15.dp), color = Color.White,
                    fontSize = 16.sp, lineHeight = 20.sp, textAlign = TextAlign.Center,
                    maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
