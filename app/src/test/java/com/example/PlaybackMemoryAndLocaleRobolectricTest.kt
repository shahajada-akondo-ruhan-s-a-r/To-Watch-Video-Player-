package com.example

import androidx.media3.common.PlaybackException
import com.example.player.SubtitleSyncHelper
import com.example.player.VideoMemoryEntry
import com.example.player.VideoMemoryStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PlaybackMemoryAndLocaleRobolectricTest {

    @Test
    fun videoMemoryStore_roundTripPruningAndMalformedSafety() {
        assertTrue(VideoMemoryStore.parseAll("not-json").isEmpty())
        assertTrue(VideoMemoryStore.parseAll("").isEmpty())
        assertTrue(VideoMemoryEntry().isDefault())

        val entry = VideoMemoryEntry(
            speed = 1.5f,
            audioTrackId = "aud_2",
            audioLanguage = "bn",
            updatedAtMs = 1_700_000_000_000L
        )
        assertFalse(entry.isDefault())

        val json = VideoMemoryStore.upsert("{}", "video_99", entry)
        val parsed = VideoMemoryStore.parseAll(json)
        assertEquals(1, parsed.size)
        val restored = parsed["video_99"]
        assertNotNull(restored)
        assertEquals(1.5f, restored!!.speed, 0.001f)
        assertEquals("aud_2", restored.audioTrackId)
        assertEquals("bn", restored.audioLanguage)

        val clearedJson = VideoMemoryStore.upsert(json, "video_99", VideoMemoryEntry())
        assertTrue(VideoMemoryStore.parseAll(clearedJson).isEmpty())
    }

    @Test
    fun subtitleSyncHelper_clampsFormatsAndClassifiesDecoderErrors() {
        assertEquals(-30_000L, SubtitleSyncHelper.clampDelayMs(-90_000L))
        assertEquals(30_000L, SubtitleSyncHelper.clampDelayMs(90_000L))
        assertEquals(1_500L, SubtitleSyncHelper.clampDelayMs(1_500L))

        assertEquals("+0.0s", SubtitleSyncHelper.formatDelaySeconds(0L))
        assertEquals("+0.5s", SubtitleSyncHelper.formatDelaySeconds(500L))
        assertEquals("-1.2s", SubtitleSyncHelper.formatDelaySeconds(-1_200L))

        assertTrue(SubtitleSyncHelper.isDecoderPlaybackError(PlaybackException.ERROR_CODE_DECODER_INIT_FAILED))
        assertTrue(SubtitleSyncHelper.isDecoderPlaybackError(PlaybackException.ERROR_CODE_DECODING_FAILED))
        assertFalse(SubtitleSyncHelper.isDecoderPlaybackError(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED))
    }

    @Test
    fun all13Locales_haveFullParityAndHighTranslationCoverage() {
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
        assertTrue("Expected >= 220 EN keys, got ${en.size}", en.size >= 220)

        val nonEnDirs = listOf(
            "values-bn", "values-hi", "values-ar", "values-es",
            "values-fr", "values-pt", "values-de", "values-ru",
            "values-ja", "values-ko", "values-zh", "values-in"
        )
        nonEnDirs.forEach { dir ->
            val localized = loadStrings(File(resDir, "$dir/strings.xml"))
            assertEquals("Key parity mismatch in $dir", en.keys, localized.keys)
            val sameCount = en.keys.count { localized[it] == en[it] }
            assertTrue("Too many English strings in $dir: $sameCount/${en.size}", sameCount <= 20)
        }
    }
}
