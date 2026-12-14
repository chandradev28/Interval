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

@Composable
internal fun rememberTaste(library: Library): List<Taste> {
    val titles = library.titles
    return remember(titles, library.ratingRevision, library.liked, library.disliked,
        library.favorites, library.watched, library.saved) {
        titles.mapNotNull { title ->
            val id = title.id
            val weight = when {
                id in library.disliked -> -8
                id in library.liked -> 7
                id in library.favorites -> 6
                library.rating(id) > 0 -> (library.rating(id) - 3) * 2
                id in library.saved -> 2
                id in library.watched -> 1
                else -> 0
            }
            if (weight == 0) null else Taste(title, weight)
        }.sortedByDescending { it.weight }
    }
}

internal fun rankedPicks(candidates: List<Title>, taste: List<Taste>, excluded: Set<String>,
    related: Set<String> = emptySet()): List<Title> {
    val weights = mutableMapOf<String, Double>()
    taste.forEach { (title, weight) ->
        val tags = title.genre.split(", ")
        tags.forEach { tag -> weights[tag] = weights.getOrDefault(tag, 0.0) + weight.toDouble() / tags.size }
    }
    val ranked = candidates.distinctBy { it.id }.filterNot { it.id in excluded }.mapIndexed { i, title ->
        val tags = title.genre.split(", ")
        val score = tags.sumOf { weights[it] ?: 0.0 } / kotlin.math.sqrt(tags.size.toDouble()) +
            (if (title.id in related) 3.0 else 0.0) + (title.facts.score?.toDoubleOrNull() ?: 0.0) * .25 + 1.0 / (i + 1)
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

@Composable
internal fun HomeShelves(tv: Boolean, library: Library, taste: List<Taste>, candidates: List<Title>,
    lift: PosterLift, onOpen: OpenTitle) {
    val charts = remember(tv) { homeCharts(tv) }
    val api = LocalConnections.current
    var retry by remember { mutableIntStateOf(0) }
    val seeds = taste.filter { it.weight > 0 && it.title.tmdbId != null }.take(3).map { it.title }
    val data = remember(api.revision, retry) { mutableStateMapOf<String, List<Title>>() }
    var failed by remember(retry) { mutableStateOf(false) }
    val related = remember(seeds) { mutableStateMapOf<String, List<Title>>() }
    suspend fun fetch(query: ShelfQuery): List<Title> = try {
        api.query(query.path).rows("results").mapNotNull { it.asTitle(tv) }
    } catch (e: CancellationException) { throw e } catch (_: Exception) {
        failed = true
        emptyList()
    }
    LaunchedEffect(data) {
        for (batch in charts.chunked(3)) {
            batch.map { chart -> async { data[chart.label] = fetch(chart) } }.awaitAll()
        }
    }
    LaunchedEffect(seeds, data) {
        for (title in seeds) {
            val kind = if (tv) "tv" else "movie"
            related[title.id] = fetch(ShelfQuery(title.name, "$kind/${title.tmdbId}/recommendations"))
        }
    }
    val similar = seeds.flatMap { related[it.id].orEmpty() }
    val pool = candidates + similar + charts.flatMap { data[it.label].orEmpty() }
    val picks = rankedPicks(pool, taste, library.watched + library.disliked + library.liked + library.favorites +
        taste.filter { it.weight < 0 }.map { it.title.id }, similar.map { it.id }.toSet())
    if (taste.isEmpty()) {
        Text("Like, dislike or rate titles to shape your picks.", Modifier.padding(top = 16.dp),
            color = muted, fontSize = 14.sp)
    } else if (picks.isNotEmpty()) {
        PosterShelf("For you", picks.take(14), library, lift, onOpen, false)
    }
    if (data.isEmpty()) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 18.dp), color = pink)
    charts.forEachIndexed { index, chart ->
        val titles = data[chart.label].orEmpty().filterNot { library.hideWatched && it.id in library.watched }
        if (titles.isNotEmpty()) PosterShelf(chart.label, titles.take(10), library, lift, onOpen, index < 2)
    }
    if (failed) GlassButton({ retry++ }, Modifier.padding(top = 12.dp)) { Text("Reload missing picks") }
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
                    val saved = title.id in library.saved
                    IconButton({
                        library.rememberTitle(title)
                        library.save(title.id)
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
