package com.chandradev.interval

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.time.LocalDate
import java.util.Locale

private val tileRequests = Semaphore(4)
private val tileShape = RoundedCornerShape(12.dp)
private val tileTint = Color(0xff303030)

@Composable
internal fun BrowseDirectory(kind: Directory, library: Library, lift: PosterLift, onOpen: OpenTitle,
    back: () -> Unit, active: Boolean) {
    var id by rememberSaveable { mutableIntStateOf(0) }
    var name by rememberSaveable { mutableStateOf("") }
    var market by rememberSaveable { mutableStateOf("IN") }
    val state = rememberSaveableStateHolder()
    val choose: (BrowseOption) -> Unit = {
        name = it.label
        market = it.market
        id = it.id
    }
    BackHandler(active && id != 0) { id = 0 }
    Box(Modifier.fillMaxSize().background(pageColor)) {
        if (!LocalConnections.current.enabled(Provider.TMDB)) {
            Column(Modifier.statusBarsPadding().padding(16.dp)) {
                CollectionBack(back)
                Text("Connect TMDB in Settings to browse.", Modifier.padding(top = 24.dp))
            }
        } else if (id != 0) {
            BrowseResults(BrowseQuery(kind, id, market), name, library, lift, onOpen) { id = 0 }
        } else state.SaveableStateProvider("directory") {
            if (kind == Directory.Year || kind == Directory.Genre || kind == Directory.Country) ArtDirectory(kind, library, back, choose)
            else BrandDirectory(kind, library, active, back, choose)
        }
    }
}

@Composable
private fun ArtDirectory(kind: Directory, library: Library, back: () -> Unit, choose: (BrowseOption) -> Unit) {
    val list = rememberLazyListState()
    BindCollectionScroll(list)
    var term by rememberSaveable { mutableStateOf("") }
    val options = remember(kind, library.content.kinds) {
        when (kind) {
            Directory.Country -> Locale.getISOCountries().map { code ->
                BrowseOption(code.hashCode(), Locale("", code).getDisplayCountry(Locale.ENGLISH), market = code)
            }.sortedBy { it.label }
            Directory.Year -> (LocalDate.now().year downTo 1888).map { BrowseOption(it, it.toString()) }
            else -> browseGenres.filterKeys { genre ->
                (genre !in 10762..10767 || true in library.content.kinds) &&
                    (genre != 10770 || false in library.content.kinds)
            }.map { BrowseOption(it.key, it.value) }
        }
    }
    val rows = remember(options, term) {
        options.filter { it.label.contains(term.trim(), ignoreCase = true) }.chunked(2)
    }
    Column(Modifier.fillMaxSize().statusBarsPadding().imePadding()) {
        Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp).height(56.dp), contentAlignment = Alignment.CenterStart) {
            CollectionBack(back)
            Text("Browse by ${kind.label}", Modifier.align(Alignment.Center), fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        }
        if (kind == Directory.Country) {
            GlassSearchField(term, "Search countries", Modifier.fillMaxWidth().padding(horizontal = 16.dp)) { term = it }
            if (rows.isEmpty()) Text("No matching countries", Modifier.padding(16.dp), color = pageMuted)
        }
        LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(16.dp, 26.dp, 16.dp, 172.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(rows, key = { it.first().id }) { row ->
                TilePair(row) { item, modifier -> ArtTile(kind, item, modifier) { choose(item) } }
            }
        }
    }
}

@Composable
private fun TilePair(row: List<BrowseOption>, content: @Composable (BrowseOption, Modifier) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        row.forEach { entry -> key(entry.id) { content(entry, Modifier.weight(1f).aspectRatio(16f / 9f)) } }
        if (row.size == 1) Spacer(Modifier.weight(1f))
    }
}

