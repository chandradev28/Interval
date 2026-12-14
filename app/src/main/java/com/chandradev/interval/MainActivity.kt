package com.chandradev.interval

import androidx.compose.ui.geometry.Rect
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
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
import androidx.compose.ui.graphics.Brush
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
                var place by remember { mutableStateOf(prefs.getString("place", null) ?: places.first()) }
                val connections = remember { Connections(applicationContext) }
                CompositionLocalProvider(LocalConnections provides connections,
                    LocalTextStyle provides TextStyle(fontFamily = outfit, fontSize = 16.sp)) {
                    Interval(library, place,
                        onPlace = {
                            place = it
                            prefs.edit().putString("place", it).apply()
                        },
                        exit = { finish() }
                    )
                }
            }
        }
    }
}

@Composable
private fun Interval(
    library: Library, place: String, onPlace: (String) -> Unit, exit: () -> Unit
) {
    var section by rememberSaveable { mutableStateOf(Section.Home) }
    var profile by rememberSaveable { mutableStateOf(false) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var origin by remember { mutableStateOf(Rect.Zero) }
    val holder = rememberSaveableStateHolder()
    val focus = LocalFocusManager.current
    val navigate: (Section) -> Unit = {
        focus.clearFocus()
        profile = false
        section = it
    }
    val back: () -> Unit = {
        when {
            selected != null -> selected = null
            profile -> profile = false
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
    val haze = remember { HazeState() }
    val hidden = profile || selected != null
    Surface(modifier = if (hidden) Modifier.clearAndSetSemantics {} else Modifier,
        color = ink, contentColor = Color.White) {
        Box(Modifier.fillMaxSize().liftOverlay(lift)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) {
            Box(Modifier.fillMaxSize().hazeSource(haze)) {
                holder.SaveableStateProvider(section.name) {
                    if (section == Section.Search) {
                        SearchPage(place, library, back, open)
                    } else {
                        Browse(section, library, place, onPlace, { profile = true }, back, navigate, lift, open)
                    }
                }
            }
            if (WindowInsets.ime.asPaddingValues().calculateBottomPadding() == 0.dp) {
                Box(Modifier.align(Alignment.BottomCenter)
                    .background(Brush.verticalGradient(listOf(Color.Transparent, ink.copy(.9f))))
                    .navigationBarsPadding().padding(bottom = 16.dp)) {
                    MovieNavigation(section, navigate, haze)
                }
            }
        }
    }
    AnimatedVisibility(visible = profile,
        enter = fadeIn(tween(165)) + slideInHorizontally(tween(230)) { it / 6 },
        exit = fadeOut(tween(140)) + slideOutHorizontally(tween(180)) { it / 6 }) {
        ProfilePage(library, place, onPlace, back, navigate)
    }
    PosterTransition(selected, origin, library, dismiss = { selected = null }, navigate = {
        selected = null
        navigate(it)
    })
}

@Composable
private fun Browse(
    section: Section, library: Library, place: String, onPlace: (String) -> Unit,
    onProfile: () -> Unit, back: () -> Unit, navigate: (Section) -> Unit,
    lift: PosterLift, open: OpenTitle
) {
    var languages by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var newOnly by rememberSaveable { mutableStateOf(false) }
    val hideWatched = library.hideWatched && section in listOf(Section.Home, Section.Shows)
    val titles = when (section) {
        Section.Home, Section.Upcoming -> movieListings(section == Section.Upcoming, languages.toSet(), newOnly)
        Section.Shows -> selectTitles(Shelf.Shows, "", null)
        Section.Watchlist -> library.titles.filter { it.id in library.saved }
        Section.Watched -> library.titles.filter { it.id in library.watched }
        Section.Favorites -> library.titles.filter { it.id in library.favorites }
        Section.Search -> emptyList()
    }.filterNot { hideWatched && it.id in library.watched }
    val live = LocalConnections.current.enabled(Provider.TMDB) &&
        section in listOf(Section.Home, Section.Shows, Section.Upcoming)
    Column(Modifier.fillMaxSize().topGlow()) {
        MovieHeader(section, place, onPlace, onProfile, back) {
            if (!live && (section == Section.Home || section == Section.Upcoming)) {
                MovieFilters(languages.toSet(), { languages = it.toList() }, newOnly, { newOnly = it },
                    upcoming = section == Section.Upcoming, openUpcoming = { navigate(Section.Upcoming) })
            } else {
                Spacer(Modifier.height(10.dp))
            }
        }
        if (live) {
            GuideBrowser(section, library, lift, open)
            return@Column
        }
        if (section == Section.Home || section == Section.Shows) {
            GlassButton(onProfile, Modifier.padding(start = 16.dp, bottom = 8.dp)) {
                Text("Offline picks  ·  Connect TMDB in Profile", fontSize = 13.sp)
            }
        }
        key(languages, newOnly) {
            if (titles.isEmpty()) {
                Text(when (section) {
                    Section.Watchlist -> "Tap a bookmark to add a movie or show here."
                    Section.Watched -> "Open a title and mark it watched to add it here."
                    Section.Favorites -> "Tap the heart on a movie or show to add it here."
                    else -> if (hideWatched) "No unwatched titles here. Check your filters or profile settings."
                        else "No matches. Try another filter."
                }, Modifier.padding(20.dp), color = muted)
            } else {
                MovieGrid(titles, library, lift, open)
            }
        }
    }
}
