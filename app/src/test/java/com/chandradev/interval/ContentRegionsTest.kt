package com.chandradev.interval

import java.time.LocalDate
import kotlinx.coroutines.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ContentRegionsTest {
    @Test fun savedDiscoveryOrderRepairsOnlyTheCarouselPosition() {
        val restored = restoreOrder("Year,Films,Personal,Guide,Removed,Personal", discoverTiles)
        assertEquals(listOf(Tile.Personal, Tile.Year, Tile.Films, Tile.Guide), restored.take(4))
        assertEquals(discoverTiles - restored.take(4).toSet(), restored.drop(4))
        val choices = ContentChoices(tiles = restored)
        val hidden = choices.toggle(Tile.Personal).move(Tile.Guide, -2)
        assertEquals(listOf(Tile.Guide, Tile.Year, Tile.Films), hidden.visible.take(3))
        assertEquals(hidden.tiles, restoreOrder(hidden.tiles.joinToString(",") { it.name }, discoverTiles))
        assertEquals(listOf(Tile.Personal) + hidden.visible, hidden.toggle(Tile.Personal).visible)
    }

    @Test fun discoveryDragsCannotDisplaceTheCarousel() {
        val choices = ContentChoices()
        val heights = IntArray(discoverTiles.size) { if (it % 2 == 0) 52 else 78 }
        for (from in 1..discoverTiles.lastIndex) {
            val slots = TileSlots(from, heights, firstMovable = 1)
            assertEquals(1, slots.nearest(slots.clamp(-10000f)))
            assertEquals(0f, slots.shift(0, 1), 0f)
            assertEquals(choices, choices.move(Tile.Personal, from))
            assertEquals(choices, choices.move(discoverTiles[from], -from))
            for (to in 1..discoverTiles.lastIndex) {
                val target = slots.nearest(slots.clamp(slots.shift(from, to)))
                val moved = choices.move(discoverTiles[from], target - from)
                val expected = discoverTiles.toMutableList().apply { add(to, removeAt(from)) }
                assertEquals(expected, moved.visible)
            }
        }
    }

    @Test fun dragAcrossWrappedRowsMakesSpaceAndClampsAtGroupEdges() {
        val heights = intArrayOf(52, 78, 52, 96)
        for (from in heights.indices) {
            val slots = TileSlots(from, heights)
            assertEquals(0, slots.nearest(slots.clamp(-10000f)))
            assertEquals(heights.lastIndex, slots.nearest(slots.clamp(10000f)))
            for (to in heights.indices) {
                val order = heights.indices.toMutableList().apply { add(to, removeAt(from)) }
                var top = 0
                for (i in order) {
                    val original = heights.take(i).sum()
                    assertEquals((top - original).toFloat(), slots.shift(i, to), 0f)
                    top += heights[i]
                }
                assertEquals(to, slots.nearest(slots.shift(from, to)))
            }
        }
    }

    @Test fun draggingOneHandlePastHalfwaySwapsTheHomePickerOrder() {
        val slots = TileSlots(0, intArrayOf(52, 52))
        assertEquals(0, slots.nearest(25f))
        val changed = ContentChoices().move(Tile.Movies, slots.nearest(27f))
        assertEquals(listOf(0, 2, 1), changed.tabs)
        assertEquals(discoverTiles, changed.tiles)
    }

    @Test fun dateRefreshCoalescesConcurrentRequestsAndHonorsExpiry() = runBlocking {
        var time = 0L
        var calls = 0
        val cache = ReleaseCache { time }
        suspend fun fetch() = cache.get(8) { path ->
            assertEquals("movie/8?append_to_response=release_dates", path)
            calls++
            yield()
            JSONObject().put("release_date", "2026-12-13")
        }
        val results = List(3) { async { fetch() } }.awaitAll()
        assertEquals(1, calls)
        assertEquals(LocalDate.parse("2026-12-13"), results.first().worldwide)
        cache.clear()
        fetch()
        assertEquals(2, calls)
        time += 21_600_001L
        fetch()
        assertEquals(3, calls)
    }

    @Test fun availabilityKeepsTheMarketsSeparateFromTheReleaseRegion() {
        val data = JSONObject("""{"id":31,"title":"Title","watch/providers":{"results":{
            "IN":{"rent":[{"provider_name":"A","provider_id":9}]},
            "GB":{"buy":[{"provider_name":"B","provider_id":9}]}
        }}}""")
        val guide = parseGuide(data, data.asTitle(false)!!, "US").guide!!
        assertTrue(guide.offers.isEmpty())
        val india = guide.availability.getValue("IN").single()
        val britain = guide.availability.getValue("GB").single()
        assertEquals("Rent", india.kind)
        assertEquals("IN", india.service.market)
        assertEquals("Buy", britain.kind)
        assertEquals("GB", britain.service.market)
    }

    @Test fun orderAndVisibilityAreIndependent() {
        val ordered = ContentChoices().move(Tile.Shows, -1).move(Tile.Series, -1)
        assertEquals(listOf(0, 2, 1), ordered.tabs)
        assertEquals(Tile.Series, ordered.visible[1])
        val hidden = ordered.toggle(Tile.Series).toggle(Tile.Shows)
        assertEquals(listOf(0, 1), hidden.tabs)
        assertFalse(Tile.Guide in hidden.visible)
        assertTrue(Tile.Year in hidden.visible)
        assertFalse(Tile.Series in hidden.toggle(Tile.Shows).visible)
        assertEquals(ordered, hidden.toggle(Tile.Shows).toggle(Tile.Series))
        assertEquals(ordered, ordered.move(Tile.Shows, -1))
        assertEquals(listOf(Tile.Shows, Tile.Movies), restoreOrder("Shows,Shows,Removed", mediaTiles))
        assertEquals(discoverTiles, restoreOrder(null, discoverTiles))
    }

    @Test fun localTheatricalAndDigitalDatesHaveIndependentFallbacks() {
        val releases = JSONObject("""{"release_date":"2025-06-01","release_dates":{"results":[
            {"iso_3166_1":"IN","release_dates":[{"type":1,"release_date":"2025-05-01"},
                {"type":3,"release_date":"2025-06-12T00:00:00Z"},{"type":3,"release_date":"2025-06-11"},
                {"type":4,"release_date":"bad"}]},
            {"iso_3166_1":"GB","release_dates":[{"type":4,"release_date":"2025-07-20"}]},
            {"iso_3166_1":"US","release_dates":[{"type":4,"release_date":"2025-07-15"}]}
        ]}}""").releaseData()
        val local = releases.dates(ReleasePolicy("IN", "GB"))
        assertEquals(LocalDate.parse("2025-06-11"), local.theatrical)
        assertEquals(LocalDate.parse("2025-07-20"), local.digital)
        assertEquals("GB", local.digitalCountry)
        assertNull(releases.dates(ReleasePolicy("IN", null)).digital)
        val usa = releases.dates(ReleasePolicy("US", "GB"))
        assertEquals(LocalDate.parse("2025-06-01"), usa.theatrical)
        assertEquals(LocalDate.parse("2025-07-15"), usa.digital)
        assertEquals("US", usa.digitalCountry)
    }

    @Test fun favoriteCountriesKeepDistinctProviderQueries() = runBlocking {
        val requests = mutableListOf<String>()
        val schedule = GuideSchedule(emptyList(), listOf(9), "GB", false, { path ->
            requests.add(path)
            if (path.startsWith("watch/providers")) JSONObject("""{"results":[{"provider_id":9,"provider_name":"Prime Video"}]}""")
            else JSONObject("""{"results":[],"total_pages":1}""")
        }, mapOf("IN" to listOf(9))) { emptyList() }
        val result = schedule.load(LocalDate.parse("2026-12-21")) {}
        assertFalse(result.issue)
        assertEquals(2, result.empty)
        for (market in listOf("GB", "IN")) assertTrue(requests.any { "with_watch_providers=9&watch_region=$market" in it })
    }
}
