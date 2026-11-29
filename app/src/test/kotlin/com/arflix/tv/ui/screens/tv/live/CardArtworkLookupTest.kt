package com.arflix.tv.ui.screens.tv.live

import org.junit.Assert.assertEquals
import org.junit.Test

class CardArtworkLookupTest {
    @Test fun titlesAreCleanedBeforeLookup() {
        assertEquals("UFC 310 Pantoja vs Asakura", CardArtworkLookup.cleanTitle("LIVE: UFC 310 Pantoja vs Asakura (HD)"))
        assertEquals("Les Simpson", CardArtworkLookup.cleanTitle("Les Simpson - S12E04"))
        assertEquals("Dragon Ball Super", CardArtworkLookup.cleanTitle("Dragon Ball Super [VOSTFR] Episode 12"))
    }
}
