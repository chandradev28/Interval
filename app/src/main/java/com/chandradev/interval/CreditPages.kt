package com.chandradev.interval

import kotlinx.coroutines.launch

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import java.time.LocalDate
import java.time.Period
import java.time.format.DateTimeFormatter
import java.util.Locale

private val dim = Color.White.copy(.56f)
private val control = Color(0xf5202022)

@Composable
internal fun PersonPage(person: Actor, library: Library, back: () -> Unit, navigate: (Section) -> Unit,
    onWork: OpenTitle) {
    Surface(Modifier.fillMaxSize(), color = Color.Black, contentColor = Color.White) {
        Column {
            val info = loadExtra("person/${person.id}?append_to_response=combined_credits") { biography(it, person) }
            CreditsPage("person-${person.id}", info?.name ?: person.name, info?.photo ?: person.photo, info?.summary,
                info?.facts.orEmpty(), info?.credits.orEmpty(), library, back, navigate, onWork,
                initialCrew = person.role in listOf("Director", "Creator", "Producer", "Writer", "Executive Producer"),
                loading = info == null)
        }
    }
}

@Composable
internal fun StudioPage(studio: Studio, initialShows: Boolean, library: Library, back: () -> Unit,
    navigate: (Section) -> Unit, onWork: OpenTitle) {
    Surface(Modifier.fillMaxSize(), color = Color.Black, contentColor = Color.White) {
        Column {
            val id = studio.id ?: loadExtra("search/company?query=${encoded(studio.name)}") {
                studioMatch(it, studio.name) ?: 0
            }
            if (id == null || id == 0) {
                PageHeader(studio.name, back)
                if (id == 0) Text("No matching studio found.", Modifier.padding(16.dp))
                return@Column
            }
            val info = loadExtra("company/$id") { it }
            val movies = rememberResults(Discover(tv = false, company = id))
            val shows = rememberResults(Discover(tv = true, company = id))
            val works = remember(movies?.titles, shows?.titles) {
                (movies?.titles.orEmpty() + shows?.titles.orEmpty()).map { Credit(it, studio.name) }
            }
            val details = listOfNotNull(
                (info?.text("headquarters") ?: info?.text("origin_country"))?.let { "Headquarters" to it },
                info?.optJSONObject("parent_company")?.text("name")?.let { "Parent" to it })
            CreditsPage("studio-$id", info?.text("name") ?: studio.name, info?.image("logo_path", "w500") ?: studio.logo,
                info?.text("description"), details, works, library, back, navigate, onWork,
                studio = true, initialCrew = initialShows, loading = movies?.loading == true || shows?.loading == true,
                pages = listOfNotNull(movies, shows))
        }
    }
}

internal fun creditSections(credits: List<Credit>, query: String, type: Int, order: Int,
    today: LocalDate): List<Pair<String, List<Credit>>> {
    val term = query.trim()
    val matching = credits.filter { (type == 0 || it.title.series == (type == 2)) &&
        (it.title.name.contains(term, true) || it.roles.contains(term, true)) }
    val dates = matching.associateWith { it.title.releaseDay() }
    val groups = matching.groupBy { work ->
        val day = dates[work]
        when {
            day == null -> "Date TBA"
            day > today -> "Upcoming"
            else -> "Released"
        }
    }
    return listOf("Upcoming", "Released", "Date TBA").mapNotNull { label ->
        val rows = groups[label] ?: return@mapNotNull null
        label to when (order) {
            1 -> rows.sortedBy { dates[it] }
            2 -> rows.sortedBy { it.title.name.lowercase(Locale.ROOT) }
            else -> if (label == "Upcoming") rows.sortedBy { dates[it] } else rows.sortedByDescending { dates[it] }
        }
    }
}

