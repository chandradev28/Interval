package com.chandradev.interval

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.*

private enum class StreamDialog(val title: String) {
    Position("Badge position"), Packs("Fusion badge URLs"), Player("Player badges"), Background("Background")
}

@Composable
internal fun StreamSettings(reduceMotion: Boolean) {
    val layout = rememberStreamLayout() ?: return
    var sheet by rememberSaveable { mutableStateOf<StreamDialog?>(null) }
    val active = layout.activePack
    val duration = if (reduceMotion) 0 else 180
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())
        .padding(horizontal = 16.dp).padding(bottom = 28.dp)) {
        BigSettingsTitle("Streams")
        SettingsGroup("Badges") {
            StreamPreference("Size badges", "Show file sizes in stream results and the player’s Sources panel.",
                layout.showSize, duration) { StreamLayouts.save(layout.copy(showSize = !layout.showSize)) }
            SettingsDivider()
            StreamPreference("Badge position", layout.position.name) { sheet = StreamDialog.Position }
            SettingsDivider()
            StreamPreference("Fusion badge URLs", "${layout.packs.size}/$FUSION_LIMIT URLs, ${active?.enabled?.size ?: 0} active Fusion badges") {
                sheet = StreamDialog.Packs
            }
            SettingsDivider()
            StreamPreference("Show in player", if (active == null) "Import a badge pack to show video and audio badges under the player title."
                else "Show badges for the current video and audio under the player title.",
                layout.showInPlayer, duration, active != null) {
                StreamLayouts.save(layout.copy(showInPlayer = !layout.showInPlayer))
            }
            if (layout.showInPlayer) {
                SettingsDivider()
                StreamPreference("Player badges", layout.playerUrl?.let { layout.playerPack?.label } ?: "Same as stream badges") {
                    sheet = StreamDialog.Player
                }
            }
        }
        SettingsGroup("Display") {
            StreamPreference("Background", layout.background.name) { sheet = StreamDialog.Background }
            SettingsDivider()
            StreamPreference("Add-on logo", "Show the provider logo and name on add-on and plugin results.",
                layout.showLogo, duration) { StreamLayouts.save(layout.copy(showLogo = !layout.showLogo)) }
        }
    }
    sheet?.let { panel ->
        if (panel == StreamDialog.Packs) PackManager(layout) { sheet = null }
        else BadgeDialog(panel.title, "Cancel", { sheet = null }) {
            fun choose(next: StreamLayout) {
                StreamLayouts.save(next)
                sheet = null
            }
            when (panel) {
                StreamDialog.Position -> {
                    SettingsHint("Choose where badges appear on stream cards.")
                    BadgePosition.entries.forEach {
                        SettingsOption(it.name, layout.position == it) { choose(layout.copy(position = it)) }
                    }
                }
                StreamDialog.Player -> {
                    SettingsOption("Same as stream badges", layout.playerUrl == null) { choose(layout.copy(playerUrl = null)) }
                    layout.packs.forEach {
                        SettingsOption(it.label, layout.playerUrl == it.url) { choose(layout.copy(playerUrl = it.url)) }
                    }
                }
                StreamDialog.Background -> {
                    SettingsHint("Cinematic uses the title artwork behind the stream list.")
                    StreamBackground.entries.forEach {
                        SettingsOption(it.name, layout.background == it) { choose(layout.copy(background = it)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun StreamPreference(title: String, detail: String, checked: Boolean? = null, duration: Int = 180,
    enabled: Boolean = true, action: () -> Unit) {
    val input = if (checked == null) Modifier.clickable(role = Role.Button, onClick = action)
        else Modifier.toggleable(checked, enabled, role = Role.Switch) { action() }
    Row(Modifier.fillMaxWidth().then(input).padding(horizontal = 19.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 16.sp, lineHeight = 21.sp, color = if (enabled) pageText else pageMuted)
            Text(detail, Modifier.padding(top = 3.dp), color = pageMuted, fontSize = 14.sp,
                lineHeight = 19.sp, maxLines = 4, overflow = TextOverflow.Ellipsis)
        }
        if (checked != null) PreferenceSwitch(checked, duration)
        else Icon(Icons.Rounded.ChevronRight, null, Modifier.size(21.dp), tint = pageMuted)
    }
}

@Composable
private fun BadgeDialog(title: String, button: String, close: () -> Unit, body: @Composable ColumnScope.() -> Unit) {
    Dialog(close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val shape = RoundedCornerShape(28.dp)
        Column(Modifier.imePadding().padding(horizontal = 20.dp, vertical = 18.dp).widthIn(max = 460.dp)
            .fillMaxWidth().actionSurface(shape, cardColor, source = null)
            .border(1.dp, pageText.copy(.11f), shape).padding(20.dp)) {
            CompositionLocalProvider(LocalContentColor provides pageText) {
                ProvideTextStyle(LocalTextStyle.current.copy(fontFamily = outfit, fontSize = 15.sp, lineHeight = 20.sp)) {
                    Text(title, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
                    Column(Modifier.weight(1f, false).verticalScroll(rememberScrollState()).padding(vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp), content = body)
                    Box(Modifier.fillMaxWidth().actionSurface(RoundedCornerShape(17.dp), pageText.copy(.08f), source = null)
                        .clickable(role = Role.Button, onClick = close).heightIn(min = 48.dp), contentAlignment = Alignment.Center) {
                        Text(button, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
    }
}

@Composable
private fun PackManager(layout: StreamLayout, close: () -> Unit) {
    var preview by remember { mutableStateOf<FusionPack?>(null) }
    var editing by remember { mutableStateOf<String?>(null) }
    var input by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var removing by remember { mutableStateOf<FusionPack?>(null) }
    val scope = rememberCoroutineScope()
    fun fetch(raw: String, replacing: String?) {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            try {
                val url = fusionUrl(raw)
                val pack = withContext(Dispatchers.Default) { parseFusionPack(url, pluginText(url)) }
                StreamLayouts.save(layout.install(pack, replacing))
                editing = null
                input = ""
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                error = "Couldn’t import this pack. Check the HTTPS URL, connection and Fusion JSON. Each URL must be unique."
            } finally {
                busy = false
            }
        }
    }
    preview?.let { pack ->
        BadgeDialog("Fusion badge preview", "Close", { preview = null }) {
            Text(pack.label, color = pageMuted, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text("${pack.badges.size} badges · ${pack.enabled.size} enabled", color = pageMuted, fontSize = 13.sp)
            for (section in pack.sections) {
                Text(section.title, fontWeight = FontWeight.SemiBold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (badge in section.badges) FusionChip(badge, BadgeScale.Preview)
                }
            }
        }
        return
    }
    removing?.let { pack ->
        BadgeDialog("Remove badge pack?", "Cancel", { removing = null }) {
            Text(pack.label, color = pageMuted, maxLines = 3, overflow = TextOverflow.Ellipsis)
            TextButton({
                StreamLayouts.save(layout.remove(pack.url))
                removing = null
            }) { Text("Remove", color = showColor) }
        }
        return
    }
    BadgeDialog("Fusion badge URLs", "Cancel", close) {
        Text("Import up to three Fusion JSON URLs. Tap a pack to use it for stream badges.", color = pageMuted)
        if (layout.packs.size < FUSION_LIMIT || editing != null) {
            OutlinedTextField(input, { input = it; error = null }, Modifier.fillMaxWidth(), enabled = !busy,
                placeholder = { Text("Fusion badge JSON URL", color = pageMuted) }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri), shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(focusedTextColor = pageText, unfocusedTextColor = pageText,
                    focusedBorderColor = accentText, cursorColor = accentText, unfocusedBorderColor = pageMuted.copy(.4f)))
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (editing != null) TextButton({ editing = null; input = ""; error = null }, enabled = !busy) {
                Text("Cancel edit", color = pageMuted)
            } else Text("${layout.packs.size}/$FUSION_LIMIT imported", color = pageMuted, fontSize = 13.sp)
            Spacer(Modifier.weight(1f))
            if (busy) CircularProgressIndicator(Modifier.size(24.dp), color = accentText)
            else if (layout.packs.size < FUSION_LIMIT || editing != null) {
                Button({ fetch(input, editing) }, enabled = input.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = pageText, contentColor = pageColor,
                        disabledContainerColor = pageText.copy(.1f), disabledContentColor = pageMuted)) {
                    Text(if (editing == null) "Import" else "Update", fontFamily = outfit)
                }
            }
        }
        error?.let { Text(it, color = showColor, fontSize = 14.sp) }
        layout.packs.forEach { pack ->
            val active = pack == layout.activePack
            val canEdit = !busy && editing == null
            Column(Modifier.fillMaxWidth().background(pageText.copy(if (active) .13f else .055f), RoundedCornerShape(16.dp))
                .padding(horizontal = 10.dp, vertical = 5.dp)) {
                Column(Modifier.fillMaxWidth().clickable(enabled = canEdit, onClickLabel = "Use for streams") {
                    StreamLayouts.save(layout.copy(activeUrl = pack.url))
                }.padding(5.dp)) {
                    Text(pack.label, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text((if (active) "Active · " else "") + "${pack.enabled.size} enabled · ${pack.sections.size} groups",
                        fontSize = 13.sp, color = if (active) accentText else pageMuted)
                }
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                    TextButton({ preview = pack }, enabled = !busy) { Text("Preview", color = pageText, fontFamily = outfit) }
                    IconButton({ fetch(pack.url, pack.url) }, enabled = canEdit) { Icon(Icons.Rounded.Refresh, "Refresh pack") }
                    IconButton({ editing = pack.url; input = pack.url; error = null }, enabled = canEdit) {
                        Icon(Icons.Rounded.Edit, "Edit URL")
                    }
                    IconButton({ removing = pack }, enabled = canEdit) { Icon(Icons.Rounded.Delete, "Remove pack") }
                }
            }
        }
    }
}
