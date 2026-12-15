package com.chandradev.interval

import java.time.LocalDate
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class DiscoveryFeaturesTest {
    @Test fun savedLargeSettingKeepsTwoPostersAndOnlySlightlyEnlargesMedium() {
        val large = PosterSize.fromCode(1)
        assertEquals(PosterSize.Large, large)
        assertEquals(2, large.columns)
        for (screen in listOf(320, 360, 412, 600, 840)) {
            for (gap in listOf(6, 14, 22)) {
                val small = PosterSize.Small.widthDp(screen, gap)
                val medium = PosterSize.Medium.widthDp(screen, gap)
                val big = large.widthDp(screen, gap)
                assertTrue(small < medium && medium < big)
                assertTrue(big <= medium * 1.10f && big <= 160f)
                assertTrue(big * 2 + gap <= screen - 32)
                assertTrue(small * 3 + gap * 2 <= screen - 32 + .01f)
            }
        }
    }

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

    @Test fun similarityRankingRewardsLikesAndPenalizesDislikesRegardlessOfRequestOrder() {
        val liked = movie(101001, 35)
        val disliked = movie(101002, 35)
        val similar = movie(101003, 35)
        val avoid = movie(101004, 35)
        val signals = listOf(Taste(liked, 7), Taste(disliked, -8))
        val responses = linkedMapOf(disliked.id to listOf(avoid), liked.id to listOf(similar))
        val boosts = recommendationBoosts(signals, responses)
        assertEquals(boosts, recommendationBoosts(signals, responses.toList().reversed().toMap()))
        assertTrue(boosts.getValue(similar.id) > 0)
        assertTrue(boosts.getValue(avoid.id) < 0)
        assertEquals(listOf(similar, avoid), rankedPicks(listOf(avoid, similar), signals, emptySet(), boosts))
    }

    @Test fun recommendationsReactToFeedbackAndExcludeAlreadySeenTitles() {
        val funny = movie(100001, 35)
        val scary = movie(100002, 27)
        val watched = movie(100003, 35)
        val feed = listOf(scary, watched, funny, scary)
        val taste = listOf(Taste(movie(100004, 35), 7), Taste(movie(100005, 27), -8))
        assertEquals(listOf(funny, scary), rankedPicks(feed, taste, setOf(watched.id)))
        assertEquals(scary, rankedPicks(feed, taste.map { it.copy(weight = -it.weight) }, emptySet()).first())
    }

    @Test fun localAirtimesCanCrossMidnightAndDateOnlyEntriesDoNotInventTimes() {
        val show = JSONObject("""{"id":123456,"name":"Example"}""").asTitle(true)!!
        val season = JSONObject("""{"episodes":[
            {"episode_number":1,"air_date":"2026-12-31"},
            {"episode_number":2,"air_date":"2027-01-02"},
            {"episode_number":3,"air_date":"2027-01-03"}
        ]}""")
        val schedule = JSONObject("""{"tmdb":123456,"season":7,"episodes":[
            {"episode":1,"air_date":"2026-12-31T21:00:00.000Z"},
            {"episode":2,"air_date":"2027-01-02"}
        ]}""")
        val rows = seasonReleases(show, 7, season, schedule, java.time.ZoneId.of("Asia/Kolkata"))
        assertEquals(LocalDate.of(2027, 1, 1), rows.first().day)
        assertEquals(java.time.LocalTime.of(2, 30), rows.first().airtime?.toLocalTime())
        assertEquals(LocalDate.of(2027, 1, 2), rows[1].day)
        assertNull(rows[1].airtime)
        assertNull(rows[2].airtime)
        schedule.put("season", 5)
        assertEquals(LocalDate.of(2026, 12, 31), seasonReleases(show, 7, season, schedule).first().day)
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
        assertEquals(TrailerStreams(url), trailerStreams(data, id))
        assertNull(trailerStreams(data, "12345678901"))
        assertNull(trailerStreams(JSONObject(data.toString().replace("googlevideo.com","example.org")), id))
        val tracks = org.json.JSONArray()
            .put(JSONObject().put("mimeType", "video/mp4").put("height", 720).put("url",url))
        val streams = data.getJSONObject("streamingData")
        streams.remove("formats")
        streams.put("adaptiveFormats", tracks)
        assertNull(trailerStreams(data, id))
        tracks.put(JSONObject().put("mimeType", "audio/mp4").put("url",url + "&audio=1"))
        assertEquals(TrailerStreams(url, url + "&audio=1"), trailerStreams(data, id))
        data.getJSONObject("playabilityStatus").put("status","UNPLAYABLE")
        assertNull(trailerStreams(data, id))
    }
}
