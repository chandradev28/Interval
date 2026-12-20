package com.chandradev.interval

import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class TvScheduleTest {
    private val sunday = LocalDate.of(2026, 12, 27)
    private val monday = sunday.plusDays(1)

    @Test fun weekEndsOnSaturdayAcrossNewYear() {
        val saturday = LocalDate.of(2027, 1, 2)
        assertEquals((0L..6L).map { sunday.plusDays(it) }, guideWeek(saturday, false))
        assertEquals((1L..6L).map { sunday.plusDays(it) }, guideWeek(sunday, true))
        assertEquals(saturday, guideWeek(monday, true).last())
        assertEquals(saturday.plusDays(2), guideWeek(saturday.plusDays(1), true).first())
    }

    @Test fun networkAndServiceIdsAreDifferentFilters() {
        val network = GuideSource(8, "Network", null, false)
        val service = GuideSource(8, "Service", null, true)
        val path = network.path(monday, "IN", false, 1)
        assertTrue(path.contains("with_networks=8"))
        assertFalse(path.contains("with_watch_providers"))
        assertTrue(path.contains("air_date.gte=$monday&air_date.lte=$monday"))
        val regional = service.path(monday, "IN", true, 2)
        assertTrue(regional.contains("with_watch_providers=8&watch_region=IN"))
        assertTrue(regional.contains("air_date.gte=$sunday&air_date.lte=${monday.plusDays(1)}"))
        assertTrue(regional.endsWith("page=2"))
    }

    @Test fun guideMergesMatchingFavoritesAndSkipsUnselectedServices() = runBlocking {
        val paths = mutableListOf<String>()
        var lookups = 0
        val schedule = GuideSchedule(listOf(BrowseOption(1024, "Prime Video")), listOf(9), "IN", true, { path ->
            paths.add(path)
            when {
                path.startsWith("watch/providers") -> JSONObject("""{"results":[
                    {"provider_id":9,"provider_name":"Amazon Prime Video"},
                    {"provider_id":8,"provider_name":"Netflix"}]}""")
                path.endsWith("page=1") -> JSONObject("""{"total_pages":2,"results":[]}""")
                else -> JSONObject("""{"results":[{"id":50123,"name":"Example"}]}""")
            }
        }) { show ->
            lookups++
            val season = JSONObject("""{"episodes":[
                {"episode_number":1,"name":"Pilot","air_date":"$sunday"},
                {"episode_number":2,"air_date":"$monday"},
                {"episode_number":3,"air_date":"${monday.plusDays(1)}"}]}""")
            val times = JSONObject("""{"tmdb":50123,"season":1,"episodes":[
                {"episode":1,"air_date":"${sunday}T23:00:00Z"}]}""")
            seasonReleases(show, 1, season, times, ZoneId.of("Asia/Kolkata"))
        }
        val data = schedule.load(monday) {}
        val group = data.groups.single()
        assertEquals("Prime Video", group.source.name)
        assertEquals(listOf(1, 2), group.episodes.map { it.episode })
        assertEquals("Pilot", group.episodes.first().episodeName)
        assertNull(group.episodes.last().airtime)
        assertTrue(paths.none { it.contains("with_watch_providers=8") })
        assertTrue(paths.any { it.contains("with_watch_providers=9") })
        val calls = paths.size
        assertEquals(data, schedule.load(monday) {})
        assertEquals(calls, paths.size)
        assertEquals(1, schedule.load(monday.plusDays(1)) {}.groups.single().episodes.size)
        assertEquals(1, lookups)
    }

    @Test fun failuresNeverCountAsEmptyNetworks() = runBlocking {
        val sources = listOf(BrowseOption(1, "Offline"), BrowseOption(2, "Quiet"))
        val schedule = GuideSchedule(sources, emptyList(), "GB", false, { path ->
            if ("with_networks=1" in path) error("Offline")
            JSONObject("""{"results":[]}""")
        }) { emptyList() }
        val data = schedule.load(sunday) {}
        assertTrue(data.issue)
        assertEquals(1, data.empty)
        assertTrue(data.groups.isEmpty())
    }
}
