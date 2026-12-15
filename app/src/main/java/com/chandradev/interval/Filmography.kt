package com.chandradev.interval

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

internal data class Credit(val title: Title, val roles: String)
internal data class Biography(
    val name: String, val photo: String?, val summary: String?, val facts: List<Pair<String, String>>,
    val credits: List<Credit>
)

internal fun biography(data: JSONObject, person: Actor): Biography {
    val credits = data.optJSONObject("combined_credits")
    val roles = linkedMapOf<String, MutableSet<String>>()
    val titles = linkedMapOf<String, Title>()
    for (group in listOf("cast", "crew")) {
        for (entry in credits?.rows(group).orEmpty()) {
            val tv = when (entry.text("media_type")) {
                "movie" -> false
                "tv" -> true
                else -> continue
            }
            val work = entry.asTitle(tv) ?: continue
            titles.putIfAbsent(work.id, work)
            val role = entry.text(if (group == "cast") "character" else "job")
                ?: if (group == "cast") "Cast" else entry.text("department") ?: "Crew"
            roles.getOrPut(work.id) { linkedSetOf() }.add(role)
        }
    }
    val facts = buildList {
        data.text("known_for_department")?.let { add("Known for" to it) }
        displayDate(data.text("birthday"))?.let { add("Born" to it) }
        data.text("place_of_birth")?.let { add("Birthplace" to it) }
        displayDate(data.text("deathday"))?.let { add("Died" to it) }
        data.optJSONArray("also_known_as")?.let { names ->
            val aliases = (0 until names.length()).map { names.optString(it) }
                .filter { it.isNotBlank() && it != person.name }.distinct()
            if (aliases.isNotEmpty()) add("Also known as" to aliases.joinToString(", "))
        }
    }
    return Biography(data.text("name") ?: person.name, data.image("profile_path", "w500") ?: person.photo,
        data.text("biography"), facts, titles.values.sortedByDescending { it.year }.map {
            Credit(it, roles.getValue(it.id).joinToString(" · "))
        })
}

internal fun collectionParts(data: JSONObject): List<Title> =
    data.rows("parts").sortedBy { it.text("release_date") ?: "9999" }
        .mapNotNull { it.asTitle(false) }.distinctBy { it.id }

@Composable
private fun <T : Any> loadExtra(path: String, parse: (JSONObject) -> T): T? {
    val connections = LocalConnections.current
    var result by remember(path) { mutableStateOf<T?>(null) }
    var failed by remember(path) { mutableStateOf(false) }
    var retry by remember(path) { mutableIntStateOf(0) }
    LaunchedEffect(path, retry, connections.revision) {
        failed = false
        try {
            val response = connections.query(path)
            result = withContext(Dispatchers.Default) { parse(response) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failed = true
        }
    }
    if (failed) GlassButton({ retry++ }, Modifier.padding(vertical = 12.dp)) { Text("Couldn’t load · Retry") }
    else if (result == null) LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 16.dp), color = pink)
    return result
}

@Composable
internal fun CollectionRail(collection: MovieCollection, current: Title, library: Library, open: (Title) -> Unit) {
    val parts = loadExtra("collection/${collection.id}", ::collectionParts) ?: return
    TitleRail(collection.name, parts.filter { it.id != current.id && it.tmdbId != current.tmdbId }, library, open)
}

