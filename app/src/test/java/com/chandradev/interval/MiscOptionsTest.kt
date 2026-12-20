package com.chandradev.interval

import org.junit.Assert.*
import org.junit.Test

class MiscOptionsTest {
    @Test fun shelfLabelsFallBackToTheReleaseYear() {
        val options = MiscOptions()
        assertEquals("Jan 2, 2026", options.shelfLabel(2023, "Jan 2, 2026"))
        assertEquals("2023", options.copy(completionDates = false).shelfLabel(2023, "Jan 2, 2026"))
        assertEquals("2023", options.shelfLabel(2023, null))
        assertNull(options.shelfLabel(0, " "))
    }

    @Test fun spoilerProtectionOnlyHidesUnwatchedStills() {
        val options = MiscOptions(hideUnwatchedStills = true)
        assertNull(options.episodeStill(false, "frame"))
        assertEquals("frame", options.episodeStill(true, "frame"))
        assertEquals("frame", MiscOptions().episodeStill(false, "frame"))
        assertNull(options.episodeStill(true, null))
    }

    @Test fun suggestionsMatchInsideTitlesAndPreserveHistoryOrder() {
        val recent = listOf("Dune", "The Night Of", "The Dark Knight")
        assertEquals(recent, matchingSearches(recent, ""))
        assertEquals(recent.drop(1), matchingSearches(recent, " NIGHT "))
        assertTrue(matchingSearches(emptyList(), "dune").isEmpty())
    }
}
