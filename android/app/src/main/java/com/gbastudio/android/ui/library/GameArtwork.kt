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
 * Cover art for a ROM.
 *
 * The library only ever holds raw cartridge dumps, so there is no box art to
 * show. Instead each cartridge gets art derived from its SHA-256: the same file
 * always produces the same gradient and the same pixel motif. That turns a list
 * of file names into something that reads like a shelf.
 */
@Composable
fun GameArtwork(
    sha256: String,
    modifier: Modifier = Modifier,
    corner: Int = 14,
) {
    val art = remember(sha256) { artFor(sha256) }
    Box(
        modifier
            .clip(RoundedCornerShape(corner.dp))
            .background(Brush.linearGradient(art.background)),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            drawMotif(art.seed, art.ink, art.accent)
            drawRect(
                Brush.verticalGradient(
                    listOf(Color.White.copy(alpha = 0.14f), Color.Transparent),
                ),
            )
        }
    }
}

private class Art(val seed: Long, val background: List<Color>, val ink: Color, val accent: Color)

private fun artFor(sha256: String): Art {
    var seed = 0x9E3779B97F4A7C15uL.toLong()
    for (i in 0 until minOf(16, sha256.length)) {
        seed = seed * 31 + sha256[i].code
    }
    val hue = ((seed ushr 7) % 360L).toFloat()
    val shift = (((seed ushr 17) % 40L) - 20L).toFloat()
    val top = Color.hsl(hue, 0.58f, 0.34f)
    val bottom = Color.hsl((hue + shift + 360f) % 360f, 0.66f, 0.20f)
    return Art(
        seed = seed,
        background = listOf(top, bottom),
        ink = Color.White.copy(alpha = 0.16f),
        accent = Color.White.copy(alpha = 0.30f),
    )
}

private fun DrawScope.drawMotif(seed: Long, ink: Color, accent: Color) {
    val w = size.width
    val h = size.height
    when ((seed ushr 3) % 4L) {
        0L -> {
            // A grid of lit pixels, like a sprite sheet.
            val cell = minOf(w, h) / 6f
            for (col in 0 until 3) {
                for (row in 0 until 4) {
                    if ((seed ushr (col * 4 + row)) and 1L == 0L) continue
                    drawRect(
                        color = if ((col + row) % 2 == 0) ink else accent,
                        topLeft = Offset(
                            x = w * 0.16f + col * cell * 1.15f,
                            y = h * 0.16f + row * cell * 1.15f,
                        ),
                        size = Size(cell * 0.78f, cell * 0.78f),
                    )
                }
            }
        }

        1L -> {
            // Diagonal bands, clipped by the tile.
            rotate(-26f, Offset(w / 2f, h / 2f)) {
                var x = -w
                var index = 0
                while (x < w * 2f) {
                    drawRect(
                        color = if (index % 2 == 0) ink else accent,
                        topLeft = Offset(x, -h),
                        size = Size(w / 6f, h * 3f),
                    )
                    x += w / 3f
                    index++
                }
            }
        }

        2L -> {
            // Concentric rings.
            for (ring in 3 downTo 1) {
                drawCircle(
                    color = if (ring % 2 == 0) accent else ink,
                    radius = minOf(w, h) * 0.13f * ring,
                    center = Offset(w / 2f, h / 2f),
                    style = Stroke(width = minOf(w, h) * 0.045f),
                )
            }
        }

        else -> {
            // Forward chevrons.
            val step = w / 5f
            val stroke = minOf(w, h) * 0.055f
            for (i in 0 until 3) {
                val x = w * 0.22f + i * step * 0.9f
                val mid = Offset(x + step * 0.55f, h * 0.5f)
                drawLine(
                    color = if (i % 2 == 0) accent else ink,
                    start = Offset(x, h * 0.26f),
                    end = mid,
                    strokeWidth = stroke,
                    cap = StrokeCap.Round,
                )
                drawLine(
                    color = if (i % 2 == 0) accent else ink,
                    start = mid,
                    end = Offset(x, h * 0.74f),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round,
                )
            }
        }
    }
}
