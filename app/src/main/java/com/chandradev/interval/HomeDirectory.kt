package com.chandradev.interval

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import kotlinx.coroutines.*
import org.json.JSONObject
import java.time.LocalDate

internal data class BrowseOption(val id: Int, val label: String, val image: String? = null, val market: String = "IN")

// Curated entry points. Fetch current names, artwork and titles by ID.
private fun featured(kind: Directory) = when (kind) {
    Directory.Network -> listOf(49, 2552, 213, 2739, 1024, 174, 453, 67, 6, 2, 16, 4, 19, 3353)
    Directory.Studio -> listOf(2, 420, 174, 3, 41077, 4, 33, 5, 25, 521, 9993, 128064)
    Directory.Collection -> listOf(86311, 1241, 10, 9485, 119, 131292, 295, 645, 87359, 89137, 10194, 8650)
    else -> emptyList()
}

private fun JSONObject.option(): BrowseOption? {
    val id = optInt("id").takeIf { it > 0 } ?: return null
    val label = text("name") ?: return null
    return BrowseOption(id, label, image("logo_path", "w300") ?: image("poster_path","w185"))
}

private suspend fun Connections.featuredOptions(kind: Directory, preview: Boolean): List<BrowseOption> {
    val endpoint = when (kind) {
        Directory.Studio -> "company"
        Directory.Network -> "network"
        else -> "collection"
    }
    val keys = featured(kind).take(if (preview) 4 else 20)
    val options = mutableListOf<BrowseOption>()
    var failure: Exception? = null
    for (batch in keys.chunked(4)) {
        options += coroutineScope {
            batch.map { id -> async {
                val path = "$endpoint/$id"
                directoryCache[path] ?: try {
                    query(path).option()?.also { directoryCache[path] = it }
                } catch (e: CancellationException) { throw e } catch (e: Exception) {
                    failure = e
                    null
                 }
            } }.awaitAll().filterNotNull()
        }
    }
    if (options.isEmpty()) failure?.let { throw it }
    return options
}

private suspend fun Connections.platforms(shows: Boolean, preview: Boolean): List<BrowseOption> {
    val type = if (shows) "tv" else "movie"
    val options = mutableListOf<BrowseOption>()
    for (region in if (preview) listOf("IN") else listOf("IN", "US")) {
        val data = try {
            query("watch/providers/$type?watch_region=$region&language=en-US")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (options.isEmpty()) throw e
            continue
        }
        options += shortlist(data.rows("results").mapNotNull { it.service() }, region)
            .map { BrowseOption(it.id, it.name, it.logo, region) }
    }
    return options.distinctBy { it.id }
}

@Composable
internal fun previewImages(kind: Directory): List<String> {
    val connections = LocalConnections.current
    val images by produceState(emptyList<String>(), kind, connections.revision) {
        try {
            val options = if (kind == Directory.Platform) connections.platforms(false, true)
                else connections.featuredOptions(kind, true)
            value = options.mapNotNull { it.image }
        } catch (e: CancellationException) { throw e } catch (_: Exception) { /* retain artwork */ }
    }
    return images
}

internal fun directoryRequest(kind: Directory, id: Int, shows: Boolean, market: String): Discover =
    when (kind) {
        Directory.Year -> Discover(tv = shows, year = id)
        Directory.Genre -> Discover(tv = shows, genre = id)
        Directory.Network -> Discover(tv = true, network = id)
        Directory.Studio -> Discover(tv = shows, company = id)
        Directory.Platform -> Discover(tv = shows, services = id.toString(), market = market)
        Directory.Collection -> error("Collections use their ordered parts")
    }

