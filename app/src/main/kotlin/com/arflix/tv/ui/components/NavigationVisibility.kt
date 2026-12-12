package com.arflix.tv.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arflix.tv.util.hiddenNavigationSectionsKey
import com.arflix.tv.util.isNavigationSectionVisible
import com.arflix.tv.util.readHiddenNavigationSections
import com.arflix.tv.util.settingsDataStore
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * The side navigation's links beyond the screens' own callbacks. [open] is set by the
 * navigation host; Search and Live TV consume the pending tab they were opened for.
 */
object SideNavigation {
    var open: (SidebarItem) -> Unit = {}
    var pendingDiscoverType by mutableStateOf<com.arflix.tv.ui.screens.search.DiscoverType?>(null)
    var pendingSports by mutableStateOf(false)
    /** Plain TV opened: Live TV leaves a restored Sports view (same `tv` route) for its categories. */
    var pendingTvGuide by mutableStateOf(false)
    /** Set when another section opens Home: Home restarts on its first row instead of the restored scroll. */
    var pendingHomeReset by mutableStateOf(false)
    /** The side navigation shown with focus; MainActivity turns Up/Down into moves along it. */
    @Volatile var focusOwner: Any? = null
}

/** Shared with the plain D-pad index helpers, like [KidsNavigation]. */
object NavigationVisibility {
    var hiddenSections by mutableStateOf<Set<String>>(emptySet())
}

@Composable
fun ObserveNavigationVisibility(profileId: String?) {
    val context = LocalContext.current
    key(profileId) {
        // Read during composition so preference emissions re-run the side effect.
        val hidden = remember(context, profileId) {
            context.settingsDataStore.data.map { prefs ->
                profileId?.let { readHiddenNavigationSections(prefs[hiddenNavigationSectionsKey(it)]) }.orEmpty()
            }.distinctUntilChanged()
        }.collectAsStateWithLifecycle(initialValue = emptySet()).value
        SideEffect { NavigationVisibility.hiddenSections = hidden }
    }
}

fun SidebarItem.navigationSection(): String = when (this) {
    SidebarItem.SEARCH -> "search"
    SidebarItem.HOME -> "home"
    SidebarItem.WATCHLIST -> "watchlist"
    SidebarItem.TV -> "tv"
    SidebarItem.MOVIES -> "movies"
    SidebarItem.SERIES -> "series"
    // Part of Live TV: hidden wherever Live TV is.
    SidebarItem.SPORTS -> "tv"
    SidebarItem.SETTINGS -> "settings"
}

fun visibleNavigationItems(): List<SidebarItem> = SidebarItem.entries.filter {
    it != SidebarItem.WATCHLIST &&
    isNavigationSectionVisible(it.navigationSection(), NavigationVisibility.hiddenSections, KidsNavigation.hideLiveTv)
}

internal fun remapTopBarFocus(index: Int, old: List<SidebarItem>, hadProfile: Boolean,
    next: List<SidebarItem>, hasProfile: Boolean): Int {
    if (index < 0) return index
    if (hadProfile && index == 0 && hasProfile) return 0
    val item = old.getOrNull(index - if (hadProfile) 1 else 0)
    val target = next.indexOf(item).takeIf { it >= 0 } ?: next.indexOf(SidebarItem.HOME)
    return target.coerceAtLeast(0) + if (hasProfile) 1 else 0
}

private class NavigationFocusLayout(var items: List<SidebarItem>, var hasProfile: Boolean)

@Composable
fun ReconcileTopBarFocus(index: Int, hasProfile: Boolean, onChange: (Int) -> Unit) {
    val items = visibleNavigationItems()
    val previous = remember { NavigationFocusLayout(items, hasProfile) }
    SideEffect {
        val nextIndex = if (previous.items != items || previous.hasProfile != hasProfile) {
            remapTopBarFocus(index, previous.items, previous.hasProfile, items, hasProfile)
        } else index.coerceAtMost(topBarMaxIndex(hasProfile))
        previous.items = items
        previous.hasProfile = hasProfile
        if (nextIndex != index) onChange(nextIndex)
    }
}
