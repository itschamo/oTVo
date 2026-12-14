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

    @Test fun keepsLiveBroadcastsAndMatchesButNeverMagazinesOrReplays() {
        assertThat(OtvoSportApi.parse(body).map { it.get("type").asString }).containsExactly("direct", "direct", "sans_tv")
    }

    @Test fun oneEventPerMatchWithEveryChannelAndParisTime() {
        val events = OtvoSportApi.toArtwork(OtvoSportApi.parse(body), start - 3600_000L)
        assertThat(events).hasSize(2)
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

    @Test fun frenchSportLabelsReachTheirGuideSport() {
        fun sport(label: String) = GuideSport.fromText(OtvoSportApi.sportLabel(label))
        assertThat(sport("Foot")).isEqualTo(GuideSport.FOOTBALL)
        assertThat(sport("Basket")).isEqualTo(GuideSport.BASKETBALL)
        assertThat(sport("Football américain")).isEqualTo(GuideSport.AMERICAN_FOOTBALL)
        assertThat(sport("Fléchettes")).isEqualTo(GuideSport.DARTS)
        assertThat(sport("Formule 1")).isEqualTo(GuideSport.F1)
        assertThat(sport("Rugby")).isEqualTo(GuideSport.RUGBY)
        assertThat(sport("Hockey sur glace")).isEqualTo(GuideSport.HOCKEY)
    }
}
