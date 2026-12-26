package com.gbastudio.android.ui.game

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gbastudio.android.R
import com.gbastudio.android.session.InputMask
import com.gbastudio.android.ui.theme.DeckPalette
import kotlin.math.abs

/**
 * Tactile virtual gamepad overlay for both Pocket Shell Deck (portrait) and Side-Rail Stage (landscape).
 *
 * Input architecture guarantees:
 * - Every control tracks its active pointers by [PointerId], consumes handled pointer events,
 *   and unconditionally releases its mask on `enabled == false` or disposal.
 * - Per-control masks are merged via a [ControlId] map (preventing duplicate held entries)
 *   and normalized through [InputMask.normalize].
 */
@Composable
fun VirtualControls(
    deckPalette: DeckPalette,
    buttonVibration: Boolean,
    abComboEnabled: Boolean,
    enabled: Boolean,
    landscape: Boolean,
    aspectRatio: Float,
    editing: Boolean,
    snapToGrid: Boolean,
    layout: GameLayout,
    effectiveOpacity: Float,
    onMask: (Int) -> Unit,
    onControlMoved: (ControlId, ControlPos) -> Unit,
    modifier: Modifier = Modifier,
) {
    val controlMasks = remember { mutableStateMapOf<ControlId, Int>() }
    val latestOnMask by rememberUpdatedState(onMask)
    val latestVibration by rememberUpdatedState(buttonVibration)
    val latestEnabled by rememberUpdatedState(enabled)
    val view = LocalView.current
    var previousMask by remember { mutableIntStateOf(0) }

    fun updateControlMask(control: ControlId, bits: Int) {
        if (bits == 0) {
            controlMasks.remove(control)
        } else {
            controlMasks[control] = bits
        }
        var combined = 0
        for (value in controlMasks.values) combined = combined or value
        val nextMask = InputMask.normalize(combined)
        val newlyPressed = nextMask and previousMask.inv()
        previousMask = nextMask
        latestOnMask(nextMask)
        if (latestEnabled && latestVibration && newlyPressed != 0) {
            view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_PRESS)
        }
    }

    DisposableEffect(enabled) {
        if (!enabled) {
            controlMasks.clear()
            previousMask = 0
            latestOnMask(0)
        }
        onDispose {
            controlMasks.clear()
            previousMask = 0
            latestOnMask(0)
        }
    }

    BoxWithConstraints(modifier = modifier.alpha(effectiveOpacity)) {
        val containerW = maxWidth
        val containerH = maxHeight
        val containerWFloat = containerW.value
        val containerHFloat = containerH.value

        @Composable
        fun Place(control: ControlId, content: @Composable (ControlSizeDp) -> Unit) {
            val size = controlSizeDp(control, landscape, layout.controlScale)
            val pos = resolveControlPosition(
                control = control,
                layout = layout,
                containerWidthDp = containerWFloat,
                containerHeightDp = containerHFloat,
                landscape = landscape,
                aspectRatio = aspectRatio,
            )
            PlacedControl(
                containerWidth = containerW,
                containerHeight = containerH,
                controlSize = size,
                position = pos,
                editing = editing,
                snapToGrid = snapToGrid,
                onMove = { nextPos -> onControlMoved(control, nextPos) },
            ) {
                content(size)
            }
        }

        Place(ControlId.DPAD) { size ->
            StudioDPad(
                deckPalette = deckPalette,
                enabled = enabled,
                held = controlMasks[ControlId.DPAD] ?: 0,
                onDirections = { bits -> updateControlMask(ControlId.DPAD, bits) },
                side = size.width.dp,
            )
        }

        Place(ControlId.ACTION) { size ->
            StudioActionPad(
                deckPalette = deckPalette,
                enabled = enabled,
                abComboEnabled = abComboEnabled,
                held = controlMasks[ControlId.ACTION] ?: 0,
                onFace = { bits -> updateControlMask(ControlId.ACTION, bits) },
                side = size.width.dp,
            )
        }

        Place(ControlId.L) {
            TactileShoulderButton(
                label = "L",
                deckPalette = deckPalette,
                enabled = enabled,
                pressed = ((controlMasks[ControlId.L] ?: 0) and InputMask.L) != 0,
                onPressedChange = { down ->
                    updateControlMask(ControlId.L, if (down) InputMask.L else 0)
                },
                modifier = Modifier.fillMaxSize(),
            )
        }

        Place(ControlId.R) {
            TactileShoulderButton(
                label = "R",
                deckPalette = deckPalette,
                enabled = enabled,
                pressed = ((controlMasks[ControlId.R] ?: 0) and InputMask.R) != 0,
                onPressedChange = { down ->
                    updateControlMask(ControlId.R, if (down) InputMask.R else 0)
                },
                modifier = Modifier.fillMaxSize(),
            )
        }

        Place(ControlId.SELECT) {
            TactilePillButton(
                label = stringResource(R.string.button_select),
                deckPalette = deckPalette,
                enabled = enabled,
                pressed = ((controlMasks[ControlId.SELECT] ?: 0) and InputMask.SELECT) != 0,
                onPressedChange = { down ->
                    updateControlMask(ControlId.SELECT, if (down) InputMask.SELECT else 0)
                },
                modifier = Modifier.fillMaxSize(),
            )
        }

        Place(ControlId.START) {
            TactilePillButton(
                label = stringResource(R.string.button_start),
                deckPalette = deckPalette,
                enabled = enabled,
                pressed = ((controlMasks[ControlId.START] ?: 0) and InputMask.START) != 0,
                onPressedChange = { down ->
                    updateControlMask(ControlId.START, if (down) InputMask.START else 0)
                },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/**
 * Sculpted tactile D-pad with recessed well, depth bevel, concave center pivot, and lit active-arm
 * directional feedback visible beyond the player's resting thumb.
 */
@Composable
private fun StudioDPad(
    deckPalette: DeckPalette,
    enabled: Boolean,
    held: Int,
    onDirections: (Int) -> Unit,
    side: Dp,
    modifier: Modifier = Modifier,
) {
    val latestOnDirections by rememberUpdatedState(onDirections)

    Box(
        modifier = modifier
            .size(side)
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                val fingers = mutableMapOf<PointerId, Int>()
                try {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            var changed = false
                            for (change in event.changes) {
                                change.consume()
                                if (change.pressed) {
                                    val bits = resolveDirectionBits(change.position, size.width.toFloat())
                                    if (fingers[change.id] != bits) {
                                        fingers[change.id] = bits
                                        changed = true
                                    }
                                } else if (fingers.remove(change.id) != null) {
                                    changed = true
                                }
                            }
                            if (changed) {
                                var mask = 0
                                for (bits in fingers.values) mask = mask or bits
                                latestOnDirections(mask)
                            }
                        }
                    }
                } finally {
                    if (fingers.isNotEmpty()) {
                        fingers.clear()
                        latestOnDirections(0)
                    }
                }
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val s = size.minDimension
            val arm = s / 3f
            val corner = CornerRadius(arm * 0.28f, arm * 0.28f)
            val cx = s * 0.5f
            val cy = s * 0.5f
            val depthOffset = (s * 0.022f).coerceIn(2f, 5f)

            // Recessed circular well beneath the cross.
            drawCircle(
                color = Color.Black.copy(alpha = 0.24f),
                radius = s * 0.49f,
                center = Offset(cx, cy),
            )
            drawCircle(
                color = deckPalette.keyBorder.copy(alpha = 0.35f),
                radius = s * 0.49f,
                center = Offset(cx, cy),
                style = Stroke(width = 1.5f),
            )

            // Subtle physical elevation drop beneath cross arms.
            val shadowColor = Color.Black.copy(alpha = 0.36f)
            drawRoundRect(shadowColor, Offset(0f, arm + depthOffset), Size(s, arm), corner)
            drawRoundRect(shadowColor, Offset(arm, depthOffset), Size(arm, s), corner)

            // Base cross arms.
            drawRoundRect(deckPalette.keyFace, Offset(0f, arm), Size(s, arm), corner)
            drawRoundRect(deckPalette.keyFace, Offset(arm, 0f), Size(arm, s), corner)

            // Active directional arm highlights (visible past the edge of a resting thumb).
            val activeGlow = deckPalette.dpadArmActive
            val armFill = activeGlow.copy(alpha = 0.30f)
            val tipFill = activeGlow.copy(alpha = 0.85f)
            val tipThickness = (arm * 0.12f).coerceAtLeast(3f)

            if ((held and InputMask.UP) != 0) {
                drawRoundRect(armFill, Offset(arm, 0f), Size(arm, arm * 1.15f), corner)
                drawRoundRect(
                    tipFill,
                    Offset(arm + arm * 0.22f, tipThickness * 0.6f),
                    Size(arm * 0.56f, tipThickness),
                    CornerRadius(tipThickness * 0.5f),
                )
            }
            if ((held and InputMask.DOWN) != 0) {
                drawRoundRect(armFill, Offset(arm, arm * 1.85f), Size(arm, arm * 1.15f), corner)
                drawRoundRect(
                    tipFill,
                    Offset(arm + arm * 0.22f, s - tipThickness * 1.6f),
                    Size(arm * 0.56f, tipThickness),
                    CornerRadius(tipThickness * 0.5f),
                )
            }
            if ((held and InputMask.LEFT) != 0) {
                drawRoundRect(armFill, Offset(0f, arm), Size(arm * 1.15f, arm), corner)
                drawRoundRect(
                    tipFill,
                    Offset(tipThickness * 0.6f, arm + arm * 0.22f),
                    Size(tipThickness, arm * 0.56f),
                    CornerRadius(tipThickness * 0.5f),
                )
            }
            if ((held and InputMask.RIGHT) != 0) {
                drawRoundRect(armFill, Offset(arm * 1.85f, arm), Size(arm * 1.15f, arm), corner)
                drawRoundRect(
                    tipFill,
                    Offset(s - tipThickness * 1.6f, arm + arm * 0.22f),
                    Size(tipThickness, arm * 0.56f),
                    CornerRadius(tipThickness * 0.5f),
                )
            }

            // Crisp perimeter rim + blended center square so strokes never cross inside.
            val rimStroke = Stroke(width = 2.2f)
            drawRoundRect(deckPalette.keyBorder, Offset(0f, arm), Size(s, arm), corner, style = rimStroke)
            drawRoundRect(deckPalette.keyBorder, Offset(arm, 0f), Size(arm, s), corner, style = rimStroke)
            drawRect(deckPalette.keyFace, Offset(arm + 1.2f, arm + 1.2f), Size(arm - 2.4f, arm - 2.4f))

            // Concave center thumb pivot dimple.
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color.Black.copy(alpha = 0.34f), Color.Transparent),
                    center = Offset(cx, cy),
                    radius = arm * 0.34f,
                ),
                radius = arm * 0.34f,
                center = Offset(cx, cy),
            )

            // Directional chevrons.
            val k = arm * 0.18f
            val chevronStroke = arm * 0.10f
            val idleGlyph = deckPalette.keyLabel.copy(alpha = 0.62f)
            val arrows = listOf(
                InputMask.UP to Triple(
                    Offset(cx - k, cy - arm * 0.78f + k),
                    Offset(cx, cy - arm * 0.78f),
                    Offset(cx + k, cy - arm * 0.78f + k),
                ),
                InputMask.DOWN to Triple(
                    Offset(cx - k, cy + arm * 0.78f - k),
                    Offset(cx, cy + arm * 0.78f),
                    Offset(cx + k, cy + arm * 0.78f - k),
                ),
                InputMask.LEFT to Triple(
                    Offset(cx - arm * 0.78f + k, cy - k),
                    Offset(cx - arm * 0.78f, cy),
                    Offset(cx - arm * 0.78f + k, cy + k),
                ),
                InputMask.RIGHT to Triple(
                    Offset(cx + arm * 0.78f - k, cy - k),
                    Offset(cx + arm * 0.78f, cy),
                    Offset(cx + arm * 0.78f - k, cy + k),
                ),
            )
            for ((bit, pts) in arrows) {
                val tint = if ((held and bit) != 0) activeGlow else idleGlyph
                drawLine(tint, pts.first, pts.second, chevronStroke, StrokeCap.Round)
                drawLine(tint, pts.second, pts.third, chevronStroke, StrokeCap.Round)
            }
        }
    }
}

