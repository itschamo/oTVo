package com.arflix.tv.ui.screens.tv.live

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.arflix.tv.R

/** One row of the channel long-press side menu. */
internal data class ChannelMenuAction(
    val labelRes: Int,
    val icon: ImageVector,
    val onClick: () -> Unit,
    /** When set, [labelRes] is a format string taking this count. */
    val quantity: Int? = null,
    /** A disabled row stays visible (with [subtitleRes] saying why) but OK does nothing. */
    val enabled: Boolean = true,
    val subtitleRes: Int? = null,
    /** Literal label (a category name) shown instead of [labelRes]. */
    val label: String? = null,
)

/** A category the channels can be moved into (long-press "Change category"). */
internal data class ChannelMoveTarget(val id: String, val label: String)

/** Which channel the menu is open for, and where the selector sits inside it. */
internal data class ChannelMenuState(
    val channelId: String,
    val channelName: String,
    val isFavorite: Boolean,
    val hasVariants: Boolean,
    val isHidden: Boolean = false,
    /** The current list has a stored order (favourites or a playlist group). */
    val canMove: Boolean = false,
    /** Multi-select is offered (remote only: touch has no check gesture). */
    val canSelect: Boolean = true,
    /** Opened from the multi-select mode: actions apply to [selectedIds]. */
    val bulk: Boolean = false,
    val selectedIds: List<String> = emptyList(),
    val focusedIndex: Int = 0,
    /** The open list can send channels to another category (playlist or auto-sort group). */
    val canChangeCategory: Boolean = false,
    /** Some of the channels were already moved by the user: offer their own category back. */
    val hasPlacement: Boolean = false,
    /** Set while the category picker is shown in place of the actions. */
    val moveTargets: List<ChannelMoveTarget>? = null,
)

/** What the menu can do; implemented by the Live TV screen. */
internal class ChannelMenuCallbacks(
    val onSetFavorite: (ids: List<String>, favorite: Boolean) -> Unit,
    val onSetHidden: (ids: List<String>, hidden: Boolean) -> Unit,
    /** TiviMate-style move of one channel or of the checked block. */
    val onStartMove: (ids: List<String>) -> Unit,
    /** Shows the category picker for [ids]. */
    val onPickCategory: (ids: List<String>) -> Unit,
    /** Moves [ids] into [targetId], or back to their own category when it is null. */
    val onMoveToCategory: (ids: List<String>, targetId: String?) -> Unit,
    val onStartSelection: (channelId: String) -> Unit,
    val onExitSelection: () -> Unit,
    val onToggleShowHidden: () -> Unit,
    val onOpenVariants: (channelId: String) -> Unit,
)

/**
 * Builds the actions for a channel long-press.
 *
 * Single channel: favourite, hide/show, move (only where the list has a stored order —
 * see [isChannelMoveSupported]), multi-select, show/hide the hidden channels, variants.
 * Bulk (from the multi-select mode): only the actions that would change something for
 * the checked channels, each labelled with how many it affects.
 */
