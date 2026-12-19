package com.chandradev.interval

import android.content.SharedPreferences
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

internal class Library(private val prefs: SharedPreferences) {
    var recentSearches by mutableStateOf(runCatching {
        val entries = org.json.JSONArray(prefs.getString("recent-searches", "[]") ?: "[]")
        List(entries.length()) { entries.getString(it) }
    }.getOrDefault(emptyList()))
        private set

    fun updateSearch(text: String, remove: Boolean = false) {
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
        prefs.edit().putStringSet("liked", liked).putStringSet("disliked", disliked).apply()
    }

    private val known = mutableStateMapOf<String, Title>().apply {
        // Restore pre-TMDB bookmarks only for titles the user actually tracked.
        val legacy = ids("saved") + ids("watched") + ids("favorites")
        putAll(catalog.filter { it.id in legacy || rating(it.id) > 0 || ids("episodes-${it.id}").isNotEmpty() }
            .associateBy { it.id })
        prefs.getStringSet("remote-ids", emptySet()).orEmpty().forEach { id ->
            runCatching { restoreTitle(prefs.getString("title-$id", null).orEmpty()) }
                .getOrNull()?.let { put(id, it) }
        }
    }
    val titles: List<Title> get() = known.values.toList()
    fun find(id: String?): Title? = id?.let { known[it] }
    fun rememberTitle(title: Title) {
        if (title.tmdbId == null) return
        val previous = known[title.id]
        if (previous == title || (previous?.metadata?.imdb != null &&
                title.facts.imdb == null)) return
        known[title.id] = title
        val recent = prefs.getStringSet("remote-ids", emptySet()).orEmpty().toMutableSet()
        val edit = prefs.edit()
        if (recent.size >= 80 && title.id !in recent) {
            val expired = recent.firstOrNull { it !in saved && it !in favorites && it !in watched && it !in liked && it !in disliked &&
                rating(it) == 0 && ids("episodes-$it").isEmpty() }
            if (expired != null) {
                recent.remove(expired)
                edit.remove("title-$expired")
            }
        }
        recent.add(title.id)
        edit.putStringSet("remote-ids",recent).putString("title-${title.id}",title.snapshot()).apply()
    }

    var homeShows by mutableStateOf(prefs.getBoolean("homeShows", false))
        private set

    fun chooseHomeShows(shows: Boolean) {
        homeShows = shows
        prefs.edit().putBoolean("homeShows", shows).apply()
    }

    var providers by mutableStateOf(ids("curated-services").mapNotNull { it.toIntOrNull() })
        private set
    var market by mutableStateOf(if (providers.isNotEmpty() && prefs.getString("market", null) == "US") "US" else "IN")
        private set
    fun chooseServices(chosen: List<Int>, region: String = "IN") {
        market = if (chosen.isEmpty()) "IN" else region
        providers = chosen.distinct()
        prefs.edit().putString("market", market).putStringSet("curated-services", providers.map { it.toString() }.toSet()).apply()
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

    fun rename(name: String) {
        displayName = name.trim()
        prefs.edit().putString("displayName", displayName).apply()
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
    var watched by mutableStateOf(ids("watched"))
        private set
    var favorites by mutableStateOf(ids("favorites"))
        private set

    fun toggleBookmark(title: Title) {
        val id = title.id
        if (id !in saved) rememberTitle(title)
        saved = saved.toggle(id)
        prefs.edit().putStringSet("saved", saved).apply()
    }

    fun favorite(id: String) {
        favorites = favorites.toggle(id)
        prefs.edit().putStringSet("favorites", favorites).apply()
    }

    fun rating(id: String) = prefs.getInt("stars-$id", 0)

    fun rate(id: String, stars: Int) {
        prefs.edit().putInt("stars-$id", stars).apply()
        ratingRevision++
    }

    fun progress(title: Title): Progress {
        progressUpdates[title.id]?.let { return it }
        val complete = title.id in watched
        // Older app versions only stored a whole-show watched flag.
        val stored = ids("episodes-${title.id}")
        val episodes = if (complete) title.facts.episodes + stored.filter { it.startsWith("S0E") } else stored
        return Progress(complete, prefs.getString("date-${title.id}", null), episodes)
    }

    fun record(id: String, value: Progress) {
        val previous = progressUpdates[id]?.episodes ?: ids("episodes-$id")
        val timestamp = when {
            value.watched || (value.episodes - previous).isNotEmpty() -> System.currentTimeMillis()
            value.episodes.isEmpty() -> 0L
            else -> lastViewed(id)
        }
        progressUpdates[id] = value
        watched = if (value.watched) watched + id else watched - id
        prefs.edit().putLong("viewed-$id", timestamp).putStringSet("watched", watched)
            .putStringSet("episodes-$id", value.episodes)
            .putString("date-$id", value.date).apply()
    }
}

internal fun today() = LocalDate.now().format(DateTimeFormatter.ofPattern("MMM d, uuuu", Locale.ENGLISH))
