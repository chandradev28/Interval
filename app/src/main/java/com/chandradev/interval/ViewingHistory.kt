package com.chandradev.interval

import android.content.SharedPreferences
import android.os.SystemClock
import androidx.compose.runtime.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.nuvio.app.features.player.TrailerPlaybackState
import com.nuvio.app.features.player.PlayerPlaybackSnapshot
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale

internal data class ViewingSample(val position: Long, val playing: Boolean, val seek: Long, val ended: Boolean = false)

internal fun PlayerPlaybackSnapshot.viewingSample(seek: Long, blocked: Boolean): ViewingSample {
    val eligible = rendered && !isLoading && !buffering && !seeking && !blocked
    return ViewingSample(positionMs, eligible && isPlaying && !isEnded, seek, eligible && isEnded)
}

// Only use the playhead to validate movement. Playback rate and seeks must never multiply elapsed time.
internal class ViewingClock {
    private var previous: ViewingSample? = null
    private var since = 0L

    fun reset() { previous = null }

    fun advance(now: Long, sample: ViewingSample): Long {
        val prior = previous
        val elapsed = now - since
        previous = sample
        since = now
        if (prior == null || !prior.playing || elapsed !in 1L..2000L || prior.seek != sample.seek) return 0
        val moved = sample.position - prior.position
        if (moved <= 0 || moved > elapsed * 2 + 350) return 0
        return if (sample.playing || sample.ended) elapsed else 0
    }
}

internal fun splitViewing(start: Instant, millis: Long, zone: ZoneId): Map<LocalDate, Long> {
    if (millis <= 0) return emptyMap()
    val result = mutableMapOf<LocalDate, Long>()
    var cursor = start
    val end = start.plusMillis(millis)
    while (cursor < end) {
        val day = cursor.atZone(zone).toLocalDate()
        val next = minOf(day.plusDays(1).atStartOfDay(zone).toInstant(), end)
        result[day] = Duration.between(cursor, next).toMillis()
        cursor = next
    }
    return result
}

internal class WatchWriter(val prefs: SharedPreferences, val key: String, val title: String) {
    private val clock = ViewingClock()
    private val pending = mutableMapOf<LocalDate, Long>()
    private var elapsed = 0L

    fun sample(frame: ViewingSample, now: Long, end: Instant, zone: ZoneId) {
        val ms = clock.advance(now, frame)
        if (ms > 0) {
            for ((day, part) in splitViewing(end.minusMillis(ms), ms, zone)) {
                pending[day] = (pending[day] ?: 0L) + part
            }
            elapsed += ms
        }
        if (elapsed >= 5000 || !frame.playing) flush()
    }

    fun stop() {
        clock.reset()
        flush()
    }

    fun flush() {
        if (pending.isEmpty()) return
        val edit = prefs.edit().putString("view-name-" + key.substringBeforeLast(':'), title)
        pending.forEach { (day, ms) ->
            val field = "view-ms-" + day + "/" + key
            edit.putLong(field, prefs.getLong(field, 0L) + ms)
        }
        edit.apply()
        pending.clear()
        elapsed = 0L
    }
}

@Composable
internal fun TrackViewing(state: TrailerPlaybackState, prefs: SharedPreferences, key: String, title: String) {
    val owner = LocalLifecycleOwner.current
    val writer = remember(state, key) { WatchWriter(prefs, key, title) }
    DisposableEffect(owner, writer) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> writer.flush() // Picture in picture can continue while paused.
                Lifecycle.Event.ON_STOP -> writer.stop()
                else -> Unit
            }
        }
        owner.lifecycle.addObserver(observer)
        state.onPlaybackSample = {
            if (owner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                val frame = state.snapshot.viewingSample(state.seekSerial, state.error != null || state.scrubPositionMs != null)
                writer.sample(frame, SystemClock.elapsedRealtime(), Instant.now(), ZoneId.systemDefault())
            }
        }
        onDispose {
            state.onPlaybackSample = null
            owner.lifecycle.removeObserver(observer)
            writer.stop()
        }
    }
}

