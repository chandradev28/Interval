package com.chandradev.interval

import org.json.JSONArray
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

    @Test fun episodeNamesOnlyMatchExistingSeasonAndEpisodePairs() {
        val data = JSONArray("""[
            {"seasonNumber":0,"number":1,"name":"Special"},
            {"seasonNumber":1,"number":1,"name":"Pilot"},
            {"seasonNumber":2,"number":1,"name":"Return"},
            {"seasonNumber":2,"number":2,"name":null},
            {"seasonNumber":3,"number":1,"name":"Future"}
        ]""")
        assertEquals(mapOf("S1E1" to "Pilot", "S2E1" to "Return"),
            readEpisodeNames(data, setOf("S1E1", "S2E1", "S2E2")))
    }
}
