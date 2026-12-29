package com.chandradev.interval

import androidx.compose.ui.geometry.Rect
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal val ink = Color(0xff101016)
internal val coral = Color(0xffff9278)
internal val muted = Color(0xffc3c0cf)
internal val pill = RoundedCornerShape(50)
internal val outfit = FontFamily(
    Font(R.font.outfit_regular, FontWeight.Normal),
    Font(R.font.outfit_medium, FontWeight.Medium),
    Font(R.font.outfit_semibold, FontWeight.SemiBold)
)

class MainActivity : ComponentActivity() {
    private val foreground by lazy { ForegroundClock(getSharedPreferences("profile-time", MODE_PRIVATE)) }

    override fun onResume() {
        super.onResume()
        foreground.resume()
        TrackingStore.get(applicationContext).refresh()
    }

    override fun onPause() {
        foreground.pause()
        super.onPause()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val darkBar = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = darkBar, navigationBarStyle = darkBar)
        if (Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
        val prefs = getSharedPreferences("library", MODE_PRIVATE)
        setContent {
            val library = remember { Library(prefs, TrackingStore.get(applicationContext)) }
            IntervalTheme(library) {
                val connections = remember { Connections(applicationContext) }
                CompositionLocalProvider(LocalConnections provides connections,
                    LocalTextStyle provides TextStyle(fontFamily = outfit, fontSize = 16.sp)) {
                    Interval(library, foreground, exit = { finish() })
                    library.tracking?.let { TrackingRemoval(it) }
                }
            }
        }
    }
}

