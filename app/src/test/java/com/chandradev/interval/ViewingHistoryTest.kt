package com.chandradev.interval

import android.content.SharedPreferences
import com.nuvio.app.features.player.PlayerPlaybackSnapshot
import org.junit.Assert.*
import org.junit.Test
import java.lang.reflect.Proxy
import java.time.*

class ViewingHistoryTest {
    private val today = LocalDate.of(2024, 3, 1)
    private val yesterday = today.minusDays(1)
    private val film = WatchEvent("m:12:movie", "Movie", today, 60000)
    private val episode = WatchEvent("tv:12:S1E1", "Series", yesterday, 120000)
    private fun frame(position: Long, playing: Boolean = true, seek: Long = 0L) =
        ViewingSample(position, playing, seek)

    @Test fun allSpeedsMeasureElapsedTimeRegardlessOfStartingPosition() {
        for (delta in listOf(200L, 300L, 400L, 500L, 600L, 700L, 800L)) {
            val clock = ViewingClock()
            assertEquals(0L, clock.advance(5000, frame(500000)))
            assertEquals(400L, clock.advance(5400, frame(500000 + delta)))
        }
    }

    @Test fun onlyPlayingRenderedFramesQualify() {
        val good = PlayerPlaybackSnapshot(500, 10000, true, false, false, true)
        assertTrue(good.viewingSample(0, false).playing)
        assertFalse(good.viewingSample(0, true).playing)
        assertFalse(good.copy(isLoading = true).viewingSample(0, false).playing)
        assertFalse(good.copy(rendered = false).viewingSample(0, false).playing)
        assertFalse(good.copy(isPlaying = false).viewingSample(0, false).playing)
        assertFalse(good.copy(isEnded = true).viewingSample(0, false).playing)
    }

    @Test fun pausesStallsResumeAndEndDoNotAccumulateIdleTime() {
        val c = ViewingClock()
        c.advance(0, frame(0))
        assertEquals(0L, c.advance(250, frame(0)))
        assertEquals(250L, c.advance(500, frame(250)))
        assertEquals(0L, c.advance(750, frame(260, false)))
        assertEquals(0L, c.advance(1000, frame(260, false)))
        assertEquals(0L, c.advance(1250, frame(280)))
        assertEquals(250L, c.advance(1500, ViewingSample(530, false, 0, ended = true)))
        assertEquals(0L, c.advance(1750, ViewingSample(530, false, 0, ended = true)))
    }

    @Test fun seekForwardBackwardSmallScrubAndRestartDoNotCountAsViewing() {
        val c = ViewingClock()
        c.advance(0, frame(0))
        assertEquals(0L, c.advance(250, frame(100000)))
        assertEquals(0L, c.advance(500, frame(2000)))
        assertEquals(0L, c.advance(750, frame(2100, seek = 1)))
        assertEquals(250L, c.advance(1000, frame(2350, seek = 1)))
        assertEquals(0L, c.advance(1250, frame(0, seek = 2)))
        assertEquals(250L, c.advance(1500, frame(250, seek = 2)))
    }

    @Test fun processGapsDuplicateTicksAndStopRequireFreshSamples() {
        val c = ViewingClock()
        c.advance(0, frame(0))
        assertEquals(0L, c.advance(5000, frame(5000)))
        assertEquals(0L, c.advance(5000, frame(5100)))
        assertEquals(0L, c.advance(4999, frame(5200)))
        c.reset()
        assertEquals(0L, c.advance(5250, frame(5450)))
        assertEquals(250L, c.advance(5500, frame(5700)))
    }

    @Test fun localMidnightSplitsWatchAcrossYearWithoutLosingMilliseconds() {
        val start = Instant.parse("2023-12-31T18:29:59.925Z")
        val zone = ZoneId.of("Asia/Kolkata")
        assertEquals(mapOf(LocalDate.of(2023,12,31) to 75L, LocalDate.of(2024,1,1) to 175L),
            splitViewing(start, 250, zone))
        assertTrue(splitViewing(start, 0, zone).isEmpty())
    }

    @Test fun daylightSavingDaysUseActualDuration() {
        val zone = ZoneId.of("America/New_York")
        for ((day, hours) in listOf(LocalDate.of(2024,3,10) to 23, LocalDate.of(2024,11,3) to 25)) {
            val ms = hours * 3600000L
            assertEquals(mapOf(day to ms, day.plusDays(1) to 1L),
                splitViewing(day.atStartOfDay(zone).toInstant(), ms + 1, zone))
        }
    }

