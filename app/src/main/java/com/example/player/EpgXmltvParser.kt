package com.example.player

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.StringReader
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

data class ParsedEpgProgramme(
    val channelId: String,
    val title: String,
    val description: String = "",
    val startMs: Long,
    val stopMs: Long
)

data class ParsedEpgGuide(
    val channelNamesById: Map<String, String>,
    val programmes: List<ParsedEpgProgramme>
)

/**
 * Memory-friendly streaming XMLTV parser for basic Now/Next IPTV program guides.
 */
object EpgXmltvParser {

    fun parseXmltv(
        xmlContent: String,
        maxProgrammes: Int = 4_000,
        windowStartMs: Long = Long.MIN_VALUE,
        windowEndMs: Long = Long.MAX_VALUE
    ): ParsedEpgGuide {
        if (xmlContent.isBlank()) {
            return ParsedEpgGuide(emptyMap(), emptyList())
        }
        val channelNames = LinkedHashMap<String, String>()
        val programmes = ArrayList<ParsedEpgProgramme>()

        runCatching {
            val parser = Xml.newPullParser()
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            parser.setInput(StringReader(xmlContent.removePrefix("\uFEFF")))

            var eventType = parser.eventType
            var inChannel = false
            var inProgramme = false
            var currentChannelId = ""
            var currentChannelName = ""

            var progChannel = ""
            var progStart = 0L
            var progStop = 0L
            var progTitle = ""
            var progDesc = ""

            while (eventType != XmlPullParser.END_DOCUMENT && programmes.size < maxProgrammes) {
                when (eventType) {
                    XmlPullParser.START_TAG -> {
                        when (parser.name.lowercase(Locale.ROOT)) {
                            "channel" -> {
                                inChannel = true
                                currentChannelId = parser.getAttributeValue(null, "id").orEmpty().trim()
                                currentChannelName = ""
                            }
                            "display-name" -> if (inChannel) {
                                val text = safeNextText(parser).trim()
                                if (currentChannelName.isEmpty() && text.isNotEmpty()) {
                                    currentChannelName = text
                                }
                            }
                            "programme" -> {
                                inProgramme = true
                                progChannel = parser.getAttributeValue(null, "channel").orEmpty().trim()
                                progStart = parseXmltvDateMs(parser.getAttributeValue(null, "start"))
                                progStop = parseXmltvDateMs(parser.getAttributeValue(null, "stop"))
                                progTitle = ""
                                progDesc = ""
                            }
                            "title" -> if (inProgramme && progTitle.isEmpty()) {
                                progTitle = safeNextText(parser).trim()
                            }
                            "desc" -> if (inProgramme && progDesc.isEmpty()) {
                                progDesc = safeNextText(parser).trim()
                            }
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        when (parser.name.lowercase(Locale.ROOT)) {
                            "channel" -> {
                                if (inChannel && currentChannelId.isNotEmpty() && currentChannelName.isNotEmpty()) {
                                    channelNames[currentChannelId] = currentChannelName
                                }
                                inChannel = false
                            }
                            "programme" -> {
                                if (inProgramme && progChannel.isNotEmpty() && progTitle.isNotEmpty() && progStop > progStart) {
                                    val overlapsWindow = progStop >= windowStartMs && progStart <= windowEndMs
                                    if (overlapsWindow) {
                                        programmes.add(
                                            ParsedEpgProgramme(
                                                channelId = progChannel,
                                                title = progTitle,
                                                description = progDesc,
                                                startMs = progStart,
                                                stopMs = progStop
                                            )
                                        )
                                    }
                                }
                                inProgramme = false
                            }
                        }
                    }
                }
                eventType = parser.next()
            }
        }
        return ParsedEpgGuide(channelNames, programmes)
    }

    private fun safeNextText(parser: XmlPullParser): String {
        return try {
            parser.nextText().orEmpty()
        } catch (_: Exception) {
            ""
        }
    }

    /**
     * Parses XMLTV timestamp like `20261219143000 +0600` or `20261219143000`.
     */
    fun parseXmltvDateMs(raw: String?): Long {
        if (raw.isNullOrBlank()) return 0L
        val trimmed = raw.trim()
        return runCatching {
            val parts = trimmed.split(Regex("""\s+"""))
            val digits = parts[0].take(14).padEnd(14, '0')
            val tzRaw = parts.getOrNull(1)
            val sdf = SimpleDateFormat("yyyyMMddHHmmss", Locale.US)
            sdf.timeZone = if (tzRaw != null && tzRaw.length >= 5 && (tzRaw.startsWith("+") || tzRaw.startsWith("-"))) {
                TimeZone.getTimeZone("GMT${tzRaw.take(3)}:${tzRaw.substring(3, 5)}")
            } else {
                TimeZone.getTimeZone("UTC")
            }
            sdf.parse(digits)?.time ?: 0L
        }.getOrDefault(0L)
    }

    fun findNowAndNext(
        programmes: List<ParsedEpgProgramme>,
        nowMs: Long
    ): Pair<ParsedEpgProgramme?, ParsedEpgProgramme?> {
        val sorted = programmes.sortedBy { it.startMs }
        val nowProg = sorted.firstOrNull { nowMs in it.startMs until it.stopMs }
        val nextProg = sorted.firstOrNull { it.startMs >= (nowProg?.stopMs ?: nowMs) }
        return nowProg to nextProg
    }
}
