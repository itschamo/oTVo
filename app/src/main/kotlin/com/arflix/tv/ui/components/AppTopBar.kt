package com.arflix.tv.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.arflix.tv.ui.skin.ArvioSkin
import com.arflix.tv.ui.skin.resolveAccentColor
import com.arflix.tv.ui.theme.AnimationConstants
import com.arflix.tv.ui.theme.ArflixTypography
import androidx.compose.ui.res.stringResource
import com.arflix.tv.R
import com.arflix.tv.data.repository.effectiveSettingsDataStore as settingsDataStore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

val AppTopBarHeight = 82.dp
val AppTopBarContentTopInset = 98.dp
val AppTopBarHorizontalPadding = 28.dp
/** TV content start margin: the collapsed side navigation pill (16 + 60 dp) plus room for the focused card's zoom. */
val SideNavContentStartPadding = 104.dp
private val SideNavShape = RoundedCornerShape(32.dp)

/**
 * The side navigation's surface: near-opaque dark gradient, lit edge, elevation (off in LITE).
 * Shared with panels that open beside it (Films/Series categories) so both read as one rail.
 */
fun Modifier.sideNavSurface(shape: androidx.compose.ui.graphics.Shape = SideNavShape): Modifier = this
    .then(if (com.arflix.tv.util.PerformanceMode.isLite) Modifier else Modifier.shadow(20.dp, shape))
    .clip(shape)
    .background(
        Brush.horizontalGradient(
            0f to Color(0xFF08080A).copy(alpha = 0.95f),
            0.8f to Color(0xFF0C0C10).copy(alpha = 0.94f),
            1f to Color(0xFF1A1A20).copy(alpha = 0.96f)
        )
    )
    .border(1.dp, Color.White.copy(alpha = 0.16f), shape)

// Navigation items that appear CENTERED in the top bar (Search, Home, Watchlist, TV).
// Settings is NOT in this list — it's rendered as a standalone gear icon on the right.
private val NAV_ITEMS: List<SidebarItem>
    get() = visibleNavigationItems().filter { it != SidebarItem.SETTINGS }

fun topBarMaxIndex(hasProfile: Boolean): Int {
    // Profile (0 if shown) + nav items + settings gear (last index)
    val navCount = NAV_ITEMS.size
    return if (hasProfile) navCount + 1 else navCount // +1 for settings gear at the end
}

fun topBarSelectedIndex(selectedItem: SidebarItem, hasProfile: Boolean): Int {
    if (selectedItem == SidebarItem.SETTINGS) {
        // Settings is the last focusable item
        return topBarMaxIndex(hasProfile)
    }
    val base = NAV_ITEMS.indexOf(selectedItem)
    if (base < 0) return -1
    return if (hasProfile) base + 1 else base
}

fun topBarFocusedItem(focusedIndex: Int, hasProfile: Boolean): SidebarItem? {
    if (focusedIndex < 0) return null
    if (hasProfile && focusedIndex == 0) return null // profile avatar focused
    val safeIndex = focusedIndex.coerceAtMost(topBarMaxIndex(hasProfile))
    val itemIndex = if (hasProfile) safeIndex - 1 else safeIndex
    // If it's the settings gear (last index after nav items)
    if (itemIndex == NAV_ITEMS.size) return SidebarItem.SETTINGS
    return NAV_ITEMS.getOrNull(itemIndex)
}

