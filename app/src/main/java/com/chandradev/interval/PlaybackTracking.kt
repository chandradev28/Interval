package com.chandradev.interval

import android.content.Intent
import com.nuvio.app.features.player.PlayerPlaybackSnapshot

// A session survives decoder retries and source changes. Buffering and scrubbing
// aren't pauses, and repeated saves must not scrobble a completion twice.
internal class PlaybackTracking(private val target: TrackTarget, private val key: String,
    private val send: (TrackChange) -> Unit) {
    private var active = false
    private var finished = false
    private var started = false
    private var previous = -1.0
    private var sentAt = 0L

    fun sample(frame: PlayerPlaybackSnapshot, complete: Boolean, threshold: Int, closing: Boolean = false,
        now: Long = System.currentTimeMillis()) {
        if (finished || !frame.rendered || frame.seeking || frame.durationMs <= 30_000L) return
        if (!closing && !frame.isEnded && (frame.buffering || frame.isLoading)) return
        val pct = (100.0 * frame.positionMs / frame.durationMs).coerceIn(0.0, 100.0)
        val playing = frame.isPlaying && !closing
        if (!started && !playing && !frame.isEnded && !closing) return
        val action = when {
            complete && (started || playing || frame.isEnded || closing) -> TrackAction.Stop
            playing && !active -> TrackAction.Start
            playing && now - sentAt >= 60_000 && kotlin.math.abs(pct - previous) > .1 -> TrackAction.Start
            !playing && (active || closing && kotlin.math.abs(pct - previous) > .1) && pct > 0 -> TrackAction.Pause
            else -> return
        }
        finished = action == TrackAction.Stop
        active = playing
        started = true
        previous = pct
        sentAt = now
        send(TrackChange(target, action, key, pct, threshold = threshold, time = now))
    }
}

internal fun Intent.playbackTracker(key: String, hub: TrackingStore): PlaybackTracking {
    val id = key.substringBeforeLast(':')
    val target = TrackTarget(id, key.substringAfterLast(':') != "movie",
        getIntExtra("tmdb", 0).takeIf { it > 0 } ?: id.takeIf { it.startsWith("movie-") || it.startsWith("tv-") }
            ?.substringAfter('-')?.toIntOrNull(), getStringExtra("imdb"), getIntExtra("tvdb", 0).takeIf { it > 0 })
    return PlaybackTracking(target, key.substringAfterLast(':'), hub::send)
}
