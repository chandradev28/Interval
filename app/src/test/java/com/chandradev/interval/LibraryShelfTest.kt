package com.chandradev.interval

import org.junit.Assert.*
import org.junit.Test

class LibraryShelfTest {
    @Test fun browsingDoesNotAddUntrackedTitles() {
        assertNull(libraryShelf(null, watched = false, started = false, saved = false))
    }

    @Test fun progressTakesPriorityOverBookmarks() {
        assertEquals(LibraryShelf.Later, libraryShelf(null, false, false, true))
        assertEquals(LibraryShelf.Queue, libraryShelf(null, false, true, true))
        assertEquals(LibraryShelf.Queue, libraryShelf(null, false, true, false))
        assertEquals(LibraryShelf.Watched, libraryShelf(null, true, true, true))
    }

    @Test fun manualChoicesOverrideInferredStatus() {
        for (status in listOf(LibraryShelf.Later, LibraryShelf.Queue, LibraryShelf.Paused, LibraryShelf.GaveUp)) {
            assertEquals(status, libraryShelf(status, false, true, true))
        }
        assertTrue(LibraryShelf.Paused.inactive)
        assertTrue(LibraryShelf.GaveUp.inactive)
        assertFalse(LibraryShelf.Queue.inactive)
    }
}
