package com.chandradev.interval

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import kotlin.math.roundToInt

@Composable
internal fun SubtitleText(c: CaptionState, raw: String, modifier: Modifier = Modifier) {
    val text = if (c.strip) stripSdh(raw) else raw
    if (text.isBlank()) return
    val font = when (c.font) {
        "Monospace" -> FontFamily.Monospace
        "Serif" -> FontFamily.Serif
        "System" -> FontFamily.SansSerif
        else -> outfit
    }
    val style = TextStyle(fontFamily = font, fontSize = c.size.sp, lineHeight = (c.size+4).sp,
        textAlign = TextAlign.Center, fontWeight = if (c.bold) FontWeight.Bold else FontWeight.Normal)
    val shadow = if (c.shadow) Shadow(Color.Black.copy(c.shadowOpacity/100f),
        androidx.compose.ui.geometry.Offset(1f, c.shadowSize/2f), c.shadowSize.toFloat()) else null
    Box(modifier.background(c.bg, RoundedCornerShape(c.radius.dp)).padding(horizontal = 7.dp, vertical = 2.dp)) {
        if (c.outline) Text(text, color = c.stroke.copy(alpha = c.color.alpha),
            style = style.copy(drawStyle = Stroke(c.width * 2f, join = StrokeJoin.Round), shadow = shadow))
        Text(text, color = c.color, style = style.copy(shadow = if (c.outline) null else shadow))
    }
}

@Composable
private fun CardGroup(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().padding(bottom = 10.dp).background(cardColor, RoundedCornerShape(22.dp))
        .padding(horizontal = 17.dp, vertical = 6.dp), content = content)
}

@Composable
private fun SettingText(label: String, detail: String?, modifier: Modifier) {
    Column(modifier.padding(vertical = 11.dp)) {
        Text(label, fontFamily = outfit, fontSize = 16.sp, lineHeight = 20.sp)
        if (detail != null) Text(detail, Modifier.padding(top = 3.dp), fontFamily = outfit, color = pageMuted,
            fontSize = 13.sp, lineHeight = 17.sp)
    }
}

@Composable
private fun Pick(title: String, key: String, options: Map<String, String>, choose: (String) -> Unit) {
    var opened by remember { mutableStateOf(false) }
    Box {
        SettingText(title, options[key], Modifier.fillMaxWidth().clickable { opened = true })
        ActionMenu(opened, { opened = false }) {
            options.forEach { (id, label) ->
                ActionItem(Icons.Rounded.ClosedCaption, label, key == id) {
                    opened = false
                    choose(id)
                }
            }
        }
    }
}

@Composable
private fun Toggle(title: String, value: Boolean, hint: String? = null, toggle: (Boolean) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth().toggleable(value, role = Role.Switch, onValueChange = toggle)
        .heightIn(min = 54.dp)) {
        // The player style column can be less than half the settings page width.
        val narrow = maxWidth < 210.dp && hint != null
        Column(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth().heightIn(min = 54.dp), verticalAlignment = Alignment.CenterVertically) {
                SettingText(title, if (narrow) null else hint, Modifier.weight(1f).padding(end = 10.dp))
                PreferenceSwitch(value, 180)
            }
            if (narrow && hint != null) Text(hint, Modifier.padding(bottom = 10.dp), fontFamily = outfit,
                color = pageMuted, fontSize = 13.sp, lineHeight = 17.sp)
        }
    }
}

@Composable
private fun Level(label: String, value: Int, low: Int, high: Int, step: Int, suffix: String = "",
    enabled: Boolean = true, save: () -> Unit, change: (Int) -> Unit) {
    Row(Modifier.padding(top = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), fontSize = 15.sp, color = if (enabled) pageText else pageMuted)
        Text(value.toString() + suffix, fontSize = 14.sp, color = if (enabled) pageText else pageMuted)
    }
    Slider(value.toFloat(), { change((low + ((it-low)/step).roundToInt()*step).coerceIn(low, high)) },
        valueRange = low.toFloat()..high.toFloat(), onValueChangeFinished = save, enabled = enabled,
        colors = SliderDefaults.colors(thumbColor = pageText, activeTrackColor = pageText,
            inactiveTrackColor = pageText.copy(.18f)))
}

