package com.chandradev.interval

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource

internal val pink = Color(0xffff739c)
private val blue = Color(0xff179bff)
private val secondary = Color.White.copy(.73f)
private val panelShape = RoundedCornerShape(11.dp)
private val glow = Brush.linearGradient(listOf(Color.White.copy(.20f), Color.White.copy(.095f)))
private val edge = Brush.linearGradient(listOf(Color.White.copy(.33f), Color.White.copy(.09f),
    Color.White.copy(.21f)))

internal fun Modifier.glass(shape: Shape = panelShape) =
    clip(shape).background(glow).border(1.dp, edge, shape)

@Composable
internal fun Details(title: Title, library: Library, dismiss: () -> Unit, navigate: (Section) -> Unit) {
    val facts = title.facts
    val haze = remember { HazeState() }
    val live = rememberEnrichment(title, library.showScores)
    val tmdb = live[Provider.TMDB]
    val tvdb = live[Provider.TVDB]
    val ratings = live[Provider.MDBLIST]?.ratings.orEmpty()
    val localArt = facts.backdrop ?: title.posterUrl
    val backdrop = facts.backdropOverride ?: tmdb?.backdrop ?: localArt
    var art by remember(backdrop) { mutableStateOf(backdrop) }
    var progress by remember(title) { mutableStateOf(library.progress(title)) }
    var rating by remember(title) { mutableIntStateOf(library.rating(title.id)) }
    var episodes by rememberSaveable(title.id) { mutableStateOf(false) }
    val scroll = rememberScrollState()
    val record: (Progress) -> Unit = {
        progress = it
        library.record(title.id, it)
    }
    val rate: (Int) -> Unit = {
        rating = it
        library.rate(title.id, it)
    }
    Surface(Modifier.fillMaxSize(), color = ink, contentColor = Color.White) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val width = minOf(maxWidth, 540.dp, maxHeight * .77f)
            Box(Modifier.fillMaxSize().hazeSource(haze)) {
                AmbientArt(art)
                Box(Modifier.fillMaxSize().verticalScroll(scroll), contentAlignment = Alignment.TopCenter) {
                    HeroArt(title, art, width) { art = if (art != localArt) localArt else title.posterUrl }
                    Column(Modifier.width(width).navigationBarsPadding().padding(bottom = 106.dp),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        Spacer(Modifier.height(width * .78f))
                        TitleLogo(title, width)
                        Metadata(title, progress, rating, library.showScores, tmdb?.tmdbScore, rate)
                        Spacer(Modifier.height(16.dp))
                        TrackingActions(title, library, progress, rating,
                            toggle = { record(progress.markAll(facts, !progress.watched, today())) },
                            clear = { rate(0) })
                        Column(Modifier.fillMaxWidth().padding(horizontal = 17.dp)) {
                            Spacer(Modifier.height(20.dp))
                            if (title.series) {
                                EpisodeTabs(episodes) { episodes = it }
                                Spacer(Modifier.height(19.dp))
                            }
                            if (episodes) {
                                EpisodeList(facts, progress, tvdb?.episodeNames.orEmpty()) { key ->
                                    record(progress.toggleEpisode(facts, key, today()))
                                }
                            } else {
                                Synopsis(tmdb?.overview ?: tvdb?.overview ?: title.overview)
                                if (library.showScores && ratings.isNotEmpty()) ExternalRatings(ratings)
                                Spacer(Modifier.height(18.dp))
                                Text("Details", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                                Spacer(Modifier.height(5.dp))
                                FactPanel(title, tmdb?.originalTitle)
                                val sources = listOfNotNull(
                                    "TMDB".takeIf { tmdb != null },
                                    "TheTVDB".takeIf { tvdb != null }
                                )
                                if (sources.isNotEmpty()) Text("Details via ${sources.joinToString(" and ")}",
                                    Modifier.padding(top = 12.dp), fontSize = 12.sp, color = secondary)
                            }
                        }
                    }
                }
            }
            val favorite = title.id in library.favorites
            Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 14.dp, vertical = 9.dp),
                horizontalArrangement = Arrangement.SpaceBetween) {
                RoundAction(Icons.Rounded.KeyboardArrowDown, "Close details", Color.White, dismiss)
                RoundAction(if (favorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    if (favorite) "Remove from favorites" else "Add to favorites",
                    if (favorite) pink else Color.White) { library.favorite(title.id) }
            }
            Box(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 9.dp)) {
                DetailDock(haze, title, library, navigate)
            }
        }
    }
}

