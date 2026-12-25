package com.chandradev.interval

import org.junit.Assert.*
import org.junit.Test

class LibraryShelfTest {
    @Test fun browsingDoesNotAddUntrackedTitles() {
        assertNull(libraryShelf(null, watched = false, started = false, member = false))
    }

    @Test fun progressTakesPriorityOverBookmarks() {
        assertEquals(LibraryShelf.Later, libraryShelf(null, false, false, true))
        assertEquals(LibraryShelf.Queue, libraryShelf(null, false, true, true))
        assertNull(libraryShelf(null, false, true, false))
        assertEquals(LibraryShelf.Watched, libraryShelf(null, true, true, true))
    }

    @Test fun playbackAndStaleShelvesCannotRestoreRemovedItems() {
        for (shelf in LibraryShelf.entries + listOf(null)) {
            for (started in listOf(true, false)) for (watched in listOf(true, false))
                assertNull(libraryShelf(shelf, watched, started, member = false))
        }
    }

    @Test fun legacyProgressOnlyInfersMarksWithoutPlayerEvidence() {
        assertEquals(setOf("whole"), legacyWatchKeys(true, emptySet()) { false })
        assertTrue(legacyWatchKeys(true, emptySet()) { it == "movie" }.isEmpty())
        assertEquals(setOf("S1E2"), legacyWatchKeys(false, setOf("S1E1","S1E2")) { it == "S1E1" })
    }

    @Test fun automaticCompletionNeverOptsInAndManualMarksCanBeUndone() {
        val movie = Progress(true, "Today", emptySet())
        assertTrue(manualWatchKeys(emptySet(), emptySet(), movie, manual = false).isEmpty())
        assertEquals(setOf("whole"), manualWatchKeys(emptySet(), emptySet(), movie, manual = true))
        val automatic = Progress(false, null, setOf("S1E1"))
        val manual = automatic.copy(episodes = automatic.episodes + "S1E2")
        val marks = manualWatchKeys(emptySet(), automatic.episodes, manual, true)
        assertEquals(setOf("S1E2"), marks)
        assertTrue(manualWatchKeys(marks, manual.episodes, automatic, true).isEmpty())
        val end = Progress(true, "Today", manual.episodes + "S1E3")
        assertEquals(marks, manualWatchKeys(marks, manual.episodes, end, false))
        assertTrue(manualWatchKeys(emptySet(), manual.episodes, end, false).isEmpty())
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
