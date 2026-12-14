package com.chandradev.interval

import coil3.compose.AsyncImage
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.shape.RoundedCornerShape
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
    Row(Modifier.fillMaxWidth().selectableGroup().glass(pill).padding(2.dp)) {
        listOf("Details", "Episodes").forEachIndexed { index, name ->
            val active = episodes == (index == 1)
            val color by animateColorAsState(if (active) Color.White.copy(.28f) else Color.Transparent,
                label = "Selected segment")
            Box(Modifier.weight(1f).heightIn(min = 27.dp).clip(pill).background(color, pill)
                .selectable(active, role = Role.Tab) { select(index == 1) },
                contentAlignment = Alignment.Center) {
                Text(name, fontSize = 13.sp, fontWeight = if (active) FontWeight.Medium else FontWeight.Normal)
            }
        }
    }
}

@Composable
internal fun EpisodeList(
    title: Title, progress: Progress, tvdb: Enrichment?, toggle: (String) -> Unit
) {
    val facts = title.facts
    if (facts.seasons.isEmpty()) { Text("Episode information is not available yet.", color = muted); return }
    var season by rememberSaveable(facts.seasons.size) { mutableIntStateOf(1) }
    if (facts.seasons.size > 1) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (number in 1..facts.seasons.size) {
                FilterPill("Season $number", number == season) { season = number }
            }
        }
    }
    val tmdbRows = seasonRows(Provider.TMDB, title.tmdbId, season)
    val tvdbRows = seasonRows(Provider.TVDB, facts.tvdbId ?: tvdb?.seriesId, season)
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
                .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically) {
                val primary = tmdbRows?.optJSONObject(number.toString())
                val fallback = tvdbRows?.optJSONObject(number.toString())
                fun field(key: String) = primary?.text(key) ?: fallback?.text(key)
                val image = field("image")
                    ?: facts.backdrop ?: title.posterUrl
                AsyncImage(image, null, Modifier.width(100.dp).aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(10.dp)).background(ink), contentScale = ContentScale.Crop)
                Column(Modifier.weight(1f)) {
                    val name = field("name")
                    Text(if (name != null) "$number. $name" else "Episode $number",
                        fontSize = 15.sp, lineHeight = 19.sp)
                    displayDate(field("date"))?.let {
                        Text(it, fontSize = 12.sp, color = muted)
                    }
                    field("overview")?.let { synopsis ->
                        var expanded by remember(title.id, id) { mutableStateOf(false) }
                        Text(if (expanded) synopsis else "Synopsis", Modifier.clickable { expanded = !expanded }
                            .padding(vertical = 5.dp), fontSize = 12.sp, lineHeight = 16.sp,
                            color = if (expanded) muted else pink)
                    }
                }
                Icon(if (watched) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                    null, tint = if (watched) pink else Color.White.copy(.72f))
            }
            if (number != total) HorizontalDivider(Modifier.padding(start = 16.dp),
                thickness = .5.dp, color = Color.White.copy(.15f))
        }
    }
}

@Composable
private fun seasonRows(provider: Provider, series: Int?, season: Int): org.json.JSONObject? {
    val connections = LocalConnections.current
    if (series == null || !connections.enabled(provider)) return null
    return key(provider, series, season, connections.revision) {
        var rows by remember { mutableStateOf<org.json.JSONObject?>(null) }
        var attempt by remember { mutableIntStateOf(0) }
        var failure by remember { mutableStateOf<String?>(null) }
        LaunchedEffect(attempt) {
            failure = null
            try {
                rows = connections.season(provider, series, season)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                failure = providerHint(e)
            }
        }
        failure?.let { reason ->
            GlassButton({ attempt++ }, Modifier.padding(top = 8.dp)) {
                Text("${provider.label} · $reason  Retry", fontSize = 13.sp)
            }
        }
        rows
    }
}
