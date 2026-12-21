package com.chandradev.interval

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import kotlinx.coroutines.*

internal enum class MarketPage(val title: String) {
    Release("Release Date Region"), Digital("Digital Release Fallback"), Streaming("Watch Provider Countries")
}

@Composable
private fun MarketLink(label: String, value: String, click: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = click)
        .heightIn(min = 52.dp).padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        Text(label, Modifier.weight(1f), fontSize = 17.sp, lineHeight = 22.sp)
        Text(value, Modifier.widthIn(max = 147.dp), fontSize = 17.sp, lineHeight = 22.sp, color = pageMuted)
        Icon(Icons.Rounded.ChevronRight, null, Modifier.size(17.dp), tint = pageMuted.copy(.6f))
    }
}

@Composable
private fun PrefCard(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(cardColor), content = content)
}

@Composable
internal fun RegionPreferences(library: Library, open: (MarketPage) -> Unit) {
    val api = LocalConnections.current
    val policy = library.releasePolicy
    val scope = key(policy) { rememberCoroutineScope() }
    var running by remember(policy) { mutableStateOf(false) }
    var result by remember(policy) { mutableStateOf<String?>(null) }
    BigSettingsTitle("Region")
    PreferenceHeading("Release Date Region")
    PrefCard {
        val label = countries[policy.region] ?: policy.region
        MarketLink("Release Date Region", if (library.releaseOverride == null) "Use Device Region ($label)" else label) {
            open(MarketPage.Release)
        }
    }
    SettingsHint("Interval uses the theatrical, limited or premiere date for your region. If none is listed, it uses the global release date.")
    PreferenceHeading("Digital Release Fallback")
    PrefCard {
        MarketLink("Digital Release Fallback", policy.fallback?.let { countries[it] } ?: "None") { open(MarketPage.Digital) }
        SettingsDivider()
        Row(Modifier.fillMaxWidth().clickable(enabled = !running, role = Role.Button) {
            running = true
            result = null
            scope.launch {
                try {
                    val films = library.trackedFilms()
                    result = when {
                        !api.enabled(Provider.TMDB) -> "Connect TMDB in Integrations to update dates."
                        else -> {
                            api.refreshDates()
                            val failures = api.loadFilmDates(films, policy) {}
                            when {
                                films.isEmpty() -> "No tracked movies to update."
                                failures > 0 -> "Updated ${films.size - failures} of ${films.size}. Tap again to retry."
                                else -> "Updated release dates for ${films.size} tracked movies."
                            }
                        }
                    }
                } finally { running = false }
            }
        }.heightIn(min = 56.dp).padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(15.dp)) {
            if (running) CircularProgressIndicator(Modifier.size(23.dp), color = accentText, strokeWidth = 2.dp)
            else Icon(Icons.Rounded.Sync, null, Modifier.size(28.dp), tint = Color(0xffff913a))
            Text(if (running) "Updating dates…" else "Update digital release dates", fontSize = 17.sp)
        }
    }
    result?.let { SettingsHint(it) }
    SettingsHint("When your region has no digital release date for a movie, Interval checks this country. Choose None to show only digital dates listed in your own region.")
}

@Composable
internal fun WatchPreferences(library: Library, countriesPage: () -> Unit, providersPage: () -> Unit) {
    BigSettingsTitle("Watch Providers")
    PreferenceHeading("Countries Selection")
    PrefCard {
        MarketLink("Favorite Streaming Countries", library.favoriteCountries.size.toString(), countriesPage)
    }
    SettingsHint("Select your favorite countries to stream, buy or rent content. These countries determine which providers appear in the provider selection.")
    if (library.favoriteCountries.isEmpty()) SettingsHint("Using ${countries[library.market]} until you select a country.")
    Spacer(Modifier.height(16.dp))
    val count = library.watchMarkets.sumOf { code ->
        library.content.kinds.flatMap { library.servicesFor(code, it) }.distinct().size
    }
    PrefCard { MarketLink("Favorite Watch Providers", count.toString(), providersPage) }
    SettingsHint("Choose movie and TV services for each country. Favorites appear first on title pages and filter Explore. Show providers also appear in TV Guide.")
}

@Composable
internal fun CountryPicker(library: Library, page: MarketPage, back: () -> Unit) {
    var term by rememberSaveable(page) { mutableStateOf("") }
    val rows = remember(term) { countries.entries.filter {
        it.value.contains(term.trim(), true) || it.key.equals(term.trim(), true)
    } }
    val multi = page == MarketPage.Streaming
    val selected = when (page) {
        MarketPage.Release -> library.releaseOverride
        MarketPage.Digital -> library.digitalFallback
        MarketPage.Streaming -> null
    }
    val list = rememberLazyListState()
    LaunchedEffect(term) { list.scrollToItem(0) }
    val countryArt = rememberDockBackdrop()
    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize().dockSource(countryArt), state = list, contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 112.dp)) {
            item { BigSettingsTitle(page.title) }
            if (!multi && term.isBlank()) item {
                val label = if (page == MarketPage.Digital) "None" else "Use Device Region (${countries[deviceCountry()]})"
                PrefCard { CountryChoice(label, selected == null) {
                    library.chooseReleaseRegion(null, page == MarketPage.Digital)
                    back()
                } }
            }
            item { PreferenceHeading("All Countries") }
            if (rows.isEmpty()) item { SettingsHint("No matching countries") }
            itemsIndexed(rows, key = { _, entry -> entry.key }) { index, (code, name) ->
                Column(Modifier.groupRow(index, rows.size)) {
                    CountryChoice(name, if (multi) code in library.favoriteCountries else selected == code) {
                        if (multi) library.toggleCountry(code) else {
                            library.chooseReleaseRegion(code, page == MarketPage.Digital)
                            back()
                        }
                    }
                    if (index != rows.lastIndex) SettingsDivider()
                }
            }
        }
        CompositionLocalProvider(LocalGlassSource provides countryArt) {
            GlassSearchField(term, "Search countries", Modifier.align(Alignment.BottomCenter)
                .padding(horizontal = 28.dp, vertical = 12.dp)) { term = it }
        }
    }
}

