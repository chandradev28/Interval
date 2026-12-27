package com.chandradev.interval

import java.net.URI
import java.io.IOException
import java.io.InterruptedIOException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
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
        return resourceUrl(manifest, "stream/$type/$id.json")
    }
    fun json() = JSONObject().put("name",name).put("manifest",manifest).put("types",JSONArray(types))
        .put("prefixes", JSONArray(prefixes)).put("enabled",enabled).put("logo",logo).put("logoChecked",logoChecked)
        .put("subtitleTypes", JSONArray(subtitleTypes)).put("subtitlePrefixes", JSONArray(subtitlePrefixes))
}

internal fun StreamChoice.badgeFields(provider: String) =
    listOfNotNull(filename, name, description, provider) + badgeMetadata

internal data class StreamChoice(val name: String, val url: String, val youtube: Boolean, val headers: Map<String,String>,
    val badges: List<String> = emptyList(), val description: String = "", val subtitles: List<CaptionLink> = emptyList(),
    val mimeType: String? = null, val filename: String? = null,
    val sizeLabel: String? = null, val badgeMetadata: List<String> = emptyList())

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
    val url = requireNotNull(raw.toHttpUrlOrNull())
    require(url.isHttps && url.username.isEmpty() && url.password.isEmpty() && url.fragment == null)
    require(url.encodedPath.endsWith("/manifest.json"))
    return url.toUri().toASCIIString()
}

// Resolve only add-on endpoints against the configured path. Never copy its query to artwork.
internal fun resourceUrl(manifest: String, path: String): String {
    val uri = httpsUrl(manifest)
    val base = manifest.substringBefore('?').substringBeforeLast('/')
    return base + "/" + path + (uri.rawQuery?.let { "?" + it } ?: "")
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

private val addonClient by lazy {
    OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .callTimeout(55, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(false)
        .build()
}

internal class AddonFailure(val reason: String, val transient: Boolean = false) : IOException(reason)

internal fun addonError(error: Exception): String = when (error) {
    is AddonFailure -> error.reason
    is UnknownHostException -> "Host unavailable"
    is SSLException -> "Secure connection failed"
    is InterruptedIOException -> "Request timed out"
    is org.json.JSONException -> "Invalid add-on response"
    is IOException -> "Connection failed"
    else -> "Check the add-on configuration"
}

internal fun responseFailure(code: Int) = AddonFailure(when (code) {
    401, 403 -> "Access denied ($code)"
    404 -> "Endpoint not found"
    429 -> "Rate limited. Try later"
    in 300..399 -> "Redirect blocked"
    else -> "Server error ($code)"
}, code in setOf(502, 503, 504))

private suspend fun fetchAddon(request: Request): JSONObject = suspendCancellableCoroutine { result ->
    val call = addonClient.newCall(request)
    result.invokeOnCancellation { call.cancel() }
    call.enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) = result.resumeWithException(e)

        override fun onResponse(call: Call, response: Response) {
            val json = try {
                response.use {
                    if (!it.isSuccessful) throw responseFailure(it.code)
                    val body = it.body ?: throw AddonFailure("Empty response")
                    val text = body.charStream().use { reader ->
                        val block = CharArray(8192)
                        buildString {
                            while (result.isActive) {
                                val count = reader.read(block)
                                if (count < 0) break
                                if (length + count > 8_000_000) throw AddonFailure("Response too large")
                                append(block, 0, count)
                            }
                        }
                    }
                    if (!result.isActive) return
                    if (text.trimStart().startsWith("<")) throw AddonFailure("Add-on returned a web page")
                    JSONObject(text)
                }
            } catch (e: Exception) {
                result.resumeWithException(e)
                return
            }
            result.resume(json)
        }
    })
}

