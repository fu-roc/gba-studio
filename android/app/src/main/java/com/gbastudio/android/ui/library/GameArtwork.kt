package com.gbastudio.android.ui.library

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gbastudio.android.ui.theme.StudioIcons
import com.gbastudio.android.ui.theme.StudioTheme

/**
 * Disciplined cartridge plate artwork aligned with GBA Studio Desktop's
 * botanical platform triad (GBA Sage, GB Warm Ochre, GBC Terracotta).
 *
 * Keeps a calm, unified shelf identity while giving each ROM a deterministic
 * geometric pattern within its platform hue family and a crisp title monogram.
 */
@Composable
fun GameArtwork(
    sha256: String,
    modifier: Modifier = Modifier,
    title: String = "",
    corner: Int = 12,
    platform: String = "GBA",
) {
    val (container, onContainer) = StudioTheme.colors.platformColors(platform)
    val seed = remember(sha256) { artworkSeed(sha256) }
    val monogram = remember(title) { titleMonogram(title) }
    val shape = RoundedCornerShape(corner.dp)

    Box(
        modifier = modifier
            .clip(shape)
            .background(container),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            if (size.width < 1f || size.height < 1f) return@Canvas
            val w = size.width
            val h = size.height

            // Soft tonal depth strictly inside the platform's own color family.
            drawRect(
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color.Transparent,
                        onContainer.copy(alpha = 0.09f),
                    ),
                    start = Offset(0f, 0f),
                    end = Offset(w, h),
                ),
            )

            // Molded cartridge top grip ridges echoing physical GBA/GB shells.
            val ridgeBand = (h * 0.16f).coerceIn(10f, 18f)
            val padX = (w * 0.07f).coerceIn(6f, 14f)
            val ridgeStroke = (h * 0.016f).coerceIn(1.2f, 2.2f)
            drawLine(
                color = onContainer.copy(alpha = 0.18f),
                start = Offset(padX, ridgeBand * 0.40f),
                end = Offset(w - padX * 1.4f, ridgeBand * 0.40f),
                strokeWidth = ridgeStroke,
                cap = StrokeCap.Round,
            )
            drawLine(
                color = onContainer.copy(alpha = 0.11f),
                start = Offset(padX, ridgeBand * 0.72f),
                end = Offset(w - padX * 1.4f, ridgeBand * 0.72f),
                strokeWidth = ridgeStroke,
                cap = StrokeCap.Round,
            )

            // Subtle deterministic micro-motif restricted to the platform ink tone.
            val areaTop = ridgeBand
            val areaHeight = (h - ridgeBand).coerceAtLeast(1f)
            drawBotanicalMotif(
                seed = seed,
                origin = Offset(0f, areaTop),
                area = Size(w, areaHeight),
                tintSoft = onContainer.copy(alpha = 0.065f),
                tintMid = onContainer.copy(alpha = 0.115f),
            )

            // Subtle recessed inner label hairline.
            val inset = (minOf(w, h) * 0.06f).coerceIn(4f, 8f)
            drawRoundRect(
                color = onContainer.copy(alpha = 0.12f),
                topLeft = Offset(inset, ridgeBand + inset * 0.4f),
                size = Size((w - inset * 2f).coerceAtLeast(1f), (h - ridgeBand - inset * 1.4f).coerceAtLeast(1f)),
                cornerRadius = CornerRadius(8f, 8f),
                style = Stroke(width = 1.2f),
            )
        }

        // Clean centered monogram / cartridge emblem.
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = onContainer.copy(alpha = 0.10f),
            border = BorderStroke(1.dp, onContainer.copy(alpha = 0.22f)),
            modifier = Modifier.padding(top = 6.dp),
        ) {
            Box(
                modifier = Modifier.size(width = 50.dp, height = 38.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (monogram != null) {
                    Text(
                        text = monogram,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.3).sp,
                        ),
                        color = onContainer,
                        maxLines = 1,
                    )
                } else {
                    Icon(
                        imageVector = StudioIcons.Cartridge,
                        contentDescription = null,
                        tint = onContainer,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }
    }
}

/**
 * Compact 48dp cartridge badge mirroring desktop `.cartridge-icon` for list rows
 * and action sheet headers.
 */
