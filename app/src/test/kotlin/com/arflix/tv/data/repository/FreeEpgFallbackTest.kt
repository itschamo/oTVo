package com.arflix.tv.data.repository

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class FreeEpgFallbackTest {

    @Test
    fun namesLoseCountryPrefixQualityAndAccents() {
        listOf("|FR| TF1 FHD", "FR: TF1 HD", "[FR] TF1 4K", "FR - TF1 HEVC", "TF1 H.265 (backup)").forEach {
            assertThat(FreeEpgFallback.normalize(it)).isEqualTo("tf1")
        }
        assertThat(FreeEpgFallback.normalize("FR| TF1 Séries Films")).isEqualTo("tf1 series films")
        assertThat(FreeEpgFallback.normalize("Canal+ Sport VIP")).isEqualTo("canal plus sport")
    }

    @Test
    fun matchingNeverTakesASiblingChannel() {
        val matcher = FreeEpgFallback.Matcher(mapOf("canal plus" to listOf("a"), "tf1" to listOf("b")))
        assertThat(matcher.match(listOf("Canal+"))).containsExactly("a")
        assertThat(matcher.match(listOf("Canal+ Sport"))).isNull()
        assertThat(matcher.match(listOf("TF1 Séries Films"))).isNull()
        // Approximate: spacing and generic words only.
        assertThat(matcher.match(listOf("TF 1"))).containsExactly("b")
    }

    @Test
    fun countryComesFromNameThenGroup() {
        assertThat(FreeEpgFallback.countryOf("UK: BBC One", "")).isEqualTo("gb")
        assertThat(FreeEpgFallback.countryOf("TF1", "FR | Général")).isEqualTo("fr")
        assertThat(FreeEpgFallback.countryOf("M6", "Divers")).isNull()
    }

    @Test
    fun xmltvTimeHonoursOffset() {
        assertThat(FreeEpgFallback.parseTime("20260412120000 +0200"))
            .isEqualTo(FreeEpgFallback.parseTime("20260412100000 +0000"))
        assertThat(FreeEpgFallback.parseTime("garbage")).isEqualTo(0L)
    }
}
