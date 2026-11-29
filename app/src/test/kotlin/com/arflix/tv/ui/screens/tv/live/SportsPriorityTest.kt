package com.arflix.tv.ui.screens.tv.live

import com.arflix.tv.data.model.IptvChannel
import com.arflix.tv.data.model.IptvProgram
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class SportsPriorityTest {
    private val now = 1_800_000_000_000L
    private val channel = IptvChannel("provider:1", "Sport One", "https://example.com/live.m3u8", "Sport")
    private fun event(id: String, sport: GuideSport, prominence: Int = 0) = SportsGuideEvent(id, "North vs South $id", sport,
        IptvProgram("North vs South", startUtcMillis = now + 3_600_000L, endUtcMillis = now + 10_800_000L), listOf(channel),
        prominence = prominence)

    @Test fun newSportsAreDetected() {
        assertEquals(GuideSport.MOTOGP, GuideSport.fromText("MotoGP Grand Prix"))
        assertEquals(GuideSport.MMA, GuideSport.fromText("Glory Kickboxing"))
        assertEquals(GuideSport.RUGBY, GuideSport.fromText("Top 14: Toulouse - Racing"))
    }

    @Test fun upcomingFollowsSportPriorityThenHidesSports() {
        val events = listOf(event("nhl", GuideSport.HOCKEY, prominence = 9), event("golf", GuideSport.GOLF),
            event("tennis", GuideSport.TENNIS, prominence = 9), event("ufc", GuideSport.MMA), event("foot", GuideSport.FOOTBALL))
        val upcoming = sportsGuideRows(events, now).single { it.id == "upcoming" }
        assertEquals(listOf("foot", "ufc", "golf", "nhl", "tennis"), upcoming.events.map { it.id })
        val rows = sportsPresentationRows(events, now, emptySet(), hiddenSports = setOf(GuideSport.FOOTBALL))
        assertFalse(rows.any { row -> row.events.any { it.sport == GuideSport.FOOTBALL } })
    }
}
