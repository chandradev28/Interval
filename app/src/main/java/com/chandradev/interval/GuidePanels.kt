package com.chandradev.interval

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage

@Composable
internal fun Heading(text: String) {
    Text(text, Modifier.padding(top = 21.dp, bottom = 9.dp), fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
}

private val subtext = Color.White.copy(.69f)

@Composable
private fun DetailLine(icon: ImageVector, label: String, content: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 54.dp).padding(start = 19.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(15.dp)) {
        Icon(icon, null, Modifier.size(20.dp))
        Column(Modifier.weight(1f).drawBehind {
            drawLine(Color.White.copy(.055f), androidx.compose.ui.geometry.Offset(0f, size.height + 8.dp.toPx()),
                androidx.compose.ui.geometry.Offset(size.width, size.height + 8.dp.toPx()))
        }, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.Normal)
            content()
        }
    }
}

@Composable
private fun ValueLine(icon: ImageVector, label: String, value: String?) {
    if (!value.isNullOrBlank()) DetailLine(icon, label) {
        Text(value, Modifier.padding(end = 14.dp), fontSize = 13.sp, lineHeight = 17.sp, color = subtext)
    }
}

@Composable
private fun BrandLine(label: String, companies: List<Studio>, onClick: ((Studio) -> Unit)? = null) {
    if (companies.isEmpty()) return
    DetailLine(if (onClick == null) Icons.Rounded.Tv else Icons.Rounded.Business, label) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(end = 14.dp)) {
            items(companies) { company ->
                val action = if (onClick == null) Modifier else Modifier.clickable { onClick(company) }
                Row(action.heightIn(min = 30.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    if (company.logo != null) AsyncImage(company.logo, null,
                        Modifier.size(38.dp, 22.dp).background(Color.White, RoundedCornerShape(5.dp)).padding(3.dp),
                        contentScale = ContentScale.Fit)
                    Text(company.name, fontSize = 13.sp, color = subtext)
                }
            }
        }
    }
}

@Composable
internal fun FactPanel(title: Title, originalTitle: String?, guide: Guide?,
    scores: Map<String, String>, library: Library, regional: FilmDates?, onStudio: (Studio) -> Unit) {
    val facts = title.facts
    val info = guide?.info.orEmpty().toMap()
    Heading("Details")
    Column(Modifier.fillMaxWidth().glass(RoundedCornerShape(12.dp)).padding(vertical = 5.dp)) {
        ValueLine(Icons.Rounded.DateRange, if (title.series) "First Air Date" else "Release Date", facts.date)
        regional?.digital?.let {
            ValueLine(Icons.Rounded.LiveTv, "Digital Release · ${regional.digitalCountry}", it.shortDay())
        }
        if (title.series) {
            val count = guide?.seasons?.size?.takeIf { it > 0 } ?: facts.seasons.size
            val total = facts.episodes.size
            val status = listOfNotNull(
                if (count > 0) "$count " + (if (count == 1) "Season" else "Seasons") else null,
                if (total > 0) "$total " + (if (total == 1) "Episode" else "Episodes") else null,
                info["Status"] ?: if (facts.ongoing) "Returning series" else null
            ).joinToString(" · ")
            ValueLine(Icons.Rounded.Tv, "Show Status", status)
            ValueLine(Icons.Rounded.Schedule, "Next Episode", info["Next episode"])
            val networks = guide?.networks.orEmpty()
            if (networks.isEmpty()) ValueLine(Icons.Rounded.Tv, "Original TV Networks", facts.studio)
            else BrandLine("Original TV Networks", networks)
        }
        val studios = guide?.studios.orEmpty().ifEmpty {
            if (title.series) emptyList() else facts.studio?.split(" · ")?.map { Studio(it, null) }.orEmpty()
        }
        BrandLine("Production Studios", studios, onStudio)
        ValueLine(Icons.Rounded.People, "Parental Guide", info["Parental Guide"] ?: title.listing?.certificate)
        ValueLine(Icons.Rounded.Language, "Original Language", info["Original Language"])
        if (originalTitle != title.name) ValueLine(Icons.Rounded.LocalMovies, "Original Title", originalTitle)
        if (title.series) ValueLine(Icons.Rounded.Schedule, "Episode Runtime", facts.runtime)
        else if (info["Status"] != "Released") ValueLine(Icons.Rounded.Theaters, "Status", info["Status"])
        ValueLine(Icons.Rounded.AccountBalanceWallet, "Budget", info["Budget"])
        ValueLine(Icons.Rounded.AttachMoney, "Revenue", info["Revenue"])
        if (scores.isNotEmpty()) DetailLine(Icons.Rounded.StarHalf, "Ratings") {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(end = 16.dp, top = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(15.dp)) {
                for ((source, score) in scores) RatingMark(source, score)
            }
        }
        ValueLine(Icons.Rounded.Category, "Genres", title.genre)
        ValueLine(Icons.Rounded.Public, "Country", info["Country"])
        if (guide != null) for (market in library.watchMarkets) {
            val favorites = library.servicesFor(market, title.series)
            val available = guide.availability[market].orEmpty().sortedByDescending { it.service.id in favorites }
            if (available.isNotEmpty()) Availability(available, guide.watchLinks[market], market)
        }
    }
}

