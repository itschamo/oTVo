package com.arflix.tv.data.repository

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [28])
class SportsRemindersTest {
    @Test fun remindersRoundTripAndFinishedMatchesArePurged() {
        val context = RuntimeEnvironment.getApplication()
        val now = System.currentTimeMillis()
        SportsReminders.set(context, SportsReminder("a", "PSG vs OM", now + 3_600_000, 15, "xtream:1"))
        SportsReminders.set(context, SportsReminder("b", "Old\tmatch", now - 60_000, 0, null))
        val loaded = SportsReminders.load(context, now)
        assertThat(loaded.keys).containsExactly("a")
        assertThat(loaded.getValue("a").fireAtMs).isEqualTo(now + 3_600_000 - 15 * 60_000)
        assertThat(loaded.getValue("a").channelId).isEqualTo("xtream:1")
        assertThat(SportsReminders.take(context, "a")?.title).isEqualTo("PSG vs OM")
        assertThat(SportsReminders.load(context, now)).isEmpty()
    }

    @Test fun guideRemindersKeepChannelAndSourceAndOldEntriesStillLoad() {
        val context = RuntimeEnvironment.getApplication()
        val now = System.currentTimeMillis()
        val start = now + 7_200_000
        val id = SportsReminders.epgId("xtream:42", start)
        SportsReminders.set(context, SportsReminder(id, "Le Journal", start, 5, "xtream:42", "|FR| TF1 FHD", SportsReminders.SOURCE_EPG))
        // An entry written by the first Sports reminders (no channel name nor source).
        context.getSharedPreferences("otvo_sports_reminders", android.content.Context.MODE_PRIVATE).edit()
            .putString("old", "$start\t15\txtream:2\tPSG vs OM").commit()
        // A cold start (process killed, box rebooted) reads everything back from disk.
        SportsReminders.active.value = emptyMap()
        val loaded = SportsReminders.load(context, now)
        assertThat(loaded.getValue(id)).isEqualTo(
            SportsReminder(id, "Le Journal", start, 5, "xtream:42", "|FR| TF1 FHD", SportsReminders.SOURCE_EPG))
        assertThat(loaded.getValue("old").channelId).isEqualTo("xtream:2")
        assertThat(loaded.getValue("old").source).isEqualTo(SportsReminders.SOURCE_SPORTS)
        // Once the programme has started, the next read purges it.
        assertThat(SportsReminders.load(context, start + 1)).isEmpty()
    }
}
