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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage

@Composable
internal fun Heading(text: String) {
    Text(text, Modifier.padding(top = 21.dp, bottom = 9.dp), fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
}

@Composable
internal fun Availability(guide: Guide, market: String) {
    val country = if (market == "US") "the US" else "India"
    var sources by remember { mutableStateOf(false) }
    if (sources) GlassDialog({ sources = false }, title = { Text("Streaming sources") },
        text = { Text("Streaming availability powered by JustWatch. Offers vary by service and country.") },
        confirmButton = { GlassButton({ sources = false }) { Text("Done") } })
    val uri = LocalUriHandler.current
    val groups = guide.offers.groupBy { it.kind }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { Heading("Where to watch in $country") }
        IconButton({ sources = true }) { Icon(Icons.Rounded.Info, "Streaming sources", tint = muted) }
    }
    Column(Modifier.fillMaxWidth().glass().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (groups.isEmpty()) Text("No streaming options listed for $country yet.", color = muted, fontSize = 14.sp)
        groups.forEach { (kind, offers) ->
            Text(kind, fontSize = 13.sp, color = Color.White.copy(.8f), fontWeight = FontWeight.Medium)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(offers, key = { it.service.id }) { offer ->
                    val service = offer.service
                    val link = guide.watchUrl
                    Row(Modifier.glass(pill).then(if (link != null) Modifier.clickable { uri.openUri(link) } else Modifier)
                        .padding(start = 4.dp, end = 13.dp, top = 4.dp, bottom = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (service.logo != null) AsyncImage(service.logo, null, Modifier.size(33.dp).clip(CircleShape))
                        Text(service.name, fontSize = 13.sp)
                    }
                }
            }
        }
    }
}

@Composable
internal fun Cast(label: String, people: List<Actor>, onPerson: (Actor) -> Unit) {
    if (people.isEmpty()) return
    Heading(label)
    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        items(people) { actor ->
            Column(Modifier.width(110.dp).glass().clickable(enabled = actor.id != null) { onPerson(actor) }.padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(86.dp).clip(CircleShape).background(Color.Black.copy(.23f), CircleShape),
                    contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Person, null, tint = muted)
                    AsyncImage(actor.photo, actor.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop,
                        alignment = Alignment.TopCenter)
                }
                Spacer(Modifier.height(8.dp))
                Text(actor.name, fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold,
                    maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth())
                Text(actor.role.orEmpty(), fontSize = 12.sp, lineHeight = 15.sp, color = muted,
                    maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
internal fun TitleRail(label: String, titles: List<Title>, library: Library, onRelated: (Title) -> Unit) {
    if (titles.isEmpty()) return
    Heading(label)
    LazyRow(horizontalArrangement = Arrangement.spacedBy(library.posterGap)) {
        items(titles, key = { it.id }) { title ->
            Column(Modifier.width(library.posterWidth).glass(library.posterShape).clickable { onRelated(title) }) {
                Poster(title, Modifier.fillMaxWidth().aspectRatio(2f / 3f))
                Text(title.name, fontSize = 14.sp, lineHeight = 17.sp, modifier = Modifier.padding(9.dp),
                    minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
internal fun MoreLikeThis(guide: Guide, library: Library, onRelated: (Title) -> Unit) {
    TitleRail("More like this", guide.related, library, onRelated)
    if (guide.reviews.isNotEmpty()) {
        Heading("Reviews")
        var selected by remember { mutableStateOf<Pair<String, String>?>(null) }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(guide.reviews) { review ->
                Column(Modifier.width(270.dp).glass(RoundedCornerShape(20.dp)).clickable { selected = review }.padding(15.dp)) {
                    Text(review.first, color = pink, fontSize = 14.sp, maxLines = 1, fontWeight = FontWeight.SemiBold)
                    Text(review.second, Modifier.padding(top = 8.dp), fontSize = 14.sp, lineHeight = 19.sp,
                        minLines = 4, maxLines = 4, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        selected?.let { review ->
            GlassDialog({ selected = null }, title = { Text(review.first) },
                text = { Text(review.second, lineHeight = 22.sp) },
                confirmButton = { GlassButton({ selected = null }) { Text("Done") } })
        }
    }
}

@Composable
internal fun Production(studios: List<Studio>, fallback: String?, onStudio: (Studio) -> Unit) {
    val companies = studios.ifEmpty {
        fallback?.split(" · ")?.map { Studio(it, null) }.orEmpty()
    }
    if (companies.isEmpty()) return
    Heading("Production")
    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        items(companies) { studio ->
            var loaded by remember(studio.logo) { mutableStateOf(false) }
            Box(Modifier.size(112.dp, 62.dp).glass(RoundedCornerShape(15.dp), Color.White.copy(.86f))
                .clickable { onStudio(studio) }.padding(horizontal = 10.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
                if (!loaded) Text(studio.name, color = ink, textAlign = TextAlign.Center,
                    fontSize = 12.sp, lineHeight = 14.sp, fontWeight = FontWeight.SemiBold,
                    maxLines = 3, overflow = TextOverflow.Ellipsis)
                if (studio.logo != null) AsyncImage(studio.logo, studio.name, Modifier.fillMaxSize(),
                    contentScale = ContentScale.Fit, onSuccess = { loaded = true }, onError = { loaded = false })
            }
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
    Row(Modifier.glass(pill).padding(horizontal = 11.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        if (logo != null) Image(painterResource(logo), null,
            Modifier.size(27.dp).clip(RoundedCornerShape(6.dp)))
        Column {
            Text(source, color = Color.White.copy(.8f), fontSize = 11.sp, lineHeight = 14.sp)
            Text(score, color = tint, fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}
