package com.arflix.tv.data.repository

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

/** Pure helpers behind the Live TV long-press menu (bulk favourites, hiding, moving). */
class IptvChannelEditingTest {

    @Test fun bulkAddPutsTheSelectionOnTopInOnScreenOrder() {
        val updated = favoriteChannelsWithMemberships(listOf("x", "b"), listOf("a", "b", "c"), true)
        assertEquals(listOf("a", "c", "x", "b"), updated)
    }

    @Test fun bulkRemoveKeepsTheRest() {
        val updated = favoriteChannelsWithMemberships(listOf("a", "b", "c", "d"), listOf("d", "b"), false)
        assertEquals(listOf("a", "c"), updated)
    }

    @Test fun hidingAppendsOnlyNewIdsAndShowingRemovesThem() {
        val hidden = hiddenChannelsWithMembership(listOf("a"), listOf("b", "a", " "), true)
        assertEquals(listOf("a", "b"), hidden)
        assertEquals(listOf("b"), hiddenChannelsWithMembership(hidden, listOf("a", "zz"), false))
        assertSame(hidden, hiddenChannelsWithMembership(hidden, emptyList(), true))
    }

    @Test fun moveToClampsAndIsANoOpWhenNothingChanges() {
        val ids = listOf("a", "b", "c", "d")
        assertEquals(listOf("b", "c", "a", "d"), idListWithItemMovedTo(ids, "a", 2))
        assertEquals(listOf("b", "c", "d", "a"), idListWithItemMovedTo(ids, "a", 99))
        assertEquals(listOf("d", "a", "b", "c"), idListWithItemMovedTo(ids, "d", -5))
        assertSame(ids, idListWithItemMovedTo(ids, "b", 1))
        assertSame(ids, idListWithItemMovedTo(ids, "missing", 0))
    }

    @Test fun idListToleratesGsonNulls() {
        @Suppress("UNCHECKED_CAST")
        val raw = listOf(" a ", "", null, "a", "b") as List<String>
        assertEquals(listOf("a", "b"), normalizeIptvIdList(raw))
        assertEquals(emptyList<String>(), normalizeIptvIdList(null))
    }
}
