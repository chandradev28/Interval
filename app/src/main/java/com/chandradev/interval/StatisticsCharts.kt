package com.chandradev.interval

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import java.time.*
import java.time.format.TextStyle
import java.util.Locale
import kotlinx.coroutines.*

import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.ceil

@Composable
internal fun Heatmap(stats: ViewingStats, year: Int, today: LocalDate, monday: Boolean,
    reduced: Boolean, inspect: (LocalDate) -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val end = if (stats.year == null || year == today.year) YearMonth.from(today) else YearMonth.of(year, 12)
    val start = if (stats.year != null) YearMonth.of(year, 1) else
        stats.days.keys.minOrNull()?.let { YearMonth.from(it).withMonth(1) } ?: YearMonth.of(today.year, 1)
    val months = remember(start, end) {
        generateSequence(start) { it.plusMonths(1) }.takeWhile { it <= end }.toList()
    }
    // Compose at most one year per page, even for long all-time histories.
    val pages = remember(months, expanded) {
        if (expanded) months.groupBy { it.year }.values.toList()
        else months.asReversed().chunked(2).asReversed().map { it.asReversed() }
    }
    val current = stats.current
    val best = stats.best
    StatisticsCard(Icons.Rounded.CalendarMonth, "Heatmap", {
        IconButton({ expanded = !expanded }, Modifier.size(40.dp, 28.dp).border(1.dp, pageText.copy(.1f), pill)) {
            Icon(if (expanded) Icons.Rounded.ViewCarousel else Icons.Rounded.GridView,
                if (expanded) "Show two months" else "Show year grid", Modifier.size(17.dp), tint = accentText)
        }
    }) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f).background(sun.copy(.17f), statsTile).padding(12.dp)) {
                Text("Active Days", fontSize = 13.sp, color = pageText.copy(.66f))
                Text(stats.days.size.toString(), fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            }
            Column(Modifier.weight(1f).padding(vertical = 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.LocalFireDepartment, null, Modifier.size(20.dp), tint = Color(0xffff644d))
                    Text("Activity Streak", fontSize = 13.sp, color = pageText.copy(.7f))
                }
                Text("Current $current  ·  Best $best", fontSize = 13.sp, fontWeight = FontWeight.Medium)
            }
        }
        if (pages.isNotEmpty()) key(start, end, stats.year, expanded) {
            val pager = rememberPagerState(initialPage = pages.lastIndex) { pages.size }
            val scope = rememberCoroutineScope()
            @Composable fun MonthPair(pair: List<YearMonth>) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    for (month in pair) {
                        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(month.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH) +
                                if (stats.year == null) " " + month.year else "",
                                fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.height(6.dp))
                            MonthCells(month, monday, today, stats.days, inspect)
                        }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
            Box(Modifier.fillMaxWidth().animateContentSize(tween(if (reduced) 0 else 220))) {
                HorizontalPager(pager, pageSpacing = 12.dp) { index ->
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        pages[index].chunked(2).forEach { MonthPair(it) }
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Legend", Modifier.weight(1f), fontSize = 13.sp, color = pageMuted, fontWeight = FontWeight.Medium)
                if (pages.size > 1) {
                    for (direction in listOf(-1, 1)) {
                        val target = pager.currentPage + direction
                        IconButton({
                            scope.launch {
                                if (reduced) pager.scrollToPage(target) else pager.animateScrollToPage(target)
                            }
                        }, Modifier.size(32.dp), enabled = target in pages.indices) {
                            Icon(if (direction < 0) Icons.Rounded.ChevronLeft else Icons.Rounded.ChevronRight,
                                if (direction < 0) "Earlier months" else "Later months")
                        }
                    }
                }
            }
        }
        val labels = listOf("Movies" to movieColor, "Shows" to showColor, "Mixed" to sun, "No activity" to pageText.copy(.15f))
        for (group in labels.chunked(3)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for ((text, color) in group) {
                    Row(Modifier.background(pageText.copy(.06f), pill).padding(horizontal = 7.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(12.dp).background(color, RoundedCornerShape(3.dp)))
                        Text(text, Modifier.padding(start = 5.dp), fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun MonthCells(month: YearMonth, monday: Boolean, today: LocalDate,
    days: Map<LocalDate, List<WatchEvent>>, inspect: (LocalDate) -> Unit) {
    val leading = monthOffset(month, monday)
    for (week in 0..5) {
        Row(Modifier.fillMaxWidth()) {
            for (column in 0..6) {
                val number = week * 7 + column - leading + 1
                val cell = Modifier.weight(1f).aspectRatio(1f).padding(1.4.dp)
                if (number !in 1..month.lengthOfMonth()) {
                    Spacer(cell)
                    continue
                }
                val day = month.atDay(number)
                val (tint, activity) = when (days[day].orEmpty().activity()) {
                    DayActivity.MIXED -> sun to "movies and shows"
                    DayActivity.MOVIES -> movieColor to "movies"
                    DayActivity.SHOWS -> showColor to "shows"
                    DayActivity.NONE -> pageText.copy(if (day > today) .035f else .10f) to "no activity"
                }
                val label = day.shortDay() + " " + activity
                val shape = RoundedCornerShape(3.dp)
                Box(cell.clip(shape).background(tint)
                    .then(if (day == today) Modifier.border(1.dp, pageText.copy(.55f), shape) else Modifier)
                    .semantics { contentDescription = label }.clickable(enabled = day <= today) { inspect(day) })
            }
        }
    }
}

internal fun chartValue(amount: Long, time: Boolean): String {
    if (!time) return amount.toString()
    val minutes = amount / 60000
    return when {
        minutes >= 60 -> (minutes / 60).toString() + "h " + minutes % 60 + "m"
        minutes > 0 -> minutes.toString() + "m"
        amount >= 1000 -> (amount / 1000).toString() + "s"
        amount > 0 -> "<1s"
        else -> "0m"
    }
}

@Composable
internal fun MonthChart(stats: ViewingStats, kinds: List<Boolean>, year: Int, annual: Boolean,
    reduced: Boolean, choose: (Boolean) -> Unit, inspect: (String, List<WatchEvent>) -> Unit) {
    var time by rememberSaveable { mutableStateOf(true) }
    var hidden by rememberSaveable { mutableIntStateOf(-1) }
    val visible = kinds.filter { kinds.size == 1 || hidden != (if (it) 1 else 0) }
    val totals = remember(stats, time, visible) { visible.associateWith { stats.monthly(it, time) } }
    StatisticsCard(Icons.Rounded.PieChart, if (time) "Time Spent by Month" else "Completions by Month") {
        PeriodSwitch("All Time", year.toString(), annual, reduced, choose)
        PeriodSwitch("Completions", "Time Spent", time, reduced) { time = it }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (series in kinds) {
                val active = series in visible
                val color = if (series) showColor else movieColor
                Row(Modifier.clip(pill).background(if (active) color.copy(.49f) else pageText.copy(.08f))
                    .border(1.dp, pageText.copy(.16f), pill).semantics { selected = active }
                    .clickable(enabled = kinds.size == 2) {
                        hidden = if (!active || visible.size == 1) -1 else if (series) 1 else 0
                    }.padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(if (series) Icons.Rounded.LiveTv else Icons.Rounded.Theaters, null, Modifier.size(16.dp))
                    Text(if (series) "Shows" else "Movies", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
        Column {
            Text("Total", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = pageMuted)
            Row(Modifier.padding(top = 4.dp)) {
                for ((series, values) in totals) {
                    val color = if (series) showColor else movieColor
                    Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(8.dp).background(color, pill))
                        Text(if (series) " Episodes " else " Movies ", fontSize = 12.sp, color = pageText.copy(.7f))
                        Text(chartValue(values.sum(), time), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = color)
                    }
                }
            }
        }
        MonthlyLines(totals, time, reduced) { index ->
            val label = Month.of(index).getDisplayName(TextStyle.FULL, Locale.ENGLISH) + if (annual) " $year" else " · All Time"
            val rows = stats.months[index].orEmpty().filter { it.series in visible &&
                if (time) it.millis > 0 else it.completed && it.unit != "show" }
            inspect(label, rows)
        }
    }
}

@Composable
private fun MonthlyLines(values: Map<Boolean, List<Long>>, time: Boolean, reduced: Boolean, inspect: (Int) -> Unit) {
    val max = values.values.maxOfOrNull { it.maxOrNull() ?: 0L } ?: 0L
    val divisor = when {
        !time -> 1L
        max >= 3600000 -> 3600000L
        max >= 60000 -> 60000L
        else -> 1000L
    }
    val suffix = when (divisor) { 3600000L -> "h"; 60000L -> "m"; 1000L -> "s"; else -> "" }
    val step = ceil(max.toDouble() / divisor / 3).toLong().coerceAtLeast(1)
    val movie = movieColor
    val show = showColor
    val line = pageText.copy(.07f)
    val progress = remember { Animatable(0f) }
    LaunchedEffect(values, time, reduced) {
        if (reduced) progress.snapTo(1f) else {
            progress.snapTo(.1f)
            progress.animateTo(1f, tween(300))
        }
    }
    Row(Modifier.fillMaxWidth().height(238.dp)) {
        Box(Modifier.weight(1f).fillMaxHeight()) {
            Canvas(Modifier.matchParentSize().padding(top = 10.dp, bottom = 26.dp)) {
                val slot = size.width / 12
                for (i in 0..3) drawLine(line, Offset(0f, i * size.height / 3), Offset(size.width, i * size.height / 3))
                for ((series, amounts) in values) {
                    val color = if (series) show else movie
                    val path = Path()
                    var previous = 0f
                    amounts.forEachIndexed { i, amount ->
                        val x = (i + .5f) * slot
                        val y = size.height * (1 - progress.value * amount.toFloat() / divisor / (3 * step))
                        if (i == 0) path.moveTo(x, y)
                        else path.cubicTo(x - slot * .5f, previous, x - slot * .5f, y, x, y)
                        previous = y
                        if (amount > 0) drawCircle(color, 2.5.dp.toPx(), Offset(x, y))
                    }
                    drawPath(path, color, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
                    path.lineTo(11.5f * slot, size.height)
                    path.lineTo(slot * .5f, size.height)
                    path.close()
                    drawPath(path, Brush.verticalGradient(listOf(color.copy(.32f), Color.Transparent)))
                }
            }
            Row(Modifier.fillMaxSize()) {
                for (i in 1..12) {
                    val month = Month.of(i).getDisplayName(TextStyle.FULL, Locale.ENGLISH)
                    val label = month + values.entries.joinToString { (series, amounts) ->
                        (if (series) " episodes " else " movies ") + chartValue(amounts[i-1], time)
                    }
                    Box(Modifier.weight(1f).fillMaxHeight().semantics { contentDescription = label }
                        .clickable { inspect(i) }, contentAlignment = Alignment.BottomCenter) {
                        Text(month.take(1), color = pageMuted, fontSize = 12.sp)
                    }
                }
            }
        }
        Column(Modifier.fillMaxHeight().padding(start = 6.dp, bottom = 16.dp), verticalArrangement = Arrangement.SpaceBetween) {
            for (i in 3 downTo 0) Text((step * i).toString() + suffix, color = pageMuted, fontSize = 12.sp)
        }
    }
}
