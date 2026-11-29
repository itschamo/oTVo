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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import com.arflix.tv.ui.components.movieGenreNameRes
import com.arflix.tv.ui.components.tvGenreNameRes
import com.arflix.tv.ui.skin.ArvioSkin
import com.arflix.tv.ui.theme.Pink
import com.arflix.tv.ui.theme.appBackgroundDark

/** The compact bar's stops: the three tabs, the Search pill, then the Filters icon. */
internal val BROWSE_TABS = listOf(DiscoverType.MOVIES, DiscoverType.TV_SHOWS, DiscoverType.ANIME)
internal const val BROWSE_BAR_SEARCH = 3
internal const val BROWSE_BAR_FILTERS = 4

/** How long the focus must rest on a card before the hero loads its artwork and details. */
internal const val HERO_DEBOUNCE_MS = 180L

/** TV browse bar: Films / Séries TV / Anime / Search pills on the left, Filters icon on the right. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun BrowseBar(
    selectedType: DiscoverType,
    focusedIndex: Int,
    isFocused: Boolean,
    searchActive: Boolean,
    filtersActive: Boolean,
    filtersSet: Boolean,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth().padding(start = 22.dp, end = 22.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        BROWSE_TABS.forEachIndexed { index, type ->
            val focused = isFocused && focusedIndex == index
            val selected = selectedType == type
            Text(
                text = stringResource(
                    when (type) {
                        DiscoverType.MOVIES -> R.string.movies
                        DiscoverType.TV_SHOWS -> R.string.tv_shows
                        else -> R.string.search_filter_anime
                    }
                ),
                style = ArvioSkin.typography.sectionTitle.copy(
                    fontSize = 16.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                ),
                color = when {
                    focused -> Color.Black
                    selected -> Color.White
                    else -> Color.White.copy(alpha = 0.6f)
                },
                modifier = Modifier
                    .padding(end = 8.dp)
                    .background(
                        when {
                            focused -> Color.White
                            selected -> Color.White.copy(alpha = 0.16f)
                            else -> Color.Transparent
                        },
                        RoundedCornerShape(50)
                    )
                    .padding(horizontal = 16.dp, vertical = 6.dp)
            )
        }
        // Search sits right after Anime, styled as one more tab pill.
        val searchFocused = isFocused && focusedIndex == BROWSE_BAR_SEARCH
        val searchColor = when {
            searchFocused -> Color.Black
            searchActive -> Color.White
            else -> Color.White.copy(alpha = 0.6f)
        }
        Row(
            modifier = Modifier
                .padding(end = 8.dp)
                .background(
                    when {
                        searchFocused -> Color.White
                        searchActive -> Color.White.copy(alpha = 0.16f)
                        else -> Color.Transparent
                    },
                    RoundedCornerShape(50)
                )
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Default.Search, contentDescription = null, tint = searchColor, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(
                stringResource(R.string.search),
                style = ArvioSkin.typography.sectionTitle.copy(
                    fontSize = 16.sp,
                    fontWeight = if (searchActive) FontWeight.Bold else FontWeight.Medium
                ),
                color = searchColor
            )
        }
        Spacer(Modifier.weight(1f))
        BrowseBarIcon(Icons.Default.Tune, stringResource(R.string.search_browse_filters),
            focused = isFocused && focusedIndex == BROWSE_BAR_FILTERS, active = filtersActive || filtersSet)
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
internal fun BrowseHeroBackdrop(item: MediaItem?) {
    val background = appBackgroundDark()
    val context = LocalContext.current
    val url = item?.backdrop?.takeIf { it.isNotBlank() } ?: item?.image?.takeIf { it.isNotBlank() }
    Box(Modifier.fillMaxWidth().fillMaxHeight(0.66f)) {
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
            0.0f to background, 0.30f to background.copy(alpha = 0.92f), 0.62f to background.copy(alpha = 0.25f), 1.0f to Color.Transparent
        )))
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
            0.0f to background.copy(alpha = 0.55f), 0.22f to Color.Transparent, 0.65f to Color.Transparent, 1.0f to background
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
                style = ArvioSkin.typography.heroTitle.copy(fontSize = 26.sp, fontWeight = FontWeight.Bold),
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
