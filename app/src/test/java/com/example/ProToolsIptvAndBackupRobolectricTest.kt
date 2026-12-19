package com.example

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.database.ToWatchDatabase
import com.example.data.database.entities.EpgEntryEntity
import com.example.data.database.entities.NetworkStreamEntity
import com.example.data.database.entities.StreamPlaylistEntity
import com.example.data.database.entities.VideoChapterEntity
import com.example.data.database.entities.VideoEntity
import com.example.data.datastore.PlayerPreferences
import com.example.player.EpgXmltvParser
import com.example.player.LibraryDisplayEntry
import com.example.player.SeriesGroupingUtils
import com.example.player.SubtitleUtils
import com.example.player.VideoFilterSpec
import com.example.utils.BackupManager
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
class ProToolsIptvAndBackupRobolectricTest {

    private fun sampleVideo(id: String, title: String) = VideoEntity(
        id = id,
        uri = "file:///Movies/$id.mp4",
        title = title,
        filename = "$title.mp4",
        folderPath = "/Movies",
        folderName = "Movies",
        fileSize = 1024L,
        duration = 60_000L,
        width = 1920,
        height = 1080,
        resolution = "1080p",
        format = "MP4",
        mimeType = "video/mp4",
        dateAdded = 1700000000000L
    )

    @Test
    fun `video filter spec produces identity matrix for default and shifts contrast saturation warmth`() {
        val identity = VideoFilterSpec.DEFAULT.toColorMatrixArray()
        assertEquals(20, identity.size)
        assertEquals(1f, identity[0], 0.001f)
        assertEquals(1f, identity[6], 0.001f)
        assertEquals(1f, identity[12], 0.001f)
        assertEquals(0f, identity[4], 0.001f)

        assertTrue(VideoFilterSpec.DEFAULT.isNeutral)
        assertFalse(VideoFilterSpec.CINEMA.isNeutral)
        assertTrue(VideoFilterSpec.PRESETS.size >= 4)

        val warm = VideoFilterSpec(contrast = 1.2f, saturation = 1.1f, warmth = 0.4f)
        val arr = warm.toColorMatrixArray()
        assertTrue("Warm red channel gain should exceed blue channel gain", arr[0] > arr[12])
    }

    @Test
    fun `series grouping parses episode patterns and stacks only groups with two or more episodes`() {
        val s1e1 = sampleVideo("1", "My.Show.S01E01.Pilot")
        val s1e2 = sampleVideo("2", "My.Show.S01E02.Arrival")
        val singleton = sampleVideo("3", "Solo.Show.S01E01.OnlyOne")
        val movie = sampleVideo("4", "Inception")

        val info = SeriesGroupingUtils.parseEpisodeInfo(s1e2.title)
        assertNotNull(info)
        assertEquals(1, info!!.seasonNumber)
        assertEquals(2, info.episodeNumber)
        assertEquals("my show", info.seriesKey)

        val ungrouped = SeriesGroupingUtils.buildDisplayEntries(
            listOf(s1e2, singleton, s1e1, movie),
            groupingEnabled = false
        )
        assertEquals(4, ungrouped.size)
        assertTrue(ungrouped.all { it is LibraryDisplayEntry.SingleVideo })

        val grouped = SeriesGroupingUtils.buildDisplayEntries(
            listOf(s1e2, singleton, s1e1, movie),
            groupingEnabled = true
        )
        assertEquals(3, grouped.size)
        val stackEntry = grouped.first() as LibraryDisplayEntry.EpisodeStack
        assertEquals(2, stackEntry.stack.episodes.size)
        assertEquals("1", stackEntry.stack.episodes[0].id)
        assertEquals("2", stackEntry.stack.episodes[1].id)
    }

