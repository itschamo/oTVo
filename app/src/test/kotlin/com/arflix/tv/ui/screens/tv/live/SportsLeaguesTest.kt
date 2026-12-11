package com.arflix.tv.ui.screens.tv.live

import com.arflix.tv.data.model.IptvChannel
import com.arflix.tv.data.model.IptvProgram
import com.arflix.tv.data.repository.EspnScoreboardSource
import com.arflix.tv.ui.screens.setup.remoteSetupPlaylist
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.*
import org.junit.Test

class SportsLeaguesTest {
    private val zone = ZoneId.of("Europe/Paris")
    private val now = ZonedDateTime.of(2026, 12, 3, 12, 0, 0, 0, zone).toInstant().toEpochMilli()
    private val channel = IptvChannel("c:1", "Canal+ Sport", streamUrl = "https://example.invalid/c", group = "Sport")

    private fun event(id: String, title: String, sport: GuideSport, hoursFromNow: Long) = SportsGuideEvent(id, title, sport,
        IptvProgram(title, startUtcMillis = now + hoursFromNow * 3_600_000, endUtcMillis = now + hoursFromNow * 3_600_000 + 7_200_000),
        listOf(channel))

    @Test fun pickedChampionshipsAllShowAndOthersOfThatSportDoNot() {
        val picked = setOf("RUGBY|Top 14", "RUGBY|Pro D2")
        assertTrue(sportsLeagueAllowed(event("a", "Top 14: Toulouse vs Racing", GuideSport.RUGBY, 2), picked))
        assertTrue(sportsLeagueAllowed(event("b", "Pro D2 - Oyonnax vs Agen", GuideSport.RUGBY, 2), picked))
        assertFalse(sportsLeagueAllowed(event("c", "Premiership: Bath vs Saracens", GuideSport.RUGBY, 2), picked))
        // Another sport with nothing picked keeps everything.
        assertTrue(sportsLeagueAllowed(event("d", "Ligue 1: PSG vs OM", GuideSport.FOOTBALL, 2), picked))
        // "Top 140" is not Top 14.
        assertFalse(sportsLeagueAllowed(event("e", "Top 140 tries", GuideSport.RUGBY, 2), picked))
    }

    @Test fun calendarGroupsLiveThenOneRowPerDayInStartOrder() {
        val labels = SportsCalendarLabels("Live", "Today", "Tomorrow")
        val rows = sportsCalendarRows(listOf(
            event("live", "Live game", GuideSport.FOOTBALL, -1),
            event("late", "Late today", GuideSport.FOOTBALL, 6),
            event("soon", "Soon today", GuideSport.RUGBY, 2),
            event("tmr", "Tomorrow game", GuideSport.FOOTBALL, 26),
            event("hidden", "Hidden tennis", GuideSport.TENNIS, 3),
            event("far", "Too far", GuideSport.FOOTBALL, 24 * 9),
        ), now, hidden = setOf(GuideSport.TENNIS), labels = labels, zone = zone)
        assertEquals(listOf("Live", "Today", "Tomorrow"), rows.map { it.title })
        assertEquals(listOf("soon", "late"), rows[1].events.map { it.id })
    }

    @Test fun espnScoreboardBecomesFixturesAndKnownMatchesAreNotDuplicated() {
        val league = EspnScoreboardSource.LEAGUES.first { it.name == "Top 14" }
        val body = """{"events":[{"id":"123","date":"2026-12-05T14:00Z","status":{"type":{"state":"pre","name":"STATUS_SCHEDULED"}},
            "competitions":[{"competitors":[
              {"homeAway":"home","score":"0","team":{"displayName":"Toulouse","logo":"https://a.espncdn.com/t.png"}},
              {"homeAway":"away","score":"0","team":{"displayName":"Racing 92","logo":"https://a.espncdn.com/r.png"}}]}]},
            {"id":"bad","date":"2026-12-05T14:00Z"}]}"""
        val parsed = EspnScoreboardSource.parseEspnScoreboard(body, league, 1L)
        assertEquals(1, parsed.size)
        assertEquals("Toulouse vs Racing 92", parsed[0].title)
        assertEquals("espn:rugby:123", parsed[0].fixture?.id)
        assertEquals("Top 14", parsed[0].fixture?.league)
        assertNull(parsed[0].fixture?.homeScore)
        assertEquals(parsed, EspnScoreboardSource.merge(emptyList(), parsed))
        assertEquals(parsed, EspnScoreboardSource.merge(parsed, parsed))
    }

    @Test fun espnEventWithoutTeamsKeepsItsOwnName() {
        val league = EspnScoreboardSource.LEAGUES.first { it.path == "racing/f1" }
        val body = """{"events":[{"id":"9","name":"Abu Dhabi Grand Prix","date":"2026-12-06T13:00Z","status":{"type":{"state":"pre"}},
            "competitions":[{"competitors":[{"team":{"displayName":"Max Verstappen"}}]}]}]}"""
        val parsed = EspnScoreboardSource.parseEspnScoreboard(body, league, 1L)
        assertEquals(listOf("Abu Dhabi Grand Prix"), parsed.map { it.title })
        assertNull(parsed[0].homeTeam)
        assertNull(parsed[0].homeBadge)
        assertEquals(GuideSport.F1.name, com.arflix.tv.data.repository.SportsSelection.sportOf(league.genre, league.name))
    }

    @Test fun remoteSetupBuildsXtreamAndM3uSourcesLikeTheManualForm() {
        val xtream = remoteSetupPlaylist(listOf("", "http://host:8080", "me", "pw", ""), "My IPTV", id = "x")!!
        assertEquals("My IPTV", xtream.name)
        assertEquals("http://host:8080 me pw", xtream.m3uUrl)
        assertEquals("http://host:8080 me pw", xtream.epgUrl)
        val m3u = remoteSetupPlaylist(listOf("List", "https://h/list.m3u", "", "", "https://h/a.xml\nhttps://h/b.xml"), "My IPTV", id = "m")!!
        assertEquals("https://h/list.m3u", m3u.m3uUrl)
        assertEquals(listOf("https://h/a.xml", "https://h/b.xml"), m3u.epgUrls)
        assertNull(remoteSetupPlaylist(listOf("x", "not a url", "", "", ""), "My IPTV"))
    }
}
