package com.chandradev.interval

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage

internal val lavender = Color(0xffcdbbff)

@Composable
internal fun MovieGrid(titles: List<Title>, library: Library, lift: PosterLift, onOpen: OpenTitle,
    header: (@Composable ColumnScope.() -> Unit)? = null, footer: (@Composable () -> Unit)? = null) {
    val columns = library.posterSize.columns
    val rowWidth = library.posterWidth * columns + library.posterGap * (columns - 1)
    val pairs = remember(titles, columns) { titles.chunked(columns) }
    val list = rememberLazyListState()
    val dock = LocalDockScroll.current
    DisposableEffect(list, dock) {
        dock.homeList = list
        onDispose { if (dock.homeList === list) dock.homeList = null }
    }
    LazyColumn(
        Modifier.fillMaxSize().pullReturn(library.reduceMotion), state = list,
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 7.dp, bottom = 146.dp),
        verticalArrangement = Arrangement.spacedBy(library.posterGap + 6.dp)
    ) {
        if (header != null) item { Column(content = header) }
        items(pairs, key = { it.first().id }) { pair ->
            Row(Modifier.fillMaxWidth().wrapContentWidth(Alignment.CenterHorizontally)
                .width(rowWidth).height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(library.posterGap)) {
                pair.forEach { title ->
                    MovieCard(title, library, lift, onOpen, Modifier.weight(1f).fillMaxHeight())
                }
                repeat(columns - pair.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        if (footer != null) item { footer() }
    }
}

@Composable
private fun MovieCard(
    title: Title, library: Library, lift: PosterLift, onOpen: OpenTitle, modifier: Modifier
) {
    val source = remember(title.id) { mutableStateOf(Rect.Zero) }
    val saved by remember(library, title.id) { derivedStateOf { library.isInLibrary(title.id) } }
    val tracked = library.find(title.id) ?: title
    val progress = library.progress(tracked)
    Column(
        modifier.then(if (library.reduceMotion) Modifier else Modifier.liftable(title.id, lift))
            .clip(library.posterShape).background(if (LocalContentColor.current == Color.White) Color.Transparent else cardColor)
            .glass(library.posterShape)
            .clickable(onClickLabel = "View details") {
                if (lift.card == null) onOpen(title, source.value)
            }
    ) {
        Box {
            Poster(title, Modifier.fillMaxWidth().aspectRatio(2f / 3f).posterBounds(source),
                RoundedCornerShape(topStart = library.posterRadius.dp, topEnd = library.posterRadius.dp))
            if (library.posterSize == PosterSize.Small) {
                Bookmark(title, saved, library, lift, Modifier.align(Alignment.TopEnd).padding(5.dp)
                    .size(32.dp).glass(pill, Color.Black.copy(.45f)))
            }
            if (progress.watched) {
                Icon(Icons.Rounded.CheckCircle, "Watched", Modifier.align(Alignment.TopStart)
                    .padding(8.dp).background(Color.Black.copy(.65f), pill).padding(4.dp).size(18.dp),
                    tint = Color(0xff8ce1c6))
            }
        }
        Column(Modifier.padding(horizontal = 9.dp, vertical = 10.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(title.name, fontWeight = FontWeight.SemiBold, maxLines = 2, lineHeight = 19.sp,
                    fontSize = 16.sp, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                if (library.posterSize != PosterSize.Small) {
                    Bookmark(title, saved, library, lift, Modifier.size(30.dp).glass(pill))
                }
            }
            Spacer(Modifier.height(6.dp))
            val date = if (progress.watched) library.shelfDate(tracked) else null
            val separateDate = date != null && library.posterSize == PosterSize.Small && library.showScores && title.facts.score != null
            if (separateDate) Text(date.orEmpty(), fontSize = 12.sp, lineHeight = 16.sp)
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (library.posterSize != PosterSize.Small || !library.showScores || title.facts.score == null) {
                    val color = when {
                        title.listing?.upcoming == true -> lavender
                        LocalContentColor.current == Color.White -> muted
                        else -> pageMuted
                    }
                    Text(date ?: tracked.caption(progress), color = color, fontSize = 12.5.sp,
                        lineHeight = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f))
                }
                if (library.showScores) title.facts.score?.let {
                    Icon(Icons.Rounded.Star, "Audience score", Modifier.size(13.dp), tint = Color(0xffffcc68))
                    Text(it, fontSize = 12.sp, color = LocalContentColor.current)
                }
            }
            if (tracked.series && tracked.facts.episodes.isNotEmpty() && progress.regularCount > 0 && !progress.watched) {
                Box(Modifier.padding(top = 7.dp).fillMaxWidth().height(3.dp).clip(pill)
                    .background(Color.White.copy(.12f))) {
                    Box(Modifier.fillMaxHeight()
                        .fillMaxWidth(progress.regularCount.toFloat() / tracked.facts.episodes.size)
                        .background(lavender))
                }
            }
        }
    }
}

@Composable
private fun Bookmark(title: Title, saved: Boolean, library: Library, lift: PosterLift, modifier: Modifier) {
    var picker by remember(title.id) { mutableStateOf(false) }
    Box(modifier.clickable(role = Role.Button) { if (lift.card == null) picker = true }) {
        Icon(if (saved) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
            "Library status for ${title.name}", tint = if (saved) lavender else LocalContentColor.current,
            modifier = Modifier.fillMaxSize().padding(5.dp))
        LibraryStatusMenu(title, library, picker, { picker = false })
    }
}

internal fun Title.caption(progress: Progress): String = when {
    series && progress.watched -> if (facts.ongoing) "Up to date" else "Completed"
    series && progress.regularCount > 0 -> "${progress.regularCount}/${facts.episodes.size} episodes"
    listing?.upcoming == true -> facts.date
    series && facts.seasons.isEmpty() -> listOfNotNull(year.takeIf { it > 0 }?.toString(), genre).joinToString(" · ")
    series -> "$year · ${facts.seasons.size} ${if (facts.seasons.size == 1) "season" else "seasons"}"
    year <= 0 -> genre
    else -> "$year · $genre"
}

@Composable
internal fun Poster(title: Title, modifier: Modifier, borderShape: Shape = RectangleShape) {
    Box(modifier.coverBorder(borderShape).background(Color(0xff25252a)), contentAlignment = Alignment.Center) {
        Icon(Icons.Rounded.Theaters, null, tint = muted)
        AsyncImage(title.posterUrl, null, modifier = Modifier.matchParentSize(), contentScale = ContentScale.Crop)
    }
}