internal data class WatchEvent(val key: String, val title: String, val day: LocalDate?,
    val millis: Long = 0L, val completed: Boolean = false) {
    val id get() = key.substringBeforeLast(':')
    val unit get() = key.substringAfterLast(':')
    val series get() = unit != "movie"
    val label get() = if (series && unit != "show") title + " · " + unit else title
}

internal fun readSessions(values: Map<String, *>, kinds: List<Boolean>): List<WatchEvent> =
    values.mapNotNull { (field, value) ->
        if (!field.startsWith("view-ms-") || value !is Long || value <= 0) return@mapNotNull null
        val day = runCatching { LocalDate.parse(field.removePrefix("view-ms-").substringBefore('/')) }.getOrNull()
            ?: return@mapNotNull null
        val key = field.substringAfter('/', "")
        val unit = key.substringAfterLast(':', "")
        if (day.year < 1 || key.substringBeforeLast(':').isBlank() ||
            unit != "movie" && episodeFromKey(unit)?.key != unit) return@mapNotNull null
        val name = values["view-name-" + key.substringBeforeLast(':')] as? String ?: return@mapNotNull null
        WatchEvent(key, name, day, value).takeIf { it.series in kinds }
    }

internal fun Library.completions(): List<WatchEvent> = buildList {
    val zone = ZoneId.systemDefault()
    val fmt = DateTimeFormatter.ofPattern("MMM d, uuuu", Locale.ENGLISH)
    fun date(time: Long) = time.takeIf { it > 0 }?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() }
    for (title in titles) {
        val id = title.id
        val history = progress(title)
        if (!history.watched && history.episodes.isEmpty()) continue
        val last = date(lastViewed(id)) ?: history.date?.let { runCatching { LocalDate.parse(it, fmt) }.getOrNull() }
        if (!title.series) {
            if (history.watched) add(WatchEvent(id + ":movie", title.name, last, completed = true))
        } else {
            var dated = false
            for (key in recordedEpisodes(id)) {
                val day = date(actionTime(id, key))
                if (day != null) dated = true
                add(WatchEvent(id + ":" + key, title.name, day, completed = true))
            }
            // An older whole-show flag can tell us a show was watched, but not individual episode dates.
            if (!dated && history.watched) add(WatchEvent(id + ":show", title.name, last, completed = true))
        }
    }
}

internal fun monthOffset(month: YearMonth, monday: Boolean): Int =
    (month.atDay(1).dayOfWeek.value + if (monday) 6 else 0) % 7

internal enum class DayActivity { NONE, MOVIES, SHOWS, MIXED }

internal fun List<WatchEvent>.activity(): DayActivity = when {
    isEmpty() -> DayActivity.NONE
    all { it.series } -> DayActivity.SHOWS
    none { it.series } -> DayActivity.MOVIES
    else -> DayActivity.MIXED
}

internal fun bestViewingStreak(days: Set<LocalDate>): Int {
    var best = 0
    for (day in days) {
        if (day.minusDays(1) in days) continue
        var count = 1
        while (day.plusDays(count.toLong()) in days) count++
        best = maxOf(best, count)
    }
    return best
}

internal class ViewingStats(events: List<WatchEvent>, val year: Int?, today: LocalDate) {
    val rows = events.filter {
        (it.completed || it.millis > 0) && (year == null || it.day?.year == year) && it.day?.isAfter(today) != true
    }
    val time = rows.sumOf { it.millis }
    val days = rows.filter { it.day != null }.groupBy { requireNotNull(it.day) }
    val current = if (year == null || year == today.year) currentStreak(days.keys, today) else 0
    val best = bestViewingStreak(days.keys)
    private val completed = rows.filter { it.completed }.distinctBy { it.key }
    val movies = completed.count { !it.series }
    val shows = completed.filter { it.series }.distinctBy { it.id }.size
    val episodes = completed.count { it.series && it.unit != "show" }
    val months = rows.groupBy { it.day?.monthValue }
    fun monthly(series: Boolean, watchTime: Boolean) = (1..12).map { month ->
        val items = months[month].orEmpty().filter { it.series == series }
        if (watchTime) items.sumOf { it.millis }
        else items.filter { it.completed && it.unit != "show" }.distinctBy { it.key }.size.toLong()
    }
}
