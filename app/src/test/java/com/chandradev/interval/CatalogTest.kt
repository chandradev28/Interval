package com.chandradev.interval

import org.junit.Assert.*
import org.junit.Test

class CatalogTest {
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
