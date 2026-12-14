package com.chandradev.interval

import androidx.compose.runtime.*
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.time.LocalDate
import java.util.Locale

internal fun encoded(text: String): String = URLEncoder.encode(text, "UTF-8")

internal val genres = linkedMapOf(18 to "Drama", 35 to "Comedy", 80 to "Crime", 9648 to "Mystery",
    16 to "Animation", 99 to "Documentary", 10751 to "Family", 28 to "Action", 12 to "Adventure",
    878 to "Sci-Fi", 27 to "Horror", 10749 to "Romance", 53 to "Thriller", 14 to "Fantasy",
    10759 to "Action & Adventure", 10765 to "Sci-Fi & Fantasy", 10764 to "Reality")

internal fun JSONObject.asTitle(tv: Boolean): Title? {
    val number = optInt("id").takeIf { it > 0 } ?: return null
    val type = if (tv) "tv" else "movie"
    val name = text(if (tv) "name" else "title") ?: return null
    val date = text(if (tv) "first_air_date" else "release_date")
    val year = date?.take(4)?.toIntOrNull() ?: 0
    val existing = catalog.firstOrNull { it.id == "$type-$number" }
        ?: catalog.firstOrNull { it.id.startsWith("mv-") && !tv && it.name.equals(name,true) && it.year == year }
    val id = existing?.id ?: "$type-$number"
    val vote = optDouble("vote_average", 0.0).takeIf { it > 0 }?.let { String.format(Locale.US,"%.1f", it / 2) }
    val genre = genres[optJSONArray("genre_ids")?.optInt(0) ?: 0] ?: existing?.genre ?: if (tv) "TV show" else "Movie"
    val facts = existing?.facts ?: TitleFacts(null, "Date to be announced", null, null, "")
    return Title(id, name, year, tv, genre, image("poster_path","w500") ?: existing?.poster.orEmpty(),
        text("overview") ?: existing?.overview.orEmpty(), existing?.listing, number,
        facts.copy(date = displayDate(date) ?: facts.date, score = vote ?: facts.score,
            backdropOverride = facts.backdropOverride ?: image("backdrop_path","w1280")))
}

// Keep enough data for library cards, details and episode progress without a network connection.
internal fun Title.snapshot(): String = JSONObject().apply {
    put("id",id); put("name",name); put("tv",series); put("year",year); put("genre",genre)
    put("poster",posterUrl); put("overview",overview); put("number",tmdbId)
    put("imdb",facts.imdb); put("date",facts.date); put("runtime",facts.runtime); put("score",facts.score)
    put("tagline",facts.tagline); put("studio",facts.studio); put("counts",JSONArray(facts.seasons))
    put("ongoing",facts.ongoing); put("art",facts.backdropOverride)
}.toString()

internal fun restoreTitle(raw: String): Title = with(JSONObject(raw)) {
    val counts = getJSONArray("counts")
    val facts = TitleFacts(text("imdb"),getString("date"),text("runtime"),text("score"),optString("tagline"),
        text("studio"),List(counts.length()) { counts.getInt(it) },optBoolean("ongoing"),
        backdropOverride = text("art"))
    val id = getString("id")
    Title(id,getString("name"),getInt("year"),getBoolean("tv"),getString("genre"),getString("poster"),
        optString("overview"),catalog.find { it.id == id }?.listing,getInt("number"),facts)
}

internal enum class Feed(val label: String) {
    Popular("Popular"), Week("This week"), Recent("New releases"), Upcoming("Upcoming"), Rated("Top rated")
}

internal data class Discover(
    val tv: Boolean? = false, val feed: Feed = Feed.Popular, val query: String = "",
    val services: String = "", val genre: Int = 0, val access: String = "", val language: String = "",
    val year: Int = 0, val rating: Int = 0
) {
    fun path(today: LocalDate = LocalDate.now()): String {
        val type = when (tv) { true -> "tv"; false -> "movie"; null -> "multi" }
        if (query.isNotBlank()) return "search/$type?query=${encoded(query.trim())}&include_adult=false&region=IN"
        if (tv == null) return "trending/all/week"
        val date = if (tv) "first_air_date" else "primary_release_date"
        val sort = when (feed) {
            Feed.Rated -> "vote_average.desc"
            Feed.Upcoming -> "$date.asc"
            else -> "popularity.desc"
        }
        val from = when (feed) {
            Feed.Week -> today.with(java.time.DayOfWeek.MONDAY)
            Feed.Recent -> today.minusDays(30)
            Feed.Upcoming -> today.plusDays(1)
            else -> null
        }
        val to = when (feed) {
            Feed.Week -> today.with(java.time.DayOfWeek.SUNDAY)
            Feed.Upcoming -> today.plusDays(120)
            else -> today
        }
        return buildString {
            append("discover/$type?sort_by=$sort&watch_region=IN&region=IN&include_adult=false")
            append("&$date.lte=$to")
            if (from != null) append("&$date.gte=$from")
            if (year > 0) append(if (tv) "&first_air_date_year=$year" else "&primary_release_year=$year")
            if (feed == Feed.Rated || rating > 0) append("&vote_count.gte=100")
            if (rating > 0) append("&vote_average.gte=$rating")
            if (genre != 0) append("&with_genres=$genre")
            if (access.isNotBlank()) append("&with_watch_monetization_types=${encoded(access)}")
            if (services.isNotBlank()) append("&with_watch_providers=${encoded(services)}")
            if (language.isNotBlank()) append("&with_original_language=${encoded(language)}")
        }
    }
}

internal class Results {
    var titles by mutableStateOf(emptyList<Title>())
    var loading by mutableStateOf(true)
    var message by mutableStateOf<String?>(null)
    var page by mutableIntStateOf(1)
    var more by mutableStateOf(false)
    var attempt by mutableIntStateOf(0)
    fun retry() { attempt++ }
}

@Composable
internal fun rememberResults(request: Discover?): Results? {
    val connections = LocalConnections.current
    if (request == null || !connections.enabled(Provider.TMDB)) return null
    val results = remember(request, connections.revision) { Results() }
    LaunchedEffect(results, results.page, results.attempt) {
        results.loading = true
        results.message = null
        try {
            if (request.query.isNotBlank()) delay(320)
            val page = connections.query(request.path() + (if (request.tv == null && request.query.isBlank()) "?" else "&") + "page=${results.page}")
            val entries = page.rows("results").mapNotNull { json ->
                val tv = request.tv ?: when (json.text("media_type")) {
                    "movie" -> false
                    "tv" -> true
                    else -> return@mapNotNull null
                }
                json.asTitle(tv)
            }
            results.titles = (results.titles + entries).distinctBy { it.id }
            results.more = results.page < minOf(500, page.optInt("total_pages"))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            results.message = providerHint(e)
        } finally {
            results.loading = false
        }
    }
    return results
}