/**
 * The app's navigation on TV: a floating translucent pill on the left (icons centred, a round
 * highlight on the current tab) that widens to show labels while it holds focus, and the time
 * and short date at the top right. It keeps the top bar's name and index model, so every screen
 * drives it as before; MainActivity turns Up/Down into moves along it while it is focused.
 * Outside Home it only appears while focused, so it never covers a screen's own left column;
 * Home ([showCompactRail]) keeps it as an icon-only rail inside its 104 dp content margin.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun AppTopBar(
    selectedItem: SidebarItem,
    isFocused: Boolean,
    focusedIndex: Int,
    showCompactRail: Boolean = false,
    clockFormat: String = "24h",
    syncStatus: com.arflix.tv.data.repository.CloudSyncStatus = com.arflix.tv.data.repository.CloudSyncStatus.NOT_SIGNED_IN,
    hasUpdateBadge: Boolean = false,
    /** Home only: the IPTV subscription line under the date. */
    subscription: com.arflix.tv.data.repository.HomeSubscription = com.arflix.tv.data.repository.HomeSubscription.Hidden,
    modifier: Modifier = Modifier
) {
    // No account badge: the pill starts at Search (screens pass hasProfile = false to the index helpers).
    val hasProfile = false
    val currentTime = rememberTopBarTime(clockFormat)
    val currentDate = remember(currentTime) { SimpleDateFormat("EEE d MMM", Locale.getDefault()).format(Date()) }
    val safeFocusedIndex = focusedIndex.coerceAtMost(topBarMaxIndex(hasProfile))
    val settingsIndex = topBarMaxIndex(hasProfile)
    val lite = com.arflix.tv.util.PerformanceMode.isLite
    val owner = remember { Any() }
    SideEffect {
        if (isFocused) SideNavigation.focusOwner = owner
        else if (SideNavigation.focusOwner === owner) SideNavigation.focusOwner = null
    }
    DisposableEffect(owner) {
        onDispose { if (SideNavigation.focusOwner === owner) SideNavigation.focusOwner = null }
    }

    Box(modifier = modifier.testTag("app-topbar").fillMaxSize()) {
        // ── Top right: time and short date (Home: subscription line under them) ──
        Column(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 22.dp, end = AppTopBarHorizontalPadding),
            horizontalAlignment = Alignment.End
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(text = currentTime, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = Color.White.copy(alpha = 0.9f))
                Text(text = currentDate, fontSize = 14.sp, color = Color.White.copy(alpha = 0.6f))
            }
            SubscriptionLine(subscription)
        }

        // ── Left: floating navigation pill ──
        // Hidden elsewhere until Left (or Back) focuses it; on Home a collapsed icon rail stays, labels only when focused.
        if (isFocused || showCompactRail) Column(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 16.dp)
                .testTag("side-nav")
                // Near-opaque with a lit edge and elevation, so it stays readable over any backdrop or details page.
                .sideNavSurface()
                .padding(horizontal = 8.dp, vertical = 12.dp)
                .then(if (lite) Modifier else Modifier.animateContentSize(tween(AnimationConstants.DURATION_FAST))),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            NAV_ITEMS.forEachIndexed { index, item ->
                val itemIndex = if (hasProfile) index + 1 else index
                SideNavIcon(item, isFocused, isFocused && safeFocusedIndex == itemIndex, item == selectedItem)
            }
            Spacer(Modifier.height(18.dp))
            SideNavIcon(
                SidebarItem.SETTINGS, isFocused, isFocused && safeFocusedIndex == settingsIndex,
                selectedItem == SidebarItem.SETTINGS, hasBadge = hasUpdateBadge
            )
        }
    }
}

/** Discreet: same grey as the date while far from the end, orange within 7 days, red once expired. */
@Composable
private fun SubscriptionLine(subscription: com.arflix.tv.data.repository.HomeSubscription) {
    val date = { ms: Long -> com.arflix.tv.data.repository.IptvAccountInfoParser.homeSubscriptionDate(ms) }
    val (text, color) = when (subscription) {
        com.arflix.tv.data.repository.HomeSubscription.Hidden -> return
        com.arflix.tv.data.repository.HomeSubscription.Unlimited ->
            stringResource(R.string.home_subscription_unlimited) to Color.White.copy(alpha = 0.5f)
        is com.arflix.tv.data.repository.HomeSubscription.Active ->
            stringResource(R.string.home_subscription_until, date(subscription.expiresAtMs)) to Color.White.copy(alpha = 0.5f)
        is com.arflix.tv.data.repository.HomeSubscription.EndingSoon ->
            stringResource(R.string.home_subscription_until, date(subscription.expiresAtMs)) to com.arflix.tv.ui.theme.WarningOrange
        is com.arflix.tv.data.repository.HomeSubscription.Expired ->
            (subscription.expiredAtMs?.let { stringResource(R.string.home_subscription_expired_on, date(it)) }
                ?: stringResource(R.string.home_subscription_expired)) to com.arflix.tv.ui.theme.ErrorRed
    }
    Text(
        text = text,
        fontSize = 12.sp,
        fontWeight = if (subscription is com.arflix.tv.data.repository.HomeSubscription.Active ||
            subscription is com.arflix.tv.data.repository.HomeSubscription.Unlimited) FontWeight.Normal else FontWeight.SemiBold,
        color = color,
        maxLines = 1,
        modifier = Modifier.padding(top = 2.dp).testTag("home-subscription")
    )
}

