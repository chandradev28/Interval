package com.chandradev.interval

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
private fun PluginToggle(label: String, detail: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().toggleable(checked, role = Role.Switch, onValueChange = onChange)
        .padding(horizontal = 19.dp, vertical = 15.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(13.dp)) {
        Column(Modifier.weight(1f)) {
            Text(label, fontSize = 16.sp, lineHeight = 21.sp)
            Text(detail, Modifier.padding(top = 3.dp), color = pageMuted, fontSize = 14.sp, lineHeight = 18.sp)
        }
        PreferenceSwitch(checked, 180)
    }
}

@Composable
internal fun PluginSettings(library: Library) {
    val state = library.plugins
    val repos = state.repos
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    val repo = repos.find { it.url == selected } ?: repos.firstOrNull()
    var query by remember(repo?.url) { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var removing by remember { mutableStateOf<PluginRepo?>(null) }
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    fun install(link: String, refresh: Boolean) {
        if (busy) return
        focus.clearFocus()
        error = null
        busy = true
        scope.launch {
            try {
                val target = pluginUrl(link)
                if (!refresh && repos.any { it.url == target }) {
                    selected = target
                    error = "Already installed. Select refresh to update this repository."
                    return@launch
                }
                val next = loadPluginRepo(target)
                library.updatePlugins(library.plugins.install(next))
                selected = next.url
                if (!refresh) url = ""
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = when (e) {
                    is java.io.IOException -> addonError(e) + ". Check the repository URL and try again."
                    else -> "Use an HTTPS plugin manifest with Android sources."
                }
            } finally {
                busy = false
            }
        }
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 38.dp)) {
        item {
            SettingsGroup("Overview") {
                Row(Modifier.padding(start = 18.dp, top = 16.dp, end = 18.dp),
                    horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    val total = repos.sumOf { it.sources.size }
                    val live = if (state.enabled) repos.filter { it.enabled }.sumOf { r -> r.sources.count(r::active) } else 0
                    listOf("${repos.size} repos", "$total sources", if (state.enabled) "$live active" else "Disabled").forEach {
                        Text(it, Modifier.background(pageText.copy(.07f), pill).padding(horizontal = 10.dp, vertical = 6.dp),
                            color = pageMuted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                PluginToggle("Enable plugin providers globally", "Include enabled sources in stream searches.", state.enabled) {
                    library.updatePlugins(state.copy(enabled = it))
                }
                SettingsDivider()
                PluginToggle("Group plugin providers by repository", "Show one group per repository in Streams and the player.", state.grouped) {
                    library.updatePlugins(state.copy(grouped = it))
                }
            }
        }
        item {
            SettingsGroup("Add Repository") {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(url, { url = it; error = null }, Modifier.fillMaxWidth(), enabled = !busy,
                        placeholder = { Text("Plugin manifest URL") }, singleLine = true,
                        shape = RoundedCornerShape(16.dp), visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
                    Button({ install(url, false) }, enabled = url.isNotBlank() && !busy,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = sun, contentColor = androidx.compose.ui.graphics.Color.Black)) {
                        Text(if (busy) "Checking repository…" else "Install Plugin Repository", fontWeight = FontWeight.SemiBold)
                    }
                    error?.let { Text(it, color = showColor, fontSize = 14.sp) }
                }
            }
            SettingsHint("Only install repositories you trust. Enabled sources run scripts and can send title and episode IDs to third-party sites.")
        }
        if (repo == null) {
            item { SettingsGroup("Installed Repositories") { SettingsHint("No plugin repositories installed.") } }
        } else {
            item {
                SettingsGroup("Installed Repositories") {
                    RepositoryPicker(repo, repos, !busy) { selected = it.url; error = null }
                    SettingsDivider()
                    PluginToggle("Enable repository", "Version ${repo.version}  ·  ${repo.sources.count(repo::active)} of ${repo.sources.size} sources selected", repo.enabled) {
                        library.updatePlugins(state.update(repo.copy(enabled = it)))
                    }
                    SettingsDivider()
                    Row(Modifier.padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(repo.host, Modifier.weight(1f).padding(start = 6.dp), fontSize = 14.sp, color = pageMuted,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        IconButton({ install(repo.url, true) }, enabled = !busy) {
                            Icon(Icons.Rounded.Refresh, "Refresh repository", tint = accentText)
                        }
                        IconButton({ removing = repo }, enabled = !busy) {
                            Icon(Icons.Rounded.DeleteOutline, "Remove repository", tint = showColor)
                        }
                    }
                }
                if (!state.enabled || !repo.enabled) SettingsHint(
                    if (!state.enabled) "Plugin searches are off globally. Your source choices are saved."
                    else "This repository is off. Your source choices are saved.")
            }
            val matches = repo.sources.filter { it.name.contains(query.trim(), ignoreCase = true) }
            item {
                Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Sources", Modifier.weight(1f).padding(vertical = 10.dp),
                        color = pageMuted, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    if (matches.any { it.available }) {
                        val enable = matches.none(repo::active)
                        TextButton({ library.updatePlugins(state.update(repo.select(matches, enable))) }) {
                            val scopeLabel = if (query.isBlank()) "all" else "matches"
                            Text(if (enable) "Enable $scopeLabel" else "Disable $scopeLabel", color = accentText)
                        }
                    }
                }
                if (repo.sources.size > 6) {
                    OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().padding(bottom = 10.dp),
                        placeholder = { Text("Search sources") }, singleLine = true, shape = pill,
                        leadingIcon = { Icon(Icons.Rounded.Search, null) },
                        trailingIcon = { if (query.isNotEmpty()) IconButton({ query = "" }) { Icon(Icons.Rounded.Close, "Clear search") } })
                }
            }
            if (matches.isEmpty()) item { SettingsHint("No matching sources.") }
            itemsIndexed(matches, key = { _, source -> source.id }) { index, source ->
                Column(Modifier.groupRow(index, matches.size)) {
                    if (source.available) Preference(source.name, repo.active(source)) {
                        library.updatePlugins(state.update(repo.toggle(source)))
                    } else Text(source.name + " · Disabled by provider", Modifier.padding(20.dp), color = pageMuted)
                    if (index < matches.lastIndex) SettingsDivider()
                }
            }
        }
    }
    removing?.let { item ->
        ActionSheet({ removing = null }, { Text("Remove repository?") },
            { Text("Remove ${item.name} and its ${item.sources.size} sources?") }, {
                TextButton({
                    library.updatePlugins(state.copy(repos = repos.filterNot { it.url == item.url }))
                    selected = null
                    removing = null
                    error = null
                }) { Text("Remove", color = showColor) }
            })
    }
}

@Composable
private fun RepositoryPicker(repo: PluginRepo, repos: List<PluginRepo>, enabled: Boolean, pick: (PluginRepo) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        Row(Modifier.fillMaxWidth().clickable(enabled = enabled, role = Role.Button) { expanded = true }
            .padding(horizontal = 20.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(repo.name, Modifier.weight(1f), fontSize = 19.sp, fontWeight = FontWeight.SemiBold,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            Icon(Icons.Rounded.ExpandMore, "Choose repository", tint = accentText)
        }
        DropdownMenu(expanded, { expanded = false }, modifier = Modifier.heightIn(max = 350.dp),
            shape = RoundedCornerShape(21.dp), containerColor = cardColor) {
            repos.forEach { entry ->
                DropdownMenuItem(text = {
                    Column {
                        Text(entry.name, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(entry.host + " · " + entry.sources.size + " sources", fontSize = 12.sp, color = pageMuted)
                    }
                }, trailingIcon = { if (entry.url == repo.url) Icon(Icons.Rounded.Check, null, tint = accentText) },
                    onClick = { expanded = false; pick(entry) })
            }
        }
    }
}
