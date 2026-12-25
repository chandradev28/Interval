// SPDX-License-Identifier: GPL-3.0-only
// Adapted from NuvioMobile 6ae0851, Nuvio contributors. See NUVIO.md.
package com.nuvio.app.features.player

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue

@Stable
internal class TrailerPlaybackState {
    var panelOpen by mutableStateOf(false)
    var cropped by mutableStateOf(false)
    var onPlaybackSample: (() -> Unit)? = null
    var seekSerial = 0L
        private set
    var snapshot by mutableStateOf(PlayerPlaybackSnapshot())
    var playWhenReady by mutableStateOf(true)
        private set
    var linkExpired = false
    var error by mutableStateOf<String?>(null)
    var scrubPositionMs by mutableStateOf<Long?>(null)
    var controller by mutableStateOf<PlayerEngineController?>(null)
    private var pendingSeekMs by mutableStateOf<Long?>(null)
    private var seekStartedMs = 0L
    val displayPositionMs get() = scrubPositionMs ?: pendingSeekMs ?: snapshot.positionMs
    val canSeek get() = snapshot.durationMs > 0 && controller?.isCurrentMediaItemSeekable == true

    // Keep the user's target steady while the decoder is still publishing old timestamps.
    // Never save a preview position as actual playback or count it as a completion.
    fun beginSeek(target: Long, now: Long) {
        seekSerial++
        pendingSeekMs = target
        seekStartedMs = now
        snapshot = snapshot.copy(isEnded = false, seeking = true)
    }

    fun acceptFrame(frame: PlayerPlaybackSnapshot, now: Long) {
        val target = pendingSeekMs
        if (target != null && now - seekStartedMs < 3000 &&
            (frame.seeking || kotlin.math.abs(frame.positionMs - target) > 750L)) {
            snapshot = snapshot.copy(isPlaying = false, isLoading = frame.isLoading,
                buffering = frame.buffering, seeking = true)
            return
        }
        pendingSeekMs = null
        snapshot = frame
    }

    var presentationId by mutableIntStateOf(0)
        private set

    fun changePresentation() {
        controller?.pause()
        controller = null
        scrubPositionMs = null
        pendingSeekMs = null
        snapshot = snapshot.copy(isLoading = true, buffering = false, seeking = false)
        presentationId += 1
    }

    fun togglePlayback() {
        if (snapshot.isEnded) {
            seekTo(0L)
            playWhenReady = true
            controller?.play()
        } else {
            playWhenReady = if (snapshot.isLoading) !playWhenReady else !snapshot.isPlaying
            if (playWhenReady) controller?.play() else controller?.pause()
        }
    }

    fun seekTo(positionMs: Long) {
        scrubPositionMs = null
        val engine = controller ?: return
        if (!canSeek) return
        val position = positionMs.coerceIn(0L, snapshot.durationMs)
        beginSeek(position, android.os.SystemClock.elapsedRealtime())
        engine.seekTo(position)
    }
}
