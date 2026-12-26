package com.gbastudio.android.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

object ThemeMode {
    const val SYSTEM = "system"
    const val LIGHT = "light"
    const val DARK = "dark"
}

/**
 * Semantic design tokens extending Material 3 with GBA Studio's exact desktop
 * surfaces, editorial hero gradient, platform cartridge triad, and status accents.
 */
@Immutable
data class StudioExtendedColors(
    val borderSubtle: Color,
    val borderStrong: Color,
    val mutedSurface: Color,
    val chromeSurface: Color,
    val heroStart: Color,
    val heroEnd: Color,
    val heroBorder: Color,
    val heroTitle: Color,
    val heroBody: Color,
    val gbaContainer: Color,
    val gbaOnContainer: Color,
    val gbContainer: Color,
    val gbOnContainer: Color,
    val gbcContainer: Color,
    val gbcOnContainer: Color,
    val statusRunning: Color,
    val statusPaused: Color,
    val statusDanger: Color,
    val starGold: Color,
    val brandBadgeBg: Color,
    val brandBadgeFg: Color,
    val terracotta: Color,
) {
    /** Returns (container, onContainer) for GBA, GB, or GBC badges and plates. */
    fun platformColors(platform: String): Pair<Color, Color> = when (platform.uppercase()) {
        "GB" -> gbContainer to gbOnContainer
        "GBC" -> gbcContainer to gbcOnContainer
        else -> gbaContainer to gbaOnContainer
    }
}

private val LightStudioColors = StudioExtendedColors(
    borderSubtle = PaperOutlineSubtle,
    borderStrong = PaperOutline,
    mutedSurface = PaperMuted,
    chromeSurface = PaperChrome,
    heroStart = HeroStartLight,
    heroEnd = HeroEndLight,
    heroBorder = HeroBorderLight,
    heroTitle = HeroTitleLight,
    heroBody = HeroBodyLight,
    gbaContainer = GbaContainerLight,
    gbaOnContainer = GbaOnContainerLight,
    gbContainer = GbContainerLight,
    gbOnContainer = GbOnContainerLight,
    gbcContainer = GbcContainerLight,
    gbcOnContainer = GbcOnContainerLight,
    statusRunning = Emerald,
    statusPaused = AmberWarnLight,
    statusDanger = DangerLight,
    starGold = AmberGold,
    brandBadgeBg = BrandBadgeBg,
    brandBadgeFg = BrandBadgeFg,
    terracotta = Terracotta,
)

private val DarkStudioColors = StudioExtendedColors(
    borderSubtle = PineOutlineSubtle,
    borderStrong = PineOutline,
    mutedSurface = PineRaised,
    chromeSurface = PineChrome,
    heroStart = HeroStartDark,
    heroEnd = HeroEndDark,
    heroBorder = HeroBorderDark,
    heroTitle = HeroTitleDark,
    heroBody = HeroBodyDark,
    gbaContainer = GbaContainerDark,
    gbaOnContainer = GbaOnContainerDark,
    gbContainer = GbContainerDark,
    gbOnContainer = GbOnContainerDark,
    gbcContainer = GbcContainerDark,
    gbcOnContainer = GbcOnContainerDark,
    statusRunning = EmeraldDark,
    statusPaused = AmberWarnDark,
    statusDanger = DangerDark,
    starGold = AmberGlow,
    brandBadgeBg = BrandBadgeBg,
    brandBadgeFg = BrandBadgeFg,
    terracotta = Terracotta,
)

private val StageStudioColors = DarkStudioColors.copy(
    borderSubtle = Color(0xFF25322B),
    borderStrong = StageButtonBorder,
    mutedSurface = StageButtonFace,
    chromeSurface = StageDeck,
)

val LocalStudioColors = staticCompositionLocalOf { LightStudioColors }

object StudioTheme {
    val colors: StudioExtendedColors
        @Composable
        @ReadOnlyComposable
        get() = LocalStudioColors.current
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
    surfaceContainerLow = PineChrome,
    surfaceContainer = PineSurface,
    surfaceContainerHigh = PineRaised,
    outline = PineOutline,
    outlineVariant = PineOutlineSubtle,
    error = DangerDark,
    onError = Color(0xFF45100B),
)

private val LightColors = lightColorScheme(
    primary = Forest,
    onPrimary = PaperSurface,
    primaryContainer = SageSoftLight,
    onPrimaryContainer = Forest,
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
    surfaceContainerLow = PaperChrome,
    surfaceContainer = PaperMuted,
    surfaceContainerHigh = PaperVariant,
    outline = PaperOutline,
    outlineVariant = PaperOutlineSubtle,
    error = DangerLight,
    onError = Color.White,
)

/**
 * The game stage LCD bezel and pause command sheet stay dark regardless of
 * system theme so video contrast remains glare-free.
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
    surface = StageBezel,
    onSurface = MintPaper,
    surfaceVariant = StageButtonFace,
    onSurfaceVariant = MintDim,
    surfaceContainerLow = StageDeck,
    surfaceContainer = StageBezel,
    surfaceContainerHigh = StageButtonFace,
    outline = StageButtonBorder,
    outlineVariant = Color(0xFF25322B),
    error = DangerDark,
    onError = Color(0xFF45100B),
)

/** Crisp architectural radii matching desktop's 6/9/12/18px cadence. */
private val GbaShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(22.dp),
)

@Composable
fun GbaStudioTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val extended = if (darkTheme) DarkStudioColors else LightStudioColors
    CompositionLocalProvider(LocalStudioColors provides extended) {
        MaterialTheme(
            colorScheme = if (darkTheme) DarkColors else LightColors,
            typography = GbaTypography,
            shapes = GbaShapes,
            content = content,
        )
    }
}

@Composable
fun GbaStageTheme(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalStudioColors provides StageStudioColors) {
        MaterialTheme(
            colorScheme = StageColors,
            typography = GbaTypography,
            shapes = GbaShapes,
            content = content,
        )
    }
}
