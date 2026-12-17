package com.arflix.tv.ui.screens.search

import com.arflix.tv.ui.components.LocalBottomBarInset
import com.arflix.tv.ui.components.LocalBottomBarHeight
import androidx.compose.foundation.interaction.MutableInteractionSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import androidx.activity.compose.BackHandler
import android.content.res.Configuration
import android.os.SystemClock
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Shadow
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import com.arflix.tv.R

import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.arflix.tv.data.model.MediaItem
import com.arflix.tv.data.model.MediaType
import com.arflix.tv.data.model.Category
import com.arflix.tv.data.model.isPortrait
import com.arflix.tv.ui.components.LoadingIndicator
import com.arflix.tv.ui.components.CardLayoutMode
import com.arflix.tv.ui.components.AppTopBar
import com.arflix.tv.ui.components.AppTopBarContentTopInset
import com.arflix.tv.ui.components.MediaCard
import com.arflix.tv.ui.components.SidebarItem
import com.arflix.tv.ui.components.topBarFocusedItem
import com.arflix.tv.ui.components.topBarMaxIndex
import com.arflix.tv.ui.components.rememberCatalogueRowLayoutMode
import com.arflix.tv.ui.focus.arvioDpadFocusGroup
import com.arflix.tv.ui.skin.ArvioFocusableSurface
import com.arflix.tv.ui.skin.ArvioSkin
import com.arflix.tv.ui.skin.rememberArvioCardShape
import com.arflix.tv.ui.theme.ArflixTypography
import com.arflix.tv.ui.theme.BackgroundCard
import com.arflix.tv.ui.theme.appBackgroundDark
import com.arflix.tv.ui.theme.AccentGreen
import com.arflix.tv.ui.theme.Pink
import com.arflix.tv.ui.theme.TextPrimary
import com.arflix.tv.ui.theme.TextSecondary
import com.arflix.tv.util.LocalDeviceType

/**
 * Display-only localization of the five discover row titles built in
 * `SearchViewModel.buildRow`. The English title stays in [Category.title] because
 * it is part of the category id used as the row's focus key — only the rendered
 * label is translated. Same approach as `liveCategoryLabel` in `LiveCategory.kt`.
 */
@Composable
private fun localizedDiscoverRowTitle(category: Category): String = when (category.title) {
    "Trending" -> stringResource(R.string.search_row_trending)
    "Popular This Year" -> stringResource(R.string.search_row_popular_this_year)
    "Top Rated" -> stringResource(R.string.search_row_top_rated)
    "Hidden Gems" -> stringResource(R.string.search_row_hidden_gems)
    LATEST_EPISODES_ROW_TITLE -> stringResource(R.string.search_row_latest_episodes)
    IPTV_NEW_ROW_TITLE -> stringResource(R.string.search_row_iptv_new)
    else -> category.title
}

