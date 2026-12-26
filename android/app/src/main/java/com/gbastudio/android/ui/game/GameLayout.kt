package com.gbastudio.android.ui.game

import android.content.SharedPreferences
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt

/** Logical virtual gamepad controls placed independently in portrait and landscape. */
enum class ControlId(internal val legacyKey: String) {
    DPAD("DIRECTIONS"),
    ACTION("FACE"),
    L("L"),
    R("R"),
    START("START"),
    SELECT("SELECT"),
}

/**
 * Normalized travel-space position in `[0f, 1f]` within the usable container box:
 * `x = 0f` pins the control's left edge to `0dp`, `x = 1f` pins its right edge to `containerWidthDp`.
 * Because travel space shrinks as `controlScale` grows, a valid `ControlPos` can never clip off-screen.
 */
data class ControlPos(
    val x: Float,
    val y: Float,
)

/** Control footprint in dp (single source of truth shared by geometry math and Compose rendering). */
data class ControlSizeDp(
    val width: Float,
    val height: Float,
)

/** Axis-aligned rectangle in dp within the safe in-game stage container. */
data class LayoutBounds(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    val width: Float get() = (right - left).coerceAtLeast(0f)
    val height: Float get() = (bottom - top).coerceAtLeast(0f)
    val centerX: Float get() = (left + right) * 0.5f
    val centerY: Float get() = (top + bottom) * 0.5f

    /** Returns true if two boxes share strictly positive area (touching edges do not overlap). */
    fun overlaps(other: LayoutBounds, epsilon: Float = 0.01f): Boolean =
        left < other.right - epsilon &&
            right > other.left + epsilon &&
            top < other.bottom - epsilon &&
            bottom > other.top + epsilon

    /** Returns true if [other] lies completely inside this box. */
    fun contains(other: LayoutBounds, epsilon: Float = 0.01f): Boolean =
        other.left >= left - epsilon &&
            other.right <= right + epsilon &&
            other.top >= top - epsilon &&
            other.bottom <= bottom + epsilon
}

/**
 * Computed stage zones for the active screen dimensions and orientation.
 *
 * - Portrait ("Pocket Shell Deck"): `topBarHeightDp` status strip at top, recessed LCD `viewport`
 *   in the upper housing band, and tactile control `deckBounds` strictly below it.
 * - Landscape ("Side-Rail Precision Stage"): full-height centered `viewport`; on wide phones
 *   (`sideRailMode == true`), all default controls and `hudDock` live cleanly in the side rails
 *   off the game pixels; on narrower 16:9 displays, `hudDock` moves to a top-center pill clear of
 *   L/R and D-Pad/Action controls.
 */
data class StageGeometry(
    val topBarHeightDp: Float,
    val viewport: LayoutBounds,
    val deckBounds: LayoutBounds,
    val sideRailMode: Boolean,
    val hudDock: LayoutBounds,
)

/** Single source of truth for base (1.0x) control footprints in dp. */
object ControlSizes {
    val portraitDpad = ControlSizeDp(136f, 136f)
    val portraitAction = ControlSizeDp(136f, 136f)
    val portraitShoulder = ControlSizeDp(86f, 34f)
    val portraitPill = ControlSizeDp(68f, 28f)

    val landscapeDpad = ControlSizeDp(118f, 118f)
    val landscapeAction = ControlSizeDp(118f, 118f)
    val landscapeShoulder = ControlSizeDp(80f, 34f)
    val landscapePill = ControlSizeDp(68f, 28f)

    fun baseFor(control: ControlId, landscape: Boolean): ControlSizeDp = when (control) {
        ControlId.DPAD -> if (landscape) landscapeDpad else portraitDpad
        ControlId.ACTION -> if (landscape) landscapeAction else portraitAction
        ControlId.L, ControlId.R -> if (landscape) landscapeShoulder else portraitShoulder
        ControlId.START, ControlId.SELECT -> if (landscape) landscapePill else portraitPill
    }
}

/** Returns the scaled control size in dp for [control] in the given orientation. */
fun controlSizeDp(
    control: ControlId,
    landscape: Boolean,
    controlScale: Float = 1f,
): ControlSizeDp {
    val safeScale = controlScale.takeIf { it.isFinite() }
        ?.coerceIn(GameLayout.MIN_CONTROL_SCALE, GameLayout.MAX_CONTROL_SCALE)
        ?: 1f
    val base = ControlSizes.baseFor(control, landscape)
    return ControlSizeDp(base.width * safeScale, base.height * safeScale)
}

