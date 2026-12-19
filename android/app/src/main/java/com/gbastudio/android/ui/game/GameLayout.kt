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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

internal enum class TouchControl { DIRECTIONS, FACE, SELECT, START, L, R }

internal data class GameLayout(
    val screenScale: Float = 1f,
    val controlScale: Float = 1f,
    val controlOpacity: Float = DEFAULT_OPACITY,
    val positions: Map<TouchControl, Offset> = emptyMap(),
) {
    companion object {
        const val MIN_SCALE = 0.5f
        const val MIN_CONTROL_SCALE = 0.8f
        const val MAX_CONTROL_SCALE = 1.2f
        const val MIN_OPACITY = 0.30f
        const val DEFAULT_OPACITY = 0.88f
    }
}

private fun orientationKey(landscape: Boolean) = if (landscape) "landscape" else "portrait"

internal fun SharedPreferences.readGameLayout(
    landscape: Boolean,
    defaultOpacity: Float = GameLayout.DEFAULT_OPACITY,
): GameLayout {
    val prefix = orientationKey(landscape)
    val scale = getFloat("$prefix.picture", 1f)
        .takeIf { it.isFinite() }?.coerceIn(GameLayout.MIN_SCALE, 1f) ?: 1f
    val controlScale = getFloat("$prefix.control_scale", 1f)
        .takeIf { it.isFinite() }
        ?.coerceIn(GameLayout.MIN_CONTROL_SCALE, GameLayout.MAX_CONTROL_SCALE) ?: 1f
    val controlOpacity = getFloat("$prefix.control_opacity", defaultOpacity)
        .takeIf { it.isFinite() }
        ?.coerceIn(GameLayout.MIN_OPACITY, 1f) ?: defaultOpacity.coerceIn(GameLayout.MIN_OPACITY, 1f)
    val positions = buildMap {
        for (control in TouchControl.entries) {
            val key = "$prefix.${control.name}"
            val x = getFloat("$key.x", -1f)
            val y = getFloat("$key.y", -1f)
            if (x in 0f..1f && y in 0f..1f) put(control, Offset(x, y))
        }
    }
    return GameLayout(scale, controlScale, controlOpacity, positions)
}

internal fun SharedPreferences.writeGameLayout(landscape: Boolean, layout: GameLayout) {
    val prefix = orientationKey(landscape)
    edit().apply {
        putFloat("$prefix.picture", layout.screenScale)
        putFloat("$prefix.control_scale", layout.controlScale)
        putFloat("$prefix.control_opacity", layout.controlOpacity)
        for (control in TouchControl.entries) {
            val key = "$prefix.${control.name}"
            val position = layout.positions[control]
            if (position == null) {
                remove("$key.x")
                remove("$key.y")
            } else {
                putFloat("$key.x", position.x)
                putFloat("$key.y", position.y)
            }
        }
    }.apply()
}

/** Positions the visible control and its touch area as one unit. */
@Composable
internal fun PlacedControl(
    viewportWidth: Dp,
    viewportHeight: Dp,
    width: Dp,
    height: Dp,
    defaultX: Dp,
    defaultY: Dp,
    position: Offset?,
    editing: Boolean,
    onMove: (Offset) -> Unit,
    content: @Composable () -> Unit,
) {
    val travelX = (viewportWidth - width).coerceAtLeast(0.dp)
    val travelY = (viewportHeight - height).coerceAtLeast(0.dp)
    val x = position?.let { travelX * it.x } ?: defaultX.coerceIn(0.dp, travelX)
    val y = position?.let { travelY * it.y } ?: defaultY.coerceIn(0.dp, travelY)
    val latestPosition by rememberUpdatedState(position)
    val latestMove by rememberUpdatedState(onMove)
    val drag = if (editing) {
        Modifier
            .border(
                width = 1.5.dp,
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.72f),
                shape = RoundedCornerShape(14.dp),
            )
            .pointerInput(travelX, travelY, defaultX, defaultY) {
                var current = Offset.Zero
                val availableX = travelX.toPx()
                val availableY = travelY.toPx()
                detectDragGestures(
                    onDragStart = {
                        current = latestPosition ?: Offset(
                            if (availableX > 0f) (defaultX.toPx() / availableX).coerceIn(0f, 1f) else 0f,
                            if (availableY > 0f) (defaultY.toPx() / availableY).coerceIn(0f, 1f) else 0f,
                        )
                    },
                ) { change, amount ->
                    change.consume()
                    current = Offset(
                        if (availableX > 0f) (current.x + amount.x / availableX).coerceIn(0f, 1f) else current.x,
                        if (availableY > 0f) (current.y + amount.y / availableY).coerceIn(0f, 1f) else current.y,
                    )
                    latestMove(current)
                }
            }
    } else Modifier
    Box(
        Modifier
            .offset { IntOffset(x.toPx().roundToInt(), y.toPx().roundToInt()) }
            .size(width, height)
            .then(drag),
    ) { content() }
}
