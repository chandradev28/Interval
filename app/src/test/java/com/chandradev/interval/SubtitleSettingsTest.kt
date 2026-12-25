package com.chandradev.interval

import android.content.SharedPreferences
import java.lang.reflect.Proxy
import org.junit.Assert.*
import org.junit.Test

class SubtitleSettingsTest {
    @Test fun languagesGroupByCodeNameAndRegion() {
        for (code in listOf("eng", "en-US", "en_GB", "English", "English SDH")) assertEquals("English", subtitleLanguage(code))
        assertEquals("Greek", subtitleLanguage("gre"))
        assertEquals("Hindi", subtitleLanguage("hin · Provider"))
        assertEquals("Other", subtitleLanguage(null))
    }
    @Test fun separateCueTimelinesRespectDelayAndBlankGaps() {
        val lines = listOf(LineCue(10, 100, "A"), LineCue(120, 150, "B"))
        assertNull(lines.lineAt(9))
        assertEquals("A", lines.lineAt(10)?.text)
        assertNull(lines.lineAt(100))
        assertEquals("B", lines.lineAt(130)?.text)
        assertEquals("A", lines.lineAt(130 - 50)?.text)
        assertNull(lines.lineAt(150))
    }

    @Test fun cleanupPreservesDialogueAndTimes() {
        assertEquals("Hello\nMeet at 10:30", stripSdh("[bell]\nALICE: Hello (softly)\nMeet at 10:30"))
        assertEquals("", stripSdh("♪ music ♪\n[Door closes]"))
        assertEquals("Yes!", stripSdh("Bob: Yes!"))
    }

    @Test fun assKeepsOriginalAndProvidesPlainFallback() {
        val script = "[Events]\nDialogue: 0,0:00:01.25,0:00:04.00,Default,,0,0,0,,{\\b1}Hello, world\\NNext"
        val data = decodeCaptions(script)
        assertEquals(script, data.script)
        assertEquals(listOf(LineCue(1250, 4000, "Hello, world\nNext")), data.lines)
        assertNull(decodeCaptions("00:01.000 --> 00:02.000\nHi").script)
        assertThrows(IllegalArgumentException::class.java) { decodeCaptions("[Events]\nDialogue: invalid") }
    }

    @Test fun quickAndThoroughRequireDistinctConfidenceAndRespectTolerance() {
        assertNull(confidentOffset(listOf(700,720), true, 100))
        assertEquals(720, confidentOffset(listOf(700,720), false, 100))
        assertEquals(0, confidentOffset(listOf(100,150,200,250), true, 300))
        assertEquals(-800, confidentOffset(listOf(-800,-820,-815,-760,9000), true, 0))
        assertNull(confidentOffset(listOf(-2000,300,4000,200), true, 0))
    }

    @Test fun audioRequiresDistinctRepeatedOnsets() {
        val starts = listOf(1500L, 4800L, 8700L, 14000L, 19600L, 25800L, 31500L)
        val bins = (0L..400L).associateWith { i -> starts.any { i - it / 100 in 7L..14L } }
        assertEquals(700, matchAudio(starts, bins))
        assertNull(matchAudio(starts, bins.mapValues { true }))
        assertNull(matchAudio(starts, bins.mapValues { false }))
        assertNull(matchAudio(starts.take(2), bins))
    }

    @Test fun languagesStyleAndTimingPersistAndResetIndependently() {
        val data = mutableMapOf<String, Any>("captionMono" to true, "captionYellow" to true)
        val editor = proxy<SharedPreferences.Editor> { self, method, args ->
            if (method == "apply") null else { data[args[0] as String] = args[1]; self }
        }
        val prefs = proxy<SharedPreferences> { _, method, args ->
            if (method == "edit") editor else data[args[0]] ?: args[1]
        }
        val c = CaptionState(prefs)
        assertEquals("Monospace", c.font)
        assertEquals("Yellow", c.tone)
        c.language = "hi"; c.secondary = "en"; c.preferredOnly = true
        c.width = 4; c.opacity = 15; c.sync = false; c.resolution = 50
        c.save()
        val other = CaptionState(prefs)
        assertEquals(listOf("hi","en"), other.preferred)
        assertTrue(other.visible("hin"))
        assertTrue(other.visible("English · Subtitles"))
        assertFalse(other.visible("fr-FR"))
        assertEquals(4, other.width)
        other.restore()
        val restored = CaptionState(prefs)
        assertEquals(2, restored.width)
        assertEquals("Interval", restored.font)
        assertEquals("hi", restored.language)
        assertFalse(restored.sync)
        assertEquals(50, restored.resolution)
        restored.offset = 500
        restored.manualOffset = true
        restored.use(CaptionLink("hi","file:///caption"), CaptionData(emptyList()))
        assertEquals(0, restored.offset)
        assertFalse(restored.manualOffset)
    }

    private inline fun <reified T> proxy(crossinline call: (Any, String, List<Any>) -> Any?): T =
        Proxy.newProxyInstance(javaClass.classLoader, arrayOf(T::class.java)) { self, method, args ->
            call(self, method.name, args?.toList().orEmpty())
        } as T
}
