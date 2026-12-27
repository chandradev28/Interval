package com.chandradev.interval

import java.net.InetAddress
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class PluginTest {
    private val manifest = "https://example.org/repo/manifest.json?token=secret"
    private val repo = parsePluginRepo(manifest, JSONObject("""{"name":"Cinema","version":"1.0","scrapers":[
        {"id":"one","name":"One","filename":"one.js","supportedTypes":["movie","series"]},
        {"id":"two","name":"Two","filename":"https://cdn.example.org/two.js","supportedPlatforms":["Android"]},
        {"id":"three","filename":"disabled.js","enabled":false},
        {"id":"four","filename":"ios.js","disabledPlatforms":["android"]},
        {"id":"five","filename":"ios.js","supportedPlatforms":["ios"]},
        {"id":"one","filename":"duplicate.js"},
        {"id":"six","filename":"http://example.org/unsafe.js"}
    ]}"""))
    private val active = Plugins(enabled = true, repos = listOf(repo))
    private fun queries(state: Plugins, ep: EpisodeId? = null) =
        streamQueries(emptyList(), state, ep != null, null, 42, ep)

    @Test fun filtersPlatformAndDeduplicatesWithoutLeakingQuery() {
        assertEquals(manifest, pluginUrl("example.org/repo/?token=secret#ignored"))
        assertEquals(3, repo.sources.size)
        assertEquals("https://example.org/repo/one.js", repo.sources.first().script)
        assertEquals("https://cdn.example.org/two.js", repo.sources[1].script)
        assertEquals(listOf("One", "Two"), queries(active).map { it.source.name })
        assertEquals(repo, repo.toggle(repo.sources.last()))
    }

    @Test fun persistedChoicesSurviveRefreshAndDisableIndependently() {
        val selected = repo.toggle(repo.sources.first())
        val updated = active.update(selected.copy(enabled = false)).install(repo.copy(version = "2"))
        val restored = readPlugins(updated.encode())
        assertEquals(updated, restored)
        assertEquals("2", restored.repos.single().version)
        assertTrue(queries(restored).isEmpty())
        val on = restored.update(restored.repos.single().copy(enabled = true))
        assertEquals("Two", queries(on).single().source.name)
        assertTrue(queries(on.copy(enabled = false)).isEmpty())
        assertEquals(2, queries(on.update(selected.toggle(repo.sources.first()))).size)
        assertEquals(Plugins(), readPlugins("bad json"))
    }

    @Test fun groupingDoesNotChangePlaybackIdentityOrHidePartialResults() {
        val second = repo.copy(url = "https://other.org/manifest.json", name = "Other")
        val separate = active.install(second)
        val grouped = separate.copy(grouped = true)
        assertEquals(4, queries(separate).groups().size)
        assertEquals(2, queries(grouped).groups().size)
        assertEquals(queries(separate).map { it.source }, queries(grouped).map { it.source })
        assertEquals(4, queries(grouped).map { it.source.manifest }.distinct().size)
        val group = queries(grouped).groups().first()
        val result = StreamChoice("Test", "https://example.org/video.mp4", false, emptyMap())
        val data = mapOf(group.sources.last() to SourceBatch(listOf(result)))
        assertEquals(group.sources.last() to result, group.choices(data).single())
    }

    @Test fun episodeArgumentsIncludeSpecialsAndMatchDeclaredJsType() {
        val shows = queries(active, EpisodeId(0, 4)).map { JSONObject(it.plugin!!.arguments()) }
        assertEquals(listOf("series", "tv"), shows.map { it.getString("mediaType") })
        for (args in shows) {
            assertEquals("42", args.getString("tmdbId"))
            assertEquals(0, args.getInt("season"))
            assertEquals(4, args.getInt("episode"))
        }
        val movie = JSONObject(queries(active).first().plugin!!.arguments())
        assertEquals("movie", movie.getString("mediaType"))
        assertTrue(movie.isNull("season"))
        assertTrue(streamQueries(emptyList(), active, true, null, 42, null).isEmpty())
        assertTrue(streamQueries(emptyList(), active, false, "tt7", 0, null).isEmpty())
    }

    @Test fun addonsStillWorkWithPluginsOffAndWithoutTmdb() {
        val addon = StreamAddon("Cinema", manifest, listOf("movie"), emptyList())
        val only = streamQueries(listOf(addon), Plugins(), false, "tt123", null, null).single()
        assertNull(only.plugin)
        assertEquals("https://example.org/repo/stream/movie/tt123.json?token=secret", only.endpoint)
        assertEquals(3, streamQueries(listOf(addon), active, false, "tt123", 42, null).size)
    }

    @Test fun providerResultPreservesHeadersSubtitlesAndMetadata() {
        val raw = """[{"title":"Example","quality":"1080p","url":{"url":"https://cdn.example.org/master.m3u8"},
            "headers":{"Referer":"https://example.org/"},"subtitles":[{"language":"Hindi","url":"https://example.org/sub.vtt"}]},
            {"url":"file:///private"}]"""
        val item = pluginResults(raw, repo.sources.first()).single()
        assertEquals("Example", item.name)
        assertEquals("1080p", item.description)
        assertEquals("https://example.org/", item.headers.values.single())
        assertEquals("Hindi", item.subtitles.single().label)
        assertTrue(pluginResults("[]", repo.sources.first()).isEmpty())
    }

    @Test fun largeRepositorySupportsIndependentSelections() {
        val rows = JSONArray()
        repeat(113) { rows.put(JSONObject().put("id", "s$it").put("filename", "s$it.js")) }
        val many = parsePluginRepo(manifest, JSONObject().put("name","Many").put("version","1").put("scrapers",rows))
        val filtered = active.update(many.toggle(many.sources[52]))
        assertEquals(112, queries(readPlugins(filtered.encode())).size)
        assertEquals(1, queries(filtered.copy(grouped = true)).groups().size)
        val off = many.select(many.sources, false)
        assertTrue(queries(active.update(off)).isEmpty())
        assertEquals(3, queries(active.update(off.select(many.sources.take(3), true))).size)
    }

    @Test fun rejectInvalidRepositoriesAndLocalFetchAddresses() {
        for (url in listOf("http://example.org/manifest.json", "file:///private", "https://user:pass@example.org/")) {
            assertTrue(runCatching { pluginUrl(url) }.isFailure)
        }
        assertTrue(runCatching { parsePluginRepo(manifest, JSONObject()) }.isFailure)
        for (ip in listOf("127.0.0.1","::1","169.254.169.254","192.168.0.1","10.0.0.1","fc00::1")) {
            assertFalse(publicPluginAddress(InetAddress.getByName(ip)))
        }
    }
}
