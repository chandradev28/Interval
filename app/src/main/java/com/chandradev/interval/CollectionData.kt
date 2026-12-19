package com.chandradev.interval

import android.os.SystemClock
import org.json.JSONObject

// Movie IDs point at TMDB's ordered parts. TV shelves are Interval selections that
// use a shared title or one of the same genre filters as Discover.
internal enum class ShowCollection(val title: String, val description: String, val genre: Int? = null) {
    Trek("Star Trek", "Explore the Star Trek series, in order of their first broadcasts."),
    WalkingDead("The Walking Dead", "The original series and spin-offs that share The Walking Dead name."),
    SciFi("Sci-Fi & Fantasy", "Popular shows set in imagined worlds, alternate histories and distant futures.", 10765),
    Law("Law & Order", "Series in the Law & Order family, starting with the earliest premieres."),
    Crime("Crime", "Popular crime series, from investigations to courtroom dramas.", 80),
    Who("Doctor Who", "Explore the history of Doctor Who through series that carry its name."),
    Comedy("Comedy", "Popular comedies, from sitcoms to workplace shows.", 35),
    Animation("Animation", "Popular animated series across genres.", 16),
    Documentary("Documentaries", "Popular documentary series about the people and events behind real stories.", 99),
    Adventure("Action & Adventure", "Popular action and adventure series.", 10759);

    fun path(): String = if (genre == null)
        "search/tv?query=${encoded(title)}&include_adult=false&language=en-US"
    else Discover(tv = true, genre = genre).path()
}

internal data class CollectionSource(val movieId: Int? = null, val shows: ShowCollection? = null) {
    init { require((movieId != null && movieId > 0 && shows == null) || (movieId == null && shows != null)) }
    val key: String get() = shows?.name ?: movieId.toString()
    val path: String get() = shows?.path() ?: "collection/$movieId"

    companion object {
        fun restore(key: String): CollectionSource? {
            val id = key.toIntOrNull()
            if (id != null && id > 0) return CollectionSource(movieId = id)
            return ShowCollection.entries.find { it.name == key }?.let { CollectionSource(shows = it) }
        }
    }
}

internal data class CollectionInfo(
    val name: String, val summary: String, val titles: List<Title>,
    val backdrop: String?, val poster: String?
) {
    val covers = titles.map { it.posterUrl }.filter { it.isNotBlank() }.distinct().take(3)
    val artwork = listOfNotNull(backdrop, titles.firstNotNullOfOrNull { it.metadata?.backdropOverride },
        poster, covers.firstOrNull()).distinct()
}

internal fun parseCollection(data: JSONObject, source: CollectionSource): CollectionInfo {
    val set = source.shows
    if (set == null) return CollectionInfo(
        data.text("name") ?: "Movie Collection", data.text("overview").orEmpty(),
        collectionParts(data), data.image("backdrop_path", "w1280"), data.image("poster_path", "w780")
    )
    val titles = data.rows("results").filter { !it.optBoolean("adult") }
        .mapNotNull { it.asTitle(true) }.distinctBy { it.id }
    val shows = if (set.genre != null) titles.take(10) else {
        val phrase = Regex("(?i)(?<![\\p{L}\\p{N}])" + Regex.escape(set.title) + "(?![\\p{L}\\p{N}])")
        titles.filter { phrase.containsMatchIn(it.name) }
            .sortedBy { it.releaseDay() ?: java.time.LocalDate.MAX }
    }
    return CollectionInfo(set.title, set.description, shows, null, null)
}

internal class CollectionCache {
    private data class Entry(val result: CollectionInfo, val stored: Long)
    private val entries = linkedMapOf<String, Entry>()

    fun get(key: String): CollectionInfo? = entries[key]?.takeIf {
        SystemClock.elapsedRealtime() - it.stored < 600_000L
    }?.result

    fun put(key: String, result: CollectionInfo) {
        entries.remove(key)
        if (entries.size >= 48) entries.remove(entries.keys.first())
        entries[key] = Entry(result, SystemClock.elapsedRealtime())
    }

    fun clear() = entries.clear()
}

internal suspend fun Connections.collection(source: CollectionSource): CollectionInfo {
    val key = source.key
    collections.get(key)?.let { return it }
    val version = revision
    val data = parseCollection(query(source.path), source)
    if (revision == version) collections.put(key, data)
    return data
}