/** Per-orientation customizable layout persisted independently for portrait and landscape. */
data class GameLayout(
    val screenScale: Float = 1f,
    val portraitScreenBias: Float = DEFAULT_PORTRAIT_SCREEN_BIAS,
    val controlScale: Float = 1f,
    val opacityOverride: Float? = null,
    val positions: Map<ControlId, ControlPos> = emptyMap(),
) {
    /** Effective button opacity: uses per-orientation override when set, otherwise global Settings default. */
    fun effectiveOpacity(defaultOpacity: Float): Float {
        val raw = opacityOverride ?: defaultOpacity
        return (if (raw.isFinite()) raw else DEFAULT_OPACITY).coerceIn(MIN_OPACITY, MAX_OPACITY)
    }

    /** Clears the per-orientation opacity override so the global Settings slider applies again. */
    fun resetOpacityOverride(): GameLayout = copy(opacityOverride = null)

    companion object {
        const val MIN_PORTRAIT_SCALE = 0.65f
        const val MIN_LANDSCAPE_SCALE = 0.70f
        const val MIN_SCALE = MIN_PORTRAIT_SCALE
        const val MAX_SCALE = 1.0f

        const val MIN_CONTROL_SCALE = 0.75f
        const val MAX_CONTROL_SCALE = 1.35f

        const val MIN_OPACITY = 0.25f
        const val MAX_OPACITY = 1.0f
        const val DEFAULT_OPACITY = 0.72f
        internal const val LEGACY_DEFAULT_OPACITY = 0.88f

        const val DEFAULT_PORTRAIT_SCREEN_BIAS = 0.5f
        const val PORTRAIT_TOP_BAR_DP = 44f
        const val PORTRAIT_MIN_DECK_DP = 268f
        const val SIDE_RAIL_THRESHOLD_DP = 120f

        fun minScreenScale(landscape: Boolean): Float =
            if (landscape) MIN_LANDSCAPE_SCALE else MIN_PORTRAIT_SCALE
    }
}

private const val PORTRAIT_BEZEL_PAD_H = 12f
private const val PORTRAIT_BEZEL_PAD_V = 10f
private const val LANDSCAPE_VERTICAL_MARGIN = 8f
private const val LANDSCAPE_SIDE_RAIL_HUD_MIN_HEIGHT = 350f
private const val LANDSCAPE_SIDE_RAIL_HUD_TOP = 58f
private const val LANDSCAPE_SIDE_RAIL_HUD_HEIGHT = 76f
private const val LANDSCAPE_PILL_HUD_HEIGHT = 38f
private const val LANDSCAPE_PILL_HUD_TOP = 8f

/**
 * Pure geometry engine computing collision-free stage regions for both orientations.
 * Safe to invoke on the JVM without Android framework dependencies.
 */
