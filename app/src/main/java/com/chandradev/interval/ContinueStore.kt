package com.chandradev.interval

import android.content.SharedPreferences
import androidx.compose.runtime.*
import java.security.MessageDigest

internal fun sourceId(value: String): String =
    MessageDigest.getInstance("SHA-256").digest(value.toByteArray()).joinToString("") { "%02x".format(it) }

internal fun StreamChoice.identity() = sourceId(name + "|" + description)

internal fun finishedPlayback(position: Long, duration: Long, ended: Boolean, credits: Long?, threshold: Int = 90): Boolean =
    ended || duration > 0 && (position >= duration * (threshold / 100.0) ||
        threshold == 90 && credits != null && credits in (duration * .5).toLong() until duration && position >= credits)

internal fun episodeFromKey(key: String): EpisodeId? {
    val season = key.removePrefix("S").substringBefore("E").toIntOrNull() ?: return null
    val number = key.substringAfter("E", "").toIntOrNull() ?: return null
    return EpisodeId(season, number).takeIf { season >= 0 && number > 0 }
}

internal fun followingEpisode(counts: List<Int>, last: EpisodeId, watched: Set<String>): EpisodeId? {
    val seasons = intArrayOf(0) + counts.toIntArray()
    var next = nextEpisode(seasons, last.season, last.number)
    while (next != null && next.key in watched) next = nextEpisode(seasons, next.season, next.number)
    return next
}

internal data class ContinueItem(val title: Title, val episode: EpisodeId?, val time: Long,
    val position: Long, val duration: Long, val upNext: Boolean = false, val remotePercent: Double? = null) {
    val key get() = episode?.key ?: "movie"
    val playbackKey get() = title.id + ":" + key
}

internal data class ResumeRequest(val id: String, val key: String?, val source: String?, val stream: String?)

internal class ContinueStore(private val prefs: SharedPreferences, private val tracking: TrackingStore? = null) {
    var revision by mutableIntStateOf(0)
        private set
    fun refresh() { revision++ }

    private var pending: ResumeRequest? = null
    fun consume(id: String) = pending?.takeIf { it.id == id }.also { pending = null }
    fun offline(id: String, key: String) {
        pending = ResumeRequest(id, key, OFFLINE_SOURCE, null)
    }
    fun request(item: ContinueItem, auto: Boolean, episodes: Boolean = false) {
        val id = item.title.id
        pending = ResumeRequest(id, item.key.takeUnless { episodes },
            if (auto) prefs.getString("cw-source-$id", null) else null,
            if (auto && !item.upNext) prefs.getString("cw-stream-$id", null) else null)
    }

    // Retain earlier positions from releases which did not record a playback timestamp.
    private val legacy = prefs.all.keys.filter { it.startsWith("position-") }
        .map { it.removePrefix("position-") }.groupBy { it.substringBeforeLast(':') }

    fun active(id: String) = prefs.contains("cw-time-$id") || hasPosition(id)

    fun hasPosition(id: String): Boolean {
        val key = prefs.getString("cw-key-$id", null)
        if (key != null) return prefs.getLong("position-$id:$key", 0L) > 0
        return legacy[id]?.any { prefs.getLong("position-$it", 0) > 0 } == true
    }

    private fun remote(id: String): TrackingRow? {
        val hub = tracking ?: return null
        val p = hub.progress ?: return null
        val row = hub.playback?.records?.get(id) ?: return null
        if (row.title.series && !hub.enabled(p, TrackOption.Episodes)) return null
        return if (hub.enabled(p, TrackOption.History)) row else row.copy(history = emptyMap(), next = null)
    }

    fun remoteMark(id: String): ResumeMark? {
        val at = prefs.getLong("cw-time-$id", 0)
        val reset = prefs.getLong("resume-reset-$id", 0)
        return remote(id)?.activeMark(at, reset)
    }

    fun item(title: Title, progress: Progress, viewed: Long): ContinueItem? {
        val id = title.id
        if (prefs.getBoolean("cw-hidden-$id", false)) return null
        val time = prefs.getLong("cw-time-$id", 0)
        val row = remote(id)
        val mark = remoteMark(id)
        if (mark != null) {
            val duration = prefs.getLong("duration-$id:${mark.key}", 0)
            return ContinueItem(title, episodeFromKey(mark.key), mark.time,
                (duration * mark.percent / 100.0).toLong(), duration, remotePercent = mark.percent)
        }
        if (row?.next != null && row.last >= time && !progress.watched && row.next.key !in progress.episodes &&
            row.last >= prefs.getLong("resume-reset-$id", 0)) {
            return ContinueItem(title, row.next, row.last, 0, 0, upNext = true)
        }
        val key = prefs.getString("cw-key-$id", null) ?: legacy[id]?.lastOrNull {
            prefs.getLong("position-$it", 0) > 0 && it.substringAfterLast(':') !in progress.episodes && !progress.watched
        }?.substringAfterLast(':')
        if (key != null) {
            val position = prefs.getLong("position-$id:$key", 0)
            val duration = prefs.getLong("duration-$id:$key", 0)
            val ep = episodeFromKey(key)
            if (position > 0 && (row?.history?.get(key) ?: -1L) < time && title.series == (ep != null) &&
                (duration <= 0 || position < duration * ((tracking?.threshold ?: 90) / 100.0)))
                return ContinueItem(title, ep, time, position, duration)
        }
        if (!title.series || progress.watched) return null
        val last = key?.let(::episodeFromKey) ?: title.facts.episodes.filter { it in progress.episodes }
            .maxByOrNull { prefs.getLong("activity-$id-$it", 0) }?.let(::episodeFromKey)
        if (last == null || last.key !in progress.episodes) return null
        val next = followingEpisode(title.facts.seasons, last, progress.episodes) ?: return null
        val pos = prefs.getLong("position-$id:" + next.key, 0)
        return ContinueItem(title, next, maxOf(time, viewed), pos,
            prefs.getLong("duration-$id:" + next.key, 0), upNext = pos == 0L)
    }

    fun recorded(id: String, progress: Progress, previous: Set<String>, edit: SharedPreferences.Editor) {
        val added = progress.episodes - previous
        val key = when {
            progress.watched -> "movie"
            added.isNotEmpty() -> added.last()
            else -> null
        }
        if (key != null) {
            edit.remove("cw-hidden-$id").putString("cw-key-$id", key)
                .putLong("cw-time-$id", System.currentTimeMillis()).remove("position-$id:$key")
            added.forEach { edit.remove("position-$id:$it") }
        } else if (prefs.getString("cw-key-$id", null) in (previous - progress.episodes)) {
            edit.remove("cw-key-$id")
        }
        refresh()
    }

    fun restart(item: ContinueItem) {
        prefs.edit().remove("position-" + item.playbackKey)
            .putLong("resume-reset-" + item.title.id, System.currentTimeMillis()).apply()
        refresh()
    }

    fun hide(item: ContinueItem, reset: Boolean) {
        val id = item.title.id
        val edit = prefs.edit().putBoolean("cw-hidden-$id", true)
        if (reset) {
            edit.putLong("resume-reset-$id", System.currentTimeMillis())
            prefs.all.keys.filter { it.startsWith("position-$id:") || it.startsWith("duration-$id:") }
                .forEach { edit.remove(it) }
            edit.remove("cw-key-$id").remove("cw-time-$id").remove("cw-source-$id").remove("cw-stream-$id")
        }
        edit.apply()
        refresh()
    }
}
