package com.chandradev.interval

import android.content.SharedPreferences
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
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

internal suspend fun loadCaptions(link: CaptionLink): List<LineCue> = withContext(Dispatchers.IO) {
    // file: links are created by the private Downloads store. Add-ons only accept HTTPS.
    if (link.url.startsWith("file:")) {
        val file = java.io.File(URI(link.url))
        require(file.length() in 1..2_000_000L)
        return@withContext readCues(file.readText()).also { require(it.isNotEmpty()) }
    }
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
    var initialized = false
    var manual = false
    var tone by mutableStateOf(prefs.getString("captionTone", null) ?: if (prefs.getBoolean("captionYellow", false)) "Yellow" else "White")
    val color get() = captionColors[tone] ?: Color.White
    var bold by mutableStateOf(prefs.getBoolean("captionBold", false))
    var shadow by mutableStateOf(prefs.getBoolean("captionShadow", true))
    var opacity by mutableIntStateOf(prefs.getInt("captionOpacity", 50))
    var mode by mutableStateOf(prefs.getString("captionMode", "auto") ?: "auto")
    var language by mutableStateOf(prefs.getString("captionLanguage", "").orEmpty())
    var mono by mutableStateOf(prefs.getBoolean("captionMono",false))
    var lift by mutableIntStateOf(prefs.getInt("captionLift",24))
    fun save() { prefs.edit().putInt("captionSize",size).putInt("captionLift",lift)
        .putString("captionTone", tone).putBoolean("captionMono",mono).putBoolean("captionBold", bold)
        .putInt("captionOpacity", opacity).putBoolean("captionShadow", shadow)
        .putString("captionMode", mode).putString("captionLanguage", language).apply() }
    fun restore() {
        size = 20; lift = 24; mono = false; tone = "White"; bold = false; shadow = true; opacity = 50
        save()
    }
    fun reset() { link = null; cues = emptyList(); offset = 0 }
}

private fun normalizeCue(text: String) = text.lowercase().filter { it.isLetterOrDigit() }

@Composable
internal fun BoxScope.CaptionOverlay(c: CaptionState, state: TrailerPlaybackState) {
    val engine = state.controller ?: return
    val view = engine.view?.subtitleView
    val external = c.link != null
    DisposableEffect(engine, view, external, c.color, c.size, c.lift, c.mono, c.bold, c.opacity, c.shadow) {
        view?.setApplyEmbeddedStyles(false)
        view?.visibility = if (external) android.view.View.INVISIBLE else android.view.View.VISIBLE
        view?.setFixedTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, c.size.toFloat())
        view?.setBottomPaddingFraction(c.lift/350f)
        view?.setStyle(androidx.media3.ui.CaptionStyleCompat(c.color.toArgb(),
            Color.Black.copy(c.opacity / 100f).toArgb(), android.graphics.Color.TRANSPARENT,
            if (c.shadow) androidx.media3.ui.CaptionStyleCompat.EDGE_TYPE_DROP_SHADOW else 0, android.graphics.Color.BLACK,
            android.graphics.Typeface.create(if (c.mono) "monospace" else "sans-serif", if (c.bold) 1 else 0)))
        if (engine is MpvController) {
            engine.captionStyle(c.size, c.lift, c.mono, c.color.toArgb(), c.opacity, c.bold, c.shadow)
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
    if (at < cue.end) SubtitleText(c, cue.text, Modifier.align(Alignment.BottomCenter).padding(bottom = c.lift.dp))
}

@Composable
internal fun CaptionOptions(c: CaptionState, state: TrailerPlaybackState, media: PlaybackInfo, dismiss: () -> Unit) {
    var embedded by remember { mutableStateOf(false) }
    if (embedded) {
        state.controller?.let { TrackPanel(it, PlaybackMenu.Captions) { c.manual = true; c.reset(); dismiss() } }
        return
    }
    var message by remember { mutableStateOf("Loading subtitles…") }
    val scope = rememberCoroutineScope()
    var pending by remember { mutableStateOf<Job?>(null) }
    val links = remember { mutableStateListOf<CaptionLink>().apply { addAll(media.captions) } }
    LaunchedEffect(media) {
        val episode = if (media.season < 0) null else EpisodeId(media.season, media.episode)
        addCaptionSources(readAddons(c.prefs.getString("stream-addons","[]") ?: "[]"), media.imdb, episode, links)
        if (pending == null) message = if (links.isEmpty()) "No add-on subtitles available" else ""
    }
    LazyColumn {
        item {
            Option("Embedded tracks & Off", c.link == null) { embedded = true }
            Option("Color · " + c.tone, false) {
                val names = captionColors.keys.toList()
                c.tone = names[(names.indexOf(c.tone) + 1) % names.size]; c.save()
            }
            Option("Background · " + c.opacity + "%", false) { c.opacity = (c.opacity + 25) % 125; c.save() }
            Option("Bold", c.bold) { c.bold = !c.bold; c.save() }
            Option("Text shadow", c.shadow) { c.shadow = !c.shadow; c.save() }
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
                        c.cues = loadCaptions(link)
                        c.manual = true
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

internal suspend fun addCaptionSources(addons: List<StreamAddon>, imdb: String?, episode: EpisodeId?,
    links: MutableList<CaptionLink>) {
    if (imdb == null || !imdb.matches(Regex("tt[0-9]+"))) return
    val type = if (episode == null) "movie" else "series"
    val key = if (episode == null) imdb else imdb + ":" + episode.season + ":" + episode.number
    coroutineScope {
        addons.filter { it.enabled && type in it.subtitleTypes && (it.subtitlePrefixes.isEmpty() ||
            it.subtitlePrefixes.any { prefix -> imdb.startsWith(prefix) }) }.forEach { addon ->
            launch {
                try {
                    val endpoint = resourceUrl(addon.manifest, "subtitles/$type/$key.json")
                    for (link in captionLinks(addonRequest(endpoint))) {
                        if (links.none { it.url == link.url }) links.add(link.copy(label = link.label + " · " + addon.name))
                    }
                } catch (e: CancellationException) { throw e } catch (_: Exception) { }
            }
        }
    }
}
