package com.chandradev.interval

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.layer.drawLayer

@Composable
internal fun ShapedMe(library: Library, select: (Int) -> Unit) {
    val slots = library.spots.map { id -> library.find(id)?.takeIf { library.canFeature(it) } }
    val layer = rememberGraphicsLayer()
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 26.dp)) {
        Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.AutoAwesome, null, Modifier.size(20.dp), tint = sun)
            Text("9 Movies That Shaped Me", Modifier.weight(1f).padding(horizontal = 6.dp),
                fontSize = 17.sp, fontWeight = FontWeight.SemiBold, lineHeight = 21.sp)
            ShareArtwork(layer, "9 Movies That Shaped Me", "${library.displayName} · 9 Movies That Shaped Me",
                slots.any { it != null }) { ready, share ->
                Row(Modifier.actionSurface(pill, charcoal).clickable(enabled = ready, role = Role.Button, onClick = share)
                    .padding(horizontal = 9.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    val tint = if (ready) sun else profileGrey
                    Icon(Icons.Rounded.Share, null, Modifier.size(14.dp), tint = tint)
                    Text(" Share", fontSize = 13.sp, color = tint, fontWeight = FontWeight.Medium)
                }
            }
        }
        Column(Modifier.drawWithContent {
            layer.record { this@drawWithContent.drawContent() }
            drawLayer(layer)
        }.background(pageColor), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            repeat(3) { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(library.posterGap)) {
                    repeat(3) { col ->
                        val index = row * 3 + col
                        val title = slots[index]
                        Column(Modifier.weight(1f).clickable(role = Role.Button) { select(index) }
                            .semantics { contentDescription = "Spot ${index + 1}, ${title?.name ?: "Add a Movie"}" }) {
                            Crossfade(targetState = title, animationSpec = tween(if (library.reduceMotion) 0 else 250),
                                label = "Featured movie") { movie ->
                                Box(Modifier.fillMaxWidth().aspectRatio(library.posters.ratio).clip(library.posterShape)) {
                                    if (movie == null) PlaceholderSpot() else Poster(movie, Modifier.fillMaxSize(), library.posterShape)
                                    Box(Modifier.padding(6.dp).size(24.dp).background(
                                        if (movie == null) Color(0xff343437) else movieColor, CircleShape),
                                        contentAlignment = Alignment.Center) {
                                        Text("${index + 1}", fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                                            color = if (movie == null) profileGrey else Color.White)
                                    }
                                }
                            }
                            if (title == null || !library.posters.hideLabels) Text(title?.name ?: "Add a Movie", Modifier.padding(top = 6.dp).fillMaxWidth(),
                                color = if (title == null) Color(0xff797980) else pageText,
                                textAlign = if (title == null) TextAlign.Center else TextAlign.Start,
                                fontSize = 12.sp, lineHeight = 14.sp, minLines = 2, maxLines = 2,
                                overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlaceholderSpot() {
    Box(Modifier.fillMaxSize().background(Color(0xff161618)), contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            drawRoundRect(Color(0xff707076), cornerRadius = CornerRadius(10.dp.toPx()),
                style = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(
                    floatArrayOf(5.dp.toPx(), 5.dp.toPx()))))
        }
        Icon(Icons.Rounded.Add, null, Modifier.size(28.dp), tint = movieColor)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ProfileSheet(title: String, close: () -> Unit, actions: @Composable () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(onDismissRequest = close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = 40.dp, topEnd = 40.dp), containerColor = Color.Transparent,
        contentColor = Color.White, dragHandle = null, contentWindowInsets = { WindowInsets(0, 0, 0, 0) }) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(.955f).background(Brush.verticalGradient(
            listOf(Color(0xff173249), Color(0xff1b242d), charcoal))).navigationBarsPadding().imePadding()) {
            Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                Box(Modifier.align(Alignment.CenterStart).size(44.dp).actionSurface(CircleShape, charcoal)
                    .clickable(role = Role.Button, onClick = close), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Close, "Close", Modifier.size(28.dp), tint = movieColor)
                }
                Text(title, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Box(Modifier.align(Alignment.CenterEnd)) { actions() }
            }
            content()
        }
    }
}

@Composable
internal fun SpotPicker(index: Int, library: Library, close: () -> Unit) {
    var query by rememberSaveable(index) { mutableStateOf("") }
    var menu by remember { mutableStateOf(false) }
    var order by rememberSaveable(index) { mutableIntStateOf(0) }
    val candidates = library.titles.filter { library.canFeature(it) }
    val visible = candidates.filter { it.name.contains(query.trim(), ignoreCase = true) }
    val sorted = when (order) {
        1 -> visible.sortedBy { it.name.lowercase() }
        2 -> visible.sortedByDescending { it.year }
        else -> visible.sortedByDescending { library.lastViewed(it.id) }
    }
    val state = rememberLazyGridState()
    LaunchedEffect(query, order) { state.scrollToItem(0) }
    ProfileSheet("Spot ${index + 1}", close, actions = {
        IconButton({ menu = true }, Modifier.size(44.dp).actionSurface(CircleShape, charcoal)) {
            Icon(Icons.Rounded.Tune, "Sort movies", tint = movieColor)
        }
        ActionMenu(menu, { menu = false }) {
            listOf("Recently watched", "Title A–Z", "Newest release").forEachIndexed { i, label ->
                ActionItem(listOf(Icons.Rounded.History, Icons.Rounded.SortByAlpha, Icons.Rounded.DateRange)[i],
                    label, selected = i == order) {
                    order = i
                    menu = false
                }
            }
            if (library.spots[index] != null) ActionItem(Icons.Rounded.RemoveCircleOutline, "Clear this spot", destructive = true) {
                library.place(index, null)
                menu = false
                close()
            }
        }
    }) {
        if (sorted.isEmpty()) Box(Modifier.fillMaxWidth().weight(1f).padding(32.dp), contentAlignment = Alignment.Center) {
            Text(if (candidates.isEmpty()) "Save a movie to your library, mark it watched and give it a like or a heart to add it here."
                else "No matching movies.", color = muted, textAlign = TextAlign.Center, lineHeight = 21.sp)
        } else LazyVerticalGrid(GridCells.Fixed(library.posterColumns), Modifier.weight(1f).fillMaxWidth(), state = state,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 2.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp), horizontalArrangement = Arrangement.spacedBy(library.posterGap)) {
            items(sorted, key = { it.id }) { movie ->
                val assigned = library.spots.indexOf(movie.id)
                Column(Modifier.clickable(enabled = assigned < 0) {
                    library.place(index, movie)
                    close()
                }.graphicsLayer { alpha = if (assigned < 0) 1f else .30f }) {
                    Box(Modifier.fillMaxWidth().aspectRatio(library.posters.ratio).clip(library.posterShape)) {
                        Poster(movie, Modifier.fillMaxSize(), library.posterShape)
                        if (assigned >= 0) {
                            Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(
                                Color.Black.copy(.15f), Color.Black.copy(.82f)))))
                            Text("In Spot ${assigned + 1}", Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp),
                                fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    if (!library.posters.hideLabels) Text(movie.name, Modifier.padding(top = 5.dp, start = 3.dp), fontSize = 12.sp, lineHeight = 14.sp,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        Box(Modifier.padding(horizontal = 28.dp, vertical = 10.dp)) {
            GlassSearchField(query, "Search your library", Modifier) { query = it }
        }
    }
}
