package com.arflix.tv.ui.screens.home

import androidx.compose.runtime.saveable.SaverScope
import org.junit.Assert.*
import org.junit.Test

/** The Home billboard is gone; the hero focus flag is still saved for the service pages. */
class NetflixHomeTest {
    @Test fun billboardFocusSurvivesSavedState() {
        val state = HomeFocusState().apply { isHeroFocused = true }
        val saved = with(HomeFocusState.Saver) { SaverScope { true }.save(state)!! }
        assertTrue(HomeFocusState.Saver.restore(saved)!!.isHeroFocused)
    }

    @Test fun stateSavedBeforeTheBillboardRestoresUnfocused() {
        val legacy = listOf<Any>(0, 0, 1, 0, "", HashMap<String, Int>(), HashMap<String, String>(), false)
        assertFalse(HomeFocusState.Saver.restore(legacy)!!.isHeroFocused)
    }
}