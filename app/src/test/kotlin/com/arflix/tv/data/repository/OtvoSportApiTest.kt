package com.arflix.tv.data.repository

import com.arflix.tv.ui.screens.tv.live.GuideSport
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.ZonedDateTime
import java.time.ZoneId

class OtvoSportApiTest {
    private fun match(titre: String, type: String, direct: Boolean, isMatch: Boolean, chaine: String?, sport: String = "Foot",
        heure: String = "21:00", logos: String = "null") = """
        {"titre":"$titre","sport":"$sport","competition":"Ligue 1","date":"2026-12-13","heure_debut":"$heure",
         "chaine_tv":${chaine?.let { "\"$it\"" } ?: "null"},"chaines":[${chaine?.let { "\"$it\"" } ?: ""}],"type":"$type",
         "est_direct":$direct,"est_match":$isMatch,"logos":$logos,"thumb_url":"https://otvo-sport-api.onrender.com/thumbs/a.webp"}"""

    private val body = """{"matchs":[
        ${match("PSG – Paris FC", "direct", true, true, "beIN SPORTS 3",
            logos = """{"domicile":"https://x.test/psg.png","exterieur":"https://x.test/pfc.png"}""")},
        ${match("PSG – Paris FC", "direct", true, true, "Ligue 1+")},
        ${match("PSG – Paris FC", "rediffusion", false, true, "Ligue 1+", heure = "23:30")},
        ${match("Club Week-end", "emission", false, false, "Canal+ Sport 360")},
        ${match("Lens – Lille", "sans_tv", false, true, null)}
    ]}"""

    private val start = ZonedDateTime.of(2026, 12, 13, 21, 0, 0, 0, ZoneId.of("Europe/Paris")).toInstant().toEpochMilli()

    @Test fun keepsLiveBroadcastsMatchesAndReplaysButNeverMagazines() {
        assertThat(OtvoSportApi.parse(body).map { it.get("type").asString }).containsExactly("direct", "direct", "rediffusion", "sans_tv")
    }

    @Test fun everySportOfTheListingIsKeptAndClassified() {
        val raw = OtvoSportApi.parse("""{"matchs":[
            ${match("Ju jitsu UFC BJJ 2026", "rediffusion", false, false, "RMC Sport 1", sport = "Ju jitsu")},
            ${match("Biathlon : Coupe du monde", "rediffusion", false, false, "L'Équipe", sport = "Biathlon")},
            ${match("Grand Prix de Valence : Course", "non_confirme", false, false, null, sport = "Motocyclisme")}
        ]}""")
        val events = OtvoSportApi.toArtwork(raw, start + 60_000L)
        assertThat(events.map { it.title }).containsExactly("Ju jitsu UFC BJJ 2026", "Biathlon : Coupe du monde", "Grand Prix de Valence : Course")
        // A replay on air is never claimed live.
        assertThat(events.map { it.fixture!!.status }.toSet()).containsExactly("scheduled")
        // Replays are flagged; an unconfirmed official session is not.
        assertThat(events.map { it.fixture!!.replay }).containsExactly(true, true, false).inOrder()
        assertThat(events.map { GuideSport.fromText(it.genres.joinToString(" ")) ?: GuideSport.OTHER })
            .containsExactly(GuideSport.MMA, GuideSport.OTHER, GuideSport.MOTORSPORT).inOrder()
    }

    @Test fun diskCopyKeepsCheckedSportsUntilAnHourAfterTheEnd() {
        val raw = OtvoSportApi.parse("""{"matchs":[
            ${match("PSG – Paris FC", "direct", true, true, "Ligue 1+")},
            ${match("Biathlon : Coupe du monde", "direct", true, false, "L'Équipe", sport = "Biathlon")}
        ]}""")
        val end = start + OtvoSportApi.LIVE_MS + OtvoSportApi.KEEP_AFTER_END_MS
        assertThat(OtvoSportApi.retained(raw, emptySet(), end - 1)).hasSize(2)
        assertThat(OtvoSportApi.retained(raw, emptySet(), end)).isEmpty()
        // Unchecked sports are never written to disk.
        assertThat(OtvoSportApi.retained(raw, setOf(GuideSport.FOOTBALL.name), start).map { it.get("titre").asString })
            .containsExactly("Biathlon : Coupe du monde")
    }

