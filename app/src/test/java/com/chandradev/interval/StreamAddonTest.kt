package com.chandradev.interval

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class StreamAddonTest {
    @Test fun nextEpisodeSkipsEmptySeasonsAndStopsAtTheEnd() {
        val seasons = intArrayOf(2, 8, 0, 10)
        assertEquals(EpisodeId(1, 2), nextEpisode(seasons, 1, 1))
        assertEquals(EpisodeId(3, 1), nextEpisode(seasons, 1, 8))
        assertNull(nextEpisode(seasons, 3, 10))
        assertNull(nextEpisode(seasons, 0, 2))
        assertNull(nextEpisode(seasons, -1, 0))
    }

    @Test fun regularSeasonBeforeSpecials() {
        assertEquals(EpisodeId(1,1), firstEpisode(listOf(10,8),3))
        assertEquals(EpisodeId(2,1), firstEpisode(listOf(0,8),0))
        assertEquals(EpisodeId(0,1), firstEpisode(emptyList(),4))
        assertNull(firstEpisode(emptyList(),0))
    }

    @Test fun cardsOnlyShowReportedMetadata() {
        assertEquals(listOf("1080p","HEVC","4.2 GB","HDR"),streamBadges("1080p HEVC 4.2 GB HDR 1080p"))
        assertTrue(streamBadges("No quality given").isEmpty())
        val data = JSONObject("""{"streams":[{"name":"Test","url":"https://example.org/test","behaviorHints":{"videoSize":2100000000,"filename":"test.720p.mkv"}}]}""")
        assertEquals(listOf("720p","2.1 GB"), parseStreams(data).single().badges)
    }

    @Test fun preservesProviderIdentityAndLineBreaks() {
        val source = parseAddon(manifest, JSONObject("""{"name":"Cinema","resources":["stream"],"types":["movie"],"logo":"/brand.png"}"""))
        assertEquals("https://example.org/brand.png", source.logo)
        assertEquals(source, readAddons(JSONArray().put(source.json()).toString()).single())
        val choice = parseStreams(JSONObject("""{"streams":[{"url":"https://example.org/a","name":"Cinema\nHD","description":"Movie\nAudio: English"}]}""")).single()
        assertEquals("Cinema", choice.name)
        assertEquals("HD\nMovie\nAudio: English", choice.description)
    }

    private val manifest = "https://example.org/config/manifest.json"
    @Test fun configuredPathsAndIds() {
        assertEquals(manifest, manifestUrl("stremio://example.org/config/manifest.json"))
        val addon = parseAddon(manifest, JSONObject("""{"name":"Cinema","resources":["stream"],"types":["movie","series"]}"""))
        assertEquals("https://example.org/config/stream/movie/tt123.json", addon.endpoint(false,"tt123",null))
        assertEquals("https://example.org/config/stream/series/tt123:2:11.json", addon.endpoint(true,"tt123",EpisodeId(2,11)))
        assertNull(addon.endpoint(true,"tt123",null))
        assertNull(addon.endpoint(false,"../private",null))
        val entries = listOf(addon.copy(enabled=false),addon.copy(manifest="https://two.example/manifest.json"))
        assertEquals(entries, readAddons(JSONArray(entries.map { it.json() }).toString()))
    }

    @Test fun handlesResourceFiltersAndSafeSources() {
        val addon = parseAddon(manifest, JSONObject("""{"name":"Film","resources":[{"name":"stream","types":["movie"],"idPrefixes":["tt"]}]}"""))
        assertNull(addon.endpoint(true,"tt99",EpisodeId(1,1)))
        val choices = parseStreams(JSONObject("""{"streams":[{"url":"file:///private"},{"url":"https://example.org/a.m3u8"},
            {"ytId":"abcdefghijk"},{"infoHash":"abc"}]}"""))
        assertEquals(listOf("https://example.org/a.m3u8","abcdefghijk"),choices.map { it.url })
        assertThrows(IllegalArgumentException::class.java) { manifestUrl("http://example.org/manifest.json") }
    }
}
