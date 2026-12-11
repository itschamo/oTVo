package com.arflix.tv.data.repository

import android.content.Context
import com.arflix.tv.data.model.SportsEventArtwork
import com.arflix.tv.ui.screens.tv.live.GuideSport
import com.arflix.tv.ui.screens.tv.live.SportsHiddenPrefs

/**
 * What the sports calendar may load and keep: only the sports checked in the Sports picker
 * ([SportsHiddenPrefs]) and only fixtures from yesterday to a week ahead (J-1..J+7).
 */
internal object SportsSelection {
    const val PAST_MS = 24 * 60 * 60_000L
    const val AHEAD_MS = 8 * 24 * 60 * 60_000L

    /** Names of the unchecked [GuideSport]s. */
    fun hidden(context: Context): Set<String> = SportsHiddenPrefs.load(context).mapTo(HashSet()) { it.name }

    fun allHidden(hidden: Set<String>): Boolean = GuideSport.entries.all { it.name in hidden }

    /** Same classification as the Sports rows (genres, then the league name). */
    fun sportOf(genres: String, league: String?): String =
        (GuideSport.fromText("$genres ${league.orEmpty()}") ?: GuideSport.OTHER).name

    fun inWindow(startsAt: Long?, now: Long): Boolean =
        startsAt == null || startsAt in (now - PAST_MS) until (now + AHEAD_MS)

    fun keeps(item: SportsEventArtwork, hidden: Set<String>, now: Long): Boolean =
        inWindow(item.startsAt, now) && sportOf(item.genres.joinToString(" "), item.fixture?.league) !in hidden
}
