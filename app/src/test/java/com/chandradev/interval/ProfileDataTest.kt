package com.chandradev.interval

import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class ProfileDataTest {
    @Test fun onlySavedWatchedAndLikedMoviesAreEligible() {
        assertTrue(eligibleMovie(false, true, true, true, false, false))
        assertTrue(eligibleMovie(false, true, true, false, true, false))
        assertFalse(eligibleMovie(true, true, true, true, true, false))
        assertFalse(eligibleMovie(false, false, true, true, true, false))
        assertFalse(eligibleMovie(false, true, false, true, true, false))
        assertFalse(eligibleMovie(false, true, true, false, false, false))
        assertFalse(eligibleMovie(false, true, true, false, true, true))
    }

    @Test fun replacingAndClearingSpotsNeverShiftsOrDuplicatesOtherMovies() {
        val first = updateSpots(List(9) { null }, 0, "movie-1")
        assertEquals(first, updateSpots(first, 8, "movie-1"))
        val last = updateSpots(first, 8, "movie-2")
        val replacement = updateSpots(last, 0, "movie-3")
        assertEquals("movie-3", replacement.first())
        val cleared = updateSpots(replacement, 0, null)
        assertNull(cleared.first())
        assertEquals("movie-2", cleared.last())
        assertEquals(9, cleared.size)
    }

    @Test fun foregroundTimeSplitsAcrossLocalNewYear() {
        val start = Instant.parse("2026-12-31T18:29:30Z")
        val zone = ZoneId.of("Asia/Kolkata")
        assertEquals(mapOf(2026 to 30000L, 2027 to 60000L), usageByYear(start, 90000, zone))
        assertTrue(usageByYear(start, 0, zone).isEmpty())
        assertEquals("2 hours, 4 minutes", durationText(7440000))
    }

    @Test fun streakCanContinueFromYesterdayButCannotSkipADay() {
        val today = LocalDate.of(2027, 1, 1)
        val days = setOf(today.minusDays(1), today.minusDays(2), today.minusDays(4))
        assertEquals(2, currentStreak(days, today))
        assertEquals(3, currentStreak(days + today, today))
        assertEquals(0, currentStreak(days, today.plusDays(1)))
    }
}
