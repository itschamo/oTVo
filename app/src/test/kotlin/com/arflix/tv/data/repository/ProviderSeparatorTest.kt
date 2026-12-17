package com.arflix.tv.data.repository

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ProviderSeparatorTest {
    @Test fun groupHeadingsAreSeparators() {
        assertThat(isProviderSeparatorName("•●★-----|FR| CINEMA FHD-----★●•")).isTrue()
        assertThat(isProviderSeparatorName("##### SPORT #####")).isTrue()
        assertThat(isProviderSeparatorName("════ FRANCE ════")).isTrue()
        assertThat(isProviderSeparatorName("★ ● ★")).isTrue()
    }

    @Test fun realChannelsAreKept() {
        assertThat(isProviderSeparatorName("|FR| CANAL+ FHD")).isFalse()
        assertThat(isProviderSeparatorName("TF1 -HD-")).isFalse()
        assertThat(isProviderSeparatorName("M6")).isFalse()
        assertThat(isProviderSeparatorName("France 24 - English")).isFalse()
    }
}
