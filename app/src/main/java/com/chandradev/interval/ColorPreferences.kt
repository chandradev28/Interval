package com.chandradev.interval

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput

private val palette = listOf(
    "Yellow" to Color(0xffffed00), "Turquoise" to Color(0xff00bec4), "Blue" to Color(0xff0699ff),
    "Peach" to Color(0xffff925b), "Sky" to Color(0xff38cafa),
    "Green" to Color(0xff2fce5f), "Indigo" to Color(0xff7781ff), "Lavender" to Color(0xffc4a9ff),
    "Teal" to Color(0xff00cbb6), "Lime" to Color(0xff7bf300),
    "Orange" to Color(0xffff9231), "Aqua" to Color(0xff34c1c1), "Seafoam" to Color(0xffaedcd1),
    "Blush" to Color(0xffffb1b9), "Periwinkle" to Color(0xff98a5ff),
    "Rose" to Color(0xffff3566), "Orchid" to Color(0xffdc2cf3), "Coral" to Color(0xffff677b),
    "Pink" to Color(0xffff307b), "Marine" to Color(0xff285c7e)
)
private val spectrum = (0..6).map { Color.hsv(it * 60f, .92f, 1f) }
private val groupShape = RoundedCornerShape(26.dp)

@Composable
internal fun PreferenceHeading(label: String) {
    Text(label, Modifier.padding(start = 20.dp, top = 14.dp, bottom = 10.dp), fontFamily = outfit,
        fontWeight = FontWeight.SemiBold, fontSize = 17.sp, lineHeight = 21.sp,
        color = if (LocalNight.current) Color(0xff818186) else pageMuted)
}

@Composable
private fun PreferenceCaption(label: String) {
    Text(label, Modifier.padding(horizontal = 20.dp, vertical = 8.dp), fontFamily = outfit, fontSize = 13.sp,
        color = pageMuted, lineHeight = 16.sp)
}

@Composable
internal fun ColorPreferences(library: Library) {
    val colors = library.colorChoices
    val night = LocalNight.current
    var editing by rememberSaveable { mutableStateOf<Boolean?>(null) }
    PreferenceHeading("Theme Color")
    Column(Modifier.fillMaxWidth().clip(groupShape).background(cardColor).padding(horizontal = 20.dp)) {
        Row(Modifier.fillMaxWidth().toggleable(colors.separate, role = Role.Switch) {
            library.setColors(colors.split(it, night))
        }.heightIn(min = 72.dp).padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Use Separate Light and Dark Colors", Modifier.weight(1f).padding(end = 26.dp),
                fontSize = 17.sp, lineHeight = 22.sp, fontFamily = outfit)
            val shift by animateDpAsState(if (colors.separate) 22.dp else 0.dp,
                tween(if (library.reduceMotion) 0 else 180), label = "Separate colors")
            Box(Modifier.size(62.dp, 28.dp).background(if (colors.separate) accentText else Color(0xff58585d), pill)
                .padding(2.dp)) {
                Box(Modifier.offset(x = shift).size(36.dp, 24.dp).background(Color.White, pill))
            }
        }
        for (dark in if (colors.separate) listOf(false, true) else listOf(night)) {
            HorizontalDivider(color = pageText.copy(.12f))
            if (colors.separate) Text(if (dark) "Dark Mode" else "Light Mode",
                Modifier.padding(top = 13.dp), fontSize = 15.sp, fontWeight = FontWeight.Medium)
            val current = colors.theme(dark)
            Column(Modifier.padding(top = 9.dp)) {
                palette.chunked(5).forEach { row ->
                    Row(Modifier.fillMaxWidth()) {
                        row.forEach { (name, tint) ->
                            ColorDot(name, tint, tint == current, Modifier.weight(1f).height(48.dp), false) {
                                library.setColors(colors.changeTheme(dark, tint))
                            }
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { editing = dark }
                .heightIn(min = 49.dp).padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Custom", Modifier.weight(1f), fontSize = 17.sp)
                Box(Modifier.size(28.dp).background(Brush.sweepGradient(spectrum), CircleShape)
                    .padding(3.dp).background(cardColor, CircleShape).padding(2.dp).background(current, CircleShape))
            }
        }
    }
    PreferenceCaption("Choose the primary accent color used throughout the app. Separate colors let light and dark mode use different accents.")
    PreferenceHeading("Media Colors")
    Column(Modifier.fillMaxWidth().clip(groupShape).background(cardColor).padding(horizontal = 20.dp)) {
        MediaPalette("Movies Color", colors.movie) { library.setColors(colors.copy(movie = it)) }
        HorizontalDivider(color = pageText.copy(.12f))
        MediaPalette("Shows Color", colors.show) { library.setColors(colors.copy(show = it)) }
    }
    PreferenceCaption("Choose a distinct color for each kind of media you track. Swipe a row to see more colors.")
    editing?.let { dark ->
        CustomAccent(colors.theme(dark), { editing = null }) { tint ->
            library.setColors(colors.changeTheme(dark, tint))
            editing = null
        }
    }
}

@Composable
private fun MediaPalette(label: String, selected: Color, choose: (Color) -> Unit) {
    Text(label, Modifier.padding(top = 14.dp), fontSize = 15.sp, lineHeight = 20.sp,
        fontWeight = FontWeight.Medium, fontFamily = outfit)
    BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 16.dp)) {
        val width = (maxWidth / 7).coerceIn(38.dp, 52.dp)
        val index = palette.indexOfFirst { it.second == selected }.coerceAtLeast(0)
        val list = rememberLazyListState(initialFirstVisibleItemIndex = (index - 6).coerceAtLeast(0))
        LazyRow(state = list, contentPadding = PaddingValues(start = 4.dp, end = 4.dp)) {
            items(palette, key = { it.first }) { (name, tint) ->
                ColorDot("$label, $name", tint, selected == tint, Modifier.width(width).height(42.dp), true) { choose(tint) }
            }
        }
    }
}

