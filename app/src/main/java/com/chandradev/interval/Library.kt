package com.chandradev.interval

import android.content.SharedPreferences
import androidx.compose.runtime.getValue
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

    private val progressUpdates = androidx.compose.runtime.mutableStateMapOf<String, Progress>()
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
