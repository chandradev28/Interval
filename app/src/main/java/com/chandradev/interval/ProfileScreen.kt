package com.chandradev.interval

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

internal val profileGrey = Color(0xff99999f)
internal val charcoal = Color(0xff1c1c1e)
private val profileCorner = RoundedCornerShape(14.dp)

@Composable
internal fun ProfilePage(library: Library, clock: ForegroundClock, onOpen: OpenTitle) {
    val list = rememberLazyListState()
    val dock = LocalDockScroll.current
    DisposableEffect(list, dock) {
        dock.homeList = list
        onDispose { if (dock.homeList === list) dock.homeList = null }
    }
    var today by remember { mutableStateOf(LocalDate.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60000L)
            today = LocalDate.now()
        }
    }
    val summary by remember(library, today) {
        derivedStateOf {
            library.ratingRevision
            library.summary(today.year)
        }
    }
    var yearly by rememberSaveable { mutableStateOf(false) }
    var activity by rememberSaveable { mutableStateOf<String?>(null) }
    var spot by rememberSaveable { mutableIntStateOf(-1) }
    var monthOpen by rememberSaveable { mutableStateOf(false) }
    val recent = summary.events
    LazyColumn(Modifier.fillMaxSize().background(pageColor).pullReturn(library.reduceMotion, sun.copy(.46f)), state = list,
        contentPadding = PaddingValues(bottom = 185.dp)) {
        item("identity") {
            ProfileIdentity(library, summary, today, { monthOpen = true }) { activity = it }
        }
        item("totals") {
            CompositionLocalProvider(LocalContentColor provides Color.White) {
                ProfileStats(clock, library.content.kinds, if (yearly) summary.yearly else summary.overall, today.year,
                    yearly, library.reduceMotion) { yearly = it }
            }
        }
        if (false in library.content.kinds) item("picks") {
            ShapedMe(library) { spot = it }
        }
        item("recent") {
            Row(Modifier.padding(start = 16.dp, top = 29.dp, bottom = 9.dp).clip(pill)
                .clickable(enabled = recent.isNotEmpty()) { activity = "Recent Activity" }.heightIn(min = 36.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Star, null, Modifier.size(22.dp), tint = sun)
                Text("Recent Activity", Modifier.padding(start = 7.dp), fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                if (recent.isNotEmpty()) Icon(Icons.Rounded.ChevronRight, "View activity", tint = profileGrey)
            }
            if (recent.isEmpty()) Text("Your watches and likes will appear here.", Modifier.padding(horizontal = 16.dp),
                color = profileGrey, fontSize = 14.sp)
            else LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(horizontal = 16.dp)) {
                items(recent.take(12)) { event -> CompositionLocalProvider(LocalContentColor provides Color.White) { ActivityCard(event, Modifier.width(280.dp), onOpen) } }
            }
        }
    }
    if (spot >= 0) SpotPicker(spot, library) { spot = -1 }
    if (monthOpen) ActivityCalendar(summary.days, today) { monthOpen = false }
    activity?.let { label ->
        val rows = when (label) {
            "Likes" -> library.titles.filter { it.id in library.liked }.map {
                ProfileEvent(it, "Liked", library.actionTime(it.id, "liked"))
            }.sortedByDescending { it.time }
            "Favorites" -> library.titles.filter { it.id in library.favorites }.map {
                ProfileEvent(it, "Favorited", library.actionTime(it.id, "favorite"))
            }.sortedByDescending { it.time }
            else -> recent
        }
        ProfileSheet(label, { activity = null }) {
            LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(16.dp)) {
                items(rows) { event ->
                    ActivityCard(event, Modifier.fillMaxWidth()) { work, rect ->
                        activity = null
                        onOpen(work, rect)
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileIdentity(library: Library, summary: ProfileSummary, today: LocalDate,
    calendar: () -> Unit, activity: (String) -> Unit) {
    val context = LocalContext.current
    val joined = remember(context) {
        @Suppress("DEPRECATION")
        val installed = context.packageManager.getPackageInfo(context.packageName, 0).firstInstallTime
        Instant.ofEpochMilli(installed).atZone(ZoneId.systemDefault())
            .format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH))
    }
    var menu by remember { mutableStateOf(false) }
    var edit by rememberSaveable { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            try {
                val resolver = context.contentResolver
                resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                val previous = library.photo
                library.choosePhoto(uri.toString())
                if (previous != null && previous != uri.toString()) runCatching {
                    resolver.releasePersistableUriPermission(Uri.parse(previous), Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            } catch (_: SecurityException) {
                Toast.makeText(context, "Choose a photo available on this device.", Toast.LENGTH_SHORT).show()
            }
        }
    }
    val pick = { picker.launch(arrayOf("image/*")) }
    val profileArt = rememberDockBackdrop()
    Box(Modifier.fillMaxWidth().height(316.dp)) {
        Box(Modifier.fillMaxWidth().height(270.dp).dockSource(profileArt).background(Brush.verticalGradient(
            0f to sun.copy(.46f), .36f to sun.copy(.22f), 1f to pageColor)))
        Box(Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(top = 8.dp, end = 16.dp)) {
            Box(Modifier.size(54.dp, 44.dp).actionSurface(pill, charcoal, profileArt).clickable { menu = true },
                contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.MoreHoriz, "Profile options", tint = sun)
            }
            ActionMenu(menu, { menu = false }, overlap = true) {
                ActionItem(Icons.Outlined.Edit, "Edit Profile") {
                    menu = false
                    edit = true
                }
            }
        }
        Box(Modifier.align(Alignment.BottomStart).padding(start = 16.dp).size(104.dp)
            .background(Color.Black, CircleShape).padding(4.dp).clip(CircleShape)
            .background(Color(0xff232326)).clickable(role = Role.Button, onClick = pick),
            contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Person, "Choose profile picture", Modifier.size(54.dp), tint = profileGrey)
            library.photo?.let { AsyncImage(it, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop) }
        }
    }
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 15.dp)) {
        Column(Modifier.weight(1f).padding(end = 6.dp)) {
            Text(library.displayName, Modifier.clickable { edit = true }, fontWeight = FontWeight.SemiBold,
                fontSize = 22.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (library.handle.isNotBlank()) Text("@${library.handle}", color = profileGrey, fontSize = 14.sp)
            Spacer(Modifier.height(6.dp))
            ProfileLine(Icons.Rounded.LocalFireDepartment, "${currentStreak(summary.days.keys, today)}-day streak",
                Color(0xffff9135))
            ProfileLine(Icons.Rounded.DateRange, "Joined $joined", profileGrey)
        }
        Column(Modifier.width(116.dp).clickable(role = Role.Button, onClick = calendar)) {
            Text(today.format(DateTimeFormatter.ofPattern("MMM", Locale.ENGLISH)), color = profileGrey, fontSize = 12.sp)
            Spacer(Modifier.height(5.dp))
            Heatmap(YearMonth.from(today), summary.days, today)
        }
    }
    Row(Modifier.padding(start = 16.dp, top = 16.dp, bottom = 24.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        CountBadge(library.titles.count { it.id in library.liked }, "like") { activity("Likes") }
        CountBadge(library.titles.count { it.id in library.favorites }, "favorite") { activity("Favorites") }
    }
    if (edit) {
        var draft by rememberSaveable { mutableStateOf(library.displayName) }
        var handle by rememberSaveable { mutableStateOf(library.handle) }
        ActionSheet({ edit = false }, { Text("Edit Profile") }, {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.size(64.dp).actionSurface(CircleShape, charcoal).clickable(onClick = pick),
                        contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Person, "Choose picture", tint = profileGrey)
                        library.photo?.let { AsyncImage(it, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop) }
                    }
                    TextButton(onClick = pick, modifier = Modifier.weight(1f)) {
                        Text(if (library.photo == null) "Add photo" else "Change photo", color = sun)
                    }
                    library.photo?.let { old ->
                        IconButton(onClick = {
                            library.choosePhoto(null)
                            runCatching { context.contentResolver.releasePersistableUriPermission(Uri.parse(old),
                                Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                        }) { Icon(Icons.Rounded.DeleteOutline, "Remove photo", tint = Color(0xffff676c)) }
                    }
                }
                OutlinedTextField(draft, { draft = it.take(32) }, singleLine = true, shape = profileCorner,
                    label = { Text("Display name") })
                OutlinedTextField(handle, { handle = it.filter { c -> c.isLetterOrDigit() || c == '_' || c == '.' }.take(24) },
                    singleLine = true, shape = profileCorner, prefix = { Text("@") }, label = { Text("Handle (optional)") })
            }
        }, confirmButton = {
            GlassButton({ library.rename(draft, handle); edit = false }, enabled = draft.isNotBlank()) { Text("Save") }
        })
    }
}

