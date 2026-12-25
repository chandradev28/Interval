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

internal suspend fun loadCaptions(link: CaptionLink): CaptionData = withContext(Dispatchers.IO) {
    // file: links are created by the private Downloads store. Add-ons only accept HTTPS.
    if (link.url.startsWith("file:")) {
        val file = java.io.File(URI(link.url))
        require(file.length() in 1..2_000_000L)
        return@withContext decodeCaptions(file.readText())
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
        decodeCaptions(body)
    } finally { c.disconnect() }
}

internal class CaptionState(val prefs: SharedPreferences) {
    var link by mutableStateOf<CaptionLink?>(null)
    var cues by mutableStateOf<List<LineCue>>(emptyList())
    var offset by mutableIntStateOf(0)
    var initialized = false
    var manual = false
    var script by mutableStateOf<String?>(null)
    var synced by mutableStateOf(false)
    var manualOffset by mutableStateOf(false)
    var size by mutableStateOf(prefs.getInt("captionSize", 20))
    var lift by mutableStateOf(prefs.getInt("captionLift", 24))
    var tone by mutableStateOf(prefs.getString("captionTone", if (prefs.getBoolean("captionYellow", false)) "Yellow" else "White") ?: "White")
    var bold by mutableStateOf(prefs.getBoolean("captionBold", false))
    var shadow by mutableStateOf(prefs.getBoolean("captionShadow", true))
    var opacity by mutableStateOf(prefs.getInt("captionOpacity", 50))
    var font by mutableStateOf(prefs.getString("captionFont", if (prefs.getBoolean("captionMono", false)) "Monospace" else "Interval") ?: "Interval")
    var background by mutableStateOf(prefs.getString("captionBackground", "Black") ?: "Black")
    var radius by mutableStateOf(prefs.getInt("captionRadius", 4))
    var textOpacity by mutableStateOf(prefs.getInt("captionTextOpacity", 100))
    var outline by mutableStateOf(prefs.getBoolean("captionOutline", false))
    var edge by mutableStateOf(prefs.getString("captionEdge", "Black") ?: "Black")
    var width by mutableStateOf(prefs.getInt("captionWidth", 2))
    var shadowOpacity by mutableStateOf(prefs.getInt("captionShadowOpacity", 85))
    var shadowSize by mutableStateOf(prefs.getInt("captionShadowSize", 4))
    var mode by mutableStateOf(prefs.getString("captionMode", "auto") ?: "auto")
    var language by mutableStateOf(prefs.getString("captionLanguage", "") ?: "")
    var secondary by mutableStateOf(prefs.getString("captionSecondary", "") ?: "")
    var forced by mutableStateOf(prefs.getBoolean("captionForced", false))
    var preferredOnly by mutableStateOf(prefs.getBoolean("captionPreferredOnly", false))
    var strip by mutableStateOf(prefs.getBoolean("captionStrip", false))
    var sync by mutableStateOf(prefs.getBoolean("captionSync", true))
    var thorough by mutableStateOf(prefs.getBoolean("captionThorough", true))
    var tolerance by mutableStateOf(prefs.getInt("captionTolerance", 300))
    var audioSync by mutableStateOf(prefs.getBoolean("captionAudioSync", false))
    var libass by mutableStateOf(prefs.getBoolean("captionLibass", true))
    var renderMode by mutableStateOf(prefs.getString("captionRenderMode", "Overlay") ?: "Overlay")
    var resolution by mutableStateOf(prefs.getInt("captionResolution", 100))
    val color get() = (captionColors[tone] ?: Color.White).copy(textOpacity / 100f)
    val bg get() = (captionColors[background] ?: Color.Black).copy(opacity / 100f)
    val stroke get() = captionColors[edge] ?: Color.Black
    val preferred get() = listOf(language, secondary).map {
        if (it == "device") java.util.Locale.getDefault().language else it
    }.filter { it.isNotBlank() }.distinct()
    fun visible(label: String?) = !preferredOnly || preferred.isEmpty() || preferred.any { languageMatches(it, label) }
    fun save() {
        prefs.edit()
            .putInt("captionSize", size)
            .putInt("captionLift", lift)
            .putString("captionTone", tone)
            .putBoolean("captionBold", bold)
            .putBoolean("captionShadow", shadow)
            .putInt("captionOpacity", opacity)
            .putString("captionFont", font)
            .putString("captionBackground", background)
            .putInt("captionRadius", radius)
            .putInt("captionTextOpacity", textOpacity)
            .putBoolean("captionOutline", outline)
            .putString("captionEdge", edge)
            .putInt("captionWidth", width)
            .putInt("captionShadowOpacity", shadowOpacity)
            .putInt("captionShadowSize", shadowSize)
            .putString("captionMode", mode)
            .putString("captionLanguage", language)
            .putString("captionSecondary", secondary)
            .putBoolean("captionForced", forced)
            .putBoolean("captionPreferredOnly", preferredOnly)
            .putBoolean("captionStrip", strip)
            .putBoolean("captionSync", sync)
            .putBoolean("captionThorough", thorough)
            .putInt("captionTolerance", tolerance)
            .putBoolean("captionAudioSync", audioSync)
            .putBoolean("captionLibass", libass)
            .putString("captionRenderMode", renderMode)
            .putInt("captionResolution", resolution)
            .apply()
    }
    fun restore() {
        size = 20
        lift = 24
        tone = "White"
        bold = false
        shadow = true
        opacity = 50
        font = "Interval"
        background = "Black"
        radius = 4
        textOpacity = 100
        outline = false
        edge = "Black"
        width = 2
        shadowOpacity = 85
        shadowSize = 4
        save()
    }
    fun reset() {
        link = null; cues = emptyList(); script = null; offset = 0; synced = false; manualOffset = false
    }
    fun use(track: CaptionLink, data: CaptionData) {
        reset()
        cues = data.lines
        script = data.script
        link = track
    }
}

