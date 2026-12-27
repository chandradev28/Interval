package com.chandradev.interval

import android.content.SharedPreferences
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

internal data class Progress(
    val watched: Boolean,
    val date: String?,
    val episodes: Set<String>
) {
    val regularCount get() = episodes.count { !it.startsWith("S0E") }
    private fun specials() = episodes.filterTo(mutableSetOf()) { it.startsWith("S0E") }

    fun markAll(facts: TitleFacts, complete: Boolean, today: String) =
        if (complete) Progress(true, today, facts.episodes + specials()) else Progress(false, null, specials())

    fun toggleEpisode(facts: TitleFacts, key: String, today: String): Progress {
        if (key.startsWith("S0E") && (key.drop(3).toIntOrNull() ?: 0) > 0)
            return copy(episodes = episodes.toggle(key))
        require(key in facts.episodes)
        val next = episodes.toggle(key)
        val complete = next.containsAll(facts.episodes)
        return Progress(complete, if (complete) today else null, next)
    }
}

// Explicit watched actions are library membership, independent of playback history.
internal fun manualWatchKeys(prior: Set<String>, previousEpisodes: Set<String>, progress: Progress,
    manual: Boolean): Set<String> {
    val retained = prior.intersect(progress.episodes)
    val marked = if (manual) progress.episodes - previousEpisodes else emptySet()
    val whole = progress.watched && (manual || "whole" in prior)
    return if (whole) retained + marked + "whole" else retained + marked
}

// Older versions recorded both actions in the same place. A duration was only
// stored by the player. Never discard an ambiguous completion from history.
internal fun legacyWatchKeys(watched: Boolean, episodes: Set<String>, played: (String) -> Boolean): Set<String> =
    if (watched && episodes.isEmpty() && !played("movie")) setOf("whole")
    else episodes.filterNotTo(mutableSetOf(), played)

// Keep the original preference codes so saved Large selections migrate without a reset.
internal enum class PosterSize(val code: Int, val columns: Int) {
    Small(3, 3), Medium(2, 2), Large(1, 2);

    fun widthDp(screenWidth: Int, gap: Int): Float {
        val available = (screenWidth - 32 - gap * (columns - 1)).coerceAtLeast(columns)
        val slot = available.toFloat() / columns
        return when (this) {
            Small -> minOf(slot, 104f)
            Medium -> minOf(slot, 160f) * .92f
            Large -> minOf(slot, 160f)
        }
    }

    companion object {
        fun fromCode(code: Int) = entries.firstOrNull { it.code == code } ?: Medium
    }
}

internal data class MiscOptions(
    val liquid: Boolean = false,
    val coverBorders: Boolean = false,
    val quickKeyboard: Boolean = true,
    val recent: Boolean = true,
    val keepTabs: Boolean = false,
    val completionDates: Boolean = true,
    val collectionProgress: Boolean = true,
    val hideUnwatchedStills: Boolean = false
) {
    fun shelfLabel(year: Int, finishedOn: String?): String? =
        finishedOn?.takeIf { completionDates && it.isNotBlank() } ?: year.takeIf { it > 0 }?.toString()

    fun episodeStill(watched: Boolean, image: String?): String? =
        image.takeUnless { hideUnwatchedStills && !watched }
}

internal class Library(private val prefs: SharedPreferences) {
    var plugins by mutableStateOf(prefs.plugins())
        private set
    fun updatePlugins(next: Plugins) {
        plugins = next
        prefs.edit().putString(PLUGINS_KEY, next.encode()).apply()
    }

    var addons by mutableStateOf(readAddons(prefs.getString("stream-addons","[]") ?: "[]"))
        private set
    fun updateAddons(next: List<StreamAddon>) {
        addons = next.distinctBy { it.manifest }
        prefs.edit().putString("stream-addons", org.json.JSONArray(addons.map { it.json() }).toString()).apply()
    }
    val continuing = ContinueStore(prefs)
    fun resumePoint(key: String) = prefs.getLong("position-$key",0L)

