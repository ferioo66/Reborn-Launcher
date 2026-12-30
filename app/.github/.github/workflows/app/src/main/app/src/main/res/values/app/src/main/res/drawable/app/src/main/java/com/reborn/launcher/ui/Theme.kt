package com.reborn.launcher.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

val PitchBlack = Color(0xFF08090C)
val CardBlack = Color(0xFF11131A)
val TextPrimary = Color(0xFFF3F4F6)
val TextMuted = Color(0xFF8B919E)

enum class AccentTheme(val label: String, val color: Color) {
    RACING_RED("Racing red", Color(0xFFFF2E3B)),
    ICE_BLUE("Ice blue", Color(0xFF38BDF8)),
    AMBER("Amber", Color(0xFFF59E0B)),
    VIOLET("Violet", Color(0xFFA855F7)),
    EMBER("Ember", Color(0xFFF97316)),
    GREEN("Green", Color(0xFF22C55E)),
    CLASSIC("Classic", Color(0xFFE5E7EB))
}

val LocalAccent = staticCompositionLocalOf { AccentTheme.RACING_RED.color }

@Composable
fun RebornTheme(accent: AccentTheme, content: @Composable () -> Unit) {
    val colors = darkColorScheme(
        primary = accent.color,
        onPrimary = PitchBlack,
        secondary = accent.color,
        tertiary = accent.color,
        background = PitchBlack,
        onBackground = TextPrimary,
        surface = CardBlack,
        onSurface = TextPrimary,
        surfaceVariant = CardBlack,
        onSurfaceVariant = TextMuted,
        outline = accent.color.copy(alpha = 0.45f)
    )
    CompositionLocalProvider(LocalAccent provides accent.color) {
        MaterialTheme(colorScheme = colors, content = content)
    }
}