@Composable
private fun CreditsPage(profileId: String, name: String, image: String?, summary: String?,
    facts: List<Pair<String,String>>, allCredits: List<Credit>, library: Library, back: () -> Unit,
    navigate: (Section) -> Unit, onWork: OpenTitle, initialCrew: Boolean, loading: Boolean,
    studio: Boolean = false, pages: List<Results> = emptyList()) {
    val credits = allCredits.filter { it.title.series in library.content.kinds }
    val dock = remember { DockScroll() }
    val dockArt = rememberDockBackdrop()
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var crew by rememberSaveable { mutableStateOf(if (studio) library.content.kinds.singleOrNull() ?: initialCrew else initialCrew) }
    var type by rememberSaveable { mutableIntStateOf(0) }
    var order by rememberSaveable { mutableIntStateOf(0) }
    val tabs = if (studio) listOf("Movies","Shows") else listOf("Cast","Crew")
    val day = LocalDate.now()
    val groups = remember(credits, crew, studio, query, type, order, day, searching) {
        val modes = if (searching && !studio) listOf(false, true) else listOf(crew)
        modes.mapNotNull { jobs ->
            val focused = if (studio) credits.filter { searching || it.title.series == jobs }
            else credits.mapNotNull { entry ->
                val role = if (jobs) entry.crew else entry.acting
                if (role.isBlank()) null else entry.copy(roles = role)
            }
            val rows = creditSections(focused, query, if (searching) 0 else type, order, day)
            if (rows.isEmpty()) null else jobs to rows
        }
    }
    val known = remember(credits) { credits.filter { it.title.posterUrl.isNotBlank() }.sortedByDescending { it.popularity }.take(12) }
    val closeSearch: () -> Unit = { searching = false; query = "" }
    BackHandler(searching) { closeSearch() }
    val liked = profileId in library.likedProfiles
    val inset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val normal = rememberLazyListState()
    val results = rememberLazyListState()
    val list = if (searching) results else normal
    LaunchedEffect(query) { if (searching) results.scrollToItem(0) }
    LaunchedEffect(credits, loading) {
        if (!studio && !loading && credits.isNotEmpty()) {
            if (credits.none { it.acting.isNotEmpty() }) crew = true
            if (credits.none { it.crew.isNotEmpty() }) crew = false
        }
    }
    Box(Modifier.fillMaxSize().imePadding().nestedScroll(dock)) {
        Box(Modifier.fillMaxWidth().height(320.dp)) {
            AmbientArt(known.firstOrNull()?.title?.posterUrl ?: image.orEmpty())
            if (android.os.Build.VERSION.SDK_INT >= 31) {
                Row(Modifier.fillMaxSize().blur(20.dp).graphicsLayer { rotationZ = -16f; scaleX = 1.3f; scaleY = 1.3f }) {
                    known.take(3).forEach { work ->
                        AsyncImage(work.title.posterUrl, null, Modifier.weight(1f).fillMaxHeight(), contentScale = ContentScale.Crop)
                    }
                }
            }
            Box(Modifier.matchParentSize().background(Brush.verticalGradient(
                0f to Color.Black.copy(.36f), .38f to Color.Black.copy(.50f), .95f to Color.Black)))
        }
        LazyColumn(Modifier.fillMaxSize().pullReturn(library.reduceMotion).dockSource(dockArt), state = list,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = inset + 66.dp, bottom = 134.dp)) {
            if (!searching) {
                item { ProfilePortrait(name, image, facts, summary, studio) }
                if (known.isNotEmpty()) item {
                    Heading("Known For")
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(library.posterGap)) {
                        items(known, key = { it.title.id }) { work ->
                            val bounds = remember { mutableStateOf(androidx.compose.ui.geometry.Rect.Zero) }
                            Column(Modifier.width(library.posterWidth).clickable { onWork(work.title, bounds.value) }) {
                                Poster(work.title, Modifier.fillMaxWidth().aspectRatio(library.posters.ratio).posterBounds(bounds))
                                if (!library.posters.hideLabels) Text(work.title.name, Modifier.padding(top = 5.dp), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (!library.posters.hideLabels && !studio) Text(if (work.acting.isNotBlank()) "as ${work.acting}" else work.crew,
                                    color = dim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (!library.posters.hideLabels) library.shelfDate(work.title)?.let { Text(it, color = dim, fontSize = 12.sp) }
                            }
                        }
                    }
                }
                item {
                    Row(Modifier.fillMaxWidth().padding(top = 27.dp).glass(pill).padding(2.dp)) {
                        (if (studio) library.content.kinds.map { if (it) 1 else 0 } else listOf(0, 1)).forEach { i ->
                            val label = tabs[i]
                            val active = crew == (i == 1)
                            Box(Modifier.weight(1f).clip(pill).background(if (active) Color.White.copy(.29f) else Color.Transparent)
                                .clickable { crew = i == 1 }.height(30.dp), contentAlignment = Alignment.Center) {
                                Text(label, fontSize = 14.sp, fontWeight = if (active) FontWeight.Medium else FontWeight.Normal)
                            }
                        }
                    }
                    CreditFilters(library.content.tabs, studio, type, order) { t, o -> type = t; order = o }
                }
            }
            if (groups.isEmpty() && !loading) item {
                Text(if (searching) "No matching credits." else "No credits listed.", Modifier.padding(vertical = 20.dp), color = muted)
            }
            groups.forEach { (jobs, sections) ->
                if (searching) item {
                    Text(if (studio) "Productions" else if (jobs) "Crew" else "Cast",
                        Modifier.padding(top = 4.dp), fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                }
                sections.forEach { (label, rows) ->
                    item { Text(label, Modifier.padding(top = 16.dp, bottom = 7.dp),
                        fontSize = 20.sp, lineHeight = 25.sp, fontWeight = FontWeight.SemiBold) }
                    items(rows, key = { "$jobs-${it.title.id}" }) { work ->
                        CreditRow(work, library, studio, jobs, onWork)
                    }
                }
            }
            if (studio) {
                pages.forEachIndexed { i, data ->
                    if (searching || (i == 1) == crew) item {
                        if (searching && data.more && data.message == null && !data.loading) {
                            GlassButton({ data.loading = true; data.page++ }, Modifier.padding(vertical = 8.dp)) {
                                Text("Search more ${tabs[i].lowercase()}")
                            }
                        } else AutoResultsFooter(data)
                    }
                }
            }
        }
        CompositionLocalProvider(LocalGlassSource provides dockArt) {
            Column(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Black.copy(.64f),Color.Transparent)))
                .statusBarsPadding().padding(horizontal = 16.dp, vertical = 6.dp)) {
                if (searching) CreditSearch(query, { query = it }, closeSearch)
                else Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(name, Modifier.weight(1f).clickable(onClickLabel = "Back", onClick = back),
                        fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Row(Modifier.actionSurface(pill, control).border(1.dp,Color.White.copy(.1f),pill)) {
                        IconButton({ library.toggleProfile(profileId) }, Modifier.size(55.dp,44.dp)) {
                            Icon(if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                if (liked) "Unlike" else "Like", Modifier.size(26.dp), tint = showColor)
                        }
                        IconButton({ searching = true }, Modifier.size(52.dp,44.dp)) {
                            Icon(Icons.Rounded.Search, "Search credits", Modifier.size(27.dp))
                        }
                    }
                }
            }
        }
        val pageScope = rememberCoroutineScope()
        IntervalDock(dock, library, navigate, backdrop = dockArt, showSearch = false, pageLabel = "Profile",
            pageAction = { pageScope.launch { list.animateScrollToItem(0) } })
    }
}

