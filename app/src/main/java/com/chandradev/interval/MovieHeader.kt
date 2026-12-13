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
private val headerBackground = Brush.verticalGradient(listOf(Color(0xff19191b), Color(0xff1f1f21)))

@Composable
internal fun MovieHeader(
    section: Section, place: String, onPlace: (String) -> Unit,
    navigate: (Section) -> Unit, back: () -> Unit,
    controls: @Composable () -> Unit
) {
    var locations by remember { mutableStateOf(false) }
    var profile by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().background(headerBackground)
        .padding(top = maxOf(40.dp, WindowInsets.statusBars.asPaddingValues().calculateTopPadding()))) {
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 1.dp),
            verticalAlignment = Alignment.CenterVertically) {
            IconButton(back) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", Modifier.size(22.dp))
            }
            Box(Modifier.weight(1f).padding(start = 5.dp)) {
                Column(Modifier.clickable { locations = true }) {
                    Text(section.label, fontSize = 15.sp, lineHeight = 18.sp,
                        fontWeight = FontWeight.SemiBold, color = Color(0xffededee))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(place, fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium,
                            color = Color(0xffd2d2d7), maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false))
                        Spacer(Modifier.width(4.dp))
                        Icon(Icons.Rounded.KeyboardArrowDown, "Choose location", Modifier.size(14.dp))
                    }
                }
                DropdownMenu(expanded = locations, onDismissRequest = { locations = false }) {
                    places.forEach { city ->
                        DropdownMenuItem(text = { Text(city) }, onClick = {
                            onPlace(city)
                            locations = false
                        })
                    }
                }
            }
            Box(Modifier.padding(end = 5.dp)) {
                IconButton({ profile = true }) {
                    Box(Modifier.size(36.dp).clip(CircleShape)
                        .background(Brush.sweepGradient(listOf(Color(0xff444448), Color(0xff414143),
                            Color(0xff444448), Color(0xff454549), Color(0xff9389d0))))
                        .padding(2.dp).background(Color(0xffadadaf), CircleShape)) {
                        Icon(Icons.Rounded.Person, "Your library", Modifier.size(32.dp).offset(y = 3.dp),
                            tint = Color(0xff1e1e21))
                    }
                }
                DropdownMenu(expanded = profile, onDismissRequest = { profile = false }) {
                    listOf(Section.Watchlist, Section.Watched, Section.Favorites, Section.Shows).forEach { item ->
                        DropdownMenuItem(text = { Text(item.label) }, onClick = {
                            profile = false
                            navigate(item)
                        })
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
    newOnly: Boolean, onNew: (Boolean) -> Unit, upcoming: Boolean
) {
    var filtering by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
        .padding(horizontal = 16.dp, vertical = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterPill("Filters", languages.isNotEmpty() || newOnly, true) { filtering = true }
        languageChoices.take(2).forEach { lang ->
            FilterPill(lang, lang in languages) { onLanguages(languages.toggle(lang)) }
        }
        if (!upcoming) FilterPill("New Releases", newOnly) { onNew(!newOnly) }
        FilterPill("Garhwali", "Garhwali" in languages) { onLanguages(languages.toggle("Garhwali")) }
    }
    if (filtering) {
        var pending by remember { mutableStateOf(languages) }
        var recent by remember { mutableStateOf(newOnly) }
        AlertDialog(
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
                TextButton({
                    onLanguages(pending)
                    onNew(recent)
                    filtering = false
                }) { Text("Apply") }
            },
            dismissButton = {
                TextButton({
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
        Checkbox(checked, onCheckedChange = null)
    }
}

@Composable
private fun FilterPill(label: String, active: Boolean, filters: Boolean = false, click: () -> Unit) {
    Row(Modifier.clip(pill).background(if (active) Color.White else Color(0xff2e2e30))
        .border(1.dp, Color.White.copy(.18f), pill).clickable(onClick = click)
        .heightIn(min = 32.dp).padding(horizontal = 12.dp),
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
