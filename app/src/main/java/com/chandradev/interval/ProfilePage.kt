package com.chandradev.interval

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private enum class Panel(val label: String, val icon: Int = 0) {
    Root("Settings"), Content("Content", R.drawable.setting_content), Colors("App Colors", R.drawable.setting_colors),
    IconsPage("App Icons", R.drawable.setting_icons), Details("Details Screen", R.drawable.setting_details),
    Languages("Languages", R.drawable.setting_languages), Providers("Watch Providers", R.drawable.setting_providers),
    Networks("TV Networks", R.drawable.setting_network), Region("Region", R.drawable.setting_region),
    Guide("TV Guide"), GuideProviders("Watch Providers"), Integrations("Integrations"), Misc("Miscellaneous")
}

@Composable
internal fun SettingsPage(library: Library, back: () -> Unit, navigate: (Section) -> Unit) {
    var page by rememberSaveable { mutableStateOf(Panel.Root) }
    var posters by rememberSaveable { mutableStateOf(false) }
    var credits by rememberSaveable { mutableStateOf(false) }
    val root = page == Panel.Root
    val leave: () -> Unit = {
        when (page) {
            Panel.Root -> back()
            Panel.GuideProviders -> page = Panel.Guide
            else -> page = Panel.Root
        }
    }
    BackHandler(!root, leave)
    val holder = rememberSaveableStateHolder()
    val connections = LocalConnections.current
    Surface(Modifier.fillMaxSize(), color = pageColor, contentColor = pageText) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
            if (page != Panel.Networks) Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(52.dp), contentAlignment = Alignment.CenterStart) {
                Box(Modifier.size(44.dp).clip(pill).background(if (LocalNight.current) actionColor else Color.White)
                    .border(1.dp, pageText.copy(.08f), pill).clickable(role = Role.Button, onClick = leave),
                    contentAlignment = Alignment.Center) {
                    Icon(if (root) Icons.Rounded.Close else Icons.Rounded.ChevronLeft, if (root) "Close" else "Back",
                        Modifier.size(28.dp), tint = accentText)
                }
                Text(page.label, Modifier.align(Alignment.Center), fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
            }
            AnimatedContent(page, modifier = Modifier.weight(1f), transitionSpec = {
                val step = if (targetState == Panel.Root) -1 else 1
                val ms = if (library.reduceMotion) 0 else 210
                (fadeIn(tween(ms)) + slideInHorizontally(tween(ms)) { step * it / 7 }) togetherWith
                    (fadeOut(tween(ms)) + slideOutHorizontally(tween(ms)) { -step * it / 7 })
            }, label = "Settings panel") { panel ->
                holder.SaveableStateProvider(panel.name) {
                    if (panel == Panel.Networks) {
                        FavoriteNetworks(library, leave)
                    } else if (panel == Panel.Integrations) {
                        ProviderPage(connections)
                    } else Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                        .padding(start = 16.dp, end = 16.dp, bottom = 26.dp)) {
                        when (panel) {
                            Panel.Root -> {
                                SettingsGroup("General Settings") {
                                    Panel.entries.filter { it.icon != 0 }.forEach { entry ->
                                        SettingsRow(entry.label, icon = {
                                            Image(painterResource(entry.icon), null, Modifier.size(32.dp))
                                        }) { page = entry }
                                    }
                                    SettingsLink(Icons.Rounded.CalendarMonth, "TV Guide", showColor) { page = Panel.Guide }
                                    AppearancePicker(library)
                                }
                                SettingsGroup("More") {
                                    SettingsLink(Icons.Rounded.Extension, "Integrations", Color(0xff9a75fa)) { page = Panel.Integrations }
                                    SettingsLink(Icons.Rounded.MoreHoriz, "Miscellaneous", Color(0xff93949e), last = true) { page = Panel.Misc }
                                }
                            }
                            Panel.Content -> {
                                SettingsGroup("Display") {
                                    SettingsLink(Icons.Rounded.Movie, "Posters", movieColor) { posters = true }
                                    Preference("Hide watched in discovery", library.hideWatched, library::toggleHideWatched)
                                }
                                SettingsGroup("Your library") {
                                    SettingsLink(Icons.Rounded.Bookmark, "Watchlist", movieColor) { navigate(Section.Watchlist) }
                                    SettingsLink(Icons.Rounded.CheckCircle, "Watched", Color(0xff1dbf8e)) { navigate(Section.Watched) }
                                    SettingsLink(Icons.Rounded.Favorite, "Favorites", showColor, last = true) { navigate(Section.Favorites) }
                                }
                            }
                            Panel.Details -> SettingsGroup("Movies and shows") {
                                Preference("Show audience scores", library.showScores, library::toggleScores)
                                SettingsRule()
                                Preference("Autoplay muted trailers", library.autoTrailers, library::toggleTrailers)
                            }
                            Panel.Colors -> ColorPreferences(library)
                            Panel.IconsPage -> LauncherSettings()
                            Panel.Languages -> {
                                SettingsHint("Choose the language for movie and show details when translations are available.")
                                SettingsGroup("Title information") {
                                    metadataLanguages.forEach { (code, name) ->
                                        SettingsOption(name, library.contentLanguage == code) { library.chooseLanguage(code) }
                                    }
                                }
                            }
                            Panel.Providers -> ProviderPreferences(library) { page = Panel.Integrations }
                            Panel.Guide -> {
                                SettingsGroup("Days to show") {
                                    SettingsOption("Sunday to Saturday", !library.guideMonday) { library.chooseGuideMonday(false) }
                                    SettingsOption("Monday to Saturday", library.guideMonday) { library.chooseGuideMonday(true) }
                                }
                                SettingsHint("The guide shows today’s schedule first. If you hide Sundays, it opens on Monday instead.")
                                SettingsGroup("Schedules") {
                                    SettingsLink(Icons.Rounded.LiveTv, "Favorite Networks", showColor) { page = Panel.Networks }
                                    SettingsLink(Icons.Rounded.PlayArrow, "Watch Providers", movieColor, last = true) {
                                        page = Panel.GuideProviders
                                    }
                                }
                                SettingsHint("The guide includes your favorite networks and services selected under Shows. Times are local. TBA means the air time is unknown. Streaming availability may differ from the original air date.")
                            }
                            Panel.GuideProviders -> ProviderPreferences(library, guideOnly = true) { page = Panel.Integrations }
                            Panel.Networks -> Unit
                            Panel.Region -> {
                                SettingsHint("Your region determines streaming availability, release listings and age ratings. Changing it clears your provider filters.")
                                SettingsGroup("Region") {
                                    regions.forEach { (code, name) ->
                                        SettingsOption(name, library.market == code) {
                                            if (library.market != code) library.chooseServices(emptyList(), code)
                                        }
                                    }
                                }
                            }
                            Panel.Misc -> {
                                SettingsGroup("General") {
                                    SettingsLink(Icons.Rounded.Person, "Profile", movieColor) { navigate(Section.Profile) }
                                    Preference("Reduce motion", library.reduceMotion, library::toggleMotion)
                                    SettingsRule()
                                    SettingsLink(Icons.Rounded.Info, "Credits", Color(0xff8e84ee), last = true) { credits = true }
                                }
                                SettingsHint("Interval 0.11.0  ·  Saved on this device")
                            }
                            Panel.Integrations -> Unit
                        }
                    }
                }
            }
        }
    }
    if (posters) PosterSettings(library) { posters = false }
    if (credits) ActionSheet({ credits = false }, title = { Text("Credits") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Data & artwork", color = sun, fontWeight = FontWeight.SemiBold)
            Text("TMDB, TheTVDB, MDBList, SeriesGraph, MetaHub, Box Office Türkiye and District.")
            Text("Trailers via YouTube.")
            Text("This product uses the TMDB API but is not endorsed or certified by TMDB.",
                color = muted, fontSize = 13.sp, lineHeight = 18.sp)
        }
    }, confirmButton = { GlassButton({ credits = false }) { Text("Done") } })
}

