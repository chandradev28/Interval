package com.chandradev.interval

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal val places = listOf("Connaught Place, New Delhi", "Bandra, Mumbai", "Indiranagar, Bengaluru")
private val languageChoices = listOf("Hindi", "English", "Garhwali")


@Composable
internal fun MovieHeader(
    section: Section, place: String, onPlace: (String) -> Unit,
    onProfile: () -> Unit, back: () -> Unit,
    controls: @Composable () -> Unit
) {
    var locations by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxWidth()
        .padding(top = maxOf(40.dp, WindowInsets.statusBars.asPaddingValues().calculateTopPadding()))) {
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 1.dp),
            verticalAlignment = Alignment.CenterVertically) {
            IconButton(back, Modifier.padding(horizontal = 8.dp).size(38.dp).glass(CircleShape)) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", Modifier.size(22.dp))
            }
            Box(Modifier.weight(1f).padding(start = 5.dp)) {
                Column(Modifier.clickable { locations = true }) {
                    Text(section.label, fontSize = 20.sp, lineHeight = 24.sp,
                        fontWeight = FontWeight.SemiBold, color = Color(0xffededee))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(place, fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium,
                            color = Color(0xffd2d2d7), maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false))
                        Spacer(Modifier.width(4.dp))
                        Icon(Icons.Rounded.KeyboardArrowDown, "Choose location", Modifier.size(14.dp))
                    }
                }
                GlassMenu(expanded = locations, onDismissRequest = { locations = false }) {
                    places.forEach { city ->
                        GlassItem(text = { Text(city) }, onClick = {
                            onPlace(city)
                            locations = false
                        })
                    }
                }
            }
            Box(Modifier.padding(end = 5.dp)) {
                IconButton(onProfile) {
                    Box(Modifier.size(36.dp).clip(CircleShape)
                        .background(Brush.sweepGradient(listOf(Color(0xffed9db4), Color(0xff9785b9),
                            Color(0xffed9db4), Color(0xff99688d), Color(0xff9389d0))))
                        .padding(2.dp).background(Color(0xfff1ddee), CircleShape)) {
                        Icon(Icons.Rounded.Person, "Profile and settings", Modifier.size(32.dp).offset(y = 3.dp),
                            tint = Color(0xff1e1e21))
                    }
                }
            }
        }
        controls()
    }
}

@Composable
internal fun MovieFilters(
    languages: Set<String>, onLanguages: (Set<String>) -> Unit,
    newOnly: Boolean, onNew: (Boolean) -> Unit, upcoming: Boolean, openUpcoming: () -> Unit
) {
    var filtering by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
        .padding(horizontal = 16.dp, vertical = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterPill("Filters", languages.isNotEmpty() || newOnly, true) { filtering = true }
        if (!upcoming) FilterPill("Upcoming", false, click = openUpcoming)
        languageChoices.take(2).forEach { lang ->
            FilterPill(lang, lang in languages) { onLanguages(languages.toggle(lang)) }
        }
        if (!upcoming) FilterPill("New Releases", newOnly) { onNew(!newOnly) }
        FilterPill("Garhwali", "Garhwali" in languages) { onLanguages(languages.toggle("Garhwali")) }
    }
    if (filtering) {
        var pending by remember { mutableStateOf(languages) }
        var recent by remember { mutableStateOf(newOnly) }
        GlassDialog(
            onDismissRequest = { filtering = false }, title = { Text("Filters") },
            text = {
                Column {
                    languageChoices.forEach { lang ->
                        FilterOption(lang, lang in pending) { pending = pending.toggle(lang) }
                    }
                    if (!upcoming) FilterOption("New Releases", recent) { recent = !recent }
                }
            },
            confirmButton = {
                GlassButton({
                    onLanguages(pending)
                    onNew(recent)
                    filtering = false
                }) { Text("Apply") }
            },
            dismissButton = {
                GlassButton({
                    pending = emptySet()
                    recent = false
                }) { Text("Reset") }
            }
        )
    }
}

@Composable
private fun FilterOption(label: String, checked: Boolean, toggle: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(checked, role = Role.Checkbox) { toggle() },
        verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        GlassSwitch(checked)
    }
}

@Composable
internal fun FilterPill(label: String, active: Boolean, filters: Boolean = false, click: () -> Unit) {
    Row(Modifier.glass(pill).background(if (active) Color.White.copy(.92f) else Color.Transparent).clickable(onClick = click)
        .heightIn(min = 37.dp).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        val tint = if (active) ink else Color.White
        if (filters) {
            Icon(Icons.Rounded.Tune, null, Modifier.size(12.dp), tint = tint)
            Spacer(Modifier.width(4.dp))
        }
        Text(label, fontSize = 13.5.sp, lineHeight = 17.sp, fontWeight = FontWeight.Medium, color = tint)
        if (filters) {
            Spacer(Modifier.width(4.dp))
            Icon(Icons.Rounded.KeyboardArrowDown, null, Modifier.size(16.dp), tint = tint)
        }
    }
}