private fun normalizeCue(text: String) = text.lowercase().filter { it.isLetterOrDigit() }

@Composable
internal fun BoxScope.CaptionOverlay(c: CaptionState, state: TrailerPlaybackState) {
    val engine = state.controller ?: return
    val view = engine.view?.subtitleView
    val external = c.link != null
    val exo = engine.exo
    val now = state.snapshot.positionMs
    val embedded = if (!external && exo != null) exo.currentCues.cues else emptyList()
    val useText = embedded.isNotEmpty() && embedded.all { it.text != null }
    DisposableEffect(view, external, useText) {
        view?.visibility = if (external || useText) android.view.View.INVISIBLE else android.view.View.VISIBLE
        onDispose { view?.visibility = android.view.View.VISIBLE }
    }
    if (engine is MpvController) {
        LaunchedEffect(engine, external, c.size, c.lift, c.font, c.color, c.bg, c.bold, c.shadow,
            c.shadowSize, c.shadowOpacity, c.outline, c.width, c.stroke, c.strip, c.libass) {
            engine.captionStyle(c.size, c.lift, c.font, c.color.toArgb(), c.bg.toArgb(), c.bold,
                if (c.shadow) c.shadowSize else 0, c.shadowOpacity, if (c.outline) c.width else 0,
                c.stroke.toArgb(), c.strip, c.libass)
            engine.captionsVisible(!external)
        }
    }
    val position = Modifier.align(Alignment.BottomCenter).padding(bottom = c.lift.dp)
    if (!external) {
        if (useText) SubtitleText(c, embedded.joinToString("\n") { it.text.toString() }, position)
        return
    }
    DisposableEffect(engine, c.sync, c.audioSync, c.manualOffset) {
        engine.activity?.enabled = c.sync && c.audioSync && !c.manualOffset
        onDispose { engine.activity?.enabled = false }
    }
    LaunchedEffect(exo, c.sync, c.link, c.thorough, c.tolerance, c.audioSync, c.manualOffset) {
        if (exo == null || !c.sync || c.manualOffset) return@LaunchedEffect
        val lines = c.cues
        val anchors = withContext(Dispatchers.Default) {
            lines.groupBy { normalizeCue(it.text) }.filterValues { it.size == 1 }
        }
        var last = ""
        val offsets = mutableListOf<Int>()
        var nextCheck = 0L
        var serial = state.seekSerial
        while (isActive) {
            if (serial != state.seekSerial) {
                serial = state.seekSerial
                offsets.clear()
                nextCheck = 0L
                last = ""
            }
            val text = normalizeCue(exo.currentCues.cues.firstOrNull()?.text?.toString().orEmpty())
            if (text.length >= 10 && text != last && exo.isPlaying) {
                anchors[text]?.singleOrNull()?.let {
                    val delta = exo.currentPosition - it.start
                    if (kotlin.math.abs(delta) < 60000) {
                        offsets.add(delta.toInt())
                        if (offsets.size > 7) offsets.removeAt(0)
                        confidentOffset(offsets, c.thorough, c.tolerance)?.let { shift ->
                            c.offset = shift
                            c.synced = true
                        }
                    }
                }
            }
            val current = exo.currentPosition
            if (c.audioSync && !c.synced && exo.isPlaying && current >= nextCheck) {
                nextCheck = current + 5000
                val activity = engine.activity?.snapshot().orEmpty()
                val starts = lines.filter { it.start in (current - 90000)..current }.map { it.start }
                matchAudio(starts, activity)?.let { shift ->
                    c.offset = if (kotlin.math.abs(shift) > c.tolerance) shift else 0
                    c.synced = true
                }
            }
            last = text
            delay(100)
        }
    }
    val at = now - c.offset
    val i = c.cues.binarySearchBy(at) { it.start }
    val cue = c.cues.getOrNull(if (i<0) -i-2 else i)
    val script = c.script
    val plain: @Composable () -> Unit = {
        if (cue != null && at < cue.end) SubtitleText(c, cue.text, position)
    }
    if (script != null && c.libass && !c.strip) {
        val size = exo?.videoSize
        val aspect = if (size != null && size.height > 0) size.width.toFloat()/size.height else 16f/9f
        ScriptLayer(c, script, at, aspect, plain)
    } else plain()
}

