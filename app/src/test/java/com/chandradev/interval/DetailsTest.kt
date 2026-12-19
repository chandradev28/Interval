package com.chandradev.interval

import org.junit.Assert.*
import org.junit.Test
import org.json.JSONObject

class DetailsTest {
    private val empty = Progress(false, null, emptySet())
    private val knight = catalog.single { it.id == "tv-224372" }.facts
    private val date = "Dec 14, 2026"

    @Test fun allPostersHaveDetailsAndSeriesHaveEpisodes() {
        assertEquals(catalog.size, catalog.distinctBy { it.id }.size)
        for (title in catalog) {
            assertTrue(title.facts.date.isNotBlank())
            assertEquals(title.series, title.facts.episodes.isNotEmpty())
            assertTrue(title.posterUrl.startsWith("https://"))
        }
        assertEquals("movie-969681", selectTitles(Shelf.Movies, "spiderman", null).single().id)
        assertEquals("tv-224372", selectTitles(Shelf.Shows, "seven kingdoms", null).single().id)
    }

    @Test fun finalEpisodeCompletesTheShowAndUndoKeepsEarlierProgress() {
        assertEquals(6, knight.episodes.size)
        val firstFive = (1..5).fold(empty) { state, episode ->
            state.toggleEpisode(knight, "S1E$episode", date)
        }
        assertFalse(firstFive.watched)
        assertNull(firstFive.date)
        val complete = firstFive.toggleEpisode(knight, "S1E6", date)
        assertTrue(complete.watched)
        assertEquals(date, complete.date)
        assertEquals(firstFive, complete.toggleEpisode(knight, "S1E6", date))
    }

    @Test fun wholeSeriesActionCoversAllSeasonsAndCanBeUndone() {
        val show = catalog.single { it.name == "Breaking Bad" }.facts
        val complete = empty.markAll(show, true, date)
        assertEquals(62, complete.episodes.size)
        assertTrue("S5E16" in complete.episodes)
        assertEquals(empty, complete.markAll(show, false, date))
    }

    @Test fun markingAMovieDoesNotCreateEpisodes() {
        val movie = catalog.single { it.id == "movie-969681" }.facts
        assertEquals(Progress(true, date, emptySet()), empty.markAll(movie, true, date))
    }

    @Test fun artworkAndVideoNamesFollowTheSelectedMovie() {
        val movie = JSONObject("""{
            "id":80002,"title":"Sequel","budget":1250000,"revenue":0,"original_language":"en",
            "spoken_languages":[{"iso_639_1":"en","english_name":"English"}],
            "belongs_to_collection":{"id":17,"name":"Saga","poster_path":"/saga.jpg"},
            "images":{"posters":[{"iso_639_1":"en","file_path":"/text.jpg"},
                {"iso_639_1":null,"file_path":"/cover.jpg"}]},
            "videos":{"results":[{"key":"abcdefghijk","type":"Trailer","site":"YouTube","name":"Final Trailer"},
                {"key":"bad","type":"Trailer","site":"YouTube","name":"Invalid"}]},
            "reviews":{"results":[{"author":"Jay","content":"A thoughtful sequel.",
                "author_details":{"avatar_path":"/jay.jpg"}},{"author":"Empty","content":" "}]}
        }""")
        val guide = parseGuide(movie, movie.asTitle(false)!!).guide!!
        assertEquals("https://image.tmdb.org/t/p/w780/cover.jpg", guide.portrait)
        assertTrue(guide.collection!!.poster!!.endsWith("/saga.jpg"))
        assertEquals(mapOf("abcdefghijk" to "Final Trailer"), guide.videoNames)
        assertEquals("Jay", guide.reviews.single().author)
        assertTrue(guide.reviews.single().avatar!!.endsWith("/jay.jpg"))
        assertEquals("\$1,250,000", guide.info.toMap()["Budget"])
        assertNull(guide.info.toMap()["Revenue"])
        assertEquals("English", guide.info.toMap()["Original Language"])
    }

    @Test fun showDetailsKeepNetworksSeparateFromStudios() {
        val show = JSONObject("""{
            "id":80003,"name":"Series",
            "networks":[{"id":12,"name":"Network","logo_path":"/network.png"}],
            "production_companies":[{"id":13,"name":"Studio"}],
            "content_ratings":{"results":[{"iso_3166_1":"US","rating":"TV-14"}]}
        }""")
        val guide = parseGuide(show, show.asTitle(true)!!, "US").guide!!
        assertEquals(12, guide.networks.single().id)
        assertEquals(13, guide.studios.single().id)
        assertEquals("TV-14 · US", guide.info.toMap()["Parental Guide"])
        assertTrue(guide.reviews.isEmpty())
        assertTrue(guide.videoNames.isEmpty())
        assertNull(guide.collection)
    }