    @Test fun oneEventPerMatchWithEveryChannelAndParisTime() {
        val events = OtvoSportApi.toArtwork(OtvoSportApi.parse(body), start - 3600_000L)
        assertThat(events).hasSize(3) // the 23:30 replay is its own airing
        val psg = events.first { it.title.startsWith("PSG") }
        assertThat(psg.startsAt).isEqualTo(start)
        assertThat(psg.fixture!!.broadcasters.map { it.name }).containsExactly("beIN SPORTS 3", "Ligue 1+").inOrder()
        assertThat(psg.fixture!!.status).isEqualTo("scheduled")
        assertThat(psg.homeBadge).isEqualTo("https://x.test/psg.png")
        assertThat(psg.homeTeam to psg.awayTeam).isEqualTo("PSG" to "Paris FC")
        assertThat(psg.isScheduleMetadata).isTrue()
        // No channel: no broadcaster, hence no badge.
        assertThat(events.first { it.title.startsWith("Lens") }.fixture!!.broadcasters).isEmpty()
    }

    @Test fun liveOnlyWhileALiveBroadcastIsOn() {
        val raw = OtvoSportApi.parse(body)
        fun status(now: Long, title: String) = OtvoSportApi.toArtwork(raw, now).first { it.title.startsWith(title) }.fixture!!.status
        assertThat(status(start + 60_000L, "PSG")).isEqualTo("live")
        assertThat(status(start + 60_000L, "Lens")).isEqualTo("scheduled")
        assertThat(status(start + 4 * 3600_000L, "PSG")).isEqualTo("finished")
    }

    @Test fun groupedReplaysShowTheAiringOnNowOrNextAndListTheOthers() {
        fun d(date: String, heure: String, chaine: String, type: String) =
            """{"date":"$date","heure_debut":"$heure","chaines":["$chaine"],"type":"$type","est_direct":${type == "direct"}}"""
        val raw = OtvoSportApi.parse("""{"matchs":[{"titre":"Toulouse – Leinster","sport":"Rugby","competition":"Champions Cup",
            "date":"2026-12-13","heure_debut":"21:00","chaine_tv":"Canal+","chaines":["Canal+"],"type":"direct","est_direct":true,
            "est_match":true,"diffusions":[${d("2026-12-13", "21:00", "Canal+", "direct")},${d("2026-12-14", "10:00", "Canal+ Sport", "rediffusion")},
            ${d("2026-12-15", "08:00", "Canal+ Foot", "rediffusion")}]}]}""")
        fun at(now: Long) = OtvoSportApi.toArtwork(raw, now).single()
        val live = at(start + 60_000L)
        assertThat(live.startsAt).isEqualTo(start)
        assertThat(live.fixture!!.status).isEqualTo("live")
        assertThat(live.fixture!!.replay).isFalse()
        assertThat(live.fixture!!.airings!!.map { it.name }).containsExactly("Canal+ Sport", "Canal+ Foot").inOrder()
        // After the live match: the next replay is the card, never claimed live, on its own channel only.
        val replay = at(start + 4 * 3600_000L)
        assertThat(replay.startsAt).isEqualTo(start + 13 * 3600_000L)
        assertThat(replay.fixture!!.broadcasters.map { it.name }).containsExactly("Canal+ Sport")
        // Flagged as a replay (card badge « REDIFFUSION »), before and while it airs.
        assertThat(replay.fixture!!.replay).isTrue()
        assertThat(at(start + 13 * 3600_000L + 60_000L).fixture!!.replay).isTrue()
        assertThat(at(start + 13 * 3600_000L + 60_000L).fixture!!.status).isEqualTo("scheduled")
        assertThat(replay.fixture!!.airings!!.map { it.name }).containsExactly("Canal+ Foot")
        // Every airing over: the last one, finished.
        assertThat(at(start + 72 * 3600_000L).fixture!!.status).isEqualTo("finished")
    }

    @Test fun frenchSportLabelsReachTheirGuideSport() {
        fun sport(label: String) = GuideSport.fromText(OtvoSportApi.sportLabel(label))
        assertThat(sport("Foot")).isEqualTo(GuideSport.FOOTBALL)
        assertThat(sport("Basket")).isEqualTo(GuideSport.BASKETBALL)
        assertThat(sport("Football américain")).isEqualTo(GuideSport.AMERICAN_FOOTBALL)
        assertThat(sport("Fléchettes")).isEqualTo(GuideSport.DARTS)
        assertThat(sport("Formule 1")).isEqualTo(GuideSport.F1)
        assertThat(sport("Rugby")).isEqualTo(GuideSport.RUGBY)
        assertThat(sport("Hockey sur glace")).isEqualTo(GuideSport.HOCKEY)
        assertThat(sport("Ju jitsu")).isEqualTo(GuideSport.MMA)
        assertThat(sport("Tennis de table")).isNull()
    }
}
