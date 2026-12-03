package com.arflix.tv.ui.components

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bookmark
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LiveTv
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SportsSoccer
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.ui.graphics.vector.ImageVector
import com.arflix.tv.R

/** Side navigation destinations, drawn by AppTopBar (the side pill on TV). */
enum class SidebarItem(val icon: ImageVector, @StringRes val labelRes: Int) {
    SEARCH(Icons.Outlined.Search, R.string.search),
    HOME(Icons.Outlined.Home, R.string.home),
    TV(Icons.Outlined.LiveTv, R.string.tv_shows),
    MOVIES(Icons.Outlined.Movie, R.string.nav_movies),
    SERIES(Icons.Outlined.VideoLibrary, R.string.nav_series),
    SPORTS(Icons.Outlined.SportsSoccer, R.string.nav_sports),
    // Kept for the Library screen's own code, but no longer in the side navigation.
    WATCHLIST(Icons.Outlined.Bookmark, R.string.nav_library),
    SETTINGS(Icons.Outlined.Settings, R.string.settings)
}