fun computeStageGeometry(
    containerWidthDp: Float,
    containerHeightDp: Float,
    landscape: Boolean,
    aspectRatio: Float = 1.5f,
    screenScale: Float = 1f,
    portraitScreenBias: Float = GameLayout.DEFAULT_PORTRAIT_SCREEN_BIAS,
): StageGeometry {
    val w = containerWidthDp.takeIf { it.isFinite() && it > 0f } ?: 0f
    val h = containerHeightDp.takeIf { it.isFinite() && it > 0f } ?: 0f
    val safeAspect = aspectRatio.takeIf { it.isFinite() && it > 0.1f } ?: 1.5f
    val minScale = GameLayout.minScreenScale(landscape)
    val clampedScale = (if (screenScale.isFinite()) screenScale else 1f)
        .coerceIn(minScale, GameLayout.MAX_SCALE)
    val clampedBias = (if (portraitScreenBias.isFinite()) portraitScreenBias else GameLayout.DEFAULT_PORTRAIT_SCREEN_BIAS)
        .coerceIn(0f, 1f)

    if (w <= 0f || h <= 0f) {
        val empty = LayoutBounds(0f, 0f, 0f, 0f)
        return StageGeometry(
            topBarHeightDp = if (landscape) 0f else GameLayout.PORTRAIT_TOP_BAR_DP,
            viewport = empty,
            deckBounds = empty,
            sideRailMode = false,
            hudDock = empty,
        )
    }

    if (!landscape) {
        val topBarH = minOf(GameLayout.PORTRAIT_TOP_BAR_DP, h * 0.15f)
        val remainingH = (h - topBarH).coerceAtLeast(0f)
        val maxVpW = (w - PORTRAIT_BEZEL_PAD_H * 2f).coerceAtLeast(1f)
        val naturalVpH = maxVpW / safeAspect

        val minDeckH = minOf(GameLayout.PORTRAIT_MIN_DECK_DP, remainingH * 0.56f)
        val maxUpperForDeck = (remainingH - minDeckH).coerceAtLeast(0f)
        val idealUpperH = maxOf(naturalVpH + PORTRAIT_BEZEL_PAD_V * 2f + 8f, remainingH * 0.46f)
            .coerceAtMost(remainingH * 0.52f)
        val upperBandH = idealUpperH.coerceAtMost(maxUpperForDeck)
        val deckTop = topBarH + upperBandH

        val maxVpH = (upperBandH - PORTRAIT_BEZEL_PAD_V * 2f).coerceAtLeast(1f)
        val fitW = minOf(maxVpW, maxVpH * safeAspect)
        val fitH = fitW / safeAspect
        val vpW = fitW * clampedScale
        val vpH = fitH * clampedScale
        val vpLeft = (w - vpW) * 0.5f
        val verticalSlack = (maxVpH - vpH).coerceAtLeast(0f)
        val vpTop = topBarH + PORTRAIT_BEZEL_PAD_V + verticalSlack * clampedBias

        return StageGeometry(
            topBarHeightDp = topBarH,
            viewport = LayoutBounds(vpLeft, vpTop, vpLeft + vpW, vpTop + vpH),
            deckBounds = LayoutBounds(0f, deckTop, w, h),
            sideRailMode = false,
            hudDock = LayoutBounds(0f, 0f, w, topBarH),
        )
    }

    // Landscape ("Side-Rail Precision Stage"): maximize viewport height with subtle breathing margin.
    val availH = (h - LANDSCAPE_VERTICAL_MARGIN * 2f).coerceAtLeast(1f)
    val unscaledFitW = minOf(w, availH * safeAspect)
    val unscaledSideRail = ((w - unscaledFitW) * 0.5f).coerceAtLeast(0f)
    val sideRailMode = unscaledSideRail >= GameLayout.SIDE_RAIL_THRESHOLD_DP

    val vpW = unscaledFitW * clampedScale
    val vpH = vpW / safeAspect
    val vpLeft = (w - vpW) * 0.5f
    val vpTop = (h - vpH) * 0.5f
    val viewport = LayoutBounds(vpLeft, vpTop, vpLeft + vpW, vpTop + vpH)

    val hudDock = if (sideRailMode && h >= LANDSCAPE_SIDE_RAIL_HUD_MIN_HEIGHT) {
        // Place a compact 2x2 HUD cluster cleanly inside the left side rail between L and D-Pad.
        val hudW = minOf(96f, (unscaledSideRail - 16f).coerceAtLeast(72f))
        val hudLeft = ((unscaledSideRail - hudW) * 0.5f).coerceAtLeast(4f)
        LayoutBounds(
            left = hudLeft,
            top = LANDSCAPE_SIDE_RAIL_HUD_TOP,
            right = hudLeft + hudW,
            bottom = LANDSCAPE_SIDE_RAIL_HUD_TOP + LANDSCAPE_SIDE_RAIL_HUD_HEIGHT,
        )
    } else {
        // Narrow/16:9 or ultra-short landscape: centered top pill strictly between L and R shoulders.
        val hudW = minOf(196f, (w - 260f).coerceAtLeast(140f)).coerceAtMost(w)
        val hudLeft = (w - hudW) * 0.5f
        LayoutBounds(
            left = hudLeft,
            top = LANDSCAPE_PILL_HUD_TOP,
            right = hudLeft + hudW,
            bottom = LANDSCAPE_PILL_HUD_TOP + LANDSCAPE_PILL_HUD_HEIGHT,
        )
    }

    return StageGeometry(
        topBarHeightDp = 0f,
        viewport = viewport,
        deckBounds = LayoutBounds(0f, 0f, w, h),
        sideRailMode = sideRailMode,
        hudDock = hudDock,
    )
}

