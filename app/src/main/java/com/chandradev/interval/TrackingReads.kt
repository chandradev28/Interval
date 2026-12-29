package com.chandradev.interval

import kotlinx.coroutines.ensureActive
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.util.Locale
import kotlin.math.roundToInt

internal data class ResumeMark(val key: String, val percent: Double, val time: Long)
internal data class TrackingRow(
    val title: Title, val shelf: LibraryShelf? = null, val listed: Long = 0L,
    val history: Map<String, Long> = emptyMap(), val resume: ResumeMark? = null,
    val stars: Int? = null, val rated: Long = 0L, val next: EpisodeId? = null
) {
    val last get() = history.values.maxOrNull() ?: 0L
    val complete get() = "movie" in history || "whole" in history ||
        title.facts.episodes.let { it.isNotEmpty() && history.keys.containsAll(it) }

    fun json() = JSONObject().put("title", JSONObject(title.snapshot())).put("shelf", shelf?.name)
        .put("listed", listed).put("history", JSONObject(history)).put("stars", stars).put("rated", rated)
        .put("next", next?.key).put("key", resume?.key).put("percent", resume?.percent).put("time", resume?.time)

    companion object {
        fun read(obj: JSONObject): TrackingRow {
            val times = obj.getJSONObject("history")
            return TrackingRow(restoreTitle(obj.getJSONObject("title").toString()),
                obj.text("shelf")?.let { LibraryShelf.valueOf(it) }, obj.optLong("listed"),
                times.keys().asSequence().associateWith { times.getLong(it) },
                obj.text("key")?.let { ResumeMark(it, obj.getDouble("percent"), obj.getLong("time")) },
                obj.optInt("stars").takeIf { it > 0 }, obj.optLong("rated"), obj.text("next")?.let(::episodeFromKey))
        }
    }
}

internal data class TrackSnapshot(val records: Map<String, TrackingRow> = emptyMap(),
    val lists: Map<Long, String> = emptyMap(), val skipped: Int = 0, val listId: Long = 0) {
    val saved = records.filterValues { it.shelf != null }.keys
    val watched = records.filterValues { it.complete }.keys
    fun json() = JSONObject().put("items", JSONArray(records.values.map { it.json() }))
        .put("lists", JSONObject(lists.mapKeys { it.key.toString() })).put("skipped", skipped).put("list", listId)
    companion object {
        fun read(obj: JSONObject): TrackSnapshot {
            val lists = obj.getJSONObject("lists")
            return TrackSnapshot(obj.rows("items").map { TrackingRow.read(it) }.associateBy { it.title.id },
                lists.keys().asSequence().associate { it.toLong() to lists.getString(it) }, obj.optInt("skipped"), obj.optLong("list"))
        }
    }
}

private fun JSONObject.time(vararg fields: String): Long {
    val raw = fields.firstNotNullOfOrNull { text(it) } ?: return 0
    return raw.toLongOrNull()?.let { if (it < 10_000_000_000L) it * 1000 else it }
        ?: runCatching { Instant.parse(raw).toEpochMilli() }.getOrDefault(0)
}

private fun JSONObject.art(field: String): String? {
    val image = optJSONObject("images")?.optJSONArray(if (field == "backdrop") "fanart" else field)?.optString(0)
    if (!image.isNullOrEmpty()) return "https://" + image.removePrefix("https://").removePrefix("http://").trimStart('/')
    val path = text(field) ?: return null
    return when {
        path.startsWith("https://") -> path
        path.startsWith("/") -> "https://image.tmdb.org/t/p/w500$path"
        field == "poster" && path.matches(Regex("[A-Za-z0-9_-]+")) -> "https://simkl.in/posters/${path}_m.jpg"
        else -> null
    }
}

private fun JSONObject.episodeId(parentSeason: Int = -1): EpisodeId? {
    val season = optInt("season", parentSeason)
    val number = optInt("number", optInt("episode"))
    return if (season >= 0 && number > 0) EpisodeId(season, number) else null
}