@Composable
internal fun PersonPage(person: Actor, library: Library, back: () -> Unit, navigate: (Section) -> Unit,
    onWork: (Title) -> Unit) {
    val haze = remember { HazeState() }
    val dock = remember { DockScroll() }
    var filter by rememberSaveable { mutableIntStateOf(0) }
    var query by rememberSaveable { mutableStateOf("") }
    Surface(Modifier.fillMaxSize(), color = ink, contentColor = Color.White) {
        Box(Modifier.fillMaxSize().nestedScroll(dock)) {
            Column(Modifier.fillMaxSize().hazeSource(haze).topGlow().imePadding()) {
                PageHeader(person.name, back)
                val info = loadExtra("person/${person.id}?append_to_response=combined_credits") { biography(it, person) }
                val works = remember(info, filter, query) {
                    info?.credits.orEmpty().filter {
                        (filter == 0 || (filter == 2) == it.title.series) &&
                            (it.title.name.contains(query.trim(), true) || it.roles.contains(query.trim(), true))
                    }
                }
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp,
                    end = 16.dp, top = 10.dp, bottom = 154.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    item {
                        Row(Modifier.fillMaxWidth().glass().padding(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            AsyncImage(info?.photo ?: person.photo, person.name,
                                Modifier.width(108.dp).aspectRatio(2f / 3f).clip(library.posterShape),
                                contentScale = ContentScale.Crop, alignment = Alignment.TopCenter)
                            Column(Modifier.weight(1f)) {
                                Text(info?.name ?: person.name, fontSize = 21.sp, fontWeight = FontWeight.SemiBold)
                                info?.facts?.filterNot { it.first == "Also known as" }?.forEach { (key, value) ->
                                    Text(key, Modifier.padding(top = 7.dp), fontSize = 12.sp, color = muted)
                                    Text(value, fontSize = 14.sp, lineHeight = 18.sp)
                                }
                            }
                        }
                    }
                    info?.summary?.let { summary -> item { Heading("Biography"); Synopsis(summary) } }
                    info?.facts?.firstOrNull { it.first == "Also known as" }?.let { aliases ->
                        item { Heading(aliases.first); Synopsis(aliases.second) }
                    }
                    if (info != null) {
                        item {
                            Heading("Filmography · ${info.credits.size}")
                            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf("All", "Movies", "TV shows").forEachIndexed { index, label ->
                                    FilterPill(label, filter == index) { filter = index }
                                }
                            }
                            GlassSearchField(query, "Find a title or role", Modifier.padding(top = 12.dp)) {
                                query = it
                            }
                        }
                        if (works.isEmpty()) item { Text("No matching credits.", color = muted) }
                        items(works, key = { it.title.id }) { credit ->
                            val work = credit.title
                            Row(Modifier.fillMaxWidth().glass().clickable { onWork(work) }.padding(9.dp),
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Poster(work, Modifier.width(library.posterWidth * .54f).aspectRatio(2f / 3f)
                                    .clip(library.posterShape))
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    val type = if (work.series) "TV show" else "Movie"
                                    Text(if (work.year > 0) "${work.year} · $type" else type, color = lavender, fontSize = 12.sp)
                                    Text(work.name, fontWeight = FontWeight.SemiBold)
                                    Text(credit.roles, color = muted, fontSize = 14.sp, lineHeight = 18.sp)
                                }
                            }
                        }
                    }
                }
            }
            IntervalDock(haze, dock, library, navigate)
        }
    }
}

internal fun studioMatch(data: JSONObject, name: String): Int? =
    data.rows("results").filter { it.text("name")?.equals(name, true) == true }
        .map { it.optInt("id") }.filter { it > 0 }.distinct().singleOrNull()

@Composable
internal fun StudioPage(studio: Studio, initialShows: Boolean, library: Library, back: () -> Unit,
    navigate: (Section) -> Unit, onWork: (Title) -> Unit) {
    val haze = remember { HazeState() }
    val dock = remember { DockScroll() }
    val lift = rememberPosterLift()
    var shows by rememberSaveable { mutableStateOf(initialShows) }
    Surface(Modifier.fillMaxSize(), color = ink, contentColor = Color.White) {
        Box(Modifier.fillMaxSize().nestedScroll(dock).liftOverlay(lift)) {
            Column(Modifier.fillMaxSize().hazeSource(haze).topGlow()) {
                PageHeader(studio.name, back)
                val id = studio.id ?: loadExtra("search/company?query=${encoded(studio.name)}") {
                    studioMatch(it, studio.name) ?: 0
                }
                if (id == 0) Text("No matching studio found.", Modifier.padding(18.dp), color = muted)
                if (id != null && id > 0) {
                    val info = loadExtra("company/$id") { it }
                    val results = rememberResults(Discover(tv = shows, company = id))
                    CompositionLocalProvider(LocalDockScroll provides dock) {
                        key(id, shows) {
                            MovieGrid(results?.titles.orEmpty(), library, lift, { work, _ -> onWork(work) }, header = {
                                Row(Modifier.fillMaxWidth().glass().padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                    val logo = info?.image("logo_path", "w300") ?: studio.logo
                                    if (logo != null) AsyncImage(logo, studio.name,
                                        Modifier.size(112.dp, 76.dp).glass(tint = Color.White.copy(.9f)).padding(9.dp),
                                        contentScale = ContentScale.Fit)
                                    Column(Modifier.weight(1f)) {
                                        Text(info?.text("name") ?: studio.name, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                                        listOfNotNull(info?.text("headquarters") ?: info?.text("origin_country"),
                                            info?.optJSONObject("parent_company")?.text("name")?.let { "Part of $it" })
                                            .forEach { Text(it, color = muted, fontSize = 13.sp) }
                                    }
                                }
                                info?.text("description")?.let { Synopsis(it) }
                                Heading("Productions")
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilterPill("Movies", !shows) { shows = false }
                                    FilterPill("TV shows", shows) { shows = true }
                                }
                            }, footer = {
                                if (results != null) {
                                    if (results.titles.isEmpty() && !results.loading && !results.more && results.message == null)
                                        Text(if (shows) "No TV shows listed." else "No movies listed.", color = muted)
                                    AutoResultsFooter(results)
                                } else Text("Connect TMDB in Profile to browse.", color = muted)
                            })
                        }
                    }
                }
            }
            IntervalDock(haze, dock, library, navigate)
        }
    }
}
