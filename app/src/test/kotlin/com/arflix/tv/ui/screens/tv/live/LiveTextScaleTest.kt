package com.arflix.tv.ui.screens.tv.live

import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class LiveTextScaleTest {

    @Test
    fun idsParseAndUnknownFallsBackToSmall() {
        assertThat(TvTextSize.fromId("medium")).isEqualTo(TvTextSize.Medium)
        assertThat(TvTextSize.fromId(" xlarge ")).isEqualTo(TvTextSize.ExtraLarge)
        assertThat(TvTextSize.fromId(null)).isEqualTo(TvTextSize.Small)
        assertThat(TvTextSize.fromId("8")).isEqualTo(TvTextSize.Small)
        assertThat(TvTextSize.Small.scale).isEqualTo(1f)
    }

    @Test
    fun cycleVisitsEverySizeThenWraps() {
        assertThat(TvTextSize.Small.next()).isEqualTo(TvTextSize.Medium)
        assertThat(TvTextSize.Medium.next()).isEqualTo(TvTextSize.Large)
        assertThat(TvTextSize.Large.next()).isEqualTo(TvTextSize.ExtraLarge)
        assertThat(TvTextSize.ExtraLarge.next()).isEqualTo(TvTextSize.Small)
    }

    @Test
    fun logoIsTwiceTheFormerSize() {
        assertThat(LiveChannelLogoSize).isEqualTo(48.dp)
    }

    @Test
    fun tvRowsFitTheLogoAtEverySize() {
        TvTextSize.entries.forEach { size ->
            assertThat(liveGuideRowHeight(size.scale, compact = false)).isEqualTo(56.dp)
        }
    }

    @Test
    fun touchRowsGrowWithLargeText() {
        assertThat(liveGuideRowHeight(TvTextSize.Small.scale, compact = true)).isEqualTo(56.dp)
        assertThat(liveGuideRowHeight(TvTextSize.ExtraLarge.scale, compact = true).value).isWithin(0.01f).of(78f)
    }

    @Test
    fun channelColumnWidensForLogoAndText() {
        val widths = TvTextSize.entries.map { liveChannelColumnWidth(it.scale, compact = false).value }
        assertThat(widths[0]).isWithin(0.01f).of(236f)
        assertThat(widths[1]).isWithin(0.01f).of(251f)
        assertThat(widths[2]).isWithin(0.01f).of(266f)
        assertThat(widths[3]).isWithin(0.01f).of(286f)
    }
}
