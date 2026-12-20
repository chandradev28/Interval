package com.chandradev.interval

import androidx.compose.runtime.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import org.json.JSONObject
import java.util.Locale

internal fun matchingSearches(history: List<String>, query: String): List<String> {
    val term = query.trim()
    return history.filter { it.contains(term, ignoreCase = true) }
}

internal fun updatedSearches(previous: List<String>, raw: String, remove: Boolean): List<String> {
    val term = raw.trim()
    if (term.isEmpty()) return previous
    val rest = previous.filterNot { it.equals(term, ignoreCase = true) }
    return if (remove) rest else (listOf(term) + rest).take(5)
}

internal data class SearchWork(val title: Title, val score: String?, val votes: Int)
internal data class SearchPerson(val actor: Actor, val known: List<SearchWork>)
internal data class SearchCollection(val collection: MovieCollection, val summary: String)

internal fun JSONObject.searchWork(type: String? = text("media_type")): SearchWork? {
    if (type != "movie" && type != "tv") return null
    val title = asTitle(type == "tv") ?: return null
    val count = optInt("vote_count")
    val score = optDouble("vote_average", 0.0).takeIf { count > 0 && it > 0 && it <= 10 }
        ?.let { String.format(Locale.US, "%.2f", it) }
    return SearchWork(title, score, count)
}

internal fun JSONObject.searchPerson(): SearchPerson? {
    val id = optInt("id").takeIf { it > 0 } ?: return null
    val name = text("name") ?: return null
    val role = when (val department = text("known_for_department")) {
        "Acting" -> "Actor"
        "Directing" -> "Director"
        "Writing" -> "Writer"
        "Production" -> "Producer"
        else -> department ?: "Cast & Crew"
    }
    val credits = rows("known_for").mapNotNull { it.searchWork() }
    return SearchPerson(Actor(name, role, image("profile_path", "w342"), id), credits)
}

internal fun JSONObject.searchCollection(): SearchCollection? {
    val id = optInt("id").takeIf { it > 0 } ?: return null
    val name = text("name") ?: return null
    return SearchCollection(MovieCollection(id, name, image("poster_path", "w500"),
        image("backdrop_path", "w1280")), text("overview").orEmpty())
}

internal class SearchBatch<T> {
    var items by mutableStateOf(emptyList<T>())
    var loading by mutableStateOf(true)
    var error by mutableStateOf<String?>(null)
    var more by mutableStateOf(false)
    var page by mutableIntStateOf(1)
    var attempt by mutableIntStateOf(0)
}

// Keep the rails independent. A failed collection search must never discard title matches.
@Composable
internal fun <T> searchPages(
    endpoint: String, term: String, parse: (JSONObject) -> T?, identity: (T) -> Any
): SearchBatch<T> {
    val connections = LocalConnections.current
    val batch = remember(endpoint, term, connections.revision) { SearchBatch<T>() }
    LaunchedEffect(batch, batch.page, batch.attempt) {
        batch.loading = true
        batch.error = null
        try {
            if (batch.page == 1) delay(300)
            val data = connections.query("search/$endpoint?query=${encoded(term)}&include_adult=false&page=${batch.page}")
            val hits = data.rows("results").mapNotNull(parse)
            batch.items = (batch.items + hits).distinctBy(identity)
            batch.more = batch.page < minOf(500, data.optInt("total_pages"))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            batch.error = providerHint(e)
        } finally {
            batch.loading = false
        }
    }
    return batch
}


@Composable
internal fun matchedFranchise(movieId: Int?): SearchCollection? {
    if (movieId == null) return null
    val connections = LocalConnections.current
    var hit by remember(movieId, connections.revision) { mutableStateOf<SearchCollection?>(null) }
    LaunchedEffect(movieId, connections.revision) {
        try {
            val movie = connections.query("movie/$movieId")
            val group = movie.optJSONObject("belongs_to_collection")?.searchCollection() ?: return@LaunchedEffect
            hit = group
            if (group.summary.isEmpty()) {
                val data = connections.collection(CollectionSource(movieId = group.collection.id))
                hit = group.copy(summary = data.summary)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Direct franchise matches and the movie itself are still usable.
        }
    }
    return hit
}