@Composable
private fun ArtTile(kind: Directory, entry: BrowseOption, modifier: Modifier, open: () -> Unit) {
    val api = LocalConnections.current
    val key = "$kind-${entry.id}"
    val image by produceState(api.browseArtwork.get(key), key, api.revision) {
        if (value != null) return@produceState
        delay(85)
        tileRequests.withPermit {
            try {
                val query = BrowseQuery(kind, entry.id, entry.market)
                val path = query.path(query.types.singleOrNull() == BrowseType.Shows, 1)
                val images = api.query(path).rows("results").mapNotNull { it.image("backdrop_path", "w780") }
                val index = if (kind == Directory.Year) 0 else entry.id.mod(5)
                value = (images.getOrNull(index) ?: images.firstOrNull())?.also { api.browseArtwork.put(key, it) }
            } catch (e: CancellationException) { throw e } catch (_: Exception) { /* label still opens the directory */ }
        }
    }
    val year = kind == Directory.Year
    Box(modifier.clip(tileShape).background(tileTint).border(1.dp, Color.White.copy(.12f), tileShape)
        .clickable(onClick = open), contentAlignment = Alignment.BottomStart) {
        AsyncImage(image, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(.23f to Color.Transparent, 1f to Color.Black.copy(.77f))))
        Text(entry.label, Modifier.padding(horizontal = 12.dp, vertical = 11.dp), maxLines = if (kind == Directory.Country) 2 else 1,
            color = Color.White, fontSize = if (year) 22.sp else 17.sp,
            fontWeight = if (year) FontWeight.Bold else FontWeight.SemiBold, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun BrandDirectory(kind: Directory, library: Library, active: Boolean, back: () -> Unit, choose: (BrowseOption) -> Unit) {
    val tv = kind == Directory.Network
    val platform = kind == Directory.Platform
    val heading = if (tv) "TV Networks" else if (platform) "Platforms" else "Studios"
    var search by rememberSaveable { mutableStateOf(false) }
    var text by rememberSaveable { mutableStateOf("") }
    var alphabetical by rememberSaveable { mutableStateOf(false) }
    var letter by rememberSaveable { mutableStateOf("A") }
    var menu by remember { mutableStateOf(false) }
    val closeSearch = { search = false; text = "" }
    BackHandler(active && search, closeSearch)
    val list = rememberLazyListState()
    BindCollectionScroll(list)
    val collapsed by remember { derivedStateOf { list.firstVisibleItemIndex > 0 } }
    val term = text.trim()
    val showIndex = !platform && (alphabetical || term.isNotEmpty())
    val showTitle = tv && !collapsed && !showIndex
    Column(Modifier.fillMaxSize().statusBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(54.dp), verticalAlignment = Alignment.CenterVertically) {
            if (search) {
                GlassSearchField(text, "Search $heading", Modifier.weight(1f)) { text = it }
                IconButton(closeSearch) { Icon(Icons.Rounded.Close, "Close search", tint = sun) }
            } else {
                Box(Modifier.weight(1f)) { CollectionBack(back) }
                if (!showTitle) Text(heading, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                    Row(Modifier.actionSurface(pill).border(1.dp, Color.White.copy(.1f), pill)) {
                        if (!platform) Box {
                            IconButton({ menu = true }, Modifier.size(44.dp)) {
                                Icon(Icons.Rounded.Language, "Directory view", tint = sun)
                            }
                            ActionMenu(menu, { menu = false }) {
                                ActionItem(Icons.Rounded.Public, "By country", !alphabetical) { alphabetical = false; menu = false }
                                ActionItem(Icons.Rounded.SortByAlpha, "A–Z", alphabetical) { alphabetical = true; menu = false }
                            }
                        }
                        IconButton({ search = true }, Modifier.size(44.dp)) {
                            Icon(Icons.Rounded.Search, "Search $heading", tint = Color.White)
                        }
                    }
                }
            }
        }
        if (platform && library.watchMarkets.size > 1) LazyRow(
            contentPadding = PaddingValues(16.dp, 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(library.watchMarkets) { code ->
                FilterPill(countries.getValue(code), library.market == code) { library.selectMarket(code) }
            }
        }
        if (alphabetical && term.isEmpty()) LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(('A'..'Z').map { it.toString() } + "#") { item ->
                Box(Modifier.size(34.dp).clip(pill).background(if (item == letter) sun else actionColor)
                    .clickable { letter = item }, contentAlignment = Alignment.Center) {
                    Text(item, color = if (item == letter) Color.Black else Color.White)
                }
            }
        }
        val api = LocalConnections.current
        var retry by remember { mutableIntStateOf(0) }
        var page by remember(term, letter, showIndex) { mutableIntStateOf(0) }
        var options by remember(term, letter, showIndex) { mutableStateOf(emptyList<BrowseOption>()) }
        var more by remember(term, letter, showIndex) { mutableStateOf(false) }
        var issue by remember(term, letter, showIndex) { mutableStateOf(false) }
        var busy by remember { mutableStateOf(false) }
        var previous by rememberSaveable { mutableStateOf("$term/$letter/$showIndex") }
        LaunchedEffect(term, letter, showIndex, page, retry, api.revision, library.market, library.content.kinds, library.servicesFor(library.market, false), library.guideProviders) {
            val current = "$term/$letter/$showIndex"
            if (previous != current) { list.scrollToItem(0); previous = current }
            if (!platform && !showIndex) return@LaunchedEffect
            busy = true
            issue = false
            try {
                if (term.isNotEmpty()) delay(260)
                if (platform) {
                    options = emptyList()
                    val brands = library.content.kinds.flatMap { api.platforms(it, false, library.market) }
                    val favorites = library.content.kinds.flatMap { library.servicesFor(library.market, it) }
                    options = brands.distinctBy { it.id }.sortedByDescending { it.id in favorites }
                        .filter { it.label.contains(term, true) }.take(20)
                } else {
                    val batch = api.directoryIndex.page(kind, letter, term, page * 60)
                    options = if (page == 0) batch else options + batch
                    more = batch.size == 60
                }
            } catch (e: CancellationException) { throw e } catch (_: Exception) { issue = true } finally { busy = false }
        }
        val groups = remember(kind, options, library.pinnedBrands, showIndex, library.market) {
            if (showIndex || platform) mapOf("" to options)
            else if (tv) favoriteNetworkGroups(library.pinnedBrands, regions[library.market], "Favorites", library::networkLabel)
            else {
                val pins = library.pinnedBrands.mapNotNull {
                    if (it.startsWith("$kind/")) it.substringAfter('/').toIntOrNull() else null
                }
                val curated = studioGroups
                buildMap<String, List<BrowseOption>> {
                    if (pins.isNotEmpty()) put("Favorites", pins.map { BrowseOption(it, "") })
                    curated.forEach { (group, ids) ->
                        val visible = ids.filterNot { it in pins }
                        if (visible.isNotEmpty()) put(group, visible.map { BrowseOption(it, "") })
                    }
                }
            }
        }
        LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 175.dp)) {
            if (tv && !showIndex) item("heading") {
                Text(heading, Modifier.padding(bottom = 17.dp), fontWeight = FontWeight.Bold, fontSize = 25.sp)
            }
            groups.forEach { (group, entries) ->
                if (group.isNotEmpty()) item(group) {
                    Text(group, Modifier.padding(top = 7.dp, bottom = 19.dp), fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                }
                items(entries.chunked(2), key = { "$group/${it.first().id}" }) { pair ->
                    TilePair(pair) { item, mod -> BrandTile(kind, item, mod, choose) }
                    Spacer(Modifier.height(12.dp))
                }
            }
            if (showIndex || platform) item("index-status") {
                Box(Modifier.fillMaxWidth().padding(vertical = 16.dp), contentAlignment = Alignment.Center) {
                    when {
                        issue -> TextButton({ retry++ }) { Text("Couldn’t load directory · Retry", color = sun) }
                        busy -> CircularProgressIndicator(Modifier.size(22.dp), color = sun, strokeWidth = 2.dp)
                        more -> LaunchedEffect(options.size) { busy = true; page++ }
                        options.isEmpty() -> Text("No matches", color = muted)
                    }
                }
            }
        }
    }
}