    var misc by mutableStateOf(MiscOptions(
        liquid = prefs.getBoolean("liquid-glass", false),
        coverBorders = prefs.getBoolean("cover-borders", false),
        // Older versions saved false on every unrelated Miscellaneous change.
        // Only a deliberate opt-out disables automatic focus going forward.
        quickKeyboard = !prefs.getBoolean("manual-search-keyboard", false),
        recent = prefs.getBoolean("remember-searches", true),
        keepTabs = prefs.getBoolean("keep-tabs", false),
        completionDates = prefs.getBoolean("completion-dates", true),
        collectionProgress = prefs.getBoolean("collection-progress", true),
        hideUnwatchedStills = prefs.getBoolean("hide-unwatched-stills", false)
    ))
        private set

    fun changeMisc(change: MiscOptions.() -> MiscOptions) {
        val next = misc.change()
        val edit = prefs.edit()
            .putBoolean("liquid-glass", next.liquid)
            .putBoolean("cover-borders", next.coverBorders)
            .putBoolean("remember-searches", next.recent)
            .putBoolean("keep-tabs", next.keepTabs)
            .putBoolean("completion-dates", next.completionDates)
            .putBoolean("collection-progress", next.collectionProgress)
            .putBoolean("hide-unwatched-stills", next.hideUnwatchedStills)
        if (next.quickKeyboard != misc.quickKeyboard) {
            edit.putBoolean("manual-search-keyboard", !next.quickKeyboard).remove("quick-keyboard")
        }
        if (!next.recent) {
            recentSearches = emptyList()
            edit.remove("recent-searches")
        }
        misc = next
        edit.apply()
    }

    fun shelfDate(title: Title): String? {
        val completion = if (misc.completionDates && title.id in watched) progress(title).date else null
        return misc.shelfLabel(title.year, completion)
    }

    var appearance by mutableStateOf(Appearance.entries.find { it.name == prefs.getString("appearance", null) } ?: Appearance.Dark)
        private set
    private fun color(key: String, default: Color) = Color(prefs.getInt(key, default.toArgb()))
    private val defaults = ColorChoices()
    var colorChoices by mutableStateOf(ColorChoices(
        dark = color("accent-dark", defaults.dark), light = color("accent-light", defaults.light),
        separate = prefs.getBoolean("split-accents", false),
        movie = color("movie-color", defaults.movie), show = color("show-color", defaults.show)
    ))
        private set
    var contentLanguage by mutableStateOf(prefs.getString("metadata-language", "en-US") ?: "en-US")
        private set

    fun chooseAppearance(value: Appearance) {
        appearance = value
        prefs.edit().putString("appearance", value.name).apply()
    }

    fun setColors(value: ColorChoices) {
        colorChoices = value
        prefs.edit().putBoolean("split-accents", value.separate)
            .putInt("accent-dark", value.dark.toArgb()).putInt("accent-light", value.light.toArgb())
            .putInt("movie-color", value.movie.toArgb()).putInt("show-color", value.show.toArgb()).apply()
    }

    fun chooseLanguage(value: String) {
        contentLanguage = value
        prefs.edit().putString("metadata-language", value).apply()
    }

    var photo by mutableStateOf(prefs.getString("profile-photo", null))
        private set

    fun choosePhoto(value: String?) {
        photo = value
        prefs.edit().putString("profile-photo", value).apply()
    }

    var spots by mutableStateOf(List(9) { prefs.getString("spot-$it", null) })
        private set

    fun place(index: Int, title: Title?) {
        if (title != null && !canFeature(title)) return
        val next = updateSpots(spots, index, title?.id)
        if (next == spots) return
        spots = next
        prefs.edit().putString("spot-$index", title?.id).apply()
    }

    private fun checkSpot(id: String) {
        val index = spots.indexOf(id)
        if (index >= 0 && find(id)?.let { canFeature(it) } != true) place(index, null)
    }

    fun actionTime(id: String, action: String) = prefs.getLong("activity-$id-$action", 0)

    private fun stamp(id: String, action: String, enabled: Boolean) {
        val edit = prefs.edit()
        val key = "activity-$id-$action"
        if (enabled) edit.putLong(key, System.currentTimeMillis()) else edit.remove(key)
        edit.apply()
        checkSpot(id)
    }

    var recentSearches by mutableStateOf(if (!misc.recent) emptyList() else runCatching {
        val entries = org.json.JSONArray(prefs.getString("recent-searches", "[]") ?: "[]")
        List(entries.length()) { entries.getString(it) }
    }.getOrDefault(emptyList()))
        private set

