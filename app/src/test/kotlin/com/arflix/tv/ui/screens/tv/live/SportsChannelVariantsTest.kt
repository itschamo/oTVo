package com.arflix.tv.ui.screens.tv.live

import com.arflix.tv.data.model.IptvChannel
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SportsChannelVariantsTest {
    private fun channel(id: String, name: String) =
        IptvChannel(id = id, name = name, group = "|FR| SPORTS", streamUrl = "https://example.invalid/$id")

    @Test fun qualityCopiesOfOneChannelAreOneEntryBestFirst() {
        val sd = channel("list_1:1", "|FR| CANAL+ SPORT SD")
        val fhd = channel("list_1:2", "|FR| CANAL+ SPORT FHD")
        val hd = channel("list_1:3", "|FR| CANAL+ SPORT HD")
        val bein1 = channel("list_1:4", "|FR| BEIN SPORTS 1 HD")
        val bein2 = channel("list_1:5", "|FR| BEIN SPORTS 2 HD")

        val groups = sportsChannelVariants(listOf(sd, bein1, fhd, hd, bein2))

        assertThat(groups.map { it.first() }).containsExactly(fhd, bein1, bein2).inOrder()
        assertThat(groups.first()).containsExactly(fhd, hd, sd).inOrder()
    }

    @Test fun confirmedCopyPlaysBeforeAPossibleOne() {
        val fhdPossible = channel("list_1:1", "CANAL+ FHD")
        val hdConfirmed = channel("list_1:2", "CANAL+ HD")
        assertThat(sportsChannelVariants(listOf(hdConfirmed, fhdPossible), possibleIds = setOf(fhdPossible.id)).single().first())
            .isEqualTo(hdConfirmed)
    }

    @Test fun sameNameInTwoPlaylistsStaysTwoEntries() {
        assertThat(sportsChannelVariants(listOf(channel("list_1:1", "CANAL+ HD"), channel("list_2:1", "CANAL+ HD")))).hasSize(2)
    }
}