@Composable
private fun BrandTile(kind: Directory, item: BrowseOption, modifier: Modifier, choose: (BrowseOption) -> Unit) {
    val (data, failed, retry) = rememberBrand(kind, item)
    val brand = data ?: item
    Column(modifier.clip(tileShape).background(if (LocalNight.current) tileTint else cardColor).border(1.dp, Color.White.copy(.32f), tileShape)
        .clickable(enabled = failed || brand.label.isNotBlank()) {
            if (brand.label.isBlank()) retry() else choose(brand)
        }.padding(horizontal = 6.dp, vertical = 5.dp), verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally) {
        val logo = brand.image
        val region = brand.country?.takeIf { item.label.isNotEmpty() && kind != Directory.Platform }
        val label = if (region == null) brand.label else "${brand.label} · $region"
        if (logo != null) {
            AsyncImage(logo, null, Modifier.fillMaxWidth(.72f).fillMaxHeight(.56f)
                .clip(RoundedCornerShape(10.dp)).background(Color(0xfff4f4f4)).padding(4.dp), contentScale = ContentScale.Fit)
            Spacer(Modifier.height(6.dp))
        } else if (brand.label.isBlank() && !failed) {
            Box(Modifier.fillMaxWidth(.65f).height(36.dp).clip(tileShape).background(Color.White.copy(.06f)))
        }
        Text(label.ifBlank { if (failed) "Retry" else "" }, fontSize = if (logo == null) 14.sp else 12.sp,
            fontWeight = FontWeight.Medium, maxLines = if (logo == null) 2 else 1, overflow = TextOverflow.Ellipsis,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center, lineHeight = 16.sp)
    }
}


internal data class BrandState(val data: BrowseOption?, val failed: Boolean, val retry: () -> Unit)

@Composable
internal fun rememberBrand(kind: Directory, item: BrowseOption): BrandState {
    val api = LocalConnections.current
    val path = (if (kind == Directory.Network) "network/" else "company/") + item.id
    var retry by remember { mutableIntStateOf(0) }
    var failed by remember { mutableStateOf(false) }
    val data by produceState(if (kind == Directory.Platform) item else api.directoryCache[path], path, retry, api.revision) {
        if (value != null || !api.enabled(Provider.TMDB)) return@produceState
        failed = false
        delay(110)
        tileRequests.withPermit {
            try {
                value = api.directoryCache[path] ?: api.query(path).option()?.also {
                    if (api.directoryCache.size >= 600) api.directoryCache.remove(api.directoryCache.keys.first())
                    api.directoryCache[path] = it
                }
                failed = value == null
            } catch (e: CancellationException) { throw e } catch (_: Exception) { failed = true }
        }
    }
    return BrandState(data, failed) { retry++ }
}
