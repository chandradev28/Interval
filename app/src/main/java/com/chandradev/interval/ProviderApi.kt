package com.chandradev.interval

import org.json.JSONArray
import org.json.JSONObject
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import javax.net.ssl.HttpsURLConnection

internal enum class Provider(val label: String, val summary: String, val website: String) {
    TMDB("TMDB", "Synopses, scores and backdrops", "https://www.themoviedb.org/settings/api"),
    MDBLIST("MDBList", "IMDb, Rotten Tomatoes and more", "https://mdblist.com/preferences/"),
    TVDB("TheTVDB", "Series information and episode names", "https://thetvdb.com/api-information")
}

// Intentionally not a data class. Never include credentials in diagnostics or saved UI state.
internal class Credential(val key: String, val pin: String = "")

internal class ProviderFailure(val hint: String) : Exception()

internal data class Enrichment(
    val overview: String? = null,
    val originalTitle: String? = null,
    val backdrop: String? = null,
    val tmdbScore: String? = null,
    val ratings: Map<String, String> = emptyMap(),
    val episodeNames: Map<String, String> = emptyMap()
)

private fun JSONObject.text(field: String): String? =
    if (isNull(field)) null else optString(field).trim().ifBlank { null }

internal fun readRatings(array: JSONArray): Map<String, String> = buildMap {
    for (i in 0 until array.length()) {
        val row = array.optJSONObject(i) ?: continue
        val value = row.optDouble("value", Double.NaN)
        if (!value.isFinite() || value < 0) continue
        val source = row.optString("source")
        val name = when (source) {
            "imdb" -> "IMDb"
            "tmdb" -> "TMDB"
            "tomatoes" -> "Rotten Tomatoes"
            "popcorn", "audience", "tomatoesaudience" -> "Audience"
            "metacritic" -> "Metacritic"
            "metacriticuser" -> "Metacritic users"
            "letterboxd" -> "Letterboxd"
            "trakt" -> "Trakt"
            "myanimelist", "mal" -> "MyAnimeList"
            else -> continue
        }
        val display = when (source) {
            "imdb", "metacriticuser", "myanimelist", "mal" ->
                if (value <= 10) String.format(Locale.US, "%.1f/10", value) else continue
            "letterboxd" -> {
                val stars = row.optDouble("score", Double.NaN).takeIf { it in 0.0..100.0 }?.div(20) ?: value
                if (stars > 5) continue
                String.format(Locale.US, "%.1f/5", stars)
            }
            "metacritic" -> if (value <= 100) "${value.toInt()}/100" else continue
            else -> if (value <= 100) "${value.toInt()}%" else continue
        }
        put(name, display)
    }
}

internal fun readEpisodeNames(array: JSONArray, known: Set<String>): Map<String, String> = buildMap {
    for (i in 0 until array.length()) {
        val row = array.optJSONObject(i) ?: continue
        val id = "S${row.optInt("seasonNumber")}E${row.optInt("number")}"
        if (id in known) row.text("name")?.let { put(id, it) }
    }
}

internal object ProviderApi {
    private fun encode(value: String) = URLEncoder.encode(value, "UTF-8")

    // No redirects, HTTP logging, persistent HTTP cache or raw error bodies.
    private fun request(url: String, bearer: String? = null, body: JSONObject? = null): JSONObject {
        val connection = URL(url).openConnection() as HttpsURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 8000
            connection.readTimeout = 10000
            connection.useCaches = false
            connection.setRequestProperty("Accept", "application/json")
            if (bearer != null) connection.setRequestProperty("Authorization", "Bearer $bearer")
            if (body != null) {
                connection.requestMethod = "POST"
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                connection.outputStream.use { it.write(body.toString().toByteArray()) }
            }
            when (connection.responseCode) {
                in 200..299 -> return JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
                400, 401, 403 -> throw ProviderFailure("Access denied. Check the key and any required PIN.")
                429 -> throw ProviderFailure("Request limit reached. Try later.")
                else -> throw ProviderFailure("Provider unavailable. Try again later.")
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun tmdb(credential: Credential, path: String): JSONObject {
        val url = "https://api.themoviedb.org/3/$path"
        val key = credential.key
        if (key.startsWith("eyJ")) return request(url, bearer = key)
        val separator = if ('?' in path) "&" else "?"
        return request("$url${separator}api_key=${encode(key)}")
    }

    private fun mdb(credential: Credential, type: String, id: String) =
        request("https://api.mdblist.com/imdb/$type/$id/?apikey=${encode(credential.key)}")

    private fun tvLogin(credential: Credential): String {
        val body = JSONObject().put("apikey", credential.key)
        if (credential.pin.isNotBlank()) body.put("pin", credential.pin)
        return request("https://api4.thetvdb.com/v4/login", body = body)
            .optJSONObject("data")?.text("token")
            ?: throw ProviderFailure("Sign-in failed. Check the key and subscriber PIN.")
    }

    fun verify(provider: Provider, credential: Credential) {
        val ok = when (provider) {
            Provider.TMDB -> tmdb(credential, "movie/550").optInt("id") == 550
            Provider.MDBLIST -> mdb(credential, "movie", "tt0137523").optJSONArray("ratings") != null
            Provider.TVDB -> request("https://api4.thetvdb.com/v4/series/81189", tvLogin(credential))
                .optJSONObject("data")?.optInt("id") == 81189
        }
        if (!ok) throw ProviderFailure("Could not verify this key. Check your account or quota.")
    }

    fun load(provider: Provider, credential: Credential, title: Title): Enrichment {
        val id = title.facts.imdb ?: return Enrichment()
        require(id.matches(Regex("tt[0-9]+")))
        return when (provider) {
            Provider.TMDB -> {
                val key = if (title.series) "tv_results" else "movie_results"
                val result = tmdb(credential, "find/$id?external_source=imdb_id")
                    .optJSONArray(key)?.optJSONObject(0) ?: return Enrichment()
                val path = result.text("backdrop_path")
                val vote = result.optDouble("vote_average", 0.0)
                Enrichment(
                    overview = result.text("overview"),
                    originalTitle = result.text(if (title.series) "original_name" else "original_title"),
                    backdrop = path?.let { "https://image.tmdb.org/t/p/w1280$it" },
                    tmdbScore = if (vote > 0) String.format(Locale.US, "%.1f", vote / 2) else null
                )
            }
            Provider.MDBLIST -> {
                val type = if (title.series) "show" else "movie"
                val ratings = mdb(credential, type, id).optJSONArray("ratings") ?: return Enrichment()
                Enrichment(ratings = readRatings(ratings))
            }
            Provider.TVDB -> {
                if (!title.series) return Enrichment()
                val token = tvLogin(credential)
                val base = "https://api4.thetvdb.com/v4"
                val series = request("$base/search/remoteid/$id", token)
                    .optJSONArray("data")?.optJSONObject(0)?.optJSONObject("series") ?: return Enrichment()
                val number = series.getInt("id")
                val data = request("$base/series/$number/episodes/default?page=0", token).optJSONObject("data")
                Enrichment(
                    overview = series.text("overview") ?: data?.optJSONObject("series")?.text("overview"),
                    episodeNames = readEpisodeNames(data?.optJSONArray("episodes") ?: JSONArray(), title.facts.episodes)
                )
            }
        }
    }
}