@Composable
private fun Availability(offers: List<Offer>, link: String?, market: String) {
    var sources by remember { mutableStateOf(false) }
    val uri = LocalUriHandler.current
    if (sources) ActionSheet({ sources = false }, title = { Text("Streaming sources") },
        text = { Text("Streaming availability powered by JustWatch. Offers vary by service and country.") },
        confirmButton = { GlassButton({ sources = false }) { Text("Done") } })
    DetailLine(Icons.Rounded.LiveTv, "Where to Watch · $market") {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            LazyRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(offers) { offer ->
                    Row(Modifier.then(if (link == null) Modifier else Modifier.clickable { uri.openUri(link) })
                        .padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        offer.service.logo?.let { AsyncImage(it, null, Modifier.size(29.dp).clip(RoundedCornerShape(7.dp))) }
                        Column {
                            Text(offer.service.name, fontSize = 13.sp)
                            Text(offer.kind, fontSize = 11.sp, color = subtext)
                        }
                    }
                }
            }
            IconButton({ sources = true }) { Icon(Icons.Rounded.Info, "Streaming sources", Modifier.size(17.dp), tint = subtext) }
        }
    }
}

@Composable
internal fun ReviewRail(reviews: List<TitleReview>) {
    if (reviews.isEmpty()) return
    Heading("Reviews")
    var selected by remember { mutableStateOf<TitleReview?>(null) }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val width = maxWidth * .90f
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(reviews) { review ->
                Column(Modifier.width(width).glass(RoundedCornerShape(18.dp)).clickable { selected = review }.padding(15.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(Modifier.size(36.dp).clip(CircleShape).background(ink.copy(.55f)),
                            contentAlignment = Alignment.Center) {
                            Text(review.author.take(1).uppercase(), fontWeight = FontWeight.SemiBold)
                            review.avatar?.let { AsyncImage(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                        }
                        Text(review.author, fontSize = 15.sp, maxLines = 1, fontWeight = FontWeight.SemiBold)
                    }
                    Text(review.body, Modifier.padding(top = 12.dp), fontSize = 14.sp, lineHeight = 20.sp,
                        minLines = 5, maxLines = 5, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
    selected?.let { review ->
        ActionSheet({ selected = null }, title = { Text(review.author) },
            text = { Text(review.body, lineHeight = 22.sp) },
            confirmButton = { GlassButton({ selected = null }) { Text("Done") } })
    }
}

@Composable
private fun Caption(name: String, subtitle: String?) {
    Text(name, Modifier.padding(top = 6.dp), fontSize = 14.sp, lineHeight = 17.sp,
        fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
    if (!subtitle.isNullOrBlank()) Text(subtitle, fontSize = 12.sp, lineHeight = 16.sp,
        maxLines = 2, color = subtext, overflow = TextOverflow.Ellipsis)
}

@Composable
internal fun PeopleRail(guide: Guide, onPerson: (Actor, Rect) -> Unit) {
    if (guide.cast.isEmpty() && guide.crew.isEmpty()) return
    var filter by rememberSaveable { mutableIntStateOf(0) }
    var menu by remember { mutableStateOf(false) }
    val labels = listOf("Cast & Crew", "Cast", "Crew")
    val people = remember(guide, filter) {
        val leads = guide.crew.filter { it.role == "Director" || it.role == "Creator" }
        val entries = when (filter) {
            1 -> guide.cast
            2 -> guide.crew
            else -> leads + guide.cast + guide.crew
        }
        entries.groupBy { it.id to it.name }.values.map { credits ->
            credits.first().copy(role = credits.mapNotNull { it.role }.distinct().joinToString(" · "))
        }
    }
    Row(Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 6.dp).clickable { menu = true }.heightIn(min = 38.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(labels[filter], fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        Icon(Icons.Rounded.ChevronRight, null, Modifier.size(18.dp), tint = subtext)
        Spacer(Modifier.weight(1f))
        Box {
            Icon(Icons.Rounded.Tune, "Filter cast and crew", Modifier.size(21.dp))
            ActionMenu(menu, { menu = false }) {
                labels.forEachIndexed { index, label ->
                    if ((index != 1 || guide.cast.isNotEmpty()) && (index != 2 || guide.crew.isNotEmpty())) {
                        val glyph = listOf(Icons.Rounded.Groups, Icons.Rounded.Person, Icons.Rounded.Movie)[index]
                        ActionItem(glyph, label, selected = filter == index) { filter = index; menu = false }
                    }
                }
            }
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val width = minOf(maxWidth * .44f, 190.dp)
        key(filter) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(people) { actor ->
                    val origin = remember { mutableStateOf(Rect.Zero) }
                    Column(Modifier.width(width).clickable(enabled = actor.id != null) { onPerson(actor, origin.value) }) {
                        Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f).posterBounds(origin).clip(RoundedCornerShape(11.dp))
                            .cardDepth(CardKind.Cast, RoundedCornerShape(11.dp)).background(Color.Black.copy(.27f)), contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.Person, null, Modifier.size(48.dp), tint = subtext)
                            actor.photo?.let { AsyncImage(it, actor.name, Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop, alignment = Alignment.TopCenter) }
                        }
                        Caption(actor.name, actor.role)
                    }
                }
            }
        }
    }
}

@Composable
internal fun TrailerRail(guide: Guide, play: (String) -> Unit) {
    if (guide.trailers.isEmpty()) return
    Heading("Trailers")
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val width = minOf(maxWidth * .86f, 410.dp)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(guide.trailers, key = { it }) { video ->
                Column(Modifier.width(width).clickable { play(video) }) {
                    Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(14.dp))
                        .cardDepth(CardKind.Trailers, RoundedCornerShape(14.dp)).background(ink), contentAlignment = Alignment.Center) {
                        AsyncImage("https://i.ytimg.com/vi/$video/hqdefault.jpg", null, Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop)
                        Icon(Icons.Rounded.PlayArrow, "Play trailer", Modifier.size(52.dp)
                            .background(Color.Black.copy(.59f), CircleShape).padding(9.dp))
                    }
                    Caption(guide.videoNames[video] ?: "Trailer", null)
                }
            }
        }
    }
}

