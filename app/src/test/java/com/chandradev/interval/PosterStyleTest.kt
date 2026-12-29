package com.chandradev.interval

import org.junit.Assert.*
import org.junit.Test

class PosterStyleTest {
    private val movie = Title("movie-42", "Test", 2026, false, "", "https://example.org/poster", "",
        metadata = TitleFacts("tt1234567", "", null, null, "", backdropOverride = "https://example.org/wide"))
    private val template = "https://example.org/{type}/{id}.jpg"

    @Test fun legacyValuesAndSixDistinctSizes() {
        assertEquals(PosterSize.Small, PosterSize.fromCode(3))
        assertEquals(PosterSize.Medium, PosterSize.fromCode(2))
        assertEquals(PosterSize.Large, PosterSize.fromCode(1))
        assertEquals(PosterStyle().size, PosterSize.fromCode(-1))
        assertEquals(6, PosterSize.entries.map { it.width }.distinct().size)
        for (size in PosterSize.entries) assertEquals(size, PosterSize.fromCode(size.code))
        val large = PosterStyle(size = PosterSize.Large)
        assertEquals(140, large.width)
        assertEquals(210f, large.width / large.ratio, .01f)
        assertEquals(16f / 9f, large.copy(landscape = true).ratio, .001f)
    }

    @Test fun gridsAdaptToWidthSpacingAndOrientation() {
        for (width in listOf(0, 200, 288, 328, 380, 808)) for (gap in listOf(6, 14, 22)) {
            val styles = PosterSize.entries.map { PosterStyle(size = it, gap = gap) }
            val counts = styles.map { it.gridColumns(width) }
            assertTrue(counts.all { it > 0 })
            assertEquals(counts.sortedDescending(), counts)
            for (style in styles) {
                assertTrue(style.copy(landscape = true).gridColumns(width) <= style.gridColumns(width))
            }
        }
    }

    @Test fun templatesUseOnlyAvailableIdsAndNeverGuessLocalCatalogIds() {
        assertEquals("https://example.org/movie/42.jpg", movie.customPoster(template))
        val series = movie.copy(series = true, id = "tv-88", tmdbId = 98, metadata = movie.facts.copy(tvdbId = 7))
        assertEquals("https://example.org/tv/98.jpg", series.customPoster(template))
        assertEquals("https://example.org/tt1234567?tvdb=7&tmdb=98",
            series.customPoster("https://example.org/{imdbId}?tvdb={tvdb}&tmdb={tmdb}"))
        val local = movie.copy(id = "mv-123")
        assertEquals("https://example.org/movie/tt1234567.jpg", local.customPoster(template))
        assertNull(local.customPoster("https://example.org/{tmdb}"))
        assertNull(movie.customPoster("https://example.org/{tvdbId}"))
        assertNull(local.copy(metadata = movie.facts.copy(imdb = null)).customPoster(template))
    }

    @Test fun invalidSourcesAndMissingImagesFallBack() {
        assertTrue(validPosterSource(""))
        for (bad in listOf("http://example.org/{id}", "https://{id}.org/a", "file:///{id}",
            "https://example.org/{type}", "https://example.org/{id}/{unknown}", "https://a:b@example.org/{id}")) {
            assertFalse(bad, validPosterSource(bad))
            assertEquals(movie.posterUrl, PosterStyle(source = bad).images(movie).first())
        }
        val style = PosterStyle(source = template)
        val result = style.images(movie)
        assertEquals(listOf(movie.customPoster(template), movie.posterUrl, movie.facts.backdrop), result)
        assertEquals(result, style.images(movie, movie.posterUrl))
        val branded = style.copy(landscape = true, logo = true)
        assertEquals(listOf(movie.facts.backdrop, movie.customPoster(template), movie.posterUrl), branded.images(movie))
        assertEquals(movie.facts.backdrop, PosterStyle(landscape = true).images(movie).first())
        val missing = movie.copy(poster = "", metadata = movie.facts.copy(imdb = null, backdropOverride = null))
        assertTrue(PosterStyle().images(missing).isEmpty())
    }

    @Test fun depthSwitchRespectsEachTargetIndependently() {
        for (kind in CardKind.entries) {
            val depth = CardDepth(targets = setOf(kind))
            assertEquals(listOf(kind), CardKind.entries.filter(depth::applies))
            assertFalse(depth.copy(enabled = false).applies(kind))
            assertFalse(depth.copy(targets = emptySet()).applies(kind))
        }
    }
}
