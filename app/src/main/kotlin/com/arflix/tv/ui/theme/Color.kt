package com.arflix.tv.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

/**
 * ARVIO Color Palette
 * Arctic Fuse 2 Inspired - Minimal Dark Theme
 */

// ============================================
// ARCTIC FUSE 2 MAIN COLORS
// ============================================
val ArcticWhite = Color(0xFFEDEDED)          // Main foreground #ededed
val ArcticWhite90 = Color(0xE7EDEDED)        // 90% opacity
val ArcticWhite70 = Color(0xB3EDEDED)        // 70% opacity
val ArcticWhite50 = Color(0x80EDEDED)        // 50% opacity
val ArcticWhite30 = Color(0x4DEDEDED)        // 30% opacity
val ArcticWhite12 = Color(0x1FEDEDED)        // 12% opacity

val ArcticBlack = Color(0xFF000000)          // Main background #000000
val ArcticBlack50 = Color(0x80000000)        // 50% opacity

val ArcticGray = Color(0xFF4D4D4D)           // Soft gray accent

// ============================================
// ACCENT COLORS
// ============================================
val AccentWhite = Color(0xFFFFFFFF)          // Pure white for focus
val AccentYellow = Color(0xFFFFCD3C)         // Star ratings
val AccentGreen = Color(0xFF00D588)          // "New episode" badges

// Legacy aliases for compatibility
val PrimeBlue = ArcticWhite
val PrimeGreen = AccentGreen

val PurplePrimary = ArcticWhite
val PurpleLight = AccentWhite
val PurpleDark = ArcticGray

val Cyan = ArcticWhite

val Purple = ArcticWhite

val Pink = AccentWhite

// ============================================
// BACKGROUND COLORS (App Background)
// ============================================
// Keep the normal background distinct from the optional pure-black OLED mode.
val BackgroundDark = Color(0xFF08090A)        // #08090A
val BackgroundCard = Color(0xFF0D0D0D)        // Slightly elevated
val BackgroundElevated = Color(0xFF1A1A1A)    // Elevated surfaces
val BackgroundOverlay = BackgroundDark.copy(alpha = 0.90f)
val BackgroundGlass = BackgroundDark.copy(alpha = 0.60f)

// Gradient backgrounds
val BackgroundGradientStart = BackgroundDark
val BackgroundGradientCenter = BackgroundDark
val BackgroundGradientEnd = BackgroundDark

// ============================================
// SURFACE COLORS
// ============================================
val SurfaceVariant = Color(0xFF0D0D0D)

// ============================================
// TEXT COLORS (Light Gray #EDEDED)
// ============================================
val TextPrimary = ArcticWhite                 // #EDEDED
val TextSecondary = ArcticWhite70             // 70% opacity
val TextTertiary = ArcticWhite50              // 50% opacity

// ============================================
// BORDER COLORS
// ============================================
val BorderLight = ArcticWhite12               // 12% white
val BorderGradient = ArcticWhite50            // 50% white

// ============================================
// STATUS COLORS
// ============================================
val SuccessGreen = AccentGreen
val ErrorRed = Color(0xFFE74C3C)
/** Destructive-action red (delete, remove, danger focus), deliberately stronger than [ErrorRed]. */
val DangerRed = Color(0xFFDC2626)
val WarningOrange = Color(0xFFF39C12)
val InfoBlue = ArcticWhite

// ============================================
// BADGE & FORMAT ACCENTS
// ============================================
val FormatCyan = Color(0xFF06B6D4)             // 720p, IMAX badges
val FormatDolbyVision = Color(0xFFEC4899)      // Dolby Vision badge

// ============================================
// SPECIAL COLORS
// ============================================
val ImdbYellow = AccentYellow                 // Star ratings
val AccentRed = ErrorRed  // Unified red: single red for the app (was #E53935)

// ============================================
// FOCUS & GLOW STATES (Kodi Inspired)
// ============================================
val FocusRing = AccentWhite                   // Arctic Fuse 2 default: white focus
val FocusGlow = AccentWhite.copy(alpha = 0.20f)

// ============================================
// PARTICLE/EFFECT COLORS
// ============================================
val ParticleCyan = ArcticWhite30
val ParticlePurple = ArcticWhite12
val ParticlePink = ArcticWhite30
val ParticlePurpleLight = ArcticWhite50
val ParticlePurpleDark = ArcticBlack50

// ============================================
// LEGACY ALIASES
// ============================================

/** Returns a readable foreground for opaque accent and focused-button surfaces. */
fun contrastingContentColor(background: Color): Color =
    if (background.luminance() >= 0.5f) Color.Black else Color.White