@Composable
internal fun RelatedRail(titles: List<Title>, library: Library, onRelated: OpenTitle) {
    if (titles.isEmpty()) return
    Heading("You Might Also Like")
    LazyRow(horizontalArrangement = Arrangement.spacedBy(library.posterGap)) {
        items(titles, key = { it.id }) { title ->
            val origin = remember { mutableStateOf(Rect.Zero) }
            Column(Modifier.width(library.posterWidth).clickable { onRelated(title, origin.value) }) {
                Poster(title, Modifier.fillMaxWidth().aspectRatio(library.posters.ratio).posterBounds(origin))
                if (!library.posters.hideLabels) Caption(title.name, library.shelfDate(title))
            }
        }
    }
}

@Composable
internal fun FranchiseArt(collection: MovieCollection, current: Title, library: Library, onOpen: (MovieCollection, Rect) -> Unit) {
    val origin = remember { mutableStateOf(Rect.Zero) }
    Heading("See Franchise Collection")
    val info = if (library.misc.collectionProgress) rememberCollection(CollectionSource(movieId = collection.id)).info else null
    var failed by remember(collection.id) { mutableStateOf(false) }
    val style = library.posters
    Box(Modifier.fillMaxWidth().aspectRatio(style.ratio).posterBounds(origin).clip(style.shape)
        .coverBorder(style.shape).cardDepth(CardKind.Posters, style.shape).background(ink).clickable { onOpen(collection, origin.value) }) {
        val image = if (failed) current.posterUrl else (if (style.landscape) collection.backdrop else null)
            ?: collection.poster ?: collection.backdrop ?: current.posterUrl
        AsyncImage(image, collection.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop,
            onError = { failed = true })
        Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(.84f))))
            .padding(start = 16.dp, end = 14.dp, top = 50.dp, bottom = 17.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(collection.name, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                if (info != null) CollectionProgress(info.titles, library, movieColor)
            }
            Icon(Icons.Rounded.ChevronRight, "Open collection")
        }
    }
}

@Composable
internal fun Awards(summary: String, imdb: String?) {
    val uri = LocalUriHandler.current
    Heading("Awards & nominations")
    Column(Modifier.fillMaxWidth().glass().padding(15.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(Icons.Rounded.EmojiEvents, null, Modifier.size(24.dp), tint = Color(0xffffd184))
            Text(summary, fontSize = 15.sp, lineHeight = 21.sp)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (imdb != null && imdb.matches(Regex("tt[0-9]+"))) {
                GlassButton({ uri.openUri("https://www.imdb.com/title/$imdb/awards/") }) {
                    Text("All awards ↗", fontSize = 13.sp)
                }
            }
        }
    }
}

@Composable
internal fun RatingMark(source: String, score: String) {
    val (logo, tint) = when (source) {
        "IMDb" -> R.drawable.rating_imdb to Color(0xffffd34f)
        "TMDB" -> R.drawable.rating_themoviedb to Color(0xff69d9e8)
        "Rotten Tomatoes", "Audience" -> R.drawable.rating_rottentomatoes to Color(0xffff897d)
        "Letterboxd" -> R.drawable.rating_letterboxd to Color(0xff70e9a4)
        "Metacritic", "Metacritic users" -> R.drawable.rating_metacritic to Color(0xffffda78)
        "Trakt" -> R.drawable.rating_trakt to Color(0xffff8294)
        "MyAnimeList" -> R.drawable.rating_myanimelist to Color(0xffa1c2ff)
        "Roger Ebert" -> R.drawable.rating_rogerebert to Color.White
        else -> null to Color.White
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        if (logo != null) Image(painterResource(logo), source, Modifier.size(22.dp).clip(RoundedCornerShape(5.dp)))
        if (logo == null || source == "Audience" || source == "Metacritic users")
            Text(source, color = subtext, fontSize = 12.sp)
        Text(score, color = tint, fontSize = 14.sp, fontWeight = FontWeight.Medium)
    }
}