@Composable
private fun Interval(
    library: Library, foreground: ForegroundClock, exit: () -> Unit
) {
    var section by rememberSaveable { mutableStateOf(Section.Home) }
    var destination by rememberSaveable { mutableStateOf("") }
    var settings by rememberSaveable { mutableStateOf(false) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var origin by remember { mutableStateOf(Rect.Zero) }
    val holder = rememberSaveableStateHolder()
    val focus = LocalFocusManager.current
    var searchFrom by rememberSaveable { mutableStateOf(Section.Home) }
    val searching = section == Section.Search
    val page = if (searching) searchFrom else section
    var searchDetail by remember { mutableStateOf<DetailPage?>(null) }
    var searchOrigin by remember { mutableStateOf(Rect.Zero) }
    val dockScroll = remember(section) { DockScroll() }
    var beforeProfile by rememberSaveable { mutableStateOf(Section.Home) }
    var beforeShortcut by rememberSaveable { mutableStateOf(Section.Home) }
    val navigate: (Section) -> Unit = {
        searchDetail = null
        if (it == Section.Search) {
            if (section != Section.Search) {
                searchFrom = section
                holder.removeState(Section.Search.name)
            } else dockScroll.editSearch?.invoke()
        }
        focus.clearFocus()
        if (it == Section.Profile && section != Section.Profile && section != Section.Search) beforeProfile = section
        if (it in libraryShortcuts && section !in libraryShortcuts && section != Section.Search) {
            beforeShortcut = if (section == Section.FullLibrary) section else Section.Home
        }
        settings = it == Section.Settings
        if (!settings) section = it
    }
    var directoryFrom by rememberSaveable { mutableStateOf(Section.Spotlight) }
    val browse: (String) -> Unit = {
        holder.removeState(Section.Directory.name)
        directoryFrom = section
        destination = it
        navigate(Section.Directory)
    }
    val back: () -> Unit = {
        when {
            selected != null -> selected = null
            settings -> settings = false
            searchDetail != null -> searchDetail = null
            section == Section.Search -> navigate(searchFrom)
            section == Section.Profile -> navigate(beforeProfile)
            section == Section.Directory -> navigate(directoryFrom)
            section == Section.Guide -> navigate(Section.Spotlight)
            section in libraryShortcuts -> navigate(beforeShortcut)
            section != Section.Home -> navigate(Section.Home)
            else -> exit()
        }
    }
    BackHandler(enabled = selected != null || settings || section != Section.Home) { back() }
    val open: OpenTitle = { title, bounds ->
        focus.clearFocus()
        library.rememberTitle(title)
        origin = bounds
        selected = title.id
    }
    val themed = page != Section.Directory || destination != Directory.Collection.name
    val light = !LocalNight.current && (settings || themed) && selected == null && searchDetail == null
    val activity = androidx.activity.compose.LocalActivity.current
    SideEffect {
        activity?.window?.let { window ->
            val bars = androidx.core.view.WindowCompat.getInsetsController(window, window.decorView)
            bars.isAppearanceLightStatusBars = light && (settings || page !in listOf(Section.Home, Section.Spotlight))
            bars.isAppearanceLightNavigationBars = light
        }
    }
    val lift = rememberPosterLift()
    val dockArt = rememberDockBackdrop()
    Surface(modifier = if (selected != null) Modifier.clearAndSetSemantics {} else Modifier,
        color = ink, contentColor = Color.White) {
        Box(Modifier.fillMaxSize().liftOverlay(lift)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) {
            Box(Modifier.fillMaxSize().dockSource(dockArt).nestedScroll(dockScroll)) {
                CompositionLocalProvider(LocalDockScroll provides dockScroll,
                    LocalHeroActive provides (!searching && !settings && selected == null && searchDetail == null)) {
                    CompositionLocalProvider(LocalContentColor provides if (themed) pageText else Color.White) {
                        // Keep the original layout and scroll position underneath the search editor.
                        val background = if (searching) rememberDockBackdrop() else null
                        val behind = if (searching) Modifier.consumeWindowInsets(WindowInsets.ime)
                            .dockSource(background) else Modifier
                        val pageReveal = remember(page) { androidx.compose.animation.core.Animatable(if (library.reduceMotion) 1f else 0f) }
                        LaunchedEffect(page, library.reduceMotion) {
                            if (library.reduceMotion) pageReveal.snapTo(1f) else pageReveal.animateTo(1f, tween(225))
                        }
                        Box((if (settings || searching) behind.clearAndSetSemantics {} else behind).graphicsLayer {
                            alpha = pageReveal.value
                            translationY = 9.dp.toPx() * (1f - pageReveal.value)
                        }) {
                            holder.SaveableStateProvider(page.name) {
                                if (library.content.kinds.isEmpty() || (page == Section.Guide && true !in library.content.kinds)) {
                                    Box(Modifier.fillMaxSize(), contentAlignment = androidx.compose.ui.Alignment.Center) {
                                        GlassButton({ navigate(Section.Settings) }) { Text("Choose what you track in Content") }
                                    }
                                } else if (page == Section.Home) {
                                    TrackerHome(library, navigate, open, browse)
                                } else if (page == Section.Statistics) {
                                    StatisticsPage(library, open)
                                } else if (page == Section.FullLibrary) {
                                    FullLibraryPage(library, open)
                                } else if (page == Section.Profile) {
                                    ProfilePage(library, foreground, open)
                                } else if (page == Section.Spotlight) {
                                    SpotlightHome(library, lift, open, navigate, browse)
                                } else if (page == Section.Directory) {
                                    key(destination) {
                                        HomeDirectory(destination, library, lift, open, back, !searching && !settings && selected == null)
                                    }
                                } else if (page == Section.Guide) {
                                    WeeklyTvGuide(library, open) { navigate(Section.Settings) }
                                } else {
                                    Browse(page, library, { navigate(Section.Profile) }, { navigate(Section.Settings) }, back, lift, open)
                                }
                            }
                        }
                        if (searching) holder.SaveableStateProvider(Section.Search.name) {
                            CompositionLocalProvider(LocalContentColor provides pageText) {
                                SearchPage(library, background, back, open,
                                    active = selected == null && searchDetail == null && !settings) { detail, card ->
                                    searchOrigin = card
                                    searchDetail = detail
                                }
                            }
                        }
                    }
                    AnimatedVisibility(visible = settings,
                        enter = fadeIn(tween(165)) + slideInHorizontally(tween(230)) { it / 6 },
                        exit = fadeOut(tween(140)) + slideOutHorizontally(tween(180)) { it / 6 }) {
                        SettingsPage(library, back, navigate)
                    }
                }
            }
            if (!settings) {
                IntervalDock(dockScroll, library, navigate, section = section, showSearch = section != Section.FullLibrary && section != Section.Statistics, backdrop = dockArt)
            }
            AnimatedVisibility(searchDetail != null, enter = EnterTransition.None, exit = ExitTransition.None) {
                val initial = remember { searchDetail }
                if (initial != null) DetailMotion(null, searchOrigin, library) {
                    DetailStack(initial, library, { searchDetail = null }, navigate)
                }
            }
        }
    }
    PosterTransition(selected, origin, library, dismiss = { selected = null }, navigate = {
        selected = null
        navigate(it)
    })
}

@Composable
private fun Browse(
    section: Section, library: Library,
    onProfile: () -> Unit, onSettings: () -> Unit, back: () -> Unit,
    lift: PosterLift, open: OpenTitle
) {
    val titles = when (section) {
        Section.Watchlist -> library.titles.filter { it.id in library.saved }
        Section.Watched -> library.titles.filter { it.id in library.watched }
        Section.Favorites -> library.titles.filter { it.id in library.favorites }
        else -> emptyList()
    }
    Column(Modifier.fillMaxSize().background(pageColor)) {
        MovieHeader(section, library.photo, onProfile, back)
        if (section == Section.Downloads) DownloadsPage(library, open)
        else if (section in listOf(Section.Explore, Section.Upcoming, Section.Calendar)) {
            if (LocalConnections.current.enabled(Provider.TMDB)) {
                if (section == Section.Calendar) ReleaseCalendar(library, open)
                else GuideBrowser(section, library, lift, open)
            } else {
                GlassButton(onSettings, Modifier.padding(16.dp)) { Text("Connect TMDB in Settings to browse") }
            }
        } else {
            if (titles.isEmpty()) {
                Text(when (section) {
                    Section.Watchlist -> "Tap a bookmark to add a movie or show here."
                    Section.Watched -> "Open a title and mark it watched to add it here."
                    Section.Favorites -> "Tap the heart on a movie or show to add it here."
                    else -> "No titles yet."
                }, Modifier.padding(20.dp), color = pageMuted)
            } else {
                MovieGrid(titles, library, lift, open)
            }
        }
    }
}