private fun simklShelf(status: String) = when (status) {
    "hold" -> LibraryShelf.Paused
    "dropped" -> LibraryShelf.GaveUp
    "completed" -> LibraryShelf.Watched
    "watching" -> LibraryShelf.Queue
    else -> LibraryShelf.Later
}

internal enum class TrackFeed { List, Watched, Ratings, Playback, Simkl }

// Normalize provider payloads once, keeping movies and shows in separate identifier spaces.
internal class TrackingDecoder(private val resolve: (String, Boolean) -> Int? = { _, _ -> null }) {
    val records = linkedMapOf<String, TrackingRow>()
    var skipped = 0
    fun ingest(row: JSONObject, feed: TrackFeed, bucket: String = "") {
        val episode = row.optJSONObject("episode")
        val series = row.optJSONObject("movie") == null && (row.optJSONObject("show") != null || row.optJSONObject("anime") != null || episode != null || bucket in listOf("shows","anime","episodes") ||
            row.optString("mediatype", row.optString("type")) in listOf("show", "series", "tv", "anime", "episode"))
        val media = row.optJSONObject(if (series) "show" else "movie") ?: row.optJSONObject("anime")
            ?: episode?.optJSONObject("show") ?: row
        val ids = media.optJSONObject("ids") ?: media
        val imdb = (ids.text("imdb") ?: media.text("imdb_id"))?.takeIf { it.matches(Regex("tt[0-9]+")) }
        val tvdb = ids.optInt("tvdb", media.optInt("tvdb_id")).takeIf { it > 0 }
        val number = ids.optInt("tmdb", ids.optInt("tmdbid")).takeIf { it > 0 }
            ?: media.optInt("id").takeIf { it > 0 && media === row && feed == TrackFeed.List }
            ?: (imdb ?: tvdb?.toString())?.let { resolve(it, series) }
        if (number == null) { skipped++; return }
        val canonical = (if (series) "tv-" else "movie-") + number
        val id = if (series) canonical else catalog.firstOrNull {
            it.id.startsWith("mv-") && it.year == media.optInt("year", media.optInt("release_year")) &&
                it.name.equals(media.text("title"), true)
        }?.id ?: canonical
        val prior = records[id]
        val original = prior?.title
        val name = media.text("title") ?: media.text("name") ?: original?.name
        if (name == null) { skipped++; return }
        val year = media.optInt("year", media.optInt("release_year", original?.year ?: 0))
        val poster = media.art("poster") ?: original?.poster?.takeIf { it.isNotEmpty() }
            ?: imdb?.let { "https://images.metahub.space/poster/medium/$it/img" }.orEmpty()
        val facts = TitleFacts(imdb ?: original?.facts?.imdb, media.text("released") ?: media.text("release_date")
            ?: year.takeIf { it > 0 }?.toString().orEmpty(), media.text("runtime"), null, "",
            backdropOverride = media.art("backdrop") ?: original?.facts?.backdropOverride,
            tvdbId = tvdb ?: original?.facts?.tvdbId, anime = bucket == "anime" || original?.facts?.anime == true)
        val title = Title(id, name, year, series, if (series) "TV show" else "Movie", poster,
            media.text("overview") ?: media.text("description") ?: original?.overview.orEmpty(), tmdbId = number, metadata = facts)
        var entry = prior?.copy(title = title) ?: TrackingRow(title)
        if (feed == TrackFeed.List || feed == TrackFeed.Simkl) {
            entry = entry.copy(shelf = simklShelf(row.optString("status")), listed = row.time("listed_at", "added_at",
                "added_to_watchlist_at", "watchlist_at"), next = row.text("next_to_watch")?.uppercase(Locale.ROOT)
                    ?.let(::episodeFromKey))
        }
        if (feed == TrackFeed.Ratings || feed == TrackFeed.Simkl) {
            val rating = row.optDouble("user_rating", row.optDouble("rating_precise", row.optDouble("rating", 0.0)))
            if (rating in .01..10.0) entry = entry.copy(stars = (rating / 2).roundToInt().coerceIn(1,5),
                rated = row.time("user_rated_at","rated_at"))
        }
        if (feed == TrackFeed.Watched || feed == TrackFeed.Simkl) {
            val history = entry.history.toMutableMap()
            val time = row.time("last_watched_at", "watched_at")
            fun mark(key: String, at: Long) { history[key] = maxOf(at, history[key] ?: 0L) }
            if (!series && (feed == TrackFeed.Watched || time > 0 || entry.shelf == LibraryShelf.Watched)) mark("movie", time)
            if (series) {
                episode?.episodeId()?.let { mark(it.key, time) }
                if ((feed == TrackFeed.Simkl && entry.shelf == LibraryShelf.Watched) || row.optBoolean("completed")) mark("whole", time)
                for (season in row.rows("seasons") + media.rows("seasons")) {
                    for (e in season.rows("episodes")) {
                        val at = e.time("last_watched_at","watched_at")
                        if (feed == TrackFeed.Simkl && at == 0L && !e.optBoolean("watched")) continue
                        e.episodeId(season.optInt("number",-1))?.let { mark(it.key, at) }
                    }
                }
                val aired = media.optInt("aired_episodes", row.optInt("total_episodes_count"))
                if (aired > 0 && history.keys.count { it.startsWith("S") && !it.startsWith("S0E") } >= aired) mark("whole", time)
            }
            entry = entry.copy(history = history)
        }
        if (feed == TrackFeed.Playback) {
            val key = if (series) episode?.episodeId()?.key ?: return else "movie"
            val pct = row.optDouble("progress", 0.0)
            val at = row.time("paused_at","updated_at","watched_at").coerceAtLeast(1L)
            if (pct > 0 && pct < 100 && at >= (entry.resume?.time ?: 0L)) entry = entry.copy(resume = ResumeMark(key, pct, at))
        }
        records[id] = entry
    }
}

