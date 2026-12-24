package com.chandradev.interval

import android.content.SharedPreferences
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import com.nuvio.app.features.player.*
import kotlinx.coroutines.*
import org.json.JSONObject
import java.net.URI
import javax.net.ssl.HttpsURLConnection

internal data class CaptionLink(val label: String, val url: String) {
    fun encode() = label + "\n" + url
}
internal fun captionLinks(data: JSONObject) = data.rows("subtitles").mapNotNull {
    val url = it.text("url") ?: return@mapNotNull null
    if (url.length > 2048 || runCatching { httpsUrl(url) }.isFailure) return@mapNotNull null
    CaptionLink((it.text("lang") ?: it.text("id") ?: "Subtitle").lineSequence().first().take(50), url)
}.take(100)

internal data class EpisodeSegments(val intro: LongRange?, val credits: Long?)
internal suspend fun episodeSegments(media: PlaybackInfo): EpisodeSegments? {
    if (media.season < 0 || media.imdb?.matches(Regex("tt[0-9]+")) != true) return null
    return try {
        val segments = addonRequest("https://api.introdb.app/segments?imdb_id="+media.imdb+"&season="+media.season+"&episode="+media.episode)
        val intro = segments.optJSONObject("intro") ?: org.json.JSONObject()
        fun ms(key: String) = intro.optLong(key + "_ms", (intro.optDouble(key + "_sec", -1.0) * 1000).toLong())
        val start = ms("start")
        val end = ms("end")
        val outro = segments.optJSONObject("outro") ?: segments.optJSONObject("credits")
        val credits = outro?.optLong("start_ms", (outro.optDouble("start_sec", -1.0) * 1000).toLong())
        EpisodeSegments(if (start >= 0 && end > start) start until end else null, credits)
    } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
}

internal data class LineCue(val start: Long, val end: Long, val text: String)
private val stamp = Regex("""(?:(\d+):)?(\d\d):(\d\d)[,.](\d{3})""")
internal fun readCues(body: String): List<LineCue> {
    fun time(m: MatchResult): Long {
        val v = m.groupValues
        return (v[1].toLongOrNull() ?: 0) * 3600000 + v[2].toLong()*60000 + v[3].toLong()*1000 + v[4].toLong()
    }
    return body.replace("\r","").split(Regex("\n[ \t]*\n")).mapNotNull { block ->
        val lines = block.lines()
        val i = lines.indexOfFirst { "-->" in it }
        if (i < 0) return@mapNotNull null
        val times = stamp.findAll(lines[i]).take(2).map(::time).toList()
        if (times.size < 2 || times[1] <= times[0]) return@mapNotNull null
        LineCue(times[0], times[1],lines.drop(i+1).joinToString("\n").trim().take(800).replace(Regex("<[^>]+>"),""))
    }.sortedBy { it.start }
}

private suspend fun download(link: CaptionLink) = withContext(Dispatchers.IO) {
    val c = httpsUrl(link.url).toURL().openConnection() as HttpsURLConnection
    try {
        c.connectTimeout = 5000
        c.readTimeout = 8000
        c.instanceFollowRedirects = false
        val body = c.inputStream.bufferedReader().use { reader ->
            buildString {
                val buf = CharArray(4096)
                while (true) {
                    val n = reader.read(buf)
                    if (n < 0) break
                    require(length+n <= 2000000)
                    append(buf,0,n)
                }
            }
        }
        readCues(body).also { require(it.isNotEmpty()) }
    } finally { c.disconnect() }
}

internal class CaptionState(val prefs: SharedPreferences) {
    var link by mutableStateOf<CaptionLink?>(null)
    var cues by mutableStateOf<List<LineCue>>(emptyList())
    var offset by mutableIntStateOf(0)
    var sync by mutableStateOf(true)
    var size by mutableIntStateOf(prefs.getInt("captionSize",20))
    var yellow by mutableStateOf(prefs.getBoolean("captionYellow",false))
    var mono by mutableStateOf(prefs.getBoolean("captionMono",false))
    var lift by mutableIntStateOf(prefs.getInt("captionLift",24))
    fun save() { prefs.edit().putInt("captionSize",size).putInt("captionLift",lift)
        .putBoolean("captionYellow",yellow).putBoolean("captionMono",mono).apply() }
    fun reset() { link = null; cues = emptyList(); offset = 0 }
}

private fun normalizeCue(text: String) = text.lowercase().filter { it.isLetterOrDigit() }

