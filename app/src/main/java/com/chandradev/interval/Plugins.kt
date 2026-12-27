package com.chandradev.interval

import android.content.SharedPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONArray
import org.json.JSONObject

internal const val PLUGINS_KEY = "stream-plugins-v1"

internal data class PluginSource(val id: String, val name: String, val script: String,
    val types: List<String>, val available: Boolean, val logo: String?, val version: String) {
    fun mediaType(series: Boolean): String? = when {
        !series -> "movie".takeIf { it in types }
        "series" in types -> "series"
        types.any { it == "tv" || it == "show" || it == "other" } -> "tv"
        else -> null
    }
}

internal data class PluginRepo(val url: String, val name: String, val version: String, val sources: List<PluginSource>,
    val enabled: Boolean = true, val disabled: Set<String> = emptySet(), val revision: Long = 0L) {
    val host get() = url.toHttpUrl().host
    fun active(source: PluginSource) = source.available && source.id !in disabled
    fun toggle(source: PluginSource): PluginRepo {
        if (!source.available) return this
        return copy(disabled = if (active(source)) disabled + source.id else disabled - source.id)
    }
    fun select(matches: List<PluginSource>, enable: Boolean): PluginRepo {
        val ids = matches.filter { it.available }.map { it.id }.toSet()
        return copy(disabled = if (enable) disabled - ids else disabled + ids)
    }
    fun json() = JSONObject().put("url", url).put("name", name).put("version", version)
        .put("enabled", enabled).put("disabled", JSONArray(disabled.toList())).put("revision", revision)
        .put("scrapers", JSONArray(sources.map {
            JSONObject().put("id", it.id).put("name", it.name).put("filename", it.script)
                .put("version", it.version).put("supportedTypes", JSONArray(it.types))
                .put("enabled", it.available).put("logo", it.logo)
        }))
}

internal data class Plugins(val enabled: Boolean = false, val grouped: Boolean = false,
    val repos: List<PluginRepo> = emptyList()) {
    fun update(repo: PluginRepo) = copy(repos = repos.map { if (it.url == repo.url) repo else it })
    fun install(repo: PluginRepo): Plugins {
        val old = repos.find { it.url == repo.url } ?: return copy(repos = repos + repo)
        return update(repo.copy(enabled = old.enabled, disabled = old.disabled.intersect(repo.sources.map { it.id }.toSet()),
            revision = old.revision + 1))
    }
    fun encode(): String = JSONObject().put("enabled", enabled).put("grouped", grouped)
        .put("repos", JSONArray(repos.map { it.json() })).toString()
}

private fun JSONObject.valuesOf(key: String): List<String> {
    val list = optJSONArray(key) ?: return emptyList()
    return (0 until list.length()).mapNotNull { list.opt(it) as? String }
}

internal fun readPlugins(raw: String?): Plugins {
    val data = runCatching { JSONObject(raw ?: return Plugins()) }.getOrNull() ?: return Plugins()
    return Plugins(data.optBoolean("enabled"), data.optBoolean("grouped"), data.rows("repos").mapNotNull { row ->
        runCatching {
            parsePluginRepo(row.getString("url"), row).copy(enabled = row.optBoolean("enabled", true),
                disabled = row.valuesOf("disabled").toSet(), revision = row.optLong("revision"))
        }.getOrNull()
    }.distinctBy { it.url })
}

internal fun SharedPreferences.plugins() = readPlugins(getString(PLUGINS_KEY, null))

internal fun pluginUrl(raw: String): String {
    val input = raw.trim().substringBefore('#')
    val url = requireNotNull((if ("://" in input) input else "https://$input").toHttpUrlOrNull())
    require(url.isHttps && url.username.isEmpty() && url.password.isEmpty())
    val path = url.encodedPath.trimEnd('/')
    return url.newBuilder().encodedPath(if (path.endsWith(".json")) path else "$path/manifest.json").build().toString()
}

internal fun parsePluginRepo(raw: String, data: JSONObject): PluginRepo {
    val url = pluginUrl(raw)
    val base = url.toHttpUrl()
    val name = requireNotNull(data.text("name")).take(100)
    val version = requireNotNull(data.text("version")).take(40)
    fun resolve(path: String?) = path?.let {
        base.resolve(if (it.startsWith("//")) it else it.trimStart('/'))?.takeIf { link ->
            link.isHttps && link.username.isEmpty() && link.password.isEmpty() && link.fragment == null
        }?.toString()
    }
    val sources = data.rows("scrapers").mapNotNull { row ->
        val platforms = row.valuesOf("supportedPlatforms")
        if (platforms.isNotEmpty() && platforms.none { it.equals("android", true) } ||
            row.valuesOf("disabledPlatforms").any { it.equals("android", true) }) return@mapNotNull null
        val id = row.text("id")?.takeIf { it.length <= 256 } ?: return@mapNotNull null
        val script = resolve(row.text("filename")) ?: return@mapNotNull null
        PluginSource(id, (row.text("name") ?: id).take(100), script,
            row.valuesOf("supportedTypes").map { it.lowercase() }.ifEmpty { listOf("movie", "tv") },
            row.optBoolean("enabled", true), resolve(row.text("logo")), row.text("version") ?: version)
    }.distinctBy { it.id }
    require(sources.isNotEmpty() && sources.size <= 500)
    return PluginRepo(url, name, version, sources)
}

internal suspend fun loadPluginRepo(raw: String) = withContext(Dispatchers.Default) {
    val url = pluginUrl(raw)
    parsePluginRepo(url, JSONObject(pluginText(url)))
}
