package com.chandradev.interval

import java.net.URI
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject

internal data class StreamAddon(val name: String, val manifest: String, val types: List<String>,
    val prefixes: List<String>, val enabled: Boolean = true) {
    val host get() = URI(manifest).host
    fun endpoint(series: Boolean, imdb: String, episode: EpisodeId?): String? {
        val type = if (series) "series" else "movie"
        if (type !in types || !imdb.matches(Regex("tt[0-9]+")) || series != (episode != null)) return null
        if (prefixes.isNotEmpty() && prefixes.none { imdb.startsWith(it) }) return null
        val id = if (episode == null) imdb else "$imdb:${episode.season}:${episode.number}"
        return URI(manifest).resolve("stream/$type/$id.json").toString()
    }
    fun json() = JSONObject().put("name",name).put("manifest",manifest).put("types",JSONArray(types))
        .put("prefixes", JSONArray(prefixes)).put("enabled",enabled)
}

internal data class StreamChoice(val name: String, val url: String, val youtube: Boolean, val headers: Map<String,String>)

private fun JSONObject.strings(key: String): List<String> {
    val array = optJSONArray(key) ?: return emptyList()
    return (0 until array.length()).mapNotNull { array.opt(it) as? String }
}

internal fun readAddons(raw: String): List<StreamAddon> = runCatching {
    val entries = JSONArray(raw)
    (0 until entries.length()).map {
        val row = entries.getJSONObject(it)
        StreamAddon(row.getString("name"), row.getString("manifest"), row.strings("types"),
            row.strings("prefixes"), row.optBoolean("enabled", true))
    }.distinctBy { it.manifest }
}.getOrDefault(emptyList())

private fun httpsUrl(value: String): URI {
    val uri = URI(value)
    require(uri.scheme.equals("https", true) && !uri.host.isNullOrBlank() && uri.userInfo == null && uri.fragment == null)
    return uri
}

internal fun manifestUrl(input: String): String {
    val raw = input.trim().replaceFirst(Regex("^stremio://",RegexOption.IGNORE_CASE), "https://")
    val uri = httpsUrl(raw)
    require(uri.path.endsWith("/manifest.json") && uri.rawQuery == null)
    return uri.normalize().toASCIIString()
}

internal fun parseAddon(manifest: String, data: JSONObject): StreamAddon {
    require(data.optJSONObject("behaviorHints")?.optBoolean("configurationRequired") != true)
    val resources = data.getJSONArray("resources")
    val stream = (0 until resources.length()).mapNotNull {
        when (val resource = resources.opt(it)) {
            "stream" -> data
            is JSONObject -> resource.takeIf { it.optString("name") == "stream" }
            else -> null
        }
    }.firstOrNull() ?: error("No stream resource")
    val types = stream.strings("types").ifEmpty { data.strings("types") }.filter { it == "movie" || it == "series" }
    require(types.isNotEmpty())
    val name = data.getString("name").trim().take(80)
    require(name.isNotBlank())
    return StreamAddon(name,manifest,types,stream.strings("idPrefixes").ifEmpty { data.strings("idPrefixes") })
}

private suspend fun addonRequest(url: String) = withContext(Dispatchers.IO) {
    val connection = httpsUrl(url).toURL().openConnection() as HttpsURLConnection
    try {
        connection.connectTimeout = 5000
        connection.readTimeout = 8000
        connection.instanceFollowRedirects = false
        connection.useCaches = false
        require(connection.responseCode == 200)
        val body = connection.inputStream.bufferedReader().use { reader ->
            val block = CharArray(8192)
            buildString {
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val count = reader.read(block)
                    if (count < 0) break
                    require(length + count <= 2_000_000)
                    append(block, 0, count)
                }
            }
        }
        JSONObject(body)
    } finally { connection.disconnect() }
}

internal suspend fun loadAddon(input: String): StreamAddon {
    val url = manifestUrl(input)
    return parseAddon(url, addonRequest(url))
}

internal fun parseStreams(data: JSONObject) = data.rows("streams").mapNotNull { row ->
    val yt = row.text("ytId")?.takeIf { videoId.matches(it) }
    val url = yt ?: row.text("url")?.takeIf { runCatching { httpsUrl(it) }.isSuccess } ?: return@mapNotNull null
    val request = row.optJSONObject("behaviorHints")?.optJSONObject("proxyHeaders")?.optJSONObject("request")
    val headers = buildMap<String,String> {
        for (key in listOf("User-Agent","Referer","Origin")) {
            request?.text(key)?.takeIf { it.length < 2048 && it.all { c -> c.code in 32..126 } }?.let { put(key,it) }
        }
    }
    StreamChoice(listOfNotNull(row.text("name"),row.text("title") ?: row.text("description"))
        .joinToString(" · ").take(180).ifBlank { if (yt != null) "YouTube" else URI(url).host },
        url, yt != null, headers)
}.distinctBy { it.url }.take(60)

internal suspend fun loadStreams(url: String) = parseStreams(addonRequest(url))
