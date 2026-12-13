package com.chandradev.interval

import org.junit.Assert.*
import org.junit.Test

class CatalogTest {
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