@Composable
internal fun BoxScope.CaptionOverlay(c: CaptionState, state: TrailerPlaybackState) {
    val engine = state.controller ?: return
    val view = engine.view?.subtitleView
    val external = c.link != null
    DisposableEffect(engine, view, external, c.yellow, c.size, c.lift, c.mono) {
        view?.visibility = if (external) android.view.View.INVISIBLE else android.view.View.VISIBLE
        view?.setFixedTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, c.size.toFloat())
        view?.setBottomPaddingFraction(c.lift/350f)
        view?.setStyle(androidx.media3.ui.CaptionStyleCompat(if(c.yellow) android.graphics.Color.YELLOW else android.graphics.Color.WHITE,
            android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT, 1, android.graphics.Color.BLACK,
            if(c.mono) android.graphics.Typeface.MONOSPACE else android.graphics.Typeface.DEFAULT))
        if (engine is MpvController) {
            engine.captionStyle(c.size, c.lift, c.mono, c.yellow)
            engine.captionsVisible(!external)
        }
        onDispose { view?.visibility = android.view.View.VISIBLE; (engine as? MpvController)?.captionsVisible(true) }
    }
    if (!external) return
    val now = state.snapshot.positionMs
    val exo = engine.exo
    LaunchedEffect(exo, c.sync, c.link) {
        if (exo == null || !c.sync) return@LaunchedEffect
        val lines = c.cues
        val anchors = withContext(Dispatchers.Default) {
            lines.groupBy { normalizeCue(it.text) }.filterValues { it.size == 1 }
        }
        var last = ""
        val offsets = mutableListOf<Int>()
        while (isActive) {
            val text = normalizeCue(exo.currentCues.cues.firstOrNull()?.text?.toString().orEmpty())
            if (text.length >= 10 && text != last && exo.isPlaying) {
                anchors[text]?.singleOrNull()?.let {
                    val delta = exo.currentPosition - it.start
                    if (kotlin.math.abs(delta) < 60000) {
                        offsets.add(delta.toInt())
                        if (offsets.size > 5) offsets.removeAt(0)
                        val median = offsets.sorted()[offsets.size/2]
                        if (offsets.count { v -> kotlin.math.abs(v-median)<500 } >= 3) c.offset = median
                    }
                }
            }
            last = text
            delay(100)
        }
    }
    val at = now - c.offset
    val i = c.cues.binarySearchBy(at) { it.start }
    val cue = c.cues.getOrNull(if (i<0) -i-2 else i) ?: return
    if (at < cue.end) Text(cue.text, Modifier.align(Alignment.BottomCenter).padding(bottom = c.lift.dp)
        .background(Color.Black.copy(.64f)).padding(horizontal=8.dp), color = if(c.yellow) Color.Yellow else Color.White,
        fontFamily = if(c.mono) FontFamily.Monospace else outfit, textAlign = TextAlign.Center,
        fontSize = c.size.sp, lineHeight = (c.size+4).sp)
}

@Composable
internal fun CaptionOptions(c: CaptionState, state: TrailerPlaybackState, media: PlaybackInfo, dismiss: () -> Unit) {
    var embedded by remember { mutableStateOf(false) }
    if (embedded) {
        state.controller?.let { TrackPanel(it, PlaybackMenu.Captions) { c.reset(); dismiss() } }
        return
    }
    var message by remember { mutableStateOf("Loading subtitles…") }
    val scope = rememberCoroutineScope()
    var pending by remember { mutableStateOf<Job?>(null) }
    val links = remember { mutableStateListOf<CaptionLink>().apply { addAll(media.captions) } }
    LaunchedEffect(media) {
        val type = if (media.season < 0) "movie" else "series"
        val id = media.imdb.orEmpty()
        if (id.matches(Regex("tt[0-9]+"))) {
            val key = if (media.season < 0) id else id + ":" + media.season + ":" + media.episode
            val addons = readAddons(c.prefs.getString("stream-addons","[]") ?: "[]")
            coroutineScope {
                addons.filter { it.enabled && type in it.subtitleTypes && (it.subtitlePrefixes.isEmpty() ||
                    it.subtitlePrefixes.any { prefix -> id.startsWith(prefix) }) }.forEach { addon ->
                    launch {
                        try {
                            val endpoint = URI(addon.manifest).resolve("subtitles/$type/$key.json").toString()
                            for (link in captionLinks(addonRequest(endpoint))) {
                                if (links.none { it.url == link.url }) links.add(link.copy(label = link.label + " · " + addon.name))
                            }
                        } catch (e: CancellationException) { throw e } catch (_: Exception) { }
                    }
                }
            }
        }
        if (pending == null) message = if (links.isEmpty()) "No add-on subtitles available" else ""
    }
    LazyColumn {
        item {
            Option("Embedded tracks & Off", c.link == null) { embedded = true }
            Option("Yellow text", c.yellow) { c.yellow = !c.yellow; c.save() }
            Option("Monospace", c.mono) { c.mono = !c.mono; c.save() }
            Option("Size · " + c.size + " sp", false) { c.size = if(c.size >= 32) 16 else c.size+4; c.save() }
            Option("Bottom margin · " + c.lift, false) { c.lift = (c.lift+24)%120; c.save() }
            if (c.link != null) {
                if (state.controller?.exo != null) Option("Sync to matching embedded text", c.sync) { c.sync = !c.sync }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton({ c.sync = false; c.offset -= 250 }) { Text("−250 ms",color=sun) }
                    Text(c.offset.toString()+" ms")
                    TextButton({ c.sync = false; c.offset += 250 }) { Text("+250 ms",color=sun) }
                }
            }
            Text("Add-on subtitles", Modifier.padding(14.dp), color=muted)
            if(message.isNotEmpty()) Text(message, Modifier.padding(14.dp))
        }
        itemsIndexed(links) { i, link ->
            Option(link.label + " · " + (i+1), c.link == link) {
                pending?.cancel()
                pending = scope.launch {
                    message = "Loading…"
                    try {
                        c.cues = download(link)
                        c.link = link
                        c.offset = 0
                        dismiss()
                    } catch (e: CancellationException) { throw e } catch (_: Exception) {
                        message = "Could not load this track. Try an SRT or WebVTT track."
                    }
                }
            }
        }
    }
}
