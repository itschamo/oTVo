package com.arflix.tv.ui.screens.tv.live

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.arflix.tv.ui.theme.AnimationConstants
import com.arflix.tv.R
import com.arflix.tv.data.model.IptvNowNext
import com.arflix.tv.data.model.IptvProgram
import com.arflix.tv.ui.focus.mirrorHorizontalForRtl
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * TiviMate-style side panel over fullscreen playback, driven only by the
 * arrow keys. It opens on the channels of the current group; Left steps out
 * to the groups, Right steps in to the selected channel's guide and then
 * further back day by day for catch-up. Back always closes the whole panel.
 * The video keeps playing behind it.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun LiveSidePanel(
    visible: Boolean,
    currentChannel: EnrichedChannel?,
    channels: List<EnrichedChannel>,
    nowNextMap: Map<String, IptvNowNext>,
    categoriesTree: LiveCategoryTree,
    selectedCategoryId: String,
    nowMillis: Long,
    guideFor: (EnrichedChannel) -> IptvNowNext?,
    onCategorySelected: (String) -> Unit,
    onEpgOpened: (EnrichedChannel) -> Unit,
    onChannelSelect: (EnrichedChannel) -> Unit,
    onProgramSelect: (EnrichedChannel, IptvProgram) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val categories = remember(categoriesTree) { getAvailableCategories(categoriesTree) }
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val focusRequester = remember { FocusRequester() }

    var level by remember { mutableStateOf(SidePanelLevel.Channels) }
    // Selections are kept by id so a refreshed list does not move them.
    var selectedChannelId by remember { mutableStateOf<String?>(null) }
    var daysBack by remember { mutableIntStateOf(0) }
    var selectedProgramStart by remember { mutableStateOf<Long?>(null) }

    LaunchedEffect(visible) {
        if (visible) {
            level = SidePanelLevel.Channels
            selectedChannelId = currentChannel?.id
            daysBack = 0
            selectedProgramStart = null
            runCatching { focusRequester.requestFocus() }
        }
    }

    BackHandler(enabled = visible, onBack = onDismiss)

    val categoryIndex = categories.indexOfFirst { it.id == selectedCategoryId }.coerceAtLeast(0)
    val channelIndex = run {
        val byId = channels.indexOfFirst { it.id == selectedChannelId }
        if (byId >= 0) byId else channels.indexOfFirst { it.id == currentChannel?.id }.coerceAtLeast(0)
    }
    val selectedChannel = channels.getOrNull(channelIndex)

    // The replay column follows the channel list as soon as the panel opens. Settled
    // briefly so channels scrolled past with the D-pad do not each rebuild a week of guide.
    var epgChannelId by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(visible, selectedChannel?.id) {
        if (!visible) { epgChannelId = null; return@LaunchedEffect }
        val channel = selectedChannel ?: return@LaunchedEffect
        if (epgChannelId != null) kotlinx.coroutines.delay(150L)
        epgChannelId = channel.id
        onEpgOpened(channel) // async, throttled, local archive first
    }
    val epgChannel = remember(epgChannelId, channels, level) {
        if (level == SidePanelLevel.Groups) null else channels.firstOrNull { it.id == epgChannelId }
    }
    // guideFor merges and sorts the whole week of programmes: run it only when the channel, the
    // clock or the guide data (a new guideFor from the parent) changes, not on every D-pad move.
    val guide = remember(epgChannel?.id, nowMillis, guideFor) { epgChannel?.let(guideFor) }
    val allPrograms = remember(guide) { sidePanelAllPrograms(guide) }
    val maxDaysBack = remember(allPrograms, nowMillis) { sidePanelDaysBack(allPrograms, nowMillis) }
    val dayPrograms = remember(allPrograms, daysBack, nowMillis) {
        sidePanelProgramsForDay(allPrograms, daysBack, nowMillis)
    }
    val programIndex = run {
        val byStart = dayPrograms.indexOfFirst { it.startUtcMillis == selectedProgramStart }
        if (byStart >= 0) byStart else sidePanelInitialProgramIndex(dayPrograms, nowMillis)
    }

    fun openDay(offset: Int) {
        daysBack = offset
        selectedProgramStart = null
    }

    AnimatedVisibility(
        visible = visible,
        enter = slideInHorizontally(tween(AnimationConstants.overlayMs(240), easing = FastOutSlowInEasing)) { -it / 3 } + fadeIn(tween(AnimationConstants.overlayMs(180))),
        exit = slideOutHorizontally(tween(AnimationConstants.overlayMs(200), easing = FastOutSlowInEasing)) { -it / 3 } + fadeOut(tween(AnimationConstants.overlayMs(150))),
        modifier = modifier.fillMaxSize(),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                // Light scrim over the whole picture; the panel itself is near-opaque below.
                .background(Color.Black.copy(alpha = 0.45f))
                .focusRequester(focusRequester)
                .focusable()
                .onKeyEvent { ev ->
                    if (ev.type != KeyEventType.KeyDown) return@onKeyEvent false
                    val key = ev.key.mirrorHorizontalForRtl(isRtl)
                    when (key) {
                        Key.Back, Key.Escape -> {
                            onDismiss()
                            return@onKeyEvent true
                        }
                        else -> Unit
                    }
                    when (level) {
                        SidePanelLevel.Groups -> when (key) {
                            Key.DirectionUp, Key.DirectionDown -> {
                                if (categories.isNotEmpty()) {
                                    val step = if (key == Key.DirectionUp) -1 else 1
                                    val next = (categoryIndex + step + categories.size) % categories.size
                                    selectedChannelId = null
                                    onCategorySelected(categories[next].id)
                                }
                                true
                            }
                            Key.DirectionRight, Key.DirectionCenter, Key.Enter -> {
                                level = SidePanelLevel.Channels
                                true
                            }
                            Key.DirectionLeft -> true
                            else -> false
                        }
                        SidePanelLevel.Channels -> when (key) {
                            Key.DirectionUp, Key.DirectionDown -> {
                                if (channels.isNotEmpty()) {
                                    val step = if (key == Key.DirectionUp) -1 else 1
                                    selectedChannelId = channels[(channelIndex + step + channels.size) % channels.size].id
                                    openDay(0)
                                }
                                true
                            }
                            Key.DirectionLeft -> {
                                level = SidePanelLevel.Groups
                                true
                            }
                            Key.DirectionRight -> {
                                selectedChannel?.let { channel ->
                                    selectedChannelId = channel.id
                                    epgChannelId = channel.id // skip the settle delay
                                    level = SidePanelLevel.Epg
                                }
                                true
                            }
                            Key.DirectionCenter, Key.Enter -> {
                                selectedChannel?.let(onChannelSelect)
                                true
                            }
                            else -> false
                        }
                        SidePanelLevel.Epg -> when (key) {
                            Key.DirectionUp, Key.DirectionDown -> {
                                if (dayPrograms.isNotEmpty()) {
                                    val step = if (key == Key.DirectionUp) -1 else 1
                                    val next = (programIndex + step).coerceIn(0, dayPrograms.lastIndex)
                                    selectedProgramStart = dayPrograms[next].startUtcMillis
                                }
                                true
                            }
                            Key.DirectionRight -> {
                                if (daysBack < maxDaysBack) openDay(daysBack + 1)
                                true
                            }
                            Key.DirectionLeft -> {
                                if (daysBack > 0) {
                                    openDay(daysBack - 1)
                                } else {
                                    level = SidePanelLevel.Channels
                                }
                                true
                            }
                            Key.DirectionCenter, Key.Enter -> {
                                val channel = epgChannel
                                val program = dayPrograms.getOrNull(programIndex)
                                if (channel != null && program != null) {
                                    when (sidePanelProgramState(channel.source, program, nowMillis)) {
                                        SidePanelProgramState.Live,
                                        SidePanelProgramState.PastPlayable -> onProgramSelect(channel, program)
                                        else -> Unit
                                    }
                                }
                                true
                            }
                            else -> false
                        }
                    }
                },
        ) {
            Row(
                modifier = Modifier
                    .fillMaxHeight()
                    .background(Color.Black.copy(alpha = 0.93f))
                    .padding(start = 32.dp, end = 24.dp, top = 28.dp, bottom = 28.dp)
                    .animateContentSize(tween(AnimationConstants.overlayMs(200))),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                AnimatedVisibility(
                    visible = level == SidePanelLevel.Groups,
                    enter = expandHorizontally(tween(AnimationConstants.overlayMs(200))) + fadeIn(tween(AnimationConstants.overlayMs(160))),
                    exit = shrinkHorizontally(tween(AnimationConstants.overlayMs(180))) + fadeOut(tween(AnimationConstants.overlayMs(120))),
                ) {
                    SidePanelGroupsColumn(
                        categories = categories,
                        selectedIndex = categoryIndex,
                        modifier = Modifier.width(250.dp).fillMaxHeight(),
                    )
                }
                SidePanelChannelsColumn(
                    title = categories.getOrNull(categoryIndex)?.label?.let { liveCategoryLabel(it) }
                        ?: stringResource(R.string.live_label_all_channels),
                    channels = channels,
                    selectedIndex = channelIndex,
                    playingChannelId = currentChannel?.id,
                    nowNextMap = nowNextMap,
                    focused = level == SidePanelLevel.Channels,
                    compact = epgChannel != null,
                    modifier = Modifier
                        .width(if (epgChannel != null) 300.dp else 400.dp)
                        .fillMaxHeight()
                        .alpha(if (level == SidePanelLevel.Channels) 1f else 0.6f),
                )
                AnimatedVisibility(
                    visible = epgChannel != null,
                    enter = expandHorizontally(tween(AnimationConstants.overlayMs(200))) + fadeIn(tween(AnimationConstants.overlayMs(160))),
                    exit = shrinkHorizontally(tween(AnimationConstants.overlayMs(180))) + fadeOut(tween(AnimationConstants.overlayMs(120))),
                ) {
                    val channel = epgChannel ?: selectedChannel
                    if (channel != null) {
                        SidePanelEpgColumn(
                            channel = channel,
                            programs = dayPrograms,
                            selectedIndex = programIndex,
                            daysBack = daysBack,
                            maxDaysBack = maxDaysBack,
                            nowMillis = nowMillis,
                            modifier = Modifier.width(460.dp).fillMaxHeight()
                                .alpha(if (level == SidePanelLevel.Epg) 1f else 0.75f),
                        )
                    }
                }
            }
        }
    }
}

