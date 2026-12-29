package com.chandradev.interval

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import java.time.*
import kotlinx.coroutines.*

internal val statsShape = RoundedCornerShape(22.dp)
internal val statsTile = RoundedCornerShape(15.dp)

@Composable
internal fun StatisticsPage(library: Library, onOpen: OpenTitle) {
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("watch-time", android.content.Context.MODE_PRIVATE) }
    val kinds = library.content.kinds
    var today by remember { mutableStateOf(LocalDate.now()) }
    var revision by remember { mutableIntStateOf(0) }
    DisposableEffect(prefs) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> revision++ }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    LaunchedEffect(Unit) {
        while (isActive) {
            today = LocalDate.now()
            delay(30000)
        }
    }
    val sessions by produceState<List<WatchEvent>?>(null, revision, kinds) {
        value = withContext(Dispatchers.IO) { readSessions(prefs.all, kinds) }
    }
    val history = remember(library.titles, library.continuing.revision, today) { library.completions() }
    val events = remember(sessions, history) { sessions.orEmpty() + history }
    val years = remember(events, today) {
        (events.mapNotNull { it.day?.year }.filter { it <= today.year } + today.year).distinct().sortedDescending()
    }
    var selected by rememberSaveable { mutableIntStateOf(0) }
    val year = selected.takeIf { it > 0 } ?: today.year
    var annual by rememberSaveable { mutableStateOf(true) }
    val stats = remember(events, annual, year, today) { ViewingStats(events, year.takeIf { annual }, today) }
    val list = rememberLazyListState()
    val dock = LocalDockScroll.current
    DisposableEffect(dock, list) {
        dock.homeList = list
        onDispose { if (dock.homeList === list) dock.homeList = null }
    }
    val scope = rememberCoroutineScope()
    val reduced = library.reduceMotion
    val background = rememberDockBackdrop()
    val night = LocalNight.current
    var detail by remember { mutableStateOf<Pair<String, List<WatchEvent>>?>(null) }
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.matchParentSize().dockSource(background).background(pageColor)
            .background(Brush.verticalGradient(0f to sun.copy(if (night) .38f else .18f),
                .22f to sun.copy(.11f), .58f to Color.Transparent)))
        CompositionLocalProvider(LocalGlassSource provides background, LocalPosterGlass provides night) {
            Column(Modifier.fillMaxSize().statusBarsPadding()) {
                Row(Modifier.padding(horizontal = 16.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Statistics", Modifier.weight(1f), fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                    Row(Modifier.actionSurface(pill, actionColor).border(1.dp, Color.White.copy(.10f), pill),
                        verticalAlignment = Alignment.CenterVertically) {
                        IconButton({
                            scope.launch {
                                if (reduced) list.scrollToItem(2) else list.animateScrollToItem(2)
                            }
                        }, Modifier.size(44.dp), enabled = sessions != null) {
                            Icon(Icons.Rounded.ShowChart, "Monthly trends", Modifier.size(30.dp), tint = sun)
                        }
                        Box {
                            var menu by remember { mutableStateOf(false) }
                            Text(year.toString(), Modifier.clickable { menu = true }.padding(horizontal = 14.dp, vertical = 10.dp),
                                color = sun, fontSize = 18.sp, fontWeight = FontWeight.Medium)
                            ActionMenu(menu, { menu = false }) {
                                for (y in years) ActionItem(Icons.Rounded.CalendarMonth, y.toString(), y == year) {
                                    selected = y; annual = true; menu = false
                                }
                            }
                        }
                    }
                }
                if (sessions == null) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = accentText) }
                } else LazyColumn(state = list, modifier = Modifier.fillMaxSize().pullReturn(library.reduceMotion),
                    verticalArrangement = Arrangement.spacedBy(28.dp),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 158.dp)) {
                    item("overview") {
                        StatisticsCard(Icons.Rounded.LocalMovies, "In a Nutshell") {
                            PeriodSwitch("All Time", year.toString(), annual, reduced) { annual = it }
                            Overview(stats, kinds, reduced)
                        }
                    }
                    item("heat") {
                        Heatmap(stats, year, today, library.guideMonday, reduced) { day ->
                            detail = day.shortDay() to stats.days[day].orEmpty()
                        }
                    }
                    item("chart") {
                        MonthChart(stats, kinds, year, annual, reduced, { annual = it }) { label, rows ->
                            detail = label to rows
                        }
                    }
                    if (events.isEmpty()) item {
                        Text("Play a movie or episode to start tracking watch time.", color = pageMuted, fontSize = 14.sp)
                    }
                }
            }
        }
    }
    detail?.let { (heading, rows) ->
        ActionSheet({ detail = null }, { Text(heading) }, {
            if (rows.isEmpty()) Text("No activity", color = muted)
            val grouped = remember(rows) {
                rows.groupBy { it.key }.values.sortedByDescending { group -> group.sumOf { it.millis } }
            }
            val total = rows.sumOf { it.millis }
            if (total > 0) Text(durationText(total), color = sun, fontWeight = FontWeight.Medium)
            if (grouped.isNotEmpty()) LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
                items(grouped, key = { it.first().key }) { group ->
                    val event = group.first()
                    val title = library.find(event.id)
                    val ms = group.sumOf { it.millis }
                    val label = listOfNotNull(durationText(ms).takeIf { ms > 0 },
                        "Watched".takeIf { group.any { it.completed } }).joinToString(" · ")
                    Row(Modifier.fillMaxWidth().clickable(enabled = title != null) {
                        if (title != null) {
                            detail = null
                            onOpen(title, Rect.Zero)
                        }
                    }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (title != null) Poster(title, Modifier.size(40.dp, 60.dp).clip(RoundedCornerShape(6.dp)))
                        Column(Modifier.weight(1f)) {
                            Text(event.label, fontWeight = FontWeight.Medium)
                            Text(label, color = if (event.series) showColor else movieColor, fontSize = 14.sp)
                        }
                    }
                }
            }
        }, { GlassButton({ detail = null }) { Text("Done") } })
    }
}

