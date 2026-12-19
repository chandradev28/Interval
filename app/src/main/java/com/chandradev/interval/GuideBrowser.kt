package com.chandradev.interval

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.semantics.Role
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import java.time.LocalDate

internal fun shortlist(available: List<Service>, market: String): List<Service> {
    val names = if (market == "US") listOf(
        listOf("hulu"), listOf("hbomax", "max"), listOf("disney", "disneyplus"),
        listOf("paramount", "paramountplus", "paramountpluspremium", "paramountplusessential"),
        listOf("peacock", "peacockpremium"), listOf("criterionchannel", "thecriterionchannel"),
        listOf("shudder")
    ) else listOf(
        listOf("netflix"), listOf("amazonprimevideo", "primevideo"),
        listOf("appletv", "appletvplus"), listOf("jiohotstar", "hotstar", "disneyhotstar"),
        listOf("sonyliv"), listOf("zee5"), listOf("mubi"), listOf("sunnxt"), listOf("aha"),
        listOf("amazonmxplayer", "mxplayer"), listOf("lionsgateplay"), listOf("crunchyroll"),
        listOf("discovery", "discoveryplus")
    )
    val byName = available.associateBy { it.name.lowercase().filter(Char::isLetterOrDigit) }
    return names.mapNotNull { aliases -> aliases.firstNotNullOfOrNull { byName[it] } }
        .map { it.copy(market = market) }
}

@Composable
internal fun GuideBrowser(section: Section, library: Library, lift: PosterLift, open: OpenTitle) {
    val tv = section == Section.Explore && library.homeShows
    // Keep requests, scroll position and type-specific filters scoped to this feed.
    key(tv) { BrowseFeed(section, tv, library, lift, open) }
}

