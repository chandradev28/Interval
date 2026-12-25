package com.chandradev.interval

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import org.json.JSONObject

internal data class Actor(val name: String, val role: String?, val photo: String?, val id: Int?)
internal data class SeasonArt(val number: Int, val name: String, val poster: String?, val year: String?, val count: Int = 0)
internal data class MovieCollection(val id: Int, val name: String, val poster: String? = null, val backdrop: String? = null)
internal data class TitleReview(val author: String, val body: String, val avatar: String?)
internal data class Studio(val name: String, val logo: String?, val id: Int? = null)
internal data class Service(val id: Int, val name: String, val logo: String?, val market: String = "IN")
internal data class Offer(val kind: String, val service: Service)
internal data class Guide(
    val cast: List<Actor>,
    val offers: List<Offer>,
    val watchUrl: String?,
    val trailers: List<String>,
    val studios: List<Studio>,
    val logo: String?,
    val info: List<Pair<String, String>>,
    val related: List<Title>,
    val reviews: List<TitleReview>,
    val crew: List<Actor>,
    val seasons: List<SeasonArt>,
    val collection: MovieCollection?,
    val networks: List<Studio>,
    val videoNames: Map<String, String>,
    val specials: SeasonArt?,
    val portrait: String?,
    val releases: ReleaseData? = null,
    val availability: Map<String, List<Offer>> = emptyMap(),
    val watchLinks: Map<String, String> = emptyMap()
) {
    val trailer get() = trailers.firstOrNull()
}

internal fun JSONObject.rows(field: String): List<JSONObject> {
    val items = optJSONArray(field) ?: return emptyList()
    return List(items.length()) { items.optJSONObject(it) }.filterNotNull()
}

internal fun JSONObject.image(field: String, size: String = "w185") =
    text(field)?.takeIf { it.startsWith("/") }?.let { "https://image.tmdb.org/t/p/$size$it" }

internal fun JSONObject.service(): Service? {
    val id = optInt("provider_id")
    if (id <= 0) return null
    return Service(id, text("provider_name") ?: return null, image("logo_path", "w92"))
}

internal fun displayDate(raw: String?): String? = raw?.let {
    runCatching { LocalDate.parse(it).format(DateTimeFormatter.ofPattern("MMM d, uuuu", Locale.ENGLISH)) }.getOrNull()
}

private fun JSONObject.names(field: String, key: String = "name") =
    rows(field).mapNotNull { it.text(key) }.distinct().take(5).joinToString(", ").ifBlank { null }

private val offerKinds = linkedMapOf(
    "flatrate" to "Subscription", "free" to "Free", "ads" to "With ads", "rent" to "Rent", "buy" to "Buy"
)

internal val videoId = Regex("[A-Za-z0-9_-]{11}")