    @Test fun seasonPostersAndPeopleKeepTheirOwnIds() {
        val show = JSONObject("""{
            "id":90001,"name":"Example",
            "created_by":[{"name":"Sam","id":19}],
            "aggregate_credits":{
                "crew":[{"id":21,"name":"Jay","jobs":[{"job":"Director"}]}],
                "cast":[{"id":22,"name":"Kelly","roles":[{"character":"Alex"}]}]
            },
            "seasons":[
                {"season_number":2,"episode_count":3,"poster_path":"/second.jpg"},
                {"season_number":0,"episode_count":1},
                {"season_number":1,"episode_count":5}
            ]
        }""")
        val guide = parseGuide(show, show.asTitle(true)!!).guide!!
        assertEquals(listOf(1, 2), guide.seasons.map { it.number })
        assertNull(guide.seasons.first().poster)
        assertTrue(guide.seasons.last().poster!!.endsWith("/second.jpg"))
        assertEquals(listOf("Creator","Director"), guide.crew.map { it.role })
        assertEquals(22, guide.cast.single().id)
        assertEquals("Alex", guide.cast.single().role)
    }

    @Test fun filmographyCombinesRolesAndKeepsMovieAndTvIdsDistinct() {
        val info = biography(JSONObject("""{"combined_credits":{
            "cast":[{"id":80001,"media_type":"movie","title":"Movie","character":"Hero","release_date":"2001-01-01"},
                    {"id":80001,"media_type":"tv","name":"Show","first_air_date":"2005-02-02"}],
            "crew":[{"id":80001,"media_type":"movie","title":"Movie","job":"Director"}]
        }}"""), Actor("Sam", null, null, 19))
        assertEquals(listOf("Show","Movie"), info.credits.map { it.title.name })
        assertEquals("Hero · Director", info.credits.last().roles)
        assertEquals("Hero", info.credits.last().acting)
        assertEquals("Director", info.credits.last().crew)
    }

    @Test fun filmographySeparatesPremieresAndUndatedTitles() {
        val day = java.time.LocalDate.of(2026, 12, 15)
        fun credit(id: Int, date: String) = Credit(JSONObject("""{"id":$id,"title":"Movie $id","release_date":"$date"}""")
            .asTitle(false)!!, "Detective")
        val works = listOf(credit(60001,"2026-12-16"), credit(60002,"2026-12-15"), credit(60003,""))
        val groups = creditSections(works, "detect", 0, 0, day)
        assertEquals(listOf("Upcoming", "Released", "Date TBA"), groups.map { it.first })
        assertEquals(60002, groups[1].second.single().title.tmdbId)
        assertTrue(creditSections(works, "", 2, 0, day).isEmpty())
    }

    @Test fun productionLinksUseCompanyIdsAndUnambiguousFallbackNames() {
        val movie = JSONObject("""{"id":51,"title":"Film","production_companies":[
            {"id":12,"name":"Sun"},{"id":15,"name":"Moon","logo_path":"/moon.png"}]}""")
        val studios = parseGuide(movie, movie.asTitle(false)!!).guide!!.studios
        assertEquals(listOf(12,15), studios.map { it.id })
        val data = JSONObject("""{"results":[{"name":"Sun","id":12},{"name":"Sun Films","id":15}]}""")
        assertEquals(12, studioMatch(data, "sun"))
        assertNull(studioMatch(data, "Films"))
        data.getJSONArray("results").put(JSONObject("""{"name":"Sun","id":16}"""))
        assertNull(studioMatch(data, "Sun"))
        for (tv in listOf(false, true)) {
            val path = Discover(tv = tv, company = 12).path()
            assertTrue(path.startsWith(if (tv) "discover/tv?" else "discover/movie?"))
            assertTrue(path.contains("&with_companies=12"))
            assertFalse(path.contains("date.lte="))
        }
    }

    @Test fun collectionIsInReleaseOrderAndTrailerPrecedesTeaser() {
        val movie = JSONObject("""{
            "id":80001,"title":"Movie","belongs_to_collection":{"id":17,"name":"Collection"},
            "videos":{"results":[
                {"site":"YouTube","type":"Teaser","key":"abcdefghijk","official":true},
                {"site":"YouTube","type":"Trailer","key":"12345678901"}
            ]}
        }""")
        val guide = parseGuide(movie, movie.asTitle(false)!!).guide!!
        assertEquals(17, guide.collection!!.id)
        assertEquals(listOf("12345678901", "abcdefghijk"), guide.trailers)
        val works = collectionParts(JSONObject("""{"parts":[
            {"id":80002,"title":"Sequel"},
            {"id":80002,"title":"Sequel duplicate"},
            {"title":"Missing ID"},
            {"id":80001,"title":"Movie","release_date":"2001-01-01"}
        ]}"""))
        assertEquals(listOf("Movie","Sequel"), works.map { it.name })
        assertEquals(listOf(80001,80002), works.map { it.tmdbId })
    }
}
