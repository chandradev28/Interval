package com.chandradev.interval

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun MiscellaneousSettings(library: Library) {
    val options = library.misc
    val duration = if (library.reduceMotion) 0 else 190
    PreferenceHeading("Miscellaneous")
    Column(Modifier.fillMaxWidth().actionSurface(RoundedCornerShape(26.dp), cardColor)) {
        GlassChoice(library)
        Rule()
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 15.dp)) {
            Label("First day of the week")
            Spacer(Modifier.height(9.dp))
            WeekStart(library, duration)
        }
        Rule()
        Option("Apply thin borders to covers", options.coverBorders, duration) { value ->
            library.changeMisc { copy(coverBorders = value) }
        }
        Rule()
        Option("Quick access keyboard", options.quickKeyboard, duration,
            "Navigating to Search always presents the keyboard.") { value ->
            library.changeMisc { copy(quickKeyboard = value) }
        }
        Rule()
        Option("Recent searches", options.recent, duration,
            "Remember your searches and suggest them while you type. Turning this off clears them.") { value ->
            library.changeMisc { copy(recent = value) }
        }
        Rule()
        Option("Keep tabs visible", options.keepTabs, duration,
            "Never hide the tab bar while scrolling.") { value ->
            library.changeMisc { copy(keepTabs = value) }
        }
        Rule()
        Option("Completion dates on shelves", options.completionDates, duration,
            "Label finished items with the date you finished them instead of their release date.") { value ->
            library.changeMisc { copy(completionDates = value) }
        }
        Rule()
        Option("Progress on collection cards", options.collectionProgress, duration,
            "Show how much of each collection you’ve finished.") { value ->
            library.changeMisc { copy(collectionProgress = value) }
        }
        Rule()
        Option("Episode thumbnails", options.hideUnwatchedStills, duration,
            "Show the series backdrop until an episode has been watched.") { value ->
            library.changeMisc { copy(hideUnwatchedStills = value) }
        }
    }
}

@Composable
private fun Rule() {
    HorizontalDivider(Modifier.padding(horizontal = 20.dp), color = pageText.copy(.12f))
}

@Composable
private fun Label(title: String, subtitle: String? = null) {
    Text(title, fontSize = 17.sp, lineHeight = 22.sp, fontFamily = outfit, color = pageText)
    if (subtitle != null) Text(subtitle, Modifier.padding(top = 4.dp), color = pageMuted,
        fontFamily = outfit, fontSize = 15.sp, lineHeight = 20.sp)
}

@Composable
private fun Option(title: String, active: Boolean, duration: Int, subtitle: String? = null,
    change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().toggleable(active, role = Role.Switch, onValueChange = change)
        .padding(start = 20.dp, end = 18.dp, top = 14.dp, bottom = 14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        Column(Modifier.weight(1f)) { Label(title, subtitle) }
        PreferenceSwitch(active, duration)
    }
}

@Composable
internal fun PreferenceSwitch(active: Boolean, duration: Int, activeTint: Color = sun) {
    val shift by animateDpAsState(if (active) 22.dp else 0.dp, tween(duration), label = "Switch position")
    val tint by animateColorAsState(if (active) activeTint else Color(0xff58585d), tween(duration), label = "Switch color")
    Box(Modifier.size(63.dp, 28.dp).background(tint, pill).padding(2.dp)) {
        Box(Modifier.offset(x = shift).size(37.dp, 24.dp).background(Color.White, pill))
    }
}

@Composable
private fun WeekStart(library: Library, duration: Int) {
    val monday = library.guideMonday
    val night = LocalNight.current
    BoxWithConstraints(Modifier.fillMaxWidth().clip(pill)
        .background(if (night) Color(0xff303035) else Color(0xffe8e8ed)).padding(2.dp)) {
        val width = maxWidth / 2
        val x by animateDpAsState(if (monday) width else 0.dp, tween(duration), label = "First weekday")
        Box(Modifier.matchParentSize()) {
            Box(Modifier.offset(x = x).fillMaxHeight().width(width)
                .background(if (night) Color(0xff696970) else Color.White, pill))
        }
        Row(Modifier.fillMaxWidth().selectableGroup()) {
            listOf("Sunday", "Monday").forEachIndexed { index, name ->
                val selected = monday == (index == 1)
                Box(Modifier.weight(1f).clip(pill).selectable(selected, role = Role.RadioButton) {
                    library.chooseGuideMonday(index == 1)
                }.heightIn(min = 28.dp), contentAlignment = Alignment.Center) {
                    Text(name, fontSize = 13.sp, fontFamily = outfit,
                        fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal)
                }
            }
        }
    }
}

@Composable
private fun GlassChoice(library: Library) {
    val liquid = library.misc.liquid
    var menu by remember { mutableStateOf(false) }
    val choices = listOf("Liquid Glass", "Frosted Glass")
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { menu = true }
        .padding(horizontal = 20.dp, vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(Modifier.weight(1f)) {
            Label("Glass", "Liquid Glass bends the artwork behind controls as you scroll. Frosted Glass keeps the background solid.")
        }
        Box(Modifier.weight(.90f), contentAlignment = Alignment.CenterEnd) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(choices[if (liquid) 0 else 1], Modifier.weight(1f, fill = false),
                    color = accentText, fontFamily = outfit, fontSize = 17.sp, lineHeight = 21.sp)
                Column(verticalArrangement = Arrangement.spacedBy((-4).dp)) {
                    Icon(Icons.Rounded.KeyboardArrowUp, null, Modifier.size(12.dp), tint = accentText)
                    Icon(Icons.Rounded.KeyboardArrowDown, null, Modifier.size(12.dp), tint = accentText)
                }
            }
            ActionMenu(menu, { menu = false }, overlap = true) {
                choices.forEachIndexed { index, name ->
                    val selected = liquid == (index == 0)
                    Row(Modifier.fillMaxWidth().selectable(selected, role = Role.RadioButton) {
                        library.changeMisc { copy(liquid = index == 0) }
                        menu = false
                    }.heightIn(min = 42.dp).padding(horizontal = 20.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        Box(Modifier.size(16.dp)) {
                            if (selected) Icon(Icons.Rounded.Check, null, tint = Color.White)
                        }
                        Text(name, fontFamily = outfit, fontSize = 17.sp, color = Color.White)
                    }
                }
            }
        }
    }
}
