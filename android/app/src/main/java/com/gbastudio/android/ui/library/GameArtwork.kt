package com.gbastudio.android.ui.library

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp

/**
 * Stylized cartridge label art derived deterministically from a ROM's SHA-256.
 *
 * Each ROM keeps a consistent colour pair and retro geometric motif inside a
 * subtle cartridge frame (top grip ridges, recessed label border, soft sheen)
 * so the library reads like a physical cartridge collection rather than raw
 * file names.
 */
@Composable
fun GameArtwork(
    sha256: String,
    modifier: Modifier = Modifier,
    corner: Int = 14,
    platform: String = "GBA",
) {
    val art = remember(sha256, platform) { artFor(sha256, platform) }
    Box(
        modifier
            .clip(RoundedCornerShape(corner.dp))
            .background(art.shell),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val padX = (w * 0.055f).coerceIn(4f, 10f)
            val topRidgeBand = (h * 0.13f).coerceIn(8f, 16f)
            val padBottom = (h * 0.06f).coerceIn(4f, 10f)

            // Cartridge shell top grip grooves.
            val grooveY1 = topRidgeBand * 0.34f
            val grooveY2 = topRidgeBand * 0.66f
            val grooveStroke = (h * 0.018f).coerceIn(1.5f, 2.8f)
            drawLine(
                color = Color.White.copy(alpha = 0.14f),
                start = Offset(padX * 1.4f, grooveY1),
                end = Offset(w - padX * 1.4f, grooveY1),
                strokeWidth = grooveStroke,
                cap = StrokeCap.Round,
            )
            drawLine(
                color = Color.Black.copy(alpha = 0.24f),
                start = Offset(padX * 1.4f, grooveY2),
                end = Offset(w - padX * 1.4f, grooveY2),
                strokeWidth = grooveStroke,
                cap = StrokeCap.Round,
            )

            // Recessed cartridge sticker label.
            val labelLeft = padX
            val labelTop = topRidgeBand
            val labelWidth = (w - padX * 2f).coerceAtLeast(1f)
            val labelHeight = (h - topRidgeBand - padBottom).coerceAtLeast(1f)
            val labelRadius = CornerRadius(minOf(labelWidth, labelHeight) * 0.12f)

            drawRoundRect(
                brush = Brush.linearGradient(
                    colors = art.background,
                    start = Offset(labelLeft, labelTop),
                    end = Offset(labelLeft + labelWidth, labelTop + labelHeight),
                ),
                topLeft = Offset(labelLeft, labelTop),
                size = Size(labelWidth, labelHeight),
                cornerRadius = labelRadius,
            )

            // Geometric motif inside label bounds.
            drawMotif(
                seed = art.seed,
                origin = Offset(labelLeft, labelTop),
                area = Size(labelWidth, labelHeight),
                ink = art.ink,
                accent = art.accent,
            )

            // Soft diagonal gloss across the sticker.
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.18f),
                        Color.Transparent,
                        Color.Black.copy(alpha = 0.22f),
                    ),
                    startY = labelTop,
                    endY = labelTop + labelHeight,
                ),
                topLeft = Offset(labelLeft, labelTop),
                size = Size(labelWidth, labelHeight),
                cornerRadius = labelRadius,
            )

            // Inner label bezel highlight.
            drawRoundRect(
                color = Color.White.copy(alpha = 0.16f),
                topLeft = Offset(labelLeft, labelTop),
                size = Size(labelWidth, labelHeight),
                cornerRadius = labelRadius,
                style = Stroke(width = 1.2f),
            )
        }
    }
}

private class Art(
    val seed: Long,
    val shell: Color,
    val background: List<Color>,
    val ink: Color,
    val accent: Color,
)

private fun artFor(sha256: String, platform: String): Art {
    var seed = 0x9E3779B97F4A7C15uL.toLong()
    for (i in 0 until minOf(16, sha256.length)) {
        seed = seed * 31 + sha256[i].code
    }
    val hue = ((seed ushr 7) % 360L).toFloat()
    val shift = (((seed ushr 17) % 44L) - 22L).toFloat()
    val top = Color.hsl(hue, 0.50f, 0.36f)
    val bottom = Color.hsl((hue + shift + 360f) % 360f, 0.58f, 0.21f)
    val shell = when (platform.uppercase()) {
        "GB" -> Color(0xFF474B45)
        "GBC" -> Color(0xFF2D3F47)
        else -> Color(0xFF2C3531)
    }
    return Art(
        seed = seed,
        shell = shell,
        background = listOf(top, bottom),
        ink = Color.White.copy(alpha = 0.14f),
        accent = Color.White.copy(alpha = 0.28f),
    )
}

private fun DrawScope.drawMotif(
    seed: Long,
    origin: Offset,
    area: Size,
    ink: Color,
    accent: Color,
) {
    val w = area.width
    val h = area.height
    val ox = origin.x
    val oy = origin.y
    when ((seed ushr 3) % 4L) {
        0L -> {
            // Retro pixel sprite grid.
            val cell = minOf(w, h) / 5.5f
            for (col in 0 until 4) {
                for (row in 0 until 3) {
                    if ((seed ushr (col * 3 + row)) and 1L == 0L) continue
                    drawRoundRect(
                        color = if ((col + row) % 2 == 0) ink else accent,
                        topLeft = Offset(
                            x = ox + w * 0.12f + col * cell * 1.15f,
                            y = oy + h * 0.18f + row * cell * 1.15f,
                        ),
                        size = Size(cell * 0.78f, cell * 0.78f),
                        cornerRadius = CornerRadius(cell * 0.16f),
                    )
                }
            }
        }

        1L -> {
            // Retro racing diagonal stripes.
            val cx = ox + w / 2f
            val cy = oy + h / 2f
            rotate(-24f, Offset(cx, cy)) {
                var x = ox - w * 0.3f
                var index = 0
                while (x < ox + w * 1.4f) {
                    drawRect(
                        color = if (index % 2 == 0) ink else accent,
                        topLeft = Offset(x, oy - h * 0.4f),
                        size = Size(w / 7f, h * 1.8f),
                    )
                    x += w / 3.4f
                    index++
                }
            }
        }

        2L -> {
            // Concentric radar / wave rings.
            val center = Offset(ox + w * 0.68f, oy + h * 0.52f)
            for (ring in 3 downTo 1) {
                drawCircle(
                    color = if (ring % 2 == 0) accent else ink,
                    radius = minOf(w, h) * 0.17f * ring,
                    center = center,
                    style = Stroke(width = minOf(w, h) * 0.05f),
                )
            }
        }

        else -> {
            // Forward speed chevrons.
            val step = w / 5.2f
            val stroke = minOf(w, h) * 0.065f
            for (i in 0 until 3) {
                val x = ox + w * 0.24f + i * step * 0.85f
                val mid = Offset(x + step * 0.5f, oy + h * 0.5f)
                drawLine(
                    color = if (i % 2 == 0) accent else ink,
                    start = Offset(x, oy + h * 0.24f),
                    end = mid,
                    strokeWidth = stroke,
                    cap = StrokeCap.Round,
                )
                drawLine(
                    color = if (i % 2 == 0) accent else ink,
                    start = mid,
                    end = Offset(x, oy + h * 0.76f),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round,
                )
            }
        }
    }
}
