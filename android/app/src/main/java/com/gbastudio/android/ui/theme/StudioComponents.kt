package com.gbastudio.android.ui.theme

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * GBA Studio brand badge mirroring desktop `.brand .logo` (`#315A45` rounded square
 * with the minimalist pocket console face in `#F8FBF4`).
 */
@Composable
fun StudioBrandBadge(
    modifier: Modifier = Modifier,
    size: Dp = 34.dp,
) {
    val colors = StudioTheme.colors
    val corner = (size * 0.29f).coerceIn(8.dp, 14.dp)
    Surface(
        modifier = modifier.size(size),
        shape = RoundedCornerShape(corner),
        color = colors.brandBadgeBg,
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Icon(
                imageVector = StudioIcons.BrandMark,
                contentDescription = null,
                tint = colors.brandBadgeFg,
                modifier = Modifier.size(size * 0.60f),
            )
        }
    }
}

/**
 * Cohesive platform pill using desktop's GBA Sage / GB Warm Ochre / GBC Terracotta triad.
 */
@Composable
fun PlatformBadge(
    platform: String,
    modifier: Modifier = Modifier,
) {
    val normalized = platform.trim().uppercase().ifEmpty { "GBA" }
    val (container, onContainer) = StudioTheme.colors.platformColors(normalized)
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(6.dp),
        color = container,
        border = BorderStroke(1.dp, onContainer.copy(alpha = 0.18f)),
    ) {
        Text(
            text = normalized,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = onContainer,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
        )
    }
}

/**
 * Flat-first architectural surface card with a crisp 1dp structural border matching
 * desktop `.rom-card` and `.group` styling.
 */
@Composable
fun StudioSurfaceCard(
    modifier: Modifier = Modifier,
    shape: Shape = MaterialTheme.shapes.medium,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    borderColor: Color = StudioTheme.colors.borderSubtle,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier,
        shape = shape,
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
        tonalElevation = 0.dp,
    ) {
        Column(content = content)
    }
}

/** Clickable overload of [StudioSurfaceCard]. */
@Composable
fun StudioSurfaceCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = MaterialTheme.shapes.medium,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    borderColor: Color = StudioTheme.colors.borderSubtle,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier,
        shape = shape,
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
        tonalElevation = 0.dp,
    ) {
        Column(content = content)
    }
}

/** Editorial section heading with optional count pill and trailing controls. */
@Composable
fun StudioSectionLabel(
    text: String,
    modifier: Modifier = Modifier,
    count: Int? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val colors = StudioTheme.colors
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = text,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
            )
            if (count != null) {
                Spacer(Modifier.width(8.dp))
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = colors.mutedSurface,
                    border = BorderStroke(1.dp, colors.borderSubtle),
                ) {
                    Text(
                        text = count.toString(),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                    )
                }
            }
        }
        trailing?.invoke()
    }
}

/** Subtle 1dp structural divider matching desktop `--border`. */
@Composable
fun StudioHairlineDivider(modifier: Modifier = Modifier) {
    HorizontalDivider(
        modifier = modifier,
        thickness = 1.dp,
        color = StudioTheme.colors.borderSubtle,
    )
}

/**
 * Vector Canvas illustration faithfully echoing desktop `handheld-library.webp`:
 * matte warm-sand handheld shell, deep forest-moss controls, burnt-terracotta
 * accent button, dark-forest cartridge with gold pins, and pixel sunset LCD.
 */
