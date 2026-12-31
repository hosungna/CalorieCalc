package com.hosungna.caloriecalc

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * Warm editorial palette:
 * cream #FBF7F2 background, sand #F3ECE3 cards, brick-red #B93822 accent, espresso #1F1A17 ink,
 * stone gray #6E655E secondary text — with a matching warm dark mode.
 */
data class Palette(
    val bg: Color,
    val card: Color,
    val sand: Color,
    val primary: Color,
    val onPrimary: Color,
    val ink: Color,
    val muted: Color,
    val border: Color,
    val softPrimary: Color,
    val track: Color
)

val LightPalette = Palette(
    bg = Color(0xFFFBF7F2),
    card = Color(0xFFFFFFFF),
    sand = Color(0xFFF3ECE3),
    primary = Color(0xFFB93822),
    onPrimary = Color(0xFFFFFFFF),
    ink = Color(0xFF1F1A17),
    muted = Color(0xFF6E655E),
    border = Color(0xFFE9DFD3),
    softPrimary = Color(0xFFFBEAE5),
    track = Color(0xFFEFE6DC)
)

val DarkPalette = Palette(
    bg = Color(0xFF15110E),
    card = Color(0xFF211B17),
    sand = Color(0xFF2A221D),
    primary = Color(0xFFD9533A),
    onPrimary = Color(0xFFFFFFFF),
    ink = Color(0xFFF5EEE6),
    muted = Color(0xFFA79B90),
    border = Color(0xFF3A302A),
    softPrimary = Color(0xFF3A231D),
    track = Color(0xFF2E2621)
)

val LocalPalette = staticCompositionLocalOf { LightPalette }

@Composable
fun CalorieTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val pal = if (dark) DarkPalette else LightPalette
    val scheme = if (dark) {
        darkColorScheme(
            primary = pal.primary, onPrimary = pal.onPrimary, secondary = pal.primary, onSecondary = pal.onPrimary,
            background = pal.bg, onBackground = pal.ink, surface = pal.card, onSurface = pal.ink,
            surfaceVariant = pal.sand, onSurfaceVariant = pal.muted, outline = pal.border
        )
    } else {
        lightColorScheme(
            primary = pal.primary, onPrimary = pal.onPrimary, secondary = pal.primary, onSecondary = pal.onPrimary,
            background = pal.bg, onBackground = pal.ink, surface = pal.card, onSurface = pal.ink,
            surfaceVariant = pal.sand, onSurfaceVariant = pal.muted, outline = pal.border
        )
    }
    CompositionLocalProvider(LocalPalette provides pal) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}
