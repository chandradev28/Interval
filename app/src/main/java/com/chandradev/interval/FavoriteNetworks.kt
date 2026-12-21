package com.chandradev.interval

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.selection.selectable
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import coil3.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

internal fun withoutNetworks(pins: Set<String>) = pins.filterNot { it.startsWith("Network/") }.toSet()

private val networkLabels = networkGroups.values.flatMap { it.entries }.associate { it.key to it.value }

// Settings and Discover share one ordered directory. Keep IDs from outside the
// featured groups too, since a favorite may have been picked through A–Z search.
internal fun favoriteNetworkGroups(pins: Set<String>, market: String?, selected: String,
    savedName: (Int) -> String? = { null }): Map<String, List<BrowseOption>> {
    val ids = pins.mapNotNull {
        if (it.startsWith("Network/")) it.substringAfter('/').toIntOrNull()?.takeIf { id -> id > 0 } else null
    }.toSet()
    val order = (listOfNotNull("Global Streamers", market, "Other Streamers") + networkGroups.keys.sorted()).distinct()
    return buildMap {
        if (ids.isNotEmpty()) put(selected, ids.map { id ->
            BrowseOption(id, savedName(id) ?: networkLabels[id].orEmpty())
        }.sortedBy { it.label.lowercase() })
        for (heading in order) {
            val options = networkGroups[heading]?.filterKeys { it !in ids }?.map { BrowseOption(it.key, it.value) }.orEmpty()
            if (options.isNotEmpty()) put(heading, options)
        }
    }
}

@Composable
internal fun FavoriteNetworks(library: Library, back: () -> Unit) {
    val api = LocalConnections.current
    val focus = LocalFocusManager.current
    var query by rememberSaveable { mutableStateOf("") }
    val term = query.trim()
    val pins = library.pinnedBrands
    val groups = remember(pins, library.market) {
        favoriteNetworkGroups(pins, regions[library.market], "Selected", library::networkLabel)
    }
    val hasPins = "Selected" in groups
    val list = rememberLazyListState()
    var hits by remember(term) { mutableStateOf(emptyList<BrowseOption>()) }
    var more by remember(term) { mutableStateOf(false) }
    var loading by remember(term) { mutableStateOf(term.isNotEmpty()) }
    var error by remember(term) { mutableStateOf(false) }
    var page by remember(term) { mutableIntStateOf(0) }
    var retry by remember { mutableIntStateOf(0) }
    BackHandler(query.isNotEmpty()) { query = ""; focus.clearFocus() }
    LaunchedEffect(term, page, retry) {
        if (page == 0) list.scrollToItem(0)
        if (term.isEmpty()) return@LaunchedEffect
        loading = true
        error = false
        try {
            if (page == 0) delay(250)
            val batch = api.directoryIndex.page(Directory.Network, "", term, page * 60)
            hits = if (page == 0) batch else hits + batch
            more = batch.size == 60
        } catch (e: CancellationException) { throw e } catch (_: Exception) {
            error = true
        } finally { loading = false }
    }
    val matches = remember(term, groups, hits) {
        if (term.isBlank()) emptyList() else {
            val local = groups.values.flatten().filter { it.label.contains(term, ignoreCase = true) }
            (local + hits).distinctBy { it.id }
        }
    }
    val networks = rememberDockBackdrop()
    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize().dockSource(networks), state = list, contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 90.dp)) {
            item("intro") {
                Row(Modifier.fillMaxWidth().height(52.dp), horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically) {
                    IconButton({ focus.clearFocus(); back() }, Modifier.size(44.dp)) {
                        Icon(Icons.Rounded.ChevronLeft, "Back", Modifier.size(28.dp), tint = accentText)
                    }
                    if (hasPins) Box(Modifier.clip(pill).background(cardColor)
                        .border(1.dp, pageText.copy(.12f), pill).clickable(role = Role.Button) { library.clearNetworkPins() }
                        .heightIn(min = 44.dp).padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
                        Text("Clear All", fontFamily = outfit, fontWeight = FontWeight.Medium, fontSize = 17.sp, color = Color(0xffff676c))
                    }
                }
                Text("Favorite Networks", Modifier.padding(top = 10.dp, bottom = 8.dp),
                    fontFamily = outfit, fontSize = 33.sp, lineHeight = 38.sp, letterSpacing = (-.8).sp,
                    fontWeight = FontWeight.Bold)
                if (term.isEmpty()) {
                    Text("Networks originally aired or commissioned a show. Streaming availability can change over time. Your favorites appear in TV Guide and at the top of Browse by TV Network in Discover. Your region appears first among the countries.",
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(cardColor)
                            .padding(horizontal = 20.dp, vertical = 14.dp),
                        fontFamily = outfit, fontSize = 13.sp, lineHeight = 18.sp, color = pageMuted)
                }
            }
            val sections = if (term.isEmpty()) groups else if (matches.isEmpty()) emptyMap() else mapOf("Results" to matches)
            sections.forEach { (label, entries) ->
                item("heading/$label") {
                    Spacer(Modifier.height(14.dp))
                    PreferenceHeading(label)
                }
                itemsIndexed(entries, key = { _, network -> "network/${network.id}" }) { index, network ->
                    val key = "Network/${network.id}"
                    NetworkChoice(network, index == 0, index == entries.lastIndex, key in pins, term.isNotEmpty()) {
                        library.pinBrand(key, it)
                    }
                }
            }
            if (term.isNotEmpty()) item("paging") {
                Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
                    when {
                        loading -> CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp, color = accentText)
                        error -> TextButton({ retry++ }) { Text("Retry worldwide search", color = accentText) }
                        more -> LaunchedEffect(hits.size) { loading = true; page++ }
                        matches.isEmpty() -> Text("No matching networks", color = pageMuted)
                    }
                }
            }
        }
        CompositionLocalProvider(LocalGlassSource provides networks) {
            NetworkSearch(query, Modifier.align(Alignment.BottomCenter).padding(horizontal = 28.dp, vertical = 12.dp)) {
                query = it
            }
        }
    }
}

