package com.chandradev.interval

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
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
    val tv = section == Section.Shows
    val connections = LocalConnections.current
    var feed by rememberSaveable { mutableStateOf(if (section == Section.Upcoming) Feed.Upcoming else Feed.Popular) }
    val services = library.providers
    val serviceRow = rememberLazyListState()
    var genre by rememberSaveable { mutableIntStateOf(0) }
    var year by rememberSaveable { mutableIntStateOf(0) }
    var score by rememberSaveable { mutableIntStateOf(0) }
    var access by rememberSaveable { mutableStateOf("") }
    var language by rememberSaveable { mutableStateOf("") }
    var filter by remember { mutableStateOf(false) }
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
        rating = score, language = language, access = access, market = library.market)
    val results = rememberResults(request) ?: return
    val active = genre > 0 || year > 0 || score > 0 || language.isNotBlank() || access.isNotBlank()
    val reset = {
        library.chooseServices(emptyList())
        feed = Feed.Popular
        genre = 0
        score = 0
        year = 0
        language = ""
        access = ""
    }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        FilterPill("Filters", active, true) { filter = true }
        Feed.entries.forEach { choice -> FilterPill(choice.label, choice == feed) {
            feed = choice
            if (!choice.allowsYear) year = 0
        } }
    }
    val titles = results.titles.filterNot { library.hideWatched && it.id in library.watched }
    key(request) {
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
                                Text(if (provider.market == "US") "${provider.name} · US" else provider.name, Modifier.padding(horizontal = 8.dp), fontSize = 12.sp)
                        }
                    }
                }
            }
            serviceError?.let { GlassButton({ retry++ }) { Text("Reload streaming services") } }
            Row(Modifier.fillMaxWidth().padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(if (tv) "TV shows" else "Movies", fontWeight = FontWeight.SemiBold, fontSize = 23.sp,
                    modifier = Modifier.weight(1f))
                if (active || services.isNotEmpty()) GlassButton(reset, Modifier.padding(start = 9.dp)) { Text("Reset") }
            }
            if (titles.isEmpty() && !results.loading && results.message == null)
                Text("No matches for these filters.", Modifier.padding(vertical = 12.dp), color = muted)
        }, footer = { ResultFooter(results) })
    }
    if (filter) {
        var draft by remember { mutableStateOf(request) }
        GlassDialog({ filter = false }, title = { Text("Filters") }, text = {
            ChoiceRow("How to watch", listOf("" to "Any", "flatrate" to "Subscription", "free|ads" to "Free",
                "rent" to "Rent", "buy" to "Buy"), draft.access) { draft = draft.copy(access = it) }
            val allowed = genres.filterKeys { if (tv) it !in listOf(28,12,878,27,10749,53,14) else it !in listOf(10759,10765,10764) }
            ChoiceRow("Genre", listOf(0 to "Any") + allowed.toList(), draft.genre) { draft = draft.copy(genre = it) }
            ChoiceRow("Original language", listOf("" to "All", "hi" to "Hindi", "en" to "English", "ta" to "Tamil",
                "te" to "Telugu", "ml" to "Malayalam", "kn" to "Kannada", "bn" to "Bengali", "ko" to "Korean",
                "ja" to "Japanese"), draft.language) { draft = draft.copy(language = it) }
            ChoiceRow("Minimum TMDB score / 10", listOf(0 to "Any", 6 to "6+", 7 to "7+", 8 to "8+", 9 to "9+"), draft.rating) { draft = draft.copy(rating = it) }
            val now = LocalDate.now().year
            if (feed.allowsYear) ChoiceRow(if (tv) "Premiere year" else "Release year", listOf(0 to "All") + (now downTo 1900).map { it to it.toString() }, draft.year) { draft = draft.copy(year = it) }
        }, confirmButton = { GlassButton({
            genre = draft.genre
            access = draft.access
            year = draft.year
            language = draft.language
            score = draft.rating
            filter = false
        }) { Text("Apply") } },
            dismissButton = { GlassButton({ reset(); filter = false }) { Text("Reset") } })
    }
}

@Composable
private fun <T: Any> ChoiceRow(label: String, itemsList: List<Pair<T,String>>, selected: T, select: (T) -> Unit) {
    Text(label, Modifier.padding(top = 10.dp, bottom = 8.dp), color = muted, fontSize = 14.sp)
    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items(itemsList) { (key, value) -> FilterPill(value, key == selected) { select(key) } }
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
