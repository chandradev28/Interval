package com.chandradev.interval

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import org.json.JSONObject

internal data class BrowseOption(val id: Int, val label: String, val image: String? = null, val market: String = "IN",
    val country: String? = null)

// Curated entry points. Fetch current names, artwork and titles by ID.
internal val featuredFranchises = listOf(1241, 10, 86311, 9485, 119, 131292, 295, 645, 87359, 89137, 10194, 8650)

private fun featured(kind: Directory) = when (kind) {
    Directory.Network -> listOf(49, 2552, 213, 2739, 1024, 174, 453, 67, 6, 2, 16, 4, 19, 3353)
    Directory.Studio -> listOf(2, 420, 174, 3, 41077, 4, 33, 5, 25, 521, 9993, 128064)
    Directory.Collection -> featuredFranchises
    else -> emptyList()
}

internal fun JSONObject.option(): BrowseOption? {
    val id = optInt("id").takeIf { it > 0 } ?: return null
    val label = text("name") ?: return null
    return BrowseOption(id, label, image("logo_path", "w300") ?: image("poster_path","w185"), country = text("origin_country"))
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
                    val option = if (kind == Directory.Collection) {
                        val data = collection(CollectionSource(movieId = id))
                        BrowseOption(id, data.name, data.poster ?: data.covers.firstOrNull())
                    } else query(path).option()
                    option?.also { directoryCache[path] = it }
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

internal suspend fun Connections.platforms(shows: Boolean, preview: Boolean): List<BrowseOption> {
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
    if (kind == Directory.Collection) {
        CollectionBrowser(library, lift, onOpen, back, active)
        return
    }
    if (kind != null) {
        BrowseDirectory(kind, library, lift, onOpen, back, active)
        return
    }
    if (shelf != null) Column(Modifier.fillMaxSize().background(Color.Black)) {
        PageHeader(shelf.label, back)
        if (LocalConnections.current.enabled(Provider.TMDB)) {
            DirectoryGrid(Discover(tv = shelf.shows, market = library.market, shelf = shelf), library, lift, onOpen)
        } else Text("Connect TMDB in Settings to browse.", Modifier.padding(18.dp))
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
