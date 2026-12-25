package com.chandradev.interval

import android.content.Context
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

private enum class PlayerDialog(val title: String) { Player("Player"), Decoder("Playback Engine") }

@Composable
internal fun PlayerSettings(back: () -> Unit) {
    val prefs = LocalContext.current.getSharedPreferences("library", Context.MODE_PRIVATE)
    var settings by remember { mutableStateOf(playerOptions(prefs)) }
    fun update(next: PlayerOptions) {
        next.save(prefs)
        settings = next
    }
    var dialog by rememberSaveable { mutableStateOf<PlayerDialog?>(null) }
    val night = LocalNight.current
    val card = if (night) Color(0xff1b1b1b) else cardColor
    val muted = if (night) Color(0xff99999e) else pageMuted
    val shape = RoundedCornerShape(24.dp)
    ProvideTextStyle(LocalTextStyle.current.copy(fontFamily = outfit, color = pageText, fontSize = 15.sp,
        lineHeight = 21.sp, letterSpacing = 0.sp)) {
        Column(Modifier.fillMaxSize().background(pageColor).verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp).padding(top = 45.dp, bottom = 32.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(back, Modifier.size(48.dp)) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", Modifier.size(22.dp), tint = pageText)
                }
                Text("Player", Modifier.padding(start = 8.dp), fontSize = 37.sp, lineHeight = 43.sp,
                    fontWeight = FontWeight.Bold, letterSpacing = (-1).sp)
            }
            SectionLabel("PLAYER", muted)
            Column(Modifier.fillMaxWidth().clip(shape).background(card)) {
                PlayerRow("Player", if (settings.external) "External" else "Internal", muted) {
                    dialog = PlayerDialog.Player
                }
            }
            if (!settings.external) {
                SectionLabel("DECODER", muted)
                Column(Modifier.fillMaxWidth().clip(shape).background(card)) {
                    PlayerRow("Playback Engine", settings.engine.label, muted) { dialog = PlayerDialog.Decoder }
                    HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = pageText.copy(.04f))
                    Row(Modifier.fillMaxWidth().toggleable(settings.autoSwitch, role = Role.Switch) {
                        update(settings.copy(autoSwitch = it))
                    }.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).padding(end = 16.dp)) {
                            Text("Auto-switch engine on playback error")
                            Text("Switch to the other playback engine when playback fails, no matter which engine is selected.",
                                color = muted, fontSize = 14.sp, lineHeight = 20.sp)
                        }
                        Switch(settings.autoSwitch, onCheckedChange = null, colors = SwitchDefaults.colors(
                            checkedThumbColor = pageColor, checkedTrackColor = pageText,
                            checkedBorderColor = Color.Transparent))
                    }
                }
            } else {
                Text("Your video app handles playback and decoding. Resume progress depends on what it reports back. Protected streams use the internal player.",
                    Modifier.padding(16.dp), color = muted, fontSize = 14.sp)
            }
        }
        dialog?.let { field ->
            Dialog({ dialog = null }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
                Column(Modifier.padding(horizontal = 20.dp).widthIn(max = 440.dp).fillMaxWidth()
                    .clip(RoundedCornerShape(28.dp)).background(card)
                    .border(1.dp, pageText.copy(.13f), RoundedCornerShape(28.dp))
                    .verticalScroll(rememberScrollState()).padding(20.dp)) {
                    Text(field.title, fontSize = 18.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(10.dp))
                    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        fun choose(value: PlayerOptions) {
                            update(value)
                            dialog = null
                        }
                        if (field == PlayerDialog.Player) {
                            Choice("Internal", "Play videos in Interval.", !settings.external, muted) {
                                choose(settings.copy(external = false))
                            }
                            Choice("External", "Open videos in another app on this device.", settings.external, muted) {
                                choose(settings.copy(external = true))
                            }
                        } else {
                            for (engine in Engine.entries) {
                                Choice(engine.label, engine.description, settings.engine == engine, muted) {
                                    choose(settings.copy(engine = engine))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionLabel(label: String, muted: Color) {
    Text(label, Modifier.padding(start = 24.dp, top = 12.dp, bottom = 9.dp), color = muted,
        fontWeight = FontWeight.SemiBold, fontSize = 12.sp, lineHeight = 15.sp, letterSpacing = 1.sp)
}

@Composable
private fun PlayerRow(label: String, value: String, muted: Color, click: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = click)
        .heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.Center) {
        Text(label)
        Text(value, color = muted, fontSize = 14.sp, lineHeight = 18.sp)
    }
}

@Composable
private fun Choice(label: String, description: String, selected: Boolean, muted: Color, choose: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
        .background(pageText.copy(if (selected) .15f else .05f))
        .selectable(selected, role = Role.RadioButton, onClick = choose)
        .padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
            Text(description, color = muted, fontSize = 13.sp, lineHeight = 17.sp)
        }
        if (selected) Icon(Icons.Rounded.Check, null, Modifier.padding(start = 12.dp).size(20.dp), tint = pageText)
    }
}
