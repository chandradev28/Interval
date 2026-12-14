package com.chandradev.interval

import android.content.SharedPreferences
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
    fun markAll(facts: TitleFacts, complete: Boolean, today: String) =
        if (complete) Progress(true, today, facts.episodes) else Progress(false, null, emptySet())

    fun toggleEpisode(facts: TitleFacts, key: String, today: String): Progress {
        require(key in facts.episodes)
        val next = episodes.toggle(key)
        val complete = next == facts.episodes
        return Progress(complete, if (complete) today else null, next)
    }
}

internal class Library(private val prefs: SharedPreferences) {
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
            val expired = recent.firstOrNull { it !in saved && it !in favorites && it !in watched &&
                rating(it) == 0 && ids("episodes-$it").isEmpty() }
            if (expired != null) {
                recent.remove(expired)
                edit.remove("title-$expired")
            }
        }
        recent.add(title.id)
        edit.putStringSet("remote-ids",recent).putString("title-${title.id}",title.snapshot()).apply()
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
    var saved by mutableStateOf(ids("saved"))
        private set
    var watched by mutableStateOf(ids("watched"))
        private set
    var favorites by mutableStateOf(ids("favorites"))
        private set

    fun save(id: String) {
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
    }

    fun progress(title: Title): Progress {
        progressUpdates[title.id]?.let { return it }
        val complete = title.id in watched
        // Older app versions only stored a whole-show watched flag.
        val episodes = if (complete) title.facts.episodes else ids("episodes-${title.id}")
        return Progress(complete, prefs.getString("date-${title.id}", null), episodes)
    }

    fun record(id: String, value: Progress) {
        progressUpdates[id] = value
        watched = if (value.watched) watched + id else watched - id
        prefs.edit().putStringSet("watched", watched)
            .putStringSet("episodes-$id", value.episodes)
            .putString("date-$id", value.date).apply()
    }
}

internal fun today() = LocalDate.now().format(DateTimeFormatter.ofPattern("MMM d, uuuu", Locale.ENGLISH))