/**
 * Computes collision-free normalized default positions for all six virtual controls.
 *
 * - Portrait: all controls live strictly inside `deckBounds`; `L` and `R` share the exact same Y
 *   near the upper deck lip; `DPAD` and `ACTION` sit symmetrically at natural thumb height;
 *   `SELECT` and `START` sit centered near the bottom of the deck.
 * - Landscape (`sideRailMode == true`): `L`, `DPAD`, `SELECT` sit centered in the left side rail
 *   and `R`, `ACTION`, `START` sit mirrored in the right side rail, completely off game pixels.
 * - Landscape (`sideRailMode == false`): comfortable corner/edge placement clear of `hudDock`.
 */
fun defaultControlPositions(
    landscape: Boolean,
    containerWidthDp: Float,
    containerHeightDp: Float,
    aspectRatio: Float = 1.5f,
    screenScale: Float = 1f,
    portraitScreenBias: Float = GameLayout.DEFAULT_PORTRAIT_SCREEN_BIAS,
): Map<ControlId, ControlPos> {
    val w = containerWidthDp.takeIf { it.isFinite() && it > 0f } ?: return emptyMap()
    val h = containerHeightDp.takeIf { it.isFinite() && it > 0f } ?: return emptyMap()

    val geometry = computeStageGeometry(
        containerWidthDp = w,
        containerHeightDp = h,
        landscape = landscape,
        aspectRatio = aspectRatio,
        screenScale = screenScale,
        portraitScreenBias = portraitScreenBias,
    )

    val dpadSize = ControlSizes.baseFor(ControlId.DPAD, landscape)
    val shoulderSize = ControlSizes.baseFor(ControlId.L, landscape)
    val pillSize = ControlSizes.baseFor(ControlId.SELECT, landscape)

    fun posOf(leftDp: Float, topDp: Float, size: ControlSizeDp): ControlPos =
        positionFromTopLeft(leftDp, topDp, w, h, size)

    if (!landscape) {
        val deck = geometry.deckBounds
        val deckH = deck.height
        val edge = 12f
        val shoulderEdge = 14f
        val bottomMargin = 18f

        val extraDeck = (deckH - GameLayout.PORTRAIT_MIN_DECK_DP).coerceAtLeast(0f)
        val shoulderTop = deck.top + 14f + extraDeck * 0.20f
        val shoulderBottom = shoulderTop + shoulderSize.height

        val pillTop = (h - bottomMargin - pillSize.height).coerceAtLeast(deck.top)
        val thumbBandTop = shoulderBottom
        val thumbBandHeight = (pillTop - thumbBandTop).coerceAtLeast(dpadSize.height)
        val thumbSlack = (thumbBandHeight - dpadSize.height).coerceAtLeast(0f)
        val padTop = thumbBandTop + thumbSlack * 0.55f

        val pillHalfGap = 12f
        val selectLeft = w * 0.5f - pillHalfGap - pillSize.width

        val lPos = posOf(shoulderEdge, shoulderTop, shoulderSize)
        val dpadPos = posOf(edge, padTop, dpadSize)
        val selectPos = posOf(selectLeft, pillTop, pillSize)

        return mapOf(
            ControlId.L to lPos,
            ControlId.R to mirrorPos(lPos),
            ControlId.DPAD to dpadPos,
            ControlId.ACTION to mirrorPos(dpadPos),
            ControlId.SELECT to selectPos,
            ControlId.START to mirrorPos(selectPos),
        )
    }

    if (geometry.sideRailMode) {
        val availH = (h - LANDSCAPE_VERTICAL_MARGIN * 2f).coerceAtLeast(1f)
        val safeAspect = aspectRatio.takeIf { it.isFinite() && it > 0.1f } ?: 1.5f
        val unscaledFitW = minOf(w, availH * safeAspect)
        val railW = ((w - unscaledFitW) * 0.5f).coerceAtLeast(GameLayout.SIDE_RAIL_THRESHOLD_DP)
        val railCenterX = railW * 0.5f

        val lTop = 10f
        val lLeft = (railCenterX - shoulderSize.width * 0.5f).coerceAtLeast(0f)

        val selectTop = (h - 10f - pillSize.height).coerceAtLeast(0f)
        val selectLeft = (railCenterX - pillSize.width * 0.5f).coerceAtLeast(0f)

        // Place D-Pad strictly below hudDock (when in left rail) and above SELECT.
        val upperFloor = if (geometry.hudDock.left < railW && geometry.hudDock.right <= railW + 1f) {
            geometry.hudDock.bottom
        } else {
            lTop + shoulderSize.height + 12f
        }
        val dpadBandHeight = (selectTop - upperFloor).coerceAtLeast(dpadSize.height)
        val dpadSlack = (dpadBandHeight - dpadSize.height).coerceAtLeast(0f)
        val dpadTop = upperFloor + dpadSlack * 0.60f
        val dpadLeft = (railCenterX - dpadSize.width * 0.5f).coerceAtLeast(0f)

        val lPos = posOf(lLeft, lTop, shoulderSize)
        val dpadPos = posOf(dpadLeft, dpadTop, dpadSize)
        val selectPos = posOf(selectLeft, selectTop, pillSize)

        return mapOf(
            ControlId.L to lPos,
            ControlId.R to mirrorPos(lPos),
            ControlId.DPAD to dpadPos,
            ControlId.ACTION to mirrorPos(dpadPos),
            ControlId.SELECT to selectPos,
            ControlId.START to mirrorPos(selectPos),
        )
    }

    // Narrow / 16:9 landscape fallback: ergonomic corner controls clear of top-center HUD pill.
    val edge = 12f
    val lPos = posOf(edge, 10f, shoulderSize)
    val dpadPos = posOf(edge, h - edge - dpadSize.height, dpadSize)
    val selectLeft = w * 0.5f - 14f - pillSize.width
    val selectPos = posOf(selectLeft, h - 10f - pillSize.height, pillSize)

    return mapOf(
        ControlId.L to lPos,
        ControlId.R to mirrorPos(lPos),
        ControlId.DPAD to dpadPos,
        ControlId.ACTION to mirrorPos(dpadPos),
        ControlId.SELECT to selectPos,
        ControlId.START to mirrorPos(selectPos),
    )
}

