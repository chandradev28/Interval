package com.chandradev.interval

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect

private val frosted = HazeStyle(
    backgroundColor = ink, blurRadius = 24.dp, noiseFactor = .02f,
    tint = HazeTint(Color(0x42575555)), fallbackTint = HazeTint(Color(0xee48484b))
)

internal fun Modifier.frost(haze: HazeState): Modifier = clip(pill)
    .hazeEffect(haze, style = frosted).border(1.dp, Color.White.copy(.21f), pill)

@Composable
internal fun DetailDock(haze: HazeState, title: Title, library: Library, navigate: (Section) -> Unit) {
    var menu by remember { mutableStateOf(false) }
    var stats by remember { mutableStateOf(false) }
    var community by remember { mutableStateOf(false) }
    val context = LocalContext.current
    Row(Modifier.widthIn(max = 480.dp).fillMaxWidth().padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (title.series) {
            Box {
                IconButton({ menu = true }, Modifier.size(59.dp).frost(haze)) {
                    Icon(Icons.Rounded.Weekend, "Library", Modifier.size(30.dp), tint = pink)
                }
                LibraryMenu(menu, { menu = false }, navigate)
            }
            Spacer(Modifier.weight(1f))
        } else {
            Row(Modifier.weight(1f).frost(haze).padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically) {
                DockItem(Icons.Rounded.Movie, "Home") { navigate(Section.Home) }
                Box(Modifier.weight(1f)) {
                    Row {
                        DockItem(Icons.Rounded.Weekend, "Library") { menu = true }
                    }
                    LibraryMenu(menu, { menu = false }, navigate)
                }
                DockItem(Icons.Rounded.PieChart, "Statistics") { stats = true }
                DockItem(Icons.Rounded.Groups, "Community") { community = true }
            }
        }
        Box(Modifier.size(59.dp).frost(haze).clip(CircleShape)
            .clickable(role = Role.Button) { navigate(Section.Search) }.semantics { contentDescription = "Search" },
            contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(28.dp)) {
                scale(size.width / 28f, pivot = Offset.Zero) {
                    for (x in listOf(7f, 21f)) {
                        drawCircle(pink, 5.1f, Offset(x, 17.5f), style = Stroke(2.6f))
                        val inner = if (x < 14f) x + 2f else x - 2f
                        drawLine(pink, Offset(x, 12f), Offset(inner, 7.5f), 5f)
                        drawCircle(pink, 1.8f, Offset(inner, 4.5f))
                    }
                    drawLine(pink, Offset(10f, 12f), Offset(18f, 12f), 3f)
                }
            }
        }
    }
    if (stats) {
        val series = library.titles.count { it.series && it.id in library.watched }
        val films = library.titles.count { !it.series && it.id in library.watched }
        GlassDialog(onDismissRequest = { stats = false }, title = { Text("Statistics") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    listOf("Movies watched" to films, "Shows completed" to series,
                        "Watchlist" to library.saved.size, "Favorites" to library.favorites.size
                    ).forEach { (name, count) ->
                        Row(Modifier.fillMaxWidth().glass().padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Text(name, Modifier.weight(1f), fontSize = 15.sp)
                            Text(count.toString(), color = pink, fontSize = 20.sp)
                        }
                    }
                }
            }, confirmButton = { GlassButton({ stats = false }) { Text("Done") } })
    }
    if (community) {
        val id = title.facts.imdb
        GlassDialog(onDismissRequest = { community = false }, title = { Text("Community") },
            text = {
                Column {
                    if (id != null) GlassButton({
                        community = false
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.imdb.com/title/$id/reviews/")))
                    }) { Text("Read audience reviews on IMDb") }
                    GlassButton({
                        community = false
                        val text = title.name + if (id != null) " https://www.imdb.com/title/$id/" else ""
                        val share = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
                        context.startActivity(Intent.createChooser(share, "Share title"))
                    }) { Text("Share title") }
                }
            }, confirmButton = { GlassButton({ community = false }) { Text("Done") } })
    }
}

@Composable
private fun LibraryMenu(open: Boolean, close: () -> Unit, navigate: (Section) -> Unit) {
    GlassMenu(open, close) {
        listOf(Section.Watchlist, Section.Watched, Section.Favorites, Section.Shows).forEach { section ->
            GlassItem(text = { Text(section.label) }, onClick = {
                close()
                navigate(section)
            })
        }
    }
}

@Composable
private fun RowScope.DockItem(icon: ImageVector, label: String, action: () -> Unit) {
    Column(Modifier.weight(1f).heightIn(min = 59.dp).clip(pill).clickable(role = Role.Button, onClick = action),
        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, null, Modifier.size(26.dp))
        Text(label, fontSize = 10.sp, lineHeight = 13.sp, maxLines = 1)
    }
}