    fun updateSearch(text: String, remove: Boolean = false) {
        if (!misc.recent) return
        recentSearches = updatedSearches(recentSearches, text, remove)
        prefs.edit().putString("recent-searches", org.json.JSONArray(recentSearches).toString()).apply()
    }

    var liked by mutableStateOf(ids("liked"))
        private set
    var disliked by mutableStateOf(ids("disliked"))
        private set
    var ratingRevision by mutableStateOf(0)
        private set

    fun respond(title: Title, positive: Boolean) {
        rememberTitle(title)
        val id = title.id
        liked = if (positive) liked.toggle(id) else liked - id
        disliked = if (!positive) disliked.toggle(id) else disliked - id
        stamp(id, "liked", id in liked)
        prefs.edit().putStringSet("liked", liked).putStringSet("disliked", disliked).apply()
    }

    private val known = mutableStateMapOf<String, Title>().apply {
        // Restore pre-TMDB bookmarks only for titles the user actually tracked.
        val legacy = ids("saved") + ids("watched") + ids("favorites") + ids("liked")
        putAll(catalog.filter { it.id in legacy || rating(it.id) > 0 || ids("episodes-${it.id}").isNotEmpty() }
            .associateBy { it.id })
        prefs.getStringSet("remote-ids", emptySet()).orEmpty().forEach { id ->
            runCatching { restoreTitle(prefs.getString("title-$id", null).orEmpty()) }
                .getOrNull()?.let { put(id, it) }
        }
    }
    var content by mutableStateOf(ContentChoices(
        restoreOrder(prefs.getString("media-order", null), mediaTiles),
        restoreOrder(prefs.getString("discover-order", null), discoverTiles),
        Tile.entries.filter { it.name in ids("hidden-tiles") }.toSet()
    ))
        private set
    fun setContentChoices(value: ContentChoices) {
        content = value
        prefs.edit().putString("media-order", value.media.joinToString(",") { it.name })
            .putString("discover-order", value.tiles.joinToString(",") { it.name })
            .putStringSet("hidden-tiles", value.hidden.map { it.name }.toSet()).apply()
        if (homeShows !in value.kinds) value.kinds.firstOrNull()?.let(::chooseHomeShows)
    }

    val titles: List<Title> get() = known.values.filter { it.series in content.kinds }
    fun find(id: String?): Title? = id?.let { known[it] }
    fun rememberTitle(title: Title) {
        if (!needsSnapshot(title)) return
        val recent = ids("remote-ids").toMutableSet()
        val edit = prefs.edit()
        saveSnapshot(title, recent, edit)
        edit.putStringSet("remote-ids", recent).apply()
    }

    private fun needsSnapshot(title: Title): Boolean {
        if (title.tmdbId == null) return false
        val previous = known[title.id]
        return previous != title && !(previous?.metadata?.imdb != null && title.facts.imdb == null)
    }

    private fun saveSnapshot(title: Title, recent: MutableSet<String>, edit: SharedPreferences.Editor) {
        known[title.id] = title
        if (recent.size >= 80 && title.id !in recent) {
            val expired = recent.firstOrNull { it !in saved && it !in favorites && it !in watched && it !in liked && it !in disliked &&
                !prefs.contains("offline-title-$it") && !continuing.active(it) && rating(it) == 0 && ids("episodes-$it").isEmpty() }
            if (expired != null) {
                recent.remove(expired)
                castUpdates.remove(expired)
                edit.remove("title-$expired").remove("cast-index-$expired")
            }
        }
        recent.add(title.id)
        edit.putString("title-${title.id}", title.snapshot())
    }

    var guideMonday by mutableStateOf(prefs.getBoolean("guide-monday", false))
        private set

    fun chooseGuideMonday(monday: Boolean) {
        guideMonday = monday
        prefs.edit().putBoolean("guide-monday", monday).apply()
    }

    var releaseOverride by mutableStateOf(prefs.getString("release-region", null))
        private set
    var digitalFallback by mutableStateOf(prefs.getString("digital-region", null))
        private set
    val releaseRegion get() = releaseOverride ?: deviceCountry()
    val releasePolicy get() = ReleasePolicy(releaseRegion, digitalFallback)

    fun chooseReleaseRegion(code: String?, digital: Boolean) {
        if (digital) digitalFallback = code else releaseOverride = code
        prefs.edit().putString(if (digital) "digital-region" else "release-region", code).apply()
    }