private fun Any.trackingItems(): List<JSONObject> = when (this) {
    is JSONArray -> (0 until length()).mapNotNull { optJSONObject(it) }
    is JSONObject -> when {
        has("items") -> rows("items")
        has("lists") -> rows("lists")
        has("data") -> rows("data")
        else -> throw TrackFailure("Unexpected list response")
    }
    else -> throw TrackFailure("Unexpected list response")
}

internal fun TrackingApi.pull(listId: Long, decoder: TrackingDecoder): TrackSnapshot {
    val lists = linkedMapOf<Long, String>()
    fun addLists(body: Any) {
        for (row in body.trackingItems()) {
            if (provider == Tracker.Mdb && (row.optBoolean("dynamic") || row.optString("type","static") != "static")) continue
            val id = row.optJSONObject("ids")?.optLong("trakt") ?: row.optLong("id", row.optJSONArray("ids")?.optLong(0) ?: 0L)
            if (id > 0) lists[id] = row.text("name") ?: "List $id"
        }
    }
    fun read(path: String, feed: TrackFeed) {
        var page = 1
        var suffix = ""
        val visited = mutableSetOf<String>()
        do {
            val separator = if ('?' in path) "&" else "?"
            val query = when {
                provider == Tracker.Trakt -> "limit=100&page=$page" + when (feed) {
                    TrackFeed.List -> "&extended=full,images"
                    TrackFeed.Watched -> if (path.endsWith("/shows")) "&extended=full,progress" else "&extended=full"
                    else -> ""
                }
                provider == Tracker.Mdb && feed != TrackFeed.Playback -> "limit=1000$suffix"
                else -> ""
            }
            if (!visited.add(query)) throw TrackFailure("Provider repeated a page")
            val response = request(if (query.isEmpty()) path else path + separator + query)
            val root = response.body
            if (root is JSONObject && !root.has("items") && !root.has("data")) {
                val groups = listOf("movies","shows","anime","episodes")
                if (groups.none { root.has(it) } && root.length() > 0) throw TrackFailure("Unexpected tracking response")
                for (group in groups) {
                    if (group == "episodes" && feed == TrackFeed.Ratings) continue
                    for (row in root.rows(group)) decoder.ingest(row, feed, group)
                }
            } else for (row in root.trackingItems()) {
                if (feed == TrackFeed.List && row.text("type") in setOf("season", "episode", "person")) continue
                decoder.ingest(row, feed)
            }
            val pagination = (root as? JSONObject)?.let { it.optJSONObject("pagination") ?: it }
            val cursor = pagination?.text("next_cursor") ?: response.cursor
            val offset = pagination?.text("next_offset")?.toIntOrNull() ?: pagination?.let {
                val next = it.optInt("offset") + it.optInt("limit")
                next.takeIf { n -> n > 0 && (it.optBoolean("has_more") || n < it.optInt("total")) }
            }
            suffix = when {
                cursor != null -> "&cursor=" + java.net.URLEncoder.encode(cursor, "UTF-8")
                offset != null && offset > 0 -> "&offset=$offset"
                page < response.pages -> ""
                else -> break
            }
            if (++page > 500) throw TrackFailure("Library pagination limit reached")
        } while (true)
    }
    when (provider) {
        Tracker.Trakt -> {
            addLists(request("/users/me/lists").body)
            for (type in listOf("movie","show")) {
                read(if (listId in lists) "/users/me/lists/$listId/items/$type" else "/users/me/watchlist/${type}s/rank", TrackFeed.List)
            }
            for (type in listOf("movies","shows")) {
                read("/sync/watched/$type", TrackFeed.Watched)
                read("/sync/ratings/$type", TrackFeed.Ratings)
            }
            for (type in listOf("movies","episodes")) read("/sync/playback/$type", TrackFeed.Playback)
        }
        Tracker.Simkl -> {
            read("/sync/all-items?extended=full_anime_seasons&episode_watched_at=yes&include_all_episodes=yes&episode_tvdb_id=yes&language=en", TrackFeed.Simkl)
            read("/sync/playback", TrackFeed.Playback)
        }
        Tracker.Mdb -> {
            addLists(request("/lists/user?unified=false&sort=ranked").body)
            val path = if (listId in lists) "/lists/$listId/items" else "/watchlist/items"
            read("$path?unified=true&append_to_response=poster,description,genres", TrackFeed.List)
            read("/sync/watched?append_to_response=poster", TrackFeed.Watched)
            read("/sync/ratings", TrackFeed.Ratings)
            read("/sync/playback", TrackFeed.Playback)
        }
    }
    return TrackSnapshot(decoder.records, lists, decoder.skipped, listId.takeIf { it in lists } ?: 0L)
}

