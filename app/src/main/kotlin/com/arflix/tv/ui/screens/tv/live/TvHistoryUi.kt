package com.arflix.tv.ui.screens.tv.live

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.History
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.arflix.tv.R
import com.arflix.tv.data.repository.TvHistoryEntry
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private fun TvHistoryEntry.enriched(): EnrichedChannel =
    channel.enrichForFastStartup(channel.providerChannelNumber?.trim()?.toIntOrNull() ?: 1)

private fun TvHistoryEntry.timeWindow(): String =
    if (programEndMs > programStartMs) "${formatClock(programStartMs)} – ${formatClock(programEndMs)}" else ""

/** Recent channels for the player's action row: one card per channel, newest first. */
internal fun recentTvChannels(entries: List<TvHistoryEntry>, max: Int = 10): List<TvHistoryEntry> =
    entries.distinctBy { it.channel.id }.take(max)

/** Player action row (OK in fullscreen): Historique, recent channels, Effacer. */
@Composable
internal fun HudRecentRow(
    entries: List<TvHistoryEntry>,
    onOpenHistory: () -> Unit,
    onSelect: (TvHistoryEntry) -> Unit,
    onClear: () -> Unit,
) {
    val recent = remember(entries) { recentTvChannels(entries).map { it to it.enriched() } }
    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "history") {
            HudTile(onClick = onOpenHistory) { focused ->
                HudTileIcon(Icons.Filled.History, stringResource(R.string.tv_history_title), focused)
            }
        }
        items(recent, key = { it.first.channel.id }) { (entry, channel) ->
            HudTile(onClick = { onSelect(entry) }) { focused ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChannelLogo(channel = channel, size = 40.dp)
                    Column(Modifier.width(96.dp)) {
                        Text(
                            channel.name,
                            style = LiveType.ChannelName.copy(color = if (focused) Color.Black else Color.White, fontSize = 12.sp),
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                        entry.programTitle?.takeIf { it.isNotBlank() }?.let {
                            Text(
                                it,
                                style = LiveType.CellTitle.copy(color = if (focused) Color.Black.copy(alpha = .7f) else LiveColors.FgDim),
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
        if (entries.isNotEmpty()) item(key = "clear") {
            HudTile(onClick = onClear) { focused ->
                HudTileIcon(Icons.Filled.Delete, stringResource(R.string.tv_history_clear), focused)
            }
        }
    }
}

@Composable
private fun HudTile(onClick: () -> Unit, content: @Composable (focused: Boolean) -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier = Modifier
            .height(60.dp)
            .clip(RoundedCornerShape(LiveDims.CardRadius))
            .onFocusChanged { focused = it.isFocused }
            .background(if (focused) Color.White else Color.Black.copy(alpha = 0.6f))
            .liveFocusOutline(focused, LiveDims.CardRadius)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) { content(focused) }
}

@Composable
private fun HudTileIcon(icon: ImageVector, label: String, focused: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(icon, contentDescription = null, tint = if (focused) Color.Black else liveAccent(), modifier = Modifier.size(22.dp))
        Text(label, style = LiveType.ChannelName.copy(color = if (focused) Color.Black else Color.White, fontSize = 13.sp))
    }
}

/**
 * Historique panel: vertical list grouped by day (Up/Down), detail of the focused entry on the
 * right. OK resumes it (live channel, or the replay at its saved position); Back closes.
 */
@Composable
internal fun TvHistoryPanel(
    entries: List<TvHistoryEntry>,
    onSelect: (TvHistoryEntry) -> Unit,
    onDismiss: () -> Unit,
) {
    BackHandler(onBack = onDismiss)
    val zone = remember { ZoneId.systemDefault() }
    val today = remember { LocalDate.now(zone) }
    val todayLabel = stringResource(R.string.tv_history_today)
    val yesterdayLabel = stringResource(R.string.tv_history_yesterday)
    val dayFormat = remember { DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.getDefault()) }
    val groups = remember(entries) {
        entries.groupBy { Instant.ofEpochMilli(it.watchedAt).atZone(zone).toLocalDate() }.toList()
    }
    var focusedEntry by remember(entries) { mutableStateOf(entries.firstOrNull()) }
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        // The list may attach a frame after the panel: retry briefly, like the HUD's control row.
        repeat(10) { if (runCatching { firstFocus.requestFocus() }.isSuccess) return@LaunchedEffect; delay(50) }
    }

    Row(
        modifier = Modifier
            .fillMaxSize()
            .background(LiveColors.Bg.copy(alpha = 0.94f))
            .padding(horizontal = 48.dp, vertical = 32.dp),
        horizontalArrangement = Arrangement.spacedBy(32.dp),
    ) {
        Column(Modifier.weight(0.55f).fillMaxHeight()) {
            Text(
                stringResource(R.string.tv_history_title),
                style = LiveType.ProgramTitle.copy(color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold),
            )
            Spacer(Modifier.height(16.dp))
            if (entries.isEmpty()) {
                Text(
                    stringResource(R.string.tv_history_empty),
                    style = LiveType.CellTitle.copy(color = LiveColors.FgDim, fontSize = 15.sp),
                    modifier = Modifier.focusRequester(firstFocus).focusable(),
                )
            }
            LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                groups.forEachIndexed { groupIndex, (day, dayEntries) ->
                    item(key = "day-$day") {
                        val label = when (day) {
                            today -> todayLabel
                            today.minusDays(1) -> yesterdayLabel
                            else -> day.format(dayFormat).replaceFirstChar { it.titlecase(Locale.getDefault()) }
                        }
                        Text(
                            label,
                            style = LiveType.SectionTag.copy(color = LiveColors.FgMute, fontSize = 13.sp, fontWeight = FontWeight.Bold),
                            modifier = Modifier.padding(top = if (groupIndex == 0) 0.dp else 12.dp, bottom = 2.dp),
                        )
                    }
                    items(dayEntries, key = { it.key + it.watchedAt }) { entry ->
                        val isFirst = entry === entries.first()
                        TvHistoryRow(
                            entry = entry,
                            modifier = if (isFirst) Modifier.focusRequester(firstFocus) else Modifier,
                            onFocused = { focusedEntry = entry },
                            onClick = { onSelect(entry) },
                        )
                    }
                }
            }
        }
        Box(Modifier.weight(0.45f).fillMaxHeight()) {
            focusedEntry?.let { TvHistoryDetail(it) }
        }
    }
}