    private val legacyMarket = prefs.getString("market", null)?.takeIf { it in countries }
    var favoriteCountries by mutableStateOf(
        prefs.getString("watch-countries", null)?.split(",")?.filter { it in countries }?.distinct()
            ?: listOfNotNull(legacyMarket))
        private set
    val watchMarkets get() = favoriteCountries.ifEmpty { listOf(deviceCountry()) }
    var market by mutableStateOf(prefs.getString("active-market", null)?.takeIf { it in watchMarkets } ?: watchMarkets.first())
        private set
    var homeShows by mutableStateOf(prefs.getBoolean("homeShows", false))
        private set
    private val serviceChoices = mutableStateMapOf<Pair<String,Boolean>,List<Int>>()
    init {
        val old = ids("curated-services")
        if (!prefs.contains("country-services-v2") && old.isNotEmpty()) {
            prefs.edit().putBoolean("country-services-v2", true)
                .putStringSet("services-${legacyMarket ?: "IN"}-$homeShows", old).apply()
        }
    }
    fun servicesFor(code: String, shows: Boolean): List<Int> =
        serviceChoices[code to shows] ?: ids("services-$code-$shows").mapNotNull { it.toIntOrNull() }
    val guideProviders get() = servicesFor(market, true)

    fun selectMarket(code: String) {
        if (code !in watchMarkets) return
        market = code
        prefs.edit().putString("active-market", code).apply()
    }

    fun toggleCountry(code: String) {
        if (code !in countries) return
        favoriteCountries = if (code in favoriteCountries) favoriteCountries - code else favoriteCountries + code
        prefs.edit().putString("watch-countries", favoriteCountries.joinToString(",")).apply()
        if (market !in watchMarkets) selectMarket(watchMarkets.first())
    }

    fun chooseHomeShows(shows: Boolean) {
        homeShows = shows
        prefs.edit().putBoolean("homeShows", shows).apply()
    }

    fun chooseServices(chosen: List<Int>, region: String = market, shows: Boolean = homeShows) {
        val result = chosen.distinct()
        serviceChoices[region to shows] = result
        prefs.edit().putStringSet("services-$region-$shows", result.map { it.toString() }.toSet()).apply()
    }

    var posterSize by mutableStateOf(PosterSize.fromCode(prefs.getInt("posterColumns", 2)))
        private set
    var posterRadius by mutableStateOf(prefs.getInt("posterRadius", 19))
        private set
    var posterSpacing by mutableStateOf(prefs.getInt("posterGap", 14))
        private set
    val posterShape get() = RoundedCornerShape(posterRadius.dp)
    val posterGap get() = posterSpacing.dp
    val posterWidth: androidx.compose.ui.unit.Dp
        @Composable get() = posterSize.widthDp(LocalConfiguration.current.screenWidthDp, posterSpacing).dp

    fun setPosters(size: PosterSize, radius: Int, spacing: Int) {
        posterSize = size
        posterRadius = radius
        posterSpacing = spacing
        prefs.edit().putInt("posterColumns", size.code).putInt("posterRadius", radius)
            .putInt("posterGap", spacing).apply()
    }

    var autoTrailers by mutableStateOf(prefs.getBoolean("autoTrailers", true))
        private set
    fun toggleTrailers() {
        autoTrailers = !autoTrailers
        prefs.edit().putBoolean("autoTrailers",autoTrailers).apply()
    }

    var displayName by mutableStateOf(prefs.getString("displayName", null) ?: "Cinephile")
        private set
    var showScores by mutableStateOf(prefs.getBoolean("scores", true))
        private set
    var hideWatched by mutableStateOf(prefs.getBoolean("hideWatched", false))
        private set
    var reduceMotion by mutableStateOf(prefs.getBoolean("reduceMotion", false))
        private set

    var handle by mutableStateOf(prefs.getString("handle", "").orEmpty())
        private set

    fun rename(name: String, username: String = handle) {
        handle = username.trim()
        displayName = name.trim()
        prefs.edit().putString("displayName", displayName).putString("handle", handle).apply()
    }

    fun toggleScores() {
        showScores = !showScores
        prefs.edit().putBoolean("scores", showScores).apply()
    }

