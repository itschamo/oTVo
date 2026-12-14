package com.arflix.tv.ui.screens.search

import com.arflix.tv.data.model.IptvChannel
import com.arflix.tv.data.model.SportsBroadcaster
import com.arflix.tv.ui.screens.tv.live.SportsBroadcasterIndex
import com.arflix.tv.ui.screens.tv.live.SportsBroadcasterIndexKey
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SportsSearchChannelTest {
    private fun channel(id: String, name: String, group: String = "FR | Sport") = IptvChannel(id, name, "http://x/$id", group)

    private fun index(channels: List<IptvChannel>, hidden: Set<String> = emptySet()) =
        SportsBroadcasterIndex.build(SportsBroadcasterIndexKey(null, "all", 0L, hidden)) { visitor ->
            channels.forEach { visitor(it.id, it.name, it.group) }
        }

    private fun find(broadcaster: String, channels: List<IptvChannel>, hidden: Set<String> = emptySet()) =
        sportsSearchChannel(listOf(SportsBroadcaster(broadcaster, "France", 0L)), index(channels, hidden)) { ids ->
            ids.mapNotNull { id -> channels.firstOrNull { it.id == id } }
        }

    @Test fun exactProviderLabelMatches() {
        assertThat(find("Canal+", listOf(channel("1", "|FR| CANAL+ FHD")))?.id).isEqualTo("1")
    }

    @Test fun neverANearbyChannelOrAFuzzyGuess() {
        // The old fuzzy lookup took "Canal+ Sport 360" for "Canal+" and "beIN Sports 2" for "beIN Sports 1".
        assertThat(find("Canal+", listOf(channel("1", "|FR| CANAL+ SPORT 360 HD")))).isNull()
        assertThat(find("beIN Sports 1", listOf(channel("2", "|FR| BEIN SPORTS 2 HD")))).isNull()
    }

    @Test fun adultAndHiddenChannelsAreSkipped() {
        assertThat(find("Canal+", listOf(channel("1", "|FR| CANAL+ FHD", group = "XXX Adult")))).isNull()
        assertThat(find("Canal+", listOf(channel("1", "|FR| CANAL+ FHD", group = "Hidden")), hidden = setOf("Hidden"))).isNull()
    }

    @Test fun laterBroadcasterIsUsedWhenTheFirstIsMissing() {
        val list = listOf(channel("3", "FR: France 2 HD"))
        val hit = sportsSearchChannel(
            listOf(SportsBroadcaster("Canal+", "France", 0L), SportsBroadcaster("France 2", "France", 0L)), index(list)
        ) { ids -> list.filter { it.id in ids } }
        assertThat(hit?.id).isEqualTo("3")
    }
}
