package com.chandradev.interval

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.nuvio.app.features.player.TrailerPlaybackSource
import com.nuvio.app.features.player.credentialHeader
import java.io.File
import java.net.URI

private fun Context.playableUri(value: String): Uri {
    if (value.startsWith("file:")) {
        return FileProvider.getUriForFile(this, "$packageName.episodeart", File(URI(value)))
    }
    return Uri.parse(value).also { require(it.scheme == "https") }
}

internal fun externalMime(url: String): String = when (url.substringBefore('?').substringBefore('#')
    .substringAfterLast('.').lowercase()) {
    "m3u8" -> "application/x-mpegURL"
    "mpd" -> "application/dash+xml"
    "mkv" -> "video/x-matroska"
    "webm" -> "video/webm"
    "mp4", "m4v" -> "video/mp4"
    "mov" -> "video/quicktime"
    "avi" -> "video/x-msvideo"
    else -> "video/*"
}

// Only share the selected media and its subtitles. Never forward Interval's internal intent.
internal fun Context.externalVideo(source: TrailerPlaybackSource, name: String, position: Long,
    captions: List<CaptionLink>): Intent {
    require(source.headers.keys.none(::credentialHeader))
    val video = playableUri(source.videoUrl)
    val subtitles = captions.mapNotNull { track ->
        runCatching { playableUri(track.url) to track.label }.getOrNull()
    }
    return Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(video, source.mimeType ?: externalMime(source.videoUrl))
        putExtra(Intent.EXTRA_TITLE, name)
        putExtra("title", name)
        putExtra("return_result", true)
        if (position > 0) {
            val ms = position.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
            putExtra("position", ms)
            putExtra("startfrom", ms)
            putExtra("from_start", false)
            putExtra("forceresume", true)
        }
        if (source.headers.isNotEmpty()) {
            putExtra("headers", source.headers.map { (key, value) -> "$key: $value" }.toTypedArray())
        }
        if (subtitles.isNotEmpty()) {
            putExtra("subs", subtitles.map { it.first }.toTypedArray())
            putExtra("subs.name", subtitles.map { it.second }.toTypedArray())
            val local = subtitles.map { it.first }.filter { it.scheme == "content" }
            if (local.isNotEmpty()) {
                clipData = ClipData.newRawUri("Subtitle", local.first()).apply {
                    local.drop(1).forEach { addItem(ClipData.Item(it)) }
                }
            }
        }
        if (video.scheme == "content" || clipData != null) addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
}

internal data class PlayerReturn(val position: Long, val duration: Long, val completed: Boolean)

// Some Android players return a useful position even with RESULT_CANCELED.
// A successful launch or closing the chooser alone is never a completion.
internal fun playerReturn(ok: Boolean, reason: String?, position: Long, duration: Long, threshold: Int = 90): PlayerReturn? {
    if (reason == "playback_error" || reason == "error") return null
    val ended = ok && reason == "playback_completion"
    if (!ended && position <= 0) return null
    if (duration > 0 && position > duration) return null
    return PlayerReturn(position.coerceAtLeast(0), duration.coerceAtLeast(0),
        finishedPlayback(position, duration, ended, null, threshold))
}

internal fun Intent.playerReturn(ok: Boolean, threshold: Int = 90): PlayerReturn? {
    val values = extras ?: return null
    @Suppress("DEPRECATION")
    fun time(name: String) = listOf("extra_$name", name).firstNotNullOfOrNull {
        (values.get(it) as? Number)?.toLong()?.takeIf { time -> time > 0 }
    } ?: 0L
    return playerReturn(ok, getStringExtra("end_by"), time("position"), time("duration"), threshold)
}
