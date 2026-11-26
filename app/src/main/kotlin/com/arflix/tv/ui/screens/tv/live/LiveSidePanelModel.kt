package com.arflix.tv.ui.screens.tv.live

import com.arflix.tv.data.model.IptvChannel
import com.arflix.tv.data.model.IptvGuideHistory
import com.arflix.tv.data.model.IptvNowNext
import com.arflix.tv.data.model.IptvProgram
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** The columns of the fullscreen side panel, from left to right. */
internal enum class SidePanelLevel { Groups, Channels, Epg }

internal enum class SidePanelProgramState { PastPlayable, PastUnavailable, Live, Future }

/** Longest look-back the panel offers, matching the archive the guide keeps. */
internal const val SidePanelMaxDaysBack = 7

/** Every programme the guide knows for a channel, de-duplicated and in start order. */
internal fun sidePanelAllPrograms(guide: IptvNowNext?): List<IptvProgram> {
    if (guide == null) return emptyList()
    return buildList {
        addAll(guide.recent)
        guide.now?.let { add(it) }
        guide.next?.let { add(it) }
        guide.later?.let { add(it) }
        addAll(guide.upcoming)
    }
        .asSequence()
        .filter { it.title.isNotBlank() && it.endUtcMillis > it.startUtcMillis }
        .distinctBy { "${it.startUtcMillis}|${it.endUtcMillis}|${it.title}" }
        .sortedBy { it.startUtcMillis }
        .toList()
}

private fun localDate(millis: Long, zone: ZoneId): LocalDate =
    Instant.ofEpochMilli(millis).atZone(zone).toLocalDate()

/**
 * How many days before today the panel can step back to. It follows the
 * guide data that is actually loaded (a day without programmes would only
 * be an empty page), capped at [SidePanelMaxDaysBack].
 */
internal fun sidePanelDaysBack(
    programs: List<IptvProgram>,
    nowMs: Long,
    zone: ZoneId = ZoneId.systemDefault(),
): Int {
    val oldest = programs.firstOrNull { it.startUtcMillis < nowMs } ?: return 0
    val today = localDate(nowMs, zone)
    val oldestDay = localDate(oldest.startUtcMillis, zone)
    val days = java.time.temporal.ChronoUnit.DAYS.between(oldestDay, today).toInt()
    return days.coerceIn(0, SidePanelMaxDaysBack)
}

/**
 * Programmes of the day [daysBack] days before today (0 = today), by start
 * date. Today also keeps the live programme when it started before midnight,
 * so the current show is always there to highlight.
 */
internal fun sidePanelProgramsForDay(
    programs: List<IptvProgram>,
    daysBack: Int,
    nowMs: Long,
    zone: ZoneId = ZoneId.systemDefault(),
): List<IptvProgram> {
    val day = localDate(nowMs, zone).minusDays(daysBack.toLong())
    return programs.filter { program ->
        localDate(program.startUtcMillis, zone) == day ||
            (daysBack == 0 && program.isLive(nowMs))
    }
}

internal fun sidePanelProgramState(
    channel: IptvChannel?,
    program: IptvProgram,
    nowMs: Long,
): SidePanelProgramState = when {
    program.isLive(nowMs) -> SidePanelProgramState.Live
    program.startUtcMillis >= nowMs -> SidePanelProgramState.Future
    IptvGuideHistory.canReplay(channel, program, nowMs) -> SidePanelProgramState.PastPlayable
    else -> SidePanelProgramState.PastUnavailable
}

/** Where the selection lands when a day opens: the live show, else the last aired one. */
internal fun sidePanelInitialProgramIndex(programs: List<IptvProgram>, nowMs: Long): Int {
    if (programs.isEmpty()) return 0
    val live = programs.indexOfFirst { it.isLive(nowMs) }
    if (live >= 0) return live
    val lastAired = programs.indexOfLast { it.startUtcMillis < nowMs }
    return if (lastAired >= 0) lastAired else 0
}