    fun toggleHideWatched() {
        hideWatched = !hideWatched
        prefs.edit().putBoolean("hideWatched", hideWatched).apply()
    }

    fun toggleMotion() {
        reduceMotion = !reduceMotion
        prefs.edit().putBoolean("reduceMotion", reduceMotion).apply()
    }

    private val progressUpdates = mutableStateMapOf<String, Progress>()
    private fun ids(key: String) = prefs.getStringSet(key, null).orEmpty().toSet()
    var likedProfiles by mutableStateOf(ids("liked-profiles"))
        private set

    fun toggleProfile(id: String) {
        likedProfiles = likedProfiles.toggle(id)
        prefs.edit().putStringSet("liked-profiles", likedProfiles).apply()
    }

    fun lastViewed(id: String) = prefs.getLong("viewed-$id", 0L)

    var saved by mutableStateOf(ids("saved"))
        private set
    private val shelves = mutableStateMapOf<String, LibraryShelf>().apply {
        for (id in saved) {
            LibraryShelf.entries.firstOrNull { it.name == prefs.getString("shelf-$id", null) }?.let { put(id, it) }
        }
    }

    private val manualWatches = mutableStateMapOf<String, Set<String>>().apply {
        val completed = ids("watched")
        val migration = prefs.edit()
        for (id in known.keys) {
            val key = "manual-watch-$id"
            val marks = if (prefs.contains(key)) ids(key) else {
                val episodes = ids("episodes-$id")
                if (id !in completed && episodes.isEmpty()) continue
                legacyWatchKeys(id in completed, episodes) { prefs.contains("duration-$id:$it") }
                    .also { migration.putStringSet(key, it) }
            }
            if (marks.isNotEmpty()) put(id, marks)
        }
        migration.apply()
    }

    fun isInLibrary(id: String) = id in saved || id in liked || id in favorites || id in manualWatches

    fun removeFromLibrary(title: Title) {
        val id = title.id
        saved = saved - id
        liked = liked - id
        favorites = favorites - id
        shelves.remove(id)
        manualWatches.remove(id)
        // An empty set prevents legacy history from restoring the title on restart.
        prefs.edit().putStringSet("saved", saved).putStringSet("liked", liked)
            .putStringSet("favorites", favorites).putStringSet("manual-watch-$id", emptySet())
            .remove("shelf-$id").remove("shelf-time-$id")
            .remove("activity-$id-saved").remove("activity-$id-liked").remove("activity-$id-favorite")
            .apply()
        checkSpot(id)
        continuing.refresh()
    }

    fun shelf(title: Title): LibraryShelf? {
        val id = title.id
        val choice = shelves[id]
        val activeChoice = choice?.takeIf {
            prefs.getLong("shelf-time-$id", 0L) >= prefs.getLong("cw-time-$id", 0L)
        }
        val history = progress(title)
        return libraryShelf(activeChoice, history.watched, history.episodes.isNotEmpty() ||
            continuing.hasPosition(id), member = isInLibrary(id))
    }

    fun moveToShelf(title: Title, shelf: LibraryShelf) {
        val id = title.id
        if (shelf == LibraryShelf.All) return
        if (shelf == LibraryShelf.Watched) {
            rememberTitle(title)
            record(id, progress(title).markAll(title.facts, true, today()))
            return
        }
        if (id !in saved) toggleBookmark(title)
        shelves[id] = shelf
        prefs.edit().putString("shelf-$id", shelf.name)
            .putLong("shelf-time-$id", System.currentTimeMillis()).apply()
        continuing.refresh()
    }

    private fun clearShelf(id: String) {
        if (shelves.remove(id) != null) prefs.edit().remove("shelf-$id").remove("shelf-time-$id").apply()
    }

    private val castUpdates = mutableStateMapOf<String, Set<String>>()

    fun rememberCast(id: String, cast: List<Actor>) {
        if (cast.isEmpty()) return
        val names = cast.map { it.name }.toSet()
        if (names == castNames(id)) return
        castUpdates[id] = names
        prefs.edit().putStringSet("cast-index-$id", names).apply()
    }

    fun castNames(id: String) = castUpdates[id] ?: ids("cast-index-$id")

    var pinnedBrands by mutableStateOf(ids("pinned-brands"))
        private set

    fun networkLabel(id: Int) = prefs.getString("brand-Network/$id", null)

