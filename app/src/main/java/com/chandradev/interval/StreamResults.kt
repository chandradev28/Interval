package com.chandradev.interval

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import coil3.compose.AsyncImage
import com.nuvio.app.features.player.formatPlaybackTime
import kotlinx.coroutines.*

@Composable
internal fun StreamResults(title: Title, guide: Guide?, episode: EpisodeId?, tvdb: Int?,
    library: Library, onEpisode: (EpisodeId) -> Unit, close: () -> Unit, request: ResumeRequest? = null) {
    BackHandler(onBack = close)
    val context = LocalContext.current
    val accent = if (title.series) showColor else movieColor
    val imdb = title.facts.imdb
    val playbackKey = title.id + ":" + (episode?.key ?: "movie")
    val enabled = library.addons.filter { it.enabled }
    val plugins = library.plugins
    val providers = remember(enabled.map { it.copy(logo = null, logoChecked = false) }, plugins,
        imdb, title.tmdbId, episode, title.series) {
        streamQueries(enabled, plugins, title.series, imdb, title.tmdbId, episode)
    }
    val groups = remember(providers) { providers.groups() }
    var selected by remember(providers) { mutableStateOf<StreamAddon?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    var offlineRevision by remember { mutableIntStateOf(0) }
    val saved = savedVideos(playbackKey, offlineRevision)
    val offline = saved?.firstOrNull()
    var download by remember(playbackKey) { mutableStateOf<StreamChoice?>(null) }
    var resume by remember(playbackKey) { mutableLongStateOf(library.resumePoint(playbackKey)) }
    val retries = remember(providers, refresh) { mutableStateMapOf<StreamAddon, Int>() }
    val batches = rememberBatches(providers, refresh, retries)
    for ((addon, _) in providers) key(addon.manifest) {
        LaunchedEffect(addon.manifest) {
            if (!addon.logoChecked) {
                val updated = try { loadAddon(addon.manifest) }
                    catch (e: CancellationException) { throw e }
                    catch (_: Exception) { return@LaunchedEffect }
                library.updateAddons(library.addons.map {
                    if (it.manifest == addon.manifest) it.copy(logo = updated.logo, logoChecked = true, subtitleTypes = updated.subtitleTypes, subtitlePrefixes = updated.subtitlePrefixes) else it
                })
            }
        }
    }
    var autoSource by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(request?.source) }
    var exact by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(request?.stream) }
    var lastSource by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    val launch = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        library.continuing.refresh()
        result.data?.let { data ->
            val number = data.getIntExtra("episode", 0)
            if (number > 0 && data.getBooleanExtra("auto", false)) autoSource = data.getStringExtra("sourceId") ?: lastSource
            if (number > 0) onEpisode(EpisodeId(data.getIntExtra("season", 1), number))
        }
        resume = library.resumePoint(playbackKey)
        if (result.resultCode == android.app.Activity.RESULT_OK) {
            val progress = library.progress(title)
            if (episode == null && !title.series && !progress.watched)
                library.recordPlayback(title.id, progress.markAll(title.facts, true, today()))
            else if (episode != null && episode.key !in progress.episodes &&
                (episode.key in title.facts.episodes || episode.season == 0 && episode.number > 0))
                library.recordPlayback(title.id, progress.toggleEpisode(title.facts, episode.key, today()))
        }
    }
    var episodeOverview by remember(playbackKey) { mutableStateOf<String?>(null) }
    var episodeName by remember(playbackKey) { mutableStateOf<String?>(null) }
    var available by remember(playbackKey) { mutableStateOf(episode == null || resume > 0 || request?.stream != null) }
    var still by remember(playbackKey) { mutableStateOf<String?>(null) }
    val api = LocalConnections.current
    LaunchedEffect(playbackKey, api.revision, title.tmdbId, tvdb, refresh) {
        if (episode == null) return@LaunchedEffect
        for ((provider, id) in listOf(Provider.TMDB to title.tmdbId, Provider.TVDB to (title.facts.tvdbId ?: tvdb))) {
            if (id == null || !api.enabled(provider) || provider == Provider.TVDB && episode.season == 0) continue
            try {
                val row = api.season(provider, id, episode.season).optJSONObject(episode.number.toString()) ?: continue
                val air = row.text("date")?.let { runCatching { java.time.LocalDate.parse(it) }.getOrNull() }
                if (air != null && air.isAfter(java.time.LocalDate.now())) {
                    autoSource = null
                    return@LaunchedEffect
                }
                if (air != null) available = true
                episodeOverview = episodeOverview ?: row.text("overview")
                episodeName = episodeName ?: row.text("name")
                still = still ?: row.text("image")
                if (episodeName != null && still != null) break
            } catch (e: CancellationException) { throw e } catch (_: Exception) { continue }
        }
    }
    val name = listOfNotNull(title.name, episode?.key, episodeName).joinToString(" · ")
    download?.let { choice ->
        val tracks = remember(choice) { mutableStateListOf<CaptionLink>().apply { addAll(choice.subtitles) } }
        LaunchedEffect(choice, imdb) {
            addCaptionSources(library.addons, imdb, episode, tracks)
        }
        DownloadPrompt(name, playbackKey, choice, tracks, { download = null }, { offlineRevision++ })
    }
    val play: (StreamChoice, StreamAddon?) -> Unit = { stream, addon ->
        autoSource = null
        exact = null
        lastSource = if (addon == null) OFFLINE_SOURCE else sourceId(addon.manifest)
        launch.launch(StreamActivity.intent(context, name, playbackKey, stream)
            .putExtra("sourceId", if (addon == null) OFFLINE_SOURCE else sourceId(addon.manifest)).putExtra("streamId", stream.identity())
            .putExtra("imdb", imdb).putStringArrayListExtra("captions", ArrayList(stream.subtitles.map { it.encode() }))
            .putExtra("anime", title.facts.anime || title.genre.split(',').any { it.trim().equals("Anime", true) })
            .putExtra("title", title.name).putExtra("overview", (episodeOverview ?: title.overview).take(3000))
            .putExtra("provider", addon?.name ?: "Offline").putExtra("tmdb", title.tmdbId ?: 0)
            .putExtra("tvdb", title.facts.tvdbId ?: tvdb ?: 0).putExtra("backdrop", title.facts.backdrop)
            .putStringArrayListExtra("watched", ArrayList(library.progress(title).episodes))
            .putExtra("logo", guide?.logo ?: title.facts.logo)
            .putExtra("art", still ?: title.facts.backdrop ?: guide?.portrait ?: title.posterUrl)
            .putExtra("season", episode?.season ?: -1).putExtra("episode", episode?.number ?: 0)
            .putExtra("episodeName", episodeName).putExtra("seasons", title.facts.seasons.toIntArray())
            .putExtra("specials", guide?.specials?.count ?: 0).putExtra("reduceMotion", library.reduceMotion)
            .putExtra("detail", listOf(stream.name, stream.description).joinToString("\n")))
    }
    val local = offline?.file?.let { file ->
        StreamChoice(offline.entry.description, file.toURI().toString(), false, emptyMap(),
            subtitles = listOfNotNull(offline.caption))
    }
    LaunchedEffect(playbackKey, autoSource, batches.size, available, providers, saved) {
        val manifest = autoSource ?: return@LaunchedEffect
        if (saved == null) return@LaunchedEffect
        if (local != null) {
            play(local, null)
            return@LaunchedEffect
        }
        if (!available) return@LaunchedEffect
        val addon = providers.firstOrNull { sourceId(it.source.manifest) == manifest }?.source
        if (addon == null && imdb.isNullOrBlank()) return@LaunchedEffect
        if (addon == null) { autoSource = null; return@LaunchedEffect }
        val batch = batches[addon] ?: return@LaunchedEffect
        autoSource = null
        val match = exact
        exact = null
        batch.streams.firstOrNull { match == null || it.identity() == match }?.let { play(it, addon) }
    }
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val dock = rememberDockBackdrop(frosted = true)
    val ambient = rememberDockBackdrop()
    LaunchedEffect(playbackKey) { list.scrollToItem(0) }
    Surface(Modifier.fillMaxSize(), color = Color.Black, contentColor = Color.White) {
        ProvideTextStyle(LocalTextStyle.current.copy(fontFamily = outfit)) {
            Box(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxSize().dockSource(ambient)) {
                    AmbientArt(guide?.portrait ?: title.posterUrl.ifBlank { title.facts.backdrop.orEmpty() }, poster = true)
                    Box(Modifier.fillMaxSize().background(Color.Black.copy(.28f)))
                }
                CompositionLocalProvider(LocalGlassSource provides ambient, LocalPosterGlass provides true) {
                    LazyColumn(Modifier.fillMaxSize().dockSource(dock).navigationBarsPadding(),
                        state = list, contentPadding = PaddingValues(bottom = 40.dp)) {
                        item("cover") {
                            BoxWithConstraints(Modifier.fillMaxWidth().heightIn(min = 220.dp)) {
                                val art = still ?: title.facts.backdrop ?: guide?.portrait ?: title.posterUrl
                                AsyncImage(art, null, Modifier.matchParentSize().graphicsLayer {
                                    compositingStrategy = CompositingStrategy.Offscreen
                                }.drawWithContent {
                                    drawContent()
                                    drawRect(Brush.verticalGradient(.34f to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
                                }, contentScale = ContentScale.Crop)
                                Box(Modifier.matchParentSize().background(Brush.verticalGradient(
                                    0f to Color.Black.copy(.46f), .3f to Color.Transparent, 1f to Color.Transparent)))
                                val width = maxWidth.coerceAtMost(490.dp)
                                Column(Modifier.align(Alignment.BottomCenter).width(width).statusBarsPadding()
                                    .padding(start = 18.dp, end = 18.dp, top = width * .32f, bottom = 12.dp)) {
                                    if (episode != null) {
                                        Text("SEASON ${episode.season}   /   EPISODE ${episode.number}", fontSize = 12.sp,
                                            color = Color.White, letterSpacing = 1.sp, fontWeight = FontWeight.Bold)
                                        Text(episodeName ?: "Episode ${episode.number}", fontWeight = FontWeight.Bold,
                                            fontSize = 27.sp, lineHeight = 31.sp)
                                        Text(title.name, color = muted, fontSize = 16.sp)
                                    } else TitleLogo(title, width * .86f, guide?.logo)
                                }
                            }
                        }
                        if (offline != null) item("download") {
                            Box(Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
                                SavedRow(offline, null, { offlineRevision++ }, local?.let { choice -> { play(choice, null) } })
                            }
                        }
                        item("sources") {
                            Row(Modifier.padding(horizontal = 16.dp).fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text("Streams", fontWeight = FontWeight.SemiBold, fontSize = 23.sp)
                                    if (resume > 0) Text("Resume at " + formatPlaybackTime(resume), color = muted, fontSize = 14.sp)
                                }
                                if (providers.isNotEmpty()) IconButton({ refresh++ }, Modifier.glass(pill)) {
                                    Icon(Icons.Rounded.Refresh, "Refresh streams", tint = sun)
                                }
                            }
                            if (providers.isNotEmpty()) LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(listOf<StreamAddon?>(null) + groups.map { it.label }) { item ->
                                    val active = selected == item
                                    val tint by animateColorAsState(if (active) Color.White else Color.Black.copy(.22f), label = "Stream source")
                                    Text(item?.name ?: "All", Modifier.glass(pill, tint).clickable {
                                        selected = item
                                        scope.launch { list.scrollToItem(1) }
                                    }.padding(horizontal = 16.dp, vertical = 10.dp), fontSize = 15.sp,
                                        fontWeight = FontWeight.Medium, color = if (active) Color.Black else Color.White)
                                }
                            }
                        }
                        if (providers.isEmpty()) item {
                            Text(when {
                                enabled.isEmpty() && (!plugins.enabled || plugins.repos.isEmpty()) -> "Enable an add-on or plugin in Settings → Content and Discovery."
                                title.series && episode == null -> "No episodes have been listed for this series yet."
                                enabled.isNotEmpty() && imdb.isNullOrBlank() -> "Waiting for a matching IMDb ID. Check the title’s metadata connection if none appears."
                                else -> "No enabled sources support this title. Check your providers and title metadata."
                            }, Modifier.padding(18.dp), color = muted, lineHeight = 22.sp)
                        }
                        for ((index, group) in groups.withIndex()) {
                            if (selected != null && selected != group.label) continue
                            val choices = group.choices(batches)
                            val pending = group.sources.count { it !in batches }
                            val failed = group.sources.filter { batches[it]?.error != null }
                            item("group-$index") {
                                Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically) {
                                    Text(group.label.name, Modifier.weight(1f), fontSize = 18.sp, fontWeight = FontWeight.SemiBold,
                                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    if (pending > 0) CircularProgressIndicator(Modifier.size(18.dp), color = accent, strokeWidth = 2.dp)
                                    if (failed.isNotEmpty()) {
                                        val error = if (group.sources.size == 1) batches[failed.first()]?.error else "${failed.size} failed"
                                        TextButton({ failed.forEach { retries[it] = (retries[it] ?: 0) + 1 } }) {
                                            Text("$error · Retry", color = sun, fontSize = 13.sp)
                                        }
                                    } else if (pending == 0) {
                                        Text(if (choices.isEmpty()) "No playable sources" else choices.size.toString(), color = muted, fontSize = 13.sp)
                                    }
                                }
                            }
                            itemsIndexed(choices, key = { i, _ -> "stream-$index-$i" }) { _, (addon, choice) ->
                                val logo = addon.logo ?: enabled.firstOrNull { it.manifest == addon.manifest }?.logo
                                Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 5.dp)
                                    .glass(RoundedCornerShape(16.dp), Color.Black.copy(.29f))
                                    .clickable(onClickLabel = "Play stream") { play(choice, addon) }
                                    .padding(start = 15.dp, top = 14.dp, end = 10.dp, bottom = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f).padding(end = 8.dp)) {
                                        Text(choice.name, fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold)
                                        if (choice.description.isNotBlank()) Text(choice.description,
                                            Modifier.padding(top = 4.dp), color = Color.White.copy(.72f),
                                            fontSize = 14.sp, lineHeight = 20.sp)
                                    }
                                    Column(Modifier.width(69.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                        var failed by remember(logo) { mutableStateOf(false) }
                                        if (logo != null && !failed) AsyncImage(logo, null, Modifier.size(30.dp),
                                            contentScale = ContentScale.Fit, onError = { failed = true })
                                        else Icon(Icons.Rounded.Extension, null, Modifier.size(24.dp), tint = muted)
                                        Text(addon.name, Modifier.padding(top = 5.dp), color = muted, fontSize = 11.sp,
                                            lineHeight = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                                            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                                        if (saved?.isEmpty() == true && choice.downloadable()) {
                                            IconButton({ download = choice }) {
                                                Icon(Icons.Rounded.Download, "Download " + choice.name, tint = sun)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                IconButton(close, Modifier.statusBarsPadding().padding(start = 14.dp, top = 8.dp)
                    .size(44.dp).glass(pill, Color.Black.copy(.22f), source = dock)) {
                    Icon(Icons.Rounded.ArrowBack, "Back to details")
                }
            }
        }
    }
}
