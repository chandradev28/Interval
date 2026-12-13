package com.chandradev.interval

import org.junit.Assert.*
import org.junit.Test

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
}