    @Test fun checkpointsAndExitFlushAreIdempotentAcrossSessions() {
        val data = mutableMapOf<String, Any>()
        val edit = proxy<SharedPreferences.Editor> { self, method, args ->
            when (method) {
                "apply" -> null
                else -> { data[args[0] as String] = args[1]; self }
            }
        }
        val prefs = proxy<SharedPreferences> { _, method, args ->
            if (method == "edit") edit else data[args[0]] ?: args[1]
        }
        val base = today.atStartOfDay(ZoneOffset.UTC).toInstant()
        fun writer() = WatchWriter(prefs, film.key, film.title)
        val w = writer()
        fun time() = readSessions(data, listOf(false)).sumOf { it.millis }
        for (i in 0..20) {
            val t = i * 250L
            w.sample(frame(t), t, base.plusMillis(t), ZoneOffset.UTC)
            assertEquals(if (i == 20) 5000L else 0L, time())
        }
        w.sample(frame(5250), 5250, base.plusMillis(5250), ZoneOffset.UTC)
        w.sample(frame(5250, false), 5500, base.plusMillis(5500), ZoneOffset.UTC)
        assertEquals(5250L, time())
        w.flush()
        w.stop()
        val resumed = writer()
        resumed.sample(frame(0), 7000, base.plusMillis(7000), ZoneOffset.UTC)
        resumed.sample(frame(250), 7250, base.plusMillis(7250), ZoneOffset.UTC)
        resumed.stop()
        resumed.stop()
        assertEquals(5500L, time())
    }

    @Test fun malformedRecordsAndHiddenMediaAreIgnoredWithoutDeletingHistory() {
        val data = mapOf(
            "view-name-m:12" to "Movie", "view-name-tv:12" to "Series",
            "view-ms-2024-03-01/m:12:movie" to 60000L,
            "view-ms-2024-02-29/tv:12:S1E1" to 120000L,
            "view-ms-2023-02-29/m:12:movie" to 10L, "view-ms-2024-03-02/m:12:movie" to "oops",
            "view-ms-2024-03-01/tv:12:S1E0" to 200L, "view-ms-2024-03-01/tv:12:S1E2" to -10L,
            "view-ms-2024-03-01/missing:movie" to 10L, "position-m:12:movie" to 25000L
        )
        assertEquals(listOf(film), readSessions(data, listOf(false)))
        assertEquals(listOf(episode), readSessions(data, listOf(true)))
        assertTrue(readSessions(data, emptyList()).isEmpty())
        assertEquals(setOf(film, episode), readSessions(data, listOf(true, false)).toSet())
    }

    @Test fun mixedDaysCountOnceAndStreaksCrossLeapDay() {
        val stats = ViewingStats(listOf(film, episode, episode.copy(day = today), film.copy(day = today.minusDays(2))),
            2024, today)
        assertEquals(3, stats.days.size)
        assertEquals(DayActivity.MIXED, stats.days.getValue(today).activity())
        assertEquals(DayActivity.SHOWS, stats.days.getValue(yesterday).activity())
        assertEquals(DayActivity.MOVIES, stats.days.getValue(today.minusDays(2)).activity())
        assertEquals(DayActivity.NONE, emptyList<WatchEvent>().activity())
        assertEquals(3, stats.best)
        assertEquals(3, stats.current)
        assertEquals(0, stats.movies)
        assertEquals(0, stats.episodes)
        assertEquals(360000L, stats.time)
    }

    @Test fun uniqueCompletionsAreSeparateFromActualReplayTime() {
        val rows = listOf(film, film.copy(day = yesterday), film.copy(millis = 0, completed = true),
            episode.copy(completed = true), episode.copy(millis = 0, completed = true),
            episode.copy(key = "tv:12:S2E1", completed = true), episode.copy(key = "tv:12:S0E1", completed = true))
        val stats = ViewingStats(rows, null, today)
        assertEquals(1, stats.movies)
        assertEquals(1, stats.shows)
        assertEquals(3, stats.episodes)
        assertEquals(480000L, stats.time)
        assertEquals(3L, stats.monthly(true, false)[1])
        assertEquals(1L, stats.monthly(false, false)[2])
        assertEquals(stats.time, stats.monthly(true, true).sum() + stats.monthly(false, true).sum())
    }

