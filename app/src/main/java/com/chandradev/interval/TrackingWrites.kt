package com.chandradev.interval

import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant

internal enum class TrackAction { List, Rating, History, Start, Pause, Stop }
internal data class TrackTarget(val id: String, val series: Boolean, val tmdb: Int?, val imdb: String?, val tvdb: Int?) {
    fun ids() = JSONObject().put("tmdb", tmdb?.takeIf { it > 0 })
        .put("imdb", imdb?.takeIf { it.matches(Regex("tt[0-9]+")) }).put("tvdb", tvdb?.takeIf { series && it > 0 })
}

internal fun Title.trackTarget() = TrackTarget(id, series, tmdbId ?: id.takeIf { it.startsWith("movie-") ||
    it.startsWith("tv-") }?.substringAfter('-')?.toIntOrNull(), facts.imdb, facts.tvdbId)

internal data class TrackChange(val target: TrackTarget, val action: TrackAction,
    val key: String = "movie", val percent: Double = 0.0, val stars: Int = 0,
    val watched: Boolean = false, val shelf: LibraryShelf? = null,
    val list: Long = 0, val time: Long = System.currentTimeMillis(), val threshold: Int = 90) {

    val playback get() = action == TrackAction.Start || action == TrackAction.Pause || action == TrackAction.Stop
    val slot = "${target.id}:$key:$list:" + if (playback) "player" else action.name

    fun json() = JSONObject().put("id", target.id).put("series", target.series).put("ids", target.ids())
        .put("action", action.name).put("key", key).put("percent", percent).put("stars", stars)
        .put("watched", watched).put("shelf", shelf?.name).put("list", list).put("time", time).put("threshold", threshold)
    companion object {
        fun parse(data: JSONObject): TrackChange = with(data) {
            val ids = getJSONObject("ids")
            val target = TrackTarget(getString("id"), getBoolean("series"), ids.optInt("tmdb").takeIf { it > 0 },
                ids.text("imdb"), ids.optInt("tvdb").takeIf { it > 0 })
            TrackChange(target, TrackAction.valueOf(getString("action")), getString("key"), getDouble("percent"),
                getInt("stars"), getBoolean("watched"), text("shelf")?.let { LibraryShelf.valueOf(it) },
                getLong("list"), getLong("time"), optInt("threshold", 90))
        }
    }

    fun payload(provider: Tracker): Pair<String, JSONObject> {
        val ids = target.ids()
        require(ids.length() > 0)
        val item = JSONObject().put("ids", ids)
        val ep = episodeFromKey(key)
        val bucket = if (target.series) "shows" else "movies"
        fun batch(row: JSONObject = item) = JSONObject().put(bucket, JSONArray().put(row))
        val change = if (shelf == null) "remove" else "add"
        return when (action) {
            TrackAction.List -> when (provider) {
                Tracker.Trakt -> {
                    val root = if (list == 0L) "/sync/watchlist" else "/users/me/lists/$list/items"
                    (if (shelf == null) "$root/remove" else root) to batch()
                }
                Tracker.Simkl -> if (shelf == null) "/sync/history/remove" to batch() else {
                    val status = when (shelf) {
                        LibraryShelf.Queue -> "watching"
                        LibraryShelf.Paused -> "hold"
                        LibraryShelf.GaveUp -> "dropped"
                        LibraryShelf.Watched -> "completed"
                        else -> "plantowatch"
                    }
                    "/sync/add-to-list" to batch(item.put("to", status))
                }
                Tracker.Mdb -> if (list == 0L) "/watchlist/items/$change" to batch()
                    else "/lists/$list/items/$change" to batch(ids)
            }
            TrackAction.Rating -> {
                if (stars > 0) item.put("rating", stars.coerceIn(1,5) * 2)
                (if (stars == 0) "/sync/ratings/remove" else "/sync/ratings") to batch()
            }
            TrackAction.History -> {
                val root = if (provider == Tracker.Mdb) "/sync/watched" else "/sync/history"
                val entry = if (ep != null) JSONObject().put("number",ep.number) else item
                if (watched) entry.put("watched_at", Instant.ofEpochMilli(time).toString())
                if (ep != null) item.put("seasons", JSONArray().put(JSONObject().put("number", ep.season)
                    .put("episodes", JSONArray().put(entry))))
                (if (watched) root else "$root/remove") to batch()
            }
            else -> {
                require(!target.series || ep != null)
                val verb = action.name.lowercase()
                val body = JSONObject().put(if (target.series) "show" else "movie", item)
                    .put("progress", percent.coerceIn(0.0,100.0))
                if (provider == Tracker.Mdb) body.put("app_name", "Interval").put("app_version", "0.11.0")
                if (ep != null) {
                    if (provider == Tracker.Mdb) item.put("season", ep.season).put("episode", ep.number)
                    else body.put("episode", JSONObject().put("season", ep.season).put("number", ep.number))
                }
                (if (provider == Tracker.Mdb) "/v2/scrobble/$verb?min_progress=$threshold" else "/scrobble/$verb") to body
            }
        }
    }
}

// A season or a whole show can produce hundreds of manual marks. Send adjacent
// changes for the same title and direction as one nested show payload.
internal fun List<TrackChange>.historyBatch(): List<TrackChange> {
    val first = first()
    if (first.action != TrackAction.History || episodeFromKey(first.key) == null) return listOf(first)
    return asSequence().take(100).takeWhile {
        it.action == first.action && it.target == first.target && it.watched == first.watched && episodeFromKey(it.key) != null
    }.toList()
}

internal fun List<TrackChange>.historySeasons(): JSONArray {
    val groups = groupBy { requireNotNull(episodeFromKey(it.key)).season }
    return JSONArray(groups.map { (season, changes) ->
        JSONObject().put("number", season).put("episodes", JSONArray(changes.map { change ->
            JSONObject().put("number", requireNotNull(episodeFromKey(change.key)).number).apply {
                if (change.watched) put("watched_at", Instant.ofEpochMilli(change.time).toString())
            }
        }))
    })
}

internal fun TrackingApi.send(change: TrackChange, batch: List<TrackChange> = listOf(change)) {
    val (path, body) = change.payload(provider)
    if (batch.size > 1) body.getJSONArray("shows").getJSONObject(0).put("seasons", batch.historySeasons())
    val result = try { request(path, body) } catch (e: TrackFailure) {
        if (e.status == 409 && change.action == TrackAction.Stop) return
        throw e
    }
    val response = result.body as? JSONObject ?: return
    val missing = response.optJSONObject("not_found")
    if (response.text("error") != null || response.optBoolean("success", true).not() ||
        missing != null && missing.keys().asSequence().any { (missing.optJSONArray(it)?.length() ?: missing.optInt(it)) > 0 })
        throw TrackFailure("Provider could not match this title", 422)
    // Trakt can acknowledge a stop as a pause when its own completion threshold differs.
    if (change.action == TrackAction.Stop && response.text("action") == "pause") {
        send(change.copy(action = TrackAction.History, watched = true))
    }
}
