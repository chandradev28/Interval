package com.chandradev.interval

import android.content.SharedPreferences
import java.lang.reflect.Proxy
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class PlayerOptionsTest {
    @Test fun settingsSurviveReopeningAndHonorTheExistingEngineKey() {
        val values = mutableMapOf<String, Any>()
        val editor = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(SharedPreferences.Editor::class.java)) {
            self, method, args ->
            if (method.name == "apply") null else {
                values[args[0] as String] = args[1]
                self
            }
        }
        val prefs = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(SharedPreferences::class.java)) {
            _, method, args -> if (method.name == "edit") editor else values[args[0]] ?: args[1]
        } as SharedPreferences
        assertEquals(PlayerOptions(false, Engine.MEDIA3, true), playerOptions(prefs))
        values["engine"] = "MPV"
        assertEquals(Engine.MPV, playerOptions(prefs).engine)
        val updated = PlayerOptions(true, Engine.AUTO, false)
        updated.save(prefs)
        assertEquals(updated, playerOptions(prefs))
    }

    @Test fun automaticUsesAnimeMetadataAndGivesHdrPriority() {
        val options = PlayerOptions(engine = Engine.AUTO)
        assertEquals(Engine.MEDIA3, options.initialEngine(false, "1080p", false))
        assertEquals(Engine.MPV, options.initialEngine(true, "1080p", false))
        for (tag in listOf("HDR", "HDR10+", "DV", "Dolby Vision", "DoVi")) {
            assertEquals(Engine.MEDIA3, options.initialEngine(true, "show.$tag.mkv", false))
        }
        assertEquals(Engine.MPV, options.initialEngine(true, "DVD", false))
    }

    @Test fun manualChoiceAndOneFallbackWorkInBothDirections() {
        for (engine in listOf(Engine.MEDIA3, Engine.MPV)) {
            val options = PlayerOptions(engine = engine)
            assertEquals(engine, options.initialEngine(true, "HDR", false))
            val other = if (engine == Engine.MPV) Engine.MEDIA3 else Engine.MPV
            assertEquals(other, options.fallback(engine, false, false))
            assertNull(options.fallback(other, true, false))
            assertNull(options.copy(autoSwitch = false).fallback(engine, false, false))
            assertEquals(Engine.MEDIA3, options.initialEngine(true, "", true))
            assertNull(options.fallback(Engine.MEDIA3, false, true))
        }
    }

    @Test fun animeIsPreservedOfflineAndDoesNotIncludeAllAnimation() {
        val json = JSONObject("""{"id":987654,"name":"Series","genre_ids":[16],"original_language":"ja"}""")
        val title = requireNotNull(json.asTitle(true))
        assertTrue(title.facts.anime)
        assertTrue(restoreTitle(title.snapshot()).facts.anime)
        assertFalse(json.put("original_language", "en").isAnimeMetadata())
        assertTrue(JSONObject("""{"genres":[{"id":16}],"origin_country":["JP"]}""").isAnimeMetadata())
        assertFalse(JSONObject("""{"genres":[{"id":18}],"origin_country":["JP"]}""").isAnimeMetadata())
    }

    @Test fun externalReturnRequiresEvidenceOfPlayback() {
        assertNull(playerReturn(true, null, 0, 0))
        assertNull(playerReturn(false, "playback_completion", 0, 0))
        assertNull(playerReturn(false, "error", 900, 1000))
        assertNull(playerReturn(true, null, 1100, 1000))
        assertEquals(PlayerReturn(300, 1000, false), playerReturn(false, "user", 300, 1000))
        assertTrue(playerReturn(true, "playback_completion", 0, 0)!!.completed)
        assertTrue(playerReturn(true, null, 900, 1000)!!.completed)
    }

    @Test fun externalPlayerHandlesSignedLinksAndDownloads() {
        assertEquals("application/x-mpegURL", externalMime("https://cdn.example/start.M3U8?x=1"))
        assertEquals("video/x-matroska", externalMime("https://cdn.example/movie.mkv"))
        assertEquals("video/*", externalMime("file:/Movies/abc.video"))
    }
}
