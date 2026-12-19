package com.chandradev.interval

import org.json.JSONObject
import java.net.URI
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

internal data class EpisodeId(val season: Int, val number: Int) {
    val key get() = "S${season}E$number"
}
internal data class GraphCredit(val url: String, val icon: String)
internal data class EpisodeScore(val value: Double, val votes: Int, val credit: GraphCredit? = null)
internal data class SeriesRatings(val scores: Map<EpisodeId, EpisodeScore>)

private fun String.graphLink(): Boolean = runCatching {
    val address = URI(this)
    val host = address.host?.lowercase(Locale.ROOT)
    address.scheme == "https" && address.userInfo == null && address.port in listOf(-1,443) &&
        (host == "seriesgraph.com" || host?.endsWith(".seriesgraph.com") == true)
}.getOrDefault(false)

private fun JSONObject.score(field: String, credit: GraphCredit? = null): EpisodeScore? {
    val rating = optDouble(field, Double.NaN)
    val votes = optInt("votes")
    if (!rating.isFinite() || rating <= 0 || rating > 10 || votes <= 0) return null
    return EpisodeScore(rating, votes, credit)
}

internal fun parseSeriesRatings(json: JSONObject, show: Int): SeriesRatings {
    if (json.optJSONObject("show")?.optInt("tmdb_id") != show)
        throw ProviderFailure("Series Graph returned a different show.")
    val attribution = json.optJSONObject("attribution")
    val url = attribution?.text("url")
    val icon = attribution?.text("icon")
    if (url == null || icon == null || !url.graphLink() || !icon.graphLink())
        throw ProviderFailure("Series Graph attribution unavailable.")
    val credit = GraphCredit(url, icon)
    return SeriesRatings(buildMap {
        for (row in json.rows("episodes")) {
            val id = EpisodeId(row.optInt("season", -1), row.optInt("episode"))
            if (id.season !in 1..500 || id.number !in 1..10000) continue
            val score = row.score("rating", credit) ?: continue
            put(id, score)
        }
    })
}

internal fun mergeSeasonScores(season: Int, count: Int, primary: Map<EpisodeId, EpisodeScore>,
    fallback: JSONObject?): Map<EpisodeId, EpisodeScore> = buildMap {
    for (number in 1..count) {
        val id = EpisodeId(season, number)
        val row = fallback?.optJSONObject(number.toString())
        val value = primary[id] ?: row?.score("score") ?: continue
        put(id, value)
    }
}

internal fun episodeDate(raw: String?): String? = raw?.let {
    runCatching { LocalDate.parse(it).format(DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH)) }.getOrNull()
}