@Composable
private fun HomeTypeMenu(tv: Boolean, choose: (Boolean) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box(Modifier.padding(top = 12.dp)) {
        Row(Modifier.clickable(role = Role.Button, onClickLabel = "Switch between movies and TV shows") {
            expanded = true
        }.heightIn(min = 46.dp).padding(end = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(if (tv) "TV Shows" else "Movies", fontWeight = FontWeight.SemiBold, fontSize = 23.sp)
            Icon(if (expanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                null, Modifier.size(22.dp), tint = muted)
        }
        DropdownMenu(expanded, { expanded = false }, shape = RoundedCornerShape(20.dp),
            containerColor = Color(0xf2222028), tonalElevation = 0.dp,
            border = BorderStroke(1.dp, Color.White.copy(.2f))) {
            Column(Modifier.width(192.dp).padding(horizontal = 7.dp).glass(RoundedCornerShape(15.dp))) {
                listOf(false, true).forEach { shows ->
                    val active = shows == tv
                    Row(Modifier.fillMaxWidth().clickable {
                        expanded = false
                        if (!active) choose(shows)
                    }.padding(horizontal = 12.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(if (shows) Icons.Rounded.Tv else Icons.Rounded.Movie, null, Modifier.size(21.dp))
                        Text(if (shows) "TV Shows" else "Movies", Modifier.weight(1f), fontSize = 16.sp)
                        if (active) Icon(Icons.Rounded.Check, "Selected", Modifier.size(19.dp), tint = pink)
                    }
                }
            }
        }
    }
}

@Composable
private fun BrowseFeed(section: Section, tv: Boolean, library: Library, lift: PosterLift, open: OpenTitle) {
    val connections = LocalConnections.current
    var feed by rememberSaveable { mutableStateOf(if (section == Section.Upcoming) Feed.Upcoming else Feed.Popular) }
    val services = library.providers
    val serviceRow = rememberLazyListState()
    var genre by rememberSaveable { mutableIntStateOf(0) }
    var year by rememberSaveable { mutableIntStateOf(0) }
    var score by rememberSaveable { mutableIntStateOf(0) }
    var access by rememberSaveable { mutableStateOf("") }
    var language by rememberSaveable { mutableStateOf("") }
    var facet by rememberSaveable { mutableStateOf("") }
    var mood by rememberSaveable { mutableStateOf("") }
    var award by rememberSaveable { mutableStateOf("") }
    var personal by rememberSaveable { mutableStateOf(false) }
    val taste = rememberTaste(library, tv)
    var providers by remember { mutableStateOf(emptyList<Service>()) }
    var serviceError by remember { mutableStateOf<String?>(null) }
    var retry by remember { mutableIntStateOf(0) }
    LaunchedEffect(tv, connections.revision, retry) {
        serviceError = null
        val type = if (tv) "tv" else "movie"
        providers = emptyList()
        for (market in listOf("IN", "US")) {
            try {
                val available = connections.query("watch/providers/$type?watch_region=$market&language=en-US")
                    .rows("results").mapNotNull { it.service() }
                val choices = shortlist(available, market)
                if (choices.isEmpty()) {
                    serviceError = "Services unavailable"
                } else {
                    providers = providers + choices
                    if (library.market == market) {
                        library.chooseServices(library.providers.filter { id -> choices.any { it.id == id } }, market)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                serviceError = providerHint(e)
            }
        }
    }
    val request = Discover(tv, feed, services = services.joinToString("|"), genre = genre, year = year,
        rating = score, language = language, access = access, market = library.market, mood = mood, award = award)
    val results = rememberResults(request) ?: return
    val active = personal || award.isNotBlank() || mood.isNotBlank() || genre > 0 || year > 0 || score > 0 || language.isNotBlank() || access.isNotBlank()
    val reset = {
        library.chooseServices(emptyList())
        feed = Feed.Popular
        mood = ""
        award = ""
        personal = false
        facet = ""
        genre = 0
        score = 0
        year = 0
        language = ""
        access = ""
    }
    val home = section == Section.Explore && !active && services.isEmpty() && feed == Feed.Popular
    val accessNames = linkedMapOf("flatrate" to "Subscription", "free|ads" to "Free", "rent" to "Rent", "buy" to "Buy")
    val facets = linkedMapOf(
        "Mood" to mood, "Genre" to genres[genre].orEmpty(), "Awards" to award,
        "Year" to if (year == 0) "" else year.toString(),
        "Language" to language.uppercase(), "Release" to if (feed == Feed.Popular) "" else feed.label,
        "Score" to if (score == 0) "" else "$score+", "Access" to accessNames[access].orEmpty()
    )
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        if (active || services.isNotEmpty() || feed != Feed.Popular) FilterPill("Reset", false) { reset() }
        FilterPill("For you", personal) { personal = !personal }
        facets.forEach { (label, value) ->
            FilterPill(value.ifEmpty { label }, value.isNotEmpty()) { facet = label }
        }
    }
    var picksRetry by remember { mutableIntStateOf(0) }
    val recommendations = rememberHomeFeed(tv, taste, picksRetry)
    val pool = results.titles.filterNot { library.hideWatched && it.id in library.watched }
    val unrestricted = request == Discover(tv = tv)
    val picks = remember(pool, taste, recommendations, unrestricted, library.watched) {
        val candidates = if (unrestricted) pool + recommendations.similar +
            recommendations.shelves.flatMap { it.second } else pool
        rankedPicks(candidates, taste, library.watched + taste.map { it.title.id }, recommendations.boosts)
    }
    // Do not expose tappable posters until the initial shelves above them have settled.
    val settling = (home || (personal && unrestricted)) &&
        (!recommendations.ready || (results.loading && results.page == 1))
    val titles = when {
        settling -> emptyList()
        personal -> picks
        else -> pool
    }
    key(request, personal) {
        MovieGrid(titles, library, lift, open, header = {
            if (providers.isNotEmpty()) {
                LazyRow(state = serviceRow, horizontalArrangement = Arrangement.spacedBy(9.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    item { FilterPill("All services", services.isEmpty()) { library.chooseServices(emptyList()) } }
                    items(providers, key = { it.id }) { provider ->
                        val selected = provider.id in services
                        Row(Modifier.glass(pill, if (selected) pink.copy(.36f) else Color.Transparent)
                            .clickable { library.chooseServices(when {
                                selected -> services - provider.id
                                library.market != provider.market -> listOf(provider.id)
                                else -> services + provider.id
                            }, provider.market) }
                            .padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                            AsyncImage(provider.logo, provider.name, Modifier.size(35.dp).clip(pill))
                            if (selected || provider.logo == null || provider.market == "US")
                                Text(provider.name, Modifier.padding(horizontal = 8.dp), fontSize = 12.sp)
                        }
                    }
                }
            }
            serviceError?.let { GlassButton({ retry++ }) { Text("Reload streaming services") } }
            if (section == Section.Explore) HomeTypeMenu(tv, library::chooseHomeShows)
            if (settling) {
                if (!results.loading) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 16.dp), color = pink)
                return@MovieGrid
            }
            if (home) HomeShelves(recommendations, library, taste, picks, lift, open) { picksRetry++ }
            if (personal && taste.isEmpty()) Text("Like or rate titles to personalize these results.",
                Modifier.padding(top = 12.dp), color = muted)
            when {
                personal -> Heading("For you")
                home -> Heading(if (tv) "Popular TV shows" else "Popular movies")
                section != Section.Explore -> Heading(section.label)
            }
            if (titles.isEmpty() && !results.loading && results.message == null)
                Text(if (results.more) "No matches on this page. Try more results." else "No matches for these filters.", Modifier.padding(vertical = 12.dp), color = muted)
        }, footer = { ResultFooter(results) })
    }
    if (facet.isNotEmpty()) {
        val allowed = genres.filterKeys { if (tv) it !in listOf(28,12,878,27,10749,53,14) else it !in listOf(10759,10765,10764) }
        val choices: List<Pair<String,String>> = when (facet) {
            "Mood" -> moodGenres(tv).keys.map { it to it }
            "Genre" -> allowed.map { it.key.toString() to it.value }
            "Awards" -> listOf("Winners","Nominees", if (tv) "Emmy winners" else "Oscar winners").map { it to it }
            "Year" -> (LocalDate.now().year downTo 1900).map { it.toString() to it.toString() }
            "Language" -> listOf("hi" to "Hindi", "en" to "English", "ta" to "Tamil", "te" to "Telugu",
                "ml" to "Malayalam", "kn" to "Kannada", "bn" to "Bengali", "mr" to "Marathi",
                "pa" to "Punjabi", "ko" to "Korean", "ja" to "Japanese", "fr" to "French",
                "es" to "Spanish", "de" to "German", "it" to "Italian", "zh" to "Chinese")
            "Score" -> (5..9).map { it.toString() to "$it+ / 10" }
            "Access" -> accessNames.toList()
            else -> Feed.entries.map { it.name to it.label }
        }
        val current = when (facet) {
            "Genre" -> if (genre == 0) "" else genre.toString()
            "Language" -> language
            "Access" -> access
            "Score" -> if (score == 0) "" else score.toString()
            "Release" -> feed.name
            else -> facets[facet].orEmpty()
        }
        GlassDialog({ facet = "" }, title = { Text(facet) }, text = {
            if (facet == "Awards") Text("Checks award records for each page of results.", color = muted, fontSize = 13.sp)
            if (facet == "Mood") Text("Moods group related genres.", color = muted, fontSize = 13.sp)
            val options = if (facet == "Release") choices else listOf("" to "Any") + choices
            options.chunked(2).forEach { pair ->
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    pair.forEach { (value, label) ->
                        val selected = value == current
                        Box(Modifier.weight(1f).glass(pill, if (selected) pink.copy(.36f) else Color.Transparent)
                            .clickable {
                                when (facet) {
                                    "Genre" -> genre = value.toIntOrNull() ?: 0
                                    "Year" -> {
                                        year = value.toIntOrNull() ?: 0
                                        if (year > 0 && !feed.allowsYear) feed = Feed.Popular
                                    }
                                    "Language" -> language = value
                                    "Score" -> score = value.toIntOrNull() ?: 0
                                    "Access" -> access = value
                                    "Mood" -> mood = value
                                    "Awards" -> award = value
                                    "Release" -> {
                                        feed = Feed.valueOf(value)
                                        if (!feed.allowsYear) year = 0
                                    }
                                }
                                facet = ""
                            }.padding(vertical = 12.dp, horizontal = 6.dp), contentAlignment = Alignment.Center) {
                            Text(label, fontSize = 14.sp)
                        }
                    }
                }
            }
        }, confirmButton = { GlassButton({ facet = "" }) { Text("Close") } })
    }
}

@Composable
internal fun AutoResultsFooter(results: Results) {
    if (results.loading || results.message != null) ResultFooter(results)
    else if (results.more) {
        LaunchedEffect(results, results.page) {
            if (!results.loading && results.more && results.message == null) {
                results.loading = true
                results.page++
            }
        }
    }
}

@Composable
internal fun ResultFooter(results: Results) {
    Box(Modifier.fillMaxWidth().padding(vertical = 14.dp), contentAlignment = Alignment.Center) {
        when {
            results.loading -> CircularProgressIndicator(Modifier.size(25.dp), color = pink, strokeWidth = 2.dp)
            results.message != null -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(results.message.orEmpty(), color = muted, fontSize = 14.sp)
                GlassButton(results::retry, Modifier.padding(top = 8.dp)) { Text("Retry") }
            }
            results.more -> GlassButton({ if (!results.loading) { results.loading = true; results.page++ } }) { Text("Show more") }
        }
    }
}
