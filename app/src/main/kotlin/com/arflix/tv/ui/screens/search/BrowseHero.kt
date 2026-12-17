package com.arflix.tv.ui.screens.search

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.arflix.tv.R
import com.arflix.tv.data.model.MediaItem
import com.arflix.tv.data.model.MediaType
import com.arflix.tv.ui.components.sideNavSurface
import com.arflix.tv.ui.components.movieGenreNameRes
import com.arflix.tv.ui.components.tvGenreNameRes
import com.arflix.tv.ui.skin.ArvioSkin
import com.arflix.tv.ui.theme.Pink
import com.arflix.tv.ui.theme.appBackgroundDark

/** How long the focus must rest on a card before the hero loads its artwork and details. */
internal const val HERO_DEBOUNCE_MS = 180L

/**
 * TV browse bar: only the Filters action, on the right. The Films / Series / Anime / Search tabs
 * are gone: the side navigation already opens each of those destinations.
 */
@Composable
internal fun BrowseBar(
    isFocused: Boolean,
    filtersActive: Boolean,
    filtersSet: Boolean,
    showSearch: Boolean = false,
    searchFocused: Boolean = false,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth().padding(start = 22.dp, end = 22.dp, bottom = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Films/Series: a search limited to the current type, left of Filters.
        if (showSearch) BrowseBarIcon(Icons.Default.Search, stringResource(R.string.search),
            focused = searchFocused, active = false)
        BrowseBarIcon(Icons.Default.Tune, stringResource(R.string.search_browse_filters),
            focused = isFocused, active = filtersActive || filtersSet)
    }
}

/** Flush with the screen's left edge: only the right side is rounded. */
private val CategoryPanelShape = RoundedCornerShape(topEnd = 20.dp, bottomEnd = 20.dp)

/**
 * Films / Series categories, in the order the catalogue delivers its rows (provider order, never
 * re-sorted). Opened by Left from the content's leftmost element; full height against the left edge.
 */
@Composable
internal fun BrowseCategoryPanel(
    titles: List<String>,
    focusedIndex: Int,
    selectedIndex: Int,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = (focusedIndex - 3).coerceAtLeast(0))
    LaunchedEffect(focusedIndex) {
        val target = (focusedIndex - 3).coerceAtLeast(0)
        // LITE jumps instead of animating, like the rest of its focus moves.
        if (com.arflix.tv.util.PerformanceMode.isLite) listState.scrollToItem(target) else listState.animateScrollToItem(target)
    }
    Column(
        modifier = modifier
            .width(300.dp)
            .fillMaxHeight()
            .padding(vertical = 10.dp)
            .then(if (com.arflix.tv.util.PerformanceMode.isLite) Modifier else Modifier.shadow(20.dp, CategoryPanelShape))
            .clip(CategoryPanelShape)
            // Near-opaque so posters behind never compete with the list.
            .background(Color(0xFF0A0A0D).copy(alpha = 0.97f))
            .drawBehind {
                val inset = 20.dp.toPx()
                drawLine(Color.White.copy(alpha = 0.14f), Offset(size.width - 0.5f, inset), Offset(size.width - 0.5f, size.height - inset), 1.dp.toPx())
            }
            .padding(horizontal = 8.dp, vertical = 16.dp)
    ) {
        Text(
            stringResource(R.string.browse_categories),
            style = ArvioSkin.typography.sectionTitle.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold),
            color = Color.White.copy(alpha = 0.6f),
            modifier = Modifier.padding(start = 12.dp, bottom = 10.dp)
        )
        LazyColumn(state = listState, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            itemsIndexed(titles) { index, title ->
                val focused = index == focusedIndex
                Text(
                    text = title,
                    style = ArvioSkin.typography.sectionTitle.copy(
                        fontSize = 16.sp,
                        fontWeight = if (focused || index == selectedIndex) FontWeight.Bold else FontWeight.Medium
                    ),
                    color = if (focused) Color.Black else Color.White.copy(alpha = if (index == selectedIndex) 1f else 0.75f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            when {
                                focused -> Color.White
                                index == selectedIndex -> Color.White.copy(alpha = 0.16f)
                                else -> Color.Transparent
                            },
                            RoundedCornerShape(50)
                        )
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                )
            }
        }
    }
}

/** Actions of the History row and of a categories panel entry, painted like the categories panel; keys stay with the screen. */
@Composable
internal fun BrowseActionsMenu(
    labels: List<String>,
    // The categories panel reuses this menu under the category's name.
    title: String = stringResource(R.string.browse_history),
    focusedIndex: Int,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .width(340.dp)
            .sideNavSurface()
            .padding(horizontal = 8.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            title,
            style = ArvioSkin.typography.sectionTitle.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold),
            color = Color.White.copy(alpha = 0.6f),
            modifier = Modifier.padding(start = 12.dp, bottom = 8.dp)
        )
        labels.forEachIndexed { index, label ->
            val focused = index == focusedIndex
            Text(
                text = label,
                style = ArvioSkin.typography.sectionTitle.copy(fontSize = 16.sp, fontWeight = if (focused) FontWeight.Bold else FontWeight.Medium),
                color = if (focused) Color.Black else Color.White.copy(alpha = 0.85f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(if (focused) Color.White else Color.Transparent, RoundedCornerShape(50))
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            )
        }
    }
}

