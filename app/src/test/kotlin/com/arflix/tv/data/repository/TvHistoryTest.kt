package com.arflix.tv.data.repository

import com.arflix.tv.data.model.IptvChannel
import com.arflix.tv.ui.screens.tv.live.recentTvChannels
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class TvHistoryTest {
    private fun entry(channel: String, start: Long, at: Long) = TvHistoryEntry(
        channel = IptvChannel(channel, channel, "http://x/$channel", "g"),
        programStartMs = start,
        watchedAt = at,
    )

    @Test
    fun sameProgrammeMovesToTopWithoutDuplicate() {
        val list = listOf(entry("a", 1, 10), entry("b", 1, 9))
        val merged = mergeTvHistory(list, entry("b", 1, 20), max = 10)
        assertThat(merged.map { it.channel.id to it.watchedAt }).containsExactly("b" to 20L, "a" to 10L).inOrder()
    }

    @Test
    fun capsAtMax() {
        val list = (1..5).map { entry("c$it", 0, it.toLong()) }
        assertThat(mergeTvHistory(list, entry("n", 0, 99), max = 3)).hasSize(3)
    }

    @Test
    fun recentRowShowsEachChannelOnce() {
        val list = listOf(entry("a", 2, 30), entry("a", 1, 20), entry("b", 1, 10))
        assertThat(recentTvChannels(list).map { it.channel.id }).containsExactly("a", "b").inOrder()
    }
}
