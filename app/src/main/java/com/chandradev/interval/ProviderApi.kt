package com.chandradev.interval

import org.json.JSONArray
import org.json.JSONObject
import java.net.URL
import java.io.IOException
import java.net.UnknownHostException
import java.net.SocketTimeoutException
import javax.net.ssl.SSLException
import java.util.Locale
import javax.net.ssl.HttpsURLConnection

internal enum class Provider(val label: String, val summary: String, val website: String) {
    TMDB("TMDB", "Synopses, scores and backdrops", "https://www.themoviedb.org/settings/api"),
    MDBLIST("MDBList", "Ratings, awards and nominations", "https://mdblist.com/preferences/"),
    TVDB("TheTVDB", "Series information, episode names and artwork", "https://thetvdb.com/api-information")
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
    val awards: String? = null,
    val episodeImages: Map<String, String> = emptyMap(),
    val episodeNames: Map<String, String> = emptyMap(),
    val title: Title? = null,
    val guide: Guide? = null
)

internal fun JSONObject.text(field: String): String? =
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
            "rogerebert" -> "Roger Ebert"
            "myanimelist", "mal" -> "MyAnimeList"
            else -> continue
        }
        val display = when (source) {
            "rogerebert" -> if (value <= 4) String.format(Locale.US, "%.1f/4", value) else continue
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

internal fun networkHint(error: IOException) = when (error) {
    is UnknownHostException -> "Cannot find the service. Check Private DNS or try another network."
    is SocketTimeoutException -> "The service timed out. Try again on another connection."
    is SSLException -> "Secure connection failed. Check the phone clock and network."
    else -> "Could not reach the service. Check your connection and try again."
}

internal fun normalizeTmdb(input: String): String {
    val key = input.trim().trim('"', '\'', '‘', '’', '“', '”')
        .replace(Regex("""(?i)^(?:authorization\s*:\s*)?(?:bearer\s+|api_key\s*=\s*)"""), "")
        .filterNot { it.isWhitespace() || it == '\u200b' || it == '\ufeff' }
    return when {
        key.matches(Regex("[a-fA-F0-9]{32}")) -> key.lowercase(Locale.ROOT)
        key.matches(Regex("""[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+""")) -> key
        else -> throw ProviderFailure("Use the 32-character TMDB API key or the full read access token.")
    }
}

internal object ProviderApi {
    // No redirects, HTTP logging, persistent HTTP cache or raw error bodies.
    private fun request(url: String, bearer: String? = null, body: JSONObject? = null): JSONObject {
        val connection = URL(url).openConnection() as HttpsURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 8000
            connection.readTimeout = 10000
            connection.useCaches = false
            connection.setRequestProperty("Accept", "application/json")
            connection.setRequestProperty("User-Agent", "Interval/0.6 (Android)")
            if (bearer != null) connection.setRequestProperty("Authorization", "Bearer $bearer")
            if (body != null) {
                connection.requestMethod = "POST"
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                connection.outputStream.use { it.write(body.toString().toByteArray()) }
            }
            val status = connection.responseCode
            // Some networks return an HTML block page rather than a TMDB JSON error.
            if (status in 500..599 || (status == 403 && connection.contentType?.contains("text/html") == true)) {
                throw IOException("Service unreachable")
            }
            when (status) {
                in 200..299 -> {
                    val bodyText = connection.inputStream.bufferedReader().use { it.readText() }
                    if (!bodyText.trimStart().startsWith("{")) throw IOException("Invalid server response")
                    return JSONObject(bodyText)
                }
                401 -> throw ProviderFailure("Key rejected (401). Check the key or subscriber PIN.")
                403 -> throw ProviderFailure("Access denied (403). Check account permissions or network restrictions.")
                404 -> throw ProviderFailure("Title unavailable on this service (404).")
                400 -> throw ProviderFailure("Invalid request (400). Check the key or PIN.")
                429 -> throw ProviderFailure("Request limit reached. Try later.")
                else -> throw ProviderFailure("Provider unavailable (HTTP $status). Try again later.")
            }
        } finally {
            connection.disconnect()
        }
    }

    @Volatile private var preferredHost = "api.themoviedb.org"

    internal fun tmdb(credential: Credential, path: String): JSONObject {
        val key = normalizeTmdb(credential.key)
        val first = preferredHost
        fun fetch(host: String): JSONObject {
            val url = "https://$host/3/$path"
            val separator = if ('?' in path) "&" else "?"
            return if ('.' in key) request(url, bearer = key)
                else request("$url${separator}api_key=$key")
        }
        return try {
            fetch(first)
        } catch (error: IOException) {
            // Retry transport failures on TMDB's other host, never forward redirects.
            val second = if (first == "api.themoviedb.org") "api.tmdb.org" else "api.themoviedb.org"
            fetch(second).also { preferredHost = second }
        }
    }

    private fun mdb(credential: Credential, type: String, id: String) =
        request("https://api.mdblist.com/imdb/$type/$id/?append_to_response=awards&apikey=${encoded(credential.key)}")

    private fun tvLogin(credential: Credential): String {
        val body = JSONObject().put("apikey", credential.key)
        if (credential.pin.isNotBlank()) body.put("pin", credential.pin)
        return request("https://api4.thetvdb.com/v4/login", body = body)
            .optJSONObject("data")?.text("token")
            ?: throw ProviderFailure("Sign-in failed. Check the key and subscriber PIN.")
    }

    fun verify(provider: Provider, credential: Credential) {
        val ok = when (provider) {
            Provider.TMDB -> tmdb(credential, "authentication").optBoolean("success")
            Provider.MDBLIST -> mdb(credential, "movie", "tt0137523").optJSONArray("ratings") != null
            Provider.TVDB -> request("https://api4.thetvdb.com/v4/series/81189", tvLogin(credential))
                .optJSONObject("data")?.optInt("id") == 81189
        }
        if (!ok) throw ProviderFailure("Could not verify this key. Check your account or quota.")
    }

    fun load(provider: Provider, credential: Credential, title: Title, market: String): Enrichment {
        fun externalId() = title.facts.imdb?.takeIf { it.matches(Regex("tt[0-9]+")) }
        return when (provider) {
            Provider.TMDB -> fetchGuide(credential, title, market)
            Provider.MDBLIST -> {
                val id = externalId() ?: return Enrichment()
                val type = if (title.series) "show" else "movie"
                val data = mdb(credential, type, id)
                Enrichment(
                    ratings = readRatings(data.optJSONArray("ratings") ?: JSONArray()),
                    awards = data.text("awards")?.takeUnless { it.equals("N/A", true) }
                )
            }
            Provider.TVDB -> {
                if (!title.series) return Enrichment()
                val id = externalId() ?: return Enrichment()
                val token = tvLogin(credential)
                val base = "https://api4.thetvdb.com/v4"
                val series = request("$base/search/remoteid/$id", token)
                    .optJSONArray("data")?.optJSONObject(0)?.optJSONObject("series") ?: return Enrichment()
                val number = series.getInt("id")
                val data = request("$base/series/$number/episodes/default?page=0", token).optJSONObject("data")
                Enrichment(
                    overview = series.text("overview") ?: data?.optJSONObject("series")?.text("overview"),
                    episodeImages = data?.rows("episodes").orEmpty().mapNotNull { row ->
                        val image = row.text("image")?.takeIf { it.startsWith("https://") } ?: return@mapNotNull null
                        "S${row.optInt("seasonNumber")}E${row.optInt("number")}" to image
                    }.toMap(),
                    episodeNames = readEpisodeNames(data?.optJSONArray("episodes") ?: JSONArray(), title.facts.episodes)
                )
            }
        }
    }
}
