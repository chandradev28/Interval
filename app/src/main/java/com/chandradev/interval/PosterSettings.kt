package com.chandradev.interval

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

private val corners = listOf("Sharp" to 0, "Subtle" to 5, "Classic" to 9, "Rounded" to 19, "Pill" to 100)
private val spacing = listOf("Tight" to 6, "Regular" to 14, "Wide" to 22)
private val glowLevels = listOf("Subtle" to 30, "Balanced" to 55, "Bold" to 85)
private val sheenLevels = listOf("Off" to 0, "Soft" to 10, "Bright" to 24)
private val edgeLengths = listOf("Top only" to 22, "Half" to 50, "Full outline" to 100)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PosterSettings(library: Library) {
    val style = library.posters
    val duration = if (library.reduceMotion) 0 else 180
    val example = remember { library.titles.firstOrNull { it.poster.isNotBlank() && it.facts.imdb != null }
        ?: catalog.first { it.id == "movie-969681" } }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())
        .padding(horizontal = 16.dp).padding(bottom = 32.dp)) {
        Text("Poster Card Style", Modifier.padding(top = 12.dp, bottom = 12.dp),
            fontWeight = FontWeight.Bold, fontSize = 34.sp, lineHeight = 39.sp)
        StyleHeading("Poster Card Style") {
            library.updatePosters { PosterStyle(source = source, depth = depth) }
        }
        StylePanel {
            Text("Live Preview", fontWeight = FontWeight.SemiBold)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.width(style.width.dp)) {
                    Poster(example, Modifier.fillMaxWidth().aspectRatio(style.ratio))
                    if (!style.hideLabels) Text(example.name, Modifier.padding(top = 4.dp),
                        fontWeight = FontWeight.Medium, maxLines = 2, fontSize = 13.sp, lineHeight = 16.sp)
                }
                Column {
                    Text("Width  ${style.width} dp", fontSize = 14.sp)
                    Text("Corner radius  ${minOf(style.radius, (style.width / maxOf(1f, style.ratio) / 2).roundToInt())} dp", fontSize = 14.sp)
                    Text("Height  ${(style.width / style.ratio).roundToInt()} dp", fontSize = 14.sp, color = pageMuted)
                }
            }
            StyleChoices("Width", PosterSize.entries.map { it.label to it.code }, style.size.code) {
                library.updatePosters { copy(size = PosterSize.fromCode(it)) }
            }
            StyleChoices("Corner Radius", corners, style.radius) { library.updatePosters { copy(radius = it) } }
            StyleChoices("Spacing", spacing, style.gap) { library.updatePosters { copy(gap = it) } }
            StyleToggle("Landscape Posters", style.landscape, duration) { library.updatePosters { copy(landscape = it) } }
            StyleToggle("Hide labels", style.hideLabels, duration) { library.updatePosters { copy(hideLabels = it) } }
            StyleToggle("Always use backdrop with logo for landscape posters", style.logo, duration, style.landscape) {
                library.updatePosters { copy(logo = it) }
            }
        }
        SettingsGroup("Custom Poster Source") { PosterSource(library, example) }
        StyleHeading("Card Depth Effect") { library.updatePosters { copy(depth = CardDepth()) } }
        DepthSettings(style.depth, example, duration) { value -> library.updatePosters { copy(depth = value) } }
    }
}

@Composable
private fun StyleHeading(label: String, reset: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), color = pageMuted, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        TextButton(onClick = reset) { Text("Reset to Default", color = accentText, fontFamily = outfit) }
    }
}

