package com.chandradev.interval

import android.content.Intent
import android.net.Uri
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal val ink = Color(0xff131315)
internal val coral = Color(0xffff9278)
internal val muted = Color(0xff9b9ba2)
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
            MaterialTheme(colorScheme = darkColorScheme(primary = coral, background = ink)) {
                val library = remember { Library(prefs) }
                var place by remember { mutableStateOf(prefs.getString("place", null) ?: places.first()) }
                ProvideTextStyle(TextStyle(fontFamily = outfit, fontSize = 16.sp)) {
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
    var section by rememberSaveable { mutableStateOf(Section.Movies) }
    var query by rememberSaveable { mutableStateOf("") }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var languages by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var newOnly by rememberSaveable { mutableStateOf(false) }
    val lift = rememberPosterLift()
    val focus = LocalFocusManager.current
    val navigate: (Section) -> Unit = {
        if (section != it) {
            languages = emptyList()
            newOnly = false
            section = it
        }
    }
    BackHandler(enabled = selected == null && section != Section.Movies) { navigate(Section.Movies) }
    BackHandler(enabled = selected != null) { selected = null }
    val titles = when (section) {
        Section.Movies, Section.Upcoming -> movieListings(section == Section.Upcoming, languages.toSet(), newOnly)
        Section.Shows -> selectTitles(Shelf.Shows, "", null)
        Section.Watchlist -> selectTitles(Shelf.All, "", library.saved)
        Section.Watched -> selectTitles(Shelf.All, "", library.watched)
        Section.Favorites -> selectTitles(Shelf.All, "", library.favorites)
        Section.Search -> selectTitles(Shelf.All, query, null)
        Section.Theatres -> emptyList()
    }

    Surface(modifier = if (selected == null) Modifier else Modifier.clearAndSetSemantics {},
        color = ink, contentColor = Color.White) {
        Box(Modifier.fillMaxSize().liftOverlay(lift)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) {
            Column(Modifier.fillMaxSize()) {
                MovieHeader(section, place, onPlace, navigate,
                    back = { if (section == Section.Movies) exit() else navigate(Section.Movies) }
                ) {
                    when (section) {
                        Section.Movies, Section.Upcoming -> MovieFilters(
                            languages.toSet(), { languages = it.toList() }, newOnly, { newOnly = it },
                            upcoming = section == Section.Upcoming
                        )
                        Section.Search -> OutlinedTextField(query, { query = it }, singleLine = true,
                            leadingIcon = { Icon(Icons.Rounded.Search, null) },
                            placeholder = { Text("Find movies and shows") }, shape = pill,
                            modifier = Modifier.fillMaxWidth().padding(16.dp))
                        else -> Spacer(Modifier.height(10.dp))
                    }
                }
                key(section, languages, newOnly, query) {
                    when {
                        section == Section.Theatres -> TheatreSearch(place)
                        titles.isEmpty() -> Text(
                            when (section) {
                                Section.Watchlist -> "Tap the flame on a movie or show to save it here."
                                Section.Watched -> "Open a title and mark it watched to add it here."
                                Section.Favorites -> "Tap the heart on a movie or show to add it here."
                                else -> "No matches. Try another title or filter."
                            }, Modifier.padding(20.dp), color = muted
                        )
                        else -> MovieGrid(titles, library.saved, lift, {
                            focus.clearFocus()
                            selected = it.id
                        }, library::save)
                    }
                }
            }
            Box(Modifier.align(Alignment.BottomCenter)
                .background(Brush.verticalGradient(listOf(Color.Transparent, ink.copy(.9f))))
                .navigationBarsPadding().imePadding().padding(bottom = 16.dp)) {
                MovieNavigation(section, navigate)
            }
        }
    }
    AnimatedVisibility(
        visible = selected != null,
        enter = fadeIn(tween(190)) + scaleIn(initialScale = .95f, animationSpec = tween(260)),
        exit = fadeOut(tween(160)) + scaleOut(targetScale = .97f, animationSpec = tween(160))
    ) {
        val title = remember { catalog.find { it.id == selected } } ?: return@AnimatedVisibility
        Details(title, library, dismiss = { selected = null }, navigate = {
            selected = null
            navigate(it)
        })
    }
}

@Composable
private fun TheatreSearch(place: String) {
    val context = LocalContext.current
    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Cinemas near $place", fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
        OutlinedButton({
            val query = Uri.encode("movie theatres near $place")
            val uri = Uri.parse("https://www.google.com/maps/search/?api=1&query=$query")
            context.startActivity(Intent(Intent.ACTION_VIEW, uri))
        }) { Text("Find theatres in Maps") }
    }
}
