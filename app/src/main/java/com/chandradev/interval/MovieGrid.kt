package com.chandradev.interval

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LocalOffer
import androidx.compose.material.icons.rounded.Theaters
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage

private val cardShape = RoundedCornerShape(12.dp)
private val offerFill = Brush.horizontalGradient(listOf(Color(0xff4020bd), Color(0xff1e1259)))
private val hypeFill = Brush.horizontalGradient(listOf(Color(0xffffda5b), Color(0xffff855e)))

@Composable
internal fun MovieGrid(
    titles: List<Title>, saved: Set<String>, lift: PosterLift,
    onOpen: (Title) -> Unit, onSave: (String) -> Unit
) {
    val pairs = remember(titles) { titles.chunked(2) }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 7.dp, bottom = 146.dp),
        verticalArrangement = Arrangement.spacedBy(32.dp)
    ) {
        // Keep the outlines aligned even when one poster has a longer title or an offer.
        items(pairs, key = { it.first().id }) { pair ->
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                pair.forEach { title ->
                    MovieCard(
                        title, title.id in saved,
                        Modifier.weight(1f).fillMaxHeight().liftable(title.id, lift),
                        onOpen = { if (lift.card == null) onOpen(title) },
                        onSave = { if (lift.card == null) onSave(title.id) }
                    )
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun MovieCard(
    title: Title, saved: Boolean, modifier: Modifier, onOpen: () -> Unit, onSave: () -> Unit
) {
    val info = title.listing
    Column(
        modifier.clip(cardShape).background(ink).border(1.dp, Color.White.copy(.16f), cardShape)
            .clickable(onClickLabel = "View details", onClick = onOpen)
    ) {
        Box {
            Poster(title, Modifier.fillMaxWidth().aspectRatio(3f / 4f))
            if (info?.reRelease == true) {
                Text("Re-release", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium,
                    modifier = Modifier.align(Alignment.TopEnd).padding(7.dp)
                        .background(Color.Black.copy(.56f), pill)
                        .border(1.dp, Color.White.copy(.17f), pill).padding(horizontal = 9.dp, vertical = 4.dp))
            }
        }
        info?.offer?.let { offer ->
            Row(Modifier.fillMaxWidth().background(offerFill).heightIn(min = 28.dp),
                horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.LocalOffer, null, Modifier.size(12.dp).graphicsLayer { rotationZ = 90f })
                Spacer(Modifier.width(4.dp))
                Text(offer, fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Column(Modifier.padding(start = 8.dp, top = 8.dp, end = 8.dp, bottom = 11.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(title.name, fontWeight = FontWeight.SemiBold, maxLines = 2, lineHeight = 20.sp,
                    fontSize = 17.sp, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                WatchlistFlame(title.name, saved, onSave)
            }
            Spacer(Modifier.height(6.dp))
            if (info != null) {
                val more = if (info.languages.size > 1) " +${info.languages.size - 1} more" else ""
                Text("${info.certificate}  |  ${info.languages.first()}$more", color = muted,
                    fontSize = 12.5.sp, lineHeight = 15.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(5.dp))
                Text("${info.hype} are hyped!", style = TextStyle(brush = hypeFill, fontSize = 12.sp,
                    lineHeight = 15.sp, fontWeight = FontWeight.Medium, fontFamily = outfit))
            } else {
                Text("${title.year}  |  ${title.genre}", color = muted, fontSize = 13.sp)
            }
        }
    }
}

@Composable
internal fun Poster(title: Title, modifier: Modifier) {
    Box(modifier.background(Color(0xff25252a)), contentAlignment = Alignment.Center) {
        Icon(Icons.Rounded.Theaters, null, tint = muted)
        AsyncImage(title.posterUrl, null, modifier = Modifier.matchParentSize(), contentScale = ContentScale.Crop)
    }
}

@Composable
private fun WatchlistFlame(name: String, saved: Boolean, toggle: () -> Unit) {
    val path = remember {
        Path().apply {
            moveTo(10f, 2.5f)
            cubicTo(14f, 3.8f, 19.6f, 10.2f, 19.6f, 14.3f)
            cubicTo(19.6f, 18.6f, 16.6f, 21.6f, 12.1f, 21.6f)
            cubicTo(7.6f, 21.6f, 4.4f, 18.6f, 4.4f, 14.4f)
            cubicTo(4.4f, 12.4f, 5.2f, 10.8f, 6.4f, 9.6f)
            cubicTo(6.8f, 12.5f, 8.2f, 14.1f, 10.3f, 14.1f)
            cubicTo(12.2f, 14.1f, 13.2f, 12.2f, 12f, 10.6f)
            cubicTo(10.3f, 8.3f, 8.1f, 6.1f, 10f, 2.5f)
            close()
        }
    }
    Canvas(Modifier.size(32.dp).clip(RoundedCornerShape(8.dp))
        .background(if (saved) Color(0xff58362a) else Color(0xff373739))
        .toggleable(saved, role = Role.Checkbox) { toggle() }
        .semantics { contentDescription = "Watchlist for $name" }.padding(7.dp)) {
        scale(size.width / 24f, pivot = Offset.Zero) {
            if (saved) drawPath(path, coral)
            drawPath(path, if (saved) coral else Color(0xffeeeeef),
                style = Stroke(width = 1.9f, join = StrokeJoin.Round))
        }
    }
}
