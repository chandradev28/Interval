package com.chandradev.interval

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage

private val ink = Color(0xff101014)
private val coral = Color(0xffff9278)
private val muted = Color(0xffb9b8c1)
private val pill = RoundedCornerShape(50)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val prefs = getSharedPreferences("library", MODE_PRIVATE)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = coral, background = ink)) {
                var saved by remember { mutableStateOf(prefs.getStringSet("saved", null).orEmpty()) }
                var watched by remember { mutableStateOf(prefs.getStringSet("watched", null).orEmpty()) }
                Interval(saved, watched, { id ->
                    saved = saved.toggle(id)
                    prefs.edit().putStringSet("saved", saved).apply()
                }, { id ->
                    watched = watched.toggle(id)
                    prefs.edit().putStringSet("watched", watched).apply()
                })
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Interval(saved: Set<String>, watched: Set<String>, save: (String) -> Unit, watch: (String) -> Unit) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var shelf by rememberSaveable { mutableStateOf(Shelf.All) }
    var query by rememberSaveable { mutableStateOf("") }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    val tabs = listOf("Discover", "Watchlist", "Watched", "Search")
    val icons = listOf(Icons.Rounded.Explore, Icons.Rounded.Bookmark, Icons.Rounded.CheckCircle, Icons.Rounded.Search)
    val titles = selectTitles(shelf, if (tab == 3) query else "", when (tab) {
        1 -> saved
        2 -> watched
        else -> null
    })
    Surface(color = ink, contentColor = Color.White) {
        Box(Modifier.fillMaxSize().safeDrawingPadding().imePadding()) {
            Column(Modifier.padding(horizontal = 18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 16.dp)) {
                    Text(tabs[tab], fontSize = 32.sp, fontWeight = FontWeight.Bold, letterSpacing = (-1).sp,
                        modifier = Modifier.weight(1f))
                    Text("Interval", color = coral, fontWeight = FontWeight.Bold)
                }
                if (tab == 3) OutlinedTextField(query, { query = it }, singleLine = true,
                    placeholder = { Text("Find movies and shows") }, shape = pill,
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp))
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Shelf.entries.forEach {
                        FilterChip(shelf == it, { shelf = it }, { Text(it.label) }, shape = pill,
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Color.White,
                                selectedLabelColor = ink))
                    }
                }
                if (titles.isEmpty()) {
                    Text(when (tab) {
                        1 -> "Use the bookmark on a poster to save it here."
                        2 -> "Open a title and mark it watched to add it here."
                        else -> "No matches in this sample. Try a different title or filter."
                    }, color = muted)
                }
                key(tab, shelf, query) {
                    LazyVerticalGrid(GridCells.Fixed(2), horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalArrangement = Arrangement.spacedBy(22.dp),
                        contentPadding = PaddingValues(bottom = 120.dp)) {
                        items(titles, key = { it.id }) { title ->
                            Column(Modifier.clip(RoundedCornerShape(16.dp)).clickable { selected = title.id }) {
                                Box {
                                    Poster(title, Modifier.fillMaxWidth().aspectRatio(2f / 3).clip(RoundedCornerShape(16.dp)))
                                    IconToggleButton(title.id in saved, { save(title.id) },
                                        modifier = Modifier.align(Alignment.TopEnd).padding(4.dp)) {
                                        Icon(if (title.id in saved) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                                            "Watchlist for ${title.name}", tint = if (title.id in saved) coral else Color.White,
                                            modifier = Modifier.background(Color.Black.copy(.72f), pill).padding(7.dp).size(21.dp))
                                    }
                                }
                                Text(title.name, fontWeight = FontWeight.SemiBold, maxLines = 1,
                                    overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 9.dp))
                                Text("${title.year}  ·  ${title.genre}", color = muted, fontSize = 13.sp)
                            }
                        }
                    }
                }
            }
            Row(Modifier.align(Alignment.BottomCenter).padding(horizontal = 12.dp, vertical = 10.dp)
                .clip(pill).background(Color(0xf029292f)).border(1.dp, Color.White.copy(.12f), pill).padding(5.dp)) {
                tabs.forEachIndexed { index, label ->
                    Column(Modifier.weight(1f).clip(pill)
                        .background(if (index == tab) Color.White.copy(.12f) else Color.Transparent)
                        .clickable { tab = index; shelf = Shelf.All }.padding(vertical = 9.dp),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(icons[index], null, tint = if (index == tab) coral else muted)
                        Text(label, fontSize = 11.sp, maxLines = 1)
                    }
                }
            }
        }
    }
    catalog.find { it.id == selected }?.let { title ->
        ModalBottomSheet(onDismissRequest = { selected = null }, containerColor = ink,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 32.dp)) {
                Box {
                    Poster(title, Modifier.fillMaxWidth().height(340.dp))
                    Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(Color.Transparent, ink))))
                    Text(title.name, modifier = Modifier.align(Alignment.BottomStart).padding(horizontal = 22.dp),
                        fontWeight = FontWeight.Bold, fontSize = 32.sp, lineHeight = 36.sp)
                }
                Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text("${title.year}   ·   ${if (title.series) "TV Series" else "Movie"}   ·   ${title.genre}", color = muted)
                    Text(title.overview, lineHeight = 24.sp)
                    Button({ watch(title.id) }, Modifier.fillMaxWidth()) {
                        Text(if (title.id in watched) "Undo watched" else "Mark as watched")
                    }
                    OutlinedButton({ save(title.id) }, Modifier.fillMaxWidth()) {
                        Text(if (title.id in saved) "Remove from watchlist" else "Add to watchlist")
                    }
                    Text("This product uses the TMDB API but is not endorsed or certified by TMDB.",
                        fontSize = 12.sp, color = muted)
                }
            }
        }
    }
}

@Composable
private fun Poster(title: Title, modifier: Modifier) {
    Box(modifier.background(Color(0xff25242b)), contentAlignment = Alignment.Center) {
        Icon(Icons.Rounded.Theaters, null, tint = muted)
        AsyncImage("https://image.tmdb.org/t/p/w500/${title.poster}.jpg", null,
            modifier = Modifier.matchParentSize(), contentScale = ContentScale.Crop)
    }
}
