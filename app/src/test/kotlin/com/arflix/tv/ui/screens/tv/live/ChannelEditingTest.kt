package com.arflix.tv.ui.screens.tv.live

import com.arflix.tv.R
import com.arflix.tv.data.model.IptvChannel
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** Live TV long-press menu: hide, multi-select and TiviMate-style move. */
class ChannelEditingTest {

    private fun channel(id: String, group: String = "News") =
        IptvChannel(id = id, name = id, group = group, streamUrl = "https://example.test/live")
            .enrichForFastStartup(1)

    private val news = listOf(channel("list_1:a"), channel("list_1:b"), channel("list_1:c"), channel("list_1:d"))

    @Test
    fun hiddenChannelsLeaveEveryList() {
        val hidden = setOf("list_1:b")
        listOf("all", "fav", "recent", "grp:list_1:abc").forEach { category ->
            val prepared = prepareGuideChannels(news, category, "provider", emptySet(), emptySet(), hiddenChannels = hidden)
            assertThat(prepared.map { it.id }).containsExactly("list_1:a", "list_1:c", "list_1:d").inOrder()
        }
        val rows = quickGuideChannels(news, listOf("list_1:b", "list_1:a"), emptyList(), emptySet(), emptySet(),
            collapseVariants = false, hiddenChannels = hidden)
        assertThat(rows.getValue("fav").map { it.id }).containsExactly("list_1:a")
    }

    @Test
    fun moveSessionStepsAndClamps() {
        val session = ChannelMoveSession("list_1:b", "grp:list_1:abc", "scope", news)
        assertThat(session.changed).isFalse()
        val down = session.step(+1).step(+1).step(+1)
        assertThat(down.order.map { it.id }).containsExactly("list_1:a", "list_1:c", "list_1:d", "list_1:b").inOrder()
        assertThat(down.indexById["list_1:b"]).isEqualTo(3)
        assertThat(down.changed).isTrue()
        assertThat(down.step(+1)).isSameInstanceAs(down)
        assertThat(down.step(-2).changed).isFalse()
    }

    @Test
    fun onlyFavouritesAndGroupsCanBeReordered() {
        assertThat(isChannelMoveSupported("fav")).isTrue()
        assertThat(isChannelMoveSupported("grp:list_1:abc")).isTrue()
        assertThat(isChannelMoveSupported("all")).isFalse()
        assertThat(isChannelMoveSupported("recent")).isFalse()
    }

    @Test
    fun favouriteMoveKeepsOffScreenFavouritesInPlace() {
        // "h" is a favourite that is not displayed (hidden or filtered by provider).
        val favorites = listOf("a", "h", "b", "c")
        assertThat(favoriteOrderAfterDisplayMove(favorites, "c", listOf("c", "a", "b")))
            .containsExactly("c", "a", "h", "b").inOrder()
        assertThat(favoriteOrderAfterDisplayMove(favorites, "a", listOf("b", "c", "a")))
            .containsExactly("h", "b", "c", "a").inOrder()
        assertThat(favoriteOrderAfterDisplayMove(favorites, "x", listOf("x"))).isSameInstanceAs(favorites)
    }

    @Test
    fun groupOrderKeepsStoredIdsThatWereNotOnScreen() {
        assertThat(groupOrderAfterDisplayMove(listOf("b", "a"), listOf("a", "z", "b")))
            .containsExactly("b", "a", "z").inOrder()
        assertThat(channelOrderGroupKey(news.first())).isEqualTo("list_1|News")
    }

    @Test
    fun selectionToggleKeepsOrder() {
        val selection = toggledChannelSelection(toggledChannelSelection(emptySet(), "b"), "a")
        assertThat(selection).containsExactly("b", "a").inOrder()
        assertThat(toggledChannelSelection(selection, "b")).containsExactly("a")
    }

    private val noop = ChannelMenuCallbacks(
        onSetFavorite = { _, _ -> }, onSetHidden = { _, _ -> }, onStartMove = {}, onStartSelection = {},
        onExitSelection = {}, onToggleShowHidden = {}, onOpenVariants = {},
    )

    @Test
    fun singleMenuOffersMoveOnlyWhereTheListHasAnOrder() {
        val state = ChannelMenuState("list_1:a", "A", isFavorite = false, hasVariants = false, canMove = false)
        val actions = buildChannelMenuActions(state, emptySet(), emptySet(), showHiddenActive = false, callbacks = noop)
        assertThat(actions.map { it.labelRes }).containsExactly(
            R.string.live_menu_favorite_add,
            R.string.live_menu_hide_channel,
            R.string.live_menu_move_channel,
            R.string.live_menu_select_multiple,
        ).inOrder()
        val move = actions.first { it.labelRes == R.string.live_menu_move_channel }
        assertThat(move.enabled).isFalse()
        assertThat(move.subtitleRes).isEqualTo(R.string.live_menu_move_unavailable)

        val movable = buildChannelMenuActions(state.copy(canMove = true, isHidden = true), emptySet(), setOf("list_1:a"),
            showHiddenActive = true, callbacks = noop)
        assertThat(movable.first { it.labelRes == R.string.live_menu_move_channel }.enabled).isTrue()
        assertThat(movable.map { it.labelRes }).contains(R.string.live_menu_show_channel)
        assertThat(movable.map { it.labelRes }).contains(R.string.live_menu_hide_hidden_channels)
    }

    @Test
    fun bulkMenuOnlyListsActionsThatChangeSomething() {
        var favorited: Pair<List<String>, Boolean>? = null
        val callbacks = ChannelMenuCallbacks(
            onSetFavorite = { ids, favorite -> favorited = ids to favorite }, onSetHidden = { _, _ -> },
            onStartMove = {}, onStartSelection = {}, onExitSelection = {}, onToggleShowHidden = {}, onOpenVariants = {},
        )
        val state = ChannelMenuState("a", "A", isFavorite = true, hasVariants = false, bulk = true,
            selectedIds = listOf("a", "b", "c"))
        val actions = buildChannelMenuActions(state, favorites = setOf("a"), hiddenChannels = emptySet(),
            showHiddenActive = false, callbacks = callbacks)
        assertThat(actions.map { it.labelRes }).containsExactly(
            R.string.live_menu_bulk_favorite_add,
            R.string.live_menu_bulk_favorite_remove,
            R.string.live_menu_bulk_hide,
            R.string.live_menu_exit_selection,
        ).inOrder()
        assertThat(actions.first().quantity).isEqualTo(2)
        actions.first().onClick()
        assertThat(favorited).isEqualTo(listOf("b", "c") to true)
    }
}