private fun resolveDirectionBits(position: Offset, side: Float): Int {
    if (side <= 0f) return 0
    val dx = position.x - side * 0.5f
    val dy = position.y - side * 0.5f
    val ax = abs(dx)
    val ay = abs(dy)
    // 10% center dead zone prevents accidental input from a resting thumb.
    if (ax < side * 0.10f && ay < side * 0.10f) return 0
    val horizontal = if (dx < 0f) InputMask.LEFT else InputMask.RIGHT
    val vertical = if (dy < 0f) InputMask.UP else InputMask.DOWN
    return when {
        ax > ay * 1.6f -> horizontal
        ay > ax * 1.6f -> vertical
        else -> horizontal or vertical
    }
}

/**
 * Authentic GBA diagonal B/A action pad with whole-surface [PointerId] tracking for effortless
 * thumb rolling and an optional central A+B simultaneous combo bridge.
 */
@Composable
private fun StudioActionPad(
    deckPalette: DeckPalette,
    enabled: Boolean,
    abComboEnabled: Boolean,
    held: Int,
    onFace: (Int) -> Unit,
    side: Dp,
    modifier: Modifier = Modifier,
) {
    val latestOnFace by rememberUpdatedState(onFace)
    val latestCombo by rememberUpdatedState(abComboEnabled)

    val buttonDiameter = side * 0.44f
    val aPressed = (held and InputMask.A) != 0
    val bPressed = (held and InputMask.B) != 0
    val comboActive = abComboEnabled && aPressed && bPressed

    Box(
        modifier = modifier
            .size(side)
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                val fingers = mutableMapOf<PointerId, Int>()
                try {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            var changed = false
                            for (change in event.changes) {
                                change.consume()
                                if (change.pressed) {
                                    val bits = resolveActionBits(
                                        position = change.position,
                                        side = size.width.toFloat(),
                                        abComboEnabled = latestCombo,
                                    )
                                    if (fingers[change.id] != bits) {
                                        fingers[change.id] = bits
                                        changed = true
                                    }
                                } else if (fingers.remove(change.id) != null) {
                                    changed = true
                                }
                            }
                            if (changed) {
                                var mask = 0
                                for (bits in fingers.values) mask = mask or bits
                                latestOnFace(mask)
                            }
                        }
                    }
                } finally {
                    if (fingers.isNotEmpty()) {
                        fingers.clear()
                        latestOnFace(0)
                    }
                }
            },
    ) {
        // B button (lower-left, warm terracotta studio accent).
        val bOffsetX = side * 0.25f - buttonDiameter * 0.5f
        val bOffsetY = side * 0.72f - buttonDiameter * 0.5f
        StudioFaceButton(
            label = "B",
            pressed = bPressed,
            baseColor = deckPalette.bButtonBg,
            borderColor = deckPalette.bButtonBorder,
            labelColor = deckPalette.bButtonLabel,
            activeHighlight = deckPalette.dpadArmActive,
            diameter = buttonDiameter,
            modifier = Modifier.offset(x = bOffsetX, y = bOffsetY),
        )

        // A button (upper-right, forest studio accent).
        val aOffsetX = side * 0.75f - buttonDiameter * 0.5f
        val aOffsetY = side * 0.28f - buttonDiameter * 0.5f
        StudioFaceButton(
            label = "A",
            pressed = aPressed,
            baseColor = deckPalette.aButtonBg,
            borderColor = deckPalette.aButtonBorder,
            labelColor = deckPalette.aButtonLabel,
            activeHighlight = deckPalette.dpadArmActive,
            diameter = buttonDiameter,
            modifier = Modifier.offset(x = aOffsetX, y = aOffsetY),
        )

        // Optional A+B center combo badge rendered cleanly in the diagonal gap (on top in Z-order)
        // with DeckPalette pill tokens for high contrast on both Dark Pine and Warm Cream.
        if (abComboEnabled) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(width = side * 0.22f, height = side * 0.14f)
                    .clip(CircleShape)
                    .background(if (comboActive) deckPalette.keyFacePressed else deckPalette.pillBg)
                    .border(
                        width = if (comboActive) 1.5.dp else 1.dp,
                        color = if (comboActive) deckPalette.dpadArmActive else deckPalette.pillBorder,
                        shape = CircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "A+B",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp, letterSpacing = 0.sp),
                    fontWeight = FontWeight.Bold,
                    color = if (comboActive) deckPalette.dpadArmActive else deckPalette.keyLabel,
                )
            }
        }
    }
}