@Composable
internal fun SubtitleSettings(c: CaptionState) {
    val choices = mapOf("" to "Player default", "device" to "Device language") + languages
    Text("SUBTITLES", Modifier.padding(12.dp), color = pageMuted, fontSize = 12.sp, letterSpacing = 1.sp)
    CardGroup {
        Pick("Default tracks", c.mode, mapOf("auto" to "Automatic", "forced" to "Forced only", "off" to "Off")) {
            c.mode = it; c.save()
        }
        Pick("Preferred Language", c.language, choices) {
            c.language = it
            if (it == c.secondary) c.secondary = ""
            c.save()
        }
        Pick("Secondary Preferred Language", c.secondary, mapOf("" to "None") + (languages - c.language)) {
            c.secondary = it; c.save()
        }
        Toggle("Auto Sync Subtitle", c.sync, "Align add-on subtitles with matching embedded dialogue in Media3.") {
            c.sync = it; c.manualOffset = false; c.offset = 0; c.synced = false; c.save()
        }
        if (c.sync) {
            Pick("Auto Sync Search", if (c.thorough) "full" else "fast",
                mapOf("fast" to "Quick · 2 matches", "full" to "Thorough · 4 matches")) {
                c.thorough = it == "full"; c.save()
            }
            Pick("Auto Sync Tolerance", c.tolerance.toString(),
                (0..500 step 100).associate { it.toString() to if (it == 0) "Off" else "Ignore differences up to $it ms" }) {
                c.tolerance = it.toInt(); c.save()
            }
            Toggle("Sync subtitles to audio", c.audioSync,
                "When text matches are unavailable, compare dialogue timing with decoded audio in Media3.") {
                c.audioSync = it; c.save()
            }
        }
        Toggle("Strip SDH Subtitles", c.strip, "Hide sound descriptions and speaker labels in text subtitles.") {
            c.strip = it; c.save()
        }
        if (c.mode == "auto") Toggle("Use Forced Subtitles", c.forced,
            "When audio matches your preferred language, use only forced subtitles, if available.") {
            c.forced = it; c.save()
        }
        Toggle("Show Only Preferred Languages", c.preferredOnly,
            "Filter the track list by your selected languages.") { c.preferredOnly = it; c.save() }
    }
    SubtitleAppearance(c)
}

@Composable
internal fun SubtitleAppearance(c: CaptionState, compact: Boolean = false) {
    val colors = captionColors.keys.associateWith { it }
    if (!compact) Text("SUBTITLE APPEARANCE", Modifier.padding(12.dp), color = pageMuted, fontSize = 12.sp, letterSpacing = 1.sp)
    Box(Modifier.fillMaxWidth().height(if (compact) 92.dp else 154.dp).background(Brush.linearGradient(listOf(
        Color(0xff182e40), Color(0xff466578), Color(0xff1f2933))), RoundedCornerShape(19.dp)).padding(12.dp)) {
        Text("Preview", color = Color.White.copy(.74f), fontSize = 13.sp)
        SubtitleText(c, if (compact) "Hello" else "Every story begins with a little curiosity.", Modifier.align(Alignment.Center)
            .offset(y = (18f - c.lift * .16f).dp))
    }
    if (!compact) SettingsHint("Applies to text subtitles. Image tracks and styled ASS scripts can keep their own appearance.")
    CardGroup {
        Pick("Font", c.font, listOf("Interval","System","Serif","Monospace").associateWith { it }) { c.font = it; c.save() }
        Level("Subtitle Size", c.size, 12, 48, 2, " sp", save = c::save) { c.size = it }
        Toggle("Bold", c.bold) { c.bold = it; c.save() }
        Pick("Text Color", c.tone, colors) { c.tone = it; c.save() }
        Level("Text Opacity", c.textOpacity, 0, 100, 5, "%", save = c::save) { c.textOpacity = it }
    }
    CardGroup {
        Pick("Background Color", c.background, colors) { c.background = it; c.save() }
        Level("Background opacity", c.opacity, 0, 100, 5, "%", save = c::save) { c.opacity = it }
        Level("Corner roundness", c.radius, 0, 24, 2, enabled = c.opacity > 0, save = c::save) { c.radius = it }
    }
    CardGroup {
        Toggle("Outline", c.outline) { c.outline = it; c.save() }
        if (c.outline) {
            Pick("Outline Color", c.edge, colors) { c.edge = it; c.save() }
            Level("Outline width", c.width, 1, 8, 1, save = c::save) { c.width = it }
        }
        Toggle("Drop shadow", c.shadow, "Improve contrast against bright scenes.") { c.shadow = it; c.save() }
        if (c.shadow) {
            Level("Shadow opacity", c.shadowOpacity, 0, 100, 5, "%", save = c::save) { c.shadowOpacity = it }
            Level("Shadow size", c.shadowSize, 1, 8, 1, save = c::save) { c.shadowSize = it }
        }
    }
    CardGroup {
        Level("Vertical Offset", c.lift, 0, 200, 5, save = c::save) { c.lift = it }
    }
    TextButton(onClick = c::restore) { Text("Reset appearance", color = pageText) }
    CardGroup {
        if (compact) Toggle("Customize ASS/SSA styling", !c.libass,
            "Use your text style instead of script styling.") { c.libass = !it; c.save() }
        else Toggle("Use libass for ASS/SSA subtitles", c.libass,
            "Render styled add-on scripts with their original fonts, placement and effects.") { c.libass = it; c.save() }
        if (c.libass) {
            Pick("ASS Render Mode", c.renderMode, mapOf("Overlay" to "Overlay · full screen",
                "Video" to "Fit video frame")) { c.renderMode = it; c.save() }
            Pick("Subtitle Render Resolution", c.resolution.toString(), mapOf("100" to "1:1", "75" to "¾",
                "50" to "½", "33" to "⅓", "25" to "¼")) { c.resolution = it.toInt(); c.save() }
        }
    }
    if (!compact) SettingsHint("Language and default track changes apply when a video opens. Style and timing changes apply immediately.")
}
