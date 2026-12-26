package com.gbastudio.android.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/**
 * Brand colours aligned 1:1 with GBA Studio Desktop (`src/renderer/styles.css`):
 * warm paper + deep forest green in light mode,
 * deep pine + soft sage mint in dark mode.
 */
val Forest = Color(0xFF22523E)
val ForestHover = Color(0xFF193F2F)
val ForestDeep = Color(0xFF173527)
val BrandBadgeBg = Color(0xFF315A45)
val BrandBadgeFg = Color(0xFFF8FBF4)

val Sage = Color(0xFFB9D8BD)
val SageBright = Color(0xFFD1E8D3)
val SageSoftLight = Color(0xFFE1EBDF)
val SageSoftDark = Color(0xFF30483A)

val Emerald = Color(0xFF32724D)
val EmeraldDark = Color(0xFF9BD5AA)
val AmberWarnLight = Color(0xFF9B6524)
val AmberWarnDark = Color(0xFFE3B976)
val AmberGold = Color(0xFFA56A1E)
val AmberGlow = Color(0xFFF1C487)
val Terracotta = Color(0xFFD47843)
val DangerLight = Color(0xFFAD3C35)
val DangerDark = Color(0xFFFF9C8D)

/** Dark scheme: exact desktop deep pine studio palette. */
val PineBg = Color(0xFF161D19)
val PineSurface = Color(0xFF1E2822)
val PineChrome = Color(0xFF1A231D)
val PineRaised = Color(0xFF26312A)
val PineVariant = Color(0xFF26312A)
val PineOutline = Color(0xFF47574C)
val PineOutlineSubtle = Color(0xFF344139)
val MintPaper = Color(0xFFEDF2E9)
val MintDim = Color(0xFFB3C0B6)

/** Light scheme: exact desktop warm paper palette. */
val PaperBg = Color(0xFFF7F6F0)
val PaperSurface = Color(0xFFFFFEF9)
val PaperChrome = Color(0xFFEFEEE6)
val PaperMuted = Color(0xFFF1F0E8)
val PaperVariant = Color(0xFFEFEEE6)
val PaperOutline = Color(0xFFCBCDC0)
val PaperOutlineSubtle = Color(0xFFDFDFD3)
val ForestInk = Color(0xFF202C25)
val MossDim = Color(0xFF526158)

/** Editorial Hero banner tones (desktop `.library-hero`). */
val HeroStartLight = Color(0xFFE8ECDE)
val HeroEndLight = Color(0xFFD4DDCB)
val HeroBorderLight = Color(0xFFBDC8B5)
val HeroTitleLight = Color(0xFF243B2D)
val HeroBodyLight = Color(0xFF435849)

val HeroStartDark = Color(0xFF223128)
val HeroEndDark = Color(0xFF1A261F)
val HeroBorderDark = Color(0xFF384B3F)
val HeroTitleDark = Color(0xFFEDF2E9)
val HeroBodyDark = Color(0xFFB6C6BA)

/** Platform cartridge triad (desktop `.cartridge-icon` + harmonized dark tones). */
val GbaContainerLight = Color(0xFFDFEAE0)
val GbaOnContainerLight = Color(0xFF32614A)
val GbContainerLight = Color(0xFFEDE5D6)
val GbOnContainerLight = Color(0xFF76582E)
val GbcContainerLight = Color(0xFFEFDFD3)
val GbcOnContainerLight = Color(0xFF814C38)

val GbaContainerDark = Color(0xFF23382D)
val GbaOnContainerDark = Color(0xFFB5DFC2)
val GbContainerDark = Color(0xFF362E20)
val GbOnContainerDark = Color(0xFFE6CBA0)
val GbcContainerDark = Color(0xFF3A2822)
val GbcOnContainerDark = Color(0xFFEBBBA6)

val GbaAccent = GbaOnContainerLight
val GbAccent = GbOnContainerLight
val GbcAccent = GbcOnContainerLight