private fun resolveActionBits(position: Offset, side: Float, abComboEnabled: Boolean): Int {
    if (side <= 0f) return 0
    val centerB = Offset(side * 0.25f, side * 0.72f)
    val centerA = Offset(side * 0.75f, side * 0.28f)
    val distA = (position - centerA).getDistance()
    val distB = (position - centerB).getDistance()
    if (abComboEnabled) {
        val mid = Offset(side * 0.50f, side * 0.50f)
        val distMid = (position - mid).getDistance()
        if (distMid <= side * 0.105f && distA >= side * 0.21f && distB >= side * 0.21f) {
            return InputMask.A or InputMask.B
        }
    }
    return if (distA <= distB) {
        InputMask.A
    } else {
        InputMask.B
    }
}

@Composable
private fun StudioFaceButton(
    label: String,
    pressed: Boolean,
    baseColor: Color,
    borderColor: Color,
    labelColor: Color,
    activeHighlight: Color,
    diameter: Dp,
    modifier: Modifier = Modifier,
) {
    val fillBrush = if (pressed) {
        Brush.verticalGradient(listOf(activeHighlight, baseColor))
    } else {
        Brush.verticalGradient(listOf(baseColor.copy(alpha = 0.96f), baseColor))
    }
    Box(
        modifier = modifier
            .size(diameter)
            .clip(CircleShape)
            .background(fillBrush)
            .border(
                width = if (pressed) 2.dp else 1.5.dp,
                color = if (pressed) activeHighlight else borderColor,
                shape = CircleShape,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = labelColor,
        )
    }
}