@Composable
internal fun SettingsGroup(label: String, content: @Composable ColumnScope.() -> Unit) {
    Text(label, Modifier.padding(start = 20.dp, top = 9.dp, bottom = 10.dp),
        fontWeight = FontWeight.SemiBold, color = if (LocalNight.current) Color(0xff818186) else pageMuted,
        fontSize = 17.sp, lineHeight = 21.sp)
    Column(Modifier.fillMaxWidth().padding(bottom = 12.dp).clip(RoundedCornerShape(26.dp)).background(cardColor),
        content = content)
}

@Composable
internal fun SettingsHint(message: String) {
    Text(message, Modifier.padding(horizontal = 16.dp, vertical = 10.dp), fontSize = 14.sp, lineHeight = 19.sp, color = pageMuted)
}

@Composable
private fun SettingsRule() {
    HorizontalDivider(Modifier.padding(start = 62.dp, end = 20.dp), thickness = 1.dp, color = pageText.copy(.11f))
}

@Composable
private fun SettingsRow(label: String, last: Boolean = false, icon: @Composable () -> Unit, onClick: () -> Unit) {
    Box {
        Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 60.dp).padding(start = 19.dp, end = 16.dp, top = 9.dp, bottom = 9.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(32.dp), contentAlignment = Alignment.Center) { icon() }
            Text(label, Modifier.weight(1f).padding(start = 11.dp, end = 6.dp), fontSize = 17.sp, lineHeight = 22.sp)
            Icon(Icons.Rounded.ChevronRight, null, Modifier.size(21.dp), tint = pageText.copy(.28f))
        }
        if (!last) Box(Modifier.align(Alignment.BottomCenter)) { SettingsRule() }
    }
}