internal fun parseGuide(json: JSONObject, original: Title, market: String = "IN"): Enrichment {
    val tv = original.series
    val old = original.facts
    val people = json.optJSONObject("aggregate_credits") ?: json.optJSONObject("credits")
    fun JSONObject.person(role: String?): Actor? {
        val name = text("name") ?: return null
        return Actor(name, role, image("profile_path", "w500"), optInt("id").takeIf { it > 0 })
    }
    val creators = if (tv) json.rows("created_by").mapNotNull { it.person("Creator") } else emptyList()
    val productionTeam = people?.rows("crew").orEmpty().flatMap { entry ->
        val jobs = entry.rows("jobs").mapNotNull { it.text("job") }.distinct()
        if (jobs.isEmpty()) listOfNotNull(entry.person(entry.text("job")))
        else jobs.mapNotNull { entry.person(it) }
    }.sortedBy { if (it.role == "Director") 0 else 1 }
    val crew = (creators + productionTeam).distinctBy { Triple(it.id, it.name, it.role) }
    val cast = people?.rows("cast").orEmpty().mapNotNull { entry ->
        val roles = entry.rows("roles").mapNotNull { it.text("character") }.distinct()
        entry.person(entry.text("character") ?: roles.joinToString(", ").ifBlank { null })
    }
    val collection = if (tv) null else json.optJSONObject("belongs_to_collection")?.let {
        val id = it.optInt("id")
        if (id > 0) MovieCollection(id, it.text("name") ?: "Collection",
            it.image("poster_path", "w780"), it.image("backdrop_path", "w1280")) else null
    }
    val specials = json.rows("seasons").firstOrNull {
        it.optInt("season_number", -1) == 0 && it.optInt("episode_count") > 0
    }?.let { SeasonArt(0, "Specials", it.image("poster_path", "w500"), null, it.optInt("episode_count").coerceAtMost(10000)) }
    val seasonArt = json.rows("seasons").mapNotNull {
        val number = it.optInt("season_number")
        if (number !in 1..500) return@mapNotNull null
        SeasonArt(number, it.text("name") ?: "Season $number", it.image("poster_path", "w500"),
            it.text("air_date")?.take(4))
    }.distinctBy { it.number }.sortedBy { it.number }
    val markets = json.optJSONObject("watch/providers")?.optJSONObject("results")
    val availability = mutableMapOf<String, List<Offer>>()
    val links = mutableMapOf<String, String>()
    if (markets != null) for (code in markets.keys()) {
        val region = markets.optJSONObject(code) ?: continue
        availability[code] = offerKinds.flatMap { (field, kind) ->
            region.rows(field).mapNotNull { it.service()?.let { service -> Offer(kind, service.copy(market = code)) } }
        }.distinctBy { it.kind to it.service.id }
        region.text("link")?.takeIf { it.startsWith("https://www.themoviedb.org/") }?.let { links[code] = it }
    }
    val offers = availability[market].orEmpty()
    val videos = json.optJSONObject("videos")?.rows("results").orEmpty()
    val trailers = videos.filter {
        it.text("site") == "YouTube" && it.text("type") in listOf("Trailer", "Teaser") && videoId.matches(it.optString("key"))
    }.sortedByDescending { (if (it.text("type") == "Trailer") 4 else 0) + (if (it.optBoolean("official")) 2 else 0) + (if (it.text("iso_639_1") == "en") 1 else 0) }
        .mapNotNull { it.text("key") }.distinct().take(12)
    val videoNames = videos.filter { it.optString("key") in trailers && it.text("site") == "YouTube" }
        .associate { it.optString("key") to (it.text("name") ?: it.text("type") ?: "Trailer") }
    val networks = json.rows("networks").mapNotNull {
        Studio(it.text("name") ?: return@mapNotNull null, it.image("logo_path", "w300"),
            it.optInt("id").takeIf { id -> id > 0 })
    }.distinctBy { it.name }
    val portrait = json.optJSONObject("images")?.rows("posters")?.firstOrNull {
        it.isNull("iso_639_1") && it.text("file_path")?.startsWith("/") == true
    }?.image("file_path", "w780")
    val studios = json.rows("production_companies").mapNotNull {
        Studio(it.text("name") ?: return@mapNotNull null, it.image("logo_path", "w300"),
            it.optInt("id").takeIf { id -> id > 0 })
    }.distinctBy { it.name }
    val logo = json.optJSONObject("images")?.rows("logos")?.filter { it.text("file_path")?.endsWith(".png") == true }
        ?.maxByOrNull { if (it.text("iso_639_1") == "en") 1 else 0 }?.image("file_path", "w500")
    val episodeMinutes = json.optJSONArray("episode_run_time")?.optInt(0) ?: 0
    val minutes = if (tv) episodeMinutes.takeIf { it > 0 } ?: json.optJSONObject("last_episode_to_air")?.optInt("runtime")
        else json.optInt("runtime")
    val duration = minutes?.takeIf { it > 0 }?.let {
        listOfNotNull(if (it >= 60) "${it / 60}h" else null, if (it % 60 > 0) "${it % 60}m" else null).joinToString(" ")
    }
    val seasons = json.rows("seasons").filter { it.optInt("season_number") in 1..500 }
        .associate { it.optInt("season_number") to it.optInt("episode_count").coerceIn(0, 10000) }
    val counts = if (seasons.isEmpty()) old.seasons else (1..seasons.keys.max()).map { seasons[it] ?: 0 }
    val vote = json.optDouble("vote_average", 0.0)
    val rating = if (vote > 0) String.format(Locale.US, "%.1f", vote / 2.0) else null
    val first = json.text(if (tv) "first_air_date" else "release_date")
    val facts = old.copy(
        anime = old.anime || json.isAnimeMetadata(),
        tvdbId = json.optJSONObject("external_ids")?.optInt("tvdb_id")?.takeIf { it > 0 } ?: old.tvdbId,
        imdb = json.optJSONObject("external_ids")?.text("imdb_id") ?: json.text("imdb_id") ?: old.imdb,
        date = displayDate(first) ?: old.date,
        runtime = duration ?: old.runtime, score = rating ?: old.score,
        tagline = json.text("tagline") ?: old.tagline,
        studio = json.names(if (tv) "networks" else "production_companies") ?: old.studio,
        seasons = counts, ongoing = json.optBoolean("in_production", old.ongoing),
        backdropOverride = old.backdropOverride ?: json.image("backdrop_path", "w1280")
    )
    val originalTitle = json.text(if (tv) "original_name" else "original_title")
    val title = original.copy(
        tmdbId = json.getInt("id"), metadata = facts,
        genre = json.names("genres") ?: original.genre, overview = json.text("overview") ?: original.overview,
        poster = json.image("poster_path", "w500") ?: original.poster,
        year = first?.take(4)?.toIntOrNull() ?: original.year
    )
    val cert = if (tv) json.optJSONObject("content_ratings")?.rows("results")
        ?.firstOrNull { it.text("iso_3166_1") == market }?.text("rating")
    else json.optJSONObject("release_dates")?.rows("results")
        ?.firstOrNull { it.text("iso_3166_1") == market }?.rows("release_dates")?.firstNotNullOfOrNull { it.text("certification") }
    val next = json.optJSONObject("next_episode_to_air")
    val info = buildList {
        json.text("status")?.let { add("Status" to it) }
        if (next != null) displayDate(next.text("air_date"))?.let {
            add("Next episode" to "S${next.optInt("season_number")} E${next.optInt("episode_number")} · $it")
        }
        cert?.let { add("Parental Guide" to "$it · $market") }
        json.text("original_language")?.let { code ->
            val language = json.rows("spoken_languages").firstOrNull { it.text("iso_639_1") == code }
                ?.text("english_name") ?: Locale.forLanguageTag(code).getDisplayLanguage(Locale.ENGLISH)
            if (language.isNotBlank()) add("Original Language" to language)
        }
        if (!tv) {
            for ((key, label) in listOf("budget" to "Budget", "revenue" to "Revenue")) {
                val amount = json.optLong(key)
                if (amount > 0) add(label to ("\$" + String.format(Locale.US, "%,d", amount)))
            }
        }
        json.names("production_countries")?.let { add("Country" to it) }
    }
    val related = json.optJSONObject("recommendations")?.rows("results").orEmpty().mapNotNull {
        it.asTitle(tv)
    }.filter { it.id != original.id }.distinctBy { it.id }.take(12)
    val reviews = json.optJSONObject("reviews")?.rows("results").orEmpty().mapNotNull {
        val text = it.text("content") ?: return@mapNotNull null
        val avatar = it.optJSONObject("author_details")?.text("avatar_path")
            ?.takeIf { path -> path.startsWith("/") && ':' !in path }
            ?.let { path -> "https://image.tmdb.org/t/p/w185$path" }
        TitleReview(it.text("author") ?: "Reviewer", text.take(5000), avatar)
    }.take(10)
    val link = links[market]
    return Enrichment(title.overview, originalTitle, facts.backdropOverride, rating, title = title,
        guide = Guide(cast, offers, link, trailers, studios, logo, info, related, reviews, crew, seasonArt, collection,
            networks, videoNames, specials, portrait, if (tv) null else json.releaseData(), availability, links))
}

internal fun fetchGuide(key: Credential, title: Title, market: String, language: String = "en-US"): Enrichment {
    val type = if (title.series) "tv" else "movie"
    val imdb = title.facts.imdb
    val match = title.tmdbId ?: if (imdb != null && imdb.matches(Regex("tt[0-9]+"))) {
        ProviderApi.tmdb(key, "find/$imdb?external_source=imdb_id").rows("${type}_results").firstOrNull()?.optInt("id")
    } else null
    val id = match ?: run {
        ProviderApi.tmdb(key, "search/$type?query=${encoded(title.name)}&year=${title.year}").rows("results")
            .firstOrNull { it.text(if (title.series) "name" else "title").equals(title.name, true) }?.optInt("id")
    }
    if (id == null || id <= 0) throw ProviderFailure("No matching title on TMDB.")
    val certificate = if (title.series) "content_ratings" else "release_dates"
    val credits = if (title.series) "aggregate_credits" else "credits"
    val extras = "external_ids,$credits,watch/providers,videos,images,recommendations,reviews,$certificate"
    return parseGuide(ProviderApi.tmdb(key, "$type/$id?append_to_response=$extras&language=${encoded(language)}&include_image_language=en,null&include_video_language=en,hi,null"), title, market)
}
