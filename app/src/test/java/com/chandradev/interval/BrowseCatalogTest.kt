package com.chandradev.interval

import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class BrowseCatalogTest {
    @Test fun dateSortUsesTheMatchingMediaField() {
        val year = BrowseQuery(Directory.Year, 2023, sort = BrowseSort.Release, ascending = true)
        val movie = year.path(false, 2)
        val tv = year.path(true, 1)
        assertTrue(movie.contains("sort_by=primary_release_date.asc"))
        assertTrue(movie.contains("primary_release_year=2023"))
        assertTrue(movie.endsWith("&page=2"))
        assertTrue(tv.contains("sort_by=first_air_date.asc"))
        assertTrue(tv.contains("first_air_date_year=2023"))
    }

    @Test fun directoryFiltersKeepTheChosenScope() {
        val network = BrowseQuery(Directory.Network, 49)
        assertEquals(listOf(BrowseType.Shows), network.types)
        assertTrue(network.path(true, 1).contains("with_networks=49"))
        val studio = BrowseQuery(Directory.Studio, 5, rating = 8)
        for (tv in listOf(false, true)) {
            val path = studio.path(tv, 1)
            assertTrue(path.contains("with_companies=5"))
            assertTrue(path.contains("vote_average.gte=8"))
            assertTrue(path.contains("include_adult=false"))
            val anime = BrowseQuery(Directory.Genre, AnimeGenre).path(tv, 1)
            assertTrue(anime.contains("with_original_language=ja"))
            assertTrue(anime.contains("with_genres=16"))
        }
        assertTrue(BrowseQuery(Directory.Genre, 28).path(true, 1).contains("with_genres=10759"))
        val horror = BrowseQuery(Directory.Genre, 27).path(true, 1, keyword = 123)
        assertTrue(horror.contains("with_keywords=123"))
        assertFalse(horror.contains("with_genres="))
    }

    @Test fun allKeepsUnconsumedShowsAndDeduplicatesAcrossMoviePages() = runBlocking {
        val pager = BrowsePager(BrowseQuery(Directory.Year, 2023))
        suspend fun fetch(path: String): JSONObject = when {
            path.startsWith("discover/tv?") -> JSONObject("""{"total_pages":1,"results":[
                {"id":15,"name":"First","popularity":95,"poster_path":"/1"},
                {"id":16,"name":"Fourth","popularity":30,"poster_path":"/4"}]}""")
            path.endsWith("page=1") -> JSONObject("""{"total_pages":2,"results":[
                {"id":15,"title":"Second","popularity":80,"poster_path":"/2"}]}""")
            else -> JSONObject("""{"total_pages":2,"results":[
                {"id":15,"title":"Second","popularity":80,"poster_path":"/2"},
                {"id":18,"title":"Third","popularity":60,"poster_path":"/3"}]}""")
        }
        assertEquals(listOf("First", "Second"), pager.next(::fetch).map { it.name })
        assertTrue(pager.more)
        assertEquals(listOf("Third", "Fourth"), pager.next(::fetch).map { it.name })
        assertFalse(pager.more)
    }
}