@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SearchScreen(
    viewModel: SearchViewModel = hiltViewModel(),
    currentProfile: com.arflix.tv.data.model.Profile? = null,
    onNavigateToDetails: (MediaType, Int) -> Unit = { _, _ -> },
    /** Plays an IPTV search result: the channel live, or the programme from its archive. */
    onPlayIptv: (IptvLaunchTarget) -> Unit = {},
    /** Plays a provider film/series TMDB does not know, straight from its provider stream. */
    onPlayProviderVod: (MediaItem, String) -> Unit = { _, _ -> },
    onNavigateToHome: () -> Unit = {},
    onNavigateToWatchlist: () -> Unit = {},
    onNavigateToTv: () -> Unit = {},
    onNavigateToSettings: () -> Unit = {},
    onSwitchProfile: () -> Unit = {},
    onBack: () -> Unit = {}
) {
    val rawUiState by viewModel.uiState.collectAsStateWithLifecycle()
    val kidsFilterState by viewModel.kidsFilterState.collectAsStateWithLifecycle()
    // A kids profile sees results age-filtered; any other profile gets the state unchanged.
    val isTouchDevice = LocalDeviceType.current.isTouchDevice()
    val uiState = remember(rawUiState, kidsFilterState) {
        viewModel.applyKidsFilter(rawUiState, kidsFilterState)
    }
    // TV Films/Series: the ViewModel searches only that type; the Search destination (ALL) stays global.
    LaunchedEffect(isTouchDevice, rawUiState.selectedType) {
        viewModel.setSearchScope(if (isTouchDevice) null else when (rawUiState.selectedType) {
            DiscoverType.MOVIES -> MediaType.MOVIE
            DiscoverType.TV_SHOWS -> MediaType.TV
            else -> null
        })
    }
    val recentSearches by viewModel.recentSearches.collectAsStateWithLifecycle()
    val aiUsePosterCards = rememberCatalogueRowLayoutMode("search:ai") == CardLayoutMode.POSTER
    val configuration = LocalConfiguration.current
    val isCompactHeight = configuration.screenHeightDp <= 780
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val searchBarWidth = if (isTouchDevice) configuration.screenWidthDp.dp - 32.dp
        else (configuration.screenWidthDp.dp * 0.48f).coerceIn(460.dp, 680.dp)

    // Global search: four rows (channels, replay, films, series), each capped and hidden when empty.
    val filmResults = remember(uiState.vodMovieResults, uiState.movieResults) {
        (uiState.vodMovieResults + uiState.movieResults).distinctBy { it.id }.take(SEARCH_RESULT_ROW_LIMIT)
    }
    val seriesResults = remember(uiState.vodSeriesResults, uiState.tvResults) {
        (uiState.vodSeriesResults + uiState.tvResults).distinctBy { it.id }.take(SEARCH_RESULT_ROW_LIMIT)
    }
    val hasSearchResults = uiState.channelResults.isNotEmpty() || uiState.replayResults.isNotEmpty() ||
        uiState.sportsResults.isNotEmpty() || filmResults.isNotEmpty() || seriesResults.isNotEmpty()
    val hasAiResults = uiState.isAiSearch && uiState.aiResults.isNotEmpty()
    // The on-demand YouTube row follows the four result rows; it also shows when nothing else was found.
    val youTubeRow = if (!isTouchDevice && uiState.selectedType.isBrowseScoped()) null else youTubeSearchCategory(
        state = uiState,
        available = viewModel.youTubeSearchAvailable,
        isKidsProfile = kidsFilterState.isActive,
        hasSearchResults = hasSearchResults
    )

    // "Historique" opened from the categories panel: the profile's played titles, first row.
    var historyOpen by rememberSaveable(uiState.selectedType) { mutableStateOf(false) }
    val historyTitle = stringResource(R.string.browse_history)
    val historyShown = historyOpen && uiState.query.isEmpty() && uiState.historyItems.isNotEmpty()
    val historyRow = remember(historyShown, historyTitle, uiState.historyItems) {
        if (historyShown) Category(HISTORY_ROW_ID, historyTitle, uiState.historyItems) else null
    }
    // Films/Series: order and hidden categories chosen in the categories panel (hold OK), kept per profile and type.
    val layoutContext = androidx.compose.ui.platform.LocalContext.current.applicationContext
    val layoutType = uiState.selectedType
    var categoryLayout by remember(currentProfile?.id, layoutType) {
        mutableStateOf(BrowseCategoryLayoutStore.load(layoutContext, currentProfile?.id, layoutType))
    }
    fun updateCategoryLayout(layout: BrowseCategoryLayout) {
        categoryLayout = layout
        BrowseCategoryLayoutStore.save(layoutContext, currentProfile?.id, layoutType, layout)
    }
    // Rebuilt only when one of its rows changes, not on every focus move or hero update.
    // History and an opened provider category stay first; the user's layout orders the rows after them.
    // Provider "Nouveautés" is always row 0, then the type's lead TMDB row (Films: Trending, Series: Latest Episodes);
    // the saved layout orders (and hides) the rest only.
    val browseCategories = remember(historyRow, uiState.iptvCategoryRow, uiState.iptvNewRow, uiState.discoverCategories, categoryLayout) {
        val arranged = categoryLayout.arrange(listOfNotNull(uiState.iptvNewRow) + uiState.discoverCategories) { it.id }
        val pinnedIds = listOfNotNull(uiState.iptvNewRow?.id, uiState.discoverCategories.firstOrNull()?.id)
        val pinned = pinnedIds.mapNotNull { id -> arranged.firstOrNull { it.id == id } }
        (listOfNotNull(historyRow, uiState.iptvCategoryRow) + pinned + arranged.filterNot { it.id in pinnedIds })
            .filter { it.items.isNotEmpty() }
    }

    // Provider "Nouveautés" lands at row 0: the rows wait for it (2.5 s at most) so the hero and the focus never jump.
    var newRowWaitOver by remember(uiState.selectedType) { mutableStateOf(false) }
    LaunchedEffect(uiState.selectedType, uiState.iptvNewRowPending) {
        if (uiState.iptvNewRowPending) { delay(NEW_ROW_MAX_WAIT_MS); newRowWaitOver = true }
    }
    val holdForNewRow = uiState.iptvNewRowPending && !newRowWaitOver && uiState.query.isEmpty() &&
        historyRow == null && uiState.iptvCategoryRow == null && uiState.iptvNewRow == null

    // Determine which categories to show in rows (filter out empty ones)
    val activeCategories: List<Category> = when {
        hasSearchResults || youTubeRow != null -> {
            val list = mutableListOf<Category>()
            // Films and series first: a title search is mostly for them; channels, replays and sports follow.
            if (filmResults.isNotEmpty()) list.add(Category("s_m", stringResource(R.string.movies), filmResults))
            if (seriesResults.isNotEmpty()) list.add(Category("s_t", stringResource(R.string.tv_shows), seriesResults))
            if (uiState.channelResults.isNotEmpty()) list.add(Category(SEARCH_LIVE_ROW_ID, stringResource(R.string.search_row_channels), uiState.channelResults))
            if (uiState.replayResults.isNotEmpty()) list.add(Category(SEARCH_REPLAY_ROW_ID, stringResource(R.string.search_row_replay), uiState.replayResults))
            if (uiState.sportsResults.isNotEmpty()) list.add(Category(SEARCH_SPORTS_ROW_ID, stringResource(R.string.search_row_sports), uiState.sportsResults))
            // The on-demand YouTube button is an action, not a result: it stays after the four rows.
            youTubeRow?.let(list::add)
            list
        }
        // The IPTV "Nouveautés" row leads every tab, then the TMDB rows.
        // A provider category opened from the categories panel goes first.
        uiState.query.isEmpty() -> if (holdForNewRow) emptyList() else browseCategories
        else -> emptyList()
    }
    val gridItems = uiState.discoverGridItems
    val activeLogoUrls: Map<String, String> = when {
        hasSearchResults -> uiState.cardLogoUrls
        else -> uiState.discoverLogoUrls
    }

    // TV: a Filters action top-right, a hero for the focused title and poster rows; no tab menu
    // (the side navigation opens Films, Series and Search). Phones and tablets keep the search bar
    // and chip row layout.
    val tvBrowse = !isTouchDevice
    // On TV the search bar exists only on the Search destination (or while a query is shown).
    // Films/Series: the magnifier opens a search bar limited to that type (Back closes it).
    var browseSearchOpen by rememberSaveable(uiState.selectedType) { mutableStateOf(false) }
    // Which icon of the compact bar holds the focus: the magnifier or Filters.
    var browseBarSearchFocused by remember { mutableStateOf(false) }
    val tvSearchMode = uiState.selectedType == DiscoverType.ALL || uiState.query.isNotEmpty() || browseSearchOpen
    var focusZone by rememberSaveable { mutableStateOf(if (tvBrowse && !tvSearchMode) FocusZone.RESULTS else FocusZone.SEARCH_INPUT) }
    var filtersOpen by rememberSaveable { mutableStateOf(false) }
    // Row highlighted in the Films/Series categories panel (FocusZone.CATEGORIES).
    var categoryFocusIndex by rememberSaveable { mutableIntStateOf(0) }
    val browseBarFocusRequester = remember { FocusRequester() }
    // The pill has no account badge any more: index 0 is Search, never the profile.
    val hasProfile = false
    val maxSidebarIndex = topBarMaxIndex(hasProfile)
    var sidebarFocusIndex by remember { mutableIntStateOf(com.arflix.tv.ui.components.topBarSelectedIndex(SidebarItem.SEARCH, hasProfile).coerceAtLeast(0)) }
    com.arflix.tv.ui.components.ReconcileTopBarFocus(sidebarFocusIndex, hasProfile) { sidebarFocusIndex = it }
    var isSearchInputFocused by remember { mutableStateOf(false) }
    var suppressSelectUntilMs by remember { mutableLongStateOf(0L) }
    val fastScrollThresholdMs = 220L

    // Manual row/item focus tracking (like HomeScreen)
    var currentRowIndex by rememberSaveable(uiState.query) { mutableIntStateOf(0) }
    var currentItemIndex by rememberSaveable(uiState.query) { mutableIntStateOf(0) }
    val rowPositions = rememberSaveable(uiState.query) { mutableMapOf<String, Int>() }
    var enterResultsOnLoad by remember { mutableStateOf(false) }
    var consumedDpadKey by remember { mutableStateOf<Key?>(null) }
    var focusedFilterIndex by remember { mutableIntStateOf(0) }
    var focusedRecentIndex by remember { mutableIntStateOf(0) }
    // The search bar's clear button: a second stop inside the search bar, reached with the
    // D-pad toward its end while there is a query to clear.
    var isClearQueryFocused by remember { mutableStateOf(false) }
    // The mic button: the last stop inside the search bar, after the clear button. It is only
    // there when the device has a speech recognizer (see VoiceSearch).
    var isMicFocused by remember { mutableStateOf(false) }
    val voiceSearch = rememberVoiceSearch(
        // The words show in the bar while they are spoken; the final phrase is searched at once.
        onPartial = { viewModel.updateQuery(it) },
        onResult = { spoken ->
            isMicFocused = false
            viewModel.searchRecent(spoken)
            enterResultsOnLoad = !isTouchDevice
        }
    )
    // The filtered grid is driven the same way the rows are: one remembered index, one white
    // focus ring, no second native focus target (see RowsLayer).
    var gridFocusIndex by rememberSaveable { mutableIntStateOf(0) }
    val discoverGridState = rememberLazyGridState()
    var resultsLastNavEventTime by remember { mutableLongStateOf(0L) }
    var isSearchEditing by remember { mutableStateOf(false) }
    var searchEditRequestNonce by remember { mutableIntStateOf(0) }
    // Opened from the side navigation's Movies or Series tab: browse that type. Like Settings,
    // the side navigation closes and the focus lands on the first title (not the Filters icon).
    val pendingDiscoverType = com.arflix.tv.ui.components.SideNavigation.pendingDiscoverType
    LaunchedEffect(pendingDiscoverType) {
        pendingDiscoverType ?: return@LaunchedEffect
        com.arflix.tv.ui.components.SideNavigation.pendingDiscoverType = null
        viewModel.selectType(pendingDiscoverType)
        if (!isTouchDevice && pendingDiscoverType != DiscoverType.ALL) {
            if (browseSearchOpen || uiState.query.isNotEmpty()) { browseSearchOpen = false; viewModel.updateQuery("") }
            filtersOpen = false
            rowPositions.clear()
            currentRowIndex = 0
            currentItemIndex = 0
            resultsLastNavEventTime = SystemClock.elapsedRealtime()
            focusZone = FocusZone.RESULTS
        }
    }
    // Provider "Nouveautés" loads after the TMDB rows: when it lands on row 0, the focus (and the hero) start on its first title.
    LaunchedEffect(uiState.iptvNewRow?.id) {
        if (!isTouchDevice && uiState.iptvNewRow != null && uiState.query.isEmpty() &&
            focusZone == FocusZone.RESULTS && currentRowIndex == 0 && browseCategories.firstOrNull()?.id == uiState.iptvNewRow?.id) {
            rowPositions.clear()
            currentItemIndex = 0
        }
    }
    // Entering Search/Films/Series with a restored state still on the pill: focus the content, the pill stays hidden.
    LaunchedEffect(Unit) {
        if (tvBrowse && focusZone == FocusZone.SIDEBAR) focusZone = if (tvSearchMode) FocusZone.SEARCH_INPUT else FocusZone.RESULTS
    }

    val searchFocusRequester = remember { FocusRequester() }
    // Search chosen in the pill: the bar only appears with the type, so focus it once it is composed.
    LaunchedEffect(tvBrowse && focusZone == FocusZone.SEARCH_INPUT && tvSearchMode) {
        if (tvBrowse && focusZone == FocusZone.SEARCH_INPUT && tvSearchMode && !isSearchEditing) {
            androidx.compose.runtime.withFrameNanos { }
            runCatching { searchFocusRequester.requestFocus() }
        }
    }
    val filtersFocusRequester = remember { FocusRequester() }
    val recentFocusRequester = remember { FocusRequester() }
    val resultsFocusRequester = remember { FocusRequester() }
    val textInputFocusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    val contentLanguage = viewModel.contentLanguage
    val certifications = remember(contentLanguage) { certificationsForLanguage(contentLanguage) }
    // The panel that is open under a chip, and where the focus sits inside it. Both live here
    // and not in the view model: nothing about an open panel survives leaving the screen.
    var openPanel by remember { mutableStateOf<DiscoverFilterId?>(null) }
    var panelFocus by remember { mutableStateOf(PanelFocus.START) }
    // An open drop-down list is a second level inside the panel, so it needs its own position
    // and its own BACK step — see the three-rung BACK ladder further down.
    var openDropdown by remember { mutableStateOf<String?>(null) }
    var dropdownFocusIndex by remember { mutableIntStateOf(0) }
    val filterActions = remember(viewModel) {
        DiscoverFilterActions(
            onSelectType = viewModel::selectType,
            onToggleGenre = viewModel::toggleGenre,
            onMatchAllGenres = viewModel::setMatchAllGenres,
            onSelectSort = viewModel::selectSort,
            onSetRating = viewModel::setRating,
            onSelectCertification = viewModel::selectCertification,
            onToggleHideWatched = { viewModel.setHideWatched(!viewModel.uiState.value.hideWatched) },
            onClearFilters = viewModel::clearDiscoverFilters,
            onOpenPanel = { id ->
                openDropdown = null
                if (openPanel == id) {
                    openPanel = null
                    focusZone = FocusZone.FILTERS
                } else {
                    openPanel = id
                    panelFocus = PanelFocus.START
                    focusZone = FocusZone.PANEL
                }
            }
        )
    }
    val quickFilters = discoverChips(state = uiState, certifications = certifications, actions = filterActions)
        .let { chips -> if (tvBrowse) chips.filterNot { it.id == DiscoverFilterId.TYPE } else chips }
    val openPanelSpec = openPanel?.let { filterPanelSpec(it, uiState, certifications, filterActions) }
    // The exact-year section appears with the decade and vanishes with it, so the remembered
    // position has to be checked against the panel as it is now.
    val panelShapes = openPanelSpec?.shapes
    LaunchedEffect(panelShapes) {
        panelShapes?.let { panelFocus = clampPanelFocus(panelFocus, it) ?: PanelFocus.START }
    }
    LaunchedEffect(quickFilters.size) {
        focusedFilterIndex = focusedFilterIndex.coerceIn(0, (quickFilters.size - 1).coerceAtLeast(0))
    }
    LaunchedEffect(uiState.query, activeCategories.size, hasAiResults) {
        currentRowIndex = currentRowIndex.coerceIn(0, (activeCategories.size - 1).coerceAtLeast(0))
        val maxItem = (activeCategories.getOrNull(currentRowIndex)?.items?.size ?: 1) - 1
        currentItemIndex = currentItemIndex.coerceIn(0, maxItem.coerceAtLeast(0))
    }
    // A changed filter set means a different list, so the remembered position in the old one is
    // meaningless. Every filter belongs in this key — a missing one leaves the focus sitting on
    // the row and card index of a list that is no longer there.
    val filterSelection = listOf(
        uiState.selectedType,
        uiState.selectedGenres.joinToString(",") { it.id.toString() },
        uiState.matchAllGenres,
        uiState.sortOption,
        uiState.rating.min, uiState.rating.max, uiState.rating.minVotes,
        uiState.decade,
        uiState.year,
        uiState.certification,
        uiState.hideWatched
    ).joinToString(":")
    var previousFilterSelection by rememberSaveable { mutableStateOf(filterSelection) }
    LaunchedEffect(filterSelection) {
        if (previousFilterSelection != filterSelection) {
            previousFilterSelection = filterSelection
            rowPositions.clear()
            currentRowIndex = 0
            currentItemIndex = 0
            gridFocusIndex = 0
            try {
                discoverGridState.scrollToItem(0)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
            }
        }
    }

    LaunchedEffect(uiState.isLoading, enterResultsOnLoad) {
        if (enterResultsOnLoad && !uiState.isLoading) {
            enterResultsOnLoad = false
            if (activeCategories.isNotEmpty()) {
                focusZone = FocusZone.RESULTS
                resultsLastNavEventTime = SystemClock.elapsedRealtime()
            }
        }
    }
    LaunchedEffect(focusZone, activeCategories.isNotEmpty(), gridItems.isNotEmpty(), (uiState.gridLoadFailed || uiState.gridScanPaused), isSearchEditing, uiState.selectedType) {
        if (!isTouchDevice && focusZone == FocusZone.RESULTS && (activeCategories.isNotEmpty() || gridItems.isNotEmpty() || (uiState.gridLoadFailed || uiState.gridScanPaused)) && !isSearchEditing) {
            runCatching { resultsFocusRequester.requestFocus() }
        }
    }

    fun moveResultRow(offset: Int) {
        activeCategories.getOrNull(currentRowIndex)?.let { rowPositions[it.id] = currentItemIndex }
        currentRowIndex = (currentRowIndex + offset).coerceIn(0, (activeCategories.size - 1).coerceAtLeast(0))
        val row = activeCategories.getOrNull(currentRowIndex)
        currentItemIndex = (rowPositions[row?.id] ?: currentItemIndex)
            .coerceIn(0, (row?.items?.lastIndex ?: 0).coerceAtLeast(0))
        resultsLastNavEventTime = SystemClock.elapsedRealtime()
    }

    LaunchedEffect(isTouchDevice) {
        // FocusRequester can throw IllegalStateException if the target composable
        // hasn't been placed yet (e.g. zero-sized keyboard on cold start, or when
        // the screen is composed then immediately navigated away). Swallow that
        // specific case so it doesn't surface to the user as a crash — TalkBack
        // focus will re-claim on next frame.
        // Rows still loading: the bar holds the native focus (keys reach the handler) and the
        // results effect takes it over once the first row is composed.
        if (!isTouchDevice && !(focusZone == FocusZone.RESULTS && activeCategories.isNotEmpty())) try {
            val onSearchBar = focusZone == FocusZone.SEARCH_INPUT || focusZone == FocusZone.RECENT
            (if (tvSearchMode && onSearchBar) searchFocusRequester else browseBarFocusRequester).requestFocus()
        } catch (_: Exception) {}
        suppressSelectUntilMs = SystemClock.elapsedRealtime() + SEARCH_SELECT_SUPPRESS_MS
    }
    LaunchedEffect(isSearchEditing, searchEditRequestNonce) {
        if (isSearchEditing) {
            try { textInputFocusRequester.requestFocus() } catch (_: Exception) {}
            keyboardController?.show()
        }
    }
    // A keyboard that closes itself takes its BACK press with it, so the screen is never told
    // it is gone and typing mode outlives it — every direction key then goes to an input that
    // is no longer there. Follow what the keyboard actually does instead (SearchEditingEntry).
    val imeVisible = WindowInsets.isImeVisible
    var keyboardWasSeen by remember { mutableStateOf(false) }
    LaunchedEffect(isSearchEditing, imeVisible) {
        if (!isSearchEditing) {
            keyboardWasSeen = false
            return@LaunchedEffect
        }
        if (imeVisible) keyboardWasSeen = true
        if (!searchEditingSurvivesKeyboard(imeVisible, keyboardWasSeen)) {
            isSearchEditing = false
            try { searchFocusRequester.requestFocus() } catch (_: Exception) {}
        }
    }
    // Coming back from the background composes nothing anew, so the entry guard above would not
    // run again: re-arm it here and make sure the screen is never resumed in typing mode.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                // Back from a title's page: whatever was watched there gets its tick here too.
                viewModel.refreshWatchedMarks()
                viewModel.refreshHistory()
                isSearchEditing = false
                keyboardController?.hide()
                suppressSelectUntilMs = SystemClock.elapsedRealtime() + SEARCH_SELECT_SUPPRESS_MS
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    // Every door into typing mode goes through here: the D-pad handler below, select on the
    // search bar itself, and its click. A press that still belongs to the one that OPENED this
    // screen is dropped — see SearchEditingEntry.kt for what it does to the screen otherwise.
    fun startSearchEditing(repeatCount: Int = 0) {
        if (!startsSearchEditing(SystemClock.elapsedRealtime(), suppressSelectUntilMs, repeatCount)) return
        focusZone = FocusZone.SEARCH_INPUT
        isSearchEditing = true
        searchEditRequestNonce++
    }

    val showFilters = uiState.query.isEmpty()
    // On TV the filter "drawer" opens from the Filters icon; the search bar belongs to Search.
    val showSearchBar = !tvBrowse || tvSearchMode
    val filtersVisible = showFilters && (!tvBrowse || filtersOpen) && quickFilters.isNotEmpty()
    val showRecent = showFilters && showSearchBar && recentSearches.isNotEmpty()
    fun focusBrowseBar() {
        focusZone = FocusZone.BROWSE_BAR
        try { browseBarFocusRequester.requestFocus() } catch (_: Exception) {}
    }
    val browseSearchAvailable = tvBrowse && uiState.selectedType.isBrowseScoped()
    // Back from the scoped search: the Films/Series rows again, focus on the magnifier.
    fun closeBrowseSearch() {
        isSearchEditing = false
        keyboardController?.hide()
        browseSearchOpen = false
        viewModel.updateQuery("")
        browseBarSearchFocused = true
        focusBrowseBar()
    }
    // Left from a zone's leftmost element opens the side navigation on the current tab.
    fun focusSidebar() {
        focusZone = FocusZone.SIDEBAR
        sidebarFocusIndex = com.arflix.tv.ui.components.topBarSelectedIndex(
            when (uiState.selectedType) {
                DiscoverType.MOVIES -> SidebarItem.MOVIES
                DiscoverType.TV_SHOWS -> SidebarItem.SERIES
                else -> SidebarItem.SEARCH
            },
            hasProfile
        ).coerceAtLeast(0)
    }
    fun focusSearchInput() {
        focusZone = FocusZone.SEARCH_INPUT
        try { searchFocusRequester.requestFocus() } catch (_: Exception) {}
    }
    // Opening a title from the results keeps the query among the recent searches.
    val openSearchResult: (MediaItem) -> Unit = { item ->
        viewModel.rememberSearch()
        val iptvTarget = uiState.iptvTargets[item.id]
        val vodTarget = uiState.vodTargets[item.id]
        when {
            item.isYouTubeSearchAction() -> viewModel.searchYouTube()
            iptvTarget != null -> onPlayIptv(iptvTarget)
            vodTarget != null -> viewModel.playProviderVod(vodTarget) { url -> onPlayProviderVod(item, url) }
            else -> onNavigateToDetails(item.mediaType, item.id)
        }
    }
    fun focusRecent() {
        focusZone = FocusZone.RECENT
        try { recentFocusRequester.requestFocus() } catch (_: Exception) {}
    }
    // Enter the filter row on the chip that is set, or the first one.
    fun focusFilters() {
        focusZone = FocusZone.FILTERS
        val selectedIdx = quickFilters.indexOfFirst { it.isSet }.coerceAtLeast(0)
        focusedFilterIndex = if (selectedIdx in quickFilters.indices) selectedIdx else 0
        try { filtersFocusRequester.requestFocus() } catch (_: Exception) {}
    }
    fun activateRecentSlot() {
        when (val slot = recentSearchSlot(recentSearches, focusedRecentIndex)) {
            is RecentSearchSlot.Query -> {
                viewModel.searchRecent(slot.query)
                focusZone = FocusZone.SEARCH_INPUT
                try { searchFocusRequester.requestFocus() } catch (_: Exception) {}
                enterResultsOnLoad = !isTouchDevice
            }
            RecentSearchSlot.Clear -> viewModel.clearRecentSearches()
            null -> Unit
        }
    }
    LaunchedEffect(uiState.query.isEmpty(), focusZone, isSearchEditing) {
        if (uiState.query.isEmpty() || focusZone != FocusZone.SEARCH_INPUT || isSearchEditing) isClearQueryFocused = false
        if (focusZone != FocusZone.SEARCH_INPUT || isSearchEditing) isMicFocused = false
    }
    // Text → clear → mic. The keys reaching here are already mirrored for RTL (effectiveKey).
    fun moveSearchBarStop(towardEnd: Boolean): Boolean = if (towardEnd) when {
        isMicFocused -> false
        !isClearQueryFocused && uiState.query.isNotEmpty() -> { isClearQueryFocused = true; true }
        voiceSearch.isAvailable -> { isClearQueryFocused = false; isMicFocused = true; true }
        else -> false
    } else when {
        isMicFocused -> { isMicFocused = false; isClearQueryFocused = uiState.query.isNotEmpty(); true }
        isClearQueryFocused -> { isClearQueryFocused = false; true }
        else -> false
    }
    LaunchedEffect(recentSearches.size) {
        focusedRecentIndex = focusedRecentIndex.coerceIn(0, (recentSearchSlotCount(recentSearches) - 1).coerceAtLeast(0))
    }
    // The row goes away under the focus when it is cleared: hand the focus on to the filters.
    LaunchedEffect(showRecent) {
        if (!showRecent && focusZone == FocusZone.RECENT) {
            if (filtersVisible) focusFilters()
            else {
                focusZone = FocusZone.SEARCH_INPUT
                try { searchFocusRequester.requestFocus() } catch (_: Exception) {}
            }
        }
    }
    // Rows while nothing is filtered, one endlessly paging grid from the first filter on (H9).
    val showGrid = showFilters && uiState.hasDiscoverFilters
    val gridSlotCount = gridItems.size + if ((uiState.gridLoadFailed || uiState.gridScanPaused)) 1 else 0
    val hasGridResults = showGrid && gridSlotCount > 0
    val canEnterResults = activeCategories.isNotEmpty() || hasAiResults || hasGridResults
    // Films/Series rows (no query, no filter grid): Left from the leftmost element opens the
    // categories panel first; a second Left goes on to the side navigation.
    val filmsOrSeries = tvBrowse && !tvSearchMode
    val categoriesAvailable = filmsOrSeries && !showGrid && activeCategories.isNotEmpty()
    // Films/Series: every category is a grid of BROWSE_GRID_COLUMNS posters a line (see RowsLayer).
    val browseGridMode = categoriesAvailable
    // Up/Down move one grid line; past a category's edge they enter the neighbouring one on the same column.
    fun moveBrowseGridLine(down: Boolean): Boolean {
        val cols = BROWSE_GRID_COLUMNS
        val size = activeCategories.getOrNull(currentRowIndex)?.items?.size ?: 0
        val col = currentItemIndex % cols
        val target = currentItemIndex + if (down) cols else -cols
        when {
            down && target < size -> currentItemIndex = target
            // Short last line: land on its last poster.
            down && currentItemIndex / cols < (size - 1) / cols -> currentItemIndex = size - 1
            !down && target >= 0 -> currentItemIndex = target
            down && currentRowIndex < activeCategories.lastIndex -> {
                moveResultRow(1)
                val n = activeCategories.getOrNull(currentRowIndex)?.items?.size ?: 0
                currentItemIndex = col.coerceAtMost(n - 1).coerceAtLeast(0)
            }
            !down && currentRowIndex > 0 -> {
                moveResultRow(-1)
                val n = activeCategories.getOrNull(currentRowIndex)?.items?.size ?: 0
                currentItemIndex = (((n - 1).coerceAtLeast(0) / cols) * cols + col).coerceAtMost(n - 1).coerceAtLeast(0)
            }
            else -> return false
        }
        resultsLastNavEventTime = SystemClock.elapsedRealtime()
        return true
    }
    // Panel entries: "Historique" first (Films and Series), the existing rows (minus an opened
    // history or provider row), then the IPTV provider's categories for this type, in the
    // provider's order with its own labels.
    val historyEntries = if (categoriesAvailable && (uiState.selectedType == DiscoverType.MOVIES || uiState.selectedType == DiscoverType.TV_SHOWS)) 1 else 0
    val historyRowShown = historyRow != null && activeCategories.firstOrNull()?.id == HISTORY_ROW_ID
    val providerRowShown = uiState.iptvCategoryRow != null && activeCategories.firstOrNull()?.id == uiState.iptvCategoryRow?.id
    val rowOffset = if (historyRowShown || providerRowShown) 1 else 0
    val baseRowCount = activeCategories.size - rowOffset
    val providerCategories = if (categoriesAvailable) categoryLayout.arrange(uiState.iptvCategories) { "iptvcat:${it.first}" } else emptyList()
    val panelEntryCount = historyEntries + baseRowCount + providerCategories.size
    fun providerEntryIndex(): Int = uiState.iptvCategoryRow?.id?.substringAfter("_iptvcat_")
        ?.let { id -> providerCategories.indexOfFirst { it.first == id } }?.takeIf { it >= 0 }
        ?.let { historyEntries + baseRowCount + it } ?: historyEntries
    val panelSelectedIndex = when {
        historyRowShown && currentRowIndex == 0 -> 0
        providerRowShown && currentRowIndex == 0 -> providerEntryIndex()
        else -> historyEntries + currentRowIndex - rowOffset
    }
    // The provider category waiting for its titles; the focus moves into it once they are there.
    var pendingProviderCategory by remember { mutableStateOf<String?>(null) }
    // Hold OK (or Menu) on a panel entry: move it up/down within its group (rows, provider categories) or hide it.
    var categoryMenuIndex by remember { mutableIntStateOf(-1) }
    var categoryOkHeld by remember { mutableStateOf(false) }
    val baseKeys = activeCategories.drop(rowOffset).map { it.id }
    val providerKeys = providerCategories.map { "iptvcat:${it.first}" }
    val openedProviderKey = uiState.iptvCategoryRow?.id?.substringAfter("_iptvcat_", "")?.takeIf { providerRowShown && it.isNotEmpty() }?.let { "iptvcat:$it" }
    val categoryMenuTarget: Pair<String, List<String>>? = (categoryFocusIndex - historyEntries).let { entry ->
        when {
            !categoriesAvailable || entry < 0 -> null
            entry < baseKeys.size -> baseKeys[entry] to baseKeys
            else -> providerKeys.getOrNull(entry - baseKeys.size)?.let { it to providerKeys }
        }
    }
    val categoryMenu: List<Pair<String, () -> Unit>> = run {
        val target = categoryMenuTarget
        val position = target?.let { (key, group) -> group.indexOf(key) } ?: -1
        listOfNotNull(
            target?.takeIf { position > 0 }?.let { (key, group) ->
                stringResource(R.string.browse_category_move_up) to {
                    updateCategoryLayout(categoryLayout.moved(group, key, -1)); categoryFocusIndex -= 1
                }
            },
            target?.takeIf { position in 0 until it.second.lastIndex }?.let { (key, group) ->
                stringResource(R.string.browse_category_move_down) to {
                    updateCategoryLayout(categoryLayout.moved(group, key, 1)); categoryFocusIndex += 1
                }
            },
            // The last row stays: an empty Films/Series page would lose the panel that brings rows back.
            // Nor the provider category open on screen: its row would stay while its entry vanished.
            target?.takeIf { (it.second !== baseKeys || baseKeys.size > 1) && it.first != openedProviderKey }?.let { (key, _) ->
                stringResource(R.string.browse_category_hide) to { updateCategoryLayout(categoryLayout.hiding(key)) }
            },
            categoryLayout.hidden.size.takeIf { it > 0 }?.let { n ->
                stringResource(R.string.browse_category_show_hidden, n) to { updateCategoryLayout(categoryLayout.showingAll()) }
            },
        ).let { actions -> if (actions.isEmpty()) actions else actions + (stringResource(R.string.cancel) to {}) }
    }
    LaunchedEffect(focusZone) {
        if (focusZone != FocusZone.CATEGORIES) { categoryMenuIndex = -1; categoryOkHeld = false }
    }
    LaunchedEffect(panelEntryCount) {
        categoryFocusIndex = categoryFocusIndex.coerceIn(0, (panelEntryCount - 1).coerceAtLeast(0))
    }
    fun focusCategoriesOrSidebar() {
        if (categoriesAvailable) {
            categoryFocusIndex = panelSelectedIndex.coerceIn(0, (panelEntryCount - 1).coerceAtLeast(0))
            focusZone = FocusZone.CATEGORIES
        } else focusSidebar()
    }
    // Films/Series: Right on the side navigation folds it and returns to the grid, never to the categories panel.
    fun sidebarBackToGrid(): Boolean {
        if (!tvBrowse || tvSearchMode || !canEnterResults) return false
        resultsLastNavEventTime = SystemClock.elapsedRealtime()
        focusZone = FocusZone.RESULTS
        return true
    }
    fun openCategoryRow(index: Int) {
        moveResultRow(index.coerceIn(0, activeCategories.lastIndex) - currentRowIndex)
        focusZone = FocusZone.RESULTS
    }
    fun openHistory() {
        if (historyRowShown) return openCategoryRow(0)
        // An empty history has no row: the panel stays open on it.
        if (uiState.historyItems.isEmpty()) return
        if (uiState.iptvCategoryRow != null) viewModel.closeIptvCategory()
        pendingProviderCategory = null
        historyOpen = true
        rowPositions.remove(HISTORY_ROW_ID)
        currentRowIndex = 0
        currentItemIndex = 0
        resultsLastNavEventTime = SystemClock.elapsedRealtime()
        focusZone = FocusZone.RESULTS
    }
    fun openPanelEntry(index: Int) {
        if (historyEntries == 1 && index == 0) return openHistory()
        val entry = index - historyEntries
        if (entry < baseRowCount) return openCategoryRow(entry + rowOffset)
        val (id, label) = providerCategories.getOrNull(entry - baseRowCount) ?: return
        if (providerRowShown && uiState.iptvCategoryRow?.id?.endsWith("_iptvcat_$id") == true) return openCategoryRow(0)
        historyOpen = false
        pendingProviderCategory = id
        viewModel.openIptvCategory(id, label)
    }
    // History row: a short OK opens the title (or ticks it while selecting); holding OK, or Menu,
    // opens its actions. OK therefore acts on release there.
    var historySelection by remember { mutableStateOf<Set<String>?>(null) }
    var historyMenuIndex by remember { mutableIntStateOf(-1) }
    var historyOkHeld by remember { mutableStateOf(false) }
    val onHistoryRow = tvBrowse && focusZone == FocusZone.RESULTS && !hasGridResults && !hasAiResults &&
        activeCategories.getOrNull(currentRowIndex)?.id == HISTORY_ROW_ID
    val focusedHistoryItem = if (onHistoryRow) activeCategories.getOrNull(currentRowIndex)?.items?.getOrNull(currentItemIndex) else null
    fun historyKey(item: MediaItem) = "${item.mediaType}_${item.id}"
    LaunchedEffect(onHistoryRow) {
        if (!onHistoryRow) { historySelection = null; historyMenuIndex = -1; historyOkHeld = false }
    }
    fun removeHistoryItems(items: List<MediaItem>) {
        if (items.isEmpty()) return
        val remaining = uiState.historyItems.size - items.size
        viewModel.removeFromHistory(items)
        if (remaining <= 0) historyOpen = false
        else currentItemIndex = currentItemIndex.coerceAtMost(remaining - 1)
    }
    val historySelectionNow = historySelection
    val historyMenu: List<Pair<String, () -> Unit>> = if (historySelectionNow == null) listOf(
        stringResource(R.string.browse_history_remove) to { focusedHistoryItem?.let { removeHistoryItems(listOf(it)) }; Unit },
        stringResource(R.string.browse_history_select) to { focusedHistoryItem?.let { historySelection = setOf(historyKey(it)) }; Unit },
        stringResource(R.string.cancel) to {},
    ) else listOfNotNull(
        (stringResource(R.string.browse_history_remove_selected, historySelectionNow.size) to {
            removeHistoryItems(uiState.historyItems.filter { historyKey(it) in historySelectionNow })
            historySelection = null
        }).takeIf { historySelectionNow.isNotEmpty() },
        stringResource(R.string.browse_history_select_all) to { historySelection = uiState.historyItems.mapTo(HashSet()) { historyKey(it) } },
        stringResource(R.string.browse_history_cancel_selection) to { historySelection = null },
    )
    val historyHint = when {
        !onHistoryRow -> null
        historySelectionNow != null -> stringResource(R.string.browse_history_selection_hint, historySelectionNow.size)
        else -> stringResource(R.string.browse_history_hint)
    }
    LaunchedEffect(uiState.iptvCategoryRow) {
        val row = uiState.iptvCategoryRow ?: return@LaunchedEffect
        val pending = pendingProviderCategory ?: return@LaunchedEffect
        if (!row.id.endsWith("_iptvcat_$pending")) return@LaunchedEffect
        pendingProviderCategory = null
        // An empty provider category has no row: the panel stays open on it.
        if (row.items.isEmpty()) return@LaunchedEffect
        rowPositions.remove(row.id)
        currentRowIndex = 0
        currentItemIndex = 0
        resultsLastNavEventTime = SystemClock.elapsedRealtime()
        focusZone = FocusZone.RESULTS
    }
    // The discover grid always shows poster cards, no matter what the catalogue row layout
    // setting says: the approved design shows it that way, and about twice as many titles fit
    // on a TV screen, which is the whole point of a grid. Rows and the AI grid keep following
    // the setting.
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    // Phone keeps the size it was tested with; the TV and desktop grid follows the approved
    // design instead of CollectionDetailsScreen — see DiscoverGridLayout for why and by how much.
    val screenWidthDp = configuration.screenWidthDp.dp
    val gridCardWidth = if (isTouchDevice) 138.dp else discoverGridCardWidth(screenWidthDp)
    val gridColumns = if (isTouchDevice) {
        if (isLandscape) 4 else 3
    } else {
        discoverGridColumns(screenWidthDp, gridCardWidth)
    }
    LaunchedEffect(gridSlotCount) {
        gridFocusIndex = gridFocusIndex.coerceIn(0, (gridSlotCount - 1).coerceAtLeast(0))
    }

    fun moveGridFocus(offset: Int) {
        val last = gridSlotCount - 1
        if (last < 0) return
        gridFocusIndex = (gridFocusIndex + offset).coerceIn(0, last)
        // Asking early keeps the next page ready before the user reaches the bottom edge.
        if (gridFocusIndex >= gridItems.size - gridColumns * 2) viewModel.loadMoreDiscoverGrid()
    }

    // One BACK ladder for the D-pad handler and the system BACK: results -> drawer or bar,
    // drawer/search -> their icon in the compact bar, bar -> sidebar, sidebar -> leave.
    fun backFromZone() {
        if (browseSearchOpen && focusZone != FocusZone.SIDEBAR && focusZone != FocusZone.PANEL) return closeBrowseSearch()
        when (focusZone) {
            // PANEL: the open panel is handled before this runs.
            FocusZone.PANEL -> Unit
            FocusZone.RESULTS -> {
                // TV Search: Back goes straight to the search bar, never through the Filters chips/icon.
                if (tvBrowse && showSearchBar) {
                    focusSearchInput()
                } else if (filmsOrSeries) {
                    // Films/Series: straight to the side navigation, never through the Search/Filters icons.
                    focusSidebar()
                } else if (filtersVisible) {
                    focusZone = FocusZone.FILTERS
                    val selectedIdx = quickFilters.indexOfFirst { it.isSet }.coerceAtLeast(0)
                    focusedFilterIndex = if (focusedFilterIndex in quickFilters.indices) focusedFilterIndex else selectedIdx
                    try { filtersFocusRequester.requestFocus() } catch (_: Exception) {}
                } else if (tvBrowse && !showSearchBar) {
                    focusBrowseBar()
                } else {
                    focusSearchInput()
                }
            }
            FocusZone.CATEGORIES -> focusZone = FocusZone.RESULTS
            FocusZone.FILTERS -> {
                if (tvBrowse) {
                    filtersOpen = false
                    if (showSearchBar) focusSearchInput() else focusBrowseBar()
                } else focusSearchInput()
            }
            FocusZone.RECENT -> focusSearchInput()
            FocusZone.SEARCH_INPUT -> {
                // Always progress toward the sidebar so repeated Back presses can exit Search;
                // on TV it skips the Filters icon of the bar.
                isSearchEditing = false
                keyboardController?.hide()
                if (tvBrowse) focusSidebar() else focusZone = FocusZone.SIDEBAR
            }
            FocusZone.BROWSE_BAR -> focusZone = FocusZone.SIDEBAR
            // Films/Series: Back on the side navigation always goes Home (no loop back to the posters).
            FocusZone.SIDEBAR -> if (filmsOrSeries) onNavigateToHome() else onBack()
        }
    }

    BackHandler {
        if (voiceSearch.cancelIfListening()) {
            Unit
        } else if (isSearchEditing) {
            isSearchEditing = false
            keyboardController?.hide()
            try { searchFocusRequester.requestFocus() } catch (_: Exception) {}
        } else if (openDropdown != null) {
            // The teuerste Falle of this round: BACK closes the LIST first. Closing the whole
            // panel here would throw away the half-made entry the list was opened for.
            openDropdown = null
        } else if (openPanel != null) {
            openPanel = null
            focusZone = FocusZone.FILTERS
        } else {
            backFromZone()
        }
    }

    // One D-pad handler owns zone transitions and filter selection.
    val dpadModifier = if (!isTouchDevice) {
        Modifier.onPreviewKeyEvent { event ->
            // Categories panel: a short OK opens the entry on release; holding it opened the actions instead.
            if (event.type == KeyEventType.KeyUp && categoryOkHeld && (event.key == Key.Enter || event.key == Key.DirectionCenter)) {
                categoryOkHeld = false
                if (focusZone == FocusZone.CATEGORIES && categoryMenuIndex < 0) openPanelEntry(categoryFocusIndex)
                return@onPreviewKeyEvent true
            }
            if (event.type == KeyEventType.KeyUp && historyOkHeld && (event.key == Key.Enter || event.key == Key.DirectionCenter)) {
                historyOkHeld = false
                val item = focusedHistoryItem
                val selection = historySelection
                if (item != null) {
                    if (selection == null) openSearchResult(item)
                    else historySelection = if (historyKey(item) in selection) selection - historyKey(item) else selection + historyKey(item)
                }
                return@onPreviewKeyEvent true
            }
            if (event.type == KeyEventType.KeyUp && consumedDpadKey == event.key) {
                consumedDpadKey = null
                return@onPreviewKeyEvent true
            }
            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            if ((event.key == Key.Back || event.key == Key.Escape) && voiceSearch.cancelIfListening()) {
                consumedDpadKey = event.key
                return@onPreviewKeyEvent true
            }
            if (isSearchEditing && (event.key == Key.Back || event.key == Key.Escape)) {
                isSearchEditing = false
                keyboardController?.hide()
                try { searchFocusRequester.requestFocus() } catch (_: Exception) {}
                consumedDpadKey = event.key
                return@onPreviewKeyEvent true
            }
            if (isSearchEditing) return@onPreviewKeyEvent false
            // The History actions menu owns every key while it is open.
            if (historyMenuIndex >= 0) {
                when (event.key) {
                    Key.DirectionUp -> historyMenuIndex = (historyMenuIndex - 1).coerceAtLeast(0)
                    Key.DirectionDown -> historyMenuIndex = (historyMenuIndex + 1).coerceAtMost(historyMenu.lastIndex)
                    // The repeats of the press that opened the menu must not pick an action.
                    Key.Enter, Key.DirectionCenter -> if (event.nativeKeyEvent.repeatCount == 0) {
                        val action = historyMenu.getOrNull(historyMenuIndex)?.second
                        historyMenuIndex = -1
                        action?.invoke()
                    }
                    Key.Back, Key.Escape, Key.Menu -> historyMenuIndex = -1
                    else -> Unit
                }
                consumedDpadKey = event.key
                return@onPreviewKeyEvent true
            }
            if (onHistoryRow) {
                when {
                    event.key == Key.Enter || event.key == Key.DirectionCenter -> {
                        if (event.nativeKeyEvent.repeatCount == 0) historyOkHeld = true
                        else if (historyOkHeld) {
                            historyOkHeld = false
                            historyMenuIndex = 0
                            consumedDpadKey = event.key
                        }
                        return@onPreviewKeyEvent true
                    }
                    event.key == Key.Menu -> {
                        historyMenuIndex = 0
                        consumedDpadKey = event.key
                        return@onPreviewKeyEvent true
                    }
                    (event.key == Key.Back || event.key == Key.Escape) && historySelection != null -> {
                        historySelection = null
                        consumedDpadKey = event.key
                        return@onPreviewKeyEvent true
                    }
                }
            }
            // An open panel owns every key until it is closed. Without this the chip row would
            // move at the same time and the panel would end up describing a different chip.
            if (focusZone == FocusZone.PANEL) {
                val focusedDropdown = openPanelSpec?.dropdownAt(panelFocus)
                val openList = focusedDropdown?.takeIf { it.key == openDropdown }?.entries
                val panelHandled = if (openList != null) {
                    // An open list owns every key: BACK closes the list and nothing else, and
                    // left/right are swallowed so the tiles behind it cannot move underneath.
                    when (event.key) {
                        Key.Back, Key.Escape -> { openDropdown = null; true }
                        Key.Enter, Key.DirectionCenter -> {
                            openList.getOrNull(dropdownFocusIndex)?.onToggle?.invoke()
                            openDropdown = null
                            true
                        }
                        Key.DirectionUp, Key.DirectionDown -> {
                            val step = if (event.key == Key.DirectionUp) -1 else 1
                            dropdownFocusIndex =
                                moveDropdownFocus(dropdownFocusIndex, openList.size, step)
                            true
                        }
                        Key.DirectionLeft, Key.DirectionRight -> true
                        else -> false
                    }
                } else when (event.key) {
                    Key.Back, Key.Escape -> {
                        openPanel = null
                        focusZone = FocusZone.FILTERS
                        true
                    }
                    Key.Enter, Key.DirectionCenter -> {
                        if (focusedDropdown != null) {
                            openDropdown = focusedDropdown.key
                            dropdownFocusIndex =
                                focusedDropdown.entries.indexOfFirst { it.isSelected }.coerceAtLeast(0)
                        } else {
                            openPanelSpec?.optionAt(panelFocus)?.onToggle?.invoke()
                        }
                        true
                    }
                    Key.DirectionUp, Key.DirectionDown, Key.DirectionLeft, Key.DirectionRight -> {
                        val dx = when (event.key) {
                            Key.DirectionLeft -> if (isRtl) 1 else -1
                            Key.DirectionRight -> if (isRtl) -1 else 1
                            else -> 0
                        }
                        val dy = when (event.key) {
                            Key.DirectionUp -> -1
                            Key.DirectionDown -> 1
                            else -> 0
                        }
                        val next = movePanelFocus(panelFocus, panelShapes.orEmpty(), dx, dy)
                        if (next.hasLeft) {
                            openPanel = null
                            focusZone = FocusZone.FILTERS
                        } else {
                            panelFocus = next
                        }
                        true
                    }
                    else -> false
                }
                if (panelHandled) consumedDpadKey = event.key
                return@onPreviewKeyEvent panelHandled
            }
            val effectiveKey = when (event.key) {
                Key.DirectionLeft  -> if (isRtl) Key.DirectionRight else Key.DirectionLeft
                Key.DirectionRight -> if (isRtl) Key.DirectionLeft  else Key.DirectionRight
                else -> event.key
            }
            // The categories panel owns Up/Down; Right/OK opens the row, Left goes on to the side navigation.
            if (focusZone == FocusZone.CATEGORIES && categoryMenuIndex >= 0) {
                when (event.key) {
                    Key.DirectionUp -> categoryMenuIndex = (categoryMenuIndex - 1).coerceAtLeast(0)
                    Key.DirectionDown -> categoryMenuIndex = (categoryMenuIndex + 1).coerceAtMost(categoryMenu.lastIndex)
                    // The repeats of the press that opened the menu must not pick an action.
                    Key.Enter, Key.DirectionCenter -> if (event.nativeKeyEvent.repeatCount == 0) {
                        val action = categoryMenu.getOrNull(categoryMenuIndex)?.second
                        categoryMenuIndex = -1
                        action?.invoke()
                    }
                    Key.Back, Key.Escape, Key.Menu -> categoryMenuIndex = -1
                    else -> Unit
                }
                consumedDpadKey = event.key
                return@onPreviewKeyEvent true
            }
            if (focusZone == FocusZone.CATEGORIES) {
                when (effectiveKey) {
                    Key.DirectionUp -> categoryFocusIndex = (categoryFocusIndex - 1).coerceAtLeast(0)
                    Key.DirectionDown -> categoryFocusIndex = (categoryFocusIndex + 1).coerceAtMost((panelEntryCount - 1).coerceAtLeast(0))
                    Key.DirectionLeft -> focusSidebar()
                    Key.DirectionRight -> openPanelEntry(categoryFocusIndex)
                    Key.Enter, Key.DirectionCenter -> {
                        if (event.nativeKeyEvent.repeatCount == 0) categoryOkHeld = true
                        else if (categoryOkHeld) {
                            categoryOkHeld = false
                            if (categoryMenu.isNotEmpty()) categoryMenuIndex = 0
                            consumedDpadKey = event.key
                        }
                        return@onPreviewKeyEvent true
                    }
                    Key.Menu -> if (categoryMenu.isNotEmpty()) categoryMenuIndex = 0
                    Key.Back, Key.Escape -> backFromZone()
                    else -> return@onPreviewKeyEvent false
                }
                consumedDpadKey = event.key
                return@onPreviewKeyEvent true
            }
            val handled = when (effectiveKey) {
                Key.Back, Key.Escape -> when (focusZone) {
                    // PANEL: the open panel is handled before this runs.
                    FocusZone.PANEL -> false
                    else -> { backFromZone(); true }
                }
                Key.DirectionUp -> when (focusZone) {
                    // PANEL and CATEGORIES are handled before this runs.
                    FocusZone.PANEL, FocusZone.CATEGORIES -> false
                    FocusZone.SIDEBAR -> true
                    FocusZone.BROWSE_BAR -> { focusZone = FocusZone.SIDEBAR; true }
                    FocusZone.SEARCH_INPUT -> {
                        isSearchEditing = false
                        keyboardController?.hide()
                        if (tvBrowse) focusBrowseBar() else focusZone = FocusZone.SIDEBAR
                        true
                    }
                    FocusZone.RECENT -> { focusZone = FocusZone.SEARCH_INPUT; searchFocusRequester.requestFocus(); true }
                    FocusZone.FILTERS -> {
                        if (showRecent) focusRecent()
                        else if (showSearchBar) focusSearchInput()
                        else focusBrowseBar()
                        true
                    }
                    FocusZone.RESULTS -> {
                        if (hasAiResults) false // AI grid: let native focus handle navigation
                        else if (hasGridResults && gridFocusIndex >= gridColumns) {
                            moveGridFocus(-gridColumns)
                            true
                        }
                        else if (browseGridMode && moveBrowseGridLine(down = false)) true
                        else if (!hasGridResults && currentRowIndex > 0) {
                            moveResultRow(-1)
                            true
                        }
                        else if (filtersVisible) {
                            focusZone = FocusZone.FILTERS
                            val selectedIdx = quickFilters.indexOfFirst { it.isSet }.coerceAtLeast(0)
                            focusedFilterIndex = if (focusedFilterIndex in quickFilters.indices) focusedFilterIndex else selectedIdx
                            try { filtersFocusRequester.requestFocus() } catch (_: Exception) {}
                            true
                        }
                        else if (tvBrowse && !showSearchBar) { focusBrowseBar(); true }
                        else { focusZone = FocusZone.SEARCH_INPUT; searchFocusRequester.requestFocus(); true }
                    }
                }
                Key.DirectionDown -> when (focusZone) {
                    // PANEL and CATEGORIES are handled before this runs.
                    FocusZone.PANEL, FocusZone.CATEGORIES -> false
                    // Physical Right arrives here (MainActivity maps it to Down while the pill owns the focus).
                    FocusZone.SIDEBAR -> {
                        if (sidebarBackToGrid()) Unit
                        else if (tvBrowse && !showSearchBar) focusBrowseBar()
                        else { focusZone = FocusZone.SEARCH_INPUT; searchFocusRequester.requestFocus() }
                        true
                    }
                    FocusZone.BROWSE_BAR -> {
                        if (showSearchBar) focusSearchInput()
                        else if (filtersVisible) focusFilters()
                        else if (canEnterResults) {
                            resultsLastNavEventTime = SystemClock.elapsedRealtime()
                            focusZone = FocusZone.RESULTS
                        }
                        true
                    }
                    FocusZone.SEARCH_INPUT -> {
                        isSearchEditing = false
                        keyboardController?.hide()
                        if (showRecent) focusRecent()
                        else if (filtersVisible) focusFilters()
                        else if (canEnterResults) {
                            resultsLastNavEventTime = SystemClock.elapsedRealtime()
                            focusZone = FocusZone.RESULTS
                        } else if (uiState.isLoading) {
                            enterResultsOnLoad = true
                        }
                        true
                    }
                    FocusZone.RECENT -> {
                        if (filtersVisible) focusFilters()
                        else if (canEnterResults) {
                            resultsLastNavEventTime = SystemClock.elapsedRealtime()
                            focusZone = FocusZone.RESULTS
                        }
                        true
                    }
                    FocusZone.FILTERS -> {
                        if (canEnterResults) {
                            resultsLastNavEventTime = SystemClock.elapsedRealtime()
                            focusZone = FocusZone.RESULTS
                        }
                        true
                    }
                    FocusZone.RESULTS -> {
                        if (hasAiResults) false // AI grid: let native focus handle navigation
                        else if (hasGridResults) {
                            moveGridFocus(gridColumns)
                            true
                        }
                        else if (browseGridMode) { moveBrowseGridLine(down = true); true }
                        else if (currentRowIndex < activeCategories.size - 1) {
                            moveResultRow(1)
                            true
                        }
                        else true
                    }
                }
                Key.DirectionLeft -> when (focusZone) {
                    // PANEL: the open panel is handled before this runs.
                    FocusZone.PANEL -> false
                    FocusZone.SIDEBAR -> { if (sidebarFocusIndex > 0) sidebarFocusIndex--; true }
                    FocusZone.BROWSE_BAR -> {
                        if (browseSearchAvailable && !browseBarSearchFocused) browseBarSearchFocused = true
                        else focusCategoriesOrSidebar()
                        true
                    }
                    FocusZone.RESULTS -> {
                        if (hasAiResults) false
                        else if (hasGridResults) {
                            // Left/right never wraps into another line; the first column leads to the side navigation.
                            if (gridFocusIndex % gridColumns > 0) moveGridFocus(-1) else focusCategoriesOrSidebar()
                            true
                        }
                        else {
                            // Grid: the first column opens the categories panel, a line never wraps.
                            if (if (browseGridMode) currentItemIndex % BROWSE_GRID_COLUMNS > 0 else currentItemIndex > 0) {
                                resultsLastNavEventTime = SystemClock.elapsedRealtime()
                                currentItemIndex--
                            } else focusCategoriesOrSidebar()
                            true
                        }
                    }
                    FocusZone.FILTERS -> {
                        if (focusedFilterIndex > 0) {
                            focusedFilterIndex--
                        } else focusCategoriesOrSidebar()
                        true
                    }
                    FocusZone.RECENT -> {
                        if (focusedRecentIndex > 0) focusedRecentIndex-- else focusCategoriesOrSidebar()
                        true
                    }
                    FocusZone.SEARCH_INPUT -> moveSearchBarStop(towardEnd = false)
                    else -> false
                }
                Key.DirectionRight -> when (focusZone) {
                    // PANEL: the open panel is handled before this runs.
                    FocusZone.PANEL -> false
                    FocusZone.SIDEBAR -> { if (sidebarFocusIndex < maxSidebarIndex) sidebarFocusIndex++; true }
                    FocusZone.BROWSE_BAR -> { browseBarSearchFocused = false; true }
                    FocusZone.RESULTS -> {
                        if (hasAiResults) false // AI grid: let native focus handle navigation
                        else if (hasGridResults) {
                            // Films/Series: Right on a line's last poster goes on to the next line's first.
                            if (filmsOrSeries || gridFocusIndex % gridColumns < gridColumns - 1) moveGridFocus(1)
                            true
                        }
                        else {
                            val cats = activeCategories.filter { it.items.isNotEmpty() }
                            val maxItem = (cats.getOrNull(currentRowIndex)?.items?.size ?: 1) - 1
                            if (currentItemIndex < maxItem) {
                                // Grid: index + 1 past the last column is the next line's first poster.
                                resultsLastNavEventTime = SystemClock.elapsedRealtime()
                                currentItemIndex++
                            } else if (browseGridMode && currentRowIndex < activeCategories.lastIndex) {
                                // A category's last poster: the next line is the next category's first.
                                moveResultRow(1)
                                currentItemIndex = 0
                                resultsLastNavEventTime = SystemClock.elapsedRealtime()
                            }
                            true
                        }
                    }
                    FocusZone.FILTERS -> {
                        if (focusedFilterIndex < quickFilters.size - 1) {
                            focusedFilterIndex++
                        }
                        true
                    }
                    FocusZone.RECENT -> {
                        if (focusedRecentIndex < recentSearchSlotCount(recentSearches) - 1) focusedRecentIndex++
                        true
                    }
                    FocusZone.SEARCH_INPUT -> moveSearchBarStop(towardEnd = true)
                    else -> false
                }
                Key.Enter, Key.DirectionCenter -> {
                    when (focusZone) {
                        // PANEL and CATEGORIES are handled before this runs.
                        FocusZone.PANEL, FocusZone.CATEGORIES -> false
                        FocusZone.SIDEBAR -> {
                            if (hasProfile && sidebarFocusIndex == 0) onSwitchProfile()
                            else when (val navItem = topBarFocusedItem(sidebarFocusIndex, hasProfile)) { SidebarItem.SEARCH -> { viewModel.selectType(DiscoverType.ALL); focusZone = FocusZone.SEARCH_INPUT }; SidebarItem.HOME -> onNavigateToHome(); SidebarItem.WATCHLIST -> onNavigateToWatchlist(); SidebarItem.TV -> onNavigateToTv(); SidebarItem.SETTINGS -> onNavigateToSettings(); SidebarItem.MOVIES, SidebarItem.SERIES, SidebarItem.SPORTS -> com.arflix.tv.ui.components.SideNavigation.open(navItem); null -> Unit }
                            true
                        }
                        FocusZone.BROWSE_BAR -> if (browseSearchAvailable && browseBarSearchFocused) {
                            if (browseSearchOpen) focusSearchInput()
                            else {
                                filtersOpen = false
                                browseSearchOpen = true
                                // The bar is composed next frame; the SEARCH_INPUT effect above focuses it.
                                focusZone = FocusZone.SEARCH_INPUT
                            }
                            true
                        } else {
                            filtersOpen = !filtersOpen
                            if (filtersOpen && showFilters && quickFilters.isNotEmpty()) focusFilters()
                            true
                        }
                        FocusZone.SEARCH_INPUT -> {
                            if (isMicFocused) {
                                voiceSearch.toggle()
                            } else if (isClearQueryFocused) {
                                isClearQueryFocused = false
                                enterResultsOnLoad = false
                                viewModel.updateQuery("")
                            } else {
                                startSearchEditing(event.nativeKeyEvent.repeatCount)
                            }
                            true
                        }
                        FocusZone.RECENT -> {
                            activateRecentSlot()
                            true
                        }
                        FocusZone.FILTERS -> {
                            val chip = quickFilters.getOrNull(focusedFilterIndex)
                            // The reset chip is the one control that removes itself, so the frame
                            // is moved off it in the same press rather than afterwards. The
                            // LaunchedEffect on `quickFilters.size` further up already clamps an
                            // index that is out of range, but it runs a recomposition later —
                            // long enough for one frame with no focus ring at all, and a ring
                            // that blinks out after a press is the kind of thing this row has
                            // been reported for before.
                            if (chip?.id == DiscoverFilterId.CLEAR) {
                                focusedFilterIndex = focusAfterClearChip(focusedFilterIndex)
                            }
                            chip?.onActivate?.invoke()
                            try { filtersFocusRequester.requestFocus() } catch (_: Exception) {}
                            true
                        }
                        FocusZone.RESULTS -> {
                            if (hasAiResults) false
                            else if (hasGridResults) {
                                if ((uiState.gridLoadFailed || uiState.gridScanPaused) && gridFocusIndex == gridItems.size) {
                                    viewModel.retryDiscoverGrid()
                                } else {
                                    gridItems.getOrNull(gridFocusIndex)?.let { onNavigateToDetails(it.mediaType, it.id) }
                                }
                                true
                            }
                            else {
                                // Use stable category lookup to avoid race condition with dynamic list updates
                                val cats = activeCategories.filter { it.items.isNotEmpty() }
                                val item = cats.getOrNull(currentRowIndex)?.items?.getOrNull(currentItemIndex)
                                if (item != null) openSearchResult(item)
                                true
                            }
                        }
                    }
                }
                else -> false
            }
            if (handled) consumedDpadKey = event.key
            handled
        }
    } else Modifier

    // ── TV hero: its text is the focused card at once; artwork and details wait for the focus to rest (HERO_DEBOUNCE_MS) ──
    val heroDetails by viewModel.heroDetails.collectAsStateWithLifecycle()
    val focusedRowItem = activeCategories.getOrNull(currentRowIndex)?.items?.getOrNull(currentItemIndex)
    var lastHeroItem by remember { mutableStateOf<MediaItem?>(null) }
    var restingHeroItem by remember { mutableStateOf<MediaItem?>(null) }
    // Never a title other than the focused card (the old debounced copy lagged one card behind).
    val heroItem = focusedRowItem ?: lastHeroItem
    if (tvBrowse) {
        LaunchedEffect(focusedRowItem?.mediaType, focusedRowItem?.id, focusedRowItem?.title) {
            val item = focusedRowItem ?: return@LaunchedEffect
            lastHeroItem = item
            // Rapid D-pad moves cancel this before any image or metadata is requested.
            // Pas d'attente au 1er titre d'un type (entrée Films/Séries) : le Hero suit sans appui D-pad.
            if (restingHeroItem != null && restingHeroItem?.mediaType == item.mediaType) delay(HERO_DEBOUNCE_MS)
            restingHeroItem = item
            viewModel.loadHeroDetails(item)
        }
        // The drawer opens from its icon; give it the real focus once it is composed.
        LaunchedEffect(focusZone, filtersVisible) {
            if (focusZone == FocusZone.FILTERS && filtersVisible) try { filtersFocusRequester.requestFocus() } catch (_: Exception) {}
        }
    }
    val showRowsContent = activeCategories.isNotEmpty() && !hasAiResults && !showGrid &&
        !(uiState.isLoading && !hasSearchResults)

    // Bottom of the search field: in search mode the hero image starts below it instead of showing behind it.
    var searchBarBottom by remember { mutableStateOf(0.dp) }
    val screenDensity = LocalDensity.current
    Box(modifier = Modifier.fillMaxSize().background(appBackgroundDark()).then(dpadModifier).testTag("search-screen")) {
        // LITE: no full-screen hero image; the hero's text still follows the focus.
        if (tvBrowse && showRowsContent && !com.arflix.tv.util.PerformanceMode.isLite) BrowseHeroBackdrop(
            // A backdrop of the previous card is never shown under the new title: gradient only until it rests.
            restingHeroItem?.takeIf { r -> heroItem?.let { it.id == r.id && it.mediaType == r.mediaType && it.title == r.title } == true },
            modifier = if (showSearchBar) Modifier.padding(top = searchBarBottom) else Modifier,
        )
        val sideNavItem = when (uiState.selectedType) {
            DiscoverType.MOVIES -> SidebarItem.MOVIES
            DiscoverType.TV_SHOWS -> SidebarItem.SERIES
            else -> SidebarItem.SEARCH
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (isTouchDevice) Modifier.statusBarsPadding().padding(top = 12.dp)
                    else Modifier.padding(top = AppTopBarContentTopInset)
                )
                .then(
                    if (isTouchDevice) Modifier
                    // TV: the pill is hidden outside its focus, so the content takes the full width with symmetric margins.
                    else Modifier.padding(horizontal = if (isCompactHeight) 20.dp else 28.dp)
                )
        ) {
            // ── Compact bar (TV): the Filters action on the right ──
            if (tvBrowse) {
                BrowseBar(
                    isFocused = focusZone == FocusZone.BROWSE_BAR && !(browseSearchAvailable && browseBarSearchFocused),
                    filtersActive = filtersVisible,
                    filtersSet = uiState.hasDiscoverFilters,
                    showSearch = browseSearchAvailable,
                    searchFocused = focusZone == FocusZone.BROWSE_BAR && browseBarSearchFocused,
                    modifier = Modifier.focusRequester(browseBarFocusRequester).focusable()
                )
            }

            // ── Search Bar ──
            if (showSearchBar) Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .onGloballyPositioned { with(screenDensity) { searchBarBottom = it.boundsInRoot().bottom.toDp() } }
                    .padding(
                        start = if (isTouchDevice) 16.dp else 22.dp,
                        end = if (isTouchDevice) 16.dp else 22.dp,
                        bottom = if (isCompactHeight) 6.dp else 8.dp
                    ),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                SearchInputBar(
                    query = uiState.query,
                    searchBarWidth = searchBarWidth,
                    isTouchDevice = isTouchDevice,
                    isFocused = focusZone == FocusZone.SEARCH_INPUT || isSearchEditing,
                    isEditing = isSearchEditing,
                    isClearFocused = isClearQueryFocused && focusZone == FocusZone.SEARCH_INPUT,
                    onClear = { enterResultsOnLoad = false; viewModel.updateQuery("") },
                    showMic = voiceSearch.isAvailable,
                    isMicFocused = isMicFocused && focusZone == FocusZone.SEARCH_INPUT,
                    isListening = voiceSearch.isListening,
                    onMic = voiceSearch::toggle,
                    searchFocusRequester = searchFocusRequester,
                    textInputFocusRequester = textInputFocusRequester,
                    onQueryChange = { enterResultsOnLoad = false; viewModel.updateQuery(it) },
                    onSearch = {
                        viewModel.search()
                        viewModel.rememberSearch()
                        keyboardController?.hide()
                        isSearchEditing = false
                        enterResultsOnLoad = !isTouchDevice
                    },
                    onFocused = {
                        if (focusZone == FocusZone.SEARCH_INPUT) {
                            isSearchInputFocused = true
                        }
                    },
                    onFocusLost = { isSearchInputFocused = false },
                    onStartEditing = { repeatCount -> startSearchEditing(repeatCount) },
                    onMoveUp = {
                        isSearchEditing = false
                        keyboardController?.hide()
                        if (tvBrowse) focusBrowseBar() else focusZone = FocusZone.SIDEBAR
                    },
                    onMoveDown = {
                        isSearchEditing = false
                        keyboardController?.hide()
                        if (showRecent) {
                            focusRecent()
                        } else if (filtersVisible) {
                            focusFilters()
                        } else if (canEnterResults) {
                            resultsLastNavEventTime = SystemClock.elapsedRealtime()
                            focusZone = FocusZone.RESULTS
                        }
                    }
                )
            }

            if (showRecent) {
                RecentSearchRow(
                    queries = recentSearches,
                    focusedIndex = focusedRecentIndex,
                    isRowFocused = focusZone == FocusZone.RECENT,
                    isTouchDevice = isTouchDevice,
                    onSearch = { query ->
                        keyboardController?.hide()
                        isSearchEditing = false
                        viewModel.searchRecent(query)
                    },
                    onClear = viewModel::clearRecentSearches,
                    // Phones line the row up with the search field and results instead of centring it.
                    modifier = if (isTouchDevice) Modifier.fillMaxWidth() else Modifier.align(Alignment.CenterHorizontally),
                    focusRequester = if (isTouchDevice) null else recentFocusRequester
                )
            }

            // ── Filter row (discover mode) — one painted focus, no native focus target ──
            // On TV it is the drawer opened by the Filters icon.
            if (showFilters && (!tvBrowse || filtersOpen)) {
                DiscoverFilterRow(
                    chips = quickFilters,
                    focusedIndex = focusedFilterIndex,
                    isRowFocused = focusZone == FocusZone.FILTERS || focusZone == FocusZone.PANEL,
                    isTouchDevice = isTouchDevice,
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .padding(bottom = if (isTouchDevice) 4.dp else 0.dp),
                    focusRequester = if (isTouchDevice) null else filtersFocusRequester
                )
                // On a TV the panel hangs under the chip that opened it, as in the draft. The
                // phone gets the same content from the bottom edge instead — further down, at
                // the screen's outer box, because that is the only place a sheet can sit OVER
                // the grid instead of pushing it down.
                if (!isTouchDevice) {
                    openPanelSpec?.let { spec ->
                        DiscoverFilterPanel(
                            spec = spec,
                            focus = panelFocus,
                            openDropdownKey = openDropdown,
                            dropdownFocusIndex = dropdownFocusIndex,
                            isTouchDevice = false,
                            modifier = Modifier
                                .align(Alignment.CenterHorizontally)
                                .fillMaxWidth(0.62f)
                                .padding(vertical = 4.dp)
                        )
                    }
                }
            }

            // ── Content ──
            when {
                uiState.isLoading && !hasSearchResults -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator(color = Pink, size = 48.dp) }

                hasAiResults -> {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 4.dp, bottom = 6.dp)) {
                        Icon(Icons.Default.AutoAwesome, null, tint = AccentGreen, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(6.dp))
                        Text(uiState.aiInterpretation ?: "", style = ArflixTypography.body.copy(fontSize = 14.sp, fontWeight = FontWeight.Medium), color = Color.White.copy(alpha = 0.85f))
                    }
                    ContentGrid(items = uiState.aiResults, usePosterCards = aiUsePosterCards, isLoading = false, isTouchDevice = isTouchDevice, onItemClick = openSearchResult, onLoadMore = {})
                }

                uiState.query.trim().length >= MIN_SEARCH_QUERY_LENGTH && !uiState.isAiSearch && !hasSearchResults && youTubeRow == null -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(if (uiState.error != null) stringResource(R.string.error_loading)
                            else "${stringResource(R.string.no_results_for)} \"${uiState.query}\"",
                            style = ArflixTypography.body, color = TextSecondary)
                    }
                }

                showGrid && uiState.isGridLoading && gridItems.isEmpty() ->
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator(color = Pink, size = 48.dp) }

                showGrid && gridItems.isEmpty() && !(uiState.gridLoadFailed || uiState.gridScanPaused) -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(stringResource(R.string.no_results), style = ArflixTypography.body, color = TextSecondary)
                    }
                }

                showGrid -> ContentGrid(
                    items = gridItems,
                    usePosterCards = true,
                    isLoading = uiState.isGridLoadingMore,
                    isTouchDevice = isTouchDevice,
                    onItemClick = { onNavigateToDetails(it.mediaType, it.id) },
                    onLoadMore = { viewModel.loadMoreDiscoverGrid() },
                    loadFailed = uiState.gridLoadFailed,
                    scanPaused = uiState.gridScanPaused,
                    onRetry = { viewModel.retryDiscoverGrid() },
                    modifier = if (isTouchDevice) Modifier else Modifier.focusRequester(resultsFocusRequester).focusable(),
                    columns = gridColumns,
                    cardWidth = gridCardWidth,
                    // One line with an ellipsis, as in the approved design. A second line would
                    // make cards with long titles taller than their neighbours, and at 105 dp
                    // that is most of them — the rows of the grid would stop lining up.
                    titleMaxLines = 1,
                    manualFocusIndex = if (isTouchDevice) null else gridFocusIndex,
                    isZoneFocused = focusZone == FocusZone.RESULTS,
                    gridState = discoverGridState
                )

                (uiState.isDiscoverLoading || holdForNewRow) && activeCategories.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator(color = Pink, size = 48.dp) }

                activeCategories.isNotEmpty() -> {
                    if (tvBrowse) {
                        BrowseHeroInfo(
                            item = heroItem,
                            details = heroDetails?.takeIf { d -> heroItem?.let { it.id == d.id && it.mediaType == d.mediaType } == true },
                            modifier = Modifier.fillMaxWidth()
                                // 0.30 leaves room for the full 2:3 poster row on a 540 dp-tall TV.
                                .height(configuration.screenHeightDp.dp * if (showSearchBar || filtersVisible) 0.26f else 0.30f)
                        )
                    }
                    // Row-based content (discover rows or search results) - HomeScreen pattern
                    // Films ↔ Séries : nouvelle liste, placée d'emblée sur la 1re rangée (pas le défilement de l'autre type).
                    key(uiState.query, uiState.selectedType) { RowsLayer(
                        heroMode = tvBrowse,
                        gridColumns = if (browseGridMode) BROWSE_GRID_COLUMNS else null,
                        categories = activeCategories,
                        cardLogoUrls = activeLogoUrls,
                        currentRowIndex = currentRowIndex,
                        currentItemIndex = currentItemIndex,
                        lastNavEventTime = resultsLastNavEventTime,
                        fastScrollThresholdMs = fastScrollThresholdMs,
                        isFocused = focusZone == FocusZone.RESULTS,
                        isTouchDevice = isTouchDevice,
                        modifier = if (isTouchDevice) Modifier else Modifier.focusRequester(resultsFocusRequester).focusable(),
                        selectedKeys = historySelectionNow.orEmpty(),
                        currentRowHint = historyHint,
                        onItemClick = openSearchResult
                    ) }
                }
            }
        }

        // Drawn after the content so the side navigation always stays in front of it.
        val panelTitles = if (tvBrowse && focusZone == FocusZone.CATEGORIES)
            (if (historyEntries == 1) listOf(if (uiState.historyItems.isEmpty()) stringResource(R.string.browse_history_empty) else historyTitle) else emptyList()) +
                activeCategories.drop(rowOffset).map { localizedDiscoverRowTitle(it) } + providerCategories.map { it.second }
        else emptyList()
        if (tvBrowse && focusZone == FocusZone.CATEGORIES) BrowseCategoryPanel(
            titles = panelTitles,
            focusedIndex = categoryFocusIndex,
            selectedIndex = panelSelectedIndex,
            // Flush with the screen's left edge (start = 0), full height.
            modifier = Modifier.align(Alignment.CenterStart)
        )
        // Beside the panel (300 dp), so the entry being moved stays in view.
        if (tvBrowse && focusZone == FocusZone.CATEGORIES && categoryMenuIndex >= 0) BrowseActionsMenu(
            title = panelTitles.getOrNull(categoryFocusIndex).orEmpty(),
            labels = categoryMenu.map { it.first },
            focusedIndex = categoryMenuIndex,
            modifier = Modifier.align(Alignment.CenterStart).padding(start = 316.dp)
        )
        if (tvBrowse && historyMenuIndex >= 0) BrowseActionsMenu(
            labels = historyMenu.map { it.first },
            focusedIndex = historyMenuIndex,
            modifier = Modifier.align(Alignment.Center)
        )
        if (!isTouchDevice) AppTopBar(selectedItem = sideNavItem, isFocused = focusZone == FocusZone.SIDEBAR, focusedIndex = sidebarFocusIndex)

        // The phone sheet. One surface, not two (E8): the same panel, only anchored to the
        // bottom edge where a thumb reaches it, instead of to the chip it belongs to.
        if (isTouchDevice) {
            openPanelSpec?.let { spec ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.45f))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            openDropdown = null
                            openPanel = null
                        }
                )
                DiscoverFilterPanel(
                    spec = spec,
                    focus = null,
                    openDropdownKey = openDropdown,
                    dropdownFocusIndex = dropdownFocusIndex,
                    isTouchDevice = true,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                        .padding(bottom = 12.dp + LocalBottomBarHeight.current)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {},
                    onOpenDropdown = { field ->
                        openDropdown = if (openDropdown == field.key) null else field.key
                    },
                    onPickFromDropdown = { option ->
                        option.onToggle()
                        openDropdown = null
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SearchInputBar(
    query: String,
    searchBarWidth: Dp,
    isTouchDevice: Boolean,
    isFocused: Boolean,
    isEditing: Boolean,
    isClearFocused: Boolean,
    onClear: () -> Unit,
    showMic: Boolean,
    isMicFocused: Boolean,
    isListening: Boolean,
    onMic: () -> Unit,
    searchFocusRequester: FocusRequester,
    textInputFocusRequester: FocusRequester,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    onFocused: () -> Unit,
    onFocusLost: () -> Unit,
    onStartEditing: (Int) -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit
) {
    if (isTouchDevice) {
        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            placeholder = { Text(stringResource(R.string.search), style = ArflixTypography.body, color = TextSecondary) },
            leadingIcon = { Icon(Icons.Default.Search, null, tint = if (isFocused) Pink else TextSecondary, modifier = Modifier.size(22.dp)) },
            trailingIcon = if (query.isNotEmpty()) {
                {
                    Icon(
                        Icons.Default.Close,
                        contentDescription = stringResource(R.string.search_clear_query),
                        tint = TextSecondary,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onClear)
                            .padding(9.dp)
                            .testTag("search-clear")
                    )
                }
            } else null,
            textStyle = ArflixTypography.body.copy(color = TextPrimary),
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onSearch() }),
            colors = TextFieldDefaults.colors(
                focusedTextColor = TextPrimary,
                unfocusedTextColor = TextPrimary,
                cursorColor = Color.White,
                focusedContainerColor = BackgroundCard,
                unfocusedContainerColor = BackgroundCard,
                focusedIndicatorColor = Color.White,
                unfocusedIndicatorColor = Color.White.copy(alpha = 0.18f)
            ),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("search-input")
                .focusRequester(searchFocusRequester)
                .onFocusChanged {
                    if (it.isFocused) onFocused() else onFocusLost()
                }
        )
        return
    }

    val shape = rememberArvioCardShape(10.dp)
    ArvioFocusableSurface(
        modifier = Modifier
            .width(searchBarWidth)
            .height(54.dp)
            .onPreviewKeyEvent { event ->
                if (!isFocused || isEditing) return@onPreviewKeyEvent false
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.DirectionUp -> { onMoveUp(); true }
                    Key.DirectionDown -> { onMoveDown(); true }
                    Key.Enter, Key.DirectionCenter -> { onStartEditing(event.nativeKeyEvent.repeatCount); true }
                    else -> false
                }
            }
            .focusRequester(searchFocusRequester),
        shape = shape,
        backgroundColor = Color.White.copy(alpha = if (isFocused) 0.075f else 0.045f),
        outlineColor = Color.White,
        outlineWidth = if (isFocused) 3.dp else 2.dp,
        glowWidth = if (isFocused) 2.dp else 0.dp,
        glowAlpha = 0.22f,
        focusedScale = 1f,
        pressedScale = 0.985f,
        useSystemFocusForVisuals = false,
        isFocusedOverride = isFocused,
        onClick = { onStartEditing(0) },
        onFocusChanged = { if (it) onFocused() else onFocusLost() }
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Default.Search, null, tint = if (isFocused) Color.White else TextSecondary, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(12.dp))
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                readOnly = !isEditing,
                textStyle = ArflixTypography.body.copy(color = TextPrimary, fontSize = 17.sp),
                cursorBrush = SolidColor(Color.White),
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSearch() }),
                modifier = Modifier
                    .weight(1f)
                    .testTag("search-input")
                    .focusRequester(textInputFocusRequester),
                decorationBox = { inner ->
                    if (query.isEmpty()) {
                        Text(
                            stringResource(if (isListening) R.string.search_voice_listening else R.string.search),
                            style = ArflixTypography.body.copy(fontSize = 17.sp),
                            color = Color.White.copy(alpha = if (isListening) 0.7f else 0.32f)
                        )
                    }
                    inner()
                }
            )
            if (query.isNotEmpty()) {
                Spacer(Modifier.width(8.dp))
                // Painted, not focusable: the screen's D-pad handler moves onto it (see isClearFocused).
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(if (isClearFocused) Color.White else Color.White.copy(alpha = 0.08f))
                        .semantics { onClick { onClear(); true } }
                        .testTag("search-clear")
                ) {
                    Icon(
                        Icons.Default.Close,
                        contentDescription = stringResource(R.string.search_clear_query),
                        tint = if (isClearFocused) Color.Black else TextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            if (showMic) {
                Spacer(Modifier.width(8.dp))
                // Painted, not focusable, like the clear button (see isMicFocused). Pink while it
                // listens, pulsing so it reads as live.
                val pulse = if (isListening) {
                    rememberInfiniteTransition(label = "voice").animateFloat(
                        initialValue = 1f, targetValue = 1.18f,
                        animationSpec = infiniteRepeatable(tween(600), RepeatMode.Reverse),
                        label = "voicePulse"
                    ).value
                } else 1f
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(34.dp)
                        .graphicsLayer { scaleX = pulse; scaleY = pulse }
                        .clip(CircleShape)
                        .background(
                            when {
                                isListening -> Pink
                                isMicFocused -> Color.White
                                else -> Color.White.copy(alpha = 0.08f)
                            }
                        )
                        .semantics { onClick { onMic(); true } }
                        .testTag("search-voice")
                ) {
                    Icon(
                        Icons.Default.Mic,
                        contentDescription = stringResource(R.string.search_voice),
                        tint = when {
                            isListening -> Color.White
                            isMicFocused -> Color.Black
                            else -> TextSecondary
                        },
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

// ── Rows Layer (HomeScreen pattern - manual focus, smooth scroll) ────────────

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun RowsLayer(
    categories: List<Category>, cardLogoUrls: Map<String, String>,
    currentRowIndex: Int, currentItemIndex: Int,
    lastNavEventTime: Long,
    fastScrollThresholdMs: Long,
    isFocused: Boolean,
    isTouchDevice: Boolean,
    modifier: Modifier = Modifier,
    /** TV browse: poster cards without a caption (the hero shows it), rating badge, "i / n" counter. */
    heroMode: Boolean = false,
    /** Films/Series (TV): each category is a grid of this many posters a line instead of one horizontal row. */
    gridColumns: Int? = null,
    /** Cards ticked in the History selection ("type_id"). */
    selectedKeys: Set<String> = emptySet(),
    /** Key help shown after the current row's title (History row). */
    currentRowHint: String? = null,
    onItemClick: (MediaItem) -> Unit
) {
    val configuration = LocalConfiguration.current
    val density = LocalDensity.current
    val screenHeight = configuration.screenHeightDp

    val focusBleedPadding = if (isTouchDevice) 16.dp else 22.dp

    val listState = rememberLazyListState()
    var lastAppliedTargetIndex by remember { mutableIntStateOf(-1) }
    var lastAppliedRowId by remember { mutableStateOf<String?>(null) }
    // Grid mode: one list entry per line (category index, line); the title rides on line 0.
    val gridLines = remember(categories, gridColumns) {
        gridColumns?.let { cols -> categories.flatMapIndexed { c, cat -> List(maxOf(1, (cat.items.size + cols - 1) / cols)) { c to it } } }
    }
    val targetIndex = if (gridLines != null && gridColumns != null) {
        gridLines.indexOf(currentRowIndex to currentItemIndex / gridColumns).coerceAtLeast(0)
    } else currentRowIndex.coerceIn(0, (categories.size - 1).coerceAtLeast(0))

    // Only move the results viewport in response to actual D-pad navigation on TV.
    if (!isTouchDevice) {
        val targetRowId = categories.getOrNull(currentRowIndex)?.id
        LaunchedEffect(targetIndex, isFocused, targetRowId) {
            val currentFirst = listState.firstVisibleItemIndex
            // A row inserted above the focused one (provider "Nouveautés" arriving after Trending) keeps the
            // viewport on the old row by key: follow the focus there too, without waiting for a key press.
            val rowReplaced = lastAppliedRowId != null && lastAppliedRowId != targetRowId
            lastAppliedRowId = targetRowId
            val initialPlacement = lastAppliedTargetIndex < 0 || rowReplaced
            if (currentFirst == targetIndex) {
                lastAppliedTargetIndex = targetIndex
                return@LaunchedEffect
            }

            val recentUserNav = lastNavEventTime > 0L &&
                (SystemClock.elapsedRealtime() - lastNavEventTime) <= fastScrollThresholdMs
            if (!initialPlacement && !recentUserNav) return@LaunchedEffect

            val jump = kotlin.math.abs(targetIndex - currentFirst)
            if (!initialPlacement && jump <= 5) {
                listState.animateScrollToItem(targetIndex)
            } else {
                listState.scrollToItem(targetIndex)
            }
            lastAppliedTargetIndex = targetIndex
        }
    }

    val rowTitle: @Composable (Category, Boolean) -> Unit = { category, isCurrentRow ->
        Row(
            modifier = Modifier.padding(
                start = if (isTouchDevice) 16.dp else focusBleedPadding,
                bottom = if (isTouchDevice) 4.dp else 4.dp,
                top = if (isTouchDevice) 0.dp else 4.dp
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                localizedDiscoverRowTitle(category),
                style = if (isTouchDevice) {
                    // Same row title as the phone Home screen.
                    ArflixTypography.sectionTitle.copy(
                        fontSize = 20.sp,
                        lineHeight = 26.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.2).sp
                    )
                } else {
                    ArvioSkin.typography.sectionTitle.copy(fontSize = 15.sp)
                },
                color = if (isTouchDevice) Color.White else Color.White.copy(alpha = if (isCurrentRow) 0.9f else 0.5f)
            )
            // shortcut: counts the loaded titles (20-30), not the catalogue total; page the rows to show more.
            if (heroMode && isCurrentRow && category.items.isNotEmpty()) {
                Text(
                    "${currentItemIndex.coerceIn(0, category.items.lastIndex) + 1} / ${category.items.size}",
                    style = ArvioSkin.typography.sectionTitle.copy(fontSize = 13.sp, fontWeight = FontWeight.Normal),
                    color = Color.White.copy(alpha = 0.55f)
                )
            }
            if (isCurrentRow && currentRowHint != null) {
                Text(
                    currentRowHint,
                    style = ArvioSkin.typography.sectionTitle.copy(fontSize = 12.sp, fontWeight = FontWeight.Normal),
                    color = Color.White.copy(alpha = 0.55f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
    val posterCard: @Composable (Category, Int, MediaItem, Dp, Boolean, Boolean, Boolean) -> Unit =
        { category, itemIdx, item, itemWidth, isPortrait, showCaption, isCurrentRow ->
        val isLandscapeRow = !isPortrait && (category.id == YOUTUBE_SEARCH_ROW_ID ||
            category.id == SEARCH_LIVE_ROW_ID || category.id == SEARCH_REPLAY_ROW_ID || category.id == SEARCH_SPORTS_ROW_ID)
        val itemIsFocused = !isTouchDevice && isCurrentRow && itemIdx == currentItemIndex
        Box {
        MediaCard(
            item = item.copy(
                title = buildCardTitle(item),
                subtitle = buildCardSubtitle(item),
                releaseDate = null,
                year = ""
            ),
            width = itemWidth,
            isLandscape = !isPortrait,
            logoImageUrl = cardLogoUrls["${item.mediaType}_${item.id}"]?.takeUnless { gridColumns != null && com.arflix.tv.util.PerformanceMode.isLite },
            showProgress = false,
            // One line for YouTube, so the channel and length below it stay in view.
            titleMaxLines = if (isLandscapeRow) 1 else 2,
            subtitleMaxLines = 1,
            showTitle = showCaption,
            showSubtitle = showCaption,
            isFocusedOverride = itemIsFocused,
            enableSystemFocus = false,
            artworkPainter = youTubeSearchCardPainter(item),
            onFocused = {},
            onClick = { onItemClick(item) },
            modifier = Modifier.testTag("search-card-${category.id}-${item.mediaType}-${item.id}")
                .semantics { selected = itemIsFocused }
                .then(if (isTouchDevice) Modifier.clickable { onItemClick(item) } else Modifier)
        )
        if (heroMode && item.tmdbRating.isNotBlank()) {
            PosterRatingBadge(item.tmdbRating, Modifier.align(Alignment.TopStart).padding(6.dp))
        }
        if ("${item.mediaType}_${item.id}" in selectedKeys) {
            Icon(
                Icons.Default.CheckCircle, contentDescription = null, tint = Pink,
                modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).size(24.dp)
                    .background(Color.Black.copy(alpha = 0.6f), CircleShape)
            )
        }
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        if (gridLines != null && gridColumns != null) {
            // 8 posters fill the width between two symmetric focus margins; LITE skips the logo overlays (no extra image requests).
            val gap = 14.dp
            val cardWidth = (maxWidth - focusBleedPadding * 2 - gap * (gridColumns - 1)) / gridColumns
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(top = focusBleedPadding / 2, bottom = maxHeight * 0.6f),
                modifier = Modifier.fillMaxSize().arvioDpadFocusGroup()
            ) {
                items(gridLines.size, key = { "${categories[gridLines[it].first].id}:${gridLines[it].second}" }, contentType = { "SearchScreen.gridLine" }) { lineIndex ->
                    val (catIndex, line) = gridLines[lineIndex]
                    val category = categories[catIndex]
                    val isCurrentRow = isFocused && catIndex == currentRowIndex
                    Column(Modifier.fillMaxWidth().graphicsLayer { alpha = if (!isFocused || catIndex <= currentRowIndex) 1f else 0.3f }) {
                        if (line == 0) rowTitle(category, isCurrentRow)
                        Row(
                            modifier = Modifier.padding(start = focusBleedPadding, end = focusBleedPadding, top = 6.dp, bottom = 14.dp),
                            horizontalArrangement = Arrangement.spacedBy(gap)
                        ) {
                            val from = line * gridColumns
                            for (itemIdx in from until minOf(from + gridColumns, category.items.size)) {
                                val item = category.items[itemIdx]
                                posterCard(category, itemIdx, item, cardWidth, true, false, isCurrentRow)
                            }
                        }
                    }
                }
            }
        } else LazyColumn(
            state = listState,
            contentPadding = PaddingValues(
                top = if (isTouchDevice) 4.dp else focusBleedPadding / 2,
                bottom = if (isTouchDevice) 16.dp + LocalBottomBarInset.current else maxHeight * 0.6f
            ),
            modifier = Modifier.fillMaxSize().arvioDpadFocusGroup(),
            verticalArrangement = Arrangement.spacedBy(if (isTouchDevice) 20.dp else 0.dp)
        ) {
            items(categories.size, key = { categories[it].id }, contentType = { "SearchScreen.categories" }) { index ->
                val category = categories[index]
                val isCurrentRow = !isTouchDevice && isFocused && index == currentRowIndex
                val rowKey = remember(category.id) { "search:${category.id}" }
                val rowUsePosterCards = rememberCatalogueRowLayoutMode(rowKey) == CardLayoutMode.POSTER
                // YouTube artwork is 16:9; a poster crop would cut most of it away.
                // Channel logos, programme stills and YouTube artwork are not posters.
                val isLandscapeRow = category.id == YOUTUBE_SEARCH_ROW_ID ||
                    category.id == SEARCH_LIVE_ROW_ID || category.id == SEARCH_REPLAY_ROW_ID || category.id == SEARCH_SPORTS_ROW_ID
                val isPortrait = !isLandscapeRow && (heroMode || category.isPortrait(rowUsePosterCards))
                val showCaption = !heroMode || isLandscapeRow
                val itemWidth = if (isTouchDevice) {
                    if (isPortrait) 112.dp else 168.dp
                } else {
                    if (isPortrait) 105.dp else 210.dp
                }
                val baseRowHeight = if (heroMode && !showCaption) {
                    // Poster only (105 dp wide, 2:3) plus the row title.
                    if (screenHeight <= 640) 206.dp else 216.dp
                } else if (isPortrait) {
                    // Poster cards (2:3) need extra vertical room for title + date below the image
                    if (screenHeight <= 640) 271.dp else 309.dp
                } else {
                    // Landscape cards still render title + subtitle below artwork.
                    if (screenHeight <= 640) 210.dp else 274.dp
                }
                val rowHeight = baseRowHeight + focusBleedPadding
                // Fade non-current rows on TV only
                val rowAlpha by animateFloatAsState(
                    targetValue = if (isTouchDevice || !isFocused || index <= currentRowIndex) 1f else 0.3f,
                    animationSpec = tween(250), label = "rowAlpha"
                )

                val rowContent = @Composable {
                    Column(modifier = Modifier.fillMaxWidth().testTag("search-row-${category.id}")) {
                        rowTitle(category, isCurrentRow)

                        // The keyed lazy item saves this state across disposal and navigation.
                        val rowState = rememberLazyListState()
                        // Keep visible cards still; only scroll enough to reveal a clipped selection.
                        if (!isTouchDevice) {
                            LaunchedEffect(isCurrentRow, currentItemIndex) {
                                if (!isCurrentRow) return@LaunchedEffect
                                val safeIndex = currentItemIndex.coerceIn(0, (category.items.size - 1).coerceAtLeast(0))
                                val first = rowState.firstVisibleItemIndex
                                val visibleItems = rowState.layoutInfo.visibleItemsInfo
                                val targetInfo = visibleItems.firstOrNull { it.index == safeIndex }
                                if (targetInfo == null) {
                                    if (kotlin.math.abs(safeIndex - first) > 6) rowState.scrollToItem(safeIndex)
                                    else rowState.animateScrollToItem(safeIndex)
                                } else {
                                    val margin = with(density) { focusBleedPadding.roundToPx() }
                                    val end = rowState.layoutInfo.viewportEndOffset - margin
                                    val delta = when {
                                        targetInfo.offset < 0 -> targetInfo.offset
                                        targetInfo.offset + targetInfo.size > end -> targetInfo.offset + targetInfo.size - end
                                        else -> 0
                                    }
                                    if (delta != 0) rowState.animateScrollBy(delta.toFloat())
                                }
                            }
                        }

                        LazyRow(
                            state = rowState,
                            modifier = Modifier.arvioDpadFocusGroup(),
                            contentPadding = if (isTouchDevice) {
                                PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 4.dp)
                            } else {
                                PaddingValues(
                                    start = focusBleedPadding,
                                    end = itemWidth + 56.dp,
                                    top = 8.dp,
                                    bottom = focusBleedPadding + 12.dp
                                )
                            },
                            horizontalArrangement = Arrangement.spacedBy(if (isTouchDevice) 14.dp else 18.dp)
                        ) {
                            itemsIndexed(category.items, key = { _, item -> "${item.mediaType}_${item.id}" }, contentType = { _, _ -> "SearchScreen.category" }) { itemIdx, item ->
                                posterCard(category, itemIdx, item, itemWidth, isPortrait, showCaption, isCurrentRow)
                            }
                        }
                    }
                }

                if (isTouchDevice) {
                    rowContent()
                } else {
                    Box(modifier = Modifier.fillMaxWidth().height(rowHeight).graphicsLayer { alpha = rowAlpha }) {
                        rowContent()
                    }
                }
            }
        }
    }
}

// ── Content Grid (AI results and the filtered discover grid) ────────────────

private fun defaultGridCardWidth(usePosterCards: Boolean, isTouchDevice: Boolean): Dp = when {
    usePosterCards && isTouchDevice -> 120.dp
    usePosterCards -> 105.dp
    isTouchDevice -> 200.dp
    else -> 210.dp
}

/** Asks for the next page while the last visible cards are still a screenful away. */
@Composable
private fun LoadMoreWhenGridNearsEnd(gridState: LazyGridState, itemCount: Int, onLoadMore: () -> Unit) {
    LaunchedEffect(gridState.firstVisibleItemIndex, itemCount) {
        val lastVisible = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
        if (itemCount > 0 && lastVisible >= itemCount - 8) onLoadMore()
    }
}

/**
 * Manual focus paints no system focus, so the viewport has to follow the index itself — the same
 * job `RowsLayer` does for a row, and it needs the same second case for a card that is only
 * clipped at an edge. The decision lives in [gridFollowFor]; this is the part that touches the
 * grid. Both content paddings are taken off first — the grid has one at the top too — and grid
 * infos carry IntOffset/IntSize, hence `.offset.y` and `.size.height`.
 */
@Composable
private fun FollowFocusedGridItem(gridState: LazyGridState, focusedIndex: Int?, itemCount: Int) {
    if (focusedIndex == null) return
    LaunchedEffect(focusedIndex, itemCount) {
        if (itemCount == 0) return@LaunchedEffect
        val target = focusedIndex.coerceIn(0, itemCount - 1)
        val layout = gridState.layoutInfo
        val targetInfo = layout.visibleItemsInfo.firstOrNull { it.index == target }
        val follow = gridFollowFor(
            targetIndex = target,
            firstVisibleIndex = layout.visibleItemsInfo.firstOrNull()?.index ?: 0,
            targetOffsetY = targetInfo?.offset?.y,
            targetHeight = targetInfo?.size?.height ?: 0,
            viewportStart = layout.viewportStartOffset + layout.beforeContentPadding,
            viewportEnd = layout.viewportEndOffset - layout.afterContentPadding
        )
        when (follow) {
            is GridFollow.Stay -> Unit
            is GridFollow.ScrollBy -> gridState.animateScrollBy(follow.delta.toFloat())
            is GridFollow.ScrollTo ->
                if (follow.animate) gridState.animateScrollToItem(follow.index)
                else gridState.scrollToItem(follow.index)
        }
    }
}

/**
 * One grid for both users of it. The AI results keep native focus ([manualFocusIndex] `null`,
 * adaptive columns); the discover grid passes a fixed column count and its own focus index, so
 * it behaves exactly like [RowsLayer] — one remembered position, one white ring, no second
 * native focus target that the screen's D-pad handler would have to fight.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun ContentGrid(
    items: List<MediaItem>,
    usePosterCards: Boolean,
    isLoading: Boolean,
    isTouchDevice: Boolean,
    onItemClick: (MediaItem) -> Unit,
    onLoadMore: () -> Unit,
    modifier: Modifier = Modifier,
    columns: Int? = null,
    cardWidth: Dp? = null,
    titleMaxLines: Int = 2,
    manualFocusIndex: Int? = null,
    isZoneFocused: Boolean = true,
    gridState: LazyGridState = rememberLazyGridState(),
    loadFailed: Boolean = false,
    scanPaused: Boolean = false,
    onRetry: () -> Unit = {}
) {
    val itemWidth = cardWidth ?: defaultGridCardWidth(usePosterCards, isTouchDevice)
    LoadMoreWhenGridNearsEnd(gridState, items.size, onLoadMore)
    FollowFocusedGridItem(gridState, manualFocusIndex, items.size + if (loadFailed || scanPaused) 1 else 0)

    val focusBleedPadding = if (isTouchDevice) 16.dp else 24.dp
    LazyVerticalGrid(
        state = gridState,
        columns = columns?.let { GridCells.Fixed(it) }
            ?: GridCells.Adaptive(minSize = itemWidth + (if (isTouchDevice) 8.dp else focusBleedPadding)),
        contentPadding = PaddingValues(start = focusBleedPadding, end = focusBleedPadding, top = focusBleedPadding, bottom = focusBleedPadding + LocalBottomBarInset.current),
        horizontalArrangement = Arrangement.spacedBy(if (isTouchDevice) 14.dp else 18.dp),
        verticalArrangement = Arrangement.spacedBy(if (isTouchDevice) 18.dp else 26.dp),
        modifier = modifier.fillMaxSize().arvioDpadFocusGroup()
    ) {
        items(items.size, key = { "${items[it].mediaType}_${items[it].id}" }, contentType = { "SearchScreen.items" }) { idx ->
            val item = items[idx]
            val itemIsFocused = manualFocusIndex != null && isZoneFocused && idx == manualFocusIndex
            MediaCard(
                item = item.copy(
                    title = buildCardTitle(item),
                    subtitle = buildCardSubtitle(item),
                    releaseDate = null,
                    year = ""
                ),
                width = itemWidth,
                isLandscape = !usePosterCards,
                showProgress = false,
                titleMaxLines = titleMaxLines,
                subtitleMaxLines = 1,
                isFocusedOverride = itemIsFocused,
                enableSystemFocus = manualFocusIndex == null && !isTouchDevice,
                onFocused = {},
                onClick = { onItemClick(item) },
                modifier = Modifier
                    .semantics { selected = itemIsFocused }
                    .then(if (isTouchDevice) Modifier.clickable { onItemClick(item) } else Modifier)
            )
        }
        if (loadFailed || scanPaused) {
            item(key = "discover_retry", span = { GridItemSpan(maxLineSpan) }, contentType = "SearchScreen.discover_retry") {
                val retryFocused = isZoneFocused && manualFocusIndex == items.size
                Text(
                    text = if (loadFailed) stringResource(R.string.search_discover_load_failed) + " · " + stringResource(R.string.retry)
                    else stringResource(R.string.search_discover_load_more),
                    color = if (retryFocused) Color.White else TextSecondary,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(if (retryFocused) Pink else Color.Transparent)
                        .clickable(onClick = onRetry)
                        .padding(16.dp)
                )
            }
        }
        if (isLoading) {
            item(span = { GridItemSpan(maxLineSpan) }, contentType = "SearchScreen.span") {
                Box(Modifier.fillMaxWidth().height(80.dp), contentAlignment = Alignment.Center) { LoadingIndicator(color = Pink, size = 32.dp) }
            }
        }
    }
}

private fun buildCardTitle(item: MediaItem): String {
    // Return the clean title — year is shown separately in the subtitle
    return item.title
}

@Composable
private fun buildCardSubtitle(item: MediaItem): String {
    // YouTube cards show their channel and length; "Movie" would only be the storage type.
    if (item.isYouTubeVideo() || item.isYouTubeSearchAction()) return item.subtitle
    // Channel and replay cards carry their programme / channel and time slot.
    if (item.id < 0 && !item.isAddonNative && !item.isHomeServer && item.subtitle.isNotBlank()) return item.subtitle
    val mediaLabel = when (item.mediaType) {
        MediaType.TV -> stringResource(R.string.series)
        MediaType.MOVIE -> stringResource(R.string.movie)
    }
    val year = item.year.takeIf { it.isNotBlank() }
    return if (year != null) "$mediaLabel · $year" else mediaLabel
}

internal const val SEARCH_LIVE_ROW_ID = "s_live"
/** The Films/Series history row opened from the categories panel. */
internal const val HISTORY_ROW_ID = "browse_history"
internal const val SEARCH_REPLAY_ROW_ID = "s_replay"
internal const val SEARCH_SPORTS_ROW_ID = "s_sports"
private const val SEARCH_RESULT_ROW_LIMIT = 30
private const val NEW_ROW_MAX_WAIT_MS = 2_500L
/** Films/Series (TV): posters per grid line. */
internal const val BROWSE_GRID_COLUMNS = 8

/**
 * PANEL is the open list under a filter chip. It is its own zone because while it is open the
 * direction keys belong to it and to nothing else — the chip row underneath must not move at
 * the same time, which is the usual way a panel ends up reordering things behind itself.
 */
private fun DiscoverType.isBrowseScoped() = this == DiscoverType.MOVIES || this == DiscoverType.TV_SHOWS

private enum class FocusZone { SIDEBAR, BROWSE_BAR, SEARCH_INPUT, RECENT, FILTERS, RESULTS, PANEL, CATEGORIES }
