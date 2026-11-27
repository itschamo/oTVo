package com.arflix.tv.data.repository

import com.arflix.tv.data.model.IptvChannel
import com.arflix.tv.data.model.IptvProgram
import java.text.Normalizer
import java.util.Locale

/** A past programme that can be replayed, on the channel it airs on. */
data class IptvReplayHit(val channel: IptvChannel, val program: IptvProgram)

/** A live channel found by name or by the programme it airs now. */
data class IptvLiveHit(val channel: IptvChannel, val now: IptvProgram?)

/**
 * Global search rules for IPTV results: prefer the FHD variant of a channel and keep one
 * entry per channel / per replayed programme. Pure, so it is unit tested.
 */
internal object IptvSearchRules {
    private val QUALITY_TOKENS = Regex(
        """(?i)(?<![a-z0-9])(fhd|uhd|4k|hd|sd|hevc|h\.?26[45]|x26[45]|2160p?|1080[pi]?|720p?|576p?|480p?|50\s?fps|60\s?fps|hdr|raw|backup)(?![a-z0-9])"""
    )
    private val BRACKETS = Regex("""[\[({][^\])}]*[\])}]""")
    private val NON_ALNUM = Regex("""[^a-z0-9]+""")
    private val ACCENTS = Regex("""\p{Mn}+""")

    private fun fold(value: String): String =
        ACCENTS.replace(Normalizer.normalize(value, Normalizer.Form.NFD), "").lowercase(Locale.ROOT)

    /** "FR: TF1 FHD (1080p)" and "FR | TF1 HD" → "frtf1": the channel without its quality. */
    fun channelBaseKey(name: String): String {
        val folded = fold(name)
        // Brackets only go when they hold a quality marker; "(Belgique)" names another channel.
        val noQualityBrackets = BRACKETS.replace(folded) { m -> if (QUALITY_TOKENS.containsMatchIn(m.value)) " " else m.value }
        return NON_ALNUM.replace(QUALITY_TOKENS.replace(noQualityBrackets, " "), "")
    }

    /** Lower is better: FHD first, then 4K, HD, unknown, SD. */
    fun qualityRank(channel: IptvChannel): Int {
        val label = channel.qualityLabel?.uppercase(Locale.ROOT)
            ?: "${channel.name} ${channel.rawTitle}".uppercase(Locale.ROOT)
        return when {
            "FHD" in label || "1080" in label -> 0
            "4K" in label || "UHD" in label || "2160" in label -> 1
            Regex("""(?<![A-Z])HD(?![A-Z])""").containsMatchIn(label) || "720" in label -> 2
            Regex("""(?<![A-Z])SD(?![A-Z])""").containsMatchIn(label) || "576" in label || "480" in label -> 4
            else -> 3
        }
    }

    /** One hit per channel (its best-quality variant), in first-seen order, at most [limit]. */
    fun bestVariants(hits: List<IptvLiveHit>, limit: Int): List<IptvLiveHit> {
        val best = LinkedHashMap<String, IptvLiveHit>()
        for (hit in hits) {
            val key = channelBaseKey(hit.channel.name).ifEmpty { hit.channel.id }
            val kept = best[key]
            if (kept == null || qualityRank(hit.channel) < qualityRank(kept.channel)) {
                // Keep a now-programme found on another variant: it is the same channel.
                best[key] = if (hit.now == null && kept?.now != null) hit.copy(now = kept.now) else hit
            }
        }
        return best.values.take(limit)
    }

    /** One hit per programme (same title, same start minute), on its best-quality channel. */
    fun dedupReplays(hits: List<IptvReplayHit>, limit: Int): List<IptvReplayHit> {
        val best = LinkedHashMap<String, IptvReplayHit>()
        for (hit in hits) {
            val key = "${NON_ALNUM.replace(fold(hit.program.title), "")}|${hit.program.startUtcMillis / 60_000L}"
            val kept = best[key]
            if (kept == null || qualityRank(hit.channel) < qualityRank(kept.channel)) best[key] = hit
        }
        return best.values.take(limit)
    }
}