@Composable
private fun StylePanel(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().padding(bottom = 14.dp).actionSurface(RoundedCornerShape(26.dp), cardColor)
        .padding(17.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StyleChoices(label: String, options: List<Pair<String, Int>>, value: Int, change: (Int) -> Unit) {
    val current = options.firstOrNull { it.second == value }?.first ?: "Custom"
    Text("$label ($current)", fontWeight = FontWeight.Medium, fontSize = 15.sp)
    FlowRow(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(7.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEach { (name, code) ->
            val selected = value == code
            Box(Modifier.heightIn(min = 40.dp).clip(RoundedCornerShape(13.dp))
                .background(if (selected) accentText.copy(.16f) else pageText.copy(.045f))
                .border(1.dp, if (selected) accentText.copy(.64f) else pageText.copy(.12f), RoundedCornerShape(13.dp))
                .selectable(selected, role = Role.RadioButton) { change(code) }
                .padding(horizontal = 12.dp, vertical = 7.dp), contentAlignment = Alignment.Center) {
                Text(name, fontSize = 14.sp, color = if (selected) accentText else pageText,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
            }
        }
    }
}

@Composable
private fun StyleToggle(label: String, active: Boolean, duration: Int, enabled: Boolean = true, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 46.dp).toggleable(active, enabled = enabled,
        role = Role.Switch, onValueChange = change), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(label, Modifier.weight(1f), fontSize = 16.sp, lineHeight = 21.sp, color = if (enabled) pageText else pageMuted)
        PreferenceSwitch(active && enabled, duration)
    }
}

@Composable
private fun PosterSource(library: Library, example: Title) {
    val saved = library.posters.source
    var input by rememberSaveable(saved) { mutableStateOf(saved) }
    val pattern = input.trim()
    var preview by remember(pattern) { mutableStateOf(false) }
    var failed by remember(pattern) { mutableStateOf(false) }
    val valid = remember(pattern) { validPosterSource(pattern) }
    val focus = LocalFocusManager.current
    Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Use an HTTPS image URL with {tmdb}, {imdb}, {tvdb} or {id}. {id} uses TMDB first, then IMDb. {type} is movie or tv. Missing IDs and failed images use the original artwork.",
            fontSize = 14.sp, lineHeight = 19.sp, color = pageMuted)
        OutlinedTextField(input, { input = it }, Modifier.fillMaxWidth(), singleLine = true,
            label = { Text("Poster URL template") }, placeholder = { Text("https://example.org/{type}/{id}.jpg") },
            shape = RoundedCornerShape(16.dp), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            isError = !valid)
        if (!valid) Text("Enter a valid HTTPS URL with a title ID placeholder.", color = MaterialTheme.colorScheme.error, fontSize = 14.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GlassButton({ focus.clearFocus(); preview = !preview }, enabled = valid && pattern.isNotEmpty()) {
                Text(if (preview) "Hide preview" else "Preview")
            }
            GlassButton({ focus.clearFocus(); library.updatePosters { copy(source = pattern) } },
                enabled = valid && pattern != saved) { Text(if (pattern.isEmpty() && saved.isNotEmpty()) "Remove" else "Save") }
        }
        if (preview) {
            val sample = remember(pattern) { (listOf(example) + catalog).firstOrNull { it.customPoster(pattern) != null } }
            if (sample == null) Text("No preview title has this ID.", color = pageMuted)
            else {
                CompositionLocalProvider(LocalPosterStyle provides library.posters.copy(source = pattern, landscape = false)) {
                    Poster(sample, Modifier.width(110.dp).aspectRatio(2f / 3f), onSourceError = { failed = true })
                }
                Text(if (failed) "Custom image unavailable. Showing the original poster." else sample.name,
                    fontSize = 14.sp, color = pageMuted)
            }
        }
    }
}

@Composable
private fun DepthSettings(depth: CardDepth, example: Title, duration: Int, save: (CardDepth) -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    StylePanel {
        Text("Add a lit edge and soft sheen to image cards.", color = pageMuted, fontSize = 14.sp)
        StyleToggle("Enable depth effect", depth.enabled, duration) { save(depth.copy(enabled = it)) }
        if (depth.enabled) {
            StyleChoices("Edge glow", glowLevels, depth.edge) { save(depth.copy(edge = it)) }
            StyleChoices("Top sheen", sheenLevels, depth.sheen) { save(depth.copy(sheen = it)) }
            StyleChoices("Edge coverage", edgeLengths, depth.coverage) { save(depth.copy(coverage = it)) }
            Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).clickable(role = Role.Button) { expanded = !expanded },
                verticalAlignment = Alignment.CenterVertically) {
                Text("Fine-tune", Modifier.weight(1f), fontSize = 16.sp)
                Icon(Icons.Rounded.Tune, if (expanded) "Collapse" else "Expand", tint = accentText)
            }
            if (expanded) DepthSliders(depth, example, save)
            HorizontalDivider(color = pageText.copy(.12f))
            Text("Apply to", fontWeight = FontWeight.SemiBold)
            CardKind.entries.forEach { kind ->
                StyleToggle(kind.label, kind in depth.targets, duration) { checked ->
                    save(depth.copy(targets = if (checked) depth.targets + kind else depth.targets - kind))
                }
            }
        }
    }
}

@Composable
private fun DepthSliders(depth: CardDepth, example: Title, save: (CardDepth) -> Unit) {
    var draft by remember(depth) { mutableStateOf(depth) }
    val style = LocalPosterStyle.current
    CompositionLocalProvider(LocalPosterStyle provides style.copy(depth = draft.copy(targets = setOf(CardKind.Posters)))) {
        Poster(example, Modifier.width(118.dp).aspectRatio(style.ratio))
    }
    fun commit() = save(draft)
    DepthSlider("Edge glow", draft.edge, 0f..100f, ::commit) { draft = draft.copy(edge = it) }
    DepthSlider("Sheen opacity", draft.sheen, 0f..100f, ::commit) { draft = draft.copy(sheen = it) }
    DepthSlider("Edge coverage", draft.coverage, 1f..100f, ::commit) { draft = draft.copy(coverage = it) }
    DepthSlider("Thickness", draft.thickness, 5f..30f, ::commit, "${draft.thickness / 10f} dp") {
        draft = draft.copy(thickness = it)
    }
}

@Composable
private fun DepthSlider(label: String, value: Int, range: ClosedFloatingPointRange<Float>, commit: () -> Unit,
    reading: String = "$value%", change: (Int) -> Unit) {
    Column {
        Text("$label  $reading", fontSize = 14.sp)
        Slider(value.toFloat(), { change(it.roundToInt()) }, Modifier.semantics { contentDescription = label },
            valueRange = range, onValueChangeFinished = commit, colors = SliderDefaults.colors(
                thumbColor = accentText, activeTrackColor = accentText))
    }
}