@Composable
fun CompactCartridgeIcon(
    sha256: String,
    title: String,
    platform: String,
    modifier: Modifier = Modifier,
) {
    val (container, onContainer) = StudioTheme.colors.platformColors(platform)
    val monogram = remember(title, sha256) { titleMonogram(title) }
    Surface(
        modifier = modifier.size(48.dp),
        shape = RoundedCornerShape(10.dp),
        color = container,
        border = BorderStroke(1.dp, onContainer.copy(alpha = 0.18f)),
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (monogram != null) {
                Text(
                    text = monogram,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.2).sp,
                    ),
                    color = onContainer,
                    maxLines = 1,
                )
            } else {
                Icon(
                    imageVector = StudioIcons.Cartridge,
                    contentDescription = null,
                    tint = onContainer,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}

internal fun titleMonogram(rawTitle: String): String? {
    val clean = cleanGameTitle(rawTitle).trim()
    if (clean.isEmpty()) return null
    val firstChar = clean.firstOrNull { it.isLetterOrDigit() } ?: return null
    // Single CJK / ideograph reads cleanly as a bold studio stamp.
    if (firstChar.code > 0x024F) return firstChar.toString()

    val words = clean.split(Regex("[\\s_\\-.:()\\[\\]]+"))
        .mapNotNull { token -> token.firstOrNull { it.isLetterOrDigit() } }
    if (words.size >= 2) {
        return "${words[0].uppercaseChar()}${words[1].uppercaseChar()}"
    }
    val letters = clean.filter { it.isLetterOrDigit() }
    return when {
        letters.length >= 2 -> "${letters[0].uppercaseChar()}${letters[1].uppercaseChar()}"
        letters.length == 1 -> letters[0].uppercaseChar().toString()
        else -> null
    }
}

private fun artworkSeed(sha256: String): Long {
    var seed = 0x9E3779B97F4A7C15uL.toLong()
    for (i in 0 until minOf(16, sha256.length)) {
        seed = seed * 31L + sha256[i].code
    }
    return seed
}

private fun DrawScope.drawBotanicalMotif(
    seed: Long,
    origin: Offset,
    area: Size,
    tintSoft: Color,
    tintMid: Color,
) {
    val w = area.width
    val h = area.height
    val ox = origin.x
    val oy = origin.y
    when ((seed ushr 3) % 4L) {
        0L -> {
            // Subtle pixel dot matrix in upper-right quadrant.
            val step = (minOf(w, h) / 6.2f).coerceAtLeast(6f)
            for (col in 0 until 5) {
                for (row in 0 until 4) {
                    if (((seed ushr (col * 4 + row)) and 1L) == 0L) continue
                    drawRoundRect(
                        color = if ((col + row) % 2 == 0) tintSoft else tintMid,
                        topLeft = Offset(
                            x = ox + w * 0.56f + col * step * 0.85f,
                            y = oy + h * 0.14f + row * step * 0.85f,
                        ),
                        size = Size(step * 0.48f, step * 0.48f),
                        cornerRadius = CornerRadius(step * 0.14f, step * 0.14f),
                    )
                }
            }
        }

        1L -> {
            // Calm diagonal studio pinstripes.
            rotate(-24f, Offset(ox + w * 0.5f, oy + h * 0.5f)) {
                var x = ox - w * 0.25f
                var idx = 0
                val spacing = (w / 6.5f).coerceAtLeast(12f)
                while (x < ox + w * 1.35f) {
                    drawRect(
                        color = if (idx % 2 == 0) tintSoft else tintMid,
                        topLeft = Offset(x, oy - h * 0.35f),
                        size = Size(spacing * 0.26f, h * 1.7f),
                    )
                    x += spacing
                    idx++
                }
            }
        }

        2L -> {
            // Concentric botanical radar rings anchored at right edge.
            val center = Offset(ox + w * 0.82f, oy + h * 0.62f)
            val baseR = minOf(w, h) * 0.22f
            for (ring in 1..3) {
                drawCircle(
                    color = if (ring % 2 == 0) tintMid else tintSoft,
                    radius = baseR * ring,
                    center = center,
                    style = Stroke(width = (minOf(w, h) * 0.032f).coerceAtLeast(1.5f)),
                )
            }
        }

        else -> {
            // Clean forward speed chevrons along right edge.
            val step = (w / 7f).coerceAtLeast(10f)
            val stroke = (minOf(w, h) * 0.045f).coerceAtLeast(2f)
            for (i in 0 until 3) {
                val x = ox + w * 0.60f + i * step * 0.72f
                val mid = Offset(x + step * 0.42f, oy + h * 0.50f)
                val color = if (i == 1) tintMid else tintSoft
                drawLine(color, Offset(x, oy + h * 0.22f), mid, stroke, StrokeCap.Round)
                drawLine(color, mid, Offset(x, oy + h * 0.78f), stroke, StrokeCap.Round)
            }
        }
    }
}
