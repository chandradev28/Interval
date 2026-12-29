package com.chandradev.interval

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val guideDayName = DateTimeFormatter.ofPattern("EEE", Locale.ENGLISH)
private val guideDate = DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.ENGLISH)
private val guideTime = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH)

@Composable
internal fun WeeklyTvGuide(library: Library, onOpen: OpenTitle, settings: () -> Unit) {
    val api = LocalConnections.current
    val connected = api.enabled(Provider.TMDB)
    val networks = remember(library.pinnedBrands) {
        favoriteNetworkGroups(library.pinnedBrands, null, "Selected", library::networkLabel)["Selected"].orEmpty()
    }
    val providers = library.guideProviders
    val otherMarkets = (library.watchMarkets - library.market).associateWith { library.servicesFor(it, true) }
        .filterValues { it.isNotEmpty() }
    val configured = networks.isNotEmpty() || providers.isNotEmpty() || otherMarkets.isNotEmpty()
    var today by remember { mutableStateOf(LocalDate.now()) }
    var refresh by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            repeat(10) {
                delay(60_000)
                today = LocalDate.now()
            }
            refresh++
        }
    }
    val days = remember(today, library.guideMonday) { guideWeek(today, library.guideMonday) }
    var epoch by rememberSaveable(today, library.guideMonday) { mutableLongStateOf(today.toEpochDay()) }
    val day = days.find { it.toEpochDay() == epoch } ?: days.first()
    val market = library.market
    val schedule = remember(days, networks, providers, otherMarkets, market, api.revision, ZoneId.systemDefault(), refresh) {
        GuideSchedule(networks, providers, market, api.enabled(Provider.MDBLIST), api::query, otherMarkets) {
            api.showDates(it, days.first(), days.last())
        }
    }
    var result by remember(day, networks, providers, otherMarkets, market, api.revision) { mutableStateOf<GuideDay?>(null) }
    var loading by remember(day, schedule) { mutableStateOf(connected && configured) }
    LaunchedEffect(schedule, day) {
        if (!connected || !configured) return@LaunchedEffect
        delay(150)
        val previous = result
        result = schedule.load(day) { partial ->
            if (previous == null && partial.groups.isNotEmpty()) result = partial
        }
        loading = false
    }
    val list = rememberLazyListState()
    BindCollectionScroll(list)
    LaunchedEffect(day) { list.scrollToItem(0) }
    Column(Modifier.fillMaxSize().background(pageColor).statusBarsPadding()) {
        Box(Modifier.fillMaxWidth().height(44.dp), contentAlignment = Alignment.Center) {
            Text("TV Guide", fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold)
        }
        GuideDates(days, day, library.reduceMotion) { epoch = it.toEpochDay() }
        val data = result
        LazyColumn(Modifier.fillMaxSize().pullReturn(library.reduceMotion), state = list, contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 110.dp)) {
            data?.groups?.forEach { group ->
                val source = group.source
                val key = "${source.provider}/${source.id}"
                item("header/$key") { GuideHeading(source, group.episodes.size) }
                items(group.episodes, key = { "$key/${it.title.id}/${it.season}/${it.episode}" }) {
                    GuideEpisode(it, onOpen)
                }
            }
            item("status") {
                Column(Modifier.fillMaxWidth().padding(top = 10.dp)) {
                    when {
                        !connected || !configured -> {
                            Text(if (!connected) "Connect TMDB to load the TV Guide."
                                else "Choose favorite TV networks or watch providers under Shows to see their schedules.",
                                color = pageMuted, fontSize = 15.sp, lineHeight = 20.sp)
                            TextButton(settings) { Text("Open Settings", color = accentText) }
                        }
                        loading -> Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(Modifier.size(22.dp), color = showColor, strokeWidth = 2.dp)
                        }
                        data != null -> {
                            if (data.empty > 0) {
                                val noun = if (providers.isEmpty() && otherMarkets.isEmpty()) "favorite network" else "selected service"
                                val label = if (data.empty == 1) "$noun has" else "${noun}s have"
                                Text("${data.empty} $label nothing on this day.", fontSize = 13.sp, color = pageMuted)
                            }
                            if (data.issue) {
                                Text("Some schedules couldn’t load.", color = pageMuted, fontSize = 14.sp)
                                TextButton({ refresh++ }) { Text("Retry", color = accentText) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GuideDates(days: List<LocalDate>, selected: LocalDate, reduced: Boolean, pick: (LocalDate) -> Unit) {
    val index = days.indexOf(selected)
    val strip = rememberLazyListState(initialFirstVisibleItemIndex = (index - 1).coerceAtLeast(0))
    LaunchedEffect(days, selected) {
        val layout = strip.layoutInfo
        if (layout.visibleItemsInfo.any { it.index == index && it.offset >= 0 &&
                it.offset + it.size <= layout.viewportEndOffset - layout.afterContentPadding }) return@LaunchedEffect
        val start = (index - 1).coerceAtLeast(0)
        if (reduced) strip.scrollToItem(start) else strip.animateScrollToItem(start)
    }
    LazyRow(Modifier.fillMaxWidth().selectableGroup(), state = strip,
        contentPadding = PaddingValues(16.dp, 20.dp, 16.dp, 28.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(days, key = { it.toEpochDay() }) { date ->
            val chosen = date == selected
            val base = if (LocalNight.current) Color(0xff212121) else cardColor
            val tint by animateColorAsState(if (chosen) lerp(Color(0xff212121), showColor, .56f) else base,
                tween(if (reduced) 0 else 230), label = "Guide date")
            val shape = RoundedCornerShape(12.dp)
            Column(Modifier.width(52.dp).heightIn(min = 60.dp).actionSurface(shape, tint)
                .border(1.dp, pageText.copy(if (chosen) .20f else .10f), shape)
                .selectable(chosen, role = Role.Tab) { pick(date) }
                .semantics { contentDescription = date.format(guideDate) }
                .padding(top = 5.dp, bottom = 5.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(date.format(guideDayName).uppercase(Locale.ENGLISH), fontSize = 12.sp, lineHeight = 16.sp,
                    color = if (chosen) Color.White else pageMuted)
                Text(date.dayOfMonth.toString(), fontSize = 21.sp, lineHeight = 25.sp,
                    color = if (chosen) Color.White else pageText, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(2.dp))
                Box(Modifier.size(5.dp).background(if (chosen) showColor else Color.Transparent, CircleShape))
            }
        }
    }
}

@Composable
private fun GuideHeading(source: GuideSource, count: Int) {
    val network = if (source.provider) null else rememberBrand(Directory.Network, BrowseOption(source.id, source.name)).data
    val logo = network?.image ?: source.logo
    Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(48.dp, 26.dp).clip(RoundedCornerShape(6.dp)).background(Color.White),
            contentAlignment = Alignment.Center) {
            if (logo == null) Icon(Icons.Rounded.LiveTv, null, Modifier.size(17.dp), tint = Color.Black)
            else AsyncImage(logo, null, Modifier.fillMaxSize().padding(2.dp), contentScale = ContentScale.Fit)
        }
        val label = if (source.brand == "primevideo") "Prime Video" else network?.label ?: source.name
        Text(label, Modifier.weight(1f).padding(horizontal = 6.dp),
            fontWeight = FontWeight.Bold, fontSize = 17.sp, lineHeight = 21.sp)
        Text(if (count == 1) "1 episode" else "$count episodes", fontSize = 12.sp, color = pageMuted)
    }
}

@Composable
private fun GuideEpisode(event: Release, onOpen: OpenTitle) {
    val bounds = remember { mutableStateOf(Rect.Zero) }
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { onOpen(event.title, bounds.value) }
        .padding(bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(event.airtime?.format(guideTime) ?: "TBA", Modifier.width(70.dp), color = pageMuted, fontSize = 15.sp)
        Poster(event.title, Modifier.size(64.dp, 96.dp).posterBounds(bounds).clip(RoundedCornerShape(9.dp)), RoundedCornerShape(9.dp))
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(event.title.name, fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold,
                maxLines = 3, overflow = TextOverflow.Ellipsis)
            val number = String.format(Locale.ENGLISH, "S%02d | E%02d", event.season, event.episode)
            val name = event.episodeName ?: "Episode ${event.episode}"
            Text("$number  $name", fontSize = 12.sp, lineHeight = 16.sp, color = pageMuted,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}