/**
 * Creates a clean default [GameLayout]. When valid container dimensions are supplied, populates
 * geometry-derived default [positions]; otherwise leaves [positions] empty so live resolution
 * adapts automatically to any screen size.
 */
fun defaultGameLayout(
    landscape: Boolean,
    containerWidthDp: Float = 0f,
    containerHeightDp: Float = 0f,
    aspectRatio: Float = 1.5f,
): GameLayout {
    val positions = if (containerWidthDp > 0f && containerHeightDp > 0f) {
        defaultControlPositions(
            landscape = landscape,
            containerWidthDp = containerWidthDp,
            containerHeightDp = containerHeightDp,
            aspectRatio = aspectRatio,
        )
    } else {
        emptyMap()
    }
    return GameLayout(
        screenScale = 1f,
        portraitScreenBias = GameLayout.DEFAULT_PORTRAIT_SCREEN_BIAS,
        controlScale = 1f,
        opacityOverride = null,
        positions = positions,
    )
}

/** Resolves the normalized [ControlPos] for [control], falling back to geometry defaults if unset. */
fun resolveControlPosition(
    control: ControlId,
    layout: GameLayout,
    containerWidthDp: Float,
    containerHeightDp: Float,
    landscape: Boolean,
    aspectRatio: Float = 1.5f,
): ControlPos {
    val custom = layout.positions[control]
    if (custom != null) return clampControlPosition(custom)
    return defaultControlPositions(
        landscape = landscape,
        containerWidthDp = containerWidthDp,
        containerHeightDp = containerHeightDp,
        aspectRatio = aspectRatio,
        screenScale = layout.screenScale,
        portraitScreenBias = layout.portraitScreenBias,
    )[control] ?: ControlPos(0.5f, 0.5f)
}

/** Resolves concrete dp [LayoutBounds] for [control] at [layout]'s current scale and position. */
fun resolveControlBounds(
    control: ControlId,
    layout: GameLayout,
    containerWidthDp: Float,
    containerHeightDp: Float,
    landscape: Boolean,
    aspectRatio: Float = 1.5f,
): LayoutBounds {
    val size = controlSizeDp(control, landscape, layout.controlScale)
    val pos = resolveControlPosition(control, layout, containerWidthDp, containerHeightDp, landscape, aspectRatio)
    val (left, top) = topLeftFromPosition(pos, containerWidthDp, containerHeightDp, size)
    return LayoutBounds(left, top, left + size.width, top + size.height)
}

/** Resolves concrete dp [LayoutBounds] for every [ControlId]. */
fun resolveAllControlBounds(
    layout: GameLayout,
    containerWidthDp: Float,
    containerHeightDp: Float,
    landscape: Boolean,
    aspectRatio: Float = 1.5f,
): Map<ControlId, LayoutBounds> = ControlId.entries.associateWith { id ->
    resolveControlBounds(id, layout, containerWidthDp, containerHeightDp, landscape, aspectRatio)
}