    @Test
    fun `xmltv parser extracts programs and computes now and next`() {
        val xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <tv>
              <programme start="20260101100000 +0000" stop="20260101110000 +0000" channel="news.hd">
                <title>Morning News</title>
                <desc>Top stories</desc>
              </programme>
              <programme start="20260101110000 +0000" stop="20260101120000 +0000" channel="news.hd">
                <title>Tech Hour</title>
                <desc>Gadgets and code</desc>
              </programme>
            </tv>
        """.trimIndent()

        val guide = EpgXmltvParser.parseXmltv(xml)
        val entries = guide.programmes
        assertEquals(2, entries.size)
        assertEquals("Morning News", entries[0].title)
        assertEquals("news.hd", entries[0].channelId)

        val startMs = EpgXmltvParser.parseXmltvDateMs("20260101100000 +0000")
        assertTrue(startMs > 0L)
        val nowAndNext = EpgXmltvParser.findNowAndNext(
            programmes = entries.filter { it.channelId == "news.hd" },
            nowMs = startMs + 15 * 60_000L
        )
        assertEquals("Morning News", nowAndNext.first?.title)
        assertEquals("Tech Hour", nowAndNext.second?.title)
    }

    @Test
    fun `subtitle parser parses srt cues and finds active cue with delay`() {
        val srt = """
            1
            00:00:01,000 --> 00:00:03,000
            Hello world!

            2
            00:00:04,500 --> 00:00:06,000
            Second line
        """.trimIndent()

        val cues = SubtitleUtils.parseSubtitleCues(srt)
        assertEquals(2, cues.size)
        assertEquals("Hello world!", SubtitleUtils.findActiveCueText(cues, 1500L))
        assertNull(SubtitleUtils.findActiveCueText(cues, 3500L))
        assertEquals("Second line", SubtitleUtils.findActiveCueText(cues, 5000L))
    }

    @Test
    fun `backup manager round-trips preferences playlists and streams without vault secrets`() {
        val prefs = PlayerPreferences(
            themeMode = "dark",
            accentColor = "cyan",
            preferredDecoderMode = "sw",
            groupEpisodesEnabled = true,
            subtitleBold = true,
            subtitleEdgeStyle = "outline",
            subtitleBottomMarginDp = 36,
            excludedFolders = setOf("WhatsApp Video", "Cache")
        )
        val playlists = listOf(
            StreamPlaylistEntity(
                id = "pl_main",
                name = "News IPTV",
                sourceUrl = "https://example.com/list.m3u",
                epgUrl = "https://example.com/epg.xml"
            )
        )
        val streams = listOf(
            NetworkStreamEntity(
                id = "st_1",
                url = "https://example.com/live.m3u8",
                title = "Live One",
                protocol = "HLS",
                isFavorite = true,
                isPinned = true,
                isLive = true,
                playlistId = "pl_main",
                epgChannelId = "live.one"
            )
        )

        val payload = BackupManager.buildPayload(prefs, listOf("Favorites List"), playlists, streams)
        val json = BackupManager.serialize(payload)
        assertFalse(json.contains("privateVaultPin", ignoreCase = true))
        assertFalse(json.contains("privateVaultSalt", ignoreCase = true))

        val restored = BackupManager.deserialize(json).getOrThrow()
        assertEquals("dark", restored.themeMode)
        assertEquals("sw", restored.preferredDecoderMode)
        assertTrue(restored.groupEpisodesEnabled)
        assertTrue(restored.subtitleBold)
        assertEquals("outline", restored.subtitleEdgeStyle)
        assertEquals(36, restored.subtitleBottomMarginDp)
        assertEquals(setOf("WhatsApp Video", "Cache"), restored.excludedFolders)
        assertEquals(1, restored.streamPlaylists.size)
        assertEquals("News IPTV", restored.streamPlaylists[0].name)
        assertEquals(1, restored.networkStreams.size)
        assertEquals("live.one", restored.networkStreams[0].epgChannelId)
    }

    @Test
    fun `room v4 daos handle playlists chapters epg and batch stream mutations`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val db = Room.inMemoryDatabaseBuilder(app, ToWatchDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val playlist = StreamPlaylistEntity(id = "pl_test", name = "Sports", sourceUrl = "https://ex/p.m3u")
            db.streamPlaylistDao().upsert(playlist)
            assertEquals(1, db.streamPlaylistDao().observeAllPlaylists().first().size)

            db.networkStreamDao().upsertStream(
                NetworkStreamEntity(id = "s1", url = "https://ex/1.m3u8", title = "S1", playlistId = "pl_test")
            )
            db.networkStreamDao().upsertStream(
                NetworkStreamEntity(id = "s2", url = "https://ex/2.m3u8", title = "S2", playlistId = "pl_test")
            )
            db.networkStreamDao().setFavoritesBatch(listOf("s1", "s2"), true)
            db.networkStreamDao().setPinnedBatch(listOf("s1"), true)
            val afterBatch = db.networkStreamDao().observeAllStreams().first()
            assertEquals(2, afterBatch.count { it.isFavorite })
            assertEquals(1, afterBatch.count { it.isPinned })

            db.videoChapterDao().insert(VideoChapterEntity(videoId = "vid_1", title = "Intro", timestampMs = 5000L))
            db.videoChapterDao().insert(VideoChapterEntity(videoId = "vid_1", title = "Act 2", timestampMs = 65000L))
            assertEquals(2, db.videoChapterDao().observeForVideo("vid_1").first().size)

            db.epgEntryDao().replaceForPlaylist(
                "pl_test",
                listOf(
                    EpgEntryEntity(
                        playlistId = "pl_test",
                        channelId = "ch1",
                        title = "Match",
                        startMs = 1000L,
                        stopMs = 2000L
                    )
                )
            )
            assertEquals(1, db.epgEntryDao().getForPlaylist("pl_test").size)

            db.networkStreamDao().deleteStreamsByIds(listOf("s2"))
            assertEquals(1, db.networkStreamDao().observeAllStreams().first().size)
        } finally {
            db.close()
        }
    }
}