    fun clearNetworkPins() {
        val edit = prefs.edit()
        val keep = withoutNetworks(pinnedBrands)
        (pinnedBrands - keep).forEach { edit.remove("brand-$it") }
        pinnedBrands = keep
        edit.putStringSet("pinned-brands", keep).apply()
    }

    fun pinBrand(key: String, label: String) {
        pinnedBrands = pinnedBrands.toggle(key)
        val edit = prefs.edit().putStringSet("pinned-brands", pinnedBrands)
        if (key.startsWith("Network/")) {
            if (key in pinnedBrands) edit.putString("brand-$key", label) else edit.remove("brand-$key")
        }
        edit.apply()
    }

    var watched by mutableStateOf(ids("watched"))
        private set
    var favorites by mutableStateOf(ids("favorites"))
        private set

    fun addCollection(titles: List<Title>) {
        val missing = titles.filter { it.id !in saved }.distinctBy { it.id }
        if (missing.isEmpty()) return
        saved = saved + missing.map { it.id }
        val stamp = System.currentTimeMillis()
        val edit = prefs.edit().putStringSet("saved", saved)
        val recent = ids("remote-ids").toMutableSet()
        for (title in missing) {
            if (needsSnapshot(title)) saveSnapshot(title, recent, edit)
            edit.putLong("activity-${title.id}-saved", stamp)
        }
        edit.putStringSet("remote-ids", recent).apply()
    }

    fun toggleBookmark(title: Title) {
        val id = title.id
        if (id !in saved) rememberTitle(title)
        saved = saved.toggle(id)
        if (id !in saved) clearShelf(id)
        stamp(id, "saved", id in saved)
        prefs.edit().putStringSet("saved", saved).apply()
    }

    fun favorite(id: String) {
        favorites = favorites.toggle(id)
        stamp(id, "favorite", id in favorites)
        prefs.edit().putStringSet("favorites", favorites).apply()
    }

    fun rating(id: String) = prefs.getInt("stars-$id", 0)

    fun rate(id: String, stars: Int) {
        prefs.edit().putInt("stars-$id", stars).apply()
        stamp(id, "rated", stars > 0)
        ratingRevision++
    }

    // Older whole-show flags expand to today's episode list in progress(). Only count saved episodes in statistics.
    fun recordedEpisodes(id: String) = ids("episodes-$id")

    fun progress(title: Title): Progress {
        progressUpdates[title.id]?.let { return it }
        val complete = title.id in watched
        // Older app versions only stored a whole-show watched flag.
        val stored = ids("episodes-${title.id}")
        val episodes = if (complete) title.facts.episodes + stored.filter { it.startsWith("S0E") } else stored
        return Progress(complete, prefs.getString("date-${title.id}", null), episodes)
    }

    fun record(id: String, value: Progress) = updateProgress(id, value, manual = true)
    fun recordPlayback(id: String, value: Progress) = updateProgress(id, value, manual = false)

    private fun updateProgress(id: String, value: Progress, manual: Boolean) {
        val previous = progressUpdates[id]?.episodes ?: ids("episodes-$id")
        val timestamp = when {
            value.watched || (value.episodes - previous).isNotEmpty() -> System.currentTimeMillis()
            value.episodes.isEmpty() -> 0L
            else -> lastViewed(id)
        }
        val marks = manualWatchKeys(manualWatches[id].orEmpty(), previous, value, manual)
        if (marks.isEmpty()) manualWatches.remove(id) else manualWatches[id] = marks
        clearShelf(id)
        progressUpdates[id] = value
        watched = if (value.watched) watched + id else watched - id
        checkSpot(id)
        val edit = prefs.edit()
        edit.putStringSet("manual-watch-$id", marks)
        continuing.recorded(id, value, previous, edit)
        (value.episodes - previous).forEach { edit.putLong("activity-$id-$it", timestamp) }
        (previous - value.episodes).forEach { edit.remove("activity-$id-$it") }
        edit.putLong("viewed-$id", timestamp).putStringSet("watched", watched)
            .putStringSet("episodes-$id", value.episodes)
            .putString("date-$id", value.date).apply()
    }
}

internal fun today() = LocalDate.now().format(DateTimeFormatter.ofPattern("MMM d, uuuu", Locale.ENGLISH))
