package com.chandradev.interval

import androidx.compose.ui.graphics.Color
import org.junit.Assert.*
import org.junit.Test

class SettingsTest {
    @Test fun combinedAndSeparateAccentsFollowTheActiveMode() {
        val shared = ColorChoices().changeTheme(true, Color.Cyan)
        assertEquals(shared.theme(true), shared.theme(false))
        val split = shared.split(true, true).changeTheme(false, Color.Magenta)
        assertEquals(Color.Magenta, split.theme(false))
        assertEquals(Color.Cyan, split.theme(true))
        assertEquals(Color.Magenta, split.split(false, false).theme(true))
        assertEquals(Color.Cyan, split.split(false, true).theme(false))
        assertEquals(shared.movie, split.movie)
        assertEquals(shared.show, split.show)
    }

    @Test fun settingsAndDiscoverUseSameFavoritesIncludingWorldwideMatches() {
        val pins = setOf("Network/2552", "Studio/49", "Network/999999")
        val settings = favoriteNetworkGroups(pins, "India", "Selected") { if (it == 999999) "Local TV" else null }
        val directory = favoriteNetworkGroups(pins, "India", "Favorites") { if (it == 999999) "Local TV" else null }
        assertEquals(settings["Selected"], directory["Favorites"])
        assertEquals(listOf("Apple TV", "Local TV"), directory.getValue("Favorites").map { it.label })
        assertEquals(listOf("Favorites", "Global Streamers", "India"), directory.keys.take(3))
        assertFalse(directory.getValue("Global Streamers").any { it.id == 2552 })
        val ids = directory.values.flatten().map { it.id }
        assertEquals(ids.size, ids.distinct().size)
    }

    @Test fun clearAllPreservesStudiosAndRestoresDefaultGroups() {
        val cleared = withoutNetworks(setOf("Network/213", "Studio/213"))
        assertEquals(setOf("Studio/213"), cleared)
        val groups = favoriteNetworkGroups(cleared, "United Kingdom", "Selected")
        assertFalse("Selected" in groups)
        assertEquals(listOf("Apple TV", "Disney+", "HBO Max", "Netflix", "Prime Video"),
            groups.getValue("Global Streamers").map { it.label })
    }
}
