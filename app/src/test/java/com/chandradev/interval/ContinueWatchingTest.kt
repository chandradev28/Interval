package com.chandradev.interval

import android.content.SharedPreferences
import java.lang.reflect.Proxy
import org.junit.Assert.*
import org.junit.Test

class ContinueWatchingTest {
    @Test fun completionRequiresEndCreditsOrNinetyPercent() {
        assertFalse(finishedPlayback(899, 1000, false, null))
        assertTrue(finishedPlayback(900, 1000, false, null))
        assertTrue(finishedPlayback(820, 1000, false, 810))
        assertFalse(finishedPlayback(800, 1000, false, 0))
        assertFalse(finishedPlayback(1000, -1, false, null))
        assertTrue(finishedPlayback(0, -1, true, null))
    }

    @Test fun nextSkipsWatchedEpisodesAndEmptySeasons() {
        val counts = listOf(4, 0, 2)
        assertEquals(EpisodeId(3, 2), followingEpisode(counts, EpisodeId(1, 4), setOf("S3E1")))
        assertNull(followingEpisode(counts, EpisodeId(3, 2), emptySet()))
        assertNull(followingEpisode(counts, EpisodeId(0, 1), emptySet()))
    }

    @Test fun refreshedSignedLinksKeepSourceIdentity() {
        val stream = StreamChoice("Provider", "url1", false, emptyMap(), description = "HD")
        assertEquals(stream.identity(), stream.copy(url = "url2").identity())
        assertNotEquals(stream.identity(), stream.copy(description = "SD").identity())
    }

    @Test fun resumeAndRemovalSurviveRestartWithoutLosingWatchedHistory() {
        val values = mutableMapOf<String, Any>("cw-key-tv" to "S1E2", "cw-time-tv" to 99L,
            "position-tv:S1E2" to 120L, "duration-tv:S1E2" to 1000L, "cw-source-tv" to "demo")
        val editor = proxy<SharedPreferences.Editor> { self, name, args ->
            when (name) {
                "apply" -> null
                "remove" -> { values.remove(args[0]); self }
                else -> { values[args[0] as String] = args[1]; self }
            }
        }
        val prefs = proxy<SharedPreferences> { _, name, args ->
            when (name) {
                "getAll" -> values
                "edit" -> editor
                else -> values[args[0]] ?: args[1]
            }
        }
        val title = Title("tv", "Show", 2025, true, "", "", "",
            metadata = TitleFacts(null, "", null, null, "", seasons = listOf(2, 3)))
        val history = Progress(false, null, setOf("S1E1"))
        val store = ContinueStore(prefs)
        val item = store.item(title, history, 1L)!!
        assertEquals(120L, item.position)
        store.request(item, true)
        assertEquals("demo", store.consume(title.id)?.source)
        assertNull(store.consume(title.id))
        store.hide(item, false)
        assertNull(ContinueStore(prefs).item(title, history, 1L))
        assertEquals(120L, values["position-tv:S1E2"])
        val updated = history.copy(episodes = setOf("S1E1", "S1E2"))
        store.recorded(title.id, updated, history.episodes, editor)
        val next = ContinueStore(prefs).item(title, updated, 1L)!!
        assertTrue(next.upNext)
        assertEquals("S2E1", next.key)
        store.hide(next, true)
        assertFalse(values.containsKey("cw-source-tv"))
        assertNull(ContinueStore(prefs).item(title, updated, 1L))
    }

    private inline fun <reified T> proxy(crossinline call: (Any, String, List<Any>) -> Any?): T =
        Proxy.newProxyInstance(javaClass.classLoader, arrayOf(T::class.java)) { self, method, args ->
            call(self, method.name, args?.toList().orEmpty())
        } as T
}
