package com.chandradev.interval

import androidx.compose.runtime.*
import androidx.media3.common.C
import com.nuvio.app.features.player.MpvController
import com.nuvio.app.features.player.PlayerEngineController
import java.util.Locale
import kotlinx.coroutines.*

private val pixelBits = Regex("""(?:p|yuv|rgb)(10|12|16)(?:le|be)?$""")

private suspend fun PlayerEngineController.readBadgeTracks(): BadgeTracks {
    val native = (this as? MpvController)?.info().orEmpty()
    val video = exo?.videoFormat
    val audio = exo?.audioFormat
    val color = video?.colorInfo
    val videoCodec = video?.sampleMimeType?.substringAfter('/') ?: native["video-format"]
    val audioCodec = audio?.sampleMimeType?.substringAfter('/') ?: native["audio-codec-name"]
    val hdr = buildList {
        if (videoCodec == "dolby-vision" || (native["video-params/dolby-vision-profile"]?.toIntOrNull() ?: 0) > 0) add("DV")
        when {
            color?.colorTransfer == C.COLOR_TRANSFER_ST2084 || native["video-params/gamma"] == "pq" -> add("HDR10")
            color?.colorTransfer == C.COLOR_TRANSFER_HLG || native["video-params/gamma"] == "hlg" -> add("HLG")
            color?.colorTransfer == C.COLOR_TRANSFER_SDR || native["video-params/gamma"] in listOf("bt.1886", "srgb") -> add("SDR")
        }
    }
    return BadgeTracks(
        video?.width?.takeIf { it > 0 } ?: native["width"]?.toIntOrNull(),
        video?.height?.takeIf { it > 0 } ?: native["height"]?.toIntOrNull(),
        when (videoCodec?.lowercase()) {
            "hevc", "h265", "h.265" -> "HEVC"
            "avc", "h264", "h.264" -> "AVC"
            "av01" -> "AV1"
            else -> videoCodec
        },
        when (audioCodec?.lowercase()) {
            "mp4a-latm", "aac" -> "AAC"
            "mpeg" -> "MP3"
            "eac3-joc" -> "E-AC-3 JOC"
            "eac3" -> "E-AC-3"
            "ac3" -> "AC-3"
            "true-hd", "truehd" -> "TrueHD"
            "vnd.dts.hd" -> "DTS-HD"
            "vnd.dts" -> "DTS"
            else -> audioCodec
        },
        audio?.channelCount?.takeIf { it > 0 } ?: native["audio-params/channel-count"]?.toIntOrNull(),
        audio?.language ?: native["current-tracks/audio/lang"],
        listOfNotNull(audio?.label, native["current-tracks/audio/title"]), hdr,
        color?.lumaBitdepth?.takeIf { it > 0 }
            ?: pixelBits.find(native["video-params/pixelformat"].orEmpty())?.groupValues?.get(1)?.toIntOrNull()
    )
}

internal fun BadgeTracks.matchText(metadata: List<String>): String {
    val locale = language?.takeUnless { it.isBlank() || it == "und" }?.let { Locale.forLanguageTag(it) }
    val languages = if (locale == null) emptyList()
        else listOf("Lang ${locale.language}", locale.getDisplayLanguage(Locale.ENGLISH))
    return refinePlaybackText(playbackMatchText(this, languages), metadata)
}

@Composable
internal fun PlayerStreamBadges(engine: PlayerEngineController?, media: PlaybackInfo) {
    val pack = rememberStreamLayout()?.playerPack ?: return
    if (engine == null) return
    // Only observe the current tracks while the controls are visible.
    key(pack, engine, media) {
        val tracks by produceState<BadgeTracks?>(null) {
            while (isActive) {
                value = try {
                    engine.readBadgeTracks()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
                delay(1000)
            }
        }
        val current = tracks
        val badges by produceState<List<FusionBadge>>(emptyList(), current) {
            value = withContext(badgeDispatcher) {
                pack.playerBadges(current?.matchText(media.badgeFields).orEmpty(), media.badgeFields) { ensureActive() }
            }
        }
        BadgeStrip(badges, BadgeScale.Player)
    }
}
