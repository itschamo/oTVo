package com.arflix.tv.ui.screens.tv.live

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.arflix.tv.R

/**
 * "Text size" of the Live TV section (Settings → Interface). Small is the
 * historical look; the others scale every `sp` inside [LiveTextScaleScope].
 */
enum class TvTextSize(val id: String, val scale: Float, val labelRes: Int) {
    Small("small", 1.00f, R.string.tv_text_size_small),
    Medium("medium", 1.15f, R.string.tv_text_size_medium),
    Large("large", 1.30f, R.string.tv_text_size_large),
    ExtraLarge("xlarge", 1.50f, R.string.tv_text_size_xlarge);

    fun next(): TvTextSize = entries[(ordinal + 1) % entries.size]

    companion object {
        val Default = Small
        fun fromId(id: String?): TvTextSize = entries.firstOrNull { it.id == id?.trim() } ?: Default
    }
}

/** Text scale of the Live TV browse screens; 1f outside [LiveTextScaleScope]. */
val LocalLiveTextScale = staticCompositionLocalOf { 1f }

/**
 * Scales all text below it by [scale] through the density's font scale, so
 * `LiveType.*`, literal `sp` sizes and Canvas text measured with
 * `rememberTextMeasurer` follow without per-call changes. `dp` layout is untouched;
 * fixed boxes that hold text use [liveScaled].
 */
@Composable
fun LiveTextScaleScope(scale: Float, content: @Composable () -> Unit) {
    val base = LocalDensity.current
    val scaled = remember(base, scale) {
        if (scale == 1f) base else Density(base.density, base.fontScale * scale)
    }
    CompositionLocalProvider(LocalDensity provides scaled, LocalLiveTextScale provides scale, content = content)
}

/** This size grown with the Live TV text scale; for fixed boxes that contain text. */
@Composable
fun Dp.liveScaled(): Dp = this * LocalLiveTextScale.current

/** Channel logo in the channel list / guide channel column (twice the former 24 dp). */
internal val LiveChannelLogoSize = 48.dp

/**
 * Guide row height: tall enough for the logo, and for the two text lines once they
 * grow with [scale]. TV: 56 dp for every size; touch: 56, 60, 68, 78 dp.
 */
internal fun liveGuideRowHeight(scale: Float, compact: Boolean): Dp {
    val base = if (compact) 52.dp else LiveDims.EpgRowHeight
    return maxOf(LiveChannelLogoSize + 8.dp, base * scale)
}

/** Channel column of the guide: room for the larger logo, plus wider names as text grows. */
internal fun liveChannelColumnWidth(scale: Float, compact: Boolean): Dp {
    val logoGrowth = LiveChannelLogoSize - 24.dp
    val extra = (scale - 1f).coerceAtLeast(0f)
    return if (compact) 164.dp + logoGrowth + 80.dp * extra
    else LiveDims.EpgChannelWideColWidth + logoGrowth + 100.dp * extra
}