@Composable
private fun CountryChoice(label: String, selected: Boolean, choose: () -> Unit) {
    Row(Modifier.fillMaxWidth().toggleable(selected, role = Role.Checkbox) { choose() }
        .heightIn(min = 52.dp).padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), fontSize = 17.sp)
        if (selected) Icon(Icons.Rounded.Check, null, tint = accentText)
    }
}

@Composable
internal fun ProviderPreferences(library: Library, guideOnly: Boolean, integrations: () -> Unit) {
    val api = LocalConnections.current
    val markets = library.watchMarkets
    val region = library.market
    val kinds = if (guideOnly) listOf(true) else library.content.kinds
    var tab by rememberSaveable { mutableStateOf<Boolean?>(null) }
    val tv = tab?.takeIf { it in kinds } ?: kinds.firstOrNull() ?: false
    val chosen = library.servicesFor(region, tv)
    var term by rememberSaveable { mutableStateOf("") }
    var retry by remember { mutableIntStateOf(0) }
    var options by remember(region, tv, retry, api.revision) { mutableStateOf<List<Service>?>(null) }
    var error by remember(region, tv, retry, api.revision) { mutableStateOf<String?>(null) }
    if (kinds.isEmpty() || (guideOnly && true !in library.content.kinds)) {
        SettingsHint("Enable the media you track in Content first.")
        return
    }
    if (!api.enabled(Provider.TMDB)) {
        SettingsGroup("Connect a source") { SettingsLink(Icons.Rounded.Extension, "Integrations", accentText, true, integrations) }
        return
    }
    LaunchedEffect(region, tv, retry, api.revision) {
        try {
            val type = if (tv) "tv" else "movie"
            val data = api.query("watch/providers/$type?watch_region=$region&language=en-US")
            options = data.rows("results").mapNotNull { it.service() }.distinctBy { it.id }
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { error = providerHint(e) }
    }
    val rows = options.orEmpty().filter { it.name.contains(term.trim(), true) }
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        BigSettingsTitle("Favorite Watch Providers")
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(markets) { code -> FilterPill(countries.getValue(code), code == region) { library.selectMarket(code) } }
        }
        Row(Modifier.padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            kinds.forEach { shows -> FilterPill(if (shows) "Shows" else "Movies", shows == tv) { tab = shows } }
        }
        val providerArt = rememberDockBackdrop()
        Box(Modifier.fillMaxWidth().weight(1f)) {
            key(region, tv, term) {
                LazyColumn(Modifier.fillMaxSize().dockSource(providerArt), contentPadding = PaddingValues(bottom = 96.dp)) {
                    if (chosen.isNotEmpty()) item {
                        TextButton({ library.chooseServices(emptyList(), region, tv) }) { Text("Clear selection (${chosen.size})", color = accentText) }
                    }
                    when {
                        error != null -> item { SettingsHint(error.orEmpty()); GlassButton({ retry++ }) { Text("Retry") } }
                        options == null -> item { LinearProgressIndicator(Modifier.fillMaxWidth(), color = accentText) }
                        rows.isEmpty() -> item { SettingsHint(if (term.isBlank()) "No providers listed in this country." else "No matches") }
                    }
                    itemsIndexed(rows, key = { _, provider -> provider.id }) { index, provider ->
                        val active = provider.id in chosen
                        Column(Modifier.groupRow(index, rows.size)) {
                            Row(Modifier.fillMaxWidth().toggleable(active, role = Role.Checkbox) {
                                library.chooseServices(if (active) chosen - provider.id else chosen + provider.id, region, tv)
                            }.heightIn(min = 56.dp).padding(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                AsyncImage(provider.logo, null, Modifier.size(32.dp).clip(RoundedCornerShape(8.dp)))
                                Text(provider.name, Modifier.weight(1f), fontSize = 17.sp)
                                if (active) Icon(Icons.Rounded.Check, null, tint = accentText)
                            }
                            if (index < rows.lastIndex) SettingsDivider(60)
                        }
                    }
                }
            }
            CompositionLocalProvider(LocalGlassSource provides providerArt) {
                GlassSearchField(term, "Search providers", Modifier.align(Alignment.BottomCenter)
                    .padding(horizontal = 12.dp, vertical = 12.dp)) { term = it }
            }
        }
    }
}
