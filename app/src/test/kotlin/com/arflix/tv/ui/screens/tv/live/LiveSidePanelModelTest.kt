package com.arflix.tv.ui.screens.tv.live

import com.arflix.tv.data.model.IptvChannel
import com.arflix.tv.data.model.IptvNowNext
import com.arflix.tv.data.model.IptvProgram
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

/** Fullscreen side panel: guide days and catch-up states. */
class LiveSidePanelModelTest {

    private val zone: ZoneId = ZoneOffset.UTC
    private val now = LocalDateTime.of(2026, 11, 26, 20, 30).toInstant(ZoneOffset.UTC).toEpochMilli()
    private val hour = 60L * 60_000L

    private fun program(title: String, startHoursFromNow: Double, lengthHours: Double = 1.0): IptvProgram {
        val start = now + (startHoursFromNow * hour).toLong()
        return IptvProgram(title = title, startUtcMillis = start, endUtcMillis = start + (lengthHours * hour).toLong())
    }

    private val twoDaysAgo = program("Two days ago", -48.0)
    private val yesterday = program("Yesterday", -24.0)
    private val earlier = program("Earlier", -2.0)
    private val live = program("Live", -0.5)
    private val next = program("Next", 0.5)

    private val guide = IptvNowNext(
        now = live,
        next = next,
        recent = listOf(twoDaysAgo, yesterday, earlier, live),
    )

    @Test
    fun allProgramsAreMergedWithoutDuplicates() {
        assertThat(sidePanelAllPrograms(guide).map { it.title })
            .containsExactly("Two days ago", "Yesterday", "Earlier", "Live", "Next").inOrder()
    }

    @Test
    fun daysBackFollowsTheLoadedGuide() {
        assertThat(sidePanelDaysBack(sidePanelAllPrograms(guide), now, zone)).isEqualTo(2)
        assertThat(sidePanelDaysBack(listOf(live, next), now, zone)).isEqualTo(0)
        val old = program("Old", -24.0 * 12)
        assertThat(sidePanelDaysBack(listOf(old), now, zone)).isEqualTo(SidePanelMaxDaysBack)
    }

    @Test
    fun programmesAreSplitByDay() {
        val all = sidePanelAllPrograms(guide)
        assertThat(sidePanelProgramsForDay(all, 0, now, zone).map { it.title })
            .containsExactly("Earlier", "Live", "Next").inOrder()
        assertThat(sidePanelProgramsForDay(all, 1, now, zone).map { it.title }).containsExactly("Yesterday")
        assertThat(sidePanelProgramsForDay(all, 2, now, zone).map { it.title }).containsExactly("Two days ago")
    }

    @Test
    fun todayKeepsALiveShowThatStartedBeforeMidnight() {
        val overnight = program("Overnight", -21.0, lengthHours = 22.0)
        val today = sidePanelProgramsForDay(listOf(overnight), 0, now, zone)
        assertThat(today).containsExactly(overnight)
    }

    @Test
    fun selectionOpensOnTheLiveShowElseTheLastAiredOne() {
        assertThat(sidePanelInitialProgramIndex(listOf(earlier, live, next), now)).isEqualTo(1)
        assertThat(sidePanelInitialProgramIndex(listOf(twoDaysAgo, yesterday), now)).isEqualTo(1)
        assertThat(sidePanelInitialProgramIndex(emptyList(), now)).isEqualTo(0)
    }

    @Test
    fun catchupStateFollowsTheChannelArchive() {
        val archive = IptvChannel(id = "a", name = "A", streamUrl = "https://example.test/live/1", group = "News", catchupDays = 1)
        assertThat(sidePanelProgramState(archive, live, now)).isEqualTo(SidePanelProgramState.Live)
        assertThat(sidePanelProgramState(archive, next, now)).isEqualTo(SidePanelProgramState.Future)
        assertThat(sidePanelProgramState(archive, earlier, now)).isEqualTo(SidePanelProgramState.PastPlayable)
        assertThat(sidePanelProgramState(archive, twoDaysAgo, now)).isEqualTo(SidePanelProgramState.PastUnavailable)

        val noArchive = archive.copy(catchupType = "none")
        assertThat(sidePanelProgramState(noArchive, earlier, now)).isEqualTo(SidePanelProgramState.PastUnavailable)
    }
}