internal suspend fun addonRequest(url: String): JSONObject {
    val request = Request.Builder().url(httpsUrl(url).toString())
        .header("Accept", "application/json").header("User-Agent", "Interval/Android").build()
    return try {
        fetchAddon(request)
    } catch (e: AddonFailure) {
        if (!e.transient) throw e
        delay(800)
        fetchAddon(request)
    }
}

internal suspend fun loadAddon(input: String): StreamAddon {
    val url = manifestUrl(input)
    return parseAddon(url, addonRequest(url))
}

private val playbackHeaderNames = listOf("User-Agent", "Referer", "Origin", "Accept", "Accept-Language",
    "X-Requested-With", "Authorization", "Cookie").associateBy { it.lowercase() } + ("referrer" to "Referer")

// Range and Host belong to the transport. PlaybackNetwork scopes credentials to the media origin.
private fun playbackHeaders(row: JSONObject, suffix: String): Map<String,String> = buildMap {
    fun addHeader(key: String, raw: String?) {
        val name = playbackHeaderNames[key.trim().lowercase()] ?: return
        val value = raw?.trim()?.takeIf { it.length in 1..2048 && it.all { c -> c.code in 32..126 } } ?: return
        put(name, value)
    }
    if (suffix.isNotEmpty()) {
        val parsed = ("https://headers.invalid/?" + suffix).toHttpUrlOrNull()
        parsed?.queryParameterNames?.forEach { addHeader(it, parsed.queryParameter(it)) }
    }
    val hint = row.optJSONObject("behaviorHints")
    for (request in listOfNotNull(row.optJSONObject("headers"), row.optJSONObject("proxyHeaders")?.optJSONObject("request"), hint?.optJSONObject("headers"),
        hint?.optJSONObject("proxyHeaders")?.optJSONObject("request"))) {
        for (key in request.keys()) addHeader(key, request.opt(key) as? String)
    }
}

private fun mediaLink(raw: String, endpoint: String?): String? {
    val link = raw.toHttpUrlOrNull() ?: when {
        raw.startsWith("//") -> ("https:" + raw).toHttpUrlOrNull()
        raw.startsWith("/") || raw.startsWith("./") || raw.startsWith("../") -> endpoint?.toHttpUrlOrNull()?.resolve(raw)
        else -> null
    } ?: return null
    if (!link.isHttps || link.username.isNotEmpty() || link.password.isNotEmpty()) return null
    return link.newBuilder().fragment(null).build().toUri().toASCIIString()
}

private fun youtubeSource(raw: String?): String? {
    val url = raw?.toHttpUrlOrNull() ?: return null
    if (!url.isHttps || url.username.isNotEmpty() || url.password.isNotEmpty()) return null
    val id = when (url.host) {
        "youtu.be" -> url.pathSegments.firstOrNull()
        "www.youtube.com", "youtube.com", "m.youtube.com", "www.youtube-nocookie.com" ->
            when (url.pathSegments.firstOrNull()) {
                "watch" -> url.queryParameter("v")
                "embed", "shorts", "live" -> url.pathSegments.getOrNull(1)
                else -> null
            }
        else -> null
    }
    return id?.takeIf { videoId.matches(it) }
}

