package com.arflix.tv.data.repository

import com.arflix.tv.data.repository.CloudSyncRepository.CloudProfileSettings
import com.arflix.tv.ui.screens.settings.SettingsUiState
import com.arflix.tv.ui.screens.tv.live.TvTextSize
import com.google.common.truth.Truth.assertThat
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import org.junit.Test

class TvTextSizePreferenceTest {
    private val gson = Gson()

    @Test
    fun initialUiUsesSmallText() {
        assertThat(SettingsUiState().tvTextSize).isEqualTo(TvTextSize.Small.id)
    }

    @Test
    fun missingCloudFieldDoesNotRequestALocalOverwrite() {
        assertThat(CloudProfileSettings().tvTextSize).isNull()
        assertThat(gson.fromJson("{}", CloudProfileSettings::class.java).tvTextSize).isNull()
    }

    @Test
    fun legacyGuideRowCountPayloadIsIgnored() {
        val restored = gson.fromJson("""{"guideRowCount":8}""", CloudProfileSettings::class.java)
        assertThat(restored.tvTextSize).isNull()
    }

    @Test
    fun everySizeSurvivesCloudRoundTrip() {
        for (size in TvTextSize.entries) {
            val restored = gson.fromJson(
                gson.toJson(CloudProfileSettings(tvTextSize = size.id)),
                CloudProfileSettings::class.java,
            )
            assertThat(TvTextSize.fromId(restored.tvTextSize)).isEqualTo(size)
        }
    }

    @Test
    fun profileSettingsKeepIndependentSizes() {
        val profiles = mapOf(
            "first" to CloudProfileSettings(tvTextSize = TvTextSize.Large.id),
            "second" to CloudProfileSettings(tvTextSize = TvTextSize.ExtraLarge.id),
            "legacy" to CloudProfileSettings(),
        )
        val type = object : TypeToken<Map<String, CloudProfileSettings>>() {}.type
        val restored: Map<String, CloudProfileSettings> = gson.fromJson(gson.toJson(profiles), type)
        assertThat(restored.getValue("first").tvTextSize).isEqualTo("large")
        assertThat(restored.getValue("second").tvTextSize).isEqualTo("xlarge")
        assertThat(restored.getValue("legacy").tvTextSize).isNull()
    }
}
