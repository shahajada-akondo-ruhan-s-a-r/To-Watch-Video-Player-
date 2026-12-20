package com.example

import com.example.player.AbLoopState
import com.example.player.EpgNowNextResolver
import com.example.player.GestureLockMode
import com.example.player.INTRO_SKIP_FORWARD_MS
import com.example.player.NetworkStreamUtils
import com.example.player.ParsedEpgProgramme
import com.example.player.StreamHealthChecker
import com.example.player.StreamHealthStatus
import com.example.player.VideoPlaybackProfile
import com.example.player.VideoPlaybackProfileStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PowerToolsAndIptvRobolectricTest {

    @Test
    fun introSkipConstant_is85Seconds() {
        assertEquals(85_000L, INTRO_SKIP_FORWARD_MS)
    }

    @Test
    fun gestureLockMode_toggleAndStoredValueRoundTrip() {
        assertEquals(GestureLockMode.GESTURES_ONLY, GestureLockMode.FULL.toggled())
        assertEquals(GestureLockMode.FULL, GestureLockMode.GESTURES_ONLY.toggled())
        assertEquals(GestureLockMode.FULL, GestureLockMode.fromStored("FULL"))
        assertEquals(GestureLockMode.GESTURES_ONLY, GestureLockMode.fromStored("gestures_only"))
        assertEquals(GestureLockMode.FULL, GestureLockMode.fromStored(null))
        assertEquals(GestureLockMode.FULL, GestureLockMode.fromStored("UNKNOWN"))
    }

    @Test
    fun abLoopState_stepLoopAndProgressRange() {
        val empty = AbLoopState()
        assertFalse(empty.isActive)
        assertFalse(empty.isAwaitingB)
        assertNull(empty.resolveLoopSeekTarget(5_000L))
        assertNull(empty.normalizedProgressRange(60_000L))

        val setA = empty.step(currentPositionMs = 10_000L, durationMs = 60_000L)
        assertTrue(setA.isAwaitingB)
        assertFalse(setA.isActive)
        assertEquals(10_000L, setA.startMs)
        assertNull(setA.endMs)

        val setB = setA.step(currentPositionMs = 25_000L, durationMs = 60_000L)
        assertTrue(setB.isActive)
        assertFalse(setB.isAwaitingB)
        assertEquals(10_000L, setB.startMs)
        assertEquals(25_000L, setB.endMs)
        assertNull(setB.resolveLoopSeekTarget(20_000L))
        assertEquals(10_000L, setB.resolveLoopSeekTarget(25_000L))
        assertEquals(10_000L, setB.resolveLoopSeekTarget(30_000L))

        val range = setB.normalizedProgressRange(100_000L)
        assertNotNull(range)
        assertEquals(0.10f, range!!.first, 0.001f)
        assertEquals(0.25f, range.second, 0.001f)

        val cleared = setB.step(currentPositionMs = 20_000L, durationMs = 60_000L)
        assertFalse(cleared.isActive)
        assertNull(cleared.startMs)
        assertNull(cleared.endMs)
    }

    @Test
    fun videoPlaybackProfileStore_roundTripDefaultPruningAndMalformedJson() {
        assertTrue(VideoPlaybackProfileStore.parseAll("not-valid-json").isEmpty())
        assertTrue(VideoPlaybackProfileStore.parseAll("").isEmpty())
        assertTrue(VideoPlaybackProfile().isDefault())

        val custom = VideoPlaybackProfile(
            speed = 1.5f,
            audioTrackId = "track_en_2",
            audioLanguage = "en",
            resizeModeName = "ZOOM",
            updatedAtMs = 1_700_000_000_000L
        )
        assertFalse(custom.isDefault())

        val json = VideoPlaybackProfileStore.upsert("{}", "vid_42", custom)
        val parsed = VideoPlaybackProfileStore.parseAll(json)
        assertEquals(1, parsed.size)
        val restored = parsed["vid_42"]
        assertNotNull(restored)
        assertEquals(1.5f, restored!!.speed, 0.001f)
        assertEquals("track_en_2", restored.audioTrackId)
        assertEquals("en", restored.audioLanguage)
        assertEquals("ZOOM", restored.resizeModeName)

        // Upserting default profile removes entry cleanly
        val prunedJson = VideoPlaybackProfileStore.upsert(json, "vid_42", VideoPlaybackProfile())
        assertTrue(VideoPlaybackProfileStore.parseAll(prunedJson).isEmpty())
    }

    @Test
    fun streamHealthChecker_classifiesHttpCodes() {
        assertEquals(StreamHealthStatus.HEALTHY, StreamHealthChecker.classifyHttpCode(200))
        assertEquals(StreamHealthStatus.HEALTHY, StreamHealthChecker.classifyHttpCode(206))
        assertEquals(StreamHealthStatus.HEALTHY, StreamHealthChecker.classifyHttpCode(302))
        assertEquals(StreamHealthStatus.HEALTHY, StreamHealthChecker.classifyHttpCode(401))
        assertEquals(StreamHealthStatus.HEALTHY, StreamHealthChecker.classifyHttpCode(403))
        assertEquals(StreamHealthStatus.HEALTHY, StreamHealthChecker.classifyHttpCode(405))

        assertEquals(StreamHealthStatus.UNREACHABLE, StreamHealthChecker.classifyHttpCode(0))
        assertEquals(StreamHealthStatus.UNREACHABLE, StreamHealthChecker.classifyHttpCode(404))
        assertEquals(StreamHealthStatus.UNREACHABLE, StreamHealthChecker.classifyHttpCode(500))
        assertEquals(StreamHealthStatus.UNREACHABLE, StreamHealthChecker.classifyHttpCode(503))
    }

    @Test
    fun epgNowNextResolver_computesProgressAndUpcomingOrdering() {
        val empty = EpgNowNextResolver.resolve(emptyList(), nowMs = 1_000L)
        assertNull(empty.now)
        assertNull(empty.next)
        assertTrue(empty.upcoming.isEmpty())
        assertEquals(0f, empty.progressFraction, 0.001f)

        val p1 = ParsedEpgProgramme("ch1", "Morning News", "", 1_000L, 2_000L)
        val p2 = ParsedEpgProgramme("ch1", "Tech Hour", "", 2_000L, 3_000L)
        val p3 = ParsedEpgProgramme("ch1", "Movie Night", "", 3_000L, 5_000L)
        val p0 = ParsedEpgProgramme("ch1", "Early Show", "", 0L, 1_000L)

        val summary = EpgNowNextResolver.resolve(listOf(p3, p1, p0, p2), nowMs = 1_250L)
        assertEquals("Morning News", summary.now?.title)
        assertEquals("Tech Hour", summary.next?.title)
        assertEquals(0.25f, summary.progressFraction, 0.001f)
        assertEquals(listOf("Tech Hour", "Movie Night"), summary.upcoming.map { it.title })
    }

    @Test
    fun parseM3uPlaylist_extractsHttpLogoAndIgnoresNonHttpSchemes() {
        val m3u = """
            #EXTM3U
            #EXTINF:-1 tvg-id="bbc.uk" tvg-logo="https://example.com/logos/bbc.png" group-title="News",BBC World
            https://stream.example.com/bbc/index.m3u8
            #EXTINF:-1 tvg-id="local.ch" tvg-logo="file:///data/local/logo.png" group-title="Local",Local Test
            http://stream.example.com/local/live.m3u8
        """.trimIndent()

        val entries = NetworkStreamUtils.parseM3uPlaylist(m3u)
        assertEquals(2, entries.size)
        assertEquals("https://example.com/logos/bbc.png", entries[0].logoUrl)
        assertEquals("bbc.uk", entries[0].epgChannelId)
        assertNull(entries[1].logoUrl)
    }

    @Test
    fun all13Locales_haveExactKeyParityAndHighTranslationCoverage() {
        val resDir = File("src/main/res").takeIf { it.exists() }
            ?: File("app/src/main/res")
        assertTrue(resDir.exists())

        val factory = DocumentBuilderFactory.newInstance()
        fun loadStrings(file: File): Map<String, String> {
            val doc = factory.newDocumentBuilder().parse(file)
            val nodes = doc.getElementsByTagName("string")
            val map = LinkedHashMap<String, String>()
            for (i in 0 until nodes.length) {
                val item = nodes.item(i)
                val name = item.attributes?.getNamedItem("name")?.nodeValue ?: continue
                map[name] = item.textContent ?: ""
            }
            return map
        }

        val en = loadStrings(File(resDir, "values/strings.xml"))
        assertTrue("Expected >= 250 keys in baseline EN strings.xml, got ${en.size}", en.size >= 250)

        val nonEnDirs = listOf(
            "values-bn", "values-hi", "values-ar", "values-es",
            "values-fr", "values-pt", "values-de", "values-ru",
            "values-ja", "values-ko", "values-zh", "values-in"
        )
        nonEnDirs.forEach { dir ->
            val localized = loadStrings(File(resDir, "$dir/strings.xml"))
            assertEquals("Key parity mismatch for $dir", en.keys, localized.keys)
            val identicalCount = en.keys.count { localized[it] == en[it] }
            assertTrue(
                "Expected high translation coverage in $dir, but $identicalCount/${en.size} matched English",
                identicalCount <= 20
            )
        }
    }
}