internal fun parseStreams(data: JSONObject, endpoint: String? = null) = data.rows("streams").mapNotNull { row ->
    val yt = row.text("ytId")?.takeIf { videoId.matches(it) }
        ?: youtubeSource(row.text("url") ?: row.text("externalUrl"))
    val raw = row.text("url") ?: row.text("externalUrl")?.takeIf {
        it.substringBefore('?').substringBefore('#').substringAfterLast('.').lowercase() in
            setOf("m3u8", "mpd", "mp4", "webm", "mkv", "m4v", "mov", "ts")
    }.orEmpty()
    val separator = raw.indexOf('|').takeIf { i ->
        i >= 0 && raw.substring(i + 1).split('&').any { it.substringBefore('=').lowercase() in playbackHeaderNames }
    }
    val url = yt ?: mediaLink(raw.take(separator ?: raw.length).trim(), endpoint) ?: return@mapNotNull null
    val headers = playbackHeaders(row, separator?.let { raw.substring(it + 1) }.orEmpty())
    val hint = row.optJSONObject("behaviorHints")
    val response = hint?.optJSONObject("proxyHeaders")?.optJSONObject("response")
        ?: row.optJSONObject("proxyHeaders")?.optJSONObject("response")
    val type = response?.keys()?.asSequence()?.firstOrNull { it.equals("Content-Type", true) }
        ?.let { response.text(it) } ?: hint?.text("contentType") ?: row.text("mimeType") ?: row.text("type")
    val mime = com.nuvio.app.features.player.adaptiveMime(type, url)
        ?: com.nuvio.app.features.player.adaptiveMime(null, hint?.text("filename").orEmpty())
    val lines = listOfNotNull(row.text("name"), row.text("title"), row.text("description"))
        .flatMap { it.lines() }.map { it.trim() }.filter { it.isNotBlank() }.distinct()
    val info = lines.joinToString(" ")
    val size = listOfNotNull(hint?.optLong("videoSize"), row.optLong("videoSize"), row.optLong("size"))
        .firstOrNull { it > 0 } ?: 0L
    val filename = (hint?.text("filename") ?: row.text("filename") ?: row.text("fileName"))?.take(512)
    val metadata = buildList {
        for (record in listOfNotNull(row, row.optJSONObject("parsed"))) {
            for (field in listOf("quality", "resolution", "codec", "videoCodec", "audioCodec", "channels",
                "audio", "language", "hdr", "source", "provider", "releaseGroup", "rawTitle", "parsedTitle",
                "edition", "group", "torrentName", "size")) {
                val values = record.optJSONArray(field)
                val text = if (values == null) record.text(field) else (0 until minOf(values.length(), 12))
                    .joinToString(" ") { values.optString(it) }
                if (!text.isNullOrBlank()) add(text.take(160))
            }
        }
    }.distinct()
    val tags = streamBadges(info + " " + hint?.text("filename").orEmpty()).toMutableList()
    if (size > 0 && tags.none { it.endsWith("GB") || it.endsWith("MB") })
        tags.add(String.format(java.util.Locale.US, "%.1f GB", size / 1e9))
    StreamChoice(lines.firstOrNull().orEmpty()
        .take(220).ifBlank { if (yt != null) "YouTube" else URI(url).host },
        url, yt != null, headers, tags, lines.drop(1).joinToString("\n").take(1200), captionLinks(row), mime, filename,
        streamSizeLabel(size, listOfNotNull(info, row.text("size"), filename).joinToString(" ")), metadata)
}.distinctBy { Triple(it.url, it.headers, it.mimeType) }.take(60)

internal fun streamResults(data: JSONObject, endpoint: String? = null): List<StreamChoice> {
    val entries = data.optJSONArray("streams") ?: throw AddonFailure("Invalid stream response")
    val streams = parseStreams(data, endpoint)
    if (streams.isEmpty() && entries.length() > 0) throw AddonFailure("No supported stream links")
    if (streams.isEmpty() && !data.isNull("error")) throw AddonFailure("Add-on reported an error")
    return streams
}

internal suspend fun loadStreams(url: String) = withContext(Dispatchers.Default) {
    streamResults(addonRequest(url), url)
}

// Refresh only the selected provider and rendition. Ambiguous matches must go back to the user.
internal suspend fun renewStream(raw: String, providerId: String?, streamId: String?, imdb: String?,
    episode: EpisodeId?, plugins: Plugins = Plugins(), tmdb: Int? = null): StreamChoice? {
    if (providerId == null || streamId == null) return null
    val query = streamQueries(readAddons(raw), plugins, episode != null, imdb, tmdb, episode)
        .singleOrNull { sourceId(it.source.manifest) == providerId } ?: return null
    return query.load().singleOrNull { !it.youtube && it.identity() == streamId }
}
