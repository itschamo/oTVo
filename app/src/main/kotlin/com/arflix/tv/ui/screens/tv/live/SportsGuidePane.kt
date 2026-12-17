package com.arflix.tv.ui.screens.tv.live

import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SportsSoccer
import androidx.compose.material.icons.filled.SportsBasketball
import androidx.compose.material.icons.filled.SportsTennis
import androidx.compose.material.icons.filled.SportsMma
import androidx.compose.material.icons.filled.SportsFootball
import androidx.compose.material.icons.filled.SportsCricket
import androidx.compose.material.icons.filled.SportsBaseball
import androidx.compose.material.icons.filled.SportsHockey
import androidx.compose.material.icons.filled.SportsMotorsports
import androidx.compose.material.icons.filled.SportsRugby
import androidx.compose.material.icons.filled.SportsGolf
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material.icons.filled.ViewList
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import androidx.compose.ui.platform.LocalDensity
import com.arflix.tv.R
import com.arflix.tv.data.model.IptvChannel
import com.arflix.tv.ui.focus.mirrorHorizontalForRtl
import com.arflix.tv.ui.theme.ArflixTypography
import com.arflix.tv.ui.theme.TextPrimary
import androidx.compose.ui.unit.LayoutDirection
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Date
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.animation.core.tween
import androidx.compose.ui.zIndex

/** Shared day label formatter for sports cards — was allocated per card per compose. */
private val sportsDayFormat: java.time.format.DateTimeFormatter =
    java.time.format.DateTimeFormatter.ofPattern("EEE d MMM", java.util.Locale.getDefault())

internal const val SPORTS_GUIDE_CATEGORY = "sports-hub"

/**
 * The last Sports rows built in this process, so reopening Sports doesn't start
 * from a spinner. Reused only for the same events (matched by id and start), so a
 * different playlist or profile never shows someone else's rows.
 */
internal object SportsPresentationCache {
    @Volatile private var key: List<String>? = null
    @Volatile private var rows: List<SportsGuideRow>? = null
    @Volatile private var options: SportsViewOptions = SportsViewOptions()

    internal fun keyOf(events: List<SportsGuideEvent>): List<String> =
        events.map { it.id + "@" + it.programme.startUtcMillis }

    fun rowsFor(events: List<SportsGuideEvent>, view: SportsViewOptions = SportsViewOptions()): List<SportsGuideRow>? {
        if (events.isEmpty()) return null
        val cached = rows ?: return null
        return cached.takeIf { key == keyOf(events) && options == view }
    }

    fun store(events: List<SportsGuideEvent>, built: List<SportsGuideRow>, view: SportsViewOptions = SportsViewOptions()) {
        if (events.isEmpty() || built.isEmpty()) return
        rows = built
        key = keyOf(events)
        options = view
    }

    internal fun clear() { key = null; rows = null }
}
internal const val SPORTS_CHANNEL_CATEGORY = "g-sports"

/** Sports the viewer hid from the Sports screen, kept on this device. */
internal object SportsHiddenPrefs {
    private const val FILE = "arvio_sports_prefs"
    private const val KEY = "hidden_sports"

    fun load(context: android.content.Context): Set<GuideSport> =
        context.getSharedPreferences(FILE, android.content.Context.MODE_PRIVATE)
            .getStringSet(KEY, emptySet()).orEmpty()
            .mapNotNull { name -> GuideSport.entries.firstOrNull { it.name == name } }.toSet()

    /** Bumped on every change, so the sports calendar reloads (newly checked) or purges (unchecked) its leagues. */
    val changes = kotlinx.coroutines.flow.MutableStateFlow(0)

    fun save(context: android.content.Context, hidden: Set<GuideSport>) {
        context.getSharedPreferences(FILE, android.content.Context.MODE_PRIVATE).edit()
            .putStringSet(KEY, hidden.mapTo(HashSet()) { it.name }).apply()
        changes.value++
    }

    private const val ONBOARDING_KEY = "sports_onboarding_completed"

    /** False until the sport picker shown on the very first Sports visit is validated or closed. */
    fun sportsOnboardingCompleted(context: android.content.Context): Boolean =
        context.getSharedPreferences(FILE, android.content.Context.MODE_PRIVATE).getBoolean(ONBOARDING_KEY, false)

    fun completeSportsOnboarding(context: android.content.Context) {
        context.getSharedPreferences(FILE, android.content.Context.MODE_PRIVATE).edit().putBoolean(ONBOARDING_KEY, true).apply()
    }
}

/** How much the focused Sports card grows (spacing between cards leaves room for it). */
internal const val SPORTS_CARD_FOCUS_SCALE = 1.04f

/**
 * Gives the match guide a home, preferring the one right next to the sport it
 * belongs to.
 *
 * When the playlist has a "Sports · Global" channel list, the guide goes inside
 * "All Channels" immediately before it: one is the fixtures, the other the
 * channels, and split across two levels they read as duplicates of each other.
 * Without that list — sport from addons, or an empty playlist — there is nothing
 * to sit beside, so the guide stays a top-level row and remains reachable.
 *
 * The label stays in English so grouping and comparison keep working;
 * liveCategoryLabel() localizes it at render time like the other categories.
 *
 * Applying this twice changes nothing.
 */
internal fun LiveCategoryTree.withSportsDestination(): LiveCategoryTree {
    val guide = LiveCategory(SPORTS_GUIDE_CATEGORY, "Sports", 0, CategoryIcon.Sport)
    val withoutGuide = top.filterNot { it.id == SPORTS_GUIDE_CATEGORY }.map { category ->
        if (category.id != "all") category
        else category.copy(children = category.children.filterNot { it.id == SPORTS_GUIDE_CATEGORY })
    }
    val beside = withoutGuide.any { category ->
        category.id == "all" && category.children.any { it.id == SPORTS_CHANNEL_CATEGORY }
    }
    if (!beside) {
        // No sports channels to pair with, so keep it at the top level where the
        // sports addons can still be reached.
        val all = withoutGuide.indexOfFirst { it.id == "all" }
        return copy(
            top = if (all < 0) withoutGuide + guide
            else withoutGuide.take(all + 1) + guide + withoutGuide.drop(all + 1),
        )
    }
    return copy(
        top = withoutGuide.map { category ->
            if (category.id != "all") category
            else category.copy(
                children = category.children.flatMap { child ->
                    if (child.id != SPORTS_CHANNEL_CATEGORY) listOf(child) else listOf(guide, child)
                },
            )
        },
    )
}

