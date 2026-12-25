package com.chandradev.interval

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import com.nuvio.tv.libass.Ass
import kotlinx.coroutines.*

internal data class CaptionData(val lines: List<LineCue>, val script: String? = null)

private val direction = Regex("""\[[^\]\n]{1,120}]|\([^()\n]{1,100}\)|【[^】\n]+】""")
private val speaker = Regex("""^\s*(?:[-–]\s*)?(?:[\p{Lu}\d][\p{Lu}\d .'-]{1,32}|[A-Z][a-z]{1,18}):\s*""")
internal fun stripSdh(text: String) = text.lineSequence().map {
    it.replace(direction, "").replace(speaker, "").trim()
}.filter { it.isNotEmpty() && it !in listOf("-", "–") && !it.startsWith("♪") }.joinToString("\n")

internal fun decodeCaptions(body: String): CaptionData {
    if (!body.contains("[Events]", true)) return CaptionData(readCues(body).also { require(it.isNotEmpty()) })
    fun ms(time: String): Long? {
        val fields = time.trim().split(':')
        if (fields.size != 3) return null
        val seconds = fields[2].toDoubleOrNull()?.takeIf { it in 0.0..60.0 } ?: return null
        return (fields[0].toLongOrNull() ?: return null)*3600000 +
            (fields[1].toLongOrNull() ?: return null)*60000 + (seconds*1000).toLong()
    }
    val tags = Regex("""\{[^}]*}""")
    val lines = body.lineSequence().filter { it.startsWith("Dialogue:", true) }.mapNotNull {
        val fields = it.substringAfter(':').split(',', limit = 10)
        if (fields.size != 10) return@mapNotNull null
        val start = ms(fields[1]) ?: return@mapNotNull null
        val end = ms(fields[2]) ?: return@mapNotNull null
        if (end <= start) return@mapNotNull null
        LineCue(start, end, fields.last().replace(tags, "").replace("\\N", "\n")
            .replace("\\n", "\n").replace("\\h", " ").trim().take(800))
    }.sortedBy { it.start }.toList()
    require(lines.isNotEmpty())
    return CaptionData(lines, body)
}

// Render off the UI thread. Publish a new frame only when libass reports a visual change.
@Composable
internal fun BoxScope.ScriptLayer(c: CaptionState, script: String, time: Long, aspect: Float, fallback: @Composable () -> Unit) {
    val latest by rememberUpdatedState(time)
    val fit = if (c.renderMode == "Video" && aspect > 0) Modifier.aspectRatio(aspect) else Modifier.fillMaxSize()
    BoxWithConstraints(Modifier.align(Alignment.Center).then(fit)) {
        val scale = minOf(c.resolution / 100f, 2048f / maxOf(constraints.maxWidth, constraints.maxHeight, 1))
        val w = (constraints.maxWidth * scale).toInt().coerceAtLeast(1)
        val h = (constraints.maxHeight * scale).toInt().coerceAtLeast(1)
        var failed by remember(script, w, h) { mutableStateOf(false) }
        var image by remember(script, w, h) { mutableStateOf<Bitmap?>(null) }
        LaunchedEffect(script, w, h) {
            try {
                withContext(Dispatchers.Default) {
                    val ass = Ass()
                    try {
                        val track = ass.createTrack()
                        try {
                            track.readBuffer(script.toByteArray())
                            val renderer = ass.createRender()
                            try {
                                renderer.setTrack(track)
                                renderer.setStorageSize(w, h)
                                renderer.setFrameSize(w, h)
                                val target = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                                snapshotFlow { latest }.collect { at ->
                                    val changed = renderer.renderFrameBitmap(at, target)
                                    check(changed >= 0)
                                    if (changed > 0) image = target.copy(Bitmap.Config.ARGB_8888, false)
                                }
                            } finally { renderer.release() }
                        } finally { track.release() }
                    } finally { ass.release() }
                }
            } catch (e: CancellationException) { throw e }
            catch (_: LinkageError) { failed = true }
            catch (_: Exception) { failed = true }
        }
        if (failed) fallback() else image?.let {
            Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
        }
    }
}
