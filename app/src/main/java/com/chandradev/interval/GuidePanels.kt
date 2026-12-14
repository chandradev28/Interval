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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage

@Composable
private fun Heading(text: String) {
    Text(text, Modifier.padding(top = 21.dp, bottom = 9.dp), fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
}

@Composable
internal fun Availability(guide: Guide) {
    val uri = LocalUriHandler.current
    val groups = guide.offers.groupBy { it.kind }
    Heading("Where to watch in India")
    Column(Modifier.fillMaxWidth().glass().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (groups.isEmpty()) Text("No streaming options listed for India yet.", color = muted, fontSize = 14.sp)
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
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Powered by JustWatch", Modifier.weight(1f), color = Color.White.copy(.78f), fontSize = 12.sp)
            guide.watchUrl?.let { url ->
                GlassButton({ uri.openUri(url) }) { Text("Options ↗", fontSize = 13.sp) }
            }
        }
    }
}

@Composable
internal fun Cast(people: List<Actor>) {
    if (people.isEmpty()) return
    Heading("Cast")
    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        items(people) { actor ->
            Column(Modifier.width(110.dp).glass().padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(86.dp).clip(CircleShape).background(Color.Black.copy(.23f)),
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
internal fun MoreLikeThis(guide: Guide, onRelated: (Title) -> Unit) {
    if (guide.related.isNotEmpty()) {
        Heading("More like this")
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(guide.related, key = { it.id }) { title ->
                Column(Modifier.width(122.dp).glass().clickable { onRelated(title) }) {
                    Poster(title, Modifier.fillMaxWidth().aspectRatio(2f / 3f))
                    Text(title.name, fontSize = 14.sp, lineHeight = 17.sp, modifier = Modifier.padding(9.dp),
                        minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
    if (guide.reviews.isNotEmpty()) {
        Heading("TMDB reviews")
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
