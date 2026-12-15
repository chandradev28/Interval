package com.chandradev.interval

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.*

internal fun moodGenres(tv: Boolean) = linkedMapOf(
    "Feel good" to listOf(35, 10751, 16),
    "Suspenseful" to if (tv) listOf(9648, 80) else listOf(9648, 53, 80),
    "Intense" to if (tv) listOf(10759, 80) else listOf(28, 27, 53),
    "Dreamy" to if (tv) listOf(10765, 16) else listOf(14, 878, 16),
    "Emotional" to if (tv) listOf(18, 10751) else listOf(18, 10749),
    "Curious" to listOf(99, 9648)
)

internal fun matchesAward(summary: String?, selection: String): Boolean {
    if (selection.isEmpty()) return true
    val text = summary?.lowercase() ?: return false
    return when (selection) {
        "Winners" -> Regex("""\b(won|winner|[1-9]\d* wins?)\b""").containsMatchIn(text)
        "Nominees" -> Regex("""\b(nominated|nominee|[1-9]\d* nominations?)\b""").containsMatchIn(text)
        "Oscar winners" -> Regex("""\bwon (?:\d+ )?oscars?\b""").containsMatchIn(text)
        "Emmy winners" -> Regex("""\bwon (?:\d+ )?(?:primetime |daytime )?emm(?:y|ys|ies)\b""").containsMatchIn(text)
        else -> false
    }
}

@Composable
internal fun TasteButtons(title: Title, library: Library) {
    Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(true, false).forEach { positive ->
            val selected = title.id in (if (positive) library.liked else library.disliked)
            Row(Modifier.glass(pill, if (selected) pink.copy(.32f) else Color.Transparent)
                .clickable(role = Role.Button) { library.respond(title, positive) }
                .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                Icon(if (positive) Icons.Rounded.ThumbUp else Icons.Rounded.ThumbDown, null,
                    Modifier.size(16.dp), tint = if (selected) pink else muted)
                Text(if (positive) (if (selected) "Liked" else "Like") else (if (selected) "Disliked" else "Dislike"),
                    fontSize = 13.sp)
            }
        }
    }
}

internal data class Taste(val title: Title, val weight: Int)

// A bookmark means "save for later", not a rating. Read the catalog only when
// actual feedback changes, so opening or saving a title cannot reseed the feed.
@Composable
internal fun rememberTaste(library: Library, tv: Boolean): List<Taste> {
    return remember(library, tv, library.ratingRevision, library.liked, library.disliked,
        library.favorites, library.watched) {
        library.titles.filter { it.series == tv }.mapNotNull { title ->
            val id = title.id
            val weight = when {
                id in library.disliked -> -8
                id in library.liked -> 7
                id in library.favorites -> 6
                library.rating(id) > 0 -> (library.rating(id) - 3) * 2
                id in library.watched -> 1
                else -> 0
            }
            if (weight == 0) null else Taste(title, weight)
        }.sortedWith(compareByDescending<Taste> { it.weight }.thenBy { it.title.id })
    }
}

internal fun recommendationBoosts(taste: List<Taste>, matches: Map<String, List<Title>>): Map<String, Double> {
    val boosts = mutableMapOf<String, Double>()
    for (signal in taste) {
        matches[signal.title.id].orEmpty().distinctBy { it.id }.forEachIndexed { rank, candidate ->
            val contribution = signal.weight * .7 / (1.0 + rank / 10.0)
            boosts[candidate.id] = boosts.getOrDefault(candidate.id, 0.0) + contribution
        }
    }
    return boosts
}

internal fun rankedPicks(candidates: List<Title>, taste: List<Taste>, excluded: Set<String>,
    boosts: Map<String, Double> = emptyMap()): List<Title> {
    val weights = mutableMapOf<String, Double>()
    taste.forEach { (title, weight) ->
        val tags = title.genre.split(", ")
        tags.forEach { tag -> weights[tag] = weights.getOrDefault(tag, 0.0) + weight.toDouble() / tags.size }
    }
    val ranked = candidates.distinctBy { it.id }.filterNot { it.id in excluded }.mapIndexed { i, title ->
        val tags = title.genre.split(", ")
        val score = tags.sumOf { weights[it] ?: 0.0 } / kotlin.math.sqrt(tags.size.toDouble()) +
            (boosts[title.id] ?: 0.0) + (title.facts.score?.toDoubleOrNull() ?: 0.0) * .25 + 1.0 / (i + 1)
        title to score
    }.sortedByDescending { it.second }
    // Give other genres a chance before repeating the same primary genre again.
    val counts = mutableMapOf<String, Int>()
    val (first, rest) = ranked.partition { (title, _) ->
        val genre = title.genre.substringBefore(",")
        counts[genre] = counts.getOrDefault(genre, 0) + 1
        counts.getValue(genre) <= 3
    }
    return (first + rest).map { it.first }
}

internal data class ShelfQuery(val label: String, val path: String)

internal fun homeCharts(tv: Boolean): List<ShelfQuery> {
    val type = if (tv) "tv" else "movie"
    val label = if (tv) "TV shows" else "movies"
    fun rated(name: String, genre: Int) =
        ShelfQuery(name, Discover(tv = tv, genre = genre, feed = Feed.Rated).path())
    return listOf(
        ShelfQuery("Top 10 $label today", "trending/$type/day"),
        ShelfQuery("Top 10 $label this week", "trending/$type/week"),
        if (tv) rated("Action & adventure", 10759) else rated("Top horror", 27),
        rated("Crime & mystery", 80),
        rated("Top comedies", 35),
        if (tv) rated("Sci-fi & fantasy", 10765) else rated("Science fiction", 878)
    )
}

