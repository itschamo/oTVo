package com.arflix.tv.ui.screens.tv.live

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SportsDbArtworkTest {
    @Test fun labelsLoseProviderQualityAndLanguageTags() {
        assertThat(SportsDbArtwork.cleanQuery("|FR| Ligue 1: PSG vs OM FHD")).isEqualTo("PSG vs OM")
        assertThat(SportsDbArtwork.cleanQuery("Ligue 1: PSG vs OM 21:00")).isEqualTo("PSG vs OM")
        assertThat(SportsDbArtwork.cleanQuery("Real Madrid - Barcelona (EN) 4K")).isEqualTo("Real Madrid - Barcelona")
        assertThat(SportsDbArtwork.cleanQuery("US Open Tennis FR")).isEqualTo("US Open Tennis")
    }

    @Test fun teamsSplitOnEverySeparator() {
        assertThat(SportsDbArtwork.splitTeams("PSG vs OM")).isEqualTo("PSG" to "OM")
        assertThat(SportsDbArtwork.splitTeams("Paris Saint-Germain - Lyon")).isEqualTo("Paris Saint-Germain" to "Lyon")
        assertThat(SportsDbArtwork.splitTeams("Arsenal / Chelsea")).isEqualTo("Arsenal" to "Chelsea")
        // US style "Away @ Home".
        assertThat(SportsDbArtwork.splitTeams(SportsDbArtwork.cleanQuery("FR: Lakers @ Celtics 20:30 HD"))).isEqualTo("Celtics" to "Lakers")
        assertThat(SportsDbArtwork.splitTeams("Tour de France")).isNull()
    }

    @Test fun genericProgrammesFindTheirLeagueButNeverAnotherSports() {
        assertThat(SportsDbArtwork.leagueFor("Rugby : Champions Cup")?.id).isEqualTo("4550")
        assertThat(SportsDbArtwork.leagueFor("|FR| Formule 1 : Grand Prix d'Abu Dhabi")?.name).isEqualTo("Formula 1")
        assertThat(SportsDbArtwork.leagueFor("Football : Ligue des champions")?.name).isEqualTo("Ligue des champions")
        // Golf "Champions Cup" is not the rugby one.
        assertThat(SportsDbArtwork.leagueFor("Golf : Champions Cup")).isNull()
        assertThat(SportsDbArtwork.leagueFor("Journal du soir")).isNull()
    }

    @Test fun leagueFeedsGiveMatchupsOrEventNamesWithUtcStarts() {
        val body = """{"events":[
            {"idEvent":"1","strEvent":"Glasgow vs Section Paloise","strHomeTeam":"Glasgow","strAwayTeam":"Section Paloise",
             "strTimestamp":"2026-12-11T20:00:00","strThumb":"https://r2.thesportsdb.com/t.jpg","strStatus":"Not Started"},
            {"idEvent":"2","strEvent":"Abu Dhabi Grand Prix","strHomeTeam":null,"dateEvent":"2026-12-06","strTime":"13:00:00","strStatus":"Match Finished"},
            {"idEvent":"3","strEvent":"No time","dateEvent":"2026-12-07"}]}"""
        val events = SportsDbArtwork.parseLeagueEvents(body)
        assertThat(events.map { it.title }).containsExactly("Glasgow vs Section Paloise", "Abu Dhabi Grand Prix").inOrder()
        assertThat(events[0].startMs).isEqualTo(java.time.Instant.parse("2026-12-11T20:00:00Z").toEpochMilli())
        assertThat(events[0].image).isEqualTo("https://r2.thesportsdb.com/t.jpg")
        assertThat(events[1].status).isEqualTo("finished")
        assertThat(SportsDbArtwork.parseLeagueEvents("{\"events\":null}")).isEmpty()
    }

    @Test fun feedsKeepTheirRoundAndSurviveTheCompactDiskForm() {
        val body = """{"events":[{"idEvent":"7","strHomeTeam":"Auxerre","strAwayTeam":"Toulouse","strTimestamp":"2026-12-11T19:45:00",
            "intRound":"14","strSeason":"2026-2027","strHomeTeamBadge":"https://r2.thesportsdb.com/a.png","strAwayTeamBadge":"https://r2.thesportsdb.com/t.png"}]}"""
        val events = SportsDbArtwork.parseLeagueEvents(body)
        assertThat(events.single().round).isEqualTo("14")
        assertThat(events.single().season).isEqualTo("2026-2027")
        assertThat(SportsDbArtwork.decodeEvents(SportsDbArtwork.encodeEvents(events))).isEqualTo(events)
        assertThat(SportsDbArtwork.decodeEvents("")).isEmpty()
    }
}