/** Keeps the selected row in view, a few rows from the top like TiviMate. */
@Composable
private fun FollowSelection(listState: LazyListState, selectedIndex: Int, itemCount: Int) {
    LaunchedEffect(selectedIndex, itemCount) {
        if (itemCount == 0) return@LaunchedEffect
        val visible = listState.layoutInfo.visibleItemsInfo
        val first = visible.firstOrNull()?.index ?: 0
        val last = visible.lastOrNull()?.index ?: 0
        val target = (selectedIndex - 3).coerceAtLeast(0)
        if (visible.isEmpty() || selectedIndex <= first || selectedIndex >= last - 1) {
            if (kotlin.math.abs(target - first) > 12) {
                listState.scrollToItem(target)
            } else {
                listState.animateScrollToItem(target)
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SidePanelHeader(title: String, accent: Boolean) {
    Text(
        text = title.uppercase(),
        style = LiveType.SectionTag.copy(
            color = if (accent) liveAccent() else LiveColors.FgMute,
            fontSize = 11.sp,
            letterSpacing = 1.sp,
            fontWeight = FontWeight.Bold,
        ),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(start = 12.dp, bottom = 10.dp),
    )
}

private val SelectedRowShape = RoundedCornerShape(10.dp)

private fun Modifier.sidePanelRow(selected: Boolean, focused: Boolean): Modifier = this
    .clip(SelectedRowShape)
    .background(if (selected) LiveColors.PanelRaised.copy(alpha = 0.95f) else Color.Transparent)
    .border(
        width = if (selected && focused) 1.5.dp else 0.dp,
        color = if (selected && focused) LiveColors.FocusRing else Color.Transparent,
        shape = SelectedRowShape,
    )

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SidePanelGroupsColumn(
    categories: List<LiveCategory>,
    selectedIndex: Int,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = (selectedIndex - 3).coerceAtLeast(0))
    FollowSelection(listState, selectedIndex, categories.size)
    Column(modifier = modifier) {
        SidePanelHeader(stringResource(R.string.channel_categories), accent = true)
        LazyColumn(
            state = listState,
            verticalArrangement = Arrangement.spacedBy(2.dp),
            contentPadding = PaddingValues(bottom = 16.dp),
        ) {
            itemsIndexed(categories, key = { _, cat -> cat.id }) { index, category ->
                val selected = index == selectedIndex
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(42.dp)
                        .sidePanelRow(selected, focused = true)
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = liveCategoryLabel(category.label),
                        style = LiveType.CatLabel.copy(
                            color = if (selected) LiveColors.Fg else LiveColors.FgDim,
                            fontSize = 14.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (category.count > 0) {
                        Text(
                            text = category.count.toString(),
                            style = LiveType.NumberMono.copy(color = LiveColors.FgMute, fontSize = 11.sp),
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SidePanelChannelsColumn(
    title: String,
    channels: List<EnrichedChannel>,
    selectedIndex: Int,
    playingChannelId: String?,
    nowNextMap: Map<String, IptvNowNext>,
    focused: Boolean,
    compact: Boolean,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = (selectedIndex - 3).coerceAtLeast(0))
    FollowSelection(listState, selectedIndex, channels.size)
    Column(modifier = modifier) {
        SidePanelHeader(title, accent = focused)
        if (channels.isEmpty()) {
            Text(
                text = stringResource(R.string.live_empty_no_channels_category),
                style = LiveType.CellTitle.copy(color = LiveColors.FgMute, fontSize = 13.sp),
                modifier = Modifier.padding(12.dp),
            )
            return@Column
        }
        LazyColumn(
            state = listState,
            verticalArrangement = Arrangement.spacedBy(2.dp),
            contentPadding = PaddingValues(bottom = 16.dp),
        ) {
            itemsIndexed(channels, key = { _, ch -> ch.id }) { index, channel ->
                val selected = index == selectedIndex
                val now = nowNextMap[channel.id]?.now
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        // Compact (day programme open on the right): a bit shorter, still room for the programme airing now.
                        .height(if (compact) 54.dp else 58.dp)
                        .sidePanelRow(selected, focused)
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = channel.number.toString(),
                        style = LiveType.NumberMono.copy(
                            color = if (selected) liveAccent() else LiveColors.FgMute,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        modifier = Modifier.width(34.dp),
                    )
                    Box(
                        modifier = Modifier
                            .width(48.dp)
                            .height(32.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(LiveColors.Panel),
                        contentAlignment = Alignment.Center,
                    ) {
                        ChannelLogo(channel = channel, size = 30.dp)
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (channel.id == playingChannelId) {
                                Icon(
                                    imageVector = Icons.Default.PlayArrow,
                                    contentDescription = null,
                                    tint = liveAccent(),
                                    modifier = Modifier.size(14.dp).padding(end = 2.dp),
                                )
                            }
                            Text(
                                text = channel.name,
                                style = LiveType.ChannelName.copy(
                                    color = if (selected) LiveColors.Fg else LiveColors.FgDim,
                                    fontSize = 13.sp,
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (now != null) {
                            Text(
                                text = now.title,
                                style = LiveType.ProgramTitle.copy(color = LiveColors.FgMute, fontSize = 11.sp),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            progressOf(now)?.let { progress ->
                                Spacer(modifier = Modifier.height(3.dp))
                                LinearProgressIndicator(
                                    progress = { progress },
                                    modifier = Modifier.fillMaxWidth().height(2.dp).clip(RoundedCornerShape(1.dp)),
                                    color = liveAccent(),
                                    trackColor = LiveColors.Divider,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SidePanelEpgColumn(
    channel: EnrichedChannel,
    programs: List<IptvProgram>,
    selectedIndex: Int,
    daysBack: Int,
    maxDaysBack: Int,
    nowMillis: Long,
    modifier: Modifier = Modifier,
) {
    val listState = remember(channel.id, daysBack) {
        LazyListState(firstVisibleItemIndex = (selectedIndex - 3).coerceAtLeast(0))
    }
    FollowSelection(listState, selectedIndex, programs.size)
    Column(modifier = modifier) {
        // Day switcher: Left goes toward today, Right further back.
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 4.dp, bottom = 10.dp),
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                contentDescription = null,
                tint = LiveColors.FgMute,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = "${channel.name} · ${sidePanelDayLabel(daysBack, nowMillis)}".uppercase(),
                style = LiveType.SectionTag.copy(
                    color = liveAccent(),
                    fontSize = 11.sp,
                    letterSpacing = 1.sp,
                    fontWeight = FontWeight.Bold,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = if (daysBack < maxDaysBack) LiveColors.Fg else LiveColors.FgMute.copy(alpha = 0.3f),
                modifier = Modifier.size(18.dp),
            )
        }
        if (programs.isEmpty()) {
            Text(
                text = stringResource(R.string.live_side_panel_no_programmes_day),
                style = LiveType.BodySynopsis.copy(color = LiveColors.FgDim, fontSize = 13.sp),
                modifier = Modifier.padding(12.dp),
            )
            return@Column
        }
        LazyColumn(
            state = listState,
            verticalArrangement = Arrangement.spacedBy(2.dp),
            contentPadding = PaddingValues(bottom = 16.dp),
        ) {
            itemsIndexed(
                programs,
                key = { _, p -> "${p.startUtcMillis}|${p.endUtcMillis}|${p.title}" },
            ) { index, program ->
                SidePanelProgramRow(
                    program = program,
                    state = sidePanelProgramState(channel.source, program, nowMillis),
                    selected = index == selectedIndex,
                    showSynopsis = index == selectedIndex,
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SidePanelProgramRow(
    program: IptvProgram,
    state: SidePanelProgramState,
    selected: Boolean,
    showSynopsis: Boolean,
) {
    val live = state == SidePanelProgramState.Live
    val dimmed = state == SidePanelProgramState.Future || state == SidePanelProgramState.PastUnavailable
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .sidePanelRow(selected, focused = true)
            .then(
                if (live && !selected) {
                    Modifier.background(liveAccent().copy(alpha = 0.12f), SelectedRowShape)
                } else Modifier
            )
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = formatClock(program.startUtcMillis),
            style = LiveType.TimeMono.copy(
                color = if (live) liveAccent() else if (dimmed) LiveColors.FgMute else LiveColors.FgDim,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
            ),
            modifier = Modifier.width(44.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = program.title,
                style = LiveType.ProgramTitle.copy(
                    color = if (dimmed) LiveColors.FgMute else LiveColors.Fg,
                    fontSize = 14.sp,
                    fontWeight = if (live || selected) FontWeight.Bold else FontWeight.Medium,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (live) {
                progressOf(program)?.let { progress ->
                    Spacer(modifier = Modifier.height(4.dp))
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(1.5.dp)),
                        color = liveAccent(),
                        trackColor = LiveColors.Divider,
                    )
                }
            }
            if (showSynopsis && !program.description.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = program.description,
                    style = LiveType.BodySynopsis.copy(color = LiveColors.FgDim, fontSize = 11.sp, lineHeight = 15.sp),
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        when (state) {
            SidePanelProgramState.Live -> SidePanelBadge(stringResource(R.string.live_badge_live), Color.White, LiveColors.LiveRed)
            SidePanelProgramState.PastPlayable -> Icon(
                imageVector = Icons.Default.Replay,
                contentDescription = null,
                tint = liveAccent(),
                modifier = Modifier.size(18.dp),
            )
            else -> Unit
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SidePanelBadge(label: String, fg: Color, bg: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(bg)
            .padding(horizontal = 6.dp, vertical = 2.dp),
    ) {
        Text(label, style = LiveType.Badge.copy(color = fg, fontSize = 9.sp), maxLines = 1)
    }
}

private val sidePanelDateFormatter: DateTimeFormatter =
    DateTimeFormatter.ofPattern("EEE d MMM", Locale.getDefault())

@Composable
private fun sidePanelDayLabel(daysBack: Int, nowMillis: Long): String = when (daysBack) {
    0 -> stringResource(R.string.live_label_today)
    1 -> stringResource(R.string.live_label_yesterday)
    2 -> stringResource(R.string.live_label_day_before_yesterday)
    else -> sidePanelDateFormatter.format(
        Instant.ofEpochMilli(nowMillis).atZone(ZoneId.systemDefault()).toLocalDate().minusDays(daysBack.toLong())
    )
}
