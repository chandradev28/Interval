package com.chandradev.interval

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class StreamBadgeTest {
    private val url = "https://example.org/packs/one.json"
    private val data = """{
        "groups":[{"id":"res","name":"Resolution"},{"id":"lang","name":"Language"}],
        "filters":[
            {"name":"UHD","pattern":"(?i)2160p|4k","imageURL":"4k.png","groupId":"res"},
            {"name":"Duplicate","pattern":"2160p","imageURL":"4k.png","groupId":"res"},
            {"name":"HD","pattern":"1080p","groupId":"res","tagStyle":"filled","tagColor":"#122333"},
            {"name":"SD","pattern":"480p","groupId":"res","isEnabled":false},
            {"name":"English","pattern":"English","groupId":"lang"},
            {"name":"Hindi","pattern":"Hindi","groupId":"lang"},
            {"name":"Disc","pattern":"Blu Ray"},
            {"name":"Invalid","pattern":"["}
        ]}"""
    private val pack = parseFusionPack(url, data)

    @Test fun previewIncludesDisabledButOnlyEnabledMatchesAreReturnedOnce() {
        assertEquals(7, pack.badges.size)
        assertEquals(6, pack.enabled.size)
        assertEquals(listOf("Resolution","Language","Other"), pack.sections.map { it.title })
        assertEquals("https://example.org/packs/4k.png", pack.badges.first().image)
        assertEquals(0xff122333.toInt(), pack.badges.first { it.name == "HD" }.fill)
        val fields = listOf("2160p 480p Hindi\n Blu", "Ray")
        assertEquals(listOf("UHD","Hindi","Disc"), pack.streamBadges(fields).map { it.name })
        assertTrue(pack.streamBadges(listOf("480p")).isEmpty())
    }

    @Test fun playingTracksOverrideSourceGroupsAndRetainUnrelatedMetadata() {
        val fields = listOf("Movie.2160p.Hindi.Blu Ray")
        val actual = BadgeTracks(1920,800,"AVC","AAC",2,"en")
        assertEquals(listOf("HD","English","Disc"),
            pack.playerBadges(actual.matchText(fields), fields).map { it.name })
        assertEquals(listOf("UHD","Hindi","Disc"), pack.playerBadges("",fields).map { it.name })
        assertFalse(BadgeTracks(1280,720,null,null,null,null,hdr=listOf("SDR")).matchText(fields).contains("10bit"))
        assertTrue(BadgeTracks(3840,2160,"HEVC","E-AC-3",6,"hi").matchText(listOf("Atmos")).contains("Atmos"))
    }

    @Test fun streamAndPlayerSelectionsSurviveUpdatesAndDeletion() {
        val second = parseFusionPack("$url?second",data)
        val third = parseFusionPack("$url?third",data)
        val layout = StreamLayout().install(pack).install(second).install(third)
            .copy(showInPlayer = true, playerUrl = pack.url, showSize = false, showLogo = false,
                position = BadgePosition.Top, background = StreamBackground.Normal)
        assertEquals(third,layout.activePack)
        assertEquals(pack,layout.playerPack)
        assertThrows(IllegalArgumentException::class.java) { layout.install(parseFusionPack("$url?four",data)) }
        assertThrows(IllegalArgumentException::class.java) { layout.install(second,pack.url) }
        val replacement = parseFusionPack("$url?new",data.replace("UHD","4K"))
        val edited = layout.install(replacement,pack.url)
        val restored = readStreamLayout(edited.options()) { edited.packs[it].payload }
        assertEquals(edited.options(), restored.options())
        assertEquals("4K", restored.playerPack!!.badges.first().name)
        val removed = restored.remove(replacement.url)
        assertEquals(removed.activePack,removed.playerPack)
        assertEquals(second.url,removed.remove(third.url).activePack?.url)
        assertFalse(removed.remove(third.url).remove(second.url).showInPlayer)
        assertNull(layout.copy(showInPlayer = false).playerPack)
    }

    @Test fun refreshInvalidatesCachedMatchesAndCorruptionIsIsolated() {
        val layout = StreamLayout().install(pack)
        assertEquals("HD",layout.activePack!!.streamBadges(listOf("1080p")).single().name)
        val replaced = layout.install(parseFusionPack(url,data.replace("HD","FHD")),url)
        assertEquals("FHD",replaced.activePack!!.streamBadges(listOf("1080p")).single().name)
        val extra = layout.install(parseFusionPack("$url?two",data))
        val restored = readStreamLayout(extra.options()) { if (it == 0) data else "broken" }
        assertEquals(url,restored.activePack?.url)
        assertEquals(StreamLayout(),readStreamLayout("oops") { null })
    }

    @Test fun rejectsInvalidPacksAndUnsafeUrls() {
        listOf("file:///a","http://example.org/bad","https://user:pass@example.org").forEach {
            assertThrows(IllegalArgumentException::class.java) { fusionUrl(it) }
        }
        assertThrows(IllegalArgumentException::class.java) { parseFusionPack(url,"{}") }
        assertThrows(IllegalArgumentException::class.java) {
            parseFusionPack(url,"""{"filters":[{"name":"bad","pattern":"(a+)+"}]}""")
        }
        assertEquals(url,parseFusionPack("$url?private=abc",data).label)
    }

    @Test fun bothProviderTypesSupplyFileSizeAndBadgeMetadata() {
        val addon = parseStreams(JSONObject("""{"streams":[{"url":"https://cdn.example.org/video",
            "behaviorHints":{"filename":"Film.2160p.mkv","videoSize":1610612736},"language":"Hindi"}]}""")).single()
        val provider = PluginSource("id","Example","https://example.org/s.js",listOf("movie","series"),true,null,"1")
        val plugin = pluginResults("""[{"url":"https://cdn.example.org/other","quality":"2160p",
            "language":"Hindi","size":"1.5 GiB"}]""", provider).single()
        for (stream in listOf(addon,plugin)) {
            assertEquals("1.5 GB",stream.sizeLabel)
            assertEquals(listOf("UHD","Hindi"),pack.streamBadges(stream.badgeFields("Example")).map { it.name })
        }
        assertEquals("750 MB",streamSizeLabel(750L*1024*1024,"2 GB"))
        assertNull(streamSizeLabel(null,"1080p 20 Mbps"))
        assertNull(streamSizeLabel(0,"0 GB"))
    }
}
