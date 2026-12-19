package com.chandradev.interval

import kotlinx.coroutines.*
import java.time.LocalDate
import org.json.JSONObject

internal const val AnimeGenre = -1
internal val browseGenres = linkedMapOf(
    28 to "Action", 16 to "Animation", AnimeGenre to "Anime", 35 to "Comedy", 80 to "Crime",
    99 to "Documentary", 18 to "Drama", 10751 to "Family", 14 to "Fantasy", 27 to "Horror",
    10749 to "Romance", 37 to "Western", 878 to "Sci-Fi", 53 to "Thriller", 12 to "Adventure",
    9648 to "Mystery", 36 to "History", 10402 to "Music", 10752 to "War", 10764 to "Reality",
    10762 to "Kids", 10763 to "News", 10766 to "Soap", 10767 to "Talk", 10770 to "TV Movie"
)

internal enum class BrowseType(val label: String) { All("All"), Movies("Movies"), Shows("Shows") }
internal enum class BrowseSort(val label: String) { Popular("Popularity"), Release("Release Date") }

internal data class BrowseQuery(
    val kind: Directory, val id: Int, val market: String = "IN",
    val type: BrowseType = BrowseType.All,
    val sort: BrowseSort = BrowseSort.Popular, val ascending: Boolean = false,
    val rating: Int = 0, val mature: Boolean = false
) {
    val types get() = when {
        kind == Directory.Network || (kind == Directory.Genre && id in 10762..10767) -> listOf(BrowseType.Shows)
        kind == Directory.Genre && id == 10770 -> listOf(BrowseType.Movies)
        else -> BrowseType.entries.toList()
    }

    // TMDB uses separate genre vocabularies for film and television.
    val tvKeyword get() = if (kind == Directory.Genre && id in listOf(27, 53, 10749, 36, 10402))
        browseGenres[id]?.lowercase() else null

    fun path(tv: Boolean, page: Int, keyword: Int? = null, today: LocalDate = LocalDate.now()): String {
        val date = if (tv) "first_air_date" else "primary_release_date"
        val field = if (sort == BrowseSort.Popular) "popularity" else date
        val order = if (ascending) "asc" else "desc"
        val genre = when {
            id == AnimeGenre -> 16
            tv && (id == 28 || id == 12) -> 10759
            tv && (id == 878 || id == 14) -> 10765
            tv && id == 10752 -> 10768
            tv && tvKeyword != null -> 0
            else -> id
        }
        val base = directoryRequest(kind, if (kind == Directory.Genre) genre else id, tv, market)
            .copy(rating = rating, language = if (kind == Directory.Genre && id == AnimeGenre) "ja" else "")
        return base.path(today).replace("sort_by=popularity.desc", "sort_by=$field.$order")
            .replace("include_adult=false", "include_adult=$mature") +
            (if (tv && tvKeyword != null) "&with_keywords=${requireNotNull(keyword)}" else "") + "&page=$page"
    }
}

internal data class RankedPoster(val title: Title, val popularity: Double, val date: String)

internal fun BrowseQuery.compareHits(a: RankedPoster, b: RankedPoster): Int {
    val comparison = if (sort == BrowseSort.Popular) a.popularity.compareTo(b.popularity) else a.date.compareTo(b.date)
    return if (ascending) comparison else -comparison
}

private data class BrowseStream(val tv: Boolean, val page: Int = 1, val more: Boolean = true,
    val hits: List<RankedPoster> = emptyList())

// Merge the heads of the two sorted streams. Stop when one needs another page
// so later loads never move posters the user has already scrolled past.
internal class BrowsePager(private val query: BrowseQuery) {
    private var streams = listOf(false, true).filter { tv ->
        val type = if (tv) BrowseType.Shows else BrowseType.Movies
        type in query.types && (query.type == BrowseType.All || query.type == type)
    }.map { BrowseStream(it) }
    private var keyword: Int? = null
    private val seen = hashSetOf<String>()
    val more get() = streams.any { it.more || it.hits.isNotEmpty() }

    suspend fun next(fetch: suspend (String) -> JSONObject): List<Title> = coroutineScope {
        val term = query.tvKeyword
        if (keyword == null && term != null && streams.any { it.tv }) {
            keyword = fetch("search/keyword?query=${encoded(term)}").rows("results")
                .firstOrNull { it.text("name").equals(term, true) }?.optInt("id") ?: 0
        }
        val chunks = streams.map { stream ->
            async {
                if (!stream.more || stream.hits.isNotEmpty()) return@async stream
                if (stream.tv && keyword == 0) return@async stream.copy(more = false)
                val data = fetch(query.path(stream.tv, stream.page, keyword))
                val hits = data.rows("results").mapNotNull { row ->
                    val title = row.asTitle(stream.tv)?.takeIf { it.posterUrl.isNotBlank() } ?: return@mapNotNull null
                    RankedPoster(title, row.optDouble("popularity", 0.0),
                        row.text(if (stream.tv) "first_air_date" else "release_date").orEmpty())
                }
                stream.copy(page = stream.page + 1, more = stream.page < minOf(500, data.optInt("total_pages")), hits = hits)
            }
        }.awaitAll()
        val offsets = IntArray(chunks.size)
        val batch = mutableListOf<Title>()
        while (chunks.indices.none { chunks[it].more && offsets[it] == chunks[it].hits.size }) {
            val index = chunks.indices.filter { offsets[it] < chunks[it].hits.size }.minWithOrNull { a, b ->
                query.compareHits(chunks[a].hits[offsets[a]], chunks[b].hits[offsets[b]])
            } ?: break
            val title = chunks[index].hits[offsets[index]++].title
            if (seen.add(title.id)) batch.add(title)
        }
        streams = chunks.mapIndexed { i, source -> source.copy(hits = source.hits.drop(offsets[i])) }
        batch
    }
}
