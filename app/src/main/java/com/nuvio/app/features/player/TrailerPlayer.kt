// SPDX-License-Identifier: GPL-3.0-only
// Adapted from NuvioMobile 6ae0851, Nuvio contributors. See NUVIO.md.
package com.nuvio.app.features.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
internal fun TrailerPlayer(
    source: TrailerPlaybackSource?,
    state: TrailerPlaybackState,
    isLoading: Boolean,
    errorMessage: String?,
    onRetry: (() -> Unit)?,
    modifier: Modifier = Modifier,
    title: String = "",
    overlay: (@Composable (loading: Boolean, failed: Boolean) -> Unit)? = null,
    onExitFullscreen: (() -> Unit)? = null,
) {
    val error = errorMessage ?: state.error
    EnterImmersivePlayerMode(keepScreenAwake = error == null && state.playWhenReady && !state.snapshot.isEnded)
    Box(modifier = modifier.background(Color.Black), contentAlignment = Alignment.Center) {
        if (source != null && !isLoading && error == null) {
            TrailerPlaybackSurface(
                source = source,
                state = state,
            )
        }
        val loading = error == null && (isLoading || source != null && (state.snapshot.isLoading || !state.snapshot.rendered))
        when {
            overlay == null && loading -> {
                androidx.compose.material3.CircularProgressIndicator()
            }
            error != null -> Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "Unable to play video",
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White,
                )
                Text(
                    text = error,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.7f),
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                if (onRetry != null) {
                    TextButton(onClick = onRetry) { Text("Retry") }
                }
            }
        }
        if (overlay != null) overlay(loading, error != null) else TrailerPlayerControls(
            state = state,
            canControlPlayback = source != null && !isLoading && error == null,
            title = title,
            onExitFullscreen = onExitFullscreen,
        )
    }
}

@Composable
private fun TrailerPlaybackSurface(
    source: TrailerPlaybackSource,
    state: TrailerPlaybackState,

) {
    val presentationId = remember { state.presentationId }
    val resumePositionMs = remember { state.snapshot.positionMs }
    var restoringPosition by remember { mutableStateOf(resumePositionMs > 0L) }
    var controller by remember { mutableStateOf<PlayerEngineController?>(null) }
    var snapshot by remember { mutableStateOf(PlayerPlaybackSnapshot()) }

    LaunchedEffect(controller, snapshot.isLoading, snapshot.durationMs, restoringPosition) {
        val player = controller
        if (restoringPosition && player != null && !snapshot.isLoading &&
            presentationId == state.presentationId
        ) {
            if (snapshot.durationMs > 0L && player.isCurrentMediaItemSeekable) {
                state.beginSeek(resumePositionMs.coerceAtMost(snapshot.durationMs), android.os.SystemClock.elapsedRealtime())
                player.seekTo(resumePositionMs.coerceAtMost(snapshot.durationMs))
            }
            restoringPosition = false
        }
    }
    DisposableEffect(state) {
        onDispose {
            if (state.controller === controller) state.controller = null
        }
    }
    PlatformPlayerSurface(
        sourceUrl = source.videoUrl,
        sourceAudioUrl = source.audioUrl,
        headers = source.headers,
        mimeType = source.mimeType,
        onExpired = { state.linkExpired = true },
        useMpv = source.mpv, cropped = state.cropped,
        modifier = Modifier.fillMaxSize(),
        playWhenReady = state.playWhenReady && !state.panelOpen && !restoringPosition && !state.snapshot.isEnded &&
            presentationId == state.presentationId,
        onControllerReady = {
            controller = it
            if (presentationId == state.presentationId) state.controller = it
        },
        onSnapshot = {
            snapshot = it
            if (presentationId == state.presentationId && restoringPosition) {
                state.snapshot = state.snapshot.copy(isLoading = true, buffering = it.buffering)
            } else if (presentationId == state.presentationId) {
                state.acceptFrame(it, android.os.SystemClock.elapsedRealtime())
                // Deliver every engine tick, including repeated positions during a stall.
                state.onPlaybackSample?.invoke()
            }
        },
        onError = { if (presentationId == state.presentationId) state.error = it },
    )
    if (restoringPosition) {
        Box(Modifier.fillMaxSize().background(Color.Black))
    }
}