@Composable
private fun ProfileLine(icon: ImageVector, label: String, tint: Color) {
    Row(Modifier.heightIn(min = 26.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(15.dp), tint = tint)
        Text(label, Modifier.padding(start = 7.dp), fontSize = 13.sp, color = profileGrey)
    }
}

@Composable
private fun CountBadge(count: Int, label: String, click: () -> Unit) {
    Text("$count $label" + if (count == 1) "" else "s",
        Modifier.actionSurface(pill, charcoal).clickable(enabled = count > 0, onClick = click)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        color = profileGrey, fontSize = 13.sp)
}

@Composable
private fun Heatmap(month: YearMonth, counts: Map<LocalDate, Int>, today: LocalDate) {
    val first = month.atDay(1).dayOfWeek.value % 7
    val cells = month.lengthOfMonth() + first
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        repeat((cells + 6) / 7) { week ->
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                repeat(7) { day ->
                    val number = 1 + week * 7 + day - first
                    val date = if (month.isValidDay(number)) month.atDay(number) else null
                    val count = if (date == null) 0 else counts[date] ?: 0
                    val color = when {
                        date == null -> Color.Transparent
                        date > today -> Color(0xff141415)
                        count == 0 -> charcoal
                        count == 1 -> movieColor
                        count < 4 -> Color(0xff36afff)
                        else -> Color(0xff9cddff)
                    }
                    Box(Modifier.weight(1f).aspectRatio(1f).background(color, RoundedCornerShape(3.dp))
                        .semantics { if (date != null) contentDescription = "$date, $count activities" })
                }
            }
        }
    }
}

