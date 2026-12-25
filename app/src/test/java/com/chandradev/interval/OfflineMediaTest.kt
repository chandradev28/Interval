package com.chandradev.interval

import org.junit.Assert.*
import org.junit.Test
import java.util.UUID

class OfflineMediaTest {
    @Test fun directFilesOnly() {
        fun allowed(url: String) = StreamChoice("Source", url, false, emptyMap()).downloadable()
        assertTrue(allowed("https://stream.example/video?id=42"))
        assertTrue(allowed("https://stream.example/episode.mkv"))
        assertFalse(allowed("https://stream.example/live.M3U8?token=a"))
        assertFalse(allowed("https://stream.example/manifest.mpd"))
        assertFalse(allowed("file:///data/movie.mp4"))
        assertFalse(StreamChoice("Video", "https://stream.example/video", true, emptyMap()).downloadable())
    }

    @Test fun rejectPlaylistAndErrorPayloads() {
        assertTrue(videoHeader("0000ftypisom".toByteArray()))
        assertTrue(videoHeader(byteArrayOf(26,69,-33,-93) + ByteArray(10)))
        assertFalse(videoHeader("#EXTM3U\\n#EXT-X-VERSION:3".toByteArray()))
        assertFalse(videoHeader("<html>Expired</html>".toByteArray()))
        assertFalse(videoHeader(byteArrayOf()))
    }

    @Test fun persistentEpisodeIdentity() {
        val entry = OfflineEntry("tv-117:S2E7", "A show", "HD", UUID.randomUUID().toString(), 42L, 43L, "English")
        assertEquals("tv-117", entry.titleId)
        assertEquals(entry, OfflineEntry.read(entry.key, entry.encode()))
    }

    @Test fun languageVariantsAndUnspecifiedTracks() {
        assertTrue(languageMatches("hi", "hin"))
        assertTrue(languageMatches("en", "en-US"))
        assertTrue(languageMatches("en", "English · Captions"))
        assertFalse(languageMatches("en", "Hindi"))
        assertFalse(languageMatches("en", null))
        assertFalse(languageMatches("", "English"))
    }
}