/**
 * The game stage LCD housing stays dark regardless of the system theme so the
 * 3:2 / 10:9 viewport pops cleanly with zero edge glare.
 */
val StageBlack = Color(0xFF070A08)
val StageDeck = Color(0xFF0E1411)
val StageBezel = Color(0xFF151E19)
val StageBezelBorder = Color(0xFF303C34)
val StageButtonFace = Color(0xFF1E2923)
val StageButtonBorder = Color(0xFF324239)
val StageAccent = Color(0xFF8FD1A4)

/** Warm sand/cream faceplate tokens inspired by desktop `handheld-library.webp`. */
val WarmCreamShell = Color(0xFFE8E4D7)
val WarmCreamShellDeep = Color(0xFFDAD4C3)
val WarmCreamKeyBorder = Color(0xFF1C3F2F)
val WarmCreamSpeaker = Color(0xFFB5AD9A)

/**
 * Tactile colour palette for the Pocket Studio handheld control deck
 * (supports both OLED-friendly Dark Pine and signature Warm Cream finishes).
 */
@Immutable
data class DeckPalette(
    val shellBg: Color,
    val shellAccent: Color,
    val bezelBg: Color,
    val bezelBorder: Color,
    val statusStripBg: Color,
    val keyFace: Color,
    val keyFacePressed: Color,
    val keyBorder: Color,
    val keyLabel: Color,
    val dpadArmActive: Color,
    val aButtonBg: Color,
    val aButtonBorder: Color,
    val aButtonLabel: Color,
    val bButtonBg: Color,
    val bButtonBorder: Color,
    val bButtonLabel: Color,
    val shoulderBg: Color,
    val shoulderBorder: Color,
    val pillBg: Color,
    val pillBorder: Color,
    val speakerSlot: Color,
)

val DarkPineDeckPalette = DeckPalette(
    shellBg = StageDeck,
    shellAccent = Color(0xFF16201B),
    bezelBg = StageBezel,
    bezelBorder = StageBezelBorder,
    statusStripBg = Color(0xFF121A16),
    keyFace = StageButtonFace,
    keyFacePressed = Color(0xFF2B4135),
    keyBorder = StageButtonBorder,
    keyLabel = Color(0xFFE4ECE6),
    dpadArmActive = StageAccent,
    aButtonBg = Color(0xFF20382C),
    aButtonBorder = Color(0xFF47785D),
    aButtonLabel = Color(0xFFD5F0DC),
    bButtonBg = Color(0xFF39251D),
    bButtonBorder = Color(0xFF8C5335),
    bButtonLabel = Color(0xFFF7D4C0),
    shoulderBg = Color(0xFF1B2520),
    shoulderBorder = StageButtonBorder,
    pillBg = Color(0xFF19221D),
    pillBorder = StageButtonBorder,
    speakerSlot = Color(0xFF25322B),
)

val WarmCreamDeckPalette = DeckPalette(
    shellBg = WarmCreamShell,
    shellAccent = WarmCreamShellDeep,
    bezelBg = StageBezel,
    bezelBorder = StageBezelBorder,
    statusStripBg = Color(0xFF121A16),
    keyFace = Color(0xFF2D5944),
    keyFacePressed = Forest,
    keyBorder = WarmCreamKeyBorder,
    keyLabel = PaperSurface,
    dpadArmActive = Sage,
    aButtonBg = Forest,
    aButtonBorder = ForestDeep,
    aButtonLabel = PaperSurface,
    bButtonBg = Terracotta,
    bButtonBorder = Color(0xFFA5562A),
    bButtonLabel = PaperSurface,
    shoulderBg = Color(0xFF375F4B),
    shoulderBorder = WarmCreamKeyBorder,
    pillBg = Color(0xFF375F4B),
    pillBorder = WarmCreamKeyBorder,
    speakerSlot = WarmCreamSpeaker,
)

fun studioDeckPalette(warmCream: Boolean): DeckPalette =
    if (warmCream) WarmCreamDeckPalette else DarkPineDeckPalette
