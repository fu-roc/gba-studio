package com.gbastudio.android.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val DarkColors = darkColorScheme(
    primary = Violet,
    onPrimary = Color.White,
    primaryContainer = VioletDeep,
    onPrimaryContainer = Color.White,
    secondary = Mint,
    onSecondary = Ink,
    secondaryContainer = Color(0xFF0F3D31),
    onSecondaryContainer = Mint,
    tertiary = Amber,
    onTertiary = Ink,
    background = Ink,
    onBackground = Paper,
    surface = InkSurface,
    onSurface = Paper,
    surfaceVariant = InkVariant,
    onSurfaceVariant = PaperDim,
    surfaceContainer = InkRaised,
    surfaceContainerHigh = InkVariant,
    outline = InkOutline,
    outlineVariant = Color(0xFF20242F),
    error = Color(0xFFFF7A8A),
    onError = Ink,
)

private val LightColors = lightColorScheme(
    primary = Violet,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE8E1FF),
    onPrimaryContainer = Color(0xFF1B0F52),
    secondary = Color(0xFF0F8F6B),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD3F5E8),
    onSecondaryContainer = Color(0xFF04301F),
    tertiary = Color(0xFF9A6A00),
    onTertiary = Color.White,
    background = Cloud,
    onBackground = SlateInk,
    surface = CloudSurface,
    onSurface = SlateInk,
    surfaceVariant = CloudVariant,
    onSurfaceVariant = SlateDim,
    surfaceContainer = CloudVariant,
    surfaceContainerHigh = Color(0xFFE4E1F0),
    outline = CloudOutline,
    outlineVariant = Color(0xFFECEAF4),
    error = Color(0xFFB3261E),
    onError = Color.White,
)

/**
 * The game screen keeps its own dark stage regardless of the system theme: the
 * letterboxed video needs a neutral surround, and the control deck is part of
 * the handheld look rather than part of the library chrome.
 */
private val StageColors = darkColorScheme(
    primary = VioletBright,
    onPrimary = Ink,
    primaryContainer = VioletDeep,
    onPrimaryContainer = Color.White,
    secondary = Mint,
    onSecondary = Ink,
    secondaryContainer = Color(0xFF0F3D31),
    onSecondaryContainer = Mint,
    tertiary = Amber,
    onTertiary = Ink,
    background = StageBlack,
    onBackground = Paper,
    surface = StageDeck,
    onSurface = Paper,
    surfaceVariant = StageBezel,
    onSurfaceVariant = PaperDim,
    surfaceContainer = StageBezel,
    surfaceContainerHigh = InkVariant,
    outline = InkOutline,
    outlineVariant = Color(0xFF1A1E2A),
    error = Color(0xFFFF7A8A),
    onError = Ink,
)

private val GbaShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun GbaStudioTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = GbaTypography,
        shapes = GbaShapes,
        content = content,
    )
}

@Composable
fun GbaStageTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = StageColors,
        typography = GbaTypography,
        shapes = GbaShapes,
        content = content,
    )
}
