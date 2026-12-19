package com.chandradev.interval

import java.io.File
import java.io.IOException
import org.json.JSONObject

internal fun collectTvSeason(season: Int, fetch: (Int) -> JSONObject): JSONObject {
    val result = JSONObject()
    var page = 0
    while (true) {
        val response = fetch(page)
        val episodes = response.getJSONObject("data").getJSONArray("episodes")
        val before = result.length()
        for (i in 0 until episodes.length()) {
            val row = episodes.getJSONObject(i)
            val number = row.optInt("number")
            if (row.optInt("seasonNumber") == season && number > 0) {
                result.put(number.toString(), JSONObject()
                    .put("name", row.text("name"))
                    .put("image", row.text("image")?.takeIf { it.startsWith("https://") })
                    .put("overview", row.text("overview"))
                    .put("date", row.text("aired")))
            }
        }
        val next = response.optJSONObject("links")?.text("next")
        if (next == null || next == "null") return result
        if (result.length() == before) throw IOException("Repeated TVDB episode page")
        page++
    }
}

internal fun tmdbSeason(response: JSONObject, season: Int): JSONObject {
    val result = JSONObject()
    val episodes = response.getJSONArray("episodes")
    for (i in 0 until episodes.length()) {
        val row = episodes.getJSONObject(i)
        val number = row.optInt("episode_number")
        if (number > 0 && row.optInt("season_number", season) == season) {
            result.put(number.toString(), JSONObject()
                .put("name", row.text("name"))
                .put("image", row.image("still_path", "w500"))
                .put("score", row.optDouble("vote_average", 0.0).takeIf { it.isFinite() && it > 0 && it <= 10 })
                .put("votes", row.optInt("vote_count").coerceAtLeast(0))
                .put("overview", row.text("overview"))
                .put("date", row.text("air_date")))
        }
    }
    return result
}

// Only public episode metadata goes on disk. No authentication or watch history.
internal class SeasonCache(private val directory: File) {
    fun load(provider: Provider, series: Int, season: Int, fetch: () -> JSONObject): JSONObject {
        val prefix = if (provider == Provider.TMDB) "TMDB-v2" else provider.name
        val file = File(directory, "$prefix-$series-$season.json")
        val cached = if (file.isFile) runCatching { JSONObject(file.readText()) }.getOrNull() else null
        if (cached != null && System.currentTimeMillis() - file.lastModified() in 0L until 86_400_000L)
            return cached
        val data = try {
            fetch()
        } catch (e: IOException) {
            return cached ?: throw e
        }
        if (data.length() > 0) runCatching {
            directory.mkdirs()
            val tmp = File.createTempFile("season", ".tmp", directory)
            try {
                tmp.writeText(data.toString())
                tmp.renameTo(file)
            } finally {
                tmp.delete()
            }
            directory.listFiles()?.filter { it.extension == "json" }
                ?.sortedByDescending { it.lastModified() }?.drop(80)?.forEach { it.delete() }
        }
        return data
    }
}