/** Converts a concrete top-left dp coordinate into a clamped normalized [ControlPos]. */
fun positionFromTopLeft(
    leftDp: Float,
    topDp: Float,
    containerWidthDp: Float,
    containerHeightDp: Float,
    controlSize: ControlSizeDp,
): ControlPos {
    val travelX = (containerWidthDp - controlSize.width).coerceAtLeast(0f)
    val travelY = (containerHeightDp - controlSize.height).coerceAtLeast(0f)
    val nx = if (travelX > 0f) leftDp / travelX else 0f
    val ny = if (travelY > 0f) topDp / travelY else 0f
    return clampControlPosition(ControlPos(nx, ny))
}

/** Converts a normalized [ControlPos] into concrete top-left dp coordinates within the container. */
fun topLeftFromPosition(
    pos: ControlPos,
    containerWidthDp: Float,
    containerHeightDp: Float,
    controlSize: ControlSizeDp,
): Pair<Float, Float> {
    val clamped = clampControlPosition(pos)
    val travelX = (containerWidthDp - controlSize.width).coerceAtLeast(0f)
    val travelY = (containerHeightDp - controlSize.height).coerceAtLeast(0f)
    return (travelX * clamped.x) to (travelY * clamped.y)
}

/**
 * Clamps a normalized [ControlPos] to `[0f, 1f]` (and optional inner edge inset margin)
 * so dragged controls never clip off-screen or carry NaN/Infinity values.
 */
fun clampControlPosition(
    pos: ControlPos,
    containerWidthDp: Float = 0f,
    containerHeightDp: Float = 0f,
    controlWidthDp: Float = 0f,
    controlHeightDp: Float = 0f,
    edgeInsetDp: Float = 0f,
): ControlPos {
    val rawX = if (pos.x.isFinite()) pos.x else 0f
    val rawY = if (pos.y.isFinite()) pos.y else 0f
    val inset = if (edgeInsetDp.isFinite() && edgeInsetDp > 0f) edgeInsetDp else 0f

    val minX = if (inset > 0f && containerWidthDp > controlWidthDp) {
        (inset / (containerWidthDp - controlWidthDp)).coerceIn(0f, 0.5f)
    } else 0f
    val minY = if (inset > 0f && containerHeightDp > controlHeightDp) {
        (inset / (containerHeightDp - controlHeightDp)).coerceIn(0f, 0.5f)
    } else 0f

    return ControlPos(
        x = rawX.coerceIn(minX, 1f - minX),
        y = rawY.coerceIn(minY, 1f - minY),
    )
}

/** Snaps a normalized [ControlPos] to the nearest [gridStep] increment within `[0f, 1f]`. */
fun snapPosition(
    pos: ControlPos,
    gridStep: Float = 0.025f,
): ControlPos {
    val clamped = clampControlPosition(pos)
    if (!gridStep.isFinite() || gridStep <= 0f) return clamped
    val snappedX = ((clamped.x / gridStep).roundToInt() * gridStep).coerceIn(0f, 1f)
    val snappedY = ((clamped.y / gridStep).roundToInt() * gridStep).coerceIn(0f, 1f)
    return ControlPos(snappedX, snappedY)
}

/** Returns the horizontally symmetric partner for [id] (`L <-> R`, `DPAD <-> ACTION`, `SELECT <-> START`). */
fun mirrorPartner(id: ControlId): ControlId = when (id) {
    ControlId.L -> ControlId.R
    ControlId.R -> ControlId.L
    ControlId.DPAD -> ControlId.ACTION
    ControlId.ACTION -> ControlId.DPAD
    ControlId.SELECT -> ControlId.START
    ControlId.START -> ControlId.SELECT
}

private fun mirrorPos(pos: ControlPos): ControlPos = ControlPos(
    x = (1f - pos.x).coerceIn(0f, 1f),
    y = pos.y.coerceIn(0f, 1f),
)

/**
 * Mirrors [movedId]'s partner horizontally around `x = 0.5f` and matches its `y` coordinate.
 * If [movedId] has no explicit entry in `layout.positions`, returns [layout] unchanged.
 */
