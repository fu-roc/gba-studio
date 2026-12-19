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

object ThemeMode {
    const val SYSTEM = "system"
    const val LIGHT = "light"
    const val DARK = "dark"
}

private val DarkColors = darkColorScheme(
    primary = Sage,
    onPrimary = ForestDeep,
    primaryContainer = SageSoftDark,
    onPrimaryContainer = SageBright,
    secondary = AmberGlow,
    onSecondary = Color(0xFF2E1E06),
    secondaryContainer = Color(0xFF3E311B),
    onSecondaryContainer = AmberGlow,
    tertiary = Terracotta,
    onTertiary = Color.White,
    background = PineBg,
    onBackground = MintPaper,
    surface = PineSurface,
    onSurface = MintPaper,
    surfaceVariant = PineVariant,
    onSurfaceVariant = MintDim,
    surfaceContainer = PineRaised,
    surfaceContainerHigh = PineVariant,
    outline = PineOutline,
    outlineVariant = PineOutlineSubtle,
    error = Color(0xFFFF9C8D),
    onError = Color(0xFF45100B),
)

private val LightColors = lightColorScheme(
    primary = Forest,
    onPrimary = PaperSurface,
    primaryContainer = SageSoftLight,
    onPrimaryContainer = ForestDeep,
    secondary = AmberGold,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFF6E7CE),
    onSecondaryContainer = Color(0xFF452A06),
    tertiary = Terracotta,
    onTertiary = Color.White,
    background = PaperBg,
    onBackground = ForestInk,
    surface = PaperSurface,
    onSurface = ForestInk,
    surfaceVariant = PaperMuted,
    onSurfaceVariant = MossDim,
    surfaceContainer = PaperMuted,
    surfaceContainerHigh = PaperVariant,
    outline = PaperOutline,
    outlineVariant = PaperOutlineSubtle,
    error = Color(0xFFAD3C35),
    onError = Color.White,
)

/**
 * The game screen keeps its own dark stage regardless of the system theme: the
 * letterboxed video needs a neutral surround, and the control deck is part of
 * the handheld look rather than part of the library chrome.
 */
private val StageColors = darkColorScheme(
    primary = StageAccent,
    onPrimary = Color(0xFF0A2416),
    primaryContainer = SageSoftDark,
    onPrimaryContainer = SageBright,
    secondary = AmberGlow,
    onSecondary = Color(0xFF2B1B05),
    secondaryContainer = Color(0xFF3E311B),
    onSecondaryContainer = AmberGlow,
    tertiary = Terracotta,
    onTertiary = Color.White,
    background = StageBlack,
    onBackground = MintPaper,
    surface = StageDeck,
    onSurface = MintPaper,
    surfaceVariant = StageBezel,
    onSurfaceVariant = MintDim,
    surfaceContainer = StageBezel,
    surfaceContainerHigh = PineVariant,
    outline = StageButtonBorder,
    outlineVariant = Color(0xFF222E27),
    error = Color(0xFFFF9C8D),
    onError = Color(0xFF45100B),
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
