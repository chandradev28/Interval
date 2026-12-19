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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

internal data class Credit(val title: Title, val roles: String, val acting: String = "",
    val crew: String = "", val popularity: Double = 0.0)
internal data class Biography(
    val name: String, val photo: String?, val summary: String?, val facts: List<Pair<String, String>>,
    val credits: List<Credit>
)

internal fun biography(data: JSONObject, person: Actor): Biography {
    val credits = data.optJSONObject("combined_credits")
    val roles = linkedMapOf<String, MutableSet<String>>()
    val cast = mutableMapOf<String, MutableSet<String>>()
    val jobs = mutableMapOf<String, MutableSet<String>>()
    val popularity = mutableMapOf<String, Double>()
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
            val bucket = if (group == "cast") cast else jobs
            bucket.getOrPut(work.id) { linkedSetOf() }.add(role)
            popularity[work.id] = entry.optDouble("popularity", 0.0)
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
            Credit(it, roles.getValue(it.id).joinToString(" · "), cast[it.id].orEmpty().joinToString(" / "),
                jobs[it.id].orEmpty().joinToString(" / "), popularity[it.id] ?: 0.0)
        })
}

internal fun collectionParts(data: JSONObject): List<Title> =
    data.rows("parts").sortedBy { it.text("release_date") ?: "9999" }
        .mapNotNull { it.asTitle(false) }.distinctBy { it.id }

@Composable
internal fun <T : Any> loadExtra(path: String, parse: (JSONObject) -> T): T? {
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
internal fun FranchisePage(collection: MovieCollection, library: Library, back: () -> Unit,
    navigate: (Section) -> Unit, onWork: (Title) -> Unit) {
    val dock = remember { DockScroll() }
    val lift = rememberPosterLift()
    Surface(Modifier.fillMaxSize(), color = ink, contentColor = Color.White) {
        Box(Modifier.fillMaxSize().nestedScroll(dock).liftOverlay(lift)) {
            Column(Modifier.fillMaxSize().topGlow()) {
                PageHeader(collection.name, back)
                val parts = loadExtra("collection/${collection.id}", ::collectionParts)
                if (parts != null) {
                    if (parts.isEmpty()) Text("No titles listed.", Modifier.padding(16.dp))
                    else CompositionLocalProvider(LocalDockScroll provides dock) {
                        MovieGrid(parts, library, lift, { work, _ -> onWork(work) })
                    }
                }
            }
            IntervalDock(dock, library, navigate, pageLabel = "Library")
        }
    }
}

internal fun studioMatch(data: JSONObject, name: String): Int? =
    data.rows("results").filter { it.text("name")?.equals(name, true) == true }
        .map { it.optInt("id") }.filter { it > 0 }.distinct().singleOrNull()
