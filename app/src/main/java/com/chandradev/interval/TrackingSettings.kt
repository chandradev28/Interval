package com.chandradev.interval

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import java.text.DateFormat
import java.util.Date

private enum class TrackingSheet(val title: String) {
    Library("Library Source"), Progress("Watch Progress"), Completion("Completion threshold"),
    Lists("Library list"), Activity("Sync activity")
}

private fun syncTime(time: Long) = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(time))

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TrackingSettings(library: Library) {
    val hub = library.tracking ?: return
    var expanded by rememberSaveable { mutableStateOf<Tracker?>(null) }
    var sheet by rememberSaveable { mutableStateOf<TrackingSheet?>(null) }
    val duration = if (library.reduceMotion) 0 else 180
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 36.dp)) {
        BigSettingsTitle("Tracking")
        Text("Accounts", Modifier.padding(start = 18.dp, top = 12.dp, bottom = 10.dp),
            fontSize = 17.sp, color = pageMuted, fontWeight = FontWeight.SemiBold)
        for (p in Tracker.entries) key(p) {
            AccountCard(p, hub, library, expanded == p, duration) { expanded = if (expanded == p) null else p }
            Spacer(Modifier.height(12.dp))
        }
        SettingsGroup("Sources") {
            TrackingChoice("Library Source", hub.library?.label ?: "Interval Library") { sheet = TrackingSheet.Library }
            val snapshot = hub.collection
            if (snapshot != null && snapshot.lists.isNotEmpty()) {
                SettingsDivider()
                TrackingChoice("Library list", snapshot.lists[snapshot.listId] ?: "Watchlist") { sheet = TrackingSheet.Lists }
            }
            SettingsDivider()
            TrackingChoice("Watch Progress", hub.progress?.label ?: "Interval Local") { sheet = TrackingSheet.Progress }
        }
        SettingsHint(if (hub.privacy) "Private mode is on. Interval uses local data and pauses external sync."
            else "The library source controls where you save titles. Watch Progress controls resume and Continue Watching. Playback is shared with every account that has automatic scrobbling on.")
        SettingsGroup("Playback and privacy") {
            TrackingSwitch("Private mode", hub.privacy, duration, hub::privateMode)
            SettingsDivider()
            TrackingChoice("Completion threshold", if (hub.threshold == 90) "90% or credits" else "${hub.threshold}%") {
                sheet = TrackingSheet.Completion
            }
            SettingsDivider()
            TrackingChoice("Sync activity", "${hub.pending.values.sum()} pending") { sheet = TrackingSheet.Activity }
        }
        SettingsHint("Offline changes are queued for the connected account. External players must report playback results to update progress.")
    }
    sheet?.let { current ->
        val close = { sheet = null }
        ModalBottomSheet(onDismissRequest = close, containerColor = cardColor, contentColor = pageText,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            ProvideTextStyle(LocalTextStyle.current.copy(fontFamily = outfit)) {
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                    .padding(horizontal = 22.dp).padding(bottom = 24.dp)) {
                    Text(current.title, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                    when (current) {
                        TrackingSheet.Library, TrackingSheet.Progress -> {
                            val resume = current == TrackingSheet.Progress
                            val selected = if (resume) hub.progress else hub.library
                            val info = if (resume) "Choose where Interval reads resume positions and Continue Watching."
                                else "Choose where Interval reads and saves your library."
                            Text("$info Scrobbling stays active for each enabled account.", Modifier.padding(vertical = 12.dp),
                                fontSize = 15.sp, color = pageMuted, lineHeight = 21.sp)
                            TrackingChoice(if (resume) "Interval Local" else "Interval Library",
                                if (resume) "Resume from progress saved on this device." else "Keep saved titles on this device.",
                                selected == null) { hub.select(resume, null); close() }
                            for (p in Tracker.entries) {
                                SettingsDivider(0)
                                val reason = when {
                                    p !in hub.accounts -> "Connect ${p.label} first."
                                    hub.snapshot(p) == null -> "Finish the first sync to select this account."
                                    !resume && !hub.enabled(p, TrackOption.Lists) -> "Enable watchlist sync first."
                                    else -> null
                                }
                                val description = if (resume) "Use ${p.label} playback progress and watched history." else when (p) {
                                    Tracker.Trakt -> "Use your Trakt watchlist or a personal list."
                                    Tracker.Simkl -> "Use your plan-to-watch and status lists."
                                    Tracker.Mdb -> "Use your watchlist or a static movie and show list."
                                }
                                TrackingChoice(p.label, reason ?: description, selected == p, reason == null) {
                                    hub.select(resume, p); close()
                                }
                            }
                        }
                        TrackingSheet.Completion -> for (number in listOf(70, 80, 85, 90, 95, 100)) {
                            TrackingChoice(if (number == 90) "90% or credits" else "$number%", "", hub.threshold == number) {
                                hub.completion(number); close()
                            }
                        }
                        TrackingSheet.Lists -> hub.collection?.let { data ->
                            for ((id, label) in mapOf(0L to "Watchlist") + data.lists) {
                                TrackingChoice(label, "", data.listId == id, hub.library?.let { hub.busy[it] } != true) {
                                    hub.library?.let { hub.sync(it, id) }; close()
                                }
                            }
                        }
                        TrackingSheet.Activity -> {
                            if (hub.log.isEmpty()) Text("No sync activity yet.", Modifier.padding(vertical = 20.dp), color = pageMuted)
                            for (line in hub.log) Column(Modifier.padding(vertical = 10.dp)) {
                                Text(line.substringAfter('|'), fontSize = 15.sp)
                                line.substringBefore('|').toLongOrNull()?.let { Text(syncTime(it), color = pageMuted, fontSize = 13.sp) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TrackingChoice(label: String, detail: String, checked: Boolean? = null,
    enabled: Boolean = true, action: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(enabled = enabled, role = Role.Button, onClick = action)
        .padding(horizontal = if (checked == null) 19.dp else 0.dp, vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, color = if (enabled) pageText else pageMuted, fontSize = 16.sp)
            if (detail.isNotEmpty()) Text(detail, Modifier.padding(top = 3.dp), fontSize = 14.sp,
                lineHeight = 19.sp, color = pageMuted.copy(alpha = if (enabled) 1f else .67f))
        }
        if (checked == null || checked) Icon(if (checked == null) Icons.Rounded.ChevronRight else Icons.Rounded.Check,
            if (checked == true) "Selected" else null, Modifier.size(23.dp), tint = if (checked == true) accentText else pageMuted)
    }
}

@Composable
private fun TrackingSwitch(label: String, active: Boolean, duration: Int, set: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().toggleable(active, role = Role.Switch, onValueChange = set)
        .padding(horizontal = 18.dp, vertical = 13.dp), horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), fontSize = 16.sp, lineHeight = 20.sp)
        PreferenceSwitch(active, duration)
    }
}

@Composable
private fun AccountCard(p: Tracker, hub: TrackingStore, library: Library, open: Boolean, duration: Int, toggle: () -> Unit) {
    val account = hub.accounts[p]
    val busy = hub.busy[p] == true
    val tint = when (p) {
        Tracker.Trakt -> listOf(Color(0xff84208b), Color(0xffd41858), Color(0xfff52122))
        Tracker.Simkl -> listOf(Color(0xff080809), Color(0xff29292b), Color(0xff101012))
        Tracker.Mdb -> listOf(Color(0xff153d68), Color(0xff25639d), Color(0xff14365a))
    }
    var confirm by remember { mutableStateOf(false) }
    var importing by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(26.dp)
    Column(Modifier.fillMaxWidth().actionSurface(shape, cardColor)) {
        Box(Modifier.fillMaxWidth().heightIn(min = 100.dp).clip(shape).background(Brush.horizontalGradient(tint))
            .border(1.dp, Color.White.copy(.13f), shape).clickable(role = Role.Button, onClick = toggle),
            contentAlignment = Alignment.CenterStart) {
            Text(p.label.take(1).uppercase(), Modifier.align(Alignment.CenterEnd).padding(end = 44.dp),
                fontWeight = FontWeight.Black, fontSize = 78.sp, color = Color.White.copy(.065f))
            Row(Modifier.fillMaxWidth().padding(horizontal = 19.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(if (p == Tracker.Trakt) "trakt" else p.label, color = Color.White,
                        fontWeight = FontWeight.Bold, fontSize = if (p == Tracker.Trakt) 32.sp else 24.sp)
                    Text(account?.name ?: if (busy) "Connecting…" else "Not connected",
                        fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = Color.White.copy(.82f))
                }
                account?.photo?.let { AsyncImage(it, null, Modifier.padding(end = 8.dp).size(34.dp).clip(CircleShape)) }
                if (busy) CircularProgressIndicator(Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
                Icon(if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, if (open) "Collapse" else "Expand",
                    Modifier.size(25.dp), tint = Color.White)
            }
        }
        AnimatedVisibility(open, enter = expandVertically(tween(duration)), exit = shrinkVertically(tween(duration))) {
            Column(Modifier.padding(vertical = 8.dp)) {
                if (account == null) LinkAccount(p, hub)
                else {
                    Text(if (account.lastSync == 0L) "Waiting for first sync" else "Last synced ${syncTime(account.lastSync)}",
                        Modifier.padding(horizontal = 18.dp, vertical = 9.dp), fontSize = 14.sp, color = pageMuted)
                    for (option in TrackOption.entries) {
                        TrackingSwitch(option.label, hub.enabled(p, option), duration) { hub.change(p, option, it) }
                    }
                    SettingsDivider()
                    TrackingChoice("Import watched history", "Merge completed movies and episodes into Interval Local.",
                        enabled = hub.snapshot(p) != null && !busy && !hub.privacy) { importing = true }
                    Row(Modifier.fillMaxWidth().padding(horizontal = 15.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        GlassButton({ hub.sync(p) }, enabled = !busy && !hub.privacy) { Text("Sync now") }
                        TextButton({ confirm = true }) { Text("Disconnect", color = Color(0xfffa526a), fontFamily = outfit) }
                    }
                }
                hub.messages[p]?.let { Text(it, Modifier.padding(horizontal = 18.dp, vertical = 8.dp), color = pageMuted, fontSize = 14.sp) }
            }
        }
    }
    if (confirm) ActionSheet({ confirm = false }, { Text("Disconnect ${p.label}?") },
        { Text("Remove this connection and its pending changes. Interval’s local data stays on this device.") },
        { TextButton({ confirm = false; hub.disconnect(p) }) { Text("Disconnect") } },
        { TextButton({ confirm = false }) { Text("Cancel") } })
    if (importing) ActionSheet({ importing = false }, { Text("Import history?") },
        { Text("Copy watched dates into Interval. Existing history stays intact. This won’t add Library titles or estimate watch time.") },
        { TextButton({ importing = false; hub.snapshot(p)?.let {
            library.importHistory(it)
            hub.messages[p] = "Imported history for ${it.records.values.count { row -> row.history.isNotEmpty() }} titles."
        } }) { Text("Import") } },
        { TextButton({ importing = false }) { Text("Cancel") } })
}

@Composable
private fun LinkAccount(p: Tracker, hub: TrackingStore) {
    var client by remember { mutableStateOf("") }
    var secret by remember { mutableStateOf("") }
    val focus = LocalFocusManager.current
    val context = LocalContext.current
    val session = hub.links[p]
    var browserError by remember { mutableStateOf(false) }
    fun visit(url: String) {
        browserError = runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }.isFailure
    }
    Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (hub.busy[p] == true) {
            if (session != null) {
                Text("Approve Interval in your browser with this code.", color = pageMuted)
                SelectionContainer { Text(session.display, fontSize = 26.sp, fontWeight = FontWeight.Bold, color = accentText) }
                GlassButton({ visit(session.url) }) { Text("Open ${p.label}") }
            } else Text("Requesting a sign-in code…", color = pageMuted)
            TextButton({ hub.cancel(p) }) { Text("Cancel") }
        } else {
            Text("Use a registered ${p.label} application. Approve access in your browser to sync lists, ratings and playback.",
                fontSize = 14.sp, lineHeight = 19.sp, color = pageMuted)
            Text("Application settings", Modifier.clickable { visit(p.developer) }.padding(vertical = 5.dp), color = accentText)
            OutlinedTextField(client, { client = it.trim() }, Modifier.fillMaxWidth(), singleLine = true,
                shape = RoundedCornerShape(16.dp), label = { Text("Client ID") })
            if (p == Tracker.Trakt) OutlinedTextField(secret, { secret = it.trim() }, Modifier.fillMaxWidth(),
                singleLine = true, shape = RoundedCornerShape(16.dp), label = { Text("Client secret") },
                visualTransformation = PasswordVisualTransformation())
            GlassButton({ focus.clearFocus(); hub.connect(p, client, secret); secret = "" },
                enabled = !hub.privacy && client.isNotBlank() && (p != Tracker.Trakt || secret.isNotBlank())) {
                Text("Connect ${p.label}")
            }
        }
        if (browserError) Text("No browser available.", color = pageMuted)
    }
}

@Composable
internal fun TrackingRemoval(hub: TrackingStore) {
    val title = hub.confirmRemove ?: return
    val close = { hub.confirmRemove = null }
    ActionSheet(close, { Text("Remove from SIMKL?") },
        { Text("SIMKL also removes the watched history for ${title.name}. Interval’s local history stays on this device.") },
        { TextButton({ close(); if (hub.library == Tracker.Simkl) hub.membership(title, null, confirmed = true) }) { Text("Remove") } },
        { TextButton(close) { Text("Cancel") } })
}
