package com.arflix.tv.data.repository

import com.arflix.tv.data.model.IptvChannel
import com.arflix.tv.data.model.IptvProgram
import org.junit.Assert.assertEquals
import org.junit.Test

class IptvSearchRulesTest {
    private fun ch(id: String, name: String, quality: String? = null) =
        IptvChannel(id = id, name = name, streamUrl = "http://x/$id", group = "FR", qualityLabel = quality)

    @Test fun `quality variants share one key, other channels do not`() {
        assertEquals("frtf1", IptvSearchRules.channelBaseKey("FR: TF1 FHD (1080p)"))
        assertEquals("frtf1", IptvSearchRules.channelBaseKey("FR | TF1 HD"))
        assertEquals("frtf1", IptvSearchRules.channelBaseKey("FR TF1 HEVC"))
        assertEquals("frtf1belgique", IptvSearchRules.channelBaseKey("FR TF1 (Belgique)"))
        assertEquals("franceo", IptvSearchRules.channelBaseKey("France Ô SD"))
    }

    @Test fun `one entry per channel, the FHD variant wins`() {
        val hits = listOf(
            IptvLiveHit(ch("1", "TF1 SD"), null),
            IptvLiveHit(ch("2", "TF1 HD"), IptvProgram("JT", startUtcMillis = 0, endUtcMillis = 1)),
            IptvLiveHit(ch("3", "TF1 FHD"), null),
            IptvLiveHit(ch("4", "M6 HD"), null),
            IptvLiveHit(ch("5", "TF1 4K"), null),
        )
        val result = IptvSearchRules.bestVariants(hits, 30)
        assertEquals(listOf("3", "4"), result.map { it.channel.id })
        // The now-programme found on the HD variant stays with the kept FHD one.
        assertEquals("JT", result.first().now?.title)
        assertEquals(1, IptvSearchRules.bestVariants(hits, 1).size)
    }

    @Test fun `quality label wins over the name`() {
        assertEquals(0, IptvSearchRules.qualityRank(ch("1", "TF1", quality = "FHD")))
        assertEquals(3, IptvSearchRules.qualityRank(ch("2", "TF1")))
        assertEquals(4, IptvSearchRules.qualityRank(ch("3", "TF1 SD")))
    }

    @Test fun `a replayed programme is kept once, on its best channel`() {
        val start = 1_700_000_000_000L
        val show = IptvProgram("Le Journal", startUtcMillis = start, endUtcMillis = start + 1_800_000)
        val hits = listOf(
            IptvReplayHit(ch("1", "TF1 HD"), show),
            IptvReplayHit(ch("2", "TF1 FHD"), show.copy(title = "LE JOURNAL", startUtcMillis = start + 20_000)),
            IptvReplayHit(ch("3", "TF1 FHD"), show.copy(startUtcMillis = start + 86_400_000)),
        )
        val result = IptvSearchRules.dedupReplays(hits, 30)
        assertEquals(listOf("2", "3"), result.map { it.channel.id })
    }
}