@Composable
private fun ProfilePortrait(name: String, image: String?, facts: List<Pair<String,String>>, summary: String?,
    studio: Boolean) {
    val fields = facts.toMap()
    fun date(key: String) = fields[key]?.let {
        runCatching { LocalDate.parse(it, DateTimeFormatter.ofPattern("MMM d, uuuu", Locale.ENGLISH)) }.getOrNull()
    }
    val born = date("Born")
    val died = date("Died")
    val longDate = DateTimeFormatter.ofPattern("d MMMM uuuu", Locale.ENGLISH)
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.width(180.dp).aspectRatio(if (studio) 1.45f else 2f/3f).clip(RoundedCornerShape(16.dp))
            .then(if (studio) Modifier else Modifier.cardDepth(CardKind.Cast, RoundedCornerShape(16.dp)))
            .background(if (studio) Color.White else ink), contentAlignment = Alignment.Center) {
            if (image == null) Text(name.take(1), color = if (studio) ink else Color.White, fontSize = 60.sp)
            else AsyncImage(image, name, Modifier.fillMaxSize().padding(if (studio) 18.dp else 0.dp),
                contentScale = if (studio) ContentScale.Fit else ContentScale.Crop, alignment = Alignment.Center)
        }
        Text(name, Modifier.padding(top = 10.dp, bottom = 8.dp), fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center, fontSize = 28.sp, lineHeight = 32.sp)
        if (born != null) {
            val age = Period.between(born, died ?: LocalDate.now()).years
            Text("Born ${born.format(longDate)}" + if (died == null) " ($age)" else "", fontSize = 15.sp, color = dim)
        }
        if (died != null) Text("Died ${died.format(longDate)}", fontSize = 14.sp, color = dim)
        (fields["Birthplace"] ?: fields["Headquarters"])?.let {
            Text(it.uppercase(Locale.ROOT), textAlign = TextAlign.Center, fontSize = 12.sp, color = dim)
        }
        fields["Parent"]?.let { Text("Part of $it", fontSize = 14.sp, color = dim) }
    }
    if (!summary.isNullOrBlank()) {
        var expanded by rememberSaveable { mutableStateOf(false) }
        var overflow by remember(summary) { mutableStateOf(false) }
        Box(Modifier.fillMaxWidth().padding(top = 28.dp)) {
            Text(summary, Modifier.fillMaxWidth().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    if (overflow && !expanded) drawRect(Brush.verticalGradient(.58f to Color.Black, 1f to Color.Black.copy(.12f)),
                        blendMode = BlendMode.DstIn)
                }, fontSize = 16.sp, lineHeight = 22.sp, maxLines = if (expanded) Int.MAX_VALUE else 4,
                onTextLayout = { if (!expanded) overflow = it.hasVisualOverflow })
            if (overflow && !expanded) Text("More", Modifier.align(Alignment.BottomEnd).background(control,pill)
                .clickable { expanded = true }.padding(horizontal = 13.dp, vertical = 4.dp), fontSize = 14.sp)
        }
        if (expanded) Text("Less", Modifier.clickable { expanded = false }.padding(vertical = 8.dp), color = sun)
    }
}

