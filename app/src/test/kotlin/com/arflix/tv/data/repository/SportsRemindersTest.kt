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
}
