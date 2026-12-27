package com.chandradev.interval

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
    Country("Browse by Country", directory = Directory.Country),
    Guide("TV Guide", true)
}

internal val mediaTiles = listOf(Tile.Movies, Tile.Shows)
internal val discoverTiles = Tile.entries - mediaTiles.toSet()

internal fun restoreOrder(raw: String?, defaults: List<Tile>): List<Tile> {
    // Older versions let the carousel move anywhere in the saved discovery order.
    val pinned = defaults.filter { it == Tile.Personal }
    val saved = raw.orEmpty().split(',').mapNotNull { key -> defaults.find { it.name == key } }
    return (pinned + saved + defaults).distinct()
}

internal data class ContentChoices(
    val media: List<Tile> = mediaTiles, val tiles: List<Tile> = discoverTiles, val hidden: Set<Tile> = emptySet()
) {
    val kinds = media.filterNot { it in hidden }.mapNotNull { it.media }
    val tabs = listOf(0) + kinds.map { if (it) 2 else 1 }
    val visible = tiles.filter { it !in hidden && (it.media == null || it.media in kinds) }
    fun move(item: Tile, step: Int): ContentChoices {
        val group = if (item in media) media else tiles
        val target = group.indexOf(item) + step
        if (item == Tile.Personal || item !in group || target !in group.indices || group[target] == Tile.Personal) return this
        val moved = group.toMutableList().apply { remove(item); add(target, item) }
        return if (item in media) copy(media = moved) else copy(tiles = moved)
    }
    fun toggle(item: Tile) = copy(hidden = if (item in hidden) hidden - item else hidden + item)
}

@Composable
internal fun ContentPreferences(library: Library, posters: () -> Unit, navigate: (Section) -> Unit) {
    val choices = library.content
    val scroll = rememberScrollState()
    var viewportY by remember { mutableFloatStateOf(0f) }
    Column(Modifier.fillMaxSize().onGloballyPositioned { viewportY = it.positionInRoot().y }
        .verticalScroll(scroll).padding(horizontal = 16.dp).padding(bottom = 36.dp)) {
        BigSettingsTitle("Content")
        ReorderTiles("What You Track", choices.media, scroll, viewportY, library)
        SettingsHint("Turning off a type hides it without deleting anything. Drag the handles to change the order on Home and in pickers. All stays first.")
        ReorderTiles("Discovery Sections", choices.tiles, scroll, viewportY, library)
        SettingsHint("For You stays at the top when enabled. Drag the handles to reorder the other sections or turn off a section to hide it.")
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