@Composable
internal fun SettingsLink(icon: ImageVector, label: String, color: Color, last: Boolean = false, action: () -> Unit) {
    SettingsRow(label, last, { Icon(icon, null, Modifier.size(27.dp), tint = color) }, action)
}

@Composable
internal fun SettingsOption(label: String, chosen: Boolean, leading: (@Composable () -> Unit)? = null, choose: () -> Unit) {
    Row(Modifier.fillMaxWidth().selectable(chosen, role = Role.Button, onClick = choose)
        .heightIn(min = 54.dp).padding(horizontal = 20.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        leading?.invoke()
        Text(label, Modifier.weight(1f), fontSize = 16.sp, lineHeight = 21.sp)
        if (chosen) Icon(Icons.Rounded.Check, null, Modifier.size(22.dp), tint = accentText)
    }
}

@Composable
private fun AppearancePicker(library: Library) {
    val night = LocalNight.current
    BoxWithConstraints(Modifier.padding(horizontal = 20.dp, vertical = 15.dp).fillMaxWidth().clip(pill)
        .background(if (night) Color(0xff303035) else Color(0xffe8e8ed)).padding(2.dp)) {
        val slot = maxWidth / 3
        val offset by androidx.compose.animation.core.animateDpAsState(slot * library.appearance.ordinal,
            tween(if (library.reduceMotion) 0 else 190), label = "Appearance choice")
        Box(Modifier.matchParentSize()) {
            Box(Modifier.offset(x = offset).width(slot).fillMaxHeight().clip(pill)
                .background(if (night) Color(0xff696970) else Color.White))
        }
        Row(Modifier.fillMaxWidth().selectableGroup()) {
            Appearance.entries.forEach { option ->
                Box(Modifier.weight(1f).selectable(library.appearance == option, role = Role.RadioButton) {
                    library.chooseAppearance(option)
                }.heightIn(min = 28.dp).padding(vertical = 3.dp), contentAlignment = Alignment.Center) {
                    Text(option.name, fontSize = 13.sp, lineHeight = 17.sp)
                }
            }
        }
    }
}

@Composable
private fun Preference(label: String, enabled: Boolean, toggle: () -> Unit) {
    Row(Modifier.fillMaxWidth().toggleable(enabled, role = Role.Switch) { toggle() }
        .heightIn(min = 58.dp).padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(label, Modifier.weight(1f), fontSize = 16.sp)
        Switch(enabled, onCheckedChange = null, colors = SwitchDefaults.colors(
            checkedTrackColor = accentText, checkedThumbColor = if (LocalNight.current) Color.Black else Color.White))
    }
}

@Composable
private fun PosterSettings(library: Library, close: () -> Unit) {
    var size by rememberSaveable { mutableStateOf(library.posterSize) }
    var radius by rememberSaveable { mutableIntStateOf(library.posterRadius) }
    var gap by rememberSaveable { mutableIntStateOf(library.posterSpacing) }
    ActionSheet(close, title = { Text("Posters") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap.dp, Alignment.CenterHorizontally)) {
                repeat(size.columns) {
                    Box(Modifier.width((size.widthDp(360, gap) * .53f).dp)
                        .aspectRatio(2f / 3f).glass(RoundedCornerShape(radius.dp), lavender.copy(.16f)),
                        contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Movie, null, tint = sun)
                    }
                }
            }
            PosterChoice("Size", PosterSize.entries.map { it.name to it.code }, size.code) {
                size = PosterSize.fromCode(it)
            }
            PosterChoice("Corners", listOf("Sharp" to 0, "Soft" to 9, "Round" to 19), radius) { radius = it }
            PosterChoice("Spacing", listOf("Tight" to 6, "Regular" to 14, "Wide" to 22), gap) { gap = it }
        }
    }, confirmButton = { GlassButton({ library.setPosters(size, radius, gap); close() }) { Text("Save") } },
        dismissButton = { GlassButton({ size = PosterSize.Medium; radius = 19; gap = 14 }) { Text("Reset") } })
}

@Composable
private fun PosterChoice(label: String, choices: List<Pair<String, Int>>, value: Int, choose: (Int) -> Unit) {
    Text(label, color = muted, fontSize = 14.sp)
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        choices.forEach { (name, option) -> FilterPill(name, value == option) { choose(option) } }
    }
}
