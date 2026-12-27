package com.chandradev.interval

import androidx.compose.runtime.*
import com.nuvio.app.features.plugins.runtime.runProvider
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.json.JSONArray
import org.json.JSONObject

// Grouping is only presentation. Playback, renewal and Continue Watching use the individual source.
internal data class StreamQuery(val source: StreamAddon, val endpoint: String,
    val group: StreamAddon = source, val plugin: PluginCall? = null) {
    suspend fun load() = plugin?.execute() ?: loadStreams(endpoint)
}

internal fun streamQueries(addons: List<StreamAddon>, plugins: Plugins, series: Boolean, imdb: String?,
    tmdb: Int?, episode: EpisodeId?): List<StreamQuery> = buildList {
    if (series != (episode != null)) return@buildList
    for (addon in addons) {
        if (!addon.enabled) continue
        val endpoint = addon.endpoint(series, imdb.orEmpty(), episode) ?: continue
        add(StreamQuery(addon, endpoint))
    }
    if (!plugins.enabled || tmdb == null || tmdb <= 0) return@buildList
    for (repo in plugins.repos) {
        if (!repo.enabled) continue
        val key = "plugin://" + sourceId(repo.url)
        val group = StreamAddon(repo.name, key, emptyList(), emptyList(), logoChecked = true)
        for (provider in repo.sources) {
            if (!repo.active(provider)) continue
            val type = provider.mediaType(series) ?: continue
            val id = key + "/" + sourceId(provider.id)
            val source = group.copy(name = provider.name, manifest = id, logo = provider.logo)
            add(StreamQuery(source, id, if (plugins.grouped) group else source,
                PluginCall(provider, repo.revision, tmdb, type, episode)))
        }
    }
}

private val pluginSlots = Semaphore(4)
private val scripts = object : LinkedHashMap<Triple<String, String, Long>, String>(16, .75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Triple<String, String, Long>, String>) = size > 48
}

internal data class PluginCall(val provider: PluginSource, val revision: Long, val tmdb: Int,
    val type: String, val episode: EpisodeId?) {
    fun arguments(): String = JSONObject().put("tmdbId", tmdb.toString()).put("mediaType", type)
        .put("season", episode?.season ?: JSONObject.NULL).put("episode", episode?.number ?: JSONObject.NULL).toString()

    suspend fun execute(): List<StreamChoice> = withContext(Dispatchers.Default) {
        pluginSlots.withPermit {
            withTimeoutOrNull(60_000L) {
                val key = Triple(provider.script, provider.version, revision)
                val code = synchronized(scripts) { scripts[key] } ?: pluginText(provider.script).also {
                    require(it.isNotBlank() && !it.trimStart().startsWith("<"))
                    if (it.length <= 160_000) synchronized(scripts) { scripts[key] = it }
                }
                val raw = runProvider(code, provider.id, arguments())
                pluginResults(raw, provider)
            } ?: throw AddonFailure("Source timed out")
        }
    }
}

internal fun pluginResults(raw: String, provider: PluginSource): List<StreamChoice> {
    val rows = JSONArray(raw)
    for (i in 0 until rows.length()) {
        val entry = rows.optJSONObject(i) ?: continue
        entry.optJSONObject("url")?.let { nested ->
            entry.put("url", nested.text("url"))
            if (entry.isNull("headers")) entry.put("headers", nested.optJSONObject("headers"))
        }
        if (entry.text("name") == null && entry.text("title") == null) entry.put("name", provider.name)
        val info = listOfNotNull(entry.text("quality"), entry.text("size"), entry.text("language"),
            entry.text("provider")).distinct().joinToString(" · ")
        if (info.isNotEmpty()) entry.put("description", listOfNotNull(entry.text("description"), info).joinToString("\n"))
        entry.rows("subtitles").forEach { sub ->
            if (sub.text("lang") == null) sub.put("lang", sub.text("language") ?: sub.text("name"))
        }
    }
    return streamResults(JSONObject().put("streams", rows), provider.script)
}

internal data class SourceBatch(val streams: List<StreamChoice>, val error: String? = null)
internal data class StreamGroup(val label: StreamAddon, val sources: List<StreamAddon>) {
    fun choices(batches: Map<StreamAddon, SourceBatch>) = sources.flatMap { source ->
        batches[source]?.streams.orEmpty().map { source to it }
    }
}

internal fun List<StreamQuery>.groups() = groupBy({ it.group }, { it.source })
    .map { (label, sources) -> StreamGroup(label, sources) }

@Composable
internal fun rememberBatches(queries: List<StreamQuery>, refresh: Int,
    retries: Map<StreamAddon, Int> = emptyMap()): Map<StreamAddon, SourceBatch> {
    val batches = remember(queries, refresh) { mutableStateMapOf<StreamAddon, SourceBatch>() }
    for (query in queries) key(query.source.manifest) {
        val source = query.source
        LaunchedEffect(queries, query, refresh, retries[source]) {
            batches.remove(source)
            batches[source] = try {
                SourceBatch(query.load())
            } catch (e: CancellationException) {
                throw e
            } catch (_: LinkageError) {
                SourceBatch(emptyList(), "Plugin runtime unavailable")
            } catch (e: Exception) {
                val message = if (query.plugin != null && e !is AddonFailure) "Source failed" else addonError(e)
                SourceBatch(emptyList(), message)
            }
        }
    }
    return batches
}