internal data class HomeFeed(
    val shelves: List<Pair<String, List<Title>>> = emptyList(),
    val similar: List<Title> = emptyList(),
    val boosts: Map<String, Double> = emptyMap(),
    val ready: Boolean = false,
    val failed: Boolean = false
)

// Own network results above the lazy grid so scrolling the header out of view
// never discards the charts. Publish each complete batch in a single state write.
@Composable
internal fun rememberHomeFeed(tv: Boolean, taste: List<Taste>, retry: Int): HomeFeed {
    val api = LocalConnections.current
    val charts = remember(tv) { homeCharts(tv) }
    var shelves by remember(tv, api.revision) { mutableStateOf(emptyList<Pair<String, List<Title>>>()) }
    var chartError by remember(tv, api.revision) { mutableStateOf(false) }
    val seeds = taste.filter { it.weight > 0 && it.title.tmdbId != null }.take(3) +
        taste.filter { it.weight < 0 && it.title.tmdbId != null }.takeLast(2)
    var matches by remember(tv, api.revision) { mutableStateOf(emptyMap<String, List<Title>>()) }
    var matchesReady by remember(tv, api.revision) { mutableStateOf(seeds.isEmpty()) }
    var matchError by remember(tv, api.revision) { mutableStateOf(false) }
    suspend fun fetch(path: String): List<Title>? = try {
        api.query(path).rows("results").mapNotNull { it.asTitle(tv) }.distinctBy { it.id }
    } catch (e: CancellationException) { throw e } catch (_: Exception) { null }

    LaunchedEffect(tv, api.revision, retry) {
        val loaded = charts.chunked(3).flatMap { batch ->
            batch.map { chart -> async { chart.label to fetch(chart.path) } }.awaitAll()
        }
        chartError = loaded.any { it.second == null }
        val previous = shelves.toMap()
        shelves = loaded.map { (label, rows) -> label to (rows ?: previous[label].orEmpty()) }
    }
    LaunchedEffect(tv, api.revision, seeds, retry) {
        val type = if (tv) "tv" else "movie"
        val loaded = seeds.map { seed -> async {
            seed.title.id to fetch("$type/${seed.title.tmdbId}/recommendations")
        } }.awaitAll()
        matchError = loaded.any { it.second == null }
        matches = loaded.associate { (id, rows) -> id to (rows ?: matches[id].orEmpty()) }
        matchesReady = true
    }
    return remember(shelves, taste, matches, matchesReady, chartError, matchError) {
        val similar = seeds.filter { it.weight > 0 }.flatMap { matches[it.title.id].orEmpty() }
        HomeFeed(shelves, similar, recommendationBoosts(seeds, matches),
            ready = shelves.isNotEmpty() && matchesReady, failed = chartError || matchError)
    }
}

@Composable
internal fun HomeShelves(feed: HomeFeed, library: Library, taste: List<Taste>, picks: List<Title>,
    lift: PosterLift, onOpen: OpenTitle, retry: () -> Unit) {
    if (taste.isEmpty()) {
        Text("Like, dislike or rate titles to shape your picks.", Modifier.padding(top = 16.dp),
            color = muted, fontSize = 14.sp)
    } else if (picks.isNotEmpty()) {
        PosterShelf("For you", picks.take(14), library, lift, onOpen, false)
    }
    feed.shelves.forEachIndexed { index, (label, rows) ->
        key(label) {
            val titles = rows.filterNot { library.hideWatched && it.id in library.watched }
            if (titles.isNotEmpty()) PosterShelf(label, titles.take(10), library, lift, onOpen, index < 2)
        }
    }
    if (feed.failed) GlassButton(retry, Modifier.padding(top = 12.dp)) { Text("Reload missing picks") }
}

@Composable
private fun PosterShelf(label: String, titles: List<Title>, library: Library, lift: PosterLift, onOpen: OpenTitle, numbered: Boolean) {
    Heading(label)
    LazyRow(horizontalArrangement = Arrangement.spacedBy(library.posterGap)) {
        itemsIndexed(titles, key = { _, title -> title.id }) { index, title ->
            val bounds = remember(title.id) { mutableStateOf(Rect.Zero) }
            Column(Modifier.width(library.posterWidth).glass(library.posterShape)
                .then(if (library.reduceMotion) Modifier else Modifier.liftable("$label-${title.id}", lift))
                .clickable { if (lift.card == null) onOpen(title, bounds.value) }) {
                Box {
                    Poster(title, Modifier.fillMaxWidth().aspectRatio(2f / 3f).posterBounds(bounds))
                    if (numbered) Text("${index+1}", Modifier.padding(7.dp).glass(pill, Color.Black.copy(.68f))
                        .padding(horizontal = 10.dp, vertical = 4.dp), fontWeight = FontWeight.SemiBold)
                    val saved by remember(library, title.id) { derivedStateOf { title.id in library.saved } }
                    IconButton({
                        if (lift.card == null) library.toggleBookmark(title)
                    }, Modifier.align(Alignment.TopEnd).padding(6.dp).size(32.dp).glass(pill, Color.Black.copy(.52f))) {
                        Icon(if (saved) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                            if (saved) "Remove from watchlist" else "Save to watchlist", Modifier.size(18.dp))
                    }
                }
                Text(title.name, Modifier.padding(9.dp), maxLines = 2, minLines = 2, fontSize = 14.sp,
                    fontWeight = FontWeight.Medium, lineHeight = 17.sp, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