// Only fetch season counts for recent, unfinished series that need a Next Up target.
// Playback positions never depend on TMDB being connected.
internal suspend fun TrackSnapshot.withNextEpisodes(key: Credential?): TrackSnapshot {
    if (key == null) return this
    val result = records.toMutableMap()
    val candidates = records.values.filter {
        it.title.series && !it.complete && it.history.isNotEmpty() && it.resume == null && it.next == null
    }.sortedByDescending { it.last }.take(20)
    for (entry in candidates) {
        kotlinx.coroutines.currentCoroutineContext().ensureActive()
        val title = entry.title
        val data = try { ProviderApi.tmdb(key, "tv/${title.tmdbId}") } catch (_: Exception) { continue }
        val counts = data.rows("seasons").filter { it.optInt("season_number") in 1..500 }
            .associate { it.getInt("season_number") to it.optInt("episode_count").coerceIn(0, 5000) }
        val seasons = List(counts.keys.maxOrNull() ?: 0) { counts[it+1] ?: 0 }
        val latest = entry.history.entries.filter { it.key.startsWith("S") }.maxByOrNull { it.value }
            ?.key?.let(::episodeFromKey) ?: continue
        val next = followingEpisode(seasons, latest, entry.history.keys)
        result[title.id] = entry.copy(title = title.copy(metadata = title.facts.copy(seasons = seasons,
            ongoing = data.optBoolean("in_production"))), next = next)
    }
    return copy(records = result)
}

internal fun TrackingRow.activeMark(localTime: Long, reset: Long): ResumeMark? = resume?.takeIf { mark ->
    mark.time > maxOf(localTime, reset, history[mark.key] ?: 0L) && mark.percent > 0 && mark.percent < 100
}