@Composable
private fun TvHistoryRow(entry: TvHistoryEntry, modifier: Modifier, onFocused: () -> Unit, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val channel = remember(entry.channel) { entry.enriched() }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(LiveDims.CardRadius))
            .onFocusChanged { focused = it.isFocused; if (it.isFocused) onFocused() }
            .background(if (focused) LiveColors.FocusBg else LiveColors.Panel)
            .liveFocusOutline(focused, LiveDims.CardRadius)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(formatClock(entry.watchedAt), style = LiveType.TimeMono.copy(color = LiveColors.FgDim, fontSize = 13.sp))
        ChannelLogo(channel = channel, size = 40.dp)
        Column(Modifier.weight(1f)) {
            Text(
                entry.programTitle?.takeIf { it.isNotBlank() } ?: channel.name,
                style = LiveType.ChannelName.copy(color = Color.White, fontSize = 15.sp),
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Text(
                listOf(channel.name, entry.timeWindow()).filter { it.isNotBlank() }.joinToString("  ·  "),
                style = LiveType.CellTitle.copy(color = LiveColors.FgDim, fontSize = 12.sp),
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            if (entry.isReplay && entry.durationMs > 0L) HistoryProgress(entry.positionMs.toFloat() / entry.durationMs)
        }
        Text(
            stringResource(if (entry.isReplay) R.string.tv_history_replay else R.string.live_badge_live),
            style = LiveType.Badge.copy(color = if (entry.isReplay) liveAccent() else LiveColors.LiveRed, fontSize = 11.sp, fontWeight = FontWeight.Bold),
        )
    }
}

@Composable
private fun HistoryProgress(fraction: Float) {
    Box(Modifier.padding(top = 4.dp).fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)).background(Color.White.copy(alpha = 0.2f))) {
        Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).fillMaxHeight().background(liveAccent()))
    }
}

@Composable
private fun TvHistoryDetail(entry: TvHistoryEntry) {
    val channel = remember(entry.channel) { entry.enriched() }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(LiveDims.PanelRadius))
            .background(LiveColors.Panel)
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            ChannelLogo(channel = channel, size = 64.dp)
            Text(channel.name, style = LiveType.ChannelName.copy(color = Color.White, fontSize = 17.sp), maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        entry.programTitle?.takeIf { it.isNotBlank() }?.let {
            Text(it, style = LiveType.ProgramTitle.copy(color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, lineHeight = 25.sp), maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        entry.timeWindow().takeIf { it.isNotBlank() }?.let {
            Text(it, style = LiveType.TimeMono.copy(color = LiveColors.FgDim, fontSize = 14.sp))
        }
        Text(stringResource(R.string.tv_history_watched_at, formatClock(entry.watchedAt)), style = LiveType.CellTitle.copy(color = LiveColors.FgMute, fontSize = 13.sp))
        if (entry.isReplay && entry.positionMs > 0L) {
            Text(
                stringResource(R.string.tv_history_resume_at, formatHistoryPosition(entry.positionMs)),
                style = LiveType.CellTitle.copy(color = liveAccent(), fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
            )
            if (entry.durationMs > 0L) HistoryProgress(entry.positionMs.toFloat() / entry.durationMs)
        }
        entry.programDescription?.takeIf { it.isNotBlank() }?.let {
            Text(it, style = LiveType.BodySynopsis.copy(color = LiveColors.FgDim, fontSize = 14.sp, lineHeight = 20.sp), maxLines = 8, overflow = TextOverflow.Ellipsis)
        }
    }
}

internal fun formatHistoryPosition(ms: Long): String {
    val s = (ms / 1000L).coerceAtLeast(0L)
    return if (s >= 3600L) "%d:%02d:%02d".format(s / 3600L, (s % 3600L) / 60L, s % 60L) else "%02d:%02d".format(s / 60L, s % 60L)
}
