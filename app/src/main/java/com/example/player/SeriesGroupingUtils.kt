package com.example.player

import androidx.compose.runtime.Immutable
import com.example.data.database.entities.VideoEntity
import java.util.Locale

@Immutable
data class ParsedEpisodeInfo(
    val seriesKey: String,
    val displaySeriesName: String,
    val seasonNumber: Int?,
    val episodeNumber: Int?
)

@Immutable
data class VideoSeriesStack(
    val seriesKey: String,
    val displayTitle: String,
    val episodes: List<VideoEntity>
)

sealed interface LibraryDisplayEntry {
    val stableKey: String

    data class SingleVideo(val video: VideoEntity) : LibraryDisplayEntry {
        override val stableKey: String = "v_${video.id}"
    }

    data class EpisodeStack(val stack: VideoSeriesStack) : LibraryDisplayEntry {
        override val stableKey: String = "s_${stack.seriesKey}"
    }
}

object SeriesGroupingUtils {
    private val SEASON_EP_REGEX = Regex(
        """^(.*?)[\s._\-\(\[]*[sS](\d{1,2})[\s._\-]*[eE](\d{1,3})\b""",
        RegexOption.IGNORE_CASE
    )
    private val X_FORMAT_REGEX = Regex(
        """^(.*?)[\s._\-\(\[]+(\d{1,2})[xX](\d{1,3})\b"""
    )
    private val EPISODE_WORD_REGEX = Regex(
        """^(.*?)[\s._\-\(\[]*(?:episode|ep)[\s._\-]*(\d{1,3})\b""",
        RegexOption.IGNORE_CASE
    )
    private val PART_WORD_REGEX = Regex(
        """^(.*?)[\s._\-\(\[]*(?:part|pt)[\s._\-]*(\d{1,2})\b""",
        RegexOption.IGNORE_CASE
    )

    fun parseEpisodeInfo(rawTitle: String): ParsedEpisodeInfo? {
        val base = rawTitle.substringBeforeLast('.').trim()
        if (base.length < 4) return null

        val matchPair: Triple<String, Int?, Int?>? =
            SEASON_EP_REGEX.find(base)?.let {
                Triple(it.groupValues[1], it.groupValues[2].toIntOrNull(), it.groupValues[3].toIntOrNull())
            } ?: X_FORMAT_REGEX.find(base)?.let {
                Triple(it.groupValues[1], it.groupValues[2].toIntOrNull(), it.groupValues[3].toIntOrNull())
            } ?: EPISODE_WORD_REGEX.find(base)?.let {
                Triple(it.groupValues[1], 1, it.groupValues[2].toIntOrNull())
            } ?: PART_WORD_REGEX.find(base)?.let {
                Triple(it.groupValues[1], 1, it.groupValues[2].toIntOrNull())
            }

        val (rawPrefix, season, episode) = matchPair ?: return null
        val cleaned = rawPrefix
            .replace(Regex("""[._\-]+"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .trimEnd('-', ':', '(', '[')
            .trim()
        if (cleaned.length < 2) return null
        val key = cleaned.lowercase(Locale.ROOT)
        return ParsedEpisodeInfo(
            seriesKey = key,
            displaySeriesName = cleaned,
            seasonNumber = season,
            episodeNumber = episode
        )
    }

    /**
     * Groups videos that share a detected series prefix into stacks when 2+ episodes match.
     * Singletons remain standalone videos in their original order.
     */
    fun buildDisplayEntries(
        videos: List<VideoEntity>,
        groupingEnabled: Boolean
    ): List<LibraryDisplayEntry> {
        if (!groupingEnabled || videos.size < 2) {
            return videos.map { LibraryDisplayEntry.SingleVideo(it) }
        }

        val grouped = LinkedHashMap<String, MutableList<Pair<VideoEntity, ParsedEpisodeInfo>>>()
        val ungroupedInfo = HashMap<String, ParsedEpisodeInfo>()
        for (video in videos) {
            val info = parseEpisodeInfo(video.title.ifBlank { video.filename })
            if (info != null) {
                grouped.getOrPut(info.seriesKey) { mutableListOf() }.add(video to info)
                ungroupedInfo[video.id] = info
            }
        }

        val emittedStacks = mutableSetOf<String>()
        val result = ArrayList<LibraryDisplayEntry>(videos.size)
        for (video in videos) {
            val info = ungroupedInfo[video.id]
            val bucket = info?.let { grouped[it.seriesKey] }
            if (info != null && bucket != null && bucket.size >= 2) {
                if (emittedStacks.add(info.seriesKey)) {
                    val sortedEpisodes = bucket
                        .sortedWith(compareBy({ it.second.seasonNumber ?: 0 }, { it.second.episodeNumber ?: 0 }, { it.first.title }))
                        .map { it.first }
                    result.add(
                        LibraryDisplayEntry.EpisodeStack(
                            VideoSeriesStack(
                                seriesKey = info.seriesKey,
                                displayTitle = bucket.first().second.displaySeriesName,
                                episodes = sortedEpisodes
                            )
                        )
                    )
                }
            } else {
                result.add(LibraryDisplayEntry.SingleVideo(video))
            }
        }
        return result
    }
}
