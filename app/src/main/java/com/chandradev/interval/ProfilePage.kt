package com.chandradev.interval

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun ProfilePage(
    library: Library, place: String, onPlace: (String) -> Unit,
    back: () -> Unit, navigate: (Section) -> Unit
) {
    var edit by rememberSaveable { mutableStateOf(false) }
    var locations by remember { mutableStateOf(false) }
    var showProviders by rememberSaveable { mutableStateOf(false) }
    val connections = LocalConnections.current
    BackHandler(enabled = showProviders) { showProviders = false }
    Surface(Modifier.fillMaxSize(), color = ink, contentColor = Color.White) {
        Column(Modifier.fillMaxSize().topGlow().navigationBarsPadding()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) {
            PageHeader("Profile", back)
            Column(Modifier.verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, bottom = 28.dp)) {
                Row(Modifier.fillMaxWidth().padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Box(Modifier.size(70.dp).background(Brush.linearGradient(
                        listOf(Color(0xfff497ae), Color(0xff574077))), CircleShape),
                        contentAlignment = Alignment.Center) {
                        Text(library.displayName.take(1).uppercase(), fontSize = 30.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(library.displayName, fontSize = 22.sp, fontWeight = FontWeight.SemiBold,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val episodes = library.titles.filter { it.series }.sumOf { library.progress(it).episodes.size }
                        val films = library.titles.count { !it.series && it.id in library.watched }
                        Text("$films movies · $episodes episodes", color = muted, fontSize = 13.sp)
                    }
                    IconButton({ edit = true }, Modifier.size(42.dp).glass(CircleShape)) { Icon(Icons.Rounded.Edit, "Edit name", tint = lavender) }
                }
                ProfileGroup("Your library") {
                    ProfileItem(Icons.Rounded.Bookmark, "Watchlist", library.saved.size.toString()) {
                        navigate(Section.Watchlist)
                    }
                    ProfileItem(Icons.Rounded.CheckCircle, "Watched", library.watched.size.toString()) {
                        navigate(Section.Watched)
                    }
                    ProfileItem(Icons.Rounded.Favorite, "Favorites", library.favorites.size.toString()) {
                        navigate(Section.Favorites)
                    }
                }
                ProfileGroup("Settings") {
                    ProfileItem(Icons.Rounded.Key, "API keys", "${connections.count} connected") {
                        showProviders = true
                    }
                    Box {
                        ProfileItem(Icons.Rounded.LocationOn, "Location", place.substringAfterLast(", ")) {
                            locations = true
                        }
                        GlassMenu(locations, { locations = false }) {
                            places.forEach { city ->
                                GlassItem(text = { Text(city) }, onClick = {
                                    onPlace(city)
                                    locations = false
                                })
                            }
                        }
                    }
                    Preference("Show audience scores", library.showScores, library::toggleScores)
                    Preference("Hide watched on Home and TV Shows", library.hideWatched, library::toggleHideWatched)
                    Preference("Autoplay muted trailers", library.autoTrailers, library::toggleTrailers)
                    Preference("Reduce poster motion", library.reduceMotion, library::toggleMotion)
                }
                Text("Interval 0.6.0  ·  Saved on this device", Modifier.padding(top = 22.dp),
                    color = muted, fontSize = 13.sp)
                Text("Streaming availability for India via JustWatch and TMDB. Offline selections use artwork from MetaHub, Box Office Türkiye, TMDB and District.",
                    Modifier.padding(top = 7.dp), color = muted, fontSize = 12.sp, lineHeight = 17.sp)
                Text("This product uses the TMDB API but is not endorsed or certified by TMDB.",
                    Modifier.padding(top = 5.dp), color = muted, fontSize = 12.sp, lineHeight = 17.sp)
            }
        }
    }
    if (showProviders) ProviderPage(connections) { showProviders = false }
    if (edit) {
        var draft by rememberSaveable { mutableStateOf(library.displayName) }
        GlassDialog(onDismissRequest = { edit = false }, title = { Text("Edit profile") },
            text = {
                OutlinedTextField(draft, { draft = it.take(32) }, modifier = Modifier.glass(), shape = RoundedCornerShape(18.dp), singleLine = true, label = { Text("Display name") })
            },
            confirmButton = {
                GlassButton({ library.rename(draft); edit = false }, enabled = draft.isNotBlank()) { Text("Save") }
            },
            dismissButton = { GlassButton({ edit = false }) { Text("Cancel") } })
    }
}

@Composable
private fun ProfileGroup(label: String, content: @Composable ColumnScope.() -> Unit) {
    Text(label, Modifier.padding(top = 20.dp, bottom = 10.dp), fontSize = 17.sp,
        fontWeight = FontWeight.SemiBold)
    Column(Modifier.fillMaxWidth().glass(), content = content)
}

@Composable
private fun ProfileItem(icon: ImageVector, label: String, value: String, action: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = action).heightIn(min = 55.dp)
        .padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(11.dp)) {
        Icon(icon, null, Modifier.size(21.dp), tint = lavender)
        Text(label, Modifier.weight(1f), fontSize = 15.sp)
        Text(value, color = muted, fontSize = 14.sp)
        Icon(Icons.Rounded.ChevronRight, null, Modifier.size(18.dp), tint = muted)
    }
}

@Composable
private fun Preference(label: String, enabled: Boolean, toggle: () -> Unit) {
    Row(Modifier.fillMaxWidth().toggleable(enabled, role = Role.Switch) { toggle() }
        .heightIn(min = 58.dp).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(label, Modifier.weight(1f), fontSize = 15.sp)
        GlassSwitch(enabled)
    }
}