fun mirrorControlPair(
    layout: GameLayout,
    movedId: ControlId,
): GameLayout {
    val moved = layout.positions[movedId] ?: return layout
    val partner = mirrorPartner(movedId)
    val clampedMoved = clampControlPosition(moved)
    return layout.copy(
        positions = layout.positions + (movedId to clampedMoved) + (partner to mirrorPos(clampedMoved)),
    )
}

private fun orientationKey(landscape: Boolean): String = if (landscape) "landscape" else "portrait"

/**
 * Reads persisted layout for [landscape] from [prefs].
 *
 * Backward compatible with v1.1.0 keys:
 * - Reads legacy `DIRECTIONS`/`FACE` coordinate keys if `DPAD`/`ACTION` are absent.
 * - Treats legacy `$prefix.control_opacity` equal to the old `0.88f` default (when no explicit v2
 *   marker exists) as `opacityOverride = null` so the global Settings slider works seamlessly.
 */
fun readGameLayout(
    prefs: SharedPreferences,
    landscape: Boolean,
): GameLayout {
    val prefix = orientationKey(landscape)
    val minScale = GameLayout.minScreenScale(landscape)

    val screenScale = prefs.getFloat("$prefix.picture", 1f)
        .takeIf { it.isFinite() }
        ?.coerceIn(minScale, GameLayout.MAX_SCALE)
        ?: 1f

    val portraitBias = prefs.getFloat("$prefix.portrait_bias", GameLayout.DEFAULT_PORTRAIT_SCREEN_BIAS)
        .takeIf { it.isFinite() }
        ?.coerceIn(0f, 1f)
        ?: GameLayout.DEFAULT_PORTRAIT_SCREEN_BIAS

    val controlScale = prefs.getFloat("$prefix.control_scale", 1f)
        .takeIf { it.isFinite() }
        ?.coerceIn(GameLayout.MIN_CONTROL_SCALE, GameLayout.MAX_CONTROL_SCALE)
        ?: 1f

    val opacityKey = "$prefix.control_opacity"
    val explicitOpacityKey = "$prefix.opacity_explicit"
    val opacityOverride: Float? = if (prefs.contains(opacityKey)) {
        val stored = prefs.getFloat(opacityKey, Float.NaN)
        val explicit = prefs.getBoolean(explicitOpacityKey, false)
        when {
            !stored.isFinite() -> null
            explicit -> stored.coerceIn(GameLayout.MIN_OPACITY, GameLayout.MAX_OPACITY)
            abs(stored - GameLayout.LEGACY_DEFAULT_OPACITY) > 0.005f ->
                stored.coerceIn(GameLayout.MIN_OPACITY, GameLayout.MAX_OPACITY)
            else -> null
        }
    } else {
        null
    }

    val positions = buildMap {
        for (control in ControlId.entries) {
            val primaryKey = "$prefix.${control.name}"
            val legacyKey = "$prefix.${control.legacyKey}"
            val keyToRead = when {
                prefs.contains("$primaryKey.x") && prefs.contains("$primaryKey.y") -> primaryKey
                control.legacyKey != control.name &&
                    prefs.contains("$legacyKey.x") && prefs.contains("$legacyKey.y") -> legacyKey
                else -> null
            } ?: continue
            val x = prefs.getFloat("$keyToRead.x", Float.NaN)
            val y = prefs.getFloat("$keyToRead.y", Float.NaN)
            if (x.isFinite() && y.isFinite() && x in 0f..1f && y in 0f..1f) {
                put(control, ControlPos(x, y))
            }
        }
    }

    return GameLayout(
        screenScale = screenScale,
        portraitScreenBias = portraitBias,
        controlScale = controlScale,
        opacityOverride = opacityOverride,
        positions = positions,
    )
}