@Composable
private fun BrowseBarIcon(icon: ImageVector, description: String, focused: Boolean, active: Boolean) {
    Box(
        modifier = Modifier
            .size(36.dp)
            .background(if (focused) Color.White else Color.White.copy(alpha = 0.10f), CircleShape)
            .border(if (active && !focused) 1.dp else 0.dp, if (active && !focused) Pink else Color.Transparent, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = description, tint = if (focused) Color.Black else if (active) Pink else Color.White,
            modifier = Modifier.size(20.dp))
    }
}

/** Backdrop of the focused title, top-right, faded into the screen background on both edges. */
@Composable
internal fun BrowseHeroBackdrop(item: MediaItem?, modifier: Modifier = Modifier) {
    val background = appBackgroundDark()
    val context = LocalContext.current
    val url = item?.backdrop?.takeIf { it.isNotBlank() } ?: item?.image?.takeIf { it.isNotBlank() }
    Box(modifier.fillMaxWidth().fillMaxHeight(0.66f)) {
        if (url != null) {
            val request = remember(url) { ImageRequest.Builder(context).data(url).crossfade(250).build() }
            AsyncImage(
                model = request,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.align(Alignment.TopEnd).fillMaxWidth(0.72f).fillMaxHeight()
            )
        }
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(
            0.0f to Color.Black, 0.34f to Color.Black.copy(alpha = 0.95f), 0.55f to Color.Black.copy(alpha = 0.62f), 0.78f to Color.Black.copy(alpha = 0.15f), 1.0f to Color.Transparent
        )))
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
            0.0f to background.copy(alpha = 0.45f), 0.20f to Color.Transparent, 0.50f to Color.Transparent, 0.80f to Color.Black.copy(alpha = 0.80f), 1.0f to background
        )))
    }
}

/** Title, year · length · genres, cast, director and synopsis of the focused title. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun BrowseHeroInfo(item: MediaItem?, details: BrowseHeroDetails?, modifier: Modifier = Modifier) {
    Box(modifier) {
        if (item == null) return@Box
        Column(
            modifier = Modifier.fillMaxWidth(0.52f).padding(start = 22.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                item.title,
                style = ArvioSkin.typography.heroTitle.copy(fontSize = 26.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold),
                color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            val length = details?.seasonCount?.takeIf { it > 0 }
                ?.let { LocalContext.current.resources.getQuantityString(R.plurals.search_hero_seasons, it, it) }
                ?: details?.duration?.takeIf { it.isNotBlank() && item.mediaType == MediaType.MOVIE }
            val genres = (details?.genreIds ?: item.genreIds).take(3).mapNotNull { id ->
                val res = if (item.mediaType == MediaType.TV) tvGenreNameRes(id) ?: movieGenreNameRes(id)
                    else movieGenreNameRes(id) ?: tvGenreNameRes(id)
                res?.let { stringResource(it) }
            }
            val meta = (listOf(item.year, length) + genres).filterNot { it.isNullOrBlank() }.joinToString("  ·  ")
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (item.tmdbRating.isNotBlank()) {
                    PosterRatingBadge(item.tmdbRating)
                    Spacer(Modifier.width(8.dp))
                }
                Text(meta, style = ArvioSkin.typography.caption.copy(fontSize = 13.sp),
                    color = Color.White.copy(alpha = 0.85f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            details?.actors?.takeIf { it.isNotEmpty() }?.let {
                Text(stringResource(R.string.search_hero_with, it.joinToString(", ")),
                    style = ArvioSkin.typography.caption.copy(fontSize = 12.sp),
                    color = Color.White.copy(alpha = 0.7f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            details?.director?.let {
                Text(stringResource(R.string.search_hero_director, it),
                    style = ArvioSkin.typography.caption.copy(fontSize = 12.sp),
                    color = Color.White.copy(alpha = 0.7f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            val overview = details?.overview ?: item.overview
            if (overview.isNotBlank()) {
                Text(overview, style = ArvioSkin.typography.body.copy(fontSize = 13.sp, lineHeight = 18.sp),
                    color = Color.White.copy(alpha = 0.8f), maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Small "★ 7.4" badge laid over a poster (and next to the hero's meta line). */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun PosterRatingBadge(rating: String, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .background(Color.Black.copy(alpha = 0.72f), RoundedCornerShape(6.dp))
            .padding(horizontal = 5.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Default.Star, contentDescription = null, tint = Color(0xFFFFC94D), modifier = Modifier.size(10.dp))
        Spacer(Modifier.width(3.dp))
        Text(rating, style = ArvioSkin.typography.caption.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
            color = Color.White)
    }
}
