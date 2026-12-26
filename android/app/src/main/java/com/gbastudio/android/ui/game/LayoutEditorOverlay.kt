package com.gbastudio.android.ui.game

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gbastudio.android.R
import com.gbastudio.android.ui.theme.MintPaper
import com.gbastudio.android.ui.theme.StageAccent
import com.gbastudio.android.ui.theme.StageBezel
import com.gbastudio.android.ui.theme.StageBezelBorder
import com.gbastudio.android.ui.theme.StageDeck
import com.gbastudio.android.ui.theme.StudioIcons
import kotlin.math.roundToInt

/**
 * Alignment guide canvas shown while the Layout Editor is active:
 * - Outlines the active LCD viewport and HUD dock safe zones.
 * - Draws a subtle snap grid when [snapToGrid] is enabled.
 * - Draws a vertical center mirror axis when [mirrorMode] is enabled.
 */
@Composable
fun LayoutEditorGuides(
    geometry: StageGeometry,
    snapToGrid: Boolean,
    mirrorMode: Boolean,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        if (snapToGrid) {
            val gridColor = StageAccent.copy(alpha = 0.12f)
            val steps = 20
            for (i in 1 until steps) {
                val x = w * (i / steps.toFloat())
                val y = h * (i / steps.toFloat())
                drawLine(gridColor, Offset(x, 0f), Offset(x, h), strokeWidth = 1f)
                drawLine(gridColor, Offset(0f, y), Offset(w, y), strokeWidth = 1f)
            }
        }

        if (mirrorMode) {
            drawLine(
                color = StageAccent.copy(alpha = 0.40f),
                start = Offset(w * 0.5f, 0f),
                end = Offset(w * 0.5f, h),
                strokeWidth = 1.5f,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f)),
            )
        }

        val dash = Stroke(
            width = 1.5f,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f)),
        )
        // Highlight HUD dock safe area so dragged controls avoid colliding with it.
        if (geometry.hudDock.width > 0f && geometry.hudDock.height > 0f) {
            val leftPx = geometry.hudDock.left.dp.toPx()
            val topPx = geometry.hudDock.top.dp.toPx()
            val widthPx = geometry.hudDock.width.dp.toPx()
            val heightPx = geometry.hudDock.height.dp.toPx()
            drawRect(
                color = Color(0xFFF1C487).copy(alpha = 0.38f),
                topLeft = Offset(leftPx, topPx),
                size = Size(widthPx, heightPx),
                style = dash,
            )
        }
    }
}

/**
 * Collapsible floating Layout Editor v2 capsule:
 * collapses to a compact 44dp pill so players can drag L/R/D-Pad/Action freely across the entire
 * screen in both portrait and landscape without any panel obstruction.
 */