@Composable
internal fun CaptionOptions(c: CaptionState, state: TrailerPlaybackState, media: PlaybackInfo, dismiss: () -> Unit) {
    var settings by remember { mutableStateOf(false) }
    if (settings) {
        androidx.activity.compose.BackHandler { settings = false }
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Option("� Back to tracks", false) { settings = false }
            SubtitleSettings(c)
        }
        return
    }
    var embedded by remember { mutableStateOf(false) }
    if (embedded) {
        state.controller?.let { TrackPanel(it, PlaybackMenu.Captions, c) { c.manual = true; c.reset(); dismiss() } }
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
            Option("Subtitle settings", false) { settings = true }
            if (c.link != null) {
                if (c.synced && !c.manualOffset) Text("Auto synced", color = sun)
                if (c.manualOffset) Option("Reset timing", false) {
                    c.offset = 0; c.manualOffset = false; c.synced = false
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton({ c.manualOffset = true; c.offset -= 250 }) { Text("−250 ms",color=sun) }
                    Text(c.offset.toString()+" ms")
                    TextButton({ c.manualOffset = true; c.offset += 250 }) { Text("+250 ms",color=sun) }
                }
            }
            Text("Add-on subtitles", Modifier.padding(14.dp), color=muted)
            if(message.isNotEmpty()) Text(message, Modifier.padding(14.dp))
        }
        itemsIndexed(links.filter { c.visible(it.label) || it.url.startsWith("file:") }) { i, link ->
            Option(link.label + " · " + (i+1), c.link == link) {
                pending?.cancel()
                pending = scope.launch {
                    message = "Loading…"
                    try {
                        val lines = loadCaptions(link)
                        c.manual = true
                        c.use(link, lines)
                        dismiss()
                    } catch (e: CancellationException) { throw e } catch (_: Exception) {
                        message = "Could not load this track. Try an SRT, WebVTT or ASS track."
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
