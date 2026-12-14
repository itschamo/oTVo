package com.arflix.tv.ui.screens.tv.live

import com.arflix.tv.data.model.IptvChannel
import com.arflix.tv.data.model.SportsBroadcaster
import com.arflix.tv.data.model.SportsEventArtwork
import com.arflix.tv.data.model.SportsFixture
import com.arflix.tv.data.repository.OtvoSportApi
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ApiSportsCatalogueTest {
    private val start = 1_800_000_000_000L

    private fun channel(id: String, name: String) = IptvChannel(id, name, streamUrl = "https://example.invalid/$id", group = "|FR| SPORTS")

    private fun api(title: String, vararg channels: String, status: String = "scheduled", source: String = OtvoSportApi.SOURCE,
        id: String = "${OtvoSportApi.FIXTURE_PREFIX}$start:$title") = SportsEventArtwork(
        title, "https://otvo-sport-api.onrender.com/thumbs/a.png", listOf("Football"), start, source = source,
        fixture = SportsFixture(id = id, league = "Ligue 1", qualifier = null, venue = null, round = null, status = status,
            observedAt = start, homeScore = null, awayScore = null, broadcasters = channels.map { SportsBroadcaster(it, "France", start) }))

    private val list = listOf(
        channel("c1", "|FR| CANAL+ FHD"), channel("c2", "|FR| CANAL+ LIVE 1 HD"), channel("c3", "FR: CANAL+ SPORT 360"),
        channel("c4", "|UK| SKY SPORTS MAIN EVENT"),
    )

    @Test fun broadcastersAreMatchedToTheIptvListByNormalizedName() {
        val event = buildApiSportsCatalogue(listOf(api("PSG – OM", "Canal+", "Canal+ Live 1")), list).single()
        assertThat(event.channels.map { it.id }).containsExactly("c1", "c2")
        assertThat(event.programme.startUtcMillis).isEqualTo(start)
        assertThat(event.artwork).isEqualTo("https://otvo-sport-api.onrender.com/thumbs/a.png")
        assertThat(event.isOnAir(start + 60_000L)).isTrue()
        assertThat(event.availableChannels(start + 60_000L).map { it.id }).containsExactly("c1", "c2")
    }

    @Test fun anEventWithoutAnyListedChannelStaysVisible() {
        val event = buildApiSportsCatalogue(listOf(api("Lens – Lille", "beIN SPORTS 1")), list).single()
        assertThat(event.channels).isEmpty()
        assertThat(event.isVisibleSportsResult(start - 3600_000L)).isTrue()
    }

    @Test fun onlyApiListingsBecomeEvents() {
        val events = buildApiSportsCatalogue(listOf(
            api("Arsenal – Chelsea", "Canal+", source = "ESPN", id = "espn:soccer:1"),
            api("Nantes – Rennes", "Canal+", status = "finished"),
            api("PSG – OM", "Canal+"), api("PSG – OM", "Canal+"),
        ), list)
        assertThat(events.map { it.title }).containsExactly("PSG – OM")
    }
}