@Composable
internal fun HomeDirectory(destination: String, library: Library, lift: PosterLift, onOpen: OpenTitle,
    back: () -> Unit, active: Boolean) {
    val shelf = HomeShelf.entries.find { it.name == destination }
    val kind = Directory.entries.find { it.name == destination }
    var id by rememberSaveable { mutableIntStateOf(0) }
    var name by rememberSaveable { mutableStateOf("") }
    var market by rememberSaveable { mutableStateOf("IN") }
    var shows by rememberSaveable { mutableStateOf(kind == Directory.Network) }
    var query by rememberSaveable { mutableStateOf("") }
    val returnToList: () -> Unit = { if (id != 0) id = 0 else back() }
    BackHandler(active && id != 0, returnToList)
    Column(Modifier.fillMaxSize().background(Color.Black).imePadding()) {
        PageHeader(shelf?.label ?: if (id != 0) name else "Browse by ${kind?.label}", returnToList)
        if (!LocalConnections.current.enabled(Provider.TMDB)) {
            Text("Connect TMDB in Profile to browse.", Modifier.padding(18.dp))
            return@Column
        }
        if (shelf != null) {
            DirectoryGrid(Discover(tv = shelf.shows, market = library.market, shelf = shelf), library, lift, onOpen)
        } else if (kind != null) {
            if (kind != Directory.Network && kind != Directory.Collection) {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(false,true).forEach { tv ->
                        FilterPill(if (tv) "TV shows" else "Movies", shows == tv) {
                            if (tv != shows && kind in listOf(Directory.Genre, Directory.Platform)) id = 0
                            shows = tv
                        }
                    }
                }
            }
            if (id == 0) {
                if (kind in listOf(Directory.Collection, Directory.Studio)) {
                    GlassSearchField(query, "Search by name", Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) { query = it }
                }
                key(shows, query) {
                    DirectoryOptions(kind, shows, query.trim()) {
                        id = it.id
                        name = it.label
                        market = it.market
                    }
                }
            } else if (kind == Directory.Collection) {
                val titles = loadExtra("collection/$id", ::collectionParts)
                if (titles != null) {
                    if (titles.isEmpty()) Text("No titles listed.", Modifier.padding(16.dp))
                    else MovieGrid(titles, library, lift, onOpen)
                }
            } else {
                key(id, shows) { DirectoryGrid(directoryRequest(kind, id, shows, market), library, lift, onOpen) }
            }
        }
    }
}

@Composable
private fun DirectoryGrid(request: Discover, library: Library, lift: PosterLift, onOpen: OpenTitle) {
    val results = rememberResults(request) ?: return
    MovieGrid(results.titles, library, lift, onOpen, footer = {
        if (results.titles.isEmpty() && !results.loading && results.message == null && !results.more)
            Text("No titles listed.", color = muted)
        AutoResultsFooter(results)
    })
}

@Composable
private fun DirectoryOptions(kind: Directory, shows: Boolean, query: String, select: (BrowseOption) -> Unit) {
    val connections = LocalConnections.current
    var options by remember { mutableStateOf(emptyList<BrowseOption>()) }
    var issue by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    var retry by remember { mutableIntStateOf(0) }
    var page by remember { mutableIntStateOf(1) }
    var more by remember { mutableStateOf(false) }
    LaunchedEffect(connections.revision, retry, page) {
        loading = true
        issue = null
        try {
            val type = if (shows) "tv" else "movie"
            val next = when (kind) {
                Directory.Year -> (LocalDate.now().year downTo (if (shows) 1930 else 1888)).map { BrowseOption(it, it.toString()) }
                Directory.Genre -> connections.query("genre/$type/list?language=en")
                    .rows("genres").mapNotNull { it.option() }
                Directory.Platform -> connections.platforms(shows, false)
                else -> if (query.isBlank()) connections.featuredOptions(kind, false) else {
                    if (page == 1) delay(350)
                    val endpoint = if (kind == Directory.Studio) "company" else "collection"
                    val data = connections.query("search/$endpoint?query=${encoded(query)}&page=$page")
                    more = page < minOf(500, data.optInt("total_pages"))
                    data.rows("results").mapNotNull { it.option() }
                }
            }
            options = (if (page == 1) next else options + next).distinctBy { it.id }
        } catch (e: CancellationException) { throw e } catch (e: Exception) { issue = providerHint(e) }
        finally { loading = false }
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp,
        top = 6.dp, bottom = 185.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        items(options, key = { it.id }) { option ->
            Row(Modifier.fillMaxWidth().glass().clickable { select(option) }.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                if (option.image != null) {
                    val poster = kind == Directory.Collection
                    val logo = kind == Directory.Network || kind == Directory.Studio
                    AsyncImage(option.image, null, Modifier.size(52.dp, if (poster) 78.dp else 52.dp)
                        .clip(RoundedCornerShape(10.dp)).background(if (logo) Color.White else Color.Transparent)
                        .padding(if (logo) 4.dp else 0.dp), contentScale = if (poster) ContentScale.Crop else ContentScale.Fit)
                } else Icon(kind.icon, null, tint = sun)
                Text(option.label, Modifier.weight(1f), fontSize = 16.sp, fontWeight = FontWeight.Medium)
                Icon(Icons.Rounded.ChevronRight, null, tint = muted)
            }
        }
        item {
            when {
                loading -> LinearProgressIndicator(Modifier.fillMaxWidth(), color = sun)
                issue != null -> GlassButton({ retry++ }) { Text("$issue · Retry") }
                more -> LaunchedEffect(page) { loading = true; page++ }
                options.isEmpty() -> Text("No matches found.", color = muted)
            }
        }
    }
}