/** Persists [layout] for [landscape] into [prefs]. Removes opacity keys when [GameLayout.opacityOverride] is null. */
fun writeGameLayout(
    prefs: SharedPreferences,
    landscape: Boolean,
    layout: GameLayout,
) {
    val prefix = orientationKey(landscape)
    val minScale = GameLayout.minScreenScale(landscape)
    prefs.edit().apply {
        putFloat(
            "$prefix.picture",
            (if (layout.screenScale.isFinite()) layout.screenScale else 1f)
                .coerceIn(minScale, GameLayout.MAX_SCALE),
        )
        putFloat(
            "$prefix.portrait_bias",
            (if (layout.portraitScreenBias.isFinite()) layout.portraitScreenBias else GameLayout.DEFAULT_PORTRAIT_SCREEN_BIAS)
                .coerceIn(0f, 1f),
        )
        putFloat(
            "$prefix.control_scale",
            (if (layout.controlScale.isFinite()) layout.controlScale else 1f)
                .coerceIn(GameLayout.MIN_CONTROL_SCALE, GameLayout.MAX_CONTROL_SCALE),
        )
        val opacity = layout.opacityOverride?.takeIf { it.isFinite() }
        if (opacity == null) {
            remove("$prefix.control_opacity")
            remove("$prefix.opacity_explicit")
        } else {
            putFloat("$prefix.control_opacity", opacity.coerceIn(GameLayout.MIN_OPACITY, GameLayout.MAX_OPACITY))
            putBoolean("$prefix.opacity_explicit", true)
        }
        for (control in ControlId.entries) {
            val key = "$prefix.${control.name}"
            val position = layout.positions[control]
            if (position == null) {
                remove("$key.x")
                remove("$key.y")
            } else {
                val clamped = clampControlPosition(position)
                putFloat("$key.x", clamped.x)
                putFloat("$key.y", clamped.y)
            }
            if (control.legacyKey != control.name) {
                remove("$prefix.${control.legacyKey}.x")
                remove("$prefix.${control.legacyKey}.y")
            }
        }
    }.apply()
}

/** Clears all persisted layout customizations (including opacity override) for [landscape]. */
fun clearGameLayout(
    prefs: SharedPreferences,
    landscape: Boolean,
) {
    val prefix = orientationKey(landscape)
    prefs.edit().apply {
        remove("$prefix.picture")
        remove("$prefix.portrait_bias")
        remove("$prefix.control_scale")
        remove("$prefix.control_opacity")
        remove("$prefix.opacity_explicit")
        for (control in ControlId.entries) {
            remove("$prefix.${control.name}.x")
            remove("$prefix.${control.name}.y")
            if (control.legacyKey != control.name) {
                remove("$prefix.${control.legacyKey}.x")
                remove("$prefix.${control.legacyKey}.y")
            }
        }
    }.apply()
}

/**
 * Positions one virtual control and its touch hit area as a single unit inside the stage container.
 * In edit mode, highlights the frame and allows smooth dragging with optional grid snapping.
 */
@Composable
fun PlacedControl(
    containerWidth: Dp,
    containerHeight: Dp,
    controlSize: ControlSizeDp,
    position: ControlPos,
    editing: Boolean,
    snapToGrid: Boolean = false,
    gridStep: Float = 0.025f,
    onMove: (ControlPos) -> Unit,
    content: @Composable () -> Unit,
) {
    val widthDp = controlSize.width.dp
    val heightDp = controlSize.height.dp
    val travelX = (containerWidth - widthDp).coerceAtLeast(0.dp)
    val travelY = (containerHeight - heightDp).coerceAtLeast(0.dp)
    val clamped = clampControlPosition(position)
    val xDp = travelX * clamped.x
    val yDp = travelY * clamped.y

    val latestPosition by rememberUpdatedState(clamped)
    val latestSnap by rememberUpdatedState(snapToGrid)
    val latestGridStep by rememberUpdatedState(gridStep)
    val latestMove by rememberUpdatedState(onMove)

    val editModifier = if (editing) {
        Modifier
            .border(
                width = 1.5.dp,
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.78f),
                shape = RoundedCornerShape(12.dp),
            )
            .pointerInput(travelX, travelY) {
                val availableX = travelX.toPx()
                val availableY = travelY.toPx()
                var raw = ControlPos(0f, 0f)
                detectDragGestures(
                    onDragStart = { raw = latestPosition },
                ) { change, dragAmount ->
                    change.consume()
                    val nextX = if (availableX > 0f) raw.x + dragAmount.x / availableX else raw.x
                    val nextY = if (availableY > 0f) raw.y + dragAmount.y / availableY else raw.y
                    raw = clampControlPosition(ControlPos(nextX, nextY))
                    val emitted = if (latestSnap) snapPosition(raw, latestGridStep) else raw
                    latestMove(emitted)
                }
            }
    } else {
        Modifier
    }

    Box(
        modifier = Modifier
            .offset { IntOffset(xDp.toPx().roundToInt(), yDp.toPx().roundToInt()) }
            .size(widthDp, heightDp)
            .then(editModifier),
    ) {
        content()
    }
}
