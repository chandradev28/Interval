package com.chandradev.interval

import java.time.LocalDate
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class DiscoveryFeaturesTest {
    @Test fun homeChartsStayInTheSelectedMediaType() {
        for (tv in listOf(false, true)) {
            val type = if (tv) "tv" else "movie"
            val paths = homeCharts(tv).map { it.path }
            assertEquals("trending/$type/day", paths.first())
            assertEquals("trending/$type/week", paths[1])
            assertTrue(paths.drop(2).all { it.startsWith("discover/$type?") })
        }
    }

    private fun movie(id: Int, genre: Int) = JSONObject("""{
        "id":$id, "title":"Title $id", "genre_ids":[$genre]
    }""").asTitle(false)!!

    @Test fun recommendationsReactToFeedbackAndExcludeAlreadySeenTitles() {
        val funny = movie(100001, 35)
        val scary = movie(100002, 27)
        val watched = movie(100003, 35)
        val feed = listOf(scary, watched, funny, scary)
        val taste = listOf(Taste(movie(100004, 35), 7), Taste(movie(100005, 27), -8))
        assertEquals(listOf(funny, scary), rankedPicks(feed, taste, setOf(watched.id)))
        assertEquals(scary, rankedPicks(feed, taste.map { it.copy(weight = -it.weight) }, emptySet()).first())
    }

    @Test fun distinctPremieresAndEpisodesAtYearBoundary() {
        val show = JSONObject("""{"id":123456,"name":"Example"}""").asTitle(true)!!
        val season = JSONObject("""{"episodes":[
            {"episode_number":1,"air_date":"2026-12-31","name":"Arrival"},
            {"episode_number":2,"air_date":"2027-01-01"},
            {"episode_number":3,"air_date":null},
            {"episode_number":4,"season_number":8,"air_date":"2027-01-02"}
        ]}""")
        val events = seasonReleases(show, 7, season)
        assertEquals(listOf(ReleaseKind.Premiere, ReleaseKind.Episode), events.map { it.kind })
        assertEquals(LocalDate.of(2027,1,1), events.last().day)
        assertTrue(events.first().info.contains("S7E1"))
    }

    @Test fun filtersUseRealAwardsAndCombineMoodWithLanguageAndYear() {
        assertTrue(matchesAward("Won 2 Oscars. 31 nominations", "Oscar winners"))
        assertTrue(matchesAward("Won 4 Primetime Emmys.", "Emmy winners"))
        assertTrue(matchesAward("7 wins & 23 nominations", "Nominees"))
        assertFalse(matchesAward("Nominated for 2 Oscars", "Winners"))
        assertFalse(matchesAward(null, "Winners"))
        val path = Discover(mood = "Feel good", language = "hi", year = 2009).path()
        assertTrue(path.contains("with_genres=35%7C10751%7C16"))
        assertTrue(path.contains("with_original_language=hi"))
        assertTrue(path.contains("primary_release_year=2009"))
    }

    @Test fun unsupportedTrailerFormatsFallBackToEmbeddedPlayback() {
        val id = "abcdefghijk"
        val url = "https://video.googlevideo.com/videoplayback?x=1"
        val data = JSONObject("""{"videoDetails":{"videoId":"$id"},"playabilityStatus":{"status":"OK"},
            "streamingData":{"formats":[{"mimeType":"video/mp4","height":720,"audioQuality":"AUDIO_QUALITY_MEDIUM","url":"$url"}]}}""")
        assertEquals(url, directTrailer(data, id))
        assertNull(directTrailer(data, "12345678901"))
        assertNull(directTrailer(JSONObject(data.toString().replace("googlevideo.com","example.org")), id))
        data.getJSONObject("playabilityStatus").put("status","UNPLAYABLE")
        assertNull(directTrailer(data, id))
    }
}
