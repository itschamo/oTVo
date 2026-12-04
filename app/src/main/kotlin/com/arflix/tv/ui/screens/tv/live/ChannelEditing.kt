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
import com.arflix.tv.data.model.ChannelLayout

/**
 * What the channel rows need to draw the long-press editing modes. Provided once by
 * [LiveTvScreen] through [LocalChannelEditVisuals] so the several guide call sites
 * (EpgGrid in the drawer and in the compact layouts) do not each need new parameters.
 */
internal data class ChannelEditVisuals(
    /** Checked channel ids while the multi-select mode is on; null when it is off. */
    val selection: Set<String>? = null,
    /** The channels being moved, TiviMate style (one, or the checked block). */
    val movingIds: Set<String> = emptySet(),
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
    /** The focused channel: the one the guide keeps in view while the block moves. */
    val channelId: String,
    val categoryId: String,
    val scope: String,
    val original: List<EnrichedChannel>,
    val order: List<EnrichedChannel> = original,
    /** Channels moved together (multi-select), in list order; just [channelId] otherwise. */
    val movingIds: Set<String> = setOf(channelId),
) {
    val indexById: Map<String, Int> = HashMap<String, Int>(order.size).apply {
        order.forEachIndexed { index, channel -> put(channel.id, index) }
    }

    val changed: Boolean
        get() = order.size != original.size || order.indices.any { order[it].id != original[it].id }

    /**
     * The session after moving the channels [delta] rows; itself when they cannot move.
     * Several channels are first gathered into one block at the first one's place, then
     * the block moves as a whole (TiviMate behaviour).
     */
    fun step(delta: Int): ChannelMoveSession {
        if (movingIds.size <= 1) {
            val from = indexById[channelId] ?: return this
            val to = (from + delta).coerceIn(0, order.lastIndex)
            if (to == from) return this
            return copy(order = order.toMutableList().apply { add(to, removeAt(from)) })
        }
        val start = order.indexOfFirst { it.id in movingIds }
        if (start < 0) return this
        val block = order.filter { it.id in movingIds }
        val rest = order.filterNot { it.id in movingIds }
        val to = (start + delta).coerceIn(0, rest.size)
        val next = ArrayList<EnrichedChannel>(order.size).apply {
            addAll(rest.subList(0, to)); addAll(block); addAll(rest.subList(to, rest.size))
        }
        if (next.indices.all { next[it].id == order[it].id }) return this
        return copy(order = next)
    }
}

/**
 * Only lists with a stored order can be rearranged: the favourites (their list order is
 * the display order), playlist groups (the `playlistId|group` manual order shared with
 * ARVIO Web) and the auto-sort groups ([ChannelLayout.order]). "All", recents, countries,
 * the dynamic sections and search are derived lists.
 */
internal fun isChannelMoveSupported(categoryId: String): Boolean =
    categoryId == "fav" || categoryId.startsWith("grp:") || isAutoSortCategoryId(categoryId)

/** Categories a channel can be moved into from the long-press menu (not favourites or derived lists). */
internal fun isChannelPlacementTarget(categoryId: String): Boolean =
    categoryId.startsWith("grp:") || isAutoSortCategoryId(categoryId)

/** [channels] in the user's [order] (see [idsInLayoutOrder]); unchanged without one. */
internal fun channelsInLayoutOrder(channels: List<EnrichedChannel>, order: List<String>?): List<EnrichedChannel> {
    if (order.isNullOrEmpty() || channels.size < 2) return channels
    val byId = channels.associateBy { it.id }
    return idsInLayoutOrder(channels.map { it.id }, order).mapNotNull { byId[it] }
}

/**
 * Categories the long-press menu offers as destinations: the auto groups (all of them, so an
 * empty one can be filled) while the auto sort is on, else the visible playlist groups.
 */
