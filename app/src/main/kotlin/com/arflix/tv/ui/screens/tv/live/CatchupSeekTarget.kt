package com.arflix.tv.ui.screens.tv.live

import com.arflix.tv.data.model.IptvNowNext
import com.arflix.tv.data.model.IptvProgram

internal fun catchupAvailableDuration(program: IptvProgram, nowMs: Long): Long =
    (minOf(program.endUtcMillis, nowMs) - program.startUtcMillis).coerceAtLeast(0L)

internal fun programmePlaybackPosition(
    catchup: Boolean,
    playbackPositionMs: Long,
    program: IptvProgram?,
    nowMs: Long,
): Long = if (catchup || program == null) playbackPositionMs.coerceAtLeast(0L)
else catchupAvailableDuration(program, nowMs)

/** The channel's next replayable programme after [current] (1 min of EPG overlap tolerated), or null. */
internal fun nextCatchupProgram(guide: IptvNowNext?, current: IptvProgram, canReplay: (IptvProgram) -> Boolean): IptvProgram? =
    guide?.let { it.recent + listOfNotNull(it.now, it.next, it.later) + it.upcoming }.orEmpty()
        .filter { it.startUtcMillis > current.startUtcMillis && it.startUtcMillis >= current.endUtcMillis - 60_000L && canReplay(it) }
        .minByOrNull { it.startUtcMillis }

internal fun canSeekWithinCatchupStream(seekable: Boolean, targetMs: Long, anchorMs: Long): Boolean =
    seekable && targetMs >= anchorMs

internal fun catchupSeekTarget(
    currentMs: Long,
    deltaMs: Long,
    durationMs: Long,
    seekable: Boolean,
    urlGranularityMs: Long,
): Long {
    val last = (durationMs - 1_000L).coerceAtLeast(0L)
    val target = (currentMs + deltaMs).coerceIn(0L, last)
    if (seekable || deltaMs == 0L) return target
    // Non-seekable transport streams must reopen at a provider-supported timestamp.
    val step = urlGranularityMs.coerceAtLeast(1_000L)
    val aligned = if (deltaMs > 0L) ((target + step - 1L) / step) * step else (target / step) * step
    val bounded = aligned.coerceAtMost((last / step) * step)
    return if ((deltaMs > 0L && bounded <= currentMs) || (deltaMs < 0L && bounded >= currentMs)) {
        currentMs
    } else bounded
}
