package com.chandradev.interval

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class StreamAddonTest {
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
