package com.example

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.database.ToWatchDatabase
import com.example.data.database.entities.NetworkStreamEntity
import com.example.player.NetworkStreamUtils
import com.example.player.StreamProtocol
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NetworkStreamAndPerfRobolectricTest {

    @Test
    fun validateStreamUrl_acceptsSupportedSchemesAndRejectsUnsafeOnes() {
        val httpsMp4 = NetworkStreamUtils.validateStreamUrl("https://cdn.example.com/movie.mp4")
        assertTrue(httpsMp4.isValid)
        assertFalse(httpsMp4.isCleartextHttp)
        assertEquals(StreamProtocol.HTTP, httpsMp4.protocol)

        val httpHls = NetworkStreamUtils.validateStreamUrl("http://192.168.1.5:8080/live/index.m3u8")
        assertTrue(httpHls.isValid)
        assertTrue(httpHls.isCleartextHttp)
        assertEquals(StreamProtocol.HLS, httpHls.protocol)

        val dash = NetworkStreamUtils.validateStreamUrl("https://example.com/stream/manifest.mpd?token=abc")
        assertTrue(dash.isValid)
        assertEquals(StreamProtocol.DASH, dash.protocol)

        val rtsp = NetworkStreamUtils.validateStreamUrl("rtsp://192.168.1.100:554/cam1")
        assertTrue(rtsp.isValid)
        assertTrue(rtsp.isCleartextHttp)
        assertEquals(StreamProtocol.RTSP, rtsp.protocol)

        val m3u = NetworkStreamUtils.validateStreamUrl("https://iptv.example.com/list.m3u")
        assertTrue(m3u.isValid)
        assertTrue(m3u.isPlaylist)
        assertEquals(StreamProtocol.M3U, m3u.protocol)

        val fileBlocked = NetworkStreamUtils.validateStreamUrl("file:///etc/passwd")
        assertFalse(fileBlocked.isValid)
        assertNotNull(fileBlocked.errorMessage)

        val jsBlocked = NetworkStreamUtils.validateStreamUrl("javascript:alert(1)")
        assertFalse(jsBlocked.isValid)

        val missingHost = NetworkStreamUtils.validateStreamUrl("https://")
        assertFalse(missingHost.isValid)
    }

    @Test
    fun parseHeadersAndSerializeJson_roundTripsCleanly() {
        val raw = """
            # comment ignored
            Referer: https://player.example.com/watch
            Authorization: Bearer secret_token_123
            BadLineWithoutColon
        """.trimIndent()
        val parsed = NetworkStreamUtils.parseCustomHeaders(raw)
        assertEquals(2, parsed.size)
        assertEquals("https://player.example.com/watch", parsed["Referer"])
        assertEquals("Bearer secret_token_123", parsed["Authorization"])

        val json = NetworkStreamUtils.headersToJson(parsed)
        val decoded = NetworkStreamUtils.jsonToHeaders(json)
        assertEquals(parsed, decoded)

        val merged = NetworkStreamUtils.mergeUserAgentAndHeaders("CustomUA/1.0", decoded)
        assertEquals("CustomUA/1.0", merged["User-Agent"])
        assertEquals("https://player.example.com/watch", merged["Referer"])
    }

    @Test
    fun parseM3uPlaylist_parsesMetadataGroupsVlcOptsAndRelativeUrls() {
        val m3u = """
            #EXTM3U
            #EXTINF:-1 tvg-name="News HD" group-title="News",World News HD
            #EXTVLCOPT:http-user-agent=VLC/3.0.18
            #EXTVLCOPT:http-referrer=https://news.example.com/
            live/news.m3u8
            #EXTINF:120,Sample VOD
            #EXTGRP:Movies
            https://cdn.example.com/vod/clip.mp4
            #EXTINF:-1,IP Cam
            rtsp://192.168.0.50:554/stream1
            #EXTINF:-1,Bad Entry
            file:///local/secret.mp4
        """.trimIndent()

        val entries = NetworkStreamUtils.parseM3uPlaylist(m3u, baseUrl = "https://iptv.example.com/playlists/all.m3u")
        assertEquals(3, entries.size)

        val first = entries[0]
        assertEquals("https://iptv.example.com/playlists/live/news.m3u8", first.url)
        assertEquals("World News HD", first.title)
        assertEquals("News", first.groupTitle)
        assertTrue(first.isLive)
        assertEquals("VLC/3.0.18", first.userAgent)
        assertEquals("https://news.example.com/", first.headers["Referer"])
        assertEquals(StreamProtocol.HLS, first.protocol)

        val second = entries[1]
        assertEquals("Movies", second.groupTitle)
        assertFalse(second.isLive)
        assertEquals(StreamProtocol.HTTP, second.protocol)

        val third = entries[2]
        assertEquals(StreamProtocol.RTSP, third.protocol)
        assertTrue(third.isLive)
    }

    @Test
    fun retryAndLiveEdgeHelpers_followExpectedThresholds() {
        assertTrue(NetworkStreamUtils.shouldAutoRetryStreamError(isNetworkStream = true, attempt = 0))
        assertTrue(NetworkStreamUtils.shouldAutoRetryStreamError(isNetworkStream = true, attempt = 2))
        assertFalse(NetworkStreamUtils.shouldAutoRetryStreamError(isNetworkStream = true, attempt = 3))
        assertFalse(NetworkStreamUtils.shouldAutoRetryStreamError(isNetworkStream = false, attempt = 0))

        assertTrue(NetworkStreamUtils.computeStreamRetryDelayMs(1) < NetworkStreamUtils.computeStreamRetryDelayMs(2))
        assertTrue(NetworkStreamUtils.computeStreamRetryDelayMs(2) < NetworkStreamUtils.computeStreamRetryDelayMs(3))

        assertFalse(NetworkStreamUtils.isBehindLiveEdge(isLive = false, durationMs = 60_000L, positionMs = 0L))
        assertFalse(NetworkStreamUtils.isBehindLiveEdge(isLive = true, durationMs = 60_000L, positionMs = 52_000L))
        assertTrue(NetworkStreamUtils.isBehindLiveEdge(isLive = true, durationMs = 60_000L, positionMs = 20_000L))
    }

    @Test
    fun networkStreamDao_persistsOrdersPinsFavoritesAndDeletes() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = Room.inMemoryDatabaseBuilder(context, ToWatchDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val dao = db.networkStreamDao()
            val s1 = NetworkStreamEntity(
                id = "ns_1",
                url = "https://example.com/a.m3u8",
                title = "Channel A",
                protocol = StreamProtocol.HLS.name,
                isLive = true,
                createdAt = 100L
            )
            val s2 = NetworkStreamEntity(
                id = "ns_2",
                url = "https://example.com/b.mp4",
                title = "Movie B",
                protocol = StreamProtocol.HTTP.name,
                isLive = false,
                createdAt = 200L
            )
            dao.upsertStreams(listOf(s1, s2))
            dao.setPinned("ns_1", true)
            dao.setFavorite("ns_1", true)
            dao.updatePlaybackState("ns_2", timestamp = 500L, positionMs = 15_000L, durationMs = 90_000L, isLive = false)

            val list = dao.observeAllStreams().first()
            assertEquals(2, list.size)
            assertEquals("ns_1", list[0].id)
            assertTrue(list[0].isPinned)
            assertTrue(list[0].isFavorite)
            assertEquals(15_000L, list[1].lastPositionMs)

            dao.deleteStreamById("ns_1")
            assertNull(dao.getStreamById("ns_1"))
        } finally {
            db.close()
        }
    }
}
