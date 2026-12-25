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
    val genre = optJSONArray("genre_ids")?.let { ids ->
        (0 until ids.length()).mapNotNull { genres[ids.optInt(it)] }.joinToString(", ").ifBlank { null }
    } ?: if (tv) "TV show" else "Movie"
    val facts = TitleFacts(null, displayDate(date) ?: "Date to be announced", null, vote, "",
        backdropOverride = image("backdrop_path","w1280"), anime = isAnimeMetadata())
    return Title(id, name, year, tv, genre, image("poster_path","w500").orEmpty(),
        text("overview").orEmpty(), null, number, facts)
}

// Keep enough data for library cards, details and episode progress without a network connection.
internal fun Title.snapshot(): String = JSONObject().apply {
    put("id",id); put("name",name); put("tv",series); put("year",year); put("genre",genre)
    put("poster",posterUrl); put("overview",overview); put("number",tmdbId)
    put("tvdb",facts.tvdbId); put("imdb",facts.imdb); put("date",facts.date); put("runtime",facts.runtime); put("score",facts.score)
    put("tagline",facts.tagline); put("studio",facts.studio); put("counts",JSONArray(facts.seasons))
    put("anime",facts.anime); put("ongoing",facts.ongoing); put("art",facts.backdropOverride)
}.toString()

internal fun restoreTitle(raw: String): Title = with(JSONObject(raw)) {
    val counts = getJSONArray("counts")
    val facts = TitleFacts(text("imdb"),getString("date"),text("runtime"),text("score"),optString("tagline"),
        text("studio"),List(counts.length()) { counts.getInt(it) },optBoolean("ongoing"),
        backdropOverride = text("art"), tvdbId = optInt("tvdb").takeIf { it > 0 }, anime = optBoolean("anime"))
    val id = getString("id")
    Title(id,getString("name"),getInt("year"),getBoolean("tv"),getString("genre"),getString("poster"),
        optString("overview"),null,getInt("number"),facts)
}

internal enum class Feed(val label: String) {
    Popular("Popular"), Week("This week"), Recent("New releases"), Upcoming("Upcoming"), Rated("Top rated")
}

internal val Feed.allowsYear get() = this == Feed.Popular || this == Feed.Rated

internal data class Discover(
    val tv: Boolean? = false, val feed: Feed = Feed.Popular, val query: String = "",
    val services: String = "", val genre: Int = 0, val access: String = "", val language: String = "",
    val year: Int = 0, val rating: Int = 0, val market: String = "IN", val mood: String = "", val award: String = "",
    val company: Int? = null, val network: Int? = null, val shelf: HomeShelf? = null, val originCountry: String? = null
) {
    fun path(today: LocalDate = LocalDate.now()): String {
        shelf?.let { return it.path(today, market) }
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
            append("discover/$type?sort_by=$sort&watch_region=$market&include_adult=false")
            if (originCountry != null) append("&with_origin_country=$originCountry")
            if (network != null) append("&with_networks=$network")
            else if (company != null) append("&with_companies=$company")
            else append("&$date.lte=$to")
            if (from != null) append("&$date.gte=$from")
            if (year > 0 && feed.allowsYear) append(if (tv) "&first_air_date_year=$year" else "&primary_release_year=$year")
            if (feed == Feed.Rated) append("&vote_count.gte=100")
            if (rating > 0) append("&vote_average.gte=$rating")
            val moods = moodGenres(tv)[mood].orEmpty()
            if (genre != 0) append("&with_genres=$genre")
            else if (moods.isNotEmpty()) append("&with_genres=${encoded(moods.joinToString("|"))}")
            if (access.isNotBlank()) append("&with_watch_monetization_types=${encoded(access)}")
            if (services.isNotBlank()) append("&with_watch_providers=${encoded(services)}")
            if (language.isNotBlank()) append("&with_original_language=${encoded(language)}")
        }
    }
}

internal data class CachedShelf(val titles: List<Title>, val more: Boolean, val stored: Long)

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
    val results = remember(request, connections.revision) {
        Results().apply {
            val cached = connections.firstPages[request]
            if (cached != null && android.os.SystemClock.elapsedRealtime() - cached.stored < 300_000L) {
                titles = cached.titles
                more = cached.more
                loading = false
            }
        }
    }
    LaunchedEffect(results, results.page, results.attempt) {
        if (results.page == 1 && results.attempt == 0 && !results.loading) return@LaunchedEffect
        results.loading = true
        results.message = null
        try {
            if (request.query.isNotBlank()) delay(320)
            val path = request.path()
            val page = connections.query(path + (if ('?' in path) "&" else "?") + "page=${results.page}")
            val entries = page.rows("results").mapNotNull { json ->
                val tv = request.tv ?: when (json.text("media_type")) {
                    "movie" -> false
                    "tv" -> true
                    else -> return@mapNotNull null
                }
                json.asTitle(tv)
            }
            val moods = moodGenres(request.tv == true)[request.mood].orEmpty().mapNotNull { genres[it] }
            val suitable = if (request.genre == 0 || moods.isEmpty()) entries else
                entries.filter { title -> title.genre.split(", ").any { it in moods } }
            val matches = if (request.award.isBlank()) suitable else {
                val info = connections.awards(request.tv == true, suitable)
                suitable.filter { title -> matchesAward(title.tmdbId?.let { info[it] }, request.award) }
            }
            results.titles = (results.titles + matches).distinctBy { it.id }
            results.more = results.page < minOf(500, page.optInt("total_pages"))
            if (request.shelf != null && results.page == 1 && results.titles.isNotEmpty()) {
                connections.firstPages[request] = CachedShelf(results.titles, results.more, android.os.SystemClock.elapsedRealtime())
            }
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
