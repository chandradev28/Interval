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
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val darkBar = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = darkBar, navigationBarStyle = darkBar)
        if (Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
        val prefs = getSharedPreferences("library", MODE_PRIVATE)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = pink, background = ink, surface = ink, onSurface = Color.White)) {
                val library = remember { Library(prefs) }
                val connections = remember { Connections(applicationContext) }
                CompositionLocalProvider(LocalConnections provides connections,
                    LocalTextStyle provides TextStyle(fontFamily = outfit, fontSize = 16.sp)) {
                    Interval(library, exit = { finish() })
                }
            }
        }
    }
}

@Composable
private fun Interval(
    library: Library, exit: () -> Unit
) {
    var section by rememberSaveable { mutableStateOf(Section.Home) }
    var destination by rememberSaveable { mutableStateOf("") }
    var profile by rememberSaveable { mutableStateOf(false) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var origin by remember { mutableStateOf(Rect.Zero) }
    val holder = rememberSaveableStateHolder()
    val focus = LocalFocusManager.current
    val navigate: (Section) -> Unit = {
        focus.clearFocus()
        profile = it == Section.Profile
        if (!profile) section = it
    }
    val back: () -> Unit = {
        when {
            selected != null -> selected = null
            profile -> profile = false
            section == Section.Directory || section == Section.Guide -> navigate(Section.Spotlight)
            section != Section.Home -> navigate(Section.Home)
            else -> exit()
        }
    }
    BackHandler(enabled = selected != null || profile || section != Section.Home) { back() }
    val open: OpenTitle = { title, bounds ->
        focus.clearFocus()
        library.rememberTitle(title)
        origin = bounds
        selected = title.id
    }
    val lift = rememberPosterLift()
    val dockScroll = remember(section, profile) { DockScroll() }
    Surface(modifier = if (selected != null) Modifier.clearAndSetSemantics {} else Modifier,
        color = ink, contentColor = Color.White) {
        Box(Modifier.fillMaxSize().liftOverlay(lift)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) {
            Box(Modifier.fillMaxSize().nestedScroll(dockScroll)) {
                CompositionLocalProvider(LocalDockScroll provides dockScroll) {
                    Box(if (profile) Modifier.clearAndSetSemantics {} else Modifier) {
                        holder.SaveableStateProvider(section.name) {
                            if (section == Section.Home) {
                                TrackerHome(library, navigate, open)
                            } else if (section == Section.Spotlight) {
                                SpotlightHome(library, lift, open, navigate) {
                                    holder.removeState(Section.Directory.name)
                                    destination = it
                                    navigate(Section.Directory)
                                }
                            } else if (section == Section.Directory) {
                                key(destination) {
                                    HomeDirectory(destination, library, lift, open, back, !profile && selected == null)
                                }
                            } else if (section == Section.Search) {
                                SearchPage(library, back, open)
                            } else {
                                Browse(section, library, { profile = true }, back, lift, open)
                            }
                        }
                    }
                    AnimatedVisibility(visible = profile,
                        enter = fadeIn(tween(165)) + slideInHorizontally(tween(230)) { it / 6 },
                        exit = fadeOut(tween(140)) + slideOutHorizontally(tween(180)) { it / 6 }) {
                        ProfilePage(library, back, navigate)
                    }
                }
            }
            if (selected == null) {
                IntervalDock(dockScroll, library, navigate, section = section.takeUnless { profile })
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
    onProfile: () -> Unit, back: () -> Unit,
    lift: PosterLift, open: OpenTitle
) {
    val titles = when (section) {
        Section.Watchlist -> library.titles.filter { it.id in library.saved }
        Section.Watched -> library.titles.filter { it.id in library.watched }
        Section.Favorites -> library.titles.filter { it.id in library.favorites }
        else -> emptyList()
    }
    Column(Modifier.fillMaxSize().topGlow()) {
        MovieHeader(section, onProfile, back)
        if (section in listOf(Section.Explore, Section.Upcoming, Section.Calendar, Section.Guide)) {
            if (LocalConnections.current.enabled(Provider.TMDB)) {
                if (section == Section.Calendar || section == Section.Guide) ReleaseCalendar(library, open, section == Section.Guide)
                else GuideBrowser(section, library, lift, open)
            } else {
                GlassButton(onProfile, Modifier.padding(16.dp)) { Text("Connect TMDB in Profile to browse") }
            }
        } else {
            if (titles.isEmpty()) {
                Text(when (section) {
                    Section.Watchlist -> "Tap a bookmark to add a movie or show here."
                    Section.Watched -> "Open a title and mark it watched to add it here."
                    Section.Favorites -> "Tap the heart on a movie or show to add it here."
                    else -> "No titles yet."
                }, Modifier.padding(20.dp), color = muted)
            } else {
                MovieGrid(titles, library, lift, open)
            }
        }
    }
}
