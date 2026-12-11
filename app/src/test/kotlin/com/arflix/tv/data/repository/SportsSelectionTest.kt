package com.arflix.tv.data.repository

import com.arflix.tv.data.model.parseSportsMetadata
import com.arflix.tv.data.model.trimSportsMetadata
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SportsSelectionTest {
    private val now = 1_800_000_000_000L
    private val day = 24 * 60 * 60_000L

    @Test fun calendarKeepsCheckedSportsFromYesterdayToNextWeek() {
        val json = """{"version":1,"events":[
            {"title":"A vs B","sport":"Soccer","startsAt":${now + day},"background":"https://x/a.jpg"},
            {"title":"C vs D","sport":"Tennis","startsAt":${now + day},"background":"https://x/c.jpg"},
            {"title":"E vs F","sport":"Soccer","startsAt":${now - 2 * day},"background":"https://x/e.jpg"},
            {"title":"G vs H","sport":"Soccer","startsAt":${now + 9 * day},"background":"https://x/g.jpg"}]}"""
        val hidden = setOf("TENNIS")
        val trimmed = trimSportsMetadata(json) { sport, league, start ->
            SportsSelection.inWindow(start, now) && SportsSelection.sportOf(sport, league) !in hidden
        }
        assertThat(parseSportsMetadata(trimmed).map { it.title }).containsExactly("A vs B")
        assertThat(SportsSelection.sportOf("Ice hockey", "NHL")).isEqualTo("HOCKEY")
        assertThat(SportsSelection.sportOf("Rugby", "Top 14")).isEqualTo("RUGBY")
    }
}