@Composable
private fun RoundAction(icon: ImageVector, label: String, tint: Color, action: () -> Unit) {
    IconButton(action, Modifier.size(44.dp).clip(CircleShape).background(Color.Black.copy(.30f))
        .border(1.dp, Color.White.copy(.13f), CircleShape)) {
        Icon(icon, label, tint = tint, modifier = Modifier.size(24.dp))
    }
}

@Composable
private fun Metadata(title: Title, progress: Progress, rating: Int, showScores: Boolean,
    tmdbScore: String?, rate: (Int) -> Unit) {
    val facts = title.facts
    Text(facts.date, fontSize = 14.sp, lineHeight = 20.sp, color = secondary)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(title.genre, fontSize = 14.sp, lineHeight = 20.sp, color = secondary)
        if (showScores) (tmdbScore ?: facts.score)?.let {
            Spacer(Modifier.width(6.dp))
            Icon(Icons.Rounded.Star, "Audience score", Modifier.size(16.dp), tint = Color(0xff1395ad))
            Text(it, fontSize = 14.sp, color = secondary)
        }
    }
    if (!title.series && progress.watched) {
        Text(progress.date?.let { "Watched • $it" } ?: "Watched", fontSize = 14.sp, lineHeight = 20.sp,
            color = secondary)
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        for (star in 1..5) {
            Box(Modifier.width(20.dp).height(25.dp).clickable(role = Role.Button) { rate(star) },
                contentAlignment = Alignment.Center) {
                Icon(if (star <= rating) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                    "Rate $star out of 5", tint = blue, modifier = Modifier.size(19.dp))
            }
        }
    }
    Text(facts.tagline, fontStyle = FontStyle.Italic, fontSize = 14.sp, lineHeight = 20.sp,
        color = secondary, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 20.dp))
}

@Composable
private fun TrackingActions(
    title: Title, library: Library, progress: Progress, rating: Int,
    toggle: () -> Unit, clear: () -> Unit
) {
    var menu by remember { mutableStateOf(false) }
    val label = when {
        title.series && progress.watched && title.facts.ongoing -> "Up To Date"
        progress.watched -> "Watched"
        title.series -> "Mark up to date"
        else -> "Mark watched"
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.glass(pill).clickable(role = Role.Button, onClick = toggle)
            .heightIn(min = 44.dp).padding(horizontal = 22.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            val icon = when {
                !progress.watched -> Icons.Rounded.RadioButtonUnchecked
                title.series -> Icons.Rounded.CheckCircle
                else -> Icons.Rounded.LibraryAddCheck
            }
            Icon(icon, null, Modifier.size(19.dp))
            Text(label, fontSize = 16.sp, fontWeight = FontWeight.Medium)
        }
        Box {
            IconButton({ menu = true }, Modifier.size(44.dp).glass(CircleShape)) {
                Icon(Icons.Rounded.MoreHoriz, "More actions", Modifier.size(19.dp))
            }
            DropdownMenu(menu, { menu = false }) {
                DropdownMenuItem(text = {
                    Text(if (title.id in library.saved) "Remove from watchlist" else "Add to watchlist")
                }, onClick = {
                    library.save(title.id)
                    menu = false
                })
                if (rating > 0) DropdownMenuItem(text = { Text("Clear rating") }, onClick = {
                    clear()
                    menu = false
                })
                if (progress.watched) DropdownMenuItem(text = { Text("Mark unwatched") }, onClick = {
                    toggle()
                    menu = false
                })
            }
        }
    }
}

