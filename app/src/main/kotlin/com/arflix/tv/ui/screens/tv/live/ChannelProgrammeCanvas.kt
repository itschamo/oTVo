package com.arflix.tv.ui.screens.tv.live

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.arflix.tv.R
import com.arflix.tv.data.model.IptvProgram

/** Read-only TV guide cells need no child layouts or graphics layers. */
@Composable
internal fun ChannelProgrammeCanvas(
    program: IptvProgram,
    width: Dp,
    rowHeight: Dp,
    isNow: Boolean,
    isPast: Boolean,
    isCatchupSupported: Boolean,
    contentStartOffsetPx: () -> Int,
    onClick: () -> Unit,
    modifier: Modifier,
    /** How much of an on-air programme has played (0..1); drawn as a thin bar. */
    nowProgress: Float = 0f,
    /** An active reminder: a bell before the title. */
    hasReminder: Boolean = false,
) {
    val measurer = rememberTextMeasurer(cacheSize = 4)
    val bell = if (hasReminder) rememberVectorPainter(Icons.Default.NotificationsActive) else null
    val progressColor = liveAccent()
    val time = formatClock(program.startUtcMillis)
    val badge = when {
        width < 150.dp -> null
        isPast && isCatchupSupported -> stringResource(R.string.live_badge_archive)
        else -> null
    }
    Box(modifier.height(rowHeight).width(width)
        .clearAndSetSemantics {
            this[SemanticsProperties.Text] = listOfNotNull(
                AnnotatedString(program.title), AnnotatedString(time),
                program.description?.takeIf { it.isNotBlank() }?.let(::AnnotatedString),
            )
            if (isNow || (isPast && isCatchupSupported)) onClick { onClick(); true }
        }
        .drawWithCache {
            val x = 7.dp.toPx() + contentStartOffsetPx()
            val available = (size.width - x - 7.dp.toPx()).toInt().coerceAtLeast(1)
            val dimmed = isPast && !isCatchupSupported
            val titleColor = if (dimmed) LiveColors.Fg.copy(alpha = 0.55f) else LiveColors.Fg
            val badgeLayout = badge?.let {
                measurer.measure(it, LiveType.Badge.copy(fontSize = 7.5.sp, lineHeight = 9.sp))
            }
            val badgeWidth = badgeLayout?.let { it.size.width + 8.dp.toPx() } ?: 0f
            val bellSize = 12.dp.toPx()
            val bellX = if (badgeLayout != null) badgeWidth + 6.dp.toPx() else 0f
            val titleX = bellX + if (bell != null) bellSize + 4.dp.toPx() else 0f
            val title = measurer.measure(program.title,
                // Same size/weight as the channel name, one line, no start/end time inside the cell.
                LiveType.CellTitle.copy(color = titleColor, fontSize = 11.sp, lineHeight = 13.sp),
                overflow = TextOverflow.Ellipsis, maxLines = 1,
                constraints = Constraints(maxWidth = (available - titleX).toInt().coerceAtLeast(1)))
            val titleY = ((size.height - title.size.height) / 2f).coerceAtLeast(0f)
            onDrawBehind {
                val origin = Offset(1.dp.toPx(), 1.dp.toPx())
                val cellSize = Size((size.width - 2.dp.toPx()).coerceAtLeast(0f), (size.height - 2.dp.toPx()).coerceAtLeast(0f))
                val radius = CornerRadius(LiveDims.CellRadius.toPx())
                drawRoundRect(if (isNow) LiveColors.FocusBg else LiveColors.Panel, origin, cellSize, radius)
                if (isNow && nowProgress > 0f) drawLiveProgress(nowProgress, progressColor)
                if (badgeLayout != null) {
                    val badgeY = (size.height - badgeLayout.size.height) / 2f
                    drawRoundRect(LiveColors.PanelRaised,
                        Offset(x, badgeY - 0.5.dp.toPx()), Size(badgeWidth, badgeLayout.size.height + 1.dp.toPx()), CornerRadius(3.dp.toPx()))
                    drawText(badgeLayout, color = LiveColors.FgDim,
                        topLeft = Offset(x + 4.dp.toPx(), badgeY))
                }
                if (bell != null) translate(x + bellX, (size.height - bellSize) / 2f) {
                    with(bell) { draw(Size(bellSize, bellSize), colorFilter = ColorFilter.tint(titleColor)) }
                }
                drawText(title, topLeft = Offset(x + titleX, titleY))
            }
        })
}

/**
 * A thin bar along the bottom of an on-air cell showing how much has played,
 * like TiviMate's guide. Drawn in the cell's own draw pass, so it adds no layout.
 */
internal fun androidx.compose.ui.graphics.drawscope.DrawScope.drawLiveProgress(progress: Float, color: androidx.compose.ui.graphics.Color) {
    val inset = 4.dp.toPx()
    val height = 2.dp.toPx()
    val track = (size.width - inset * 2).coerceAtLeast(0f)
    if (track <= 0f) return
    val top = size.height - inset - height / 2f
    drawRoundRect(color.copy(alpha = 0.18f), Offset(inset, top), Size(track, height), CornerRadius(height / 2f))
    drawRoundRect(color.copy(alpha = 0.85f), Offset(inset, top), Size(track * progress.coerceIn(0f, 1f), height), CornerRadius(height / 2f))
}

/** Share of [program] that has played at [nowMillis], or 0 when it isn't on air. */
internal fun liveProgrammeProgress(program: IptvProgram, nowMillis: Long): Float {
    val span = program.endUtcMillis - program.startUtcMillis
    if (span <= 0L || nowMillis < program.startUtcMillis || nowMillis >= program.endUtcMillis) return 0f
    return ((nowMillis - program.startUtcMillis).toFloat() / span).coerceIn(0f, 1f)
}
