package com.chandradev.interval

import java.net.URI
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject

internal data class StreamAddon(val name: String, val manifest: String, val types: List<String>,
    val prefixes: List<String>, val enabled: Boolean = true, val logo: String? = null, val logoChecked: Boolean = false,
    val subtitleTypes: List<String> = emptyList(), val subtitlePrefixes: List<String> = emptyList()) {
    val host get() = URI(manifest).host
    fun endpoint(series: Boolean, imdb: String, episode: EpisodeId?): String? {
        val type = if (series) "series" else "movie"
        if (type !in types || !imdb.matches(Regex("tt[0-9]+")) || series != (episode != null)) return null
        if (prefixes.isNotEmpty() && prefixes.none { imdb.startsWith(it) }) return null
        val id = if (episode == null) imdb else "$imdb:${episode.season}:${episode.number}"
        return URI(manifest).resolve("stream/$type/$id.json").toString()
    }
    fun json() = JSONObject().put("name",name).put("manifest",manifest).put("types",JSONArray(types))
        .put("prefixes", JSONArray(prefixes)).put("enabled",enabled).put("logo",logo).put("logoChecked",logoChecked)
        .put("subtitleTypes", JSONArray(subtitleTypes)).put("subtitlePrefixes", JSONArray(subtitlePrefixes))
}

internal data class StreamChoice(val name: String, val url: String, val youtube: Boolean, val headers: Map<String,String>,
    val badges: List<String> = emptyList(), val description: String = "", val subtitles: List<CaptionLink> = emptyList())

internal fun firstEpisode(counts: List<Int>, specials: Int): EpisodeId? {
    val index = counts.indexOfFirst { it > 0 }
    return when {
        index >= 0 -> EpisodeId(index + 1, 1)
        specials > 0 -> EpisodeId(0, 1)
        else -> null
    }
}

private val qualityPattern = Regex("""(?i)\b(2160p|1080p|720p|480p|4k|uhd|hdr10|hdr|hevc|h[.]?26[45]|av1|web[ .-]?dl|blu[ .-]?ray|aac|atmos|\d+(?:\.\d+)?\s*(?:gb|mb))\b""")

internal fun streamBadges(info: String) = qualityPattern.findAll(info).map { hit ->
    hit.value.uppercase().replace("P", "p")
}.distinct().take(6).toList()

private fun JSONObject.strings(key: String): List<String> {
    val array = optJSONArray(key) ?: return emptyList()
    return (0 until array.length()).mapNotNull { array.opt(it) as? String }
}

internal fun readAddons(raw: String): List<StreamAddon> = runCatching {
    val entries = JSONArray(raw)
    (0 until entries.length()).map {
        val row = entries.getJSONObject(it)
        StreamAddon(row.getString("name"), row.getString("manifest"), row.strings("types"),
            row.strings("prefixes"), row.optBoolean("enabled", true), row.text("logo"), row.optBoolean("logoChecked") && row.has("subtitleTypes"), row.strings("subtitleTypes"), row.strings("subtitlePrefixes"))
    }.distinctBy { it.manifest }
}.getOrDefault(emptyList())

internal fun httpsUrl(value: String): URI {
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
    fun resource(name: String) = (0 until resources.length()).mapNotNull {
        when (val resource = resources.opt(it)) {
            name -> data
            is JSONObject -> resource.takeIf { it.optString("name") == name }
            else -> null
        }
    }.firstOrNull()
    val stream = resource("stream")
    val subs = resource("subtitles")
    fun mediaTypes(row: JSONObject?) = row?.strings("types")?.ifEmpty { data.strings("types") }
        .orEmpty().filter { it == "movie" || it == "series" }
    val types = mediaTypes(stream)
    val captions = mediaTypes(subs)
    require(types.isNotEmpty() || captions.isNotEmpty())
    val name = data.getString("name").trim().take(80)
    require(name.isNotBlank())
    return StreamAddon(name,manifest,types,stream?.strings("idPrefixes").orEmpty().ifEmpty { data.strings("idPrefixes") },
        logo = data.text("logo")?.let { path ->
            runCatching { httpsUrl(URI(manifest).resolve(path).toString()).toString() }.getOrNull()
        }, logoChecked = true, subtitleTypes = captions,
        subtitlePrefixes = subs?.strings("idPrefixes").orEmpty().ifEmpty { data.strings("idPrefixes") })
}

internal suspend fun addonRequest(url: String) = withContext(Dispatchers.IO) {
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
    val hint = row.optJSONObject("behaviorHints")
    val lines = listOfNotNull(row.text("name"), row.text("title"), row.text("description"))
        .flatMap { it.lines() }.map { it.trim() }.filter { it.isNotBlank() }.distinct()
    val info = lines.joinToString(" ")
    val size = hint?.optLong("videoSize") ?: 0L
    val tags = streamBadges(info + " " + hint?.text("filename").orEmpty()).toMutableList()
    if (size > 0 && tags.none { it.endsWith("GB") || it.endsWith("MB") })
        tags.add(String.format(java.util.Locale.US, "%.1f GB", size / 1e9))
    StreamChoice(lines.firstOrNull().orEmpty()
        .take(220).ifBlank { if (yt != null) "YouTube" else URI(url).host },
        url, yt != null, headers, tags, lines.drop(1).joinToString("\n").take(1200), captionLinks(row))
}.distinctBy { it.url }.take(60)

internal suspend fun loadStreams(url: String) = parseStreams(addonRequest(url))
