package com.chandradev.interval

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import org.junit.Assert.assertEquals
import org.junit.Test

class ProviderApiTest {
    @Test fun ratingsKeepSourceScalesAndSkipMissingValues() {
        val data = JSONArray("""[
            {"source":"imdb","value":8.7},
            {"source":"tomatoes","value":93},
            {"source":"letterboxd","value":4,"score":82},
            {"source":"myanimelist","value":null},
            {"source":"trakt","value":101},
            {"source":"other","value":100}
        ]""")
        assertEquals(mapOf("IMDb" to "8.7/10", "Rotten Tomatoes" to "93%",
            "Letterboxd" to "4.1/5"), readRatings(data))
    }

    @get:Rule val temp = TemporaryFolder()

    @Test fun requestedSeasonIncludesLaterPagesAndSkipsOtherSeasons() {
        val calls = mutableListOf<Int>()
        val data = collectTvSeason(12) { page ->
            calls.add(page)
            when (page) {
                0 -> JSONObject("""{"data":{"episodes":[
                    {"seasonNumber":1,"number":1,"name":"Pilot"},
                    {"seasonNumber":12,"number":1,"name":"Return","aired":"2026-01-01"}
                ]},"links":{"next":"?page=1"}}""")
                1 -> JSONObject("""{"data":{"episodes":[
                    {"seasonNumber":12,"number":2,"image":"https://example.org/still.jpg"},
                    {"seasonNumber":13,"number":3,"name":"Future"}
                ]},"links":{"next":null}}""")
                else -> error("Unexpected page")
            }
        }
        assertEquals(listOf(0, 1), calls)
        assertEquals(2, data.length())
        assertEquals("Return", data.getJSONObject("1").getString("name"))
        assertEquals("2026-01-01", data.getJSONObject("1").getString("date"))
        assertEquals("https://example.org/still.jpg", data.getJSONObject("2").getString("image"))
    }

    @Test fun cachedSeasonsSurviveReopeningAndAreIsolatedBySourceAndSeries() {
        val folder = temp.newFolder()
        fun load(provider: Provider, id: Int, season: Int, label: String) =
            SeasonCache(folder).load(provider, id, season) { JSONObject().put("1", label) }.getString("1")
        assertEquals("A", load(Provider.TVDB, 22, 5, "A"))
        assertEquals("A", load(Provider.TVDB, 22, 5, "ignored"))
        assertEquals("B", load(Provider.TVDB, 22, 6, "B"))
        assertEquals("C", load(Provider.TMDB, 22, 5, "C"))
        assertEquals("D", load(Provider.TVDB, 23, 5, "D"))
        folder.listFiles()!!.forEach { it.setLastModified(1000L) }
        val stale = SeasonCache(folder).load(Provider.TVDB, 22, 5) { throw IOException() }
        assertEquals("A", stale.getString("1"))
        assertEquals("refreshed", load(Provider.TVDB, 22, 5, "refreshed"))
    }
}
