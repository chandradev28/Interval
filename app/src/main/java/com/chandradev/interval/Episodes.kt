package com.chandradev.interval

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun EpisodeTabs(episodes: Boolean, select: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().selectableGroup().clip(pill)
        .background(Color.White.copy(.13f)).padding(2.dp)) {
        listOf("Details", "Episodes").forEachIndexed { index, name ->
            val active = episodes == (index == 1)
            val color by animateColorAsState(if (active) Color.White.copy(.28f) else Color.Transparent,
                label = "Selected segment")
            Box(Modifier.weight(1f).heightIn(min = 27.dp).clip(pill).background(color)
                .selectable(active, role = Role.Tab) { select(index == 1) },
                contentAlignment = Alignment.Center) {
                Text(name, fontSize = 13.sp, fontWeight = if (active) FontWeight.Medium else FontWeight.Normal)
            }
        }
    }
}

@Composable
internal fun EpisodeList(
    facts: TitleFacts, progress: Progress, names: Map<String, String>, toggle: (String) -> Unit
) {
    var season by rememberSaveable { mutableIntStateOf(1) }
    if (facts.seasons.size > 1) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (number in 1..facts.seasons.size) {
                FilterChip(number == season, { season = number }, { Text("Season $number") }, shape = pill)
            }
        }
    }
    val total = facts.seasons[season - 1]
    val done = (1..total).count { "S${season}E$it" in progress.episodes }
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text("Season $season", fontWeight = FontWeight.SemiBold)
        Text("$done of $total watched", color = Color.White.copy(.78f), fontSize = 14.sp)
    }
    Column(Modifier.fillMaxWidth().glass()) {
        for (number in 1..total) {
            val id = "S${season}E$number"
            val watched = id in progress.episodes
            Row(Modifier.fillMaxWidth().toggleable(watched, role = Role.Checkbox) { toggle(id) }
                .heightIn(min = 56.dp).padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically) {
                val name = names[id] ?: facts.episodeNames.getOrNull(number - 1)
                Text(if (name != null) "$number.  $name" else "Episode $number",
                    modifier = Modifier.weight(1f), fontSize = 15.sp)
                Icon(if (watched) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                    null, tint = if (watched) pink else Color.White.copy(.72f))
            }
            if (number != total) HorizontalDivider(Modifier.padding(start = 16.dp),
                thickness = .5.dp, color = Color.White.copy(.15f))
        }
    }
}
