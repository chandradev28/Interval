// SPDX-License-Identifier: GPL-3.0-only
package com.nuvio.app.features.player

import android.media.AudioManager
import androidx.compose.foundation.gestures.*
import androidx.compose.ui.input.pointer.pointerInput
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.*
import androidx.media3.common.*
import kotlinx.coroutines.delay

@Composable
internal fun GestureSurface(state: TrailerPlaybackState, toggle: () -> Unit) {
    val activity = LocalActivity.current ?: return
    val window = activity.window
    val control = remember(window) {
        val audio = activity.getSystemService(AudioManager::class.java)
        val stream = AudioManager.STREAM_MUSIC
        val min = if (android.os.Build.VERSION.SDK_INT >= 28) audio.getStreamMinVolume(stream) else 0
        val range = (audio.getStreamMaxVolume(stream) - min).coerceAtLeast(1)
        object : PlayerGestureController {
            override fun currentBrightness() = window.attributes.screenBrightness.takeIf { it >= 0f }
                ?: Settings.System.getInt(activity.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128) / 255f
            override fun setBrightness(level: Float): Float {
                window.attributes = window.attributes.apply { screenBrightness = level.coerceIn(.02f, 1f) }
                return currentBrightness()
            }
            override fun currentVolume() = PlayerAudioLevel(((audio.getStreamVolume(stream)-min).toFloat()/range).coerceIn(0f,1f), audio.isStreamMute(stream))
            override fun setVolume(level: Float): PlayerAudioLevel {
                val next = min + (level.coerceIn(0f,1f)*range + .5f).toInt()
                if (audio.getStreamVolume(stream) != next) runCatching { audio.setStreamVolume(stream, next, 0) }
                return currentVolume()
            }
        }
    }
    var size by remember { mutableStateOf(IntSize.Zero) }
    var message by remember { mutableStateOf("") }
    var speed by remember { mutableStateOf<Float?>(null) }
    val off = rememberUpdatedState(false)
    val stop = rememberUpdatedState<() -> Unit> {
        speed?.let { state.controller?.setPlaybackSpeed(it); speed = null; message = "" }
    }
    LaunchedEffect(message, speed) {
        if (speed == null && message.isNotEmpty()) { delay(900); message = "" }
    }
    val edge = with(LocalDensity.current) { 20.dp.toPx() }
    Box(Modifier.fillMaxSize().onSizeChanged { size = it }
        .pointerInput(state) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false)
                do {
                    val event = awaitPointerEvent()
                    if (event.changes.count { it.pressed } >= 2) {
                        val zoom = event.calculateZoom()
                        if (zoom > 1.01f && !state.cropped) { state.cropped = true; message = "Fill" }
                        if (zoom < .99f && state.cropped) { state.cropped = false; message = "Fit" }
                    }
                } while (event.changes.any { it.pressed })
            }
        }
        .playerSurfaceTapGestures(size, true, off, rememberUpdatedState({ toggle() }),
            rememberUpdatedState({ point ->
                val side = point.x / size.width.coerceAtLeast(1)
                when {
                    state.canSeek && side < PlayerLeftGestureBoundary -> { state.seekTo(state.displayPositionMs - 10000); message = "−10s" }
                    state.canSeek && side > PlayerRightGestureBoundary -> { state.seekTo(state.displayPositionMs + 10000); message = "+10s" }
                    else -> state.togglePlayback()
                }
            }), rememberUpdatedState({
                speed = state.controller?.speed
                state.controller?.setPlaybackSpeed(2f)
                message = "2×"
            }), stop, rememberUpdatedState({}))
        .playerSurfaceDragGestures(control, size, true, edge, edge, off, rememberUpdatedState(true),
            rememberUpdatedState(speed != null), rememberUpdatedState(state.displayPositionMs),
            rememberUpdatedState(if (state.canSeek) state.snapshot.durationMs else 0L), stop,
            rememberUpdatedState({ position, _ -> state.scrubPositionMs = position; message = formatPlaybackTime(position) }),
            rememberUpdatedState({ level -> message = "Brightness " + (level*100).toInt() + "%" }),
            rememberUpdatedState({ level -> message = "Volume " + (level.fraction*100).toInt() + "%" }),
            rememberUpdatedState({ state.scrubPositionMs = null; message = "" }), rememberUpdatedState({}),
            rememberUpdatedState({ position -> state.seekTo(position) })),
        contentAlignment = Alignment.Center) {
        if (message.isNotBlank()) Text(message, Modifier.background(Color.Black.copy(.75f), CircleShape)
            .padding(horizontal = 18.dp, vertical = 8.dp), color = Color.White)
    }
}

@Composable
internal fun TrackActions(state: TrailerPlaybackState, open: Boolean, expand: (Boolean) -> Unit) {
    val controller = state.controller ?: return
    Box {
        PlayerHeaderIconButton(
            icon = Icons.Rounded.Tune,
            contentDescription = "Playback settings",
            buttonSize = 48.dp,
            iconSize = 24.dp,
            onClick = { expand(true) },
        )
        DropdownMenu(open, { expand(false) }) {
            fun option(action: () -> Unit) { expand(false); action() }
            for (speed in listOf(.5f, 1f, 1.25f, 1.5f, 2f)) {
                DropdownMenuItem({ Text("Speed " + speed + "×") }, { option { controller.setPlaybackSpeed(speed) } })
            }
            val player = controller.exo
            if (player == null) {
                if (controller is MpvController) {
                    for ((label, track) in listOf("Next audio track" to "audio", "Next subtitles" to "sub")) {
                        DropdownMenuItem({ Text(label) }, { option { controller.cycle(track) } })
                    }
                }
                return@DropdownMenu
            }
            for (type in listOf(C.TRACK_TYPE_TEXT, C.TRACK_TYPE_AUDIO, C.TRACK_TYPE_VIDEO)) {
                val groups = player.currentTracks.groups.filter { it.type == type }
                if (groups.isEmpty()) continue
                val label = when (type) { C.TRACK_TYPE_TEXT -> "Subtitles"; C.TRACK_TYPE_AUDIO -> "Audio"; else -> "Quality" }
                HorizontalDivider()
                DropdownMenuItem({ Text(label + if (type == C.TRACK_TYPE_TEXT) " off" else " auto") }, {
                    option { player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                        .clearOverridesOfType(type).setTrackTypeDisabled(type, type == C.TRACK_TYPE_TEXT).build() }
                })
                for (group in groups) for (i in 0 until group.length) {
                    if (!group.isTrackSupported(i)) continue
                    val format = group.getTrackFormat(i)
                    val name = if (format.height > 0) format.height.toString() + "p" else
                        format.label ?: format.language ?: format.sampleMimeType ?: label
                    DropdownMenuItem({ Text((if (group.isTrackSelected(i)) "✓ " else "") + name) }, {
                        option { player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                            .setTrackTypeDisabled(type, false).setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, i)).build() }
                    })
                }
            }
        }
    }
}
