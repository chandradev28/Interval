package com.chandradev.interval

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal enum class Tile(val label: String, val media: Boolean? = null,
    val shelf: HomeShelf? = null, val directory: Directory? = null) {
    Movies("Movies", false), Shows("Shows", true),
    Personal("For You"),
    Films("Trending Movies", false, HomeShelf.Films),
    Series("Trending Shows", true, HomeShelf.Series),
    Cinema("Out in Theaters", false, HomeShelf.Cinema),
    Air("On The Air", true, HomeShelf.Air),
    Soon("Upcoming Movies", false, HomeShelf.Soon),
    Premieres("Upcoming Shows", true, HomeShelf.Premieres),
    Year("Browse by Year", directory = Directory.Year),
    Genre("Browse by Genre", directory = Directory.Genre),
    Platform("Browse by Platform", directory = Directory.Platform),
    Collection("Browse Collections", directory = Directory.Collection),
    Network("Browse by TV Networks", true, directory = Directory.Network),
    Studio("Browse by Studios", false, directory = Directory.Studio),
    Guide("TV Guide", true)
}

internal val mediaTiles = listOf(Tile.Movies, Tile.Shows)
internal val discoverTiles = Tile.entries - mediaTiles.toSet()

internal fun restoreOrder(raw: String?, defaults: List<Tile>): List<Tile> =
    (raw.orEmpty().split(',').mapNotNull { key -> defaults.find { it.name == key } } + defaults).distinct()

internal data class ContentChoices(
    val media: List<Tile> = mediaTiles, val tiles: List<Tile> = discoverTiles, val hidden: Set<Tile> = emptySet()
) {
    val kinds = media.filterNot { it in hidden }.mapNotNull { it.media }
    val tabs = listOf(0) + kinds.map { if (it) 2 else 1 }
    val visible = tiles.filter { it !in hidden && (it.media == null || it.media in kinds) }
    fun move(item: Tile, step: Int): ContentChoices {
        val group = if (item in media) media else tiles
        val target = group.indexOf(item) + step
        if (item !in group || target !in group.indices) return this
        val moved = group.toMutableList().apply { remove(item); add(target, item) }
        return if (item in media) copy(media = moved) else copy(tiles = moved)
    }
    fun toggle(item: Tile) = copy(hidden = if (item in hidden) hidden - item else hidden + item)
}

@Composable
internal fun ContentPreferences(library: Library, posters: () -> Unit, navigate: (Section) -> Unit) {
    val choices = library.content
    var sorting by rememberSaveable { mutableIntStateOf(-1) }
    androidx.activity.compose.BackHandler(sorting >= 0) { sorting = -1 }
    val ms = if (library.reduceMotion) 0 else 250
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 36.dp)) {
        item { BigSettingsTitle("Content") }
        listOf(choices.media, choices.tiles).forEachIndexed { group, rows ->
            val editing = sorting == group
            val label = if (group == 0) "What You Track" else "Discovery Sections"
            item("header-$group") {
                Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 11.dp).heightIn(min = 47.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(label, Modifier.weight(1f), fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = pageMuted)
                    IconButton({ sorting = if (editing) -1 else group }) {
                        Icon(if (editing) Icons.Rounded.Check else Icons.Rounded.Menu,
                            if (editing) "Finish reordering" else "Reorder $label", tint = accentText, modifier = Modifier.size(25.dp))
                    }
                }
            }
            itemsIndexed(rows, key = { _, tile -> tile.name }) { index, tile ->
                val tint = when (tile.media) { true -> showColor; false -> movieColor; null -> sun }
                val icon = when (tile) {
                    Tile.Personal -> Icons.Rounded.Psychology
                    Tile.Guide -> Icons.Rounded.CalendarMonth
                    else -> tile.directory?.icon ?: if (tile.media == true) Icons.Rounded.LiveTv else Icons.Rounded.Theaters
                }
                val enabled = tile !in choices.hidden
                val inherited = group == 1 && tile.media != null && tile.media !in choices.kinds
                val background by animateColorAsState(if (editing) tint.copy(.075f) else Color.Transparent,
                    tween(ms), label = "Reorder")
                val interaction = if (editing) Modifier else Modifier.toggleable(enabled && !inherited,
                    enabled = !inherited, role = Role.Switch) { library.setContentChoices(library.content.toggle(tile)) }
                Column(Modifier.animateItem(placementSpec = tween(ms)).groupRow(index, rows.size).background(background)) {
                    Row(Modifier.fillMaxWidth().then(interaction).heightIn(min = 52.dp)
                        .padding(start = 17.dp, end = 18.dp, top = 5.dp, bottom = 5.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Icon(icon, null, Modifier.size(26.dp), tint = tint)
                        Text(tile.label, Modifier.weight(1f).padding(start = 14.dp, end = 8.dp),
                            color = if (inherited) pageMuted else pageText, fontSize = 17.sp, lineHeight = 22.sp)
                        if (editing) {
                            for (step in listOf(-1, 1)) {
                                val allowed = index + step in rows.indices
                                IconButton({ library.setContentChoices(library.content.move(tile, step)) },
                                    Modifier.size(40.dp), enabled = allowed) {
                                    Icon(if (step < 0) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                                        "Move ${tile.label} " + if (step < 0) "up" else "down",
                                        tint = if (allowed) accentText else pageMuted.copy(.3f))
                                }
                            }
                        } else PreferenceSwitch(enabled && !inherited, ms, tint)
                    }
                    if (index < rows.lastIndex) SettingsDivider(58)
                }
            }
            item("note-$group") {
                SettingsHint(if (group == 0)
                    "Turning off hides it everywhere. Nothing is deleted, and it all comes back when you turn it on again. Pickers follow this order, with All first."
                    else "The sections of the Discover screen, in the order they appear there.")
            }
        }
        item {
            SettingsGroup("Display") {
                SettingsLink(Icons.Rounded.Movie, "Posters", movieColor, last = true, action = posters)
                Preference("Hide watched in discovery", library.hideWatched, library::toggleHideWatched)
            }
            SettingsGroup("Your library") {
                SettingsLink(Icons.Rounded.Bookmark, "Watchlist", movieColor) { navigate(Section.Watchlist) }
                SettingsLink(Icons.Rounded.CheckCircle, "Watched", Color(0xff1dbf8e)) { navigate(Section.Watched) }
                SettingsLink(Icons.Rounded.Favorite, "Favorites", showColor, last = true) { navigate(Section.Favorites) }
            }
        }
    }
}

@Composable
internal fun BigSettingsTitle(title: String) {
    Text(title, Modifier.padding(top = 12.dp, bottom = 8.dp), fontWeight = FontWeight.Bold, fontSize = 34.sp,
        lineHeight = 42.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
}

@Composable
internal fun Modifier.groupRow(index: Int, count: Int): Modifier {
    val top = if (index == 0) 26.dp else 0.dp
    val bottom = if (index == count - 1) 26.dp else 0.dp
    return fillMaxWidth().clip(RoundedCornerShape(top, top, bottom, bottom)).background(cardColor)
}

@Composable
internal fun SettingsDivider(start: Int = 20) {
    HorizontalDivider(Modifier.padding(start = start.dp, end = 20.dp), color = pageText.copy(.12f))
}
