package com.chandradev.interval

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class GlobalSearchTest {
    @Test fun sameIdMovieAndShowRemainDistinctAndKeepOriginalScores() {
        val film = JSONObject("""{"id":8,"media_type":"movie","title":"Signal","vote_average":6.656,
            "vote_count":610,"release_date":"2026-12-15"}""").searchWork()!!
        val show = JSONObject("""{"id":8,"name":"Signal","first_air_date":"2016-01-22"}""").searchWork("tv")!!
        assertNotEquals(film.title.id, show.title.id)
        assertEquals("6.66", film.score)
        assertEquals(610, film.votes)
        assertEquals("15 Dec 2026", film.title.releaseDay()?.shortDay())
        assertTrue(show.title.series)
        assertNull(show.score)
        assertEquals("22 Jan 2016", show.title.releaseDay()?.shortDay())
    }

    @Test fun peopleAndCollectionsHaveUsableDetailIds() {
        val person = JSONObject("""{"id":7,"name":"Alex","media_type":"person","known_for_department":"Directing",
            "known_for":[{"id":8,"media_type":"movie","title":"Signal"},{}]}""")
        assertNull(person.searchWork())
        val director = person.searchPerson()!!
        assertEquals("Director", director.actor.role)
        assertEquals("Signal", director.known.single().title.name)
        assertEquals(7, director.actor.id)
        val group = JSONObject("""{"name":"Signal Collection","id":17,"poster_path":"/cover.jpg"}""")
        assertEquals(17, group.searchCollection()?.collection?.id)
        assertNull(JSONObject("""{"name":"Missing ID"}""").searchCollection())
        assertNull(JSONObject().searchPerson())
    }

    @Test fun recentSearchesMoveToFrontAndCanBeDeleted() {
        val prior = listOf("Signal", "Dune", "Alien", "Doom", "Arrival")
        val moved = updatedSearches(prior, " dune ", false)
        assertEquals(listOf("dune", "Signal", "Alien", "Doom", "Arrival"), moved)
        assertEquals(prior, updatedSearches(prior, " ", false))
        assertFalse("Arrival" in updatedSearches(moved, "Alex", false))
        assertFalse("dune" in updatedSearches(moved, "DUNE", true))
    }

    @Test fun discoveryHandlesPartialAndDuplicateShelves() {
        fun title(id: String) = Title(id, id, 2026, id.startsWith("tv"), "Drama", "poster", "")
        val movie = title("movie-1")
        val show = title("tv-1")
        assertTrue(spotlightTitles(emptyList(), emptyList()).isEmpty())
        assertEquals(listOf(show), spotlightTitles(emptyList(), listOf(show)))
        assertEquals(listOf(movie, show), spotlightTitles(listOf(movie, movie, movie.copy(poster = "")), listOf(show)))
    }
}