@Composable
internal fun StatisticsCard(icon: ImageVector, label: String, action: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().glass(statsShape, sun.copy(.038f)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(icon, null, Modifier.size(21.dp))
            Text(label, Modifier.weight(1f), fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            action?.invoke()
        }
        content()
    }
}

@Composable
internal fun PeriodSwitch(left: String, right: String, second: Boolean, reduced: Boolean, change: (Boolean) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth().height(32.dp).background(pageText.copy(.105f), pill).padding(2.dp)) {
        val half = maxWidth / 2
        val x by animateDpAsState(if (second) half else 0.dp, tween(if (reduced) 0 else 210), label = "Period")
        Box(Modifier.offset(x = x).width(half).fillMaxHeight().background(Color.White.copy(if (LocalNight.current) .30f else .9f), pill))
        Row {
            listOf(left, right).forEachIndexed { index, name ->
                Box(Modifier.weight(1f).fillMaxHeight().clip(pill).semantics { selected = second == (index == 1) }
                    .clickable(role = Role.Tab) { change(index == 1) }, contentAlignment = Alignment.Center) {
                    Text(name, fontSize = 14.sp, fontWeight = if (second == (index == 1)) FontWeight.Medium else FontWeight.Normal)
                }
            }
        }
    }
}

@Composable
private fun Overview(stats: ViewingStats, kinds: List<Boolean>, reduced: Boolean) {
    Column(Modifier.fillMaxWidth().clip(statsTile)
        .background(Brush.horizontalGradient(listOf(movieColor.copy(.19f), showColor.copy(.12f))))
        .border(1.dp, pageText.copy(.09f), statsTile).padding(horizontal = 14.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            Icon(Icons.Rounded.Schedule, null, Modifier.size(14.dp), tint = pageText.copy(.6f))
            Text("Time Spent", fontSize = 13.sp, color = pageText.copy(.6f))
        }
        Crossfade(durationText(stats.time), animationSpec = tween(if (reduced) 0 else 190), label = "Watch time") {
            Text(it, Modifier.fillMaxWidth(), textAlign = TextAlign.Center, fontSize = 28.sp, lineHeight = 32.sp,
                fontWeight = FontWeight.SemiBold)
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        for (series in kinds) {
            val tint = if (series) showColor else movieColor
            Column(Modifier.weight(1f).heightIn(min = 96.dp).background(tint.copy(.19f), statsTile)
                .border(1.dp, pageText.copy(.09f), statsTile).padding(horizontal = 14.dp, vertical = 9.dp)) {
                Icon(if (series) Icons.Rounded.LiveTv else Icons.Rounded.Theaters, null, Modifier.size(16.dp), tint = tint)
                Text((if (series) stats.shows else stats.movies).toString(), fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                Text(if (series) "Shows" else "Movies", color = pageText.copy(.64f), fontSize = 13.sp)
                if (series) Text(stats.episodes.toString() + if (stats.episodes == 1) " episode" else " episodes",
                    color = pageText.copy(.64f), fontSize = 12.sp)
            }
        }
    }
    if (stats.rows.any { it.completed && it.millis == 0L } && stats.time == 0L)
        Text("Watch time only includes recorded playback.", fontSize = 13.sp, color = pageMuted)
}