internal fun channelMoveTargets(
    tree: LiveCategoryTree,
    autoSortEnabled: Boolean,
    currentCategoryId: String,
): List<ChannelMoveTarget> {
    val targets = if (autoSortEnabled) {
        AutoSortGroup.entries.map { ChannelMoveTarget(it.id, it.id) }
    } else buildList {
        fun visit(category: LiveCategory) {
            if (category.id.startsWith("grp:")) add(ChannelMoveTarget(category.id, category.playlistGroupName ?: category.label))
            category.children.forEach(::visit)
        }
        (tree.global.categories + tree.countries.categories).forEach(::visit)
    }
    return targets.filter { it.id != currentCategoryId }.distinctBy { it.id }
}

/** [ids] with the ones listed in [order] first, in that order; the others keep their place after them. */
internal fun idsInLayoutOrder(ids: List<String>, order: List<String>?): List<String> {
    if (order.isNullOrEmpty() || ids.size < 2) return ids
    val rank = HashMap<String, Int>(order.size).apply { order.forEachIndexed { index, id -> putIfAbsent(id, index) } }
    if (ids.none { it in rank }) return ids
    return ids.sortedBy { rank[it] ?: Int.MAX_VALUE }
}

/**
 * Auto-sort groups after the user's moves: placed channels leave their computed group for
 * the chosen one (matched through their FHD/HD/SD [variants] too), then each group takes
 * its manual order. Cheap (ids only), so it runs on every layout change, never a rescan.
 */
internal fun applyAutoSortLayout(
    ids: Map<String, List<String>>,
    variants: Map<String, List<String>>,
    layout: ChannelLayout,
): Map<String, List<String>> {
    if (layout.isEmpty() || ids.isEmpty()) return ids
    val groups = LinkedHashMap<String, MutableList<String>>()
    ids.forEach { (group, list) -> groups[group] = list.toMutableList() }
    val autoPlacements = layout.placement.filterValues(::isAutoSortCategoryId)
    if (autoPlacements.isNotEmpty()) {
        val groupOf = HashMap<String, String>()
        groups.forEach { (group, list) -> list.forEach { groupOf[it] = group } }
        autoPlacements.forEach { (placedId, target) ->
            val id = (variants[placedId].orEmpty() + placedId).firstOrNull { it in groupOf } ?: return@forEach
            val from = groupOf.getValue(id)
            if (from == target) return@forEach
            groups.getValue(from).remove(id)
            groups.getOrPut(target) { ArrayList() }.add(id)
            groupOf[id] = target
        }
    }
    // Fixed group order (AutoSortGroup), as the scan produced it; empty groups are dropped.
    return AutoSortGroup.entries.mapNotNull { group ->
        groups[group.id]?.takeIf { it.isNotEmpty() }?.let { group.id to idsInLayoutOrder(it, layout.order[group.id]) }
    }.toMap()
}

/**
 * Playlist group [categoryId] after the user's moves: channels placed elsewhere leave it,
 * channels placed here (from [placedHere], already loaded) join it at the end and are shown
 * as members of [groupName], so its manual order and hidden/locked state apply to them.
 */
internal fun applyGroupPlacements(
    channels: List<EnrichedChannel>,
    categoryId: String,
    layout: ChannelLayout,
    groupName: String?,
    placedHere: List<EnrichedChannel>,
): List<EnrichedChannel> {
    if (layout.placement.isEmpty()) return channels
    val kept = channels.filter { layout.placement[it.id].let { target -> target == null || target == categoryId || !target.startsWith("grp:") } }
    if (placedHere.isEmpty()) return kept
    val present = kept.mapTo(HashSet()) { it.id }
    val joined = placedHere.filter { it.id !in present }.map { channel ->
        if (groupName == null || channel.source.group == groupName) channel
        else channel.copy(source = channel.source.copy(group = groupName))
    }
    return kept + joined
}

/**
 * Favourites order after a block move: each moved id lands where [displayOrder] put it.
 * Last one first, so each is placed before a successor that is already in its final place.
 */
internal fun favoriteOrderAfterBlockMove(
    favorites: List<String>,
    movedIds: Set<String>,
    displayOrder: List<String>,
): List<String> = displayOrder.filter { it in movedIds }.asReversed()
    .fold(favorites) { order, id -> favoriteOrderAfterDisplayMove(order, id, displayOrder) }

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
