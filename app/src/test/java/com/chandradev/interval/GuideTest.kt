package com.chandradev.interval

import java.time.LocalDate
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class GuideTest {
    @Test fun homeFeedsKeepTheirMediaTypesAndReleaseWindows() {
        val day = LocalDate.of(2026, 12, 31)
        val paths = HomeShelf.entries.associateWith {
            Discover(tv = it.shows, shelf = it, market = "IN").path(day)
        }
        assertEquals(6, paths.values.distinct().size)
        assertEquals(3, HomeShelf.entries.count { it.shows })
        assertTrue(paths.getValue(HomeShelf.Films).startsWith("trending/movie/day?"))
        assertTrue(paths.getValue(HomeShelf.Series).startsWith("trending/tv/day?"))
        assertEquals("movie/now_playing?region=IN", paths.getValue(HomeShelf.Cinema))
        assertTrue(paths.getValue(HomeShelf.Air).startsWith("tv/on_the_air?"))
        assertEquals("movie/upcoming?region=IN", paths.getValue(HomeShelf.Soon))
        assertTrue(paths.getValue(HomeShelf.Premieres).contains("first_air_date.gte=2027-01-01"))
    }

    @Test fun browseRoutesApplyTheSelectedFilter() {
        val network = directoryRequest(Directory.Network, 49, false, "IN").path()
        assertTrue(network.startsWith("discover/tv?") && network.contains("with_networks=49"))
        assertTrue(directoryRequest(Directory.Year, 1999, false, "IN").path().contains("primary_release_year=1999"))
        assertTrue(directoryRequest(Directory.Year, 2001, true, "IN").path().contains("first_air_date_year=2001"))
        assertTrue(directoryRequest(Directory.Genre, 18, true, "IN").path().contains("with_genres=18"))
        assertTrue(directoryRequest(Directory.Studio, 420, false, "IN").path().contains("with_companies=420"))
        val platform = directoryRequest(Directory.Platform, 15, true, "US").path()
        assertTrue(platform.contains("watch_region=US") && platform.contains("with_watch_providers=15"))
    }

    @Test fun understandsBothTypesOfPastedTmdbCredentials() {
        val hex = "a1".repeat(16)
        assertEquals(hex, normalizeTmdb("  api_key=${hex.uppercase()}\u200b "))
        assertEquals("header.body.signature", normalizeTmdb("Authorization: Bearer header.body.signature"))
        assertTrue(runCatching { normalizeTmdb("incomplete") }.exceptionOrNull() is ProviderFailure)
    }

    @Test fun dateAndServiceFiltersSurviveYearBoundary() {
        val request = Discover(tv = true, feed = Feed.Week, services = "8|9", access = "free|ads",
            rating = 7, genre = 18).path(LocalDate.of(2026,12,31))
        assertTrue(request.contains("first_air_date.gte=2026-12-28"))
        assertTrue(request.contains("first_air_date.lte=2027-01-03"))
        assertTrue(request.contains("watch_region=IN"))
        assertTrue(request.contains("with_watch_providers=8%7C9"))
        assertTrue(request.contains("with_watch_monetization_types=free%7Cads"))
        assertTrue(request.contains("vote_average.gte=7"))
        assertTrue(Discover(null, query = "A & B").path().startsWith("search/multi?query=A+%26+B"))
    }

    @Test fun dateFeedsDoNotApplyConflictingYears() {
        val path = Discover(feed = Feed.Upcoming, year = 1990, market = "US", services = "15",
            language = "en", genre = 27).path(LocalDate.of(2026, 12, 14))
        assertFalse(path.contains("1990"))
        assertTrue(path.contains("watch_region=US"))
        assertTrue(path.contains("with_watch_providers=15"))
        assertTrue(path.contains("with_original_language=en"))
        assertTrue(path.contains("with_genres=27"))
        assertTrue(Discover(tv = true, year = 1990).path().contains("first_air_date_year=1990"))
    }

    @Test fun servicesUseLiveIdsAndSkipUnavailableBrands() {
        val providers = listOf("Netflix", "Netflix", "Apple TV+", "Apple TV Store", "Hulu",
            "HBO Max", "Unknown").mapIndexed { i, name -> Service(i+1, name, null) }
        assertEquals(listOf(2, 3), shortlist(providers, "IN").map { it.id })
        assertEquals(listOf(5, 6), shortlist(providers, "US").map { it.id })
        assertTrue(shortlist(emptyList(), "IN").isEmpty())
    }

    @Test fun twentyStreamingBrandsAcrossMarkets() {
        val services = listOf("Netflix", "Amazon Prime Video", "Apple TV+", "JioHotstar", "Sony LIV",
            "ZEE5", "MUBI", "Sun NXT", "aha", "Amazon MX Player", "Lionsgate Play", "Crunchyroll",
            "discovery+", "Hulu", "HBO Max", "Disney+", "Paramount+", "Peacock Premium",
            "Criterion Channel", "Shudder", "Unlisted").mapIndexed { i, name -> Service(i+1, name, null) }
        val selected = shortlist(services, "IN") + shortlist(services, "US")
        assertEquals((1..20).toList(), selected.map { it.id })
    }

    @Test fun showDetailsRoundTripAndIgnoreSpecials() {
        val json = JSONObject("""{
            "id":878787, "name":"Nightfall", "first_air_date":"2026-01-01", "vote_average":8.0,
            "external_ids":{"imdb_id":"tt1234567","tvdb_id":321},
            "credits":{"cast":[{"name":"Mira","character":"Jo","profile_path":"/m.jpg"}]},
            "seasons":[{"season_number":0,"episode_count":4},{"season_number":1,"episode_count":6}],
            "watch/providers":{"results":{
                "US":{"free":[{"provider_id":1,"provider_name":"One"}]},
                "IN":{"link":"https://www.themoviedb.org/tv/878787/watch?locale=IN",
                    "rent":[{"provider_id":9,"provider_name":"Two"}],
                    "flatrate":[{"provider_id":9,"provider_name":"Two"}]}}},
            "videos":{"results":[
                {"site":"YouTube","type":"Trailer","official":true,"key":"bad-key"},
                {"site":"YouTube","type":"Trailer","key":"abcdefghijkl"},
                {"site":"YouTube","type":"Trailer","key":"abcde123456"}]}
        }""")
        val result = parseGuide(json, json.asTitle(true)!!)
        val guide = result.guide!!
        assertEquals("One", parseGuide(json, json.asTitle(true)!!, "US").guide!!.offers.single().service.name)
        assertEquals("Jo",guide.cast.single().role)
        assertEquals(listOf("Subscription","Rent"),guide.offers.map { it.kind })
        assertEquals("abcde123456",guide.trailer)
        val restored = restoreTitle(result.title!!.snapshot())
        assertEquals("tv-878787",restored.id)
        assertEquals("tt1234567",restored.facts.imdb)
        assertEquals(321, restored.facts.tvdbId)
        assertEquals(6,restored.facts.episodes.size)
        assertEquals("4.0",restored.facts.score)
    }

    @Test fun missingVideoAndOffersAreNotInvented() {
        val result = parseGuide(JSONObject("""{"id":123456,"title":"Test","runtime":97}"""),
            JSONObject("""{"id":123456,"title":"Test"}""").asTitle(false)!!)
        assertNull(result.guide!!.trailer)
        assertTrue(result.guide!!.offers.isEmpty())
        assertEquals("1h 37m", result.title!!.facts.runtime)
    }
}
