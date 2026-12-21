package com.chandradev.interval

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.nuvio.app.features.player.formatPlaybackTime
import kotlinx.coroutines.*

@Composable
internal fun AddonSettings(library: Library) {
    var adding by remember { mutableStateOf(false) }
    var remove by remember { mutableStateOf<StreamAddon?>(null) }
    val scroll = rememberScrollState()
    var top by remember { mutableFloatStateOf(0f) }
    val rows = library.addons
    Column(Modifier.fillMaxSize().onGloballyPositioned { top = it.positionInRoot().y }
        .verticalScroll(scroll).padding(horizontal = 16.dp).padding(bottom = 32.dp)) {
        SettingsGroup("Streaming") {
            SettingsLink(Icons.Rounded.AddCircleOutline, "Add an add-on", accentText, last = true) { adding = true }
        }
        SettingsHint("Use a trusted Nuvio or Stremio stream manifest (HTTPS or stremio://). Enabled add-ons receive a title’s IMDb ID and episode number when you request streams.")
        if (rows.isNotEmpty()) {
            SortableRows("Installed add-ons", rows, scroll, top, library, { it.name }, { accentText },
                { item, delta ->
                    val list = library.addons.toMutableList()
                    val start = list.indexOf(item)
                    if (start >= 0 && start + delta in list.indices) {
                        list.add(start + delta, list.removeAt(start))
                        library.updateAddons(list)
                    }
                }) { item, busy, duration, tint ->
                IconButton({ remove = item }, enabled = !busy) {
                    Icon(Icons.Rounded.RemoveCircleOutline, "Remove " + item.name, tint = showColor)
                }
                Row(Modifier.weight(1f).clickable(enabled = !busy) {
                    library.updateAddons(rows.map { if (it == item) it.copy(enabled = !it.enabled) else it })
                }.padding(vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(end = 6.dp)) {
                        Text(item.name, fontSize = 17.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(item.host, color = pageMuted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    PreferenceSwitch(item.enabled, duration, tint)
                }
            }
            SettingsHint("Drag the handles to change the order of sources on movies and episodes.")
        }
    }
    remove?.let { item ->
        ActionSheet({ remove = null }, { Text("Remove add-on?") }, { Text(item.name) }, {
            TextButton({ library.updateAddons(rows - item); remove = null }) { Text("Remove", color = showColor) }
        })
    }
    if (adding) {
        val scope = rememberCoroutineScope()
        var link by remember { mutableStateOf("") }
        var busy by remember { mutableStateOf(false) }
        var error by remember { mutableStateOf<String?>(null) }
        ActionSheet({ adding = false }, { Text("Add an add-on") }, {
            OutlinedTextField(link, { link = it; error = null }, enabled = !busy, singleLine = true,
                modifier = Modifier.fillMaxWidth(), visualTransformation = PasswordVisualTransformation(),
                label = { Text("Manifest URL") }, placeholder = { Text("https://…/manifest.json") })
            error?.let { Text(it, color = showColor, modifier = Modifier.padding(top = 10.dp)) }
        }, {
            GlassButton({
                busy = true
                scope.launch {
                    try {
                        val addon = loadAddon(link)
                        if (rows.any { it.manifest == addon.manifest }) error = "Already installed."
                        else { library.updateAddons(library.addons + addon); adding = false }
                    } catch (e: CancellationException) { throw e }
                    catch (_: Exception) { error = "Check the HTTPS manifest URL and movie or series stream support." }
                    finally { busy = false }
                }
            }, enabled = !busy && link.isNotBlank()) { Text(if (busy) "Checking…" else "Install") }
        })
    }
}

@Composable
internal fun StreamButton(title: Title, episode: EpisodeId?, library: Library) {
    val addons = library.addons
    if (addons.none { it.enabled }) return
    val imdb = title.facts.imdb ?: return
    val endpoints = remember(addons, imdb, episode) {
        addons.filter { it.enabled }.mapNotNull { addon ->
            addon.endpoint(title.series, imdb, episode)?.let { addon to it }
        }
    }
    if (endpoints.isEmpty()) return
    val key = title.id + ":" + (episode?.key ?: "movie")
    var resume by remember(key) { mutableLongStateOf(library.resumePoint(key)) }
    var open by remember(key) { mutableStateOf(false) }
    val context = LocalContext.current
    val launch = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        resume = library.resumePoint(key)
        if (result.resultCode == android.app.Activity.RESULT_OK) {
            val progress = library.progress(title)
            if (episode == null && !progress.watched) library.record(title.id, progress.markAll(title.facts, true, today()))
            else if (episode != null && episode.key !in progress.episodes &&
                (episode.key in title.facts.episodes || episode.season == 0 && episode.number > 0)) {
                library.record(title.id, progress.toggleEpisode(title.facts, episode.key, today()))
            }
        }
    }
    TextButton({ open = true }) {
        Icon(Icons.Rounded.PlayArrow, null, tint = sun)
        Text(if (resume > 0) "Resume " + formatPlaybackTime(resume) else "Play", color = sun, fontFamily = outfit)
    }
    if (!open) return
    ActionSheet({ open = false }, { Text(title.name + (episode?.let { " · " + it.key } ?: "")) }, {
        for ((addon, url) in endpoints) key(url) {
            var retry by remember { mutableIntStateOf(0) }
            var choices by remember { mutableStateOf<List<StreamChoice>?>(null) }
            var failed by remember { mutableStateOf(false) }
            LaunchedEffect(retry) {
                failed = false
                try { choices = loadStreams(url) }
                catch (e: CancellationException) { throw e }
                catch (_: Exception) { failed = true }
            }
            Text(addon.name, color = sun, fontFamily = outfit, modifier = Modifier.padding(top = 14.dp))
            when {
                failed -> TextButton({ retry++ }) { Text("Couldn’t load streams · Retry") }
                choices == null -> LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 10.dp))
                choices.isNullOrEmpty() -> Text("No supported streams", color = muted)
                else -> choices.orEmpty().forEach { stream ->
                    Row(Modifier.fillMaxWidth().clickable {
                        open = false
                        if (stream.youtube) context.startActivity(TrailerActivity.intentFor(context, stream.url, title.name))
                        else launch.launch(StreamActivity.intent(context, title.name, key, stream))
                    }.padding(vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(stream.name, Modifier.weight(1f), fontFamily = outfit, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        Icon(Icons.Rounded.PlayArrow, "Play", tint = sun)
                    }
                    HorizontalDivider(color = muted.copy(.14f))
                }
            }
        }
    }, confirmButton = {})
}
