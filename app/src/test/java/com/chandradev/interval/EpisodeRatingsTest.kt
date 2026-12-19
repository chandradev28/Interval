package com.chandradev.interval

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class EpisodeRatingsTest {
    private fun graph() = JSONObject("""{
        "show":{"tmdb_id":1396},
        "attribution":{"url":"https://seriesgraph.com/show/1396","icon":"https://seriesgraph.com/brand/icon.png"},
        "episodes":[
            {"season":1,"episode":1,"rating":9.4,"votes":200},
            {"season":1,"episode":2,"rating":9,"votes":0},
            {"season":1,"episode":3,"rating":11,"votes":5},
            {"season":2,"episode":2,"rating":8,"votes":15}
        ]}""")

    @Test fun fallBackPerEpisodeWithoutOverwritingSeriesGraph() {
        val scores = parseSeriesRatings(graph(), 1396).scores
        val season = tmdbSeason(JSONObject("""{"episodes":[
            {"episode_number":1,"vote_average":5.5,"vote_count":5},
            {"episode_number":2,"vote_average":7.25,"vote_count":34},
            {"episode_number":3,"vote_average":0,"vote_count":0},
            {"episode_number":4,"season_number":2,"vote_average":9,"vote_count":21}
        ]}"""), 1)
        val merged = mergeSeasonScores(1, 4, scores, season)
        assertEquals(2, merged.size)
        val one = merged.getValue(EpisodeId(1,1))
        assertEquals(9.4, one.value, 0.001)
        assertNotNull(one.credit)
        assertEquals(200, one.votes)
        val two = merged.getValue(EpisodeId(1,2))
        assertEquals(7.25, two.value, 0.001)
        assertNull(two.credit)
        assertEquals(34, two.votes)
        assertEquals(2, mergeSeasonScores(1, 4, emptyMap(), season).size)
    }

    @Test fun rejectMismatchedShowsAndInvalidAttribution() {
        assertThrows(ProviderFailure::class.java) { parseSeriesRatings(graph(), 99) }
        val response = graph()
        response.getJSONObject("attribution").put("url","https://seriesgraph.com.example.org/")
        assertThrows(ProviderFailure::class.java) { parseSeriesRatings(response, 1396) }
    }

    @Test fun specialsStaySeparateFromRegularProgress() {
        val data = JSONObject("""{"id":777,"name":"Example","seasons":[
            {"season_number":0,"episode_count":3,"poster_path":"/specials.jpg"},
            {"season_number":1,"episode_count":1}
        ]}""")
        val details = parseGuide(data, data.asTitle(true)!!)
        val facts = details.title!!.facts
        assertEquals(3, details.guide!!.specials!!.count)
        val special = Progress(false, null, emptySet()).toggleEpisode(facts, "S0E1", "Today")
        assertFalse(special.watched)
        assertEquals(0, special.regularCount)
        val watched = special.toggleEpisode(facts, "S1E1", "Today")
        assertTrue(watched.watched)
        assertTrue(watched.toggleEpisode(facts, "S0E1", "Today").watched)
        assertEquals(setOf("S0E1"), watched.markAll(facts, false, "Today").episodes)
        assertEquals("13 November 2022", episodeDate("2022-11-13"))
    }
}
