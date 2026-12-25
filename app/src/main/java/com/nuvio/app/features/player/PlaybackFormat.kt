// SPDX-License-Identifier: GPL-3.0-only
package com.nuvio.app.features.player

import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import java.net.UnknownHostException
import java.net.SocketTimeoutException
import javax.net.ssl.SSLException

internal fun adaptiveMime(contentType: String?, url: String): String? {
    val hls = "application/x-mpegURL"
    val dash = "application/dash+xml"
    return when (contentType?.substringBefore(';')?.trim()?.lowercase()) {
        "hls", "m3u8", "application/x-mpegurl", "application/vnd.apple.mpegurl",
        "audio/mpegurl", "audio/x-mpegurl" -> hls
        "dash", "mpd", dash -> dash
        else -> when (url.substringBefore('?').substringBefore('#').substringAfterLast('.').lowercase()) {
            "m3u8" -> hls
            "mpd" -> dash
            else -> null
        }
    }
}

internal fun sniffManifest(prefix: String): String? {
    val text = prefix.removePrefix("\uFEFF").trimStart()
    return when {
        text.startsWith("#EXTM3U") -> adaptiveMime("hls", "")
        text.startsWith("<MPD") || text.startsWith("<?xml") && text.contains("<MPD") -> adaptiveMime("dash", "")
        else -> null
    }
}

// Inspect the actual GET instead of preflighting signed links. Do not consume any extra bytes,
// and never mistake the MIME type of a child segment for the top-level playlist.
internal class PlaybackFormat(private val original: String) {
    @Volatile var manifest: String? = null
        private set
    @Volatile var webPage = false
        private set

    fun observe(upstream: DataSource): DataSource = object : DataSource by upstream {
        private var prefix: StringBuilder? = null

        override fun open(dataSpec: DataSpec): Long {
            prefix = null
            val length = upstream.open(dataSpec)
            if (dataSpec.position == 0L && dataSpec.uri.toString() == original) {
                val type = upstream.responseHeaders.entries.firstOrNull { it.key.equals("Content-Type", true) }
                    ?.value?.firstOrNull()
                manifest = adaptiveMime(type, upstream.uri?.toString().orEmpty())
                webPage = type?.startsWith("text/html", ignoreCase = true) == true
                prefix = StringBuilder()
            }
            return length
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            val count = upstream.read(buffer, offset, length)
            val probe = prefix
            if (count > 0 && probe != null) {
                probe.append(String(buffer, offset, minOf(count, 512 - probe.length), Charsets.UTF_8))
                val start = probe.toString()
                val detected = sniffManifest(start)
                if (detected != null) {
                    manifest = detected
                    webPage = false
                }
                if (detected != null || probe.length >= 512) prefix = null
            }
            return count
        }
    }
}

internal fun sourceFailure(error: Throwable, webPage: Boolean): String {
    for (cause in generateSequence(error) { it.cause }.take(10)) {
        when (cause) {
            is HttpDataSource.InvalidResponseCodeException -> return when (cause.responseCode) {
                401, 403, 404, 410 -> "Link unavailable (" + cause.responseCode + "). Refresh the add-on or choose another source."
                429 -> "Source rate limit reached. Try again later."
                else -> "Stream server returned HTTP " + cause.responseCode
            }
            is UnknownHostException -> return "Could not reach the stream host. Check your connection or choose another source."
            is SocketTimeoutException -> return "The stream server timed out. Retry or choose another source."
            is SSLException -> return "Secure connection to the stream failed."
        }
    }
    return if (webPage) "This link returned a web page instead of a video."
        else "Could not play this stream. Retry or choose another source."
}