    @Test fun manualAndUndatedCompletionsNeverInventPlaybackOrCalendarDates() {
        val legacy = episode.copy(key = "tv:12:show", day = null, millis = 0, completed = true)
        val manual = film.copy(millis = 0, completed = true)
        val stats = ViewingStats(listOf(legacy, manual), null, today)
        assertEquals(0L, stats.time)
        assertEquals(1, stats.movies)
        assertEquals(1, stats.shows)
        assertEquals(0, stats.episodes)
        assertEquals(0L, stats.monthly(true, false).sum())
        assertEquals(setOf(today), stats.days.keys)
        assertEquals(0, ViewingStats(listOf(legacy), 2024, today).shows)
    }

    @Test fun allTimeGroupsSameMonthAcrossYearsAndAnnualFiltersIsolateYears() {
        val jan = LocalDate.of(2024,1,1)
        val rows = listOf(film.copy(day = jan), film.copy(day = jan.minusYears(1)), film.copy(day = jan.minusDays(1)))
        val all = ViewingStats(rows, null, jan)
        assertEquals(2, all.current)
        assertEquals(120000L, all.monthly(false, true).first())
        assertEquals(60000L, all.monthly(false, true).last())
        val past = ViewingStats(rows, 2023, jan)
        assertEquals(0, past.current)
        assertEquals(1, past.best)
        assertEquals(120000L, past.time)
        assertEquals(60000L, ViewingStats(rows, 2024, jan).time)
    }

    @Test fun longHistoryAndGapsKeepBestStreakAndTimeIndependentOfCurrentStreak() {
        val events = (1L..400L).map { film.copy(day = today.minusDays(it), millis = 7200000) }
        val stats = ViewingStats(events, null, today)
        assertEquals(400, stats.current)
        assertEquals(400, stats.best)
        assertEquals(2880000000L, stats.time)
        val afterBreak = ViewingStats(events + film.copy(day = today.plusDays(2)), null, today.plusDays(2))
        assertEquals(1, afterBreak.current)
        assertEquals(400, afterBreak.best)
    }

    @Test fun removingCompletionKeepsRealTimeAndMixedSeriesCountSeparately() {
        val watched = episode.copy(millis = 0, completed = true)
        val other = watched.copy(key = "tv:13:S1E1")
        val before = ViewingStats(listOf(episode, watched, other), null, today)
        assertEquals(2, before.shows)
        assertEquals(2, before.episodes)
        val after = ViewingStats(listOf(episode, other), null, today)
        assertEquals(1, after.shows)
        assertEquals(1, after.episodes)
        assertEquals(before.time, after.time)
        assertEquals("Series · S1E1", episode.label)
    }

    @Test fun emptyZeroAndFutureActivityProduceEmptyCharts() {
        val stats = ViewingStats(listOf(film.copy(millis = 0), episode.copy(day = today.plusDays(1))), null, today)
        assertEquals(0L, stats.time)
        assertEquals(0, stats.best)
        assertEquals(0, stats.current)
        assertTrue(stats.days.isEmpty())
        assertEquals(List(12) { 0L }, stats.monthly(true, false))
        assertEquals(List(12) { 0L }, stats.monthly(false, true))
    }

    @Test fun calendarHonorsFirstDayOfWeekIncludingSixRowMonths() {
        val sunday = YearMonth.of(2024,9)
        assertEquals(0, monthOffset(sunday, false))
        assertEquals(6, monthOffset(sunday, true))
        assertEquals(0, monthOffset(YearMonth.of(2024,1), true))
        assertEquals(6, monthOffset(YearMonth.of(2024,6), false))
    }

    @Test fun chartDurationsKeepLongTotalsAndDistinguishShortSessions() {
        assertEquals("0m", chartValue(0, true))
        assertEquals("<1s", chartValue(250, true))
        assertEquals("15s", chartValue(15000, true))
        assertEquals("59m", chartValue(3599999, true))
        assertEquals("2h 4m", chartValue(7440000, true))
        assertEquals("1000h 1m", chartValue(3600060000L, true))
        assertEquals("45", chartValue(45, false))
    }

    private inline fun <reified T> proxy(crossinline call: (Any, String, List<Any>) -> Any?): T =
        Proxy.newProxyInstance(javaClass.classLoader, arrayOf(T::class.java)) { self, method, args ->
            call(self, method.name, args?.toList().orEmpty())
        } as T
}