internal fun buildChannelMenuActions(
    state: ChannelMenuState,
    favorites: Set<String>,
    hiddenChannels: Set<String>,
    showHiddenActive: Boolean,
    callbacks: ChannelMenuCallbacks,
): List<ChannelMenuAction> = buildList {
    val subject = if (state.bulk) state.selectedIds else listOf(state.channelId)
    state.moveTargets?.let { targets ->
        if (state.hasPlacement) {
            add(ChannelMenuAction(R.string.live_menu_move_back, Icons.AutoMirrored.Filled.Undo,
                { callbacks.onMoveToCategory(subject, null) }))
        }
        targets.forEach { target ->
            add(ChannelMenuAction(R.string.live_menu_change_category, Icons.AutoMirrored.Filled.DriveFileMove,
                { callbacks.onMoveToCategory(subject, target.id) }, label = target.label))
        }
        return@buildList
    }
    if (state.bulk) {
        val ids = state.selectedIds
        val toAdd = ids.filterNot { it in favorites }
        val toRemove = ids.filter { it in favorites }
        val toHide = ids.filterNot { it in hiddenChannels }
        val toShow = ids.filter { it in hiddenChannels }
        if (toAdd.isNotEmpty()) {
            add(ChannelMenuAction(R.string.live_menu_bulk_favorite_add, Icons.Filled.Star,
                { callbacks.onSetFavorite(toAdd, true) }, quantity = toAdd.size))
        }
        if (toRemove.isNotEmpty()) {
            add(ChannelMenuAction(R.string.live_menu_bulk_favorite_remove, Icons.Filled.StarBorder,
                { callbacks.onSetFavorite(toRemove, false) }, quantity = toRemove.size))
        }
        if (toHide.isNotEmpty()) {
            add(ChannelMenuAction(R.string.live_menu_bulk_hide, Icons.Filled.VisibilityOff,
                { callbacks.onSetHidden(toHide, true) }, quantity = toHide.size))
        }
        if (toShow.isNotEmpty()) {
            add(ChannelMenuAction(R.string.live_menu_bulk_show, Icons.Filled.Visibility,
                { callbacks.onSetHidden(toShow, false) }, quantity = toShow.size))
        }
        if (state.canMove && ids.isNotEmpty()) {
            add(ChannelMenuAction(R.string.live_menu_bulk_move, Icons.Filled.SwapVert,
                { callbacks.onStartMove(ids) }, quantity = ids.size))
        }
        if (state.canChangeCategory && ids.isNotEmpty()) {
            add(ChannelMenuAction(R.string.live_menu_bulk_change_category, Icons.AutoMirrored.Filled.DriveFileMove,
                { callbacks.onPickCategory(ids) }, quantity = ids.size))
        }
        add(ChannelMenuAction(R.string.live_menu_exit_selection, Icons.Filled.Close, callbacks.onExitSelection))
        return@buildList
    }
    val id = state.channelId
    if (state.isFavorite) {
        add(ChannelMenuAction(R.string.live_menu_favorite_remove, Icons.Filled.StarBorder,
            { callbacks.onSetFavorite(listOf(id), false) }))
    } else {
        add(ChannelMenuAction(R.string.live_menu_favorite_add, Icons.Filled.Star,
            { callbacks.onSetFavorite(listOf(id), true) }))
    }
    if (state.isHidden) {
        add(ChannelMenuAction(R.string.live_menu_show_channel, Icons.Filled.Visibility,
            { callbacks.onSetHidden(listOf(id), false) }))
    } else {
        add(ChannelMenuAction(R.string.live_menu_hide_channel, Icons.Filled.VisibilityOff,
            { callbacks.onSetHidden(listOf(id), true) }))
    }
    add(
        ChannelMenuAction(
            R.string.live_menu_move_channel, Icons.Filled.SwapVert, { callbacks.onStartMove(listOf(id)) },
            enabled = state.canMove,
            subtitleRes = if (state.canMove) null else R.string.live_menu_move_unavailable,
        )
    )
    if (state.canChangeCategory) {
        add(ChannelMenuAction(R.string.live_menu_change_category, Icons.AutoMirrored.Filled.DriveFileMove,
            { callbacks.onPickCategory(listOf(id)) }))
    }
    if (state.canSelect) {
        add(ChannelMenuAction(R.string.live_menu_select_multiple, Icons.Filled.CheckBox,
            { callbacks.onStartSelection(id) }))
    }
    if (showHiddenActive || hiddenChannels.isNotEmpty()) {
        add(
            ChannelMenuAction(
                if (showHiddenActive) R.string.live_menu_hide_hidden_channels else R.string.live_menu_show_hidden_channels,
                if (showHiddenActive) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                callbacks.onToggleShowHidden,
            )
        )
    }
    if (state.hasVariants) {
        add(ChannelMenuAction(R.string.live_menu_channel_variants, Icons.Filled.Tune,
            { callbacks.onOpenVariants(id) }))
    }
}

