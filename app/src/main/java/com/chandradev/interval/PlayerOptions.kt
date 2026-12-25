package com.chandradev.interval

import android.content.SharedPreferences
import org.json.JSONObject

internal enum class Engine(val label: String, val description: String) {
    MEDIA3("ExoPlayer", "Use ExoPlayer and Android Media3 decoders."),
    MPV("libmpv", "Use libmpv for Android playback."),
    AUTO("Auto", "ExoPlayer for movies, TV shows and HDR • MPV for anime")
}

internal data class PlayerOptions(
    val external: Boolean = false, val engine: Engine = Engine.MEDIA3, val autoSwitch: Boolean = true
) {
    fun save(prefs: SharedPreferences) {
        prefs.edit().putBoolean("external-player", external).putString("engine", engine.name)
            .putBoolean("switch-engine-on-error", autoSwitch).apply()
    }

    fun initialEngine(anime: Boolean, description: String, requiresMedia3: Boolean): Engine = when {
        requiresMedia3 -> Engine.MEDIA3
        engine != Engine.AUTO -> engine
        anime && !hdr.containsMatchIn(description) -> Engine.MPV
        else -> Engine.MEDIA3
    }

    fun fallback(current: Engine, triedOther: Boolean, requiresMedia3: Boolean): Engine? = when {
        !autoSwitch || triedOther || requiresMedia3 -> null
        current == Engine.MPV -> Engine.MEDIA3
        else -> Engine.MPV
    }
}

internal fun playerOptions(prefs: SharedPreferences): PlayerOptions {
    val stored = prefs.getString("engine", null)
    return PlayerOptions(prefs.getBoolean("external-player", false),
        Engine.entries.firstOrNull { it.name == stored } ?: Engine.MEDIA3,
        prefs.getBoolean("switch-engine-on-error", true))
}

// Use the same HDR precedence as NuvioMobile's AutoPlaybackEngineResolver.
private val hdr = Regex("""(?i)(?:^|[^a-z0-9])(?:hdr(?:10\+?)?|dv|dovi|dolby[ ._-]*vision)(?![a-z0-9])""")

internal fun JSONObject.isAnimeMetadata(): Boolean {
    val genres = rows("genres")
    if (genres.any { it.text("name").equals("Anime", true) }) return true
    val ids = optJSONArray("genre_ids")
    val animation = genres.any { it.optInt("id") == 16 || it.text("name").equals("Animation", true) } ||
        (0 until (ids?.length() ?: 0)).any { ids?.optInt(it) == 16 }
    if (!animation) return false
    val countries = optJSONArray("origin_country")
    return text("original_language") == "ja" ||
        (0 until (countries?.length() ?: 0)).any { countries?.optString(it) == "JP" } ||
        rows("production_countries").any { it.text("iso_3166_1") == "JP" }
}