@Composable
private fun Synopsis(overview: String) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    var overflow by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().glass().animateContentSize().padding(horizontal = 15.dp, vertical = 14.dp)) {
        Box {
            Text(overview, fontSize = 16.sp, lineHeight = 21.sp, maxLines = if (expanded) Int.MAX_VALUE else 3,
                onTextLayout = { if (!expanded) overflow = it.hasVisualOverflow },
                modifier = Modifier.fillMaxWidth().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawWithContent {
                        drawContent()
                        if (!expanded && overflow) {
                            drawRect(Brush.verticalGradient(.54f to Color.Black, 1f to Color.Black.copy(.2f)),
                                blendMode = BlendMode.DstIn)
                            val last = 21.sp.toPx()
                            drawRect(Brush.horizontalGradient(.73f to Color.Black, .86f to Color.Transparent),
                                topLeft = Offset(0f, size.height - last), blendMode = BlendMode.DstIn)
                        }
                    })
            if (overflow && !expanded) {
                Text("More", Modifier.align(Alignment.BottomEnd).clickable { expanded = true },
                    fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            }
        }
        if (expanded) {
            Text("Less", Modifier.align(Alignment.End)
                .clickable { expanded = false }.padding(top = 4.dp),
                fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        }
    }
}

@Composable
private fun ExternalRatings(ratings: Map<String, String>) {
    val uri = LocalUriHandler.current
    Spacer(Modifier.height(18.dp))
    Text("Ratings", fontWeight = FontWeight.SemiBold)
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for ((source, score) in ratings) {
            Column(Modifier.glass().padding(horizontal = 15.dp, vertical = 10.dp)) {
                Text(source, color = secondary, fontSize = 12.sp)
                Text(score, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
    Text("Data via MDBList", Modifier.clickable { uri.openUri("https://mdblist.com/") }
        .padding(vertical = 4.dp), color = Color.White, fontSize = 12.sp)
}

@Composable
private fun FactPanel(title: Title, originalTitle: String?) {
    val facts = title.facts
    Column(Modifier.fillMaxWidth().glass()) {
        FactRow(Icons.Rounded.DateRange, if (title.series) "First Air Date" else "Release Date", facts.date)
        if (originalTitle != null && originalTitle != title.name) {
            FactRow(Icons.Rounded.LocalMovies, "Original Title", originalTitle)
        }
        if (title.series) {
            val count = facts.seasons.size
            val status = if (facts.ongoing) "Returning Series" else "Ended"
            FactRow(Icons.Rounded.Tv, "Show Status",
                "$count ${if (count == 1) "Season" else "Seasons"} · ${facts.episodes.size} Episodes ($status)")
        }
        facts.studio?.let {
            FactRow(Icons.Rounded.Business, if (title.series) "Original TV Network" else "Production", it)
        }
        facts.runtime?.let {
            FactRow(Icons.Rounded.Schedule, if (title.series) "Episode Runtime" else "Runtime", it)
        }
        title.listing?.let {
            FactRow(Icons.Rounded.Language, "Languages", it.languages.joinToString(", "))
            FactRow(Icons.Rounded.Theaters, "Certificate", it.certificate)
        }
        FactRow(Icons.Rounded.LocalMovies, "Genre", title.genre)
    }
}

@Composable
private fun FactRow(icon: ImageVector, heading: String, value: String) {
    Row(Modifier.fillMaxWidth().heightIn(min = 62.dp).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Icon(icon, null, Modifier.size(20.dp))
        Column {
            Text(heading, fontSize = 14.sp, lineHeight = 18.sp)
            Text(value, fontSize = 13.sp, lineHeight = 17.sp, color = secondary)
        }
    }
    HorizontalDivider(Modifier.padding(start = 50.dp), thickness = .5.dp, color = Color.White.copy(.14f))
}
