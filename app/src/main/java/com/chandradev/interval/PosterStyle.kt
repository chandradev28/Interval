package com.chandradev.interval

import android.content.SharedPreferences
import java.net.URI
import kotlin.math.roundToInt

// Retain the three original preference codes across upgrades.
internal enum class PosterSize(val code: Int, val label: String, val width: Int, val columns: Int) {
    Compact(4, "Compact", 80, 4), Dense(5, "Dense", 92, 3), Small(3, "Standard", 104, 3),
    Balanced(6, "Balanced", 116, 2), Medium(2, "Comfort", 129, 2), Large(1, "Large", 140, 2);

    fun widthDp(screenWidth: Int, gap: Int): Float {
        val slot = (screenWidth - 32 - gap * (columns - 1)).coerceAtLeast(columns).toFloat() / columns
        return minOf(width.toFloat(), if (this == Medium) slot * .92f else slot)
    }

    companion object {
        fun fromCode(code: Int) = entries.firstOrNull { it.code == code } ?: Medium
    }
}

internal enum class CardKind(val label: String) {
    Posters("Posters"), Continue("Continue Watching"), Episodes("Episode cards"), Cast("Cast"), Trailers("Trailers")
}

internal data class CardDepth(
    val enabled: Boolean = true,
    val edge: Int = 30,
    val sheen: Int = 10,
    val coverage: Int = 100,
    val thickness: Int = 10, // tenths of a dp
    val targets: Set<CardKind> = CardKind.entries.toSet()
) {
    fun applies(kind: CardKind) = enabled && kind in targets
}

internal data class PosterStyle(
    val size: PosterSize = PosterSize.Medium,
    val radius: Int = 19,
    val gap: Int = 14,
    val landscape: Boolean = false,
    val hideLabels: Boolean = false,
    val logo: Boolean = false,
    val source: String = "",
    val depth: CardDepth = CardDepth()
) {
    fun images(title: Title, fallback: String? = null): List<String> {
        val backdrop = title.facts.backdrop
        return listOfNotNull(
            backdrop.takeIf { landscape && logo }, title.customPoster(source),
            backdrop.takeIf { landscape }, title.posterUrl, fallback, backdrop
        ).filter { it.isNotBlank() }.distinct()
    }

    val ratio get() = if (landscape) 16f / 9f else 2f / 3f
    val width get() = if (landscape) (size.width * 1.6f).roundToInt() else size.width

    fun gridColumns(available: Int): Int =
        ((available.coerceAtLeast(1) + gap).toFloat() / (width + gap)).roundToInt().coerceAtLeast(1)

    fun save(prefs: SharedPreferences) {
        prefs.edit().putInt("posterColumns", size.code).putInt("posterRadius", radius)
            .putInt("posterGap", gap).putBoolean("posterLandscape", landscape)
            .putBoolean("posterHideLabels", hideLabels).putBoolean("posterLogo", logo)
            .putString("posterSource", source).putBoolean("depthEnabled", depth.enabled)
            .putInt("depthEdge", depth.edge).putInt("depthSheen", depth.sheen)
            .putInt("depthCoverage", depth.coverage).putInt("depthThickness", depth.thickness)
            .putStringSet("depthTargets", depth.targets.map { it.name }.toSet()).apply()
    }

    companion object {
        fun read(prefs: SharedPreferences): PosterStyle {
            val targets = prefs.getStringSet("depthTargets", null)
            return PosterStyle(
                PosterSize.fromCode(prefs.getInt("posterColumns", 2)),
                prefs.getInt("posterRadius", 19).coerceIn(0, 100),
                prefs.getInt("posterGap", 14).coerceIn(6, 22),
                prefs.getBoolean("posterLandscape", false),
                prefs.getBoolean("posterHideLabels", false),
                prefs.getBoolean("posterLogo", false),
                prefs.getString("posterSource", "").orEmpty(),
                CardDepth(
                    prefs.getBoolean("depthEnabled", true),
                    prefs.getInt("depthEdge", 30).coerceIn(0, 100),
                    prefs.getInt("depthSheen", 10).coerceIn(0, 100),
                    prefs.getInt("depthCoverage", 100).coerceIn(1, 100),
                    prefs.getInt("depthThickness", 10).coerceIn(5, 30),
                    CardKind.entries.filter { targets == null || it.name in targets }.toSet()
                )
            )
        }
    }
}

// Only substitute identifiers in the path or query, never the destination host.
private val posterToken = Regex("""\{(id|type|tmdb|tmdbId|imdb|imdbId|tvdb|tvdbId)\}""")
internal fun validPosterSource(pattern: String): Boolean {
    if (pattern.isEmpty()) return true
    if (!pattern.startsWith("https://") || pattern.length > 2048 ||
        posterToken.findAll(pattern).none { it.value != "{type}" }) return false
    val authority = pattern.substringAfter("://").substringBefore('/').substringBefore('?')
    if ('{' in authority) return false
    val uri = runCatching { URI(posterToken.replace(pattern, "1")) }.getOrNull() ?: return false
    return !uri.host.isNullOrBlank() && uri.userInfo == null && uri.fragment == null
}

internal fun Title.customPoster(pattern: String): String? {
    if (pattern.isBlank() || !validPosterSource(pattern)) return null
    val tmdb = (tmdbId ?: id.takeIf { it.startsWith("movie-") || it.startsWith("tv-") }
        ?.substringAfter('-')?.toIntOrNull())?.takeIf { it > 0 }?.toString()
    val imdb = facts.imdb?.takeIf { it.matches(Regex("tt[0-9]+")) }
    var missing = false
    val resolved = posterToken.replace(pattern) { token ->
        val value = when (token.groupValues[1]) {
            "type" -> if (series) "tv" else "movie"
            "tmdb", "tmdbId" -> tmdb
            "imdb", "imdbId" -> imdb
            "tvdb", "tvdbId" -> facts.tvdbId?.takeIf { it > 0 }?.toString()
            else -> tmdb ?: imdb
        }
        if (value == null) missing = true
        value.orEmpty()
    }
    return resolved.takeUnless { missing }
}
