package com.chandradev.interval

import com.nuvio.app.features.player.PlayerPlaybackSnapshot
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class TrackingTest {
    private val movie = TrackTarget("movie-10", false, 10, "tt1234567", null)
    private val show = TrackTarget("tv-10", true, 10, "tt7654321", 25)

    @Test fun traktKeepsMoviesAndShowsSeparateAndUsesLatestPlayback() {
        val decoder = TrackingDecoder()
        decoder.ingest(JSONObject("""{"movie":{"ids":{"tmdb":10},"title":"Movie"}}"""), TrackFeed.List)
        val episode = """{"show":{"ids":{"tmdb":10},"title":"Series"},"episode":{"season":0,"number":3}}"""
        decoder.ingest(JSONObject(episode).put("progress",42.5).put("paused_at",123), TrackFeed.Playback)
        decoder.ingest(JSONObject(episode).put("progress",60).put("paused_at",122), TrackFeed.Playback)
        decoder.ingest(JSONObject(episode).put("progress",100).put("paused_at",124), TrackFeed.Playback)
        val snapshot = TrackSnapshot(decoder.records, mapOf(12L to "Shortlist"), listId = 12)
        val restored = TrackSnapshot.read(JSONObject(snapshot.json().toString()))
        assertEquals(setOf("movie-10"), restored.saved)
        assertEquals("Shortlist", restored.lists[restored.listId])
        val row = restored.records.getValue("tv-10")
        assertEquals(ResumeMark("S0E3",42.5,123000), row.activeMark(0,0))
        assertNull(row.activeMark(123000,0))
        assertNull(row.activeMark(0,124000))
        assertNull(row.copy(history = mapOf("S0E3" to 125000L)).activeMark(0,0))
    }

    @Test fun simklStatusAndEpisodeHistoryIgnoreUnwatchedEpisodes() {
        val decoder = TrackingDecoder()
        decoder.ingest(JSONObject("""{"show":{"ids":{"tmdb":10},"title":"Series"},
            "status":"hold","next_to_watch":"s02e03","user_rating":8,
            "seasons":[{"number":2,"episodes":[{"number":2,"watched_at":123},{"number":3}]}]}"""),
            TrackFeed.Simkl, "shows")
        val row = decoder.records.getValue("tv-10")
        assertEquals(LibraryShelf.Paused, row.shelf)
        assertEquals(EpisodeId(2,3), row.next)
        assertEquals(mapOf("S2E2" to 123000L), row.history)
        assertEquals(4, row.stars)
        assertFalse(row.complete)
    }

    @Test fun mdbListFlatRowsAndNestedPlaybackResolveToSameSeries() {
        val decoder = TrackingDecoder { id, series -> if (id == "tt7654321" && series) 10 else null }
        decoder.ingest(JSONObject("""{"id":10,"title":"Series","mediatype":"tv","release_year":2021}"""), TrackFeed.List)
        decoder.ingest(JSONObject("""{"type":"episode","episode":{"season":2,"episode":4,
            "show":{"ids":{"imdb":"tt7654321"}}},"progress":75,"paused_at":"2026-01-02T12:00:00Z"}"""), TrackFeed.Playback)
        decoder.ingest(JSONObject("""{"title":"Missing ID"}"""), TrackFeed.List)
        assertEquals(1, decoder.skipped)
        val row = decoder.records.values.single()
        assertEquals("S2E4", row.resume?.key)
        assertEquals(2021, row.title.year)
        assertEquals(LibraryShelf.Later, row.shelf)
    }

    @Test fun queuedChangesRoundTripAndRespectProviderEpisodeShape() {
        val event = TrackChange(show, TrackAction.Pause, key = "S0E3", percent = 34.5, threshold = 80)
        assertEquals(event, TrackChange.parse(JSONObject(event.json().toString())))
        for (provider in listOf(Tracker.Simkl, Tracker.Trakt)) {
            val (path, payload) = event.payload(provider)
            assertEquals("/scrobble/pause", path)
            assertEquals(3, payload.getJSONObject("episode").getInt("number"))
            assertEquals(0, payload.getJSONObject("episode").getInt("season"))
        }
        val (path, payload) = event.payload(Tracker.Mdb)
        assertEquals("/v2/scrobble/pause?min_progress=80", path)
        assertEquals(3, payload.getJSONObject("show").getInt("episode"))
        assertNotEquals(event.slot, event.copy(key = "S1E3").slot)
        assertEquals(event.slot, event.copy(action = TrackAction.Start).slot)
    }

    @Test fun bulkMarksKeepSeasonBoundariesAndStopAtAnUnwatch() {
        val add = TrackChange(show, TrackAction.History, "S1E1", watched = true)
        val events = listOf(add, add.copy(key = "S1E2"), add.copy(key = "S2E1"), add.copy(watched = false))
        val batch = events.historyBatch()
        assertEquals(3, batch.size)
        val seasons = batch.historySeasons()
        assertEquals(2, seasons.length())
        assertEquals(2, seasons.getJSONObject(0).getJSONArray("episodes").length())
        assertEquals(2, seasons.getJSONObject(1).getInt("number"))
        assertFalse(playerReturn(true, null, 920, 1000, 95)!!.completed)
    }

    @Test fun listRoutingAndRatings() {
        val remove = TrackChange(movie, TrackAction.List, list = 25)
        assertEquals("/users/me/lists/25/items/remove", remove.payload(Tracker.Trakt).first)
        assertEquals("/lists/25/items/remove", remove.payload(Tracker.Mdb).first)
        val later = remove.copy(shelf = LibraryShelf.Later)
        assertEquals("plantowatch", later.payload(Tracker.Simkl).second.getJSONArray("movies")
            .getJSONObject(0).getString("to"))
        val rate = TrackChange(movie, TrackAction.Rating, stars = 4)
        assertEquals(8, rate.payload(Tracker.Trakt).second.getJSONArray("movies").getJSONObject(0).getInt("rating"))
        assertEquals("/sync/ratings/remove", rate.copy(stars = 0).payload(Tracker.Mdb).first)
    }

    @Test fun trackingRequiresPlaybackAndDeduplicatesCompletions() {
        val events = mutableListOf<TrackChange>()
        val session = PlaybackTracking(movie, "movie") { events.add(it) }
        val playing = PlayerPlaybackSnapshot(10000,100000,isPlaying = true,isLoading = false,rendered = true)
        fun sample(frame: PlayerPlaybackSnapshot, done: Boolean = false, closing: Boolean = false) =
            session.sample(frame, done, 90, closing, now = 1000)
        sample(playing.copy(rendered = false))
        sample(playing.copy(seeking = true))
        sample(playing.copy(durationMs = 0))
        sample(playing)
        sample(playing.copy(isPlaying = false, buffering = true))
        sample(playing.copy(isPlaying = false))
        sample(playing.copy(isPlaying = false))
        sample(playing)
        sample(playing.copy(positionMs = 91000), true)
        sample(playing.copy(isEnded = true), true, true)
        assertEquals(listOf(TrackAction.Start, TrackAction.Pause, TrackAction.Start, TrackAction.Stop), events.map { it.action })
        assertEquals(91.0, events.last().percent, .001)
    }

    @Test fun localUpdatesDoNotImportRemoteEpisodesOrInventCompletions() {
        val remote = setOf("S1E1")
        val progress = Progress(true, "Jan 1, 2026", remote + "S1E2")
        assertEquals(Progress(false, null, setOf("S1E2")), localProgress(emptySet(),remote,progress,false))
        assertEquals(progress, localProgress(emptySet(),remote,progress,true))
        assertFalse(finishedPlayback(86000,100000,false,80000,95))
        assertTrue(finishedPlayback(86000,100000,false,80000,90))
        assertTrue(finishedPlayback(86000,100000,true,null,100))
    }
}