@Composable
fun StudioHandheldArtwork(
    modifier: Modifier = Modifier,
    darkTheme: Boolean = false,
) {
    Canvas(modifier = modifier) {
        if (size.width < 1f || size.height < 1f) return@Canvas
        // Fit a clean 1.72:1 artboard inside the available canvas bounds.
        val targetAspect = 1.72f
        val artW: Float
        val artH: Float
        if (size.width / size.height.coerceAtLeast(1f) > targetAspect) {
            artH = size.height
            artW = artH * targetAspect
        } else {
            artW = size.width
            artH = artW / targetAspect
        }
        val ox = (size.width - artW) / 2f
        val oy = (size.height - artH) / 2f

        val shellTop = if (darkTheme) Color(0xFFE1DAC8) else Color(0xFFECE7DA)
        val shellBottom = if (darkTheme) Color(0xFFCBC2AE) else Color(0xFFDAD2BF)
        val shellRim = if (darkTheme) Color(0xFF9F9682) else Color(0xFFC2B9A5)
        val forestBtn = Color(0xFF365B46)
        val forestBtnShadow = Color(0xFF213C2E)
        val terracottaBtn = Terracotta
        val terracottaShadow = Color(0xFF9D4E23)
        val lcdFrame = Color(0xFF151E19)
        val cartBody = Color(0xFF264035)
        val cartEdge = Color(0xFF1A2E25)
        val goldPin = Color(0xFFD1AC5B)

        // Handheld body rectangle inside the artboard (leave room at bottom-right for cartridge).
        val bodyW = artW * 0.86f
        val bodyH = artH * 0.72f
        val bodyX = ox + artW * 0.04f
        val bodyY = oy + artH * 0.11f
        val bodyCorner = CornerRadius(bodyH * 0.28f, bodyH * 0.28f)

        // Soft ambient drop shadow beneath the console.
        drawOval(
            color = Color.Black.copy(alpha = if (darkTheme) 0.36f else 0.13f),
            topLeft = Offset(bodyX + bodyW * 0.04f, bodyY + bodyH * 0.86f),
            size = Size(bodyW * 0.92f, bodyH * 0.24f),
        )

        // Top L and R shoulder bumpers peeking cleanly above the shell.
        val shoulderW = bodyW * 0.12f
        val shoulderH = bodyH * 0.11f
        val shoulderCorner = CornerRadius(shoulderH * 0.45f, shoulderH * 0.45f)
        drawRoundRect(
            color = forestBtn,
            topLeft = Offset(bodyX + bodyW * 0.09f, bodyY - shoulderH * 0.48f),
            size = Size(shoulderW, shoulderH),
            cornerRadius = shoulderCorner,
        )
        drawRoundRect(
            color = forestBtn,
            topLeft = Offset(bodyX + bodyW * 0.79f, bodyY - shoulderH * 0.48f),
            size = Size(shoulderW, shoulderH),
            cornerRadius = shoulderCorner,
        )

        // Warm sand-cream shell body.
        drawRoundRect(
            brush = Brush.verticalGradient(
                colors = listOf(shellTop, shellBottom),
                startY = bodyY,
                endY = bodyY + bodyH,
            ),
            topLeft = Offset(bodyX, bodyY),
            size = Size(bodyW, bodyH),
            cornerRadius = bodyCorner,
        )
        // Subtle chamfer highlight along top edge + tactile shell outline.
        drawRoundRect(
            color = Color.White.copy(alpha = if (darkTheme) 0.22f else 0.48f),
            topLeft = Offset(bodyX + 1.5f, bodyY + 1.5f),
            size = Size(bodyW - 3f, bodyH - 3f),
            cornerRadius = bodyCorner,
            style = Stroke(width = (artH * 0.012f).coerceAtLeast(1f)),
        )
        drawRoundRect(
            color = shellRim,
            topLeft = Offset(bodyX, bodyY),
            size = Size(bodyW, bodyH),
            cornerRadius = bodyCorner,
            style = Stroke(width = (artH * 0.012f).coerceAtLeast(1f)),
        )

        // Center recessed obsidian-pine LCD screen.
        val screenW = bodyW * 0.46f
        val screenH = bodyH * 0.68f
        val screenX = bodyX + (bodyW - screenW) * 0.48f
        val screenY = bodyY + (bodyH - screenH) * 0.50f
        val screenCorner = CornerRadius(screenH * 0.11f, screenH * 0.11f)
        drawRoundRect(
            color = lcdFrame,
            topLeft = Offset(screenX, screenY),
            size = Size(screenW, screenH),
            cornerRadius = screenCorner,
        )

        // Pixel-art sunset over water inside the LCD viewport.
        val inset = screenH * 0.08f
        val px = screenX + inset
        val py = screenY + inset
        val pw = screenW - inset * 2f
        val ph = screenH - inset * 2f
        clipRect(left = px, top = py, right = px + pw, bottom = py + ph) {
            // Sky gradient
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color(0xFF1A2822), Color(0xFF26382E), Color(0xFF1A2A22)),
                    startY = py,
                    endY = py + ph,
                ),
                topLeft = Offset(px, py),
                size = Size(pw, ph),
            )
            val u = (pw / 16f).coerceAtLeast(1.5f)
            val horizonY = py + ph * 0.62f

            // Pixel clouds
            drawRect(Color(0xFF7D6352), Offset(px + u * 2.2f, py + ph * 0.27f), Size(u * 3.0f, u * 0.65f))
            drawRect(Color(0xFF9F7A5A), Offset(px + u * 3.0f, py + ph * 0.21f), Size(u * 1.6f, u * 0.65f))
            drawRect(Color(0xFF7D6352), Offset(px + u * 10.8f, py + ph * 0.23f), Size(u * 2.8f, u * 0.6f))

            // Stepped pixel sun
            drawRect(Color(0xFFE79E49), Offset(px + pw * 0.5f - u * 1.9f, horizonY - u * 1.6f), Size(u * 3.8f, u * 1.6f))
            drawRect(Color(0xFFF4C873), Offset(px + pw * 0.5f - u * 1.2f, horizonY - u * 2.2f), Size(u * 2.4f, u * 2.2f))

            // Pixel treeline silhouettes along the horizon
            drawRect(Color(0xFF2B4B39), Offset(px, horizonY - u * 0.7f), Size(pw * 0.34f, u * 0.8f))
            drawRect(Color(0xFF39614B), Offset(px + pw * 0.16f, horizonY - u * 1.25f), Size(u * 2.2f, u * 0.65f))
            drawRect(Color(0xFF2B4B39), Offset(px + pw * 0.67f, horizonY - u * 0.7f), Size(pw * 0.33f, u * 0.8f))
            drawRect(Color(0xFF39614B), Offset(px + pw * 0.72f, horizonY - u * 1.25f), Size(u * 2.1f, u * 0.65f))

            // Water surface
            drawRect(Color(0xFF16241E), Offset(px, horizonY), Size(pw, py + ph - horizonY))

            // Shimmering sunset water reflections
            val shimmer = listOf(
                Triple(0.08f, 3.4f, Color(0xFFF2BC66)),
                Triple(0.20f, 2.3f, Color(0xFFE09545)),
                Triple(0.32f, 1.5f, Color(0xFFC27938)),
                Triple(0.45f, 0.9f, Color(0xFF8C5B32)),
            )
            for ((dyFrac, widthUnits, color) in shimmer) {
                val rw = u * widthUnits
                drawRect(
                    color = color,
                    topLeft = Offset(px + (pw - rw) * 0.5f, horizonY + ph * dyFrac),
                    size = Size(rw, (u * 0.45f).coerceAtLeast(1.2f)),
                )
            }

            // Subtle diagonal glass highlight across upper-right LCD corner.
            val gloss = Path().apply {
                moveTo(px + pw * 0.56f, py)
                lineTo(px + pw, py)
                lineTo(px + pw, py + ph * 0.55f)
                close()
            }
            drawPath(gloss, Color.White.copy(alpha = 0.06f))
        }

        // Recessed LCD bezel rim.
        drawRoundRect(
            color = Color(0xFF2D3C33),
            topLeft = Offset(screenX, screenY),
            size = Size(screenW, screenH),
            cornerRadius = screenCorner,
            style = Stroke(width = (artH * 0.011f).coerceAtLeast(1f)),
        )

        // Left cross D-pad with tactile depth shadow & concave pivot dot.
        val dpadCx = bodyX + bodyW * 0.13f
        val dpadCy = bodyY + bodyH * 0.44f
        val dpadArm = bodyH * 0.34f
        val dpadThick = dpadArm * 0.34f
        val dpadR = CornerRadius(dpadThick * 0.28f, dpadThick * 0.28f)
        val shadowOffset = (artH * 0.018f).coerceAtLeast(1.2f)
        drawRoundRect(
            color = forestBtnShadow,
            topLeft = Offset(dpadCx - dpadArm / 2f, dpadCy - dpadThick / 2f + shadowOffset),
            size = Size(dpadArm, dpadThick),
            cornerRadius = dpadR,
        )
        drawRoundRect(
            color = forestBtnShadow,
            topLeft = Offset(dpadCx - dpadThick / 2f, dpadCy - dpadArm / 2f + shadowOffset),
            size = Size(dpadThick, dpadArm),
            cornerRadius = dpadR,
        )
        drawRoundRect(
            color = forestBtn,
            topLeft = Offset(dpadCx - dpadArm / 2f, dpadCy - dpadThick / 2f),
            size = Size(dpadArm, dpadThick),
            cornerRadius = dpadR,
        )
        drawRoundRect(
            color = forestBtn,
            topLeft = Offset(dpadCx - dpadThick / 2f, dpadCy - dpadArm / 2f),
            size = Size(dpadThick, dpadArm),
            cornerRadius = dpadR,
        )
        drawCircle(
            color = Color.Black.copy(alpha = 0.20f),
            radius = dpadThick * 0.26f,
            center = Offset(dpadCx, dpadCy),
        )

        // Two tiny Start/Select pills under the D-pad (echoing handheld-library.webp).
        val pillW = bodyW * 0.045f
        val pillH = bodyH * 0.048f
        val pillY = bodyY + bodyH * 0.74f
        val pillR = CornerRadius(pillH / 2f, pillH / 2f)
        drawRoundRect(forestBtn, Offset(dpadCx - pillW * 1.25f, pillY), Size(pillW, pillH), pillR)
        drawRoundRect(forestBtn, Offset(dpadCx + pillW * 0.25f, pillY), Size(pillW, pillH), pillR)

        // Right cluster: forest face buttons + signature burnt-terracotta accent button.
        val rightCx = bodyX + bodyW * 0.855f
        val btnR = bodyH * 0.068f
        val clusterCy = bodyY + bodyH * 0.34f
        val spread = btnR * 1.45f
        val forestCenters = listOf(
            Offset(rightCx, clusterCy - spread),
            Offset(rightCx - spread, clusterCy),
            Offset(rightCx + spread, clusterCy),
            Offset(rightCx, clusterCy + spread),
        )
        for (c in forestCenters) {
            drawCircle(forestBtnShadow, btnR, Offset(c.x, c.y + shadowOffset * 0.8f))
            drawCircle(forestBtn, btnR, c)
        }
        val accentCenter = Offset(rightCx + btnR * 0.2f, bodyY + bodyH * 0.62f)
        val accentR = btnR * 1.18f
        drawCircle(terracottaShadow, accentR, Offset(accentCenter.x, accentCenter.y + shadowOffset * 0.9f))
        drawCircle(terracottaBtn, accentR, accentCenter)
        drawCircle(
            color = Color.White.copy(alpha = 0.22f),
            radius = accentR * 0.55f,
            center = Offset(accentCenter.x - accentR * 0.18f, accentCenter.y - accentR * 0.18f),
        )

        // Three engraved speaker slits at bottom-right of shell.
        val slitX1 = rightCx - btnR * 0.85f
        val slitX2 = rightCx + btnR * 1.05f
        val slitStroke = (artH * 0.016f).coerceAtLeast(1.2f)
        for (i in 0..2) {
            val sy = bodyY + bodyH * (0.79f + i * 0.048f)
            drawLine(
                color = shellRim,
                start = Offset(slitX1, sy),
                end = Offset(slitX2, sy),
                strokeWidth = slitStroke,
                cap = StrokeCap.Round,
            )
        }

        // Small dark-forest GBA cartridge with gold connector pins at lower-right.
        val cartW = artW * 0.20f
        val cartH = artH * 0.25f
        val cartX = ox + artW * 0.77f
        val cartY = oy + artH * 0.69f
        rotate(degrees = 10f, pivot = Offset(cartX + cartW / 2f, cartY + cartH / 2f)) {
            drawRoundRect(
                color = Color.Black.copy(alpha = if (darkTheme) 0.34f else 0.15f),
                topLeft = Offset(cartX + 2f, cartY + shadowOffset * 1.4f),
                size = Size(cartW, cartH),
                cornerRadius = CornerRadius(cartW * 0.12f, cartW * 0.12f),
            )
            drawRoundRect(
                color = cartBody,
                topLeft = Offset(cartX, cartY),
                size = Size(cartW, cartH),
                cornerRadius = CornerRadius(cartW * 0.12f, cartW * 0.12f),
            )
            drawRoundRect(
                color = cartEdge,
                topLeft = Offset(cartX, cartY),
                size = Size(cartW, cartH),
                cornerRadius = CornerRadius(cartW * 0.12f, cartW * 0.12f),
                style = Stroke(width = (artH * 0.010f).coerceAtLeast(1f)),
            )
            // Gold edge pins along bottom notch.
            val pinAreaX = cartX + cartW * 0.16f
            val pinAreaW = cartW * 0.68f
            val pinCount = 6
            val pinSlot = pinAreaW / pinCount
            for (p in 0 until pinCount) {
                drawRect(
                    color = goldPin,
                    topLeft = Offset(pinAreaX + p * pinSlot + pinSlot * 0.18f, cartY + cartH * 0.74f),
                    size = Size(pinSlot * 0.58f, cartH * 0.20f),
                )
            }
        }
    }
}
