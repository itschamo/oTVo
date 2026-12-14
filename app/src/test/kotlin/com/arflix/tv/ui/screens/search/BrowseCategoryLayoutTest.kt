package com.arflix.tv.ui.screens.search

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class BrowseCategoryLayoutTest {
    private val rows = listOf("new", "trending", "top")
    private val provider = listOf("iptvcat:1", "iptvcat:2", "iptvcat:3")

    @Test fun emptyLayoutKeepsTheCatalogueOrder() {
        assertThat(BrowseCategoryLayout().arrange(rows) { it }).isEqualTo(rows)
    }

    @Test fun movingSwapsWithTheNeighbourAndStopsAtTheEdges() {
        val layout = BrowseCategoryLayout().moved(rows, "top", -1)
        assertThat(layout.arrange(rows) { it }).containsExactly("new", "top", "trending").inOrder()
        assertThat(layout.moved(layout.arrange(rows) { it }, "new", -1)).isEqualTo(layout)
    }

    @Test fun eachGroupKeepsItsOwnOrderAndNewEntriesGoLast() {
        val layout = BrowseCategoryLayout()
            .moved(rows, "top", -1)
            .moved(provider, "iptvcat:3", -1)
            .let { it.moved(it.arrange(provider) { k -> k }, "iptvcat:3", -1) }
        assertThat(layout.arrange(rows) { it }).containsExactly("new", "top", "trending").inOrder()
        assertThat(layout.arrange(provider + "iptvcat:4") { it })
            .containsExactly("iptvcat:3", "iptvcat:1", "iptvcat:2", "iptvcat:4").inOrder()
    }

    @Test fun hiddenEntriesDisappearUntilShownAgainInTheirPlace() {
        val hidden = BrowseCategoryLayout().moved(rows, "top", -1).hiding("trending")
        assertThat(hidden.arrange(rows) { it }).containsExactly("new", "top").inOrder()
        assertThat(hidden.showingAll().arrange(rows) { it }).containsExactly("new", "top", "trending").inOrder()
    }
}
