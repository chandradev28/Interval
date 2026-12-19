package com.chandradev.interval

import android.content.SharedPreferences
import android.os.SystemClock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

internal fun eligibleMovie(series: Boolean, saved: Boolean, watched: Boolean, liked: Boolean,
    favorite: Boolean, disliked: Boolean) = !series && saved && watched && (liked || favorite) && !disliked

internal fun Library.canFeature(title: Title) = eligibleMovie(title.series, title.id in saved,
    title.id in watched, title.id in liked, title.id in favorites, title.id in disliked)

internal fun updateSpots(slots: List<String?>, index: Int, id: String?): List<String?> {
    if (index !in slots.indices || (id != null && id in slots)) return slots
    return slots.toMutableList().apply { this[index] = id }
}

internal fun usageByYear(start: Instant, millis: Long, zone: ZoneId): Map<Int, Long> {
    val result = mutableMapOf<Int, Long>()
    var cursor = start
    val end = start.plusMillis(millis)
    while (cursor < end) {
        val year = cursor.atZone(zone).year
        val next = LocalDate.of(year + 1, 1, 1).atStartOfDay(zone).toInstant()
        val until = minOf(end, next)
        result[year] = until.toEpochMilli() - cursor.toEpochMilli()
        cursor = until
    }
    return result
}

// Elapsed time uses the monotonic clock. Wall time only decides which year receives it.
internal class ForegroundClock(private val prefs: SharedPreferences) {
    private var since: Long? = null
    private var start = Instant.EPOCH

    fun resume() {
        if (since != null) return
        start = Instant.now()
        since = SystemClock.elapsedRealtime()
    }

    private fun elapsed() = since?.let { SystemClock.elapsedRealtime() - it } ?: 0L

    fun pause() {
        if (since == null) return
        val duration = elapsed()
        val edit = prefs.edit().putLong("usage-total", prefs.getLong("usage-total", 0) + duration)
        usageByYear(start, duration, ZoneId.systemDefault()).forEach { (year, ms) ->
            edit.putLong("usage-$year", prefs.getLong("usage-$year", 0) + ms)
        }
        edit.apply()
        since = null
    }

    fun millis(year: Int?): Long = if (year == null) prefs.getLong("usage-total", 0) + elapsed()
        else prefs.getLong("usage-$year", 0) + (usageByYear(start, elapsed(), ZoneId.systemDefault())[year] ?: 0L)
}

internal fun durationText(millis: Long): String {
    val minutes = millis / 60000
    val hours = minutes / 60
    fun unit(n: Long, word: String) = "$n $word" + if (n == 1L) "" else "s"
    return when {
        minutes == 0L -> unit(millis / 1000, "second")
        hours == 0L -> unit(minutes, "minute")
        else -> unit(hours, "hour") + ", " + unit(minutes % 60, "minute")
    }
}

internal data class ProfileEvent(val title: Title, val action: String, val time: Long) {
    val day: LocalDate = Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault()).toLocalDate()
}

internal data class WatchTotals(val movies: Int, val shows: Int, val episodes: Int)
internal data class ProfileSummary(val events: List<ProfileEvent>, val days: Map<LocalDate, Int>,
    val overall: WatchTotals, val yearly: WatchTotals)

internal fun currentStreak(days: Set<LocalDate>, today: LocalDate): Int {
    var day = if (today in days) today else today.minusDays(1)
    var count = 0
    while (day in days) {
        count++
        day = day.minusDays(1)
    }
    return count
}

private val oldDay = DateTimeFormatter.ofPattern("MMM d, uuuu", Locale.ENGLISH)

internal fun Library.summary(year: Int): ProfileSummary {
    val events = mutableListOf<ProfileEvent>()
    var movies = 0
    var shows = 0
    var episodes = 0
    var yearMovies = 0
    var yearShows = 0
    var yearEpisodes = 0
    for (title in titles) {
        val id = title.id
        val progress = progress(title)
        val viewed = lastViewed(id).takeIf { it > 0 } ?: progress.date?.let {
            runCatching { LocalDate.parse(it, oldDay).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli() }.getOrNull()
        } ?: 0L
        fun event(label: String, time: Long): Boolean {
            if (time <= 0) return false
            val entry = ProfileEvent(title, label, time)
            events.add(entry)
            return entry.day.year == year
        }
        if (id in saved) event("Added to library", actionTime(id, "saved"))
        if (id in liked) event("Liked", actionTime(id, "liked"))
        if (id in favorites) event("Favorited", actionTime(id, "favorite"))
        if (rating(id) > 0) event("Rated ${rating(id)}/5", actionTime(id, "rated"))
        if (!title.series && progress.watched) {
            movies++
            if (event("Watched", viewed)) yearMovies++
        } else if (title.series && (progress.watched || progress.episodes.isNotEmpty())) {
            shows++
            episodes += progress.episodes.size
            val dated = progress.episodes.mapNotNull { key ->
                actionTime(id, key).takeIf { it > 0 }?.let { it to key }
            }.groupBy({ it.first }, { it.second })
            var thisYear = false
            for ((stamp, keys) in dated) {
                val label = if (keys.size == 1) "Watched ${keys.first()}" else "Watched ${keys.size} episodes"
                if (event(label, stamp)) {
                    yearEpisodes += keys.size
                    thisYear = true
                }
            }
            // A legacy series timestamp identifies its last watch, not every episode's date.
            if (dated.isEmpty() && event("Watched", viewed)) thisYear = true
            if (thisYear) yearShows++
        }
    }
    return ProfileSummary(events.sortedByDescending { it.time }, events.groupingBy { it.day }.eachCount(),
        WatchTotals(movies, shows, episodes), WatchTotals(yearMovies, yearShows, yearEpisodes))
}