@Composable
private fun ActivityCalendar(counts: Map<LocalDate, Int>, today: LocalDate, close: () -> Unit) {
    var offset by rememberSaveable { mutableIntStateOf(0) }
    val month = YearMonth.from(today).minusMonths(offset.toLong())
    ActionSheet(close, { Text("Activity") }, {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton({ offset++ }) { Icon(Icons.Rounded.ChevronLeft, "Previous month") }
                Text(month.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH)),
                    Modifier.weight(1f), textAlign = TextAlign.Center)
                IconButton({ offset-- }, enabled = offset > 0) { Icon(Icons.Rounded.ChevronRight, "Next month") }
            }
            Heatmap(month, counts, today)
            val active = counts.keys.count { YearMonth.from(it) == month }
            Text("$active active days", Modifier.padding(top = 12.dp), color = muted, fontSize = 14.sp)
            Text("Brighter squares mean more activity.", color = muted, fontSize = 13.sp)
        }
    }, confirmButton = { GlassButton(close) { Text("Done") } })
}

@Composable
private fun ProfileStats(clock: ForegroundClock, kinds: List<Boolean>, counts: WatchTotals, year: Int, yearly: Boolean,
    reduced: Boolean, choose: (Boolean) -> Unit) {
    val period = year.takeIf { yearly }
    var time by remember(period) { mutableStateOf(durationText(clock.millis(period))) }
    LaunchedEffect(period) {
        while (true) {
            time = durationText(clock.millis(period))
            delay(1000L)
        }
    }
    Column(Modifier.padding(horizontal = 16.dp)) {
        BoxWithConstraints(Modifier.fillMaxWidth().height(32.dp).background(charcoal, pill).padding(2.dp)) {
            val half = maxWidth / 2
            val left by animateDpAsState(if (yearly) half else 0.dp, tween(if (reduced) 0 else 230), label = "Time range")
            Box(Modifier.offset(x = left).width(half).fillMaxHeight().background(Color(0xff56565b), pill))
            Row {
                listOf("All Time", year.toString()).forEachIndexed { i, label ->
                    Box(Modifier.weight(1f).fillMaxHeight().clip(pill).clickable(role = Role.Tab) { choose(i == 1) },
                        contentAlignment = Alignment.Center) {
                        Text(label, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Column(Modifier.fillMaxWidth().background(Brush.horizontalGradient(listOf(Color(0xff001b31),
            Color(0xff0b101d), Color(0xff150409))), profileCorner).padding(horizontal = 14.dp, vertical = 10.dp)) {
            ProfileLine(Icons.Rounded.Schedule, "Time Spent", profileGrey)
            Text(time, Modifier.fillMaxWidth(), textAlign = TextAlign.Center, fontSize = 28.sp,
                fontWeight = FontWeight.SemiBold, lineHeight = 32.sp)
        }
        Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            kinds.forEach { tv ->
                Column(Modifier.weight(1f).background(androidx.compose.ui.graphics.lerp(Color.Black, if (tv) showColor else movieColor, .15f),
                    profileCorner).heightIn(min = 96.dp).padding(horizontal = 14.dp, vertical = 10.dp)) {
                    Icon(if (tv) Icons.Rounded.LiveTv else Icons.Rounded.Theaters, null,
                        Modifier.size(16.dp), tint = if (tv) showColor else movieColor)
                    Text((if (tv) counts.shows else counts.movies).toString(), fontSize = 24.sp,
                        fontWeight = FontWeight.SemiBold)
                    Text(if (tv) "Shows" else "Movies", color = profileGrey, fontSize = 13.sp)
                    if (tv) Text("${counts.episodes} episodes", color = profileGrey, fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun ActivityCard(event: ProfileEvent, modifier: Modifier, onOpen: OpenTitle) {
    val work = event.title
    val rect = remember(work.id) { mutableStateOf(Rect.Zero) }
    Box(modifier.clip(profileCorner).background(Brush.linearGradient(listOf(charcoal, work.accent().copy(.35f))))
        .clickable { onOpen(work, rect.value) }) {
        Icon(if (work.series) Icons.Rounded.LiveTv else Icons.Rounded.Theaters, null,
            Modifier.align(Alignment.TopEnd).size(78.dp).graphicsLayer { rotationZ = -37f }, tint = Color.White.copy(.055f))
        Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Poster(work, Modifier.size(72.dp, 108.dp).clip(RoundedCornerShape(8.dp)).posterBounds(rect), RoundedCornerShape(8.dp))
            Column {
                Text(event.action, color = muted, fontSize = 12.sp)
                Text(work.name, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 3,
                    lineHeight = 19.sp, overflow = TextOverflow.Ellipsis)
                if (event.time > 0) Text(event.day.shortDay(), Modifier.padding(top = 5.dp), fontSize = 12.sp, color = muted)
            }
        }
    }
}
