package com.arflix.tv.util

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class StreamNameTest {
    @Test fun dropsCountryPrefixAndProviderTags() {
        assertThat(StreamName.display("|FR| CANAL+ FHD [P.TV]")).isEqualTo("CANAL+ FHD")
        assertThat(StreamName.display("[FR] Toute une histoire (VIP)")).isEqualTo("Toute une histoire")
        assertThat(StreamName.display("FR: TF1")).isEqualTo("TF1")
        assertThat(StreamName.display("|FR| CINEMA")).isEqualTo("CINEMA")
    }

    @Test fun keepsYearsPlainNamesAndNeverEmpties() {
        assertThat(StreamName.display("Dune (2021)")).isEqualTo("Dune (2021)")
        assertThat(StreamName.display("M6")).isEqualTo("M6")
        assertThat(StreamName.display("|FR|")).isEqualTo("|FR|")
    }
}
