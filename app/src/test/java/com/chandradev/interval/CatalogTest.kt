package com.chandradev.interval

import org.junit.Assert.*
import org.junit.Test

class CatalogTest {
    @Test fun searchCombinesTextAndCategory() {
        fun results(tab: SearchTab, text: String = "") =
            searchTitles(tab, text, setOf("movie-969681"), setOf("tv-1396"), setOf("tv-1399"))
        assertEquals("Breaking Bad", results(SearchTab.Favorites, "break").single().name)
        assertEquals("movie-969681", results(SearchTab.Watchlist, "spiderman").single().id)
        assertEquals("tv-1399", results(SearchTab.Watched).single().id)
        assertTrue(results(SearchTab.Movies, "Breaking Bad").isEmpty())
        assertTrue(results(SearchTab.Shows).all { it.series })
        assertEquals(listOf("mv-207332"), results(SearchTab.Upcoming, "dune").map { it.id })
    }

    @Test fun cityPicksOrderMatchingTitlesWithoutAddingOthers() {
        val movies = movieListings(false, emptySet(), false)
        assertEquals("mv-176735", cityPicks(movies, "New Delhi").first().id)
        assertEquals("mv-224797", cityPicks(movies, "Mumbai").first().id)
        assertEquals("movie-969681", cityPicks(movies, "Bengaluru").first().id)
        assertEquals(movies.toSet(), cityPicks(movies, "Bengaluru").toSet())
        assertFalse(movies.any { it.series })
    }

    @Test fun listingsRespectLanguagesAndReleaseWindow() {
        val all = movieListings(false, emptySet(), false)
        val upcoming = movieListings(true, setOf("Hindi"), false)
        assertEquals(listOf("Avengers: Doomsday", "Dune: Part Three"), upcoming.map { it.name })
        val recent = movieListings(false, setOf("Hindi", "English"), true)
        assertTrue(recent.any { it.name == "Eetha" })
        assertTrue(recent.any { it.name == "The Weight" })
        assertFalse(recent.any { it in upcoming || it.listing?.reRelease == true })
        assertEquals(all.size, all.distinctBy { it.id }.size)
    }

    @Test fun watchlistAndSearchIncludeCinemaAndOriginalCatalog() {
        val saved = setOf("mv-201788", "tv-1396")
        assertEquals(saved, selectTitles(Shelf.All, "", saved).map { it.id }.toSet())
        assertEquals("Gunmaaster G9", selectTitles(Shelf.Movies, "g9", saved).single().name)
    }

    @Test fun searchRespectsShelfAndLibrary() {
        val saved = setOf("tv-1396")
        assertEquals("Breaking Bad", selectTitles(Shelf.Shows, " BREAK ", saved).single().name)
        assertTrue(selectTitles(Shelf.Movies, "", saved).isEmpty())
        assertTrue(selectTitles(Shelf.All, "dune", emptySet()).isEmpty())
    }

    @Test fun togglePreservesOtherTitles() {
        val initial = setOf("tv-1396")
        val added = initial.toggle("movie-155")
        assertEquals(2, added.size)
        assertEquals(initial, added.toggle("movie-155"))
    }
}