@Composable
private fun ColorDot(name: String, tint: Color, selected: Boolean, modifier: Modifier, media: Boolean, choose: () -> Unit) {
    Box(modifier.clip(CircleShape).semantics { contentDescription = name }
        .selectable(selected, role = Role.RadioButton, onClick = choose), contentAlignment = Alignment.Center) {
        val shine = Brush.verticalGradient(listOf(lerp(tint, Color.White, .27f), tint, lerp(tint, Color.Black, .05f)))
        Box(Modifier.size(if (media) 33.dp else 36.dp)
            .then(if (media && selected) Modifier.border(2.dp, pageText, CircleShape) else Modifier)
            .padding(if (media) 1.5.dp else 0.dp).background(shine, CircleShape)
            .border(1.dp, Color.White.copy(.16f), CircleShape), contentAlignment = Alignment.Center) {
            if (!media && selected) Icon(Icons.Rounded.Check, null, Modifier.size(18.dp), tint = Color.White)
        }
    }
}

@Composable
private fun CustomAccent(initial: Color, close: () -> Unit, save: (Color) -> Unit) {
    val start = remember(initial) { FloatArray(3).also { android.graphics.Color.colorToHSV(initial.toArgb(), it) } }
    var hue by rememberSaveable { mutableFloatStateOf(start[0]) }
    var saturation by rememberSaveable { mutableFloatStateOf(start[1]) }
    var value by rememberSaveable { mutableFloatStateOf(start[2]) }
    val tint = Color.hsv(hue, saturation, value)
    ActionSheet(close, { Text("Custom Color") }, {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val hueColor = Color.hsv(hue, 1f, 1f)
            Canvas(Modifier.fillMaxWidth().height(170.dp).clip(RoundedCornerShape(14.dp))
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val first = awaitFirstDown()
                        first.consume()
                        var point = first
                        while (true) {
                            saturation = (point.position.x / size.width).coerceIn(0f, 1f)
                            value = (1f - point.position.y / size.height).coerceIn(0f, 1f)
                            point.consume()
                            if (!point.pressed) break
                            point = awaitPointerEvent().changes.firstOrNull { it.id == first.id } ?: break
                        }
                    }
                }) {
                drawRect(Brush.horizontalGradient(listOf(Color.White, hueColor)))
                drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))
                val spot = Offset(saturation * size.width, (1f - value) * size.height)
                drawCircle(Color.Black.copy(.6f), 9.dp.toPx(), spot, style = Stroke(4.dp.toPx()))
                drawCircle(Color.White, 9.dp.toPx(), spot, style = Stroke(2.dp.toPx()))
            }
            Box(contentAlignment = Alignment.Center) {
                Box(Modifier.fillMaxWidth().padding(horizontal = 10.dp).height(16.dp)
                    .background(Brush.horizontalGradient(spectrum), pill))
                Slider(hue, { hue = it }, Modifier.semantics { contentDescription = "Hue" }, valueRange = 0f..360f,
                    colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color.Transparent,
                        inactiveTrackColor = Color.Transparent))
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(32.dp).background(tint, CircleShape).border(1.dp, Color.White.copy(.25f), CircleShape))
                Text("#%06X".format(tint.toArgb() and 0xffffff), fontFamily = outfit)
            }
        }
    }, confirmButton = { GlassButton({ save(tint) }) { Text("Save") } },
        dismissButton = { GlassButton(close) { Text("Cancel") } })
}