@Composable
private fun NetworkChoice(item: BrowseOption, first: Boolean, last: Boolean, picked: Boolean, searching: Boolean,
    toggle: (String) -> Unit) {
    val data = rememberBrand(Directory.Network, item).data ?: item
    val top = if (first) 26.dp else 0.dp
    val bottom = if (last) 26.dp else 0.dp
    val name = data.label.ifBlank { "Network #${item.id}" }
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(top, top, bottom, bottom)).background(cardColor)
        .toggleable(picked, role = Role.Checkbox) { toggle(name) }) {
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 20.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(44.dp, 26.dp).clip(RoundedCornerShape(6.dp))
                .background(if (data.image == null) pageText.copy(.08f) else Color(0xfff7f7f8)),
                contentAlignment = Alignment.Center) {
                if (data.image != null) AsyncImage(data.image, null, Modifier.fillMaxSize().padding(2.dp), contentScale = ContentScale.Fit)
                else Icon(Icons.Rounded.LiveTv, null, Modifier.size(17.dp), tint = pageMuted)
            }
            Column(Modifier.weight(1f)) {
                Text(name, fontSize = 17.sp, lineHeight = 21.sp, fontFamily = outfit, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (searching && data.country != null) Text(data.country, color = pageMuted, fontSize = 12.sp)
            }
            if (picked) Icon(Icons.Rounded.Check, null, Modifier.size(20.dp), tint = accentText)
        }
        if (!last) HorizontalDivider(Modifier.align(Alignment.BottomCenter).padding(start = 76.dp, end = 20.dp),
            color = pageText.copy(.12f))
    }
}

@Composable
private fun NetworkSearch(value: String, modifier: Modifier, change: (String) -> Unit) {
    val focus = LocalFocusManager.current
    BasicTextField(value, change, modifier.fillMaxWidth().actionSurface(pill, if (LocalNight.current) Color(0xff212123) else Color.White)
        .border(1.dp, pageText.copy(.13f), pill).heightIn(min = 48.dp),
        textStyle = TextStyle(fontFamily = outfit, fontSize = 17.sp, color = pageText),
        singleLine = true, cursorBrush = SolidColor(accentText),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
        decorationBox = { inner ->
            Row(Modifier.padding(start = 13.dp, end = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Search, null, Modifier.size(22.dp), tint = pageText)
                Box(Modifier.padding(start = 6.dp).weight(1f)) {
                    if (value.isEmpty()) Text("Search networks", fontSize = 17.sp, color = pageMuted, fontFamily = outfit)
                    inner()
                }
                if (value.isNotEmpty()) IconButton({ change("") }, Modifier.size(38.dp)) {
                    Icon(Icons.Rounded.Close, "Clear search", Modifier.size(20.dp))
                }
            }
        })
}