@Composable
fun LayoutEditorOverlay(
    landscape: Boolean,
    layout: GameLayout,
    defaultOpacity: Float,
    snapToGrid: Boolean,
    mirrorMode: Boolean,
    onToggleSnap: () -> Unit,
    onToggleMirror: () -> Unit,
    onScreenScale: (Float) -> Unit,
    onPortraitBias: (Float) -> Unit,
    onControlScale: (Float) -> Unit,
    onOpacityOverride: (Float?) -> Unit,
    onReset: () -> Unit,
    onCancel: () -> Unit,
    onSave: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var collapsed by rememberSaveable { mutableStateOf(false) }

    if (collapsed) {
        Surface(
            modifier = modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            shape = CircleShape,
            color = StageBezel.copy(alpha = 0.94f),
            border = BorderStroke(1.dp, StageBezelBorder),
            tonalElevation = 6.dp,
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                TextButton(
                    onClick = { collapsed = false },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    Icon(StudioIcons.Expand, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(stringResource(R.string.layout_expand), style = MaterialTheme.typography.labelLarge)
                }
                Button(
                    onClick = onSave,
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                ) {
                    Text(stringResource(R.string.layout_save), style = MaterialTheme.typography.labelLarge)
                }
            }
        }
        return
    }

    val effectiveOpacity = layout.effectiveOpacity(defaultOpacity)
    val minScreenScale = GameLayout.minScreenScale(landscape)

    Surface(
        modifier = modifier
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .widthIn(max = 460.dp)
            .fillMaxWidth()
            .heightIn(max = if (landscape) 300.dp else 440.dp),
        shape = RoundedCornerShape(16.dp),
        color = StageBezel.copy(alpha = 0.94f),
        border = BorderStroke(1.dp, StageBezelBorder),
        contentColor = MintPaper,
        tonalElevation = 6.dp,
    ) {
        Column(
            modifier = Modifier
                .padding(horizontal = 14.dp, vertical = 10.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = stringResource(if (landscape) R.string.layout_landscape else R.string.layout_portrait),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = stringResource(R.string.layout_drag),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(8.dp))
                Surface(
                    onClick = { collapsed = true },
                    shape = RoundedCornerShape(10.dp),
                    color = StageDeck,
                    border = BorderStroke(1.dp, StageBezelBorder),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            StudioIcons.Collapse,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(15.dp),
                        )
                        Text(
                            text = stringResource(R.string.layout_collapse),
                            style = MaterialTheme.typography.labelMedium,
                            color = MintPaper,
                        )
                    }
                }
            }

            Spacer(Modifier.height(8.dp))

            // Editor assist toggles: Snap-to-grid + Mirror symmetry.
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                EditorAssistChip(
                    icon = StudioIcons.SnapGrid,
                    label = stringResource(R.string.layout_snap_grid),
                    active = snapToGrid,
                    onClick = onToggleSnap,
                    modifier = Modifier.weight(1f),
                )
                EditorAssistChip(
                    icon = StudioIcons.Mirror,
                    label = stringResource(R.string.layout_mirror),
                    active = mirrorMode,
                    onClick = onToggleMirror,
                    modifier = Modifier.weight(1f),
                )
            }

            Spacer(Modifier.height(6.dp))

            EditorSliderBlock(
                label = stringResource(R.string.layout_screen_size, (layout.screenScale * 100f).roundToInt()),
                value = layout.screenScale.coerceIn(minScreenScale, GameLayout.MAX_SCALE),
                range = minScreenScale..GameLayout.MAX_SCALE,
                onValueChange = onScreenScale,
            )

            if (!landscape) {
                EditorSliderBlock(
                    label = stringResource(
                        R.string.layout_screen_position,
                        (layout.portraitScreenBias * 100f).roundToInt(),
                    ),
                    value = layout.portraitScreenBias.coerceIn(0f, 1f),
                    range = 0f..1f,
                    onValueChange = onPortraitBias,
                )
            }

            EditorSliderBlock(
                label = stringResource(R.string.layout_control_scale, (layout.controlScale * 100f).roundToInt()),
                value = layout.controlScale.coerceIn(GameLayout.MIN_CONTROL_SCALE, GameLayout.MAX_CONTROL_SCALE),
                range = GameLayout.MIN_CONTROL_SCALE..GameLayout.MAX_CONTROL_SCALE,
                onValueChange = onControlScale,
            )

            EditorSliderBlock(
                label = if (layout.opacityOverride == null) {
                    stringResource(R.string.layout_opacity_default, (effectiveOpacity * 100f).roundToInt())
                } else {
                    stringResource(R.string.layout_control_opacity, (effectiveOpacity * 100f).roundToInt())
                },
                value = effectiveOpacity,
                range = GameLayout.MIN_OPACITY..GameLayout.MAX_OPACITY,
                onValueChange = { onOpacityOverride(it) },
                trailingAction = if (layout.opacityOverride != null) {
                    {
                        Surface(
                            onClick = { onOpacityOverride(null) },
                            shape = RoundedCornerShape(6.dp),
                            color = StageDeck,
                            border = BorderStroke(1.dp, StageBezelBorder),
                        ) {
                            Text(
                                text = stringResource(R.string.layout_use_default_opacity),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            )
                        }
                    }
                } else null,
            )

            Spacer(Modifier.height(4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(
                    onClick = onReset,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    Icon(StudioIcons.Reset, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.layout_reset))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(onClick = onCancel) {
                        Text(stringResource(R.string.action_cancel))
                    }
                    Button(
                        onClick = onSave,
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                    ) {
                        Text(stringResource(R.string.layout_save), fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
private fun EditorAssistChip(
    icon: ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = if (active) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f) else StageDeck,
        border = BorderStroke(
            1.dp,
            if (active) MaterialTheme.colorScheme.primary.copy(alpha = 0.72f) else StageBezelBorder,
        ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(15.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (active) MaterialTheme.colorScheme.primary else MintPaper.copy(alpha = 0.85f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun EditorSliderBlock(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    trailingAction: (@Composable () -> Unit)? = null,
) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 1.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MintPaper.copy(alpha = 0.90f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            trailingAction?.invoke()
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = range,
            modifier = Modifier.fillMaxWidth().height(30.dp),
        )
    }
}
