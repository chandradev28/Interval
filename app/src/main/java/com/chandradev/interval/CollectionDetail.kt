package com.chandradev.interval

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import kotlinx.coroutines.CancellationException

internal class CollectionState(initial: CollectionInfo?) {
    var info by mutableStateOf(initial)
    var failed by mutableStateOf(false)
    var attempt by mutableIntStateOf(0)
    fun retry() { attempt++ }
}

@Composable
internal fun rememberCollection(source: CollectionSource): CollectionState {
    val api = LocalConnections.current
    val state = remember(source, api.revision) { CollectionState(api.collections.get(source.key)) }
    LaunchedEffect(state, state.attempt) {
        if (state.info != null) return@LaunchedEffect
        state.failed = false
        try {
            state.info = api.collection(source)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            state.failed = true
        }
    }
    return state
}

@Composable
internal fun BindCollectionScroll(list: LazyListState) {
    val dock = LocalDockScroll.current
    DisposableEffect(list, dock) {
        dock.homeList = list
        onDispose { if (dock.homeList === list) dock.homeList = null }
    }
}

internal fun collectionCount(count: Int, shows: Boolean): String {
    val type = if (shows) "Show" else "Movie"
    return "$count $type" + if (count == 1) "" else "s"
}

@Composable
internal fun CollectionDetail(source: CollectionSource, library: Library, lift: PosterLift,
    onOpen: OpenTitle, back: () -> Unit, initial: MovieCollection? = null) {
    val state = rememberCollection(source)
    val info = state.info
    val titles = info?.titles.orEmpty()
    val tv = source.shows != null
    val accent = if (tv) showColor else movieColor
    val list = rememberLazyListState()
    BindCollectionScroll(list)
    val images = info?.artwork.orEmpty().ifEmpty { listOfNotNull(initial?.backdrop, initial?.poster) }
    val name = info?.name ?: initial?.name ?: source.shows?.title
    val complete = titles.isNotEmpty() && titles.all { it.id in library.saved }
    LazyColumn(Modifier.fillMaxSize().background(Color.Black), state = list,
        contentPadding = PaddingValues(bottom = 185.dp)) {
        item("art") {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val height = minOf(510.dp, maxWidth * 1.02f)
                var attempt by remember(images) { mutableIntStateOf(0) }
                Box(Modifier.fillMaxWidth().height(height).background(
                    Brush.verticalGradient(listOf(accent.copy(.22f), Color.Black)))) {
                    val url = images.getOrNull(attempt)
                    if (url != null) {
                        AsyncImage(url, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop,
                            alignment = Alignment.TopCenter, onError = { if (images.getOrNull(attempt) == url) attempt++ })
                        Box(Modifier.matchParentSize().background(Brush.verticalGradient(
                            0f to Color.Black.copy(.23f), .24f to Color.Transparent, .45f to Color.Transparent,
                            .66f to Color.Black.copy(.42f), .86f to Color.Black.copy(.95f), .97f to Color.Black)))
                    } else if (info != null) {
                        Icon(if (tv) Icons.Rounded.LiveTv else Icons.Rounded.Theaters, null,
                            Modifier.align(Alignment.Center).size(72.dp), tint = accent.copy(.6f))
                    }
                    if (titles.size > 1) {
                        HeroCarousel(titles, library.reduceMotion, onOpen, overCollectionArt = true)
                    }
                    Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween) {
                        CollectionBack(back)
                        if (titles.isNotEmpty()) {
                            Box(Modifier.size(44.dp).actionSurface(CircleShape, charcoal)
                                .clickable(role = Role.Button, enabled = !complete) { library.addCollection(titles) },
                                contentAlignment = Alignment.Center) {
                                Icon(if (complete) Icons.Rounded.Check else Icons.Rounded.Add,
                                    if (complete) "All titles in library" else "Add all to library",
                                    Modifier.size(28.dp), tint = accent)
                            }
                        }
                    }
                    if (info == null) Box(Modifier.align(Alignment.Center)) {
                        CollectionStatus(state, accent)
                    }
                }
            }
        }
        item("summary") {
            Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 13.dp)) {
                if (name != null) Text(name, color = Color.White, fontSize = 20.sp, lineHeight = 24.sp)
                if (!info?.summary.isNullOrBlank()) Text(info?.summary.orEmpty(), Modifier.padding(top = 2.dp),
                    color = profileGrey, fontSize = 15.sp, lineHeight = 20.sp)
                if (info != null) Text(collectionCount(titles.size, tv), Modifier.padding(top = 18.dp),
                    color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
            }
        }
        items(titles, key = { it.id }) { title ->
            CollectionRow(title, library, lift, onOpen)
        }
    }
}

@Composable
internal fun CollectionBack(back: () -> Unit) {
    Box(Modifier.size(44.dp).clip(CircleShape).background(Color.Black.copy(.32f))
        .clickable(role = Role.Button, onClick = back), contentAlignment = Alignment.Center) {
        Icon(Icons.Rounded.ChevronLeft, "Back", Modifier.size(26.dp), tint = Color.White)
    }
}

@Composable
internal fun CollectionStatus(state: CollectionState, accent: Color) {
    if (state.failed) TextButton(onClick = state::retry) {
        Icon(Icons.Rounded.Refresh, null, tint = accent)
        Text(" Retry", color = Color.White)
    } else CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp, color = accent)
}

@Composable
private fun CollectionRow(title: Title, library: Library, lift: PosterLift, onOpen: OpenTitle) {
    val bounds = remember(title.id) { mutableStateOf(Rect.Zero) }
    var picker by remember(title.id) { mutableStateOf(false) }
    val saved = library.isInLibrary(title.id)
    val drag = if (library.reduceMotion) Modifier else Modifier.liftable("part-${title.id}", lift)
    BoxWithConstraints(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp)) {
        val coverWidth = minOf(120.dp, maxWidth * .366f)
        Row(Modifier.fillMaxWidth().clickable(role = Role.Button) {
            if (lift.card == null) onOpen(title, bounds.value)
        }, verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Poster(title, Modifier.width(coverWidth).aspectRatio(.69f).posterBounds(bounds)
                .then(drag).clip(RoundedCornerShape(8.dp)), RoundedCornerShape(8.dp))
            Column(Modifier.weight(1f)) {
                Text(title.name, fontWeight = FontWeight.Medium, fontSize = 17.sp, color = Color.White,
                    lineHeight = 22.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                library.shelfDate(title)?.let {
                    Text(it, Modifier.padding(top = 2.dp), color = profileGrey, fontSize = 15.sp)
                }
            }
            Box(Modifier.size(39.dp).clip(CircleShape).background(title.accent())
                .border(1.dp, Color.White.copy(.18f), CircleShape)
                .clickable(role = Role.Button) { picker = true }, contentAlignment = Alignment.Center) {
                Icon(if (saved) Icons.Rounded.Check else Icons.Rounded.Add,
                    "Library status for ${title.name}", Modifier.size(21.dp), tint = Color.White)
                LibraryStatusMenu(title, library, picker, { picker = false })
            }
        }
    }
}
