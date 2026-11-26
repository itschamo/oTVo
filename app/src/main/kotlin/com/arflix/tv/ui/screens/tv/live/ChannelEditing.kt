package com.arflix.tv.ui.screens.tv.live

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text

/**
 * What the channel rows need to draw the long-press editing modes. Provided once by
 * [LiveTvScreen] through [LocalChannelEditVisuals] so the several guide call sites
 * (EpgGrid in the drawer and in the compact layouts) do not each need new parameters.
 */
internal data class ChannelEditVisuals(
    /** Checked channel ids while the multi-select mode is on; null when it is off. */
    val selection: Set<String>? = null,
    /** The channel being moved, TiviMate style. */
    val movingId: String? = null,
    /** Hidden channels, drawn dimmed while "show hidden channels" is on. */
    val hidden: Set<String> = emptySet(),
)

internal val LocalChannelEditVisuals = compositionLocalOf { ChannelEditVisuals() }

/**
 * A TiviMate-style move in progress. [order] is a local copy of the displayed list that
 * Up/Down rearrange instantly; nothing is written until OK commits it, and Back restores
 * [original].
 */
internal data class ChannelMoveSession(
    val channelId: String,
    val categoryId: String,
    val scope: String,
    val original: List<EnrichedChannel>,
    val order: List<EnrichedChannel> = original,
) {
    val indexById: Map<String, Int> = HashMap<String, Int>(order.size).apply {
        order.forEachIndexed { index, channel -> put(channel.id, index) }
    }

    val changed: Boolean
        get() = order.size != original.size || order.indices.any { order[it].id != original[it].id }

    /** The session after moving the channel [delta] rows; itself when it cannot move. */
    fun step(delta: Int): ChannelMoveSession {
        val from = indexById[channelId] ?: return this
        val to = (from + delta).coerceIn(0, order.lastIndex)
        if (to == from) return this
        return copy(order = order.toMutableList().apply { add(to, removeAt(from)) })
    }
}

/**
 * Only lists with a stored order can be rearranged: the favourites (their list order is
 * the display order) and playlist groups (the `playlistId|group` manual order shared with
 * ARVIO Web). "All", recents, countries and search are derived lists.
 */
internal fun isChannelMoveSupported(categoryId: String): Boolean =
    categoryId == "fav" || categoryId.startsWith("grp:")

/**
 * New favourites order after [movedId] was moved inside [displayOrder], the visible (and
 * possibly filtered) favourites. The channel is reinserted just before its new visible
 * successor, or just after its predecessor when it went to the end, so favourites that
 * are not on screen keep their place.
 */
internal fun favoriteOrderAfterDisplayMove(
    favorites: List<String>,
    movedId: String,
    displayOrder: List<String>,
): List<String> {
    val position = displayOrder.indexOf(movedId)
    if (position < 0 || movedId !in favorites) return favorites
    val rest = favorites.filterNot { it == movedId }
    val restSet = rest.toHashSet()
    val next = displayOrder.subList(position + 1, displayOrder.size).firstOrNull { it in restSet }
    val previous = displayOrder.subList(0, position).lastOrNull { it in restSet }
    val insertAt = when {
        next != null -> rest.indexOf(next)
        previous != null -> rest.indexOf(previous) + 1
        else -> return favorites
    }
    return rest.toMutableList().apply { add(insertAt, movedId) }
}

/**
 * Manual order to store for one group after a move: the displayed ids of that group, then
 * any previously stored ids that were not on screen (a paged window of a very large group).
 */
internal fun groupOrderAfterDisplayMove(displayIds: List<String>, previous: List<String>): List<String> {
    val shown = displayIds.toHashSet()
    return displayIds + previous.filterNot { it in shown }
}

/** [selection] with [channelId] checked or unchecked, keeping the order of selection. */
internal fun toggledChannelSelection(selection: Set<String>, channelId: String): Set<String> =
    if (channelId in selection) selection - channelId else LinkedHashSet(selection).apply { add(channelId) }

/** Bottom hint shown while the multi-select or move mode is active. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun ChannelEditHintBar(
    text: String,
    moving: Boolean,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .background(LiveColors.PanelRaised, RoundedCornerShape(10.dp))
            .border(1.dp, liveAccent().copy(alpha = 0.8f), RoundedCornerShape(10.dp))
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            imageVector = if (moving) Icons.Filled.SwapVert else Icons.Filled.CheckBox,
            contentDescription = null,
            tint = liveAccent(),
            modifier = Modifier.size(16.dp),
        )
        Text(
            text = text,
            style = LiveType.CatLabel.copy(
                color = LiveColors.Fg,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
            ),
        )
    }
}
