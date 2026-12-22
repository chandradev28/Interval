package com.chandradev.interval

import org.junit.Assert.*
import org.junit.Test

class TrailerActivityTest {
    private val id = "a_b-1234567"
    private val origin = "https://com.chandradev.interval.preview"

    @Test fun onlyOpaqueNearBlackSamplesFlagMissingPicture() {
        assertTrue(blackTrailerFrame(intArrayOf(0xff000000.toInt(), 0xff030405.toInt())))
        assertFalse(blackTrailerFrame(intArrayOf(0xff000000.toInt(), 0xff101010.toInt())))
        assertFalse(blackTrailerFrame(intArrayOf(0)))
        assertFalse(blackTrailerFrame(intArrayOf()))
    }

    @Test fun selectedTrailerHasVisibleControlsAndMatchingFallback() {
        val page = selectedTrailerPage(id, origin)
        assertTrue(page.contains("https://www.youtube.com/embed/$id?"))
        assertTrue(page.contains("origin=$origin"))
        assertTrue(page.contains("autoplay=1"))
        assertTrue(page.contains("controls=1"))
        assertTrue(page.contains("onAutoplayBlocked"))
        assertTrue(page.contains("onError"))
        assertFalse(page.contains("opacity:"))
        assertFalse(page.contains("pointer-events:none"))
        assertFalse(page.contains("mute()"))
        assertEquals("https://www.youtube.com/watch?v=$id", watchTrailerUrl(id))
    }

    @Test fun trailerLinksRejectMalformedIdsAndOrigins() {
        for (bad in listOf("", "abcdefghijk?", "abc'defghij", "abc/defghij")) {
            assertThrows(IllegalArgumentException::class.java) { selectedTrailerPage(bad, origin) }
            assertThrows(IllegalArgumentException::class.java) { watchTrailerUrl(bad) }
        }
        assertThrows(IllegalArgumentException::class.java) { selectedTrailerPage(id, "$origin/invalid") }
    }
}
