package com.chandradev.interval

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class CollectionDataTest {
    @Test fun franchiseUsesChronologicalDistinctFilmsAndThreeCovers() {
        val data = JSONObject("""{
            "name":"Example Collection", "overview":"Three stories.", "backdrop_path":"/sky.jpg",
            "parts":[
                {"id":3,"title":"Third","poster_path":"/c.jpg"},
                {"id":1,"title":"First","release_date":"2000-04-01","poster_path":"/a.jpg"},
                {"id":1,"title":"First","release_date":"2000-04-01","poster_path":"/a.jpg"},
                {"id":2,"title":"Second","release_date":"2000-05-01","poster_path":"/b.jpg"},
                {"id":4,"title":"Fourth","poster_path":"/d.jpg"}
            ]
        }""")
        val group = parseCollection(data, CollectionSource(movieId = 37))
        assertEquals("Three stories.", group.summary)
        assertEquals(listOf("First", "Second", "Third", "Fourth"), group.titles.map { it.name })
        assertEquals(listOf("a.jpg", "b.jpg", "c.jpg"), group.covers.map { it.substringAfterLast('/') })
        assertTrue(group.artwork.first().endsWith("/sky.jpg"))
        assertFalse(group.titles.any { it.series })
    }

    @Test fun tvFamilyFiltersUnrelatedAndDuplicateHitsAndFallsBackToSeriesArt() {
        val data = JSONObject("""{"results":[
            {"id":51,"name":"Star Trek: Example","first_air_date":"2001-03-04"},
            {"id":52,"name":"Star Trek","first_air_date":"1990-01-01","backdrop_path":"/art.jpg"},
            {"id":51,"name":"Star Trek: Example"},
            {"id":54,"name":"Star Trekking"},
            {"id":55,"name":"Other Show"},
            {"id":56,"name":"Star Trek: Excluded","adult":true}
        ]}""")
        val group = parseCollection(data, CollectionSource(shows = ShowCollection.Trek))
        assertEquals(listOf(52, 51), group.titles.map { it.tmdbId })
        assertTrue(group.titles.all { it.series })
        assertTrue(group.artwork.first().endsWith("/art.jpg"))
        assertTrue(group.covers.isEmpty())
    }

    @Test fun browseSelectionRestoresWithoutConfusingTvAndMovieKeys() {
        val movies = featuredFranchises.map { CollectionSource(movieId = it) }
        val shows = ShowCollection.entries.map { CollectionSource(shows = it) }
        assertEquals(movies + shows, (movies + shows).map { CollectionSource.restore(it.key) })
        assertTrue(movies.all { it.path.startsWith("collection/") })
        assertTrue(shows.all { it.path.startsWith("search/tv?") || it.path.startsWith("discover/tv?") })
        assertNull(CollectionSource.restore("0"))
        assertNull(CollectionSource.restore("unknown"))
    }
}