@Composable
private fun CreditRow(work: Credit, library: Library, studio: Boolean, crew: Boolean, onWork: OpenTitle) {
    val title = work.title
    var picker by remember(title.id) { mutableStateOf(false) }
    val saved = library.isInLibrary(title.id)
    val bounds = remember { mutableStateOf(androidx.compose.ui.geometry.Rect.Zero) }
    Row(Modifier.fillMaxWidth().clickable { onWork(title, bounds.value) }.padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Poster(title, Modifier.posterThumbnail(80).posterBounds(bounds))
        Column(Modifier.weight(1f)) {
            Text(if (title.series) "TV SHOW" else "MOVIE", color = title.accent(), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            Text(title.name, Modifier.padding(vertical = 3.dp), fontWeight = FontWeight.Medium, fontSize = 15.sp,
                lineHeight = 19.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
            if (!studio) {
                val asRole = if (work.acting.isNotBlank() && !crew && work.acting != "Cast") "as " else ""
                Text(asRole + work.roles, fontSize = 13.sp, color = dim, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(title.releaseDay()?.shortDay() ?: "Date TBA", Modifier.padding(top = 3.dp), fontSize = 13.sp, color = dim)
        }
        IconButton({ picker = true }, Modifier.size(40.dp).background(title.accent(), CircleShape)) {
            Icon(if (saved) Icons.Rounded.Check else Icons.Rounded.Add,
                "Library status for ${title.name}", tint = Color.White)
            LibraryStatusMenu(title, library, picker, { picker = false })
        }
    }
    HorizontalDivider(Modifier.padding(start = 100.dp), thickness = .5.dp, color = Color.White.copy(.16f))
}

@Composable
private fun CreditSearch(query: String, change: (String) -> Unit, close: () -> Unit) {
    val focus = LocalFocusManager.current
    val request = remember { FocusRequester() }
    LaunchedEffect(Unit) { request.requestFocus() }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        BasicTextField(query, change, Modifier.weight(1f).focusRequester(request).actionSurface(pill, control)
            .border(1.dp, Color.White.copy(.1f),pill).height(44.dp).padding(horizontal = 13.dp),
            singleLine = true, cursorBrush = SolidColor(sun),
            textStyle = TextStyle(fontFamily = outfit, color = Color.White, fontSize = 17.sp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
            decorationBox = { field ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Search, null, Modifier.size(21.dp))
                    Spacer(Modifier.width(7.dp))
                    Box {
                        if (query.isEmpty()) Text("Search roles, movies, shows…", fontSize = 17.sp, color = dim,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        field()
                    }
                }
            })
        IconButton(close, Modifier.size(44.dp).actionSurface(CircleShape, control)) {
            Icon(Icons.Rounded.Close, "Close search", Modifier.size(27.dp), tint = sun)
        }
    }
}

@Composable
private fun CreditFilters(tabs: List<Int>, studio: Boolean, type: Int, order: Int, change: (Int,Int) -> Unit) {
    var visible by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(top = 19.dp, bottom = 10.dp), horizontalArrangement = Arrangement.End) {
        Box {
            Row(Modifier.actionSurface(pill, control).border(1.dp,Color.White.copy(.10f),pill).clickable { visible = true }
                .padding(horizontal = 11.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Tune, null, Modifier.size(15.dp), tint = sun)
                Text(" Filter & Sort", color = sun, fontSize = 13.sp)
            }
            ActionMenu(visible, { visible = false }) {
                if (!studio) tabs.forEach { i ->
                    val text = listOf("All titles","Movies","TV shows")[i]
                    ActionItem(listOf(Icons.Rounded.GridView, Icons.Rounded.Theaters, Icons.Rounded.LiveTv)[i],
                        text, selected = type == i) { change(i,order); visible = false }
                }
                listOf("Release date","Oldest first","Title A–Z").forEachIndexed { i, text ->
                    ActionItem(listOf(Icons.Rounded.DateRange, Icons.Rounded.History, Icons.Rounded.SortByAlpha)[i],
                        text, selected = order == i) { change(type,i); visible = false }
                }
            }
        }
    }
}
