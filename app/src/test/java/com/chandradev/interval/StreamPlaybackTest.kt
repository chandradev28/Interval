package com.chandradev.interval

import com.nuvio.app.features.player.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class StreamPlaybackTest {
    @Test fun privateStreamHeadersStayOnOriginalSecureOrigin() {
        val stream = streamResults(JSONObject("""{"streams":[{
            "url":"https://cdn.example/video.mp4",
            "proxyHeaders":{"request":{"cookie":"sid=abc","authorization":"Bearer test"}}
        }]}""")).single()
        assertEquals("sid=abc", stream.headers["Cookie"])
        assertEquals("Bearer test", stream.headers["Authorization"])
        assertFalse(stream.downloadable())
        assertTrue(sameMediaOrigin(stream.url, "https://CDN.example:443/segment"))
        assertFalse(sameMediaOrigin(stream.url, "https://other.example/segment"))
        assertFalse(sameMediaOrigin(stream.url, "https://cdn.example:8443/segment"))
        assertFalse(sameMediaOrigin(stream.url, "http://cdn.example/segment"))
    }

    @Test fun swipesSplitAtTheMidpointWithNoDeadZone() {
        assertEquals(PlayerSideGesture.Brightness, swipeSide(499f, 1000f))
        assertEquals(PlayerSideGesture.Volume, swipeSide(500f, 1000f))
    }

    @Test fun supportsMixedHeaderCasingAndIgnoresUnsafeOrTransportManagedFields() {
        val choice = streamResults(JSONObject("""{"streams":[{
            "url":"https://cdn.example/stream?token=abc%2Bdef#start",
            "headers":{"user-agent":"Example","Host":"other.example","Accept":"video/*"},
            "behaviorHints":{"proxyHeaders":{"request":{"referrer":"https://example.org/",
                "oRiGiN":"https://example.org","user-agent":"Player","Range":"bytes=0-",
                "X-Requested-With":"bad\r\nBad: injected"},"response":{"content-type":"application/x-mpegURL; charset=utf-8"}}}
        }]}""")).single()
        assertEquals("https://cdn.example/stream?token=abc%2Bdef", choice.url)
        assertEquals(mapOf("User-Agent" to "Player", "Accept" to "video/*",
            "Referer" to "https://example.org/", "Origin" to "https://example.org"), choice.headers)
        assertEquals("application/x-mpegURL", choice.mimeType)
        assertFalse(choice.downloadable())
    }

    @Test fun relativeAndPipeLinksKeepTokensWithoutInheritingAddonCredentials() {
        val streams = streamResults(JSONObject("""{"streams":[
            {"url":"/session?id=42|User-Agent=My%20Player&Referer=https%3A%2F%2Fexample.org%2F"},
            {"url":"//cdn.example/stream","type":"dash"},
            {"externalUrl":"https://example.org/play.mp4?key=1"},
            {"externalUrl":"https://example.org/site"},
            {"url":"http://example.org/plain"},
            {"url":"file:///private"},
            {"url":"https://user:pass@host/test"}
        ]}"""), "https://example.org/a/b.json?secret=private")
        assertEquals(3, streams.size)
        assertEquals("https://example.org/session?id=42", streams[0].url)
        assertEquals("My Player", streams[0].headers["User-Agent"])
        assertEquals("https://example.org/", streams[0].headers["Referer"])
        assertEquals("https://cdn.example/stream", streams[1].url)
        assertEquals("application/dash+xml", streams[1].mimeType)
        assertEquals("https://example.org/play.mp4?key=1", streams[2].url)
    }

    @Test fun youtubeIdsAndWatchLinksUseOnePlaybackRoute() {
        val streams = streamResults(JSONObject("""{"streams":[
            {"ytId":"abcdefghijk"},
            {"externalUrl":"https://youtu.be/abcdefghijk?t=100"},
            {"url":"https://www.youtube.com/watch?v=ABCDEFGHIJK"},
            {"externalUrl":"https://unrelated.example/watch?v=ABCDEFGHIJK"}
        ]}"""))
        assertEquals(listOf("abcdefghijk", "ABCDEFGHIJK"), streams.map { it.url })
        assertTrue(streams.all { it.youtube && !it.downloadable() })
    }

    @Test fun sameUrlWithDifferentRequestHeadersKeepsBothVariants() {
        val streams = streamResults(JSONObject("""{"streams":[
            {"url":"https://video.example/x","headers":{"Origin":"https://a.example"}},
            {"url":"https://video.example/x","headers":{"Origin":"https://b.example"}},
            {"url":"https://video.example/x","headers":{"origin":"https://a.example"}}
        ]}"""))
        assertEquals(2, streams.size)
    }

    @Test fun recognizesAdaptiveFormatsAfterRedirectOrFromBody() {
        assertEquals("application/x-mpegURL", adaptiveMime("application/vnd.apple.mpegurl", "https://example.org/a"))
        assertEquals("application/dash+xml", adaptiveMime(null, "https://cdn.example/manifest.MPD?t=123"))
        assertEquals("application/x-mpegURL", sniffManifest("\uFEFF\n#EXTM3U\n#EXT-X-STREAM-INF"))
        assertEquals("application/dash+xml", sniffManifest("<?xml version=\"1.0\"?><MPD xmlns=\"test\">"))
        assertNull(sniffManifest("<html>#EXTM3U</html>"))
        assertNull(adaptiveMime("video/mp4", "https://example.org/file.mp4?x=stream.m3u8"))
    }

    @Test fun labelFollowsEngineEventsIncludingRebufferAndEnd() {
        val initial = PlayerPlaybackSnapshot()
        assertEquals("Opening stream…", playbackMessage(initial, true))
        assertEquals("Buffering…", playbackMessage(initial.copy(buffering = true), true))
        val ready = initial.copy(rendered = true, isLoading = false)
        assertNull(playbackMessage(ready, false))
        assertNull(playbackMessage(ready.copy(isPlaying = true), false))
        assertEquals("Seeking…", playbackMessage(ready.copy(seeking = true), false))
        assertEquals("Buffering…", playbackMessage(ready.copy(seeking = true, buffering = true), false))
        assertNull(playbackMessage(ready.copy(isEnded = true, buffering = true), false))
        assertFalse(ready.copy(isPlaying = true, seeking = true).viewingSample(0, false).playing)
    }

    @Test fun animationHasTwoVisibleBeatsAndReturnsToRest() {
        assertEquals(0f, heartbeat(0f), .001f)
        assertEquals(1f, heartbeat(.14f), .001f)
        assertTrue(heartbeat(.26f) < heartbeat(.38f))
        assertEquals(.7f, heartbeat(.38f), .001f)
        assertEquals(0f, heartbeat(1f), .001f)
    }

    @Test fun staleFramesCannotUndoSeekOrMarkFinished() {
        val state = TrailerPlaybackState()
        val before = PlayerPlaybackSnapshot(2000, 90000, true, false, false, true)
        state.acceptFrame(before, 0)
        state.beginSeek(30000, 50)
        state.acceptFrame(before.copy(isEnded = true), 100)
        assertFalse(state.snapshot.isEnded)
        assertEquals(30000L, state.displayPositionMs)
        assertEquals(2000L, state.snapshot.positionMs)
        state.beginSeek(40000, 200)
        state.acceptFrame(before.copy(positionMs = 30000), 300)
        assertEquals(40000L, state.displayPositionMs)
        state.acceptFrame(before.copy(positionMs = 40100), 400)
        assertEquals(40100L, state.displayPositionMs)
        assertFalse(state.snapshot.seeking)
        assertEquals(2L, state.seekSerial)
    }

    @Test fun failedSeekRevertsToActualPositionAndLiveStreamRejectsScrub() {
        val state = TrailerPlaybackState()
        val original = PlayerPlaybackSnapshot(1500, 80000, true, false, false, true)
        state.acceptFrame(original, 0)
        state.beginSeek(60000, 10)
        state.acceptFrame(original, 3500)
        assertEquals(1500L, state.displayPositionMs)
        state.acceptFrame(original.copy(durationMs = 0), 3600)
        state.scrubPositionMs = 42000
        state.seekTo(42000)
        assertFalse(state.canSeek)
        assertNull(state.scrubPositionMs)
        assertEquals(1500L, state.displayPositionMs)
    }
}
