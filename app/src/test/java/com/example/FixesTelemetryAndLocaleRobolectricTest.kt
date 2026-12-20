package com.example

import android.content.Context
import android.content.res.Configuration
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.example.player.StatsTelemetryFormatter
import com.example.player.VideoFilterSpec
import com.example.utils.LocaleHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FixesTelemetryAndLocaleRobolectricTest {

    @Test
    fun statsTelemetryFormatter_formatsBitratesAccurately() {
        assertEquals("—", StatsTelemetryFormatter.formatBitrate(0))
        assertEquals("—", StatsTelemetryFormatter.formatBitrate(-500))
        assertEquals("850 bps", StatsTelemetryFormatter.formatBitrate(850))
        assertEquals("192 kbps", StatsTelemetryFormatter.formatBitrate(192_000))
        assertEquals("4.50 Mbps", StatsTelemetryFormatter.formatBitrate(4_500_000))
    }

    @Test
    fun statsTelemetryFormatter_computesContainerBitrate() {
        assertEquals(0, StatsTelemetryFormatter.computeContainerBitrateBps(0L, 10_000L))
        assertEquals(0, StatsTelemetryFormatter.computeContainerBitrateBps(10_000L, 0L))
        val bps = StatsTelemetryFormatter.computeContainerBitrateBps(10_000_000L, 10_000L)
        assertEquals(8_000_000, bps)
    }

    @Test
    fun statsTelemetryFormatter_resolvesInputBitratePrecedence() {
        assertEquals(
            5_000_000,
            StatsTelemetryFormatter.resolveInputBitrateBps(
                videoBitrateBps = 2_000_000,
                audioBitrateBps = 192_000,
                demuxBitrateBps = 5_000_000,
                containerBitrateBps = 3_000_000
            )
        )
        assertEquals(
            2_192_000,
            StatsTelemetryFormatter.resolveInputBitrateBps(
                videoBitrateBps = 2_000_000,
                audioBitrateBps = 192_000,
                demuxBitrateBps = 0,
                containerBitrateBps = 3_000_000
            )
        )
        assertEquals(
            3_000_000,
            StatsTelemetryFormatter.resolveInputBitrateBps(
                videoBitrateBps = 0,
                audioBitrateBps = 0,
                demuxBitrateBps = 0,
                containerBitrateBps = 3_000_000
            )
        )
        assertEquals(0, StatsTelemetryFormatter.resolveInputBitrateBps(0, 0, 0, 0))
    }

    @Test
    fun videoFilterSpec_neutralAndColorMatrixTransitions() {
        assertTrue(VideoFilterSpec.DEFAULT.isNeutral)
        assertFalse(VideoFilterSpec.CINEMA.isNeutral)
        assertFalse(VideoFilterSpec.VIVID.isNeutral)
        assertFalse(VideoFilterSpec.WARM.isNeutral)
        assertFalse(VideoFilterSpec.COOL.isNeutral)

        val custom = VideoFilterSpec(
            presetName = "Custom",
            brightness = 0.2f,
            contrast = 1.4f,
            saturation = 1.5f,
            warmth = 0.25f
        )
        assertFalse(custom.isNeutral)
        assertEquals(20, custom.toColorMatrixArray().size)

        val clampedHigh = VideoFilterSpec("Custom", brightness = 5f, contrast = 5f, saturation = 5f, warmth = 5f)
        val clampedExact = VideoFilterSpec("Custom", brightness = 0.35f, contrast = 1.6f, saturation = 1.8f, warmth = 0.3f)
        assertTrue(clampedHigh.toColorMatrixArray().contentEquals(clampedExact.toColorMatrixArray()))
    }

    @Test
    fun localeHelper_persistsAndReadsSupportedLanguages() {
        val context: Context = ApplicationProvider.getApplicationContext()
        LocaleHelper.persistLanguageCode(context, "bn")
        assertEquals("bn", LocaleHelper.readPersistedLanguageCode(context))

        LocaleHelper.persistLanguageCode(context, "unsupported_xx")
        assertEquals("en", LocaleHelper.readPersistedLanguageCode(context))

        LocaleHelper.persistLanguageCode(context, "zh")
        assertEquals("zh", LocaleHelper.readPersistedLanguageCode(context))
    }

    @Test
    fun localeHelper_buildLocalizedConfigurationHandlesRtlAndScripts() {
        val baseConfig = Configuration()

        val bnConfig = LocaleHelper.buildLocalizedConfiguration(baseConfig, "bn")
        assertEquals("bn", bnConfig.locales[0].language)
        assertEquals(View.LAYOUT_DIRECTION_LTR, bnConfig.layoutDirection)

        val arConfig = LocaleHelper.buildLocalizedConfiguration(baseConfig, "ar")
        assertEquals("ar", arConfig.locales[0].language)
        assertEquals(View.LAYOUT_DIRECTION_RTL, arConfig.layoutDirection)

        val zhConfig = LocaleHelper.buildLocalizedConfiguration(baseConfig, "zh")
        assertEquals("zh", zhConfig.locales[0].language)
        assertEquals("CN", zhConfig.locales[0].country)

        val inConfig = LocaleHelper.buildLocalizedConfiguration(baseConfig, "in")
        assertTrue(inConfig.locales[0].language == "in" || inConfig.locales[0].language == "id")
    }

    @Test
    fun all13Languages_resolveKeyStringsAndHaveBanglaTranslations() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val keyIds = listOf(
            R.string.nav_home,
            R.string.nav_videos,
            R.string.nav_settings,
            R.string.settings_cat_appearance,
            R.string.settings_cat_player,
            R.string.settings_preferences_title,
            R.string.application_language,
            R.string.video_filters_color,
            R.string.stats_for_nerds,
            R.string.excluded_folders,
            R.string.backup_and_restore,
            R.string.network_streams,
            R.string.dual_subtitle_styling
        )

        val enCtx = LocaleHelper.applyLanguage(context, "en")
        val bnCtx = LocaleHelper.applyLanguage(context, "bn")

        LocaleHelper.supportedLanguages.forEach { option ->
            val localizedCtx = LocaleHelper.applyLanguage(context, option.code)
            keyIds.forEach { resId ->
                val value = localizedCtx.getString(resId)
                assertTrue("Blank string for ${option.code} resId=$resId", value.isNotBlank())
            }
        }

        assertNotEquals(enCtx.getString(R.string.nav_home), bnCtx.getString(R.string.nav_home))
        assertNotEquals(enCtx.getString(R.string.settings_title), bnCtx.getString(R.string.settings_title))
        assertNotEquals(enCtx.getString(R.string.video_filters_color), bnCtx.getString(R.string.video_filters_color))
        assertNotEquals(enCtx.getString(R.string.stats_for_nerds), bnCtx.getString(R.string.stats_for_nerds))
        assertNotEquals(enCtx.getString(R.string.application_language), bnCtx.getString(R.string.application_language))
    }

    @Test
    fun all13StringResourceXmlFiles_haveExactKeyParity() {
        val resDir = File("src/main/res").takeIf { it.exists() }
            ?: File("app/src/main/res")
        assertTrue("Expected res directory at ${resDir.absolutePath}", resDir.exists())

        val qualifierDirs = listOf(
            "values", "values-bn", "values-hi", "values-ar", "values-es",
            "values-fr", "values-pt", "values-de", "values-ru", "values-ja",
            "values-ko", "values-zh", "values-in"
        )
        val factory = DocumentBuilderFactory.newInstance()

        fun extractKeys(file: File): Set<String> {
            val doc = factory.newDocumentBuilder().parse(file)
            val nodes = doc.getElementsByTagName("string")
            val keys = mutableSetOf<String>()
            for (i in 0 until nodes.length) {
                val name = nodes.item(i).attributes?.getNamedItem("name")?.nodeValue
                if (!name.isNullOrBlank()) keys.add(name)
            }
            return keys
        }

        val baselineFile = File(resDir, "values/strings.xml")
        assertTrue(baselineFile.exists())
        val baselineKeys = extractKeys(baselineFile)
        assertTrue("Expected >= 200 string keys, found ${baselineKeys.size}", baselineKeys.size >= 200)

        qualifierDirs.drop(1).forEach { dir ->
            val file = File(resDir, "$dir/strings.xml")
            assertTrue("Missing $dir/strings.xml", file.exists())
            val keys = extractKeys(file)
            val missing = baselineKeys - keys
            val extra = keys - baselineKeys
            assertTrue("Missing keys in $dir: $missing", missing.isEmpty())
            assertTrue("Extra keys in $dir: $extra", extra.isEmpty())
        }
    }
}