@Composable
private fun SideNavIcon(item: SidebarItem, expanded: Boolean, isFocused: Boolean, isSelected: Boolean, hasBadge: Boolean = false) {
    val accent = resolveAccentColor(fallback = Color.White)
    val tint = when {
        isFocused -> Color.Black
        isSelected -> accent
        else -> Color.White.copy(alpha = 0.92f)
    }
    SideNavEntry(
        label = stringResource(if (item == SidebarItem.TV) R.string.topbar_tv else item.labelRes),
        expanded = expanded,
        isFocused = isFocused,
        isSelected = isSelected,
        tag = "topbar-item-${item.name}"
    ) {
        Icon(imageVector = item.icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
        if (hasBadge) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(com.arflix.tv.ui.theme.AccentRed)
            )
        }
    }
}

/** One pill entry: a round icon slot (white when focused, tinted when current) and its label when expanded. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SideNavEntry(
    label: String,
    expanded: Boolean,
    isFocused: Boolean,
    isSelected: Boolean,
    tag: String,
    icon: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit
) {
    Row(
        modifier = Modifier
            .testTag(tag)
            .clip(RoundedCornerShape(50))
            .background(if (isFocused && expanded) Color.White else Color.Transparent)
            .padding(end = if (expanded) 16.dp else 0.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(
                    when {
                        isFocused -> Color.White
                        isSelected -> Color.White.copy(alpha = 0.16f)
                        else -> Color.Transparent
                    }
                ),
            contentAlignment = Alignment.Center,
            content = icon
        )
        if (expanded) {
            Text(
                text = label,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (isFocused) Color.Black else Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 4.dp).width(120.dp)
            )
        }
    }
}

@Composable
private fun rememberTopBarTime(clockFormat: String): String {
    val context = LocalContext.current
    var resolvedFormat by remember(clockFormat) { mutableStateOf(clockFormat) }
    var currentTime by remember(resolvedFormat) { mutableStateOf(topBarCurrentTime(resolvedFormat)) }

    // AppTopBar is used on multiple screens that don't all have SettingsUiState.
    // Read the persisted clock format directly so the clock updates app-wide.
    LaunchedEffect(context, clockFormat) {
        runCatching {
            val prefs = context.settingsDataStore.data.first()
            val saved = prefs.asMap().entries
                .firstOrNull { (key, _) -> key.name.endsWith("_clock_format") }
                ?.value as? String
            resolvedFormat = saved ?: clockFormat
        }
    }

    LaunchedEffect(resolvedFormat) {
        while (true) {
            currentTime = topBarCurrentTime(resolvedFormat)
            val now = System.currentTimeMillis()
            val delayToNextMinute = 60_000L - (now % 60_000L)
            delay(delayToNextMinute.coerceIn(1_000L, 60_000L))
        }
    }
    return currentTime
}

private fun topBarCurrentTime(clockFormat: String): String {
    val pattern = when (clockFormat) {
        "12h" -> "h:mm a"
        else -> "HH:mm"
    }
    val sdf = SimpleDateFormat(pattern, Locale.getDefault())
    return sdf.format(Date())
}