@Composable
private fun TactileShoulderButton(
    label: String,
    deckPalette: DeckPalette,
    enabled: Boolean,
    pressed: Boolean,
    onPressedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(10.dp)
    val bgColor = if (pressed) deckPalette.keyFacePressed else deckPalette.shoulderBg
    val borderColor = if (pressed) deckPalette.dpadArmActive else deckPalette.shoulderBorder

    Box(
        modifier = modifier
            .clip(shape)
            .background(bgColor)
            .border(width = if (pressed) 1.6.dp else 1.2.dp, color = borderColor, shape = shape)
            .pointerHold(enabled = enabled, onPressedChange = onPressedChange),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = if (pressed) deckPalette.dpadArmActive else deckPalette.keyLabel,
            maxLines = 1,
        )
    }
}

@Composable
private fun TactilePillButton(
    label: String,
    deckPalette: DeckPalette,
    enabled: Boolean,
    pressed: Boolean,
    onPressedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = CircleShape
    val bgColor = if (pressed) deckPalette.keyFacePressed else deckPalette.pillBg
    val borderColor = if (pressed) deckPalette.dpadArmActive else deckPalette.pillBorder

    Box(
        modifier = modifier
            .clip(shape)
            .background(bgColor)
            .border(width = if (pressed) 1.5.dp else 1.1.dp, color = borderColor, shape = shape)
            .pointerHold(enabled = enabled, onPressedChange = onPressedChange),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.8.sp),
            fontWeight = FontWeight.Bold,
            color = if (pressed) deckPalette.dpadArmActive else deckPalette.keyLabel.copy(alpha = 0.88f),
            maxLines = 1,
        )
    }
}

/**
 * Multi-touch-safe press/hold modifier tracking active [PointerId]s, consuming pointer events,
 * and unconditionally emitting `false` when disabled or disposed so keys can never stick.
 */
@Composable
private fun Modifier.pointerHold(
    enabled: Boolean,
    onPressedChange: (Boolean) -> Unit,
): Modifier {
    val latestOnChange by rememberUpdatedState(onPressedChange)
    return this.pointerInput(enabled) {
        if (!enabled) return@pointerInput
        val activePointers = mutableSetOf<PointerId>()
        var isHeld = false
        try {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent()
                    for (change in event.changes) {
                        change.consume()
                        if (change.pressed) {
                            activePointers.add(change.id)
                        } else {
                            activePointers.remove(change.id)
                        }
                    }
                    val nowHeld = activePointers.isNotEmpty()
                    if (nowHeld != isHeld) {
                        isHeld = nowHeld
                        latestOnChange(isHeld)
                    }
                }
            }
        } finally {
            activePointers.clear()
            if (isHeld) {
                latestOnChange(false)
            }
        }
    }
}