@Composable
internal fun SportsGuidePane(
    events: List<SportsGuideEvent>,
    now: Long,
    loading: Boolean,
    focusSignal: Int,
    onContentFocused: () -> Unit,
    onOpenCategories: () -> Unit,
    onPlay: (IptvChannel) -> Unit,
    modifier: Modifier = Modifier,
    failed: Boolean = false,
    onRetry: () -> Unit = {},
    providerNames: Map<String, String> = emptyMap(),
    sidebarOpen: Boolean = false,
    clockFormat: String? = null,
    showHeader: Boolean = true,
    onOpenSearch: (() -> Unit)? = null,
    resolveAddon: suspend (com.arflix.tv.data.model.SportsAddonEvent) -> List<com.arflix.tv.data.repository.SportsAddonStream> = { emptyList() },
    onPlayAddon: (com.arflix.tv.data.model.SportsAddonEvent, com.arflix.tv.data.repository.SportsAddonStream) -> Unit = { _, _ -> },
    /** False drops the large focused-event banner above the rows. */
    showPreview: Boolean = true,
    /** Builds the rows instead of the Sports grouping (smart sections); runs on Dispatchers.Default. */
    rowBuilder: ((List<SportsGuideEvent>, Long) -> List<SportsGuideRow>)? = null,
) {
    // Only a schedule refresh consumes this order. Focus alone must not rebuild
    // every catalogue and invalidate all visible lazy rows.
    val focusedOrder = remember { arrayOfNulls<Pair<String, List<String>>>(1) }
    // Reopening Sports shows the rows from the last visit straight away (when they
    // were built from the same events) instead of a spinner, then refreshes them.
    val prefsContext = LocalContext.current.applicationContext
    var hiddenSports by remember { mutableStateOf(SportsHiddenPrefs.load(prefsContext)) }
    // First Sports visit after install: the sport picker opens by itself (never for smart sections).
    var showSportsFilter by remember { mutableStateOf(rowBuilder == null && !SportsHiddenPrefs.sportsOnboardingCompleted(prefsContext)) }
    var selectedLeagues by remember { mutableStateOf(SportsViewPrefs.leagues(prefsContext)) }
    var calendarView by remember { mutableStateOf(SportsViewPrefs.calendar(prefsContext)) }
    val viewOptions = SportsViewOptions(hiddenSports, selectedLeagues, calendarView)
    val calendarLabels = SportsCalendarLabels(
        live = stringResource(R.string.live_badge_live),
        today = stringResource(R.string.live_label_today),
        tomorrow = stringResource(R.string.live_label_tomorrow),
    )
    // The process-wide cache holds only the Sports rows; smart sections rebuild cheaply instead.
    val cachedPresentation = remember(events, viewOptions) {
        if (rowBuilder == null) SportsPresentationCache.rowsFor(events, viewOptions) else null
    }
    var presentationRows by remember { mutableStateOf(cachedPresentation.orEmpty()) }
    var presentationLoading by remember { mutableStateOf(cachedPresentation == null) }
    LaunchedEffect(events, now, viewOptions) {
        if (presentationRows.isEmpty()) presentationLoading = true
        try {
            val view = viewOptions
            val built = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                // Picked championships all show in their sport's section; no per-championship menu.
                // Unchecked sports are dropped here, so their cards (and artwork lookups) never exist.
                val picked = events.filter { it.sport !in view.hidden && sportsLeagueAllowed(it, view.leagues) }
                // An image failure must not remove/reparent the focused lazy item.
                rowBuilder?.invoke(events, now)
                    ?: if (view.calendar) sportsCalendarRows(picked, now, view.hidden, calendarLabels)
                    else sportsPresentationRows(picked, now, emptySet(), view.hidden)
            }
            if (rowBuilder == null) SportsPresentationCache.store(events, built, view)
            if (built != presentationRows) presentationRows = built
        } finally {
            presentationLoading = false
        }
    }
    val rows = remember(presentationRows) {
        val focusSnapshot = focusedOrder[0]
        val focusOrderRanks = focusSnapshot?.second.orEmpty().withIndex().associate { it.value to it.index }
        presentationRows.map { row ->
            if (row.id == focusSnapshot?.first) {
                row.copy(events = row.events.sortedBy { focusOrderRanks[it.id] ?: Int.MAX_VALUE })
            } else row
        }
    }
    var selected by remember { mutableStateOf<SportsGuideEvent?>(null) }
    // Upcoming match whose reminder dialog is open (long OK on its card).
    var reminderEvent by remember { mutableStateOf<SportsGuideEvent?>(null) }
    val reminders by com.arflix.tv.data.repository.SportsReminders.active.collectAsState()
    LaunchedEffect(Unit) {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.arflix.tv.data.repository.SportsReminders.load(prefsContext) }
    }
    // The game the D-pad is on, shown large above the rows. Only the preview reads it.
    var previewEvent by remember { mutableStateOf<SportsGuideEvent?>(null) }
    var returnFocus by remember { mutableStateOf<FocusRequester?>(null) }
    var showScore by remember { mutableStateOf(false) }
    val firstFocus = remember { FocusRequester() }
    val categoriesFocus = remember { FocusRequester() }
    val sportsFilterFocus = remember { FocusRequester() }
    val listState = rememberLazyListState()
    val rowStates = remember { mutableMapOf<String, LazyListState>() }
    val cardFocus = remember { mutableMapOf<Pair<String, String>, FocusRequester>() }
    val scope = rememberCoroutineScope()
    var navigationJob by remember { mutableStateOf<Job?>(null) }
    var navigationTarget by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var handledFocusSignal by remember { mutableIntStateOf(0) }
    fun leaveCards() {
        navigationJob?.cancel()
        navigationTarget = null
        onOpenCategories()
    }
    val keysByRow = remember(rows) {
        rows.associate { it.id to disambiguatedLazyKeys(it.events) { event -> event.id } }
    }
    fun moveTo(rowIndex: Int, columnIndex: Int) {
        // No rows (error, nothing matched): Down from the header lands on the state's first action.
        // Past the last row (Down on it): stay put, never jump back to the first card.
        val row = rows.getOrNull(rowIndex) ?: run { if (rows.isEmpty()) runCatching { firstFocus.requestFocus() }; return }
        val column = columnIndex.coerceIn(0, row.events.lastIndex)
        val eventKey = keysByRow.getValue(row.id)[column]
        navigationJob?.cancel()
        navigationTarget = rowIndex to column
        // Already attached targets react in this key event, not after a scroll animation.
        val focusedImmediately = cardFocus[row.id to eventKey]?.let { runCatching { it.requestFocus() }.isSuccess } == true
        navigationJob = scope.launch {
            // Materialize the target before requesting focus. Compose 1.6's
            // beyond-bounds focus search can inspect a recycled row's coordinates.
            val verticalLayout = listState.layoutInfo
            val visibleRow = verticalLayout.visibleItemsInfo.firstOrNull { it.index == rowIndex }
            suspend fun reveal(state: LazyListState, index: Int) {
                val layout = state.layoutInfo
                val item = layout.visibleItemsInfo.firstOrNull { it.index == index }
                if (item == null) state.scrollToItem(index)
                else {
                    val delta = when {
                        item.offset < layout.viewportStartOffset -> item.offset - layout.viewportStartOffset
                        item.offset + item.size > layout.viewportEndOffset -> item.offset + item.size - layout.viewportEndOffset
                        else -> 0
                    }
                    if (delta != 0) state.animateScrollBy(delta.toFloat(), tween(100))
                }
            }
            // Scrolling may continue after focus moves; new keys replace this job.
            launch { reveal(listState, rowIndex) }
            if (visibleRow == null) withFrameNanos { }
            rowStates[row.id]?.let { horizontal ->
                launch { reveal(horizontal, column) }
            }
            if (!focusedImmediately) repeat(8) {
                withFrameNanos { }
                val requester = cardFocus[row.id to eventKey]
                if (requester != null && runCatching { requester.requestFocus() }.isSuccess) {
                    navigationTarget = null
                    return@launch
                }
            }
            navigationTarget = null
        }
    }
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val touch = com.arflix.tv.util.LocalDeviceType.current.isTouchDevice()
    val narrow = configuration.screenWidthDp < 600
    val timeFormat = remember(context, clockFormat) {
        if (clockFormat == null) android.text.format.DateFormat.getTimeFormat(context)
        else java.text.SimpleDateFormat(if (clockFormat == "12h") "h:mm a" else "HH:mm", java.util.Locale.getDefault())
    }
    val today = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalDate()
    // Resolved up here because eventTime() is a plain local function, not a composable.
    val labelLive = stringResource(R.string.live_badge_live)
    val labelOnAir = stringResource(R.string.live_sports_badge_on_air)
    val labelScheduledNow = stringResource(R.string.live_sports_badge_scheduled_now)
    val labelToday = stringResource(R.string.live_label_today)
    val labelTomorrow = stringResource(R.string.live_label_tomorrow)
    fun eventTime(event: SportsGuideEvent): String {
        if (event.isConfirmedLive(now) || (event.channelOnly && event.isOnAir(now))) return labelLive
        if (event.isOnAir(now)) return labelOnAir
        if (event.isScheduledNow(now)) return labelScheduledNow
        val date = Instant.ofEpochMilli(event.programme.startUtcMillis).atZone(ZoneId.systemDefault())
        val day = when (date.toLocalDate()) {
            today -> labelToday
            today.plusDays(1) -> labelTomorrow
            else -> date.format(sportsDayFormat)
        }
        return "$day ${timeFormat.format(Date(event.programme.startUtcMillis))}"
    }
    LaunchedEffect(focusSignal, rows.isEmpty(), sidebarOpen) {
        if (!touch && focusSignal > handledFocusSignal && rows.isNotEmpty() && !sidebarOpen) {
            // Lazy cards are attached after the drawer starts its layout transition.
            withFrameNanos { }
            withFrameNanos { }
            if (focusSignal > handledFocusSignal) runCatching { firstFocus.requestFocus() }
        }
    }
    LaunchedEffect(selected) {
        if (!touch && selected == null) returnFocus?.let { runCatching { it.requestFocus() } }
    }
    CompositionLocalProvider(LocalTextStyle provides LocalTextStyle.current.copy(fontFamily = LiveFontFamily)) {
    BoxWithConstraints(modifier.fillMaxSize().background(LiveColors.Bg)) {
    // Use full-screen dimensions so opening the drawer never resizes loaded artwork.
    val viewport = configuration.screenWidthDp.dp
    val cardWidth = if (narrow) {
        180.dp
    } else {
        val columns = when {
            viewport >= 850.dp -> 5
            viewport >= 620.dp -> 3
            else -> 2
        }
        (viewport - 36.dp - 12.dp * (columns - 1)) / columns
    }
    // Art fills the card's width inside its 2.dp padding, at 16:9.
    val cardArtSize = remember(cardWidth) {
        val width = cardWidth - 4.dp
        androidx.compose.ui.unit.DpSize(width, width * 9f / 16f)
    }
    Column(Modifier.fillMaxSize()) {
        if (showHeader) {
            if (!sidebarOpen) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.back),
                        tint = TextPrimary,
                        modifier = Modifier
                            .focusRequester(categoriesFocus)
                            .onPreviewKeyEvent { key ->
                                if (key.key == Key.DirectionDown && key.type == KeyEventType.KeyDown) {
                                    moveTo(0, 0); true
                                } else false
                            }
                            .clickable(onClick = onOpenCategories)
                            .padding(end = 16.dp)
                            .size(28.dp),
                    )
                    Text(
                        text = stringResource(R.string.live_quick_sports),
                        style = ArflixTypography.heroTitle.copy(fontSize = 24.sp),
                        color = TextPrimary,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (onOpenSearch != null) {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = stringResource(R.string.search),
                            tint = TextPrimary,
                            modifier = Modifier
                                .size(28.dp)
                                .clickable(onClick = onOpenSearch),
                        )
                    }
                    var calendarFocused by remember { mutableStateOf(false) }
                    Icon(
                        imageVector = if (calendarView) Icons.Default.ViewList else Icons.Default.CalendarMonth,
                        contentDescription = stringResource(if (calendarView) R.string.live_sports_by_sport else R.string.live_sports_calendar),
                        tint = if (calendarFocused) Color.Black else if (calendarView) liveAccent() else TextPrimary,
                        modifier = Modifier
                            .padding(start = 16.dp)
                            .onFocusChanged { calendarFocused = it.isFocused }
                            .onPreviewKeyEvent { key ->
                                if (key.key == Key.DirectionDown && key.type == KeyEventType.KeyDown) {
                                    moveTo(0, 0); true
                                } else false
                            }
                            .background(if (calendarFocused) Color.White else Color.Transparent, RoundedCornerShape(50))
                            .clickable {
                                calendarView = !calendarView
                                SportsViewPrefs.saveCalendar(prefsContext, calendarView)
                            }
                            .padding(4.dp)
                            .size(24.dp),
                    )
                    var filterFocused by remember { mutableStateOf(false) }
                    Icon(
                        imageVector = Icons.Default.Tune,
                        contentDescription = stringResource(R.string.live_sports_hide_sports),
                        tint = if (filterFocused) Color.Black else if (hiddenSports.isNotEmpty() || selectedLeagues.isNotEmpty()) liveAccent() else TextPrimary,
                        modifier = Modifier
                            .padding(start = 16.dp)
                            .focusRequester(sportsFilterFocus)
                            .onFocusChanged { filterFocused = it.isFocused }
                            .onPreviewKeyEvent { key ->
                                if (key.key == Key.DirectionDown && key.type == KeyEventType.KeyDown) {
                                    moveTo(0, 0); true
                                } else false
                            }
                            .background(if (filterFocused) Color.White else Color.Transparent, RoundedCornerShape(50))
                            .clickable { showSportsFilter = true }
                            .padding(4.dp)
                            .size(24.dp),
                    )
                }
            } else {
                Row(
                    Modifier.heightIn(min = 38.dp).padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(stringResource(R.string.live_quick_sports), color = LiveColors.Fg, fontSize = 18.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        if (showSportsFilter) SportsHideDialog(
            sports = remember(events, hiddenSports) {
                (prioritySports + events.map { it.sport }.distinct().sortedBy { it.title } + hiddenSports).distinct()
            },
            hidden = hiddenSports,
            onToggle = { sport ->
                hiddenSports = if (sport in hiddenSports) hiddenSports - sport else hiddenSports + sport
                SportsHiddenPrefs.save(prefsContext, hiddenSports)
            },
            selectedLeagues = selectedLeagues,
            onToggleLeague = { league ->
                selectedLeagues = if (league.key in selectedLeagues) selectedLeagues - league.key else selectedLeagues + league.key
                SportsViewPrefs.saveLeagues(prefsContext, selectedLeagues)
            },
            onDismiss = {
                showSportsFilter = false
                SportsHiddenPrefs.completeSportsOnboarding(prefsContext)
                scope.launch { withFrameNanos { }; runCatching { sportsFilterFocus.requestFocus() } }
            },
        )
        val isProcessing = loading || presentationLoading
        if (rows.isEmpty()) {
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally) {
                if (isProcessing) {
                    CircularProgressIndicator(color = liveAccent(), modifier = Modifier.size(28.dp))
                    Text(
                        text = stringResource(R.string.live_sports_reading_schedule),
                        color = LiveColors.FgDim,
                        modifier = Modifier.padding(14.dp),
                    )
                } else {
                    Icon(Icons.Default.SportsSoccer, null, tint = LiveColors.FgDim, modifier = Modifier.size(36.dp))
                    Text(
                        text = if (failed) stringResource(R.string.live_sports_schedule_unavailable)
                        else if (events.any { it.sport !in hiddenSports && sportsLeagueAllowed(it, selectedLeagues) && it.hasChannels(now) && (it.isOnAir(now) || it.programme.startUtcMillis > now) }) stringResource(R.string.live_sports_artwork_unavailable)
                        else stringResource(R.string.live_sports_no_events_matched),
                        color = LiveColors.FgDim,
                        modifier = Modifier.padding(14.dp),
                    )
                    // Real focus targets: the focus starts on Retry (the main action), OK runs it.
                    // Same rule as the first card: only when Sports asked for the focus, never taken from the side navigation.
                    if (!touch) LaunchedEffect(focusSignal, sidebarOpen) {
                        if (focusSignal > handledFocusSignal && !sidebarOpen) { withFrameNanos { }; runCatching { firstFocus.requestFocus() } }
                    }
                    val actionFocused = { handledFocusSignal = focusSignal; onContentFocused() }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        SportsStateAction(stringResource(R.string.retry), onRetry, actionFocused, Modifier.focusRequester(firstFocus))
                        SportsStateAction(stringResource(R.string.live_groups_title), onOpenCategories, actionFocused)
                    }
                }
            }
        } else Column(Modifier.fillMaxSize()) {
            if (showPreview && !touch && !narrow) SportsFocusPreview(
                eventProvider = {
                    val current = previewEvent
                    current?.let { focusedEvent -> rows.firstNotNullOfOrNull { row -> row.events.firstOrNull { it.id == focusedEvent.id } } }
                        ?: rows.firstOrNull()?.events?.firstOrNull()
                },
                timeLabel = ::eventTime,
                isLive = { it.isOnAir(now) },
                hasReminder = { it.id in reminders },
                channelNames = { event ->
                    // One name per channel, not its FHD/HD/SD copies.
                    sportsChannelVariants(((if (event.isOnAir(now)) event.availableChannels(now) else event.channels) + event.possibleChannels)
                        .distinctBy { it.id }).map { com.arflix.tv.util.StreamName.display(it.first().name) }
                },
            )
            LazyColumn(Modifier.weight(1f).fillMaxWidth().testTag("sports-guide-list"), state = listState, contentPadding = PaddingValues(bottom = 24.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()),
            verticalArrangement = Arrangement.spacedBy(2.dp)) {
            val rowKeys = disambiguatedLazyKeys(rows) { it.id }
            itemsIndexed(rows, key = { index, _ -> rowKeys[index] }, contentType = { _, _ -> "sports-row" }) { rowIndex, row ->
                val rowState = rememberLazyListState()
                DisposableEffect(row.id, rowState) {
                    rowStates[row.id] = rowState
                    onDispose { rowStates.remove(row.id) }
                }
                Column {
                    Row(Modifier.fillMaxWidth().height(if (narrow) 44.dp else 20.dp).padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(sportsRowTitle(row), color = LiveColors.Fg, fontWeight = FontWeight.Medium, fontSize = 15.sp, lineHeight = 18.sp,
                            modifier = Modifier.weight(1f))
                    }
                    val eventKeys = keysByRow.getValue(row.id)
                    // Inner padding leaves room for the focused card's lift without clipping;
                    // the outer padding shrinks by the same amount so cards stay aligned.
                    LazyRow(Modifier.padding(horizontal = 10.dp), state = rowState, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        itemsIndexed(row.events, key = { index, _ -> eventKeys[index] }, contentType = { _, _ -> "sports-card" }) { index, event ->
                            val itemRequester = remember { FocusRequester() }
                            val requester = if (index == 0 && rowIndex == 0) firstFocus else itemRequester
                            DisposableEffect(row.id, eventKeys[index], requester) {
                                val key = row.id to eventKeys[index]
                                cardFocus[key] = requester
                                onDispose { cardFocus.remove(key) }
                            }
                            var focused by remember { mutableStateOf(false) }
                            val okHeld = remember { booleanArrayOf(false) }
                            // A small lift on the focused card. Read only inside graphicsLayer,
                            // so the animation redraws the card without recomposing or relayout.
                            val focusScale by androidx.compose.animation.core.animateFloatAsState(
                                targetValue = if (focused && !touch && com.arflix.tv.util.PerformanceMode.tier.focusZoom) SPORTS_CARD_FOCUS_SCALE else 1f,
                                animationSpec = tween(140),
                                label = "sportsCardFocusScale",
                            )
                            Column(Modifier.width(cardWidth).testTag("sports-event-card")
                                .zIndex(if (focused) 1f else 0f)
                                .graphicsLayer { scaleX = focusScale; scaleY = focusScale }
                                .focusRequester(requester)
                                .onFocusChanged {
                                    focused = it.isFocused
                                    if (it.isFocused) {
                                        previewEvent = event
                                        handledFocusSignal = focusSignal
                                        onContentFocused()
                                        if (focusedOrder[0]?.first != row.id) {
                                            focusedOrder[0] = row.id to row.events.map { it.id }
                                        }
                                    }
                                }
                                .onPreviewKeyEvent { key ->
                                    val direction = key.key.mirrorHorizontalForRtl(isRtl)
                                    if (key.key == Key.Enter || key.key == Key.DirectionCenter || key.key == Key.NumPadEnter) when {
                                        key.type == KeyEventType.KeyDown && key.nativeKeyEvent.repeatCount == 0 -> { okHeld[0] = false; false }
                                        // Held OK (system key repeat, ~500 ms): reminder dialog for an upcoming match.
                                        key.type == KeyEventType.KeyDown -> {
                                            if (!okHeld[0] && !touch && event.programme.startUtcMillis > System.currentTimeMillis()) {
                                                okHeld[0] = true
                                                navigationJob?.cancel(); navigationTarget = null
                                                reminderEvent = event
                                            }
                                            true
                                        }
                                        // The release of a long press must not also open the match.
                                        else -> okHeld[0].also { okHeld[0] = false }
                                    }
                                    else if (direction !in listOf(Key.DirectionUp, Key.DirectionDown, Key.DirectionLeft, Key.DirectionRight)) false
                                    else {
                                        if (key.type == KeyEventType.KeyDown) when (direction) {
                                            Key.DirectionUp -> if ((navigationTarget?.first ?: rowIndex) > 0) moveTo((navigationTarget?.first ?: rowIndex) - 1, navigationTarget?.second ?: index)
                                                else if (sidebarOpen) leaveCards() else {
                                                    navigationJob?.cancel(); navigationTarget = null
                                                    runCatching { categoriesFocus.requestFocus() }.let { }
                                                }
                                            Key.DirectionDown -> moveTo((navigationTarget?.first ?: rowIndex) + 1, navigationTarget?.second ?: index)
                                            Key.DirectionLeft -> if ((navigationTarget?.second ?: index) == 0) leaveCards() else moveTo(navigationTarget?.first ?: rowIndex, (navigationTarget?.second ?: index) - 1)
                                            Key.DirectionRight -> moveTo(navigationTarget?.first ?: rowIndex, (navigationTarget?.second ?: index) + 1)
                                        }
                                        true
                                    }
                                }
                                .clickable {
                                    navigationJob?.cancel(); navigationTarget = null
                                    returnFocus = requester; showScore = false; selected = event
                                }
                                .padding(2.dp)) {
                                // Schedule rows get the same art card: the generated fallback replaces the old text-only tile.
                                Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).testTag("sports-event-art").clip(RoundedCornerShape(8.dp))) {
                                    EventArtwork(event, Modifier.fillMaxSize(), knownSize = cardArtSize)
                                    val replay = event.isReplay
                                    // The top stays for real live broadcasts and start times; a replay on air shows only its bottom badge.
                                    if (!(replay && event.isOnAir(now))) Row(Modifier.padding(6.dp).background(Color.Black.copy(alpha = .85f), RoundedCornerShape(8.dp))
                                        .padding(horizontal = 5.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                                        if (event.isOnAir(now)) Box(Modifier.padding(end = 4.dp).size(7.dp).background(LiveColors.LiveRed, RoundedCornerShape(50)))
                                        Text(eventTime(event), color = Color.White, fontSize = 10.sp, lineHeight = 12.sp)
                                    }
                                    if (replay) Text(stringResource(R.string.live_sports_badge_replay), color = Color.White, fontSize = 10.sp, lineHeight = 12.sp,
                                        fontWeight = FontWeight.Bold, maxLines = 1,
                                        modifier = Modifier.align(Alignment.BottomStart).padding(6.dp).testTag("sports-replay-badge")
                                            .background(Color(0xFF1F4FA8).copy(alpha = .92f), RoundedCornerShape(8.dp)).padding(horizontal = 6.dp, vertical = 2.dp))
                                    if (event.id in reminders) ReminderBell(Modifier.align(Alignment.TopEnd).padding(6.dp))
                                    Box(Modifier.matchParentSize().liveFocusOutline(focused, 4.dp))
                                }
                                Text(event.title, color = LiveColors.Fg, fontSize = if (touch) 14.sp else 11.sp, lineHeight = if (touch) 18.sp else 14.sp, fontWeight = FontWeight.Medium,
                                    minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(top = 4.dp))
                                // In the sport's own row its name only takes the competition's room.
                                val competitionLine = listOfNotNull(event.sport.title.takeIf { rowBuilder == null && row.id.removeSuffix("-schedule") != event.sport.name },
                                    event.competition).joinToString(" · ")
                                if (touch) Text(competitionLine,
                                    color = LiveColors.FgDim, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Row(Modifier.fillMaxWidth().height(if (touch) 24.dp else 14.dp), verticalAlignment = Alignment.CenterVertically) {
                                    if (!touch) Text(competitionLine, color = LiveColors.FgDim, fontSize = 10.sp, lineHeight = 13.sp,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1.5f))
                                    val count = remember(event, now) {
                                        ((if (event.isOnAir(now)) event.availableChannels(now) else event.channels) + event.possibleChannels).distinctBy { it.id }
                                            .distinctBy(::sportsChannelVariantKey).size + event.addonSources.size
                                    }
                                    // oTVo API: the broadcaster it names ("beIN SPORTS 3"), then how many matching channels the IPTV list has.
                                    val broadcaster = event.fixture?.takeIf { event.apiEvent }?.broadcasters?.firstOrNull()?.name
                                    if (count > 0 || broadcaster != null) {
                                        Icon(Icons.Default.Tv, null, tint = LiveColors.FgDim, modifier = Modifier.size(13.dp))
                                        val available = if (count == 0) null else if (event.addonSources.isEmpty()) channelCount(count) else stringResource(R.string.live_sports_source_count, count)
                                        // Capped (weight without fill): a long broadcaster no longer squeezes the competition to « Rugby ·… ».
                                        Text(listOfNotNull(broadcaster, available).joinToString(" · "), color = LiveColors.FgDim, fontSize = if (touch) 12.sp else 9.sp, lineHeight = if (touch) 16.sp else 12.sp,
                                            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 6.dp).weight(1f, fill = false))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        }
    }
    }
    reminderEvent?.let { SportsReminderDialog(it) { reminderEvent = null } }
    val selection = selected
    val event = selection?.let { snapshot -> events.firstOrNull { it.id == snapshot.id } }
    fun dismiss() { selected = null }
    if (selection != null) Dialog(onDismissRequest = ::dismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect {
            window?.addFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            window?.setDimAmount(.65f)
        }
        val onAir = event?.isOnAir(now) == true
        val canOpenChannel = onAir || event?.isScheduledNow(now) == true
        val confirmedChannels = if (onAir) event?.availableChannels(now).orEmpty() else event?.channels.orEmpty()
        val possibleIds = event?.possibleChannels.orEmpty().mapTo(hashSetOf()) { it.id }
        // FHD/HD/SD of one channel: a single row (best copy plays), its qualities listed under the name.
        val channelVariants = remember(confirmedChannels, possibleIds) {
            sportsChannelVariants((confirmedChannels + event?.possibleChannels.orEmpty()).distinctBy { it.id }, possibleIds)
        }
        val sourceChannels = channelVariants.map { it.first() }
        val initialFocus = remember(event?.id) { FocusRequester() }
        LaunchedEffect(event?.id, sourceChannels.isEmpty()) {
            if (touch) return@LaunchedEffect
            // The native dialog window must own focus before Compose assigns its row.
            withFrameNanos { }
            withFrameNanos { }
            runCatching { initialFocus.requestFocus() }
        }
        Column(Modifier.widthIn(max = 586.dp).fillMaxWidth().heightIn(max = configuration.screenHeightDp.dp * .82f)
            .border(1.dp, LiveColors.DividerStrong, RoundedCornerShape(8.dp))
            .clip(RoundedCornerShape(8.dp)).background(LiveColors.Panel).padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                EventArtwork(event ?: selection, Modifier.width(if (narrow) 84.dp else 132.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(8.dp)), caption = false)
                Column(Modifier.weight(1f).padding(start = 14.dp)) {
                    Text(listOfNotNull(event?.let(::eventTime), event?.sport?.title).joinToString("  ·  "),
                        color = LiveColors.FgDim, fontSize = 11.sp)
                    Text(event?.title ?: selection.title, fontSize = 18.sp, lineHeight = 21.sp, maxLines = 2,
                        overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold, color = LiveColors.Fg,
                        modifier = Modifier.padding(top = 7.dp))
                }
                var closeFocused by remember { mutableStateOf(false) }
                Icon(Icons.Default.Close, stringResource(R.string.close), tint = LiveColors.Fg,
                    modifier = Modifier.size(44.dp)
                        .then(if (sourceChannels.isEmpty() && event?.addonSources.orEmpty().isEmpty()) Modifier.focusRequester(initialFocus) else Modifier)
                        .onFocusChanged { closeFocused = it.isFocused }
                        .liveFocusOutline(closeFocused, 4.dp)
                        .clickable(onClick = ::dismiss).padding(10.dp))
            }
            event?.fixture?.let { fixture ->
                Text(listOfNotNull(event.competition, fixture.venue, fixture.round?.let { stringResource(R.string.live_sports_round, it) }).joinToString(" · "),
                    color = LiveColors.FgDim, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 10.dp))
                // Every channel the API names; the list below holds only those found in the IPTV list.
                if (event.apiEvent && fixture.broadcasters.isNotEmpty()) {
                    Text(stringResource(R.string.live_sports_broadcast_on, fixture.broadcasters.joinToString(", ") { it.name }),
                        color = LiveColors.Fg, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 6.dp))
                    if (sourceChannels.isEmpty() && event.addonSources.isEmpty()) Text(stringResource(R.string.live_sports_no_listed_channel),
                        color = LiveColors.FgDim, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
                }
                // Replays (or the live broadcast) of the same event, grouped by the API: the card shows one airing.
                fixture.airings?.takeIf { event.apiEvent && it.isNotEmpty() }?.let { airings ->
                    val format = remember { java.time.format.DateTimeFormatter.ofPattern("EEE d HH:mm", java.util.Locale.getDefault()) }
                    Text(stringResource(R.string.live_sports_other_airings, airings.take(6).joinToString("  ·  ") {
                        "${Instant.ofEpochMilli(it.startsAt).atZone(ZoneId.systemDefault()).format(format)} (${it.name})"
                    }), color = LiveColors.FgDim, fontSize = 11.sp, maxLines = 3, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 4.dp))
                }
                if (fixture.homeScore != null && fixture.awayScore != null && event?.isConfirmedLive(now) == true) {
                    Text(if (showScore) "${fixture.homeScore} : ${fixture.awayScore}" else stringResource(R.string.live_sports_show_score), color = LiveColors.Fg,
                        fontSize = 12.sp, modifier = Modifier.clickable { showScore = !showScore }.padding(vertical = 10.dp))
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 9.dp, bottom = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(if (event?.addonSources.orEmpty().isNotEmpty()) stringResource(R.string.sources) else if (onAir) stringResource(R.string.live_sports_channels) else stringResource(R.string.live_sports_scheduled_channels), fontSize = 14.sp, color = LiveColors.Fg,
                    fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                Text(if (event?.addonSources.orEmpty().isEmpty()) channelCount(sourceChannels.size)
                    else stringResource(R.string.live_sports_source_count, sourceChannels.size + event?.addonSources.orEmpty().size), fontSize = 11.sp, color = LiveColors.FgDim)
            }
            val channelKeys = remember(sourceChannels) { disambiguatedLazyKeys(sourceChannels) { it.id } }
            LazyColumn(Modifier.weight(1f, fill = false).heightIn(max = configuration.screenHeightDp.dp * .55f)) {
                itemsIndexed(sourceChannels, key = { index, _ -> channelKeys[index] }, contentType = { _, _ -> "sports-channel" }) { index, channel ->
                    var focused by remember { mutableStateOf(false) }
                    Row(Modifier.fillMaxWidth().heightIn(min = if (narrow) 48.dp else 40.dp).clip(RoundedCornerShape(8.dp))
                        .then(if (index == 0) Modifier.focusRequester(initialFocus) else Modifier)
                        .border(1.dp, if (focused) Color.White else Color.Transparent, RoundedCornerShape(8.dp))
                        .background(if (focused) LiveColors.FocusBg else Color.Transparent)
                        .onFocusChanged { focused = it.isFocused }
                        // Scheduled channels are browsable with a remote, but cannot play early.
                        .focusable(enabled = !canOpenChannel)
                        .clickable(enabled = canOpenChannel) {
                            val time = System.currentTimeMillis()
                            if (event != null && (event.isOnAir(time) || event.isScheduledNow(time)) && (event.availableChannels(time).any { it.id == channel.id } || channel.id in possibleIds)) { dismiss(); onPlay(channel) }
                        }.padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        val logoChannel = remember(channel) { channel.enrichForFastStartup(0) }
                        ChannelLogo(logoChannel, 30.dp, Modifier.size(if (narrow) 40.dp else 88.dp, 30.dp))
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            Text(channel.name, color = LiveColors.Fg, fontSize = 13.sp, lineHeight = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            val provider = providerNames[channelPlaylistId(channel.id)]
                            val qualities = channelVariants.getOrNull(index)?.takeIf { it.size > 1 }
                                ?.mapNotNull { it.enrichForFastStartup(0).quality.label.ifBlank { null } }?.distinct()?.joinToString("/")
                            Text(listOfNotNull(provider ?: channel.group.orEmpty(), qualities?.ifBlank { null },
                                if (channel.id in possibleIds) stringResource(R.string.live_sports_possible_broadcast) else stringResource(R.string.live_sports_guide_match)).joinToString(" · "), color = LiveColors.FgDim, fontSize = 10.sp, lineHeight = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        val enriched = remember(channel) { channel.enrich(0) }
                        if (enriched.quality != Quality.UNKNOWN) PickerBadge(enriched.quality.label)
                        // EN was a guessed fallback, not provider metadata.
                        channel.language?.takeIf { it.isNotBlank() }?.let { PickerBadge(it.uppercase()) }
                        Icon(if (focused) Icons.Default.PlayArrow else Icons.Outlined.ChevronRight, null,
                            tint = LiveColors.Fg, modifier = Modifier.padding(start = 12.dp).size(18.dp))
                    }
                    Box(Modifier.fillMaxWidth().height(1.dp).background(LiveColors.Divider))
                }
                items(event?.addonSources.orEmpty(), key = { "addon:${it.key}" }, contentType = { "SportsGuidePane.event" }) { source ->
                    SportsAddonSourceRow(source, (canOpenChannel || source.isLive(now)) && (source.startsAt == null || source.startsAt <= now), resolveAddon,
                        if (sourceChannels.isEmpty() && source == event?.addonSources?.firstOrNull()) initialFocus else null) { stream ->
                        onPlayAddon(source, stream)
                        dismiss()
                    }
                }
            }
            if (sourceChannels.isEmpty() && event?.addonSources.orEmpty().isEmpty()) Text(stringResource(R.string.live_sports_no_matching_channels), color = LiveColors.FgDim,
                fontSize = 12.sp, modifier = Modifier.padding(vertical = 20.dp))
            if (event == null) Text(stringResource(R.string.live_sports_event_gone), color = LiveColors.FgDim)
        }
    }
    }
}

/** Checklist of sports; a toggled sport leaves or rejoins the rows at once. */
@Composable
private fun SportsHideDialog(
    sports: List<GuideSport>,
    hidden: Set<GuideSport>,
    onToggle: (GuideSport) -> Unit,
    onDismiss: () -> Unit,
    selectedLeagues: Set<String> = emptySet(),
    onToggleLeague: (SportsLeague) -> Unit = {},
) {
    Dialog(onDismissRequest = onDismiss) {
        val firstFocus = remember { FocusRequester() }
        LaunchedEffect(Unit) { withFrameNanos { }; runCatching { firstFocus.requestFocus() } }
        Column(
            Modifier.width(360.dp).heightIn(max = 520.dp).background(LiveColors.Panel, RoundedCornerShape(10.dp))
                .border(1.dp, LiveColors.DividerStrong, RoundedCornerShape(10.dp)).padding(12.dp)
        ) {
            Text(stringResource(R.string.live_sports_hide_sports), color = LiveColors.Fg, fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 8.dp, bottom = 8.dp))
            androidx.compose.foundation.lazy.LazyColumn {
                itemsIndexed(sports, key = { _, sport -> sport.name }) { index, sport ->
                    var focused by remember { mutableStateOf(false) }
                    val visible = sport !in hidden
                    Column {
                    Row(
                        Modifier.fillMaxWidth()
                            .then(if (index == 0) Modifier.focusRequester(firstFocus) else Modifier)
                            .onFocusChanged { focused = it.isFocused }
                            .background(if (focused) Color.White else Color.Transparent, RoundedCornerShape(6.dp))
                            .clickable { onToggle(sport) }
                            .padding(horizontal = 10.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(sport.title, color = if (focused) Color.Black else LiveColors.Fg, fontSize = 14.sp,
                            modifier = Modifier.weight(1f))
                        Icon(
                            if (visible) Icons.Default.CheckBox else Icons.Default.CheckBoxOutlineBlank,
                            contentDescription = stringResource(if (visible) R.string.live_sports_shown else R.string.live_sports_hidden),
                            tint = if (focused) Color.Black else if (visible) liveAccent() else LiveColors.FgDim,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    // The sport's championships, picked right here: every picked one shows in the
                    // sport's section; none picked shows them all.
                    if (visible) sportsLeaguesFor(sport).forEach { league ->
                        var leagueFocused by remember { mutableStateOf(false) }
                        val picked = league.key in selectedLeagues
                        Row(
                            Modifier.fillMaxWidth()
                                .onFocusChanged { leagueFocused = it.isFocused }
                                .background(if (leagueFocused) Color.White else Color.Transparent, RoundedCornerShape(6.dp))
                                .clickable { onToggleLeague(league) }
                                .padding(start = 28.dp, end = 10.dp, top = 7.dp, bottom = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(league.name, color = if (leagueFocused) Color.Black else LiveColors.FgDim, fontSize = 13.sp,
                                modifier = Modifier.weight(1f))
                            Icon(
                                if (picked) Icons.Default.CheckBox else Icons.Default.CheckBoxOutlineBlank,
                                contentDescription = null,
                                tint = if (leagueFocused) Color.Black else if (picked) liveAccent() else LiveColors.FgDim,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    }
                }
            }
        }
    }
}

@Composable
private fun SportsAddonSourceRow(
    event: com.arflix.tv.data.model.SportsAddonEvent,
    canPlay: Boolean,
    resolve: suspend (com.arflix.tv.data.model.SportsAddonEvent) -> List<com.arflix.tv.data.repository.SportsAddonStream>,
    initialFocus: FocusRequester?,
    onPlay: (com.arflix.tv.data.repository.SportsAddonStream) -> Unit,
) {
    var sources by remember(event.key) { mutableStateOf<List<com.arflix.tv.data.repository.SportsAddonStream>?>(null) }
    var loading by remember(event.key) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    Column {
        var focused by remember { mutableStateOf(false) }
        Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).then(initialFocus?.let { Modifier.focusRequester(it) } ?: Modifier).liveFocusOutline(focused, 4.dp)
            .onFocusChanged { focused = it.isFocused }.clickable {
                if (!loading) scope.launch {
                    loading = true
                    try { sources = resolve(event) }
                    catch (_: kotlinx.coroutines.TimeoutCancellationException) { sources = emptyList() }
                    catch (e: kotlinx.coroutines.CancellationException) { throw e }
                    catch (_: Exception) { sources = emptyList() }
                    finally { loading = false }
                }
            }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Tv, null, tint = LiveColors.Fg, modifier = Modifier.size(22.dp))
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(event.addonName, color = LiveColors.Fg, fontSize = 13.sp)
                Text(stringResource(if (sources?.isEmpty() == true) R.string.live_sports_addon_retry else R.string.live_sports_addon_sources),
                    color = LiveColors.FgDim, fontSize = 10.sp)
            }
            if (loading) CircularProgressIndicator(Modifier.size(18.dp), color = LiveColors.Fg, strokeWidth = 2.dp)
            else Icon(Icons.Outlined.ChevronRight, null, tint = LiveColors.Fg, modifier = Modifier.size(20.dp))
        }
        sources.orEmpty().forEach { stream ->
            var focused by remember(stream) { mutableStateOf(false) }
            Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).liveFocusOutline(focused, 4.dp)
                .onFocusChanged { focused = it.isFocused }.clickable(enabled = !loading && (canPlay || stream.external)) { onPlay(stream) }
                .focusable(enabled = !canPlay && !stream.external).padding(horizontal = 24.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stream.name, color = LiveColors.Fg, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    stream.description?.let { Text(it, color = LiveColors.FgDim, fontSize = 10.sp, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                    if (stream.external) Text(stringResource(R.string.live_sports_external_source), color = LiveColors.FgDim, fontSize = 10.sp)
                }
                Icon(Icons.Default.PlayArrow, null, tint = LiveColors.Fg, modifier = Modifier.size(20.dp))
            }
        }
    }
}

@Composable
private fun channelCount(count: Int) =
    if (count == 1) stringResource(R.string.live_channel_count_one, count)
    else stringResource(R.string.live_channels_count, count)

/**
 * Match artwork, never an empty frame: (1) event thumb/fanart cropped full-frame, (2) both team
 * badges face to face, (3) dark gradient with the sport icon. Schedule data first, then
 * TheSportsDB (smart sections: [CardArtworkLookup]) while the card is on screen, outside Lite.
 */
@Composable
private fun EventArtwork(
    event: SportsGuideEvent,
    modifier: Modifier = Modifier,
    // The card's art size when the caller already knows it. Skips BoxWithConstraints,
    // whose extra subcomposition per card showed up while scrolling Sports rows.
    knownSize: androidx.compose.ui.unit.DpSize? = null,
    /** Competition and title over a bottom scrim when there is no picture; off where the text already sits beside the art. */
    caption: Boolean = true,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val known = remember(event.artwork, event.teamArtwork) {
        SportsDbArt(event.artwork?.takeIf { it.isNotBlank() }, event.teamArtwork?.homeBadge, event.teamArtwork?.awayBadge)
    }
    val art by produceState(known, event.title, event.lookupSection, known) {
        value = known
        if (known.image != null || known.hasBadges) return@produceState
        // Skip cards that only flash past during fast D-pad scrolling.
        kotlinx.coroutines.delay(com.arflix.tv.util.PerformanceMode.tier.artworkDebounceMs)
        value = if (event.lookupSection == null) SportsDbArtwork.find(context, event.title, event.programme.startUtcMillis, event.competition) ?: known
        else CardArtworkLookup.find(context, CardArtworkLookup.kindFor(event), event.title)?.let { SportsDbArt(image = it) } ?: known
    }
    var imageFailed by remember(art.image) { mutableStateOf(false) }
    var badgesFailed by remember(art.homeBadge, art.awayBadge) { mutableStateOf(false) }
    val showImage = art.image != null && !imageFailed
    val showBadges = !showImage && art.hasBadges && !badgesFailed
    // With a real picture, title and competition stay only under the card.
    val overlay = caption && !showImage && !showBadges
    val seed = event.competition?.takeIf { it.isNotBlank() } ?: event.sport.title
    val tint = remember(seed) { Color.hsv(((seed.lowercase().hashCode() and 0x7fffffff) % 360).toFloat(), 0.45f, 0.24f) }
    fun request(url: String, w: Int, h: Int) = ImageRequest.Builder(context).data(url).size(w, h)
        .precision(Precision.INEXACT).allowHardware(true).crossfade(false)
        .memoryCacheKey("sports-art|$url|${w}x$h").placeholderMemoryCacheKey("sports-art|$url|${w}x$h").build()
    val layers: @Composable BoxScope.(Int, Int) -> Unit = { artW, artH ->
        if (showImage) {
            val url = art.image!!
            // A non-landscape picture (the API's square competition logo) is a logo too: cropping would cut it.
            var squareArt by remember(url) { mutableStateOf(false) }
            val whole = art.logo || squareArt
            // A competition badge is a logo: whole and centred, the tinted gradient behind it.
            AsyncImage(remember(url, artW, artH) { request(url, artW, artH) }, null,
                // Bundled sport picture while a slow network loads the real one.
                placeholder = if (event.lookupSection == null && !art.logo) painterResource(sportCardDrawable(event.sport)) else null,
                contentScale = if (whole) ContentScale.Fit else ContentScale.Crop,
                onSuccess = { loaded -> loaded.result.drawable.let { squareArt = it.intrinsicWidth in 1 until it.intrinsicHeight * 7 / 5 } },
                onError = { imageFailed = true }, modifier = Modifier.fillMaxSize().then(if (whole) Modifier.padding(14.dp) else Modifier))
        } else if (showBadges) {
            val badgeSize = (artH * 0.55f).toInt().coerceAtLeast(1)
            Row(Modifier.fillMaxSize().padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceEvenly) {
                listOf(art.homeBadge!! to event.teamArtwork?.homeTeam, art.awayBadge!! to event.teamArtwork?.awayTeam).forEachIndexed { index, (url, team) ->
                    if (index == 1) Text("VS", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    AsyncImage(remember(url, badgeSize) { request(url, badgeSize, badgeSize) }, team, contentScale = ContentScale.Fit,
                        onError = { badgesFailed = true }, modifier = Modifier.weight(1f).fillMaxHeight())
                }
            }
        } else {
            Icon(sportIcon(event.sport), null, tint = Color.White.copy(alpha = 0.35f),
                modifier = Modifier.align(if (overlay) Alignment.TopCenter else Alignment.Center)
                    .padding(top = if (overlay) 10.dp else 0.dp).fillMaxHeight(if (overlay) 0.45f else 0.6f).aspectRatio(1f))
        }
        if (overlay) {
            Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().fillMaxHeight(0.6f).background(
                androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.88f)))))
            // Room for the card's « REDIFFUSION » badge below the caption.
            Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(8.dp).padding(bottom = if (event.isReplay) 18.dp else 0.dp)) {
                Text((event.competition ?: event.sport.title).uppercase(), color = Color.White.copy(alpha = 0.8f),
                    fontSize = 9.sp, lineHeight = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(event.title, color = Color.White, fontSize = 13.sp, lineHeight = 15.sp, fontWeight = FontWeight.Bold,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
    val boxModifier = modifier
        .background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(tint, Color(0xFF0B0E12))))
        .testTag(if (showImage || showBadges) "sports-artwork-loaded" else "sports-artwork-pending")
    if (knownSize != null) {
        val artW = with(density) { knownSize.width.roundToPx() }.coerceAtLeast(1)
        val artH = with(density) { knownSize.height.roundToPx() }.coerceAtLeast(1)
        Box(boxModifier) { layers(artW, artH) }
    } else BoxWithConstraints(boxModifier) {
        layers(with(density) { maxWidth.roundToPx() }.coerceAtLeast(1), with(density) { maxHeight.roundToPx() }.coerceAtLeast(1))
    }
}

private fun sportCardDrawable(sport: GuideSport): Int = when (sport.asset) {
    "football" -> R.drawable.sports_card_football
    "basketball" -> R.drawable.sports_card_basketball
    "tennis" -> R.drawable.sports_card_tennis
    "fight" -> R.drawable.sports_card_fight
    "american_football" -> R.drawable.sports_card_american_football
    "cricket" -> R.drawable.sports_card_cricket
    "baseball" -> R.drawable.sports_card_baseball
    "hockey" -> R.drawable.sports_card_hockey
    "motor_sports" -> R.drawable.sports_card_motor_sports
    "rugby" -> R.drawable.sports_card_rugby
    "golf" -> R.drawable.sports_card_golf
    "billiards" -> R.drawable.sports_card_billiards
    "darts" -> R.drawable.sports_card_darts
    "afl" -> R.drawable.sports_card_afl
    else -> R.drawable.sports_card_other
}

private fun sportIcon(sport: GuideSport): androidx.compose.ui.graphics.vector.ImageVector = when (sport.asset) {
    "football" -> Icons.Default.SportsSoccer
    "basketball" -> Icons.Default.SportsBasketball
    "tennis" -> Icons.Default.SportsTennis
    "fight" -> Icons.Default.SportsMma
    "american_football" -> Icons.Default.SportsFootball
    "cricket" -> Icons.Default.SportsCricket
    "baseball" -> Icons.Default.SportsBaseball
    "hockey" -> Icons.Default.SportsHockey
    "motor_sports" -> Icons.Default.SportsMotorsports
    "rugby" -> Icons.Default.SportsRugby
    "golf" -> Icons.Default.SportsGolf
    else -> Icons.Default.EmojiEvents
}

/**
 * The focused game, large, above the Sports rows.
 * Reads the focused event through [eventProvider] so moving focus recomposes only
 * this banner, never the rows.
 */
@Composable
private fun SportsFocusPreview(
    eventProvider: () -> SportsGuideEvent?,
    timeLabel: (SportsGuideEvent) -> String,
    isLive: (SportsGuideEvent) -> Boolean,
    channelNames: (SportsGuideEvent) -> List<String>,
    modifier: Modifier = Modifier,
    hasReminder: (SportsGuideEvent) -> Boolean = { false },
) {
    val event = eventProvider()
    Row(
        modifier.fillMaxWidth().height(SportsPreviewHeight).padding(horizontal = 18.dp, vertical = 8.dp)
            .testTag("sports-focus-preview"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        if (event == null) return@Row
        Box(Modifier.width(SportsPreviewArtWidth).aspectRatio(16f / 9f).clip(RoundedCornerShape(10.dp))) {
            key(event.id) {
                EventArtwork(event, Modifier.fillMaxSize(), caption = false,
                    knownSize = androidx.compose.ui.unit.DpSize(SportsPreviewArtWidth, SportsPreviewArtWidth * 9f / 16f))
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(listOfNotNull(event.sport.title, event.competition).joinToString(" · "),
                color = LiveColors.FgDim, fontSize = 13.sp, lineHeight = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(event.title, color = LiveColors.Fg, fontSize = 24.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold,
                maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("sports-focus-preview-title"))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val live = isLive(event)
                Row(Modifier.background(if (live) LiveColors.LiveRed.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.08f), RoundedCornerShape(6.dp))
                    .padding(horizontal = 8.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (live) Box(Modifier.padding(end = 6.dp).size(7.dp).background(LiveColors.LiveRed, RoundedCornerShape(50)))
                    Text(timeLabel(event), color = LiveColors.Fg, fontSize = 12.sp, lineHeight = 15.sp, fontWeight = FontWeight.Medium)
                }
                if (hasReminder(event)) ReminderBell()
                val names = channelNames(event)
                if (names.isNotEmpty()) {
                    Icon(Icons.Default.Tv, null, tint = LiveColors.FgDim, modifier = Modifier.size(14.dp))
                    Text(names.take(3).joinToString(", ") + if (names.size > 3) " +${names.size - 3}" else "",
                        color = LiveColors.FgDim, fontSize = 12.sp, lineHeight = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

private val SportsPreviewHeight = 140.dp
private val SportsPreviewArtWidth = 220.dp

@Composable
private fun PickerBadge(label: String) {
    Text(label, color = LiveColors.Fg, fontSize = 10.sp, lineHeight = 12.sp, modifier = Modifier.padding(start = 8.dp)
        .border(1.dp, LiveColors.DividerStrong, RoundedCornerShape(8.dp)).background(LiveColors.Bg)
        .padding(horizontal = 7.dp, vertical = 3.dp))
}

/** An action of the empty / error state: a pill that turns white with the focus, like the header icons. */
@Composable
private fun SportsStateAction(label: String, onClick: () -> Unit, onFocused: () -> Unit, modifier: Modifier = Modifier) {
    var focused by remember { mutableStateOf(false) }
    Text(
        text = label,
        color = if (focused) Color.Black else LiveColors.Fg,
        fontWeight = FontWeight.SemiBold,
        modifier = modifier
            // The screen's focus zone must follow, or its key handler keeps steering the side navigation.
            .onFocusChanged { focused = it.isFocused; if (it.isFocused) onFocused() }
            .background(if (focused) Color.White else LiveColors.Panel, RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 10.dp),
    )
}

/** Rows keep English ids/titles as data; the fixed ones are localized here (sport names stay the data title). */
@Composable
private fun sportsRowTitle(row: SportsGuideRow): String = when (row.id.removeSuffix("-schedule")) {
    "featured" -> stringResource(R.string.sports_row_featured)
    "live-channels" -> stringResource(R.string.sports_row_live_channels)
    "upcoming" -> stringResource(R.string.sports_row_upcoming)
    "scheduled-now" -> stringResource(R.string.sports_row_scheduled_now)
    else -> if (row.id.endsWith("-schedule")) stringResource(R.string.sports_row_schedule, row.title.removeSuffix(" schedule")) else row.title
}
