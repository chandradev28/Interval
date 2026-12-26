package com.chandradev.interval

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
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
        SettingsHint("Use a trusted Nuvio or Stremio stream or subtitle manifest (HTTPS or stremio://). Enabled add-ons receive a title’s IMDb ID and episode number when you request streams or subtitles.")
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
                Row(Modifier.weight(1f).toggleable(item.enabled, enabled = !busy, role = Role.Switch) { enabled ->
                    library.updateAddons(rows.map { if (it == item) it.copy(enabled = enabled) else it })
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
                    catch (e: Exception) { error = addonError(e) + ". Check the configured manifest URL." }
                    finally { busy = false }
                }
            }, enabled = !busy && link.isNotBlank()) { Text(if (busy) "Checking…" else "Install") }
        })
    }
}