/**
 * Side panel anchored to the end edge of the screen. It is a non-focusable Popup: the
 * Live TV screen drives the selector from its outermost key handler, which is what keeps
 * the channel row underneath from also reacting to the keys.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun ChannelContextMenu(
    state: ChannelMenuState,
    actions: List<ChannelMenuAction>,
    onDismiss: () -> Unit,
    onFocusedIndexChange: (Int) -> Unit,
    onAction: (Int) -> Unit,
) {
    if (actions.isEmpty()) return
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val visibility = remember { MutableTransitionState(false).apply { targetState = true } }

    Popup(
        alignment = Alignment.TopEnd,
        onDismissRequest = onDismiss,
        properties = PopupProperties(
            focusable = false,
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
        ),
    ) {
        AnimatedVisibility(
            visibleState = visibility,
            enter = slideInHorizontally { width -> if (isRtl) -width else width } + fadeIn(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxHeight()
                    .width(320.dp)
                    .background(LiveColors.PanelRaised)
                    .border(1.dp, LiveColors.DividerStrong)
                    .padding(horizontal = 12.dp, vertical = 24.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = when {
                        state.moveTargets != null -> stringResource(R.string.live_menu_pick_category)
                        state.bulk -> stringResource(R.string.live_menu_selected_count, state.selectedIds.size)
                        else -> state.channelName
                    },
                    style = LiveType.CatLabel.copy(
                        color = LiveColors.Fg,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 10.dp, end = 10.dp, bottom = 12.dp),
                )
                // Lazy: the category picker can list hundreds of playlist groups.
                val listState = rememberLazyListState()
                LaunchedEffect(state.focusedIndex, actions.size) {
                    val visible = listState.layoutInfo.visibleItemsInfo
                    val first = visible.firstOrNull()?.index ?: 0
                    val last = visible.lastOrNull()?.index ?: 0
                    if (state.focusedIndex < first || state.focusedIndex >= last) {
                        listState.scrollToItem((state.focusedIndex - 2).coerceAtLeast(0))
                    }
                }
                LazyColumn(
                    state = listState,
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    itemsIndexed(actions) { index, action ->
                        ChannelMenuItem(
                            action = action,
                            focused = index == state.focusedIndex,
                            onClick = {
                                onFocusedIndexChange(index)
                                onAction(index)
                            },
                        )
                    }
                }
                Text(
                    text = stringResource(R.string.live_menu_panel_hint),
                    style = LiveType.CatLabel.copy(color = LiveColors.FgMute, fontSize = 11.sp),
                    modifier = Modifier.padding(horizontal = 10.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun ChannelMenuItem(
    action: ChannelMenuAction,
    focused: Boolean,
    onClick: () -> Unit,
) {
    val contentColor = when {
        focused -> Color.Black
        !action.enabled -> LiveColors.FgMute
        else -> LiveColors.Fg
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 42.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (focused) LiveColors.FocusRing else Color.Transparent)
            .clickable(enabled = action.enabled) { onClick() }
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            imageVector = action.icon,
            contentDescription = null,
            tint = if (focused) Color.Black else if (action.enabled) LiveColors.FgDim else LiveColors.FgMute,
            modifier = Modifier.size(18.dp),
        )
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = action.label?.let { liveCategoryLabel(it) }
                    ?: action.quantity?.let { stringResource(action.labelRes, it) }
                    ?: stringResource(action.labelRes),
                style = LiveType.CatLabel.copy(
                    color = contentColor,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            action.subtitleRes?.let { subtitle ->
                Text(
                    text = stringResource(subtitle),
                    style = LiveType.CatLabel.copy(
                        color = if (focused) Color.Black.copy(alpha = 0.7f) else LiveColors.FgMute,
                        fontSize = 11.sp,
                    ),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
