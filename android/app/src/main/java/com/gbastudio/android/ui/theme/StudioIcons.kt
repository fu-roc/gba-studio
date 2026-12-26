package com.gbastudio.android.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Custom 24dp geometric iconography faithful to GBA Studio Desktop (`Icons.tsx`):
 * uniform 1.7px rounded-cap strokes with solid fills reserved only for transport
 * play/pause and active favorite stars.
 */
object StudioIcons {

    private const val STROKE = 1.7f
    private val Ink = SolidColor(Color.Black)

    val BrandMark: ImageVector by lazy {
        icon("BrandMark") {
            strokePath {
                roundRectPath(3f, 6f, 18f, 12f, 2.2f)
                moveTo(7f, 18f); verticalLineTo(20.2f)
                moveTo(17f, 18f); verticalLineTo(20.2f)
            }
            fillPath {
                circlePath(8.5f, 12f, 1.1f)
                circlePath(15.5f, 12f, 1.1f)
            }
        }
    }

    val Cartridge: ImageVector by lazy {
        icon("Cartridge") {
            strokePath {
                moveTo(5f, 3f)
                lineTo(17f, 3f)
                lineTo(20f, 6f)
                verticalLineTo(20f)
                arcTo(1f, 1f, 0f, false, true, 19f, 21f)
                horizontalLineTo(5f)
                arcTo(1f, 1f, 0f, false, true, 4f, 20f)
                verticalLineTo(4f)
                arcTo(1f, 1f, 0f, false, true, 5f, 3f)
                close()
                roundRectPath(8f, 7f, 8f, 6f, 1f)
                moveTo(8f, 17f); horizontalLineTo(16f)
            }
        }
    }

    val Play: ImageVector by lazy {
        icon("Play") {
            fillPath {
                moveTo(7f, 5f)
                verticalLineTo(19f)
                lineTo(19f, 12f)
                close()
            }
        }
    }

    val Pause: ImageVector by lazy {
        icon("Pause") {
            fillPath {
                roundRectPath(6.5f, 5f, 4f, 14f, 1f)
                roundRectPath(13.5f, 5f, 4f, 14f, 1f)
            }
        }
    }

    val FastForward: ImageVector by lazy {
        icon("FastForward") {
            strokePath {
                moveTo(3.5f, 6.5f)
                verticalLineTo(17.5f)
                lineTo(11.5f, 12f)
                close()
                moveTo(12.5f, 6.5f)
                verticalLineTo(17.5f)
                lineTo(20.5f, 12f)
                close()
            }
        }
    }

    val QuickSave: ImageVector by lazy {
        icon("QuickSave") {
            strokePath {
                moveTo(5f, 4f)
                horizontalLineTo(16f)
                lineTo(19f, 7f)
                verticalLineTo(20f)
                horizontalLineTo(5f)
                close()
                moveTo(8.5f, 4f); verticalLineTo(7f); horizontalLineTo(14.5f); verticalLineTo(4f)
                moveTo(12f, 10f); verticalLineTo(16.5f)
                moveTo(9.2f, 13.8f); lineTo(12f, 16.5f); lineTo(14.8f, 13.8f)
            }
        }
    }

    val QuickLoad: ImageVector by lazy {
        icon("QuickLoad") {
            strokePath {
                moveTo(5f, 4f)
                horizontalLineTo(16f)
                lineTo(19f, 7f)
                verticalLineTo(20f)
                horizontalLineTo(5f)
                close()
                moveTo(8.5f, 4f); verticalLineTo(7f); horizontalLineTo(14.5f); verticalLineTo(4f)
                moveTo(12f, 16.5f); verticalLineTo(10f)
                moveTo(9.2f, 12.7f); lineTo(12f, 10f); lineTo(14.8f, 12.7f)
            }
        }
    }

    val SaveSlots: ImageVector by lazy {
        icon("SaveSlots") {
            strokePath {
                moveTo(5f, 4f)
                horizontalLineTo(16f)
                lineTo(19f, 7f)
                verticalLineTo(20f)
                horizontalLineTo(5f)
                close()
                moveTo(8f, 4f); verticalLineTo(9f); horizontalLineTo(16f); verticalLineTo(4f)
                moveTo(8f, 20f); verticalLineTo(14f); horizontalLineTo(16f); verticalLineTo(20f)
            }
        }
    }

    val SyncQr: ImageVector by lazy {
        icon("SyncQr") {
            strokePath {
                roundRectPath(4f, 4f, 6f, 6f, 1f)
                roundRectPath(14f, 4f, 6f, 6f, 1f)
                roundRectPath(4f, 14f, 6f, 6f, 1f)
                moveTo(14f, 14f); horizontalLineTo(16.5f); verticalLineTo(16.5f)
                moveTo(19.5f, 14f); verticalLineTo(16.5f)
                moveTo(14f, 19.5f); horizontalLineTo(16.5f)
                moveTo(19.5f, 19.5f); horizontalLineTo(19.6f)
            }
        }
    }

    val ImportRom: ImageVector by lazy {
        icon("ImportRom") {
            strokePath {
                moveTo(3f, 6.5f)
                horizontalLineTo(9f)
                lineTo(11f, 8.5f)
                horizontalLineTo(21f)
                verticalLineTo(19f)
                horizontalLineTo(3f)
                close()
                moveTo(12f, 11.2f); verticalLineTo(16.4f)
                moveTo(9.4f, 13.8f); horizontalLineTo(14.6f)
            }
        }
    }

    val Settings: ImageVector by lazy {
        icon("Settings") {
            strokePath {
                circlePath(12f, 12f, 3f)
                moveTo(12f, 2.5f); verticalLineTo(4.8f)
                moveTo(12f, 19.2f); verticalLineTo(21.5f)
                moveTo(2.5f, 12f); horizontalLineTo(4.8f)
                moveTo(19.2f, 12f); horizontalLineTo(21.5f)
                moveTo(5.3f, 5.3f); lineTo(6.9f, 6.9f)
                moveTo(17.1f, 17.1f); lineTo(18.7f, 18.7f)
                moveTo(5.3f, 18.7f); lineTo(6.9f, 17.1f)
                moveTo(17.1f, 6.9f); lineTo(18.7f, 5.3f)
            }
        }
    }

    val LayoutEdit: ImageVector by lazy {
        icon("LayoutEdit") {
            strokePath {
                moveTo(4f, 7f); horizontalLineTo(13f)
                moveTo(17f, 7f); horizontalLineTo(20f)
                circlePath(15f, 7f, 2f)

                moveTo(4f, 12f); horizontalLineTo(7f)
                moveTo(11f, 12f); horizontalLineTo(20f)
                circlePath(9f, 12f, 2f)

                moveTo(4f, 17f); horizontalLineTo(13f)
                moveTo(17f, 17f); horizontalLineTo(20f)
                circlePath(15f, 17f, 2f)
            }
        }
    }

    val VolumeOn: ImageVector by lazy {
        icon("VolumeOn") {
            strokePath {
                moveTo(4f, 9f)
                verticalLineTo(15f)
                horizontalLineTo(8f)
                lineTo(13f, 19f)
                verticalLineTo(5f)
                lineTo(8f, 9f)
                close()
                moveTo(16.6f, 9.2f)
                arcTo(4f, 4f, 0f, false, true, 16.6f, 14.8f)
                moveTo(19.2f, 6.8f)
                arcTo(7.4f, 7.4f, 0f, false, true, 19.2f, 17.2f)
            }
        }
    }

    val VolumeOff: ImageVector by lazy {
        icon("VolumeOff") {
            strokePath {
                moveTo(4f, 9f)
                verticalLineTo(15f)
                horizontalLineTo(8f)
                lineTo(13f, 19f)
                verticalLineTo(5f)
                lineTo(8f, 9f)
                close()
                moveTo(16.5f, 9.5f); lineTo(20.5f, 14.5f)
                moveTo(20.5f, 9.5f); lineTo(16.5f, 14.5f)
            }
        }
    }

    val Restart: ImageVector by lazy {
        icon("Restart") {
            strokePath {
                moveTo(4.2f, 12f)
                arcTo(7.8f, 7.8f, 0f, true, true, 6.5f, 17.5f)
                moveTo(4.2f, 6.2f); verticalLineTo(12f); horizontalLineTo(9.8f)
            }
        }
    }

    val Search: ImageVector by lazy {
        icon("Search") {
            strokePath {
                circlePath(10.5f, 10.5f, 5.5f)
                moveTo(14.8f, 14.8f); lineTo(19.5f, 19.5f)
            }
        }
    }

    val Close: ImageVector by lazy {
        icon("Close") {
            strokePath {
                moveTo(6f, 6f); lineTo(18f, 18f)
                moveTo(18f, 6f); lineTo(6f, 18f)
            }
        }
    }

    val StarOutline: ImageVector by lazy {
        icon("StarOutline") {
            strokePath { starPath() }
        }
    }

    val StarFilled: ImageVector by lazy {
        icon("StarFilled") {
            path(
                fill = Ink,
                stroke = Ink,
                strokeLineWidth = STROKE,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) { starPath() }
        }
    }

    val MoreVert: ImageVector by lazy {
        icon("MoreVert") {
            fillPath {
                circlePath(12f, 5.5f, 1.45f)
                circlePath(12f, 12f, 1.45f)
                circlePath(12f, 18.5f, 1.45f)
            }
        }
    }

    val Sort: ImageVector by lazy {
        icon("Sort") {
            strokePath {
                moveTo(4f, 7f); horizontalLineTo(20f)
                moveTo(4f, 12f); horizontalLineTo(15f)
                moveTo(4f, 17f); horizontalLineTo(10f)
            }
        }
    }

    val GridView: ImageVector by lazy {
        icon("GridView") {
            strokePath {
                roundRectPath(4f, 4f, 6.5f, 6.5f, 1.4f)
                roundRectPath(13.5f, 4f, 6.5f, 6.5f, 1.4f)
                roundRectPath(4f, 13.5f, 6.5f, 6.5f, 1.4f)
                roundRectPath(13.5f, 13.5f, 6.5f, 6.5f, 1.4f)
            }
        }
    }

    val ListView: ImageVector by lazy {
        icon("ListView") {
            strokePath {
                moveTo(9f, 7f); horizontalLineTo(20f)
                moveTo(9f, 12f); horizontalLineTo(20f)
                moveTo(9f, 17f); horizontalLineTo(20f)
            }
            fillPath {
                circlePath(5f, 7f, 1.15f)
                circlePath(5f, 12f, 1.15f)
                circlePath(5f, 17f, 1.15f)
            }
        }
    }

    val Filter: ImageVector by lazy {
        icon("Filter") {
            strokePath {
                moveTo(4f, 5f)
                horizontalLineTo(20f)
                lineTo(14f, 12.2f)
                verticalLineTo(18.2f)
                lineTo(10f, 19.8f)
                verticalLineTo(12.2f)
                close()
            }
        }
    }

    val Gamepad: ImageVector by lazy {
        icon("Gamepad") {
            strokePath {
                roundRectPath(2.8f, 6.5f, 18.4f, 11f, 4.2f)
                moveTo(7.5f, 9.8f); verticalLineTo(14.2f)
                moveTo(5.3f, 12f); horizontalLineTo(9.7f)
            }
            fillPath {
                circlePath(15f, 13.2f, 1.05f)
                circlePath(17.5f, 10.8f, 1.05f)
            }
        }
    }

    val DisplayFilter: ImageVector by lazy {
        icon("DisplayFilter") {
            strokePath {
                roundRectPath(3.5f, 5f, 17f, 14f, 2f)
                moveTo(9.2f, 5f); verticalLineTo(19f)
                moveTo(14.8f, 5f); verticalLineTo(19f)
                moveTo(3.5f, 12f); horizontalLineTo(20.5f)
            }
        }
    }

    val Check: ImageVector by lazy {
        icon("Check") {
            strokePath {
                moveTo(5f, 12.5f)
                lineTo(9.5f, 17f)
                lineTo(19f, 7.5f)
            }
        }
    }

    val Warning: ImageVector by lazy {
        icon("Warning") {
            strokePath {
                moveTo(12f, 3.6f)
                lineTo(20.8f, 19.2f)
                horizontalLineTo(3.2f)
                close()
                moveTo(12f, 9.4f); verticalLineTo(13.6f)
            }
            fillPath {
                circlePath(12f, 16.4f, 1.0f)
            }
        }
    }

    val Back: ImageVector by lazy {
        icon("Back") {
            strokePath {
                moveTo(19f, 12f); horizontalLineTo(5f)
                moveTo(11f, 6f); lineTo(5f, 12f); lineTo(11f, 18f)
            }
        }
    }

    val ChevronRight: ImageVector by lazy {
        icon("ChevronRight") {
            strokePath {
                moveTo(9f, 6f); lineTo(15f, 12f); lineTo(9f, 18f)
            }
        }
    }

    val Folder: ImageVector by lazy {
        icon("Folder") {
            strokePath {
                moveTo(3f, 7f)
                horizontalLineTo(9f)
                lineTo(11f, 9f)
                horizontalLineTo(21f)
                verticalLineTo(19f)
                horizontalLineTo(3f)
                close()
            }
        }
    }

    val Delete: ImageVector by lazy {
        icon("Delete") {
            strokePath {
                moveTo(4f, 6.5f); horizontalLineTo(20f)
                moveTo(9f, 6.5f); verticalLineTo(4.5f); horizontalLineTo(15f); verticalLineTo(6.5f)
                moveTo(6.2f, 6.5f); lineTo(7.2f, 19.5f); horizontalLineTo(16.8f); lineTo(17.8f, 6.5f)
                moveTo(10f, 10.5f); verticalLineTo(16f)
                moveTo(14f, 10.5f); verticalLineTo(16f)
            }
        }
    }

    val Edit: ImageVector by lazy {
        icon("Edit") {
            strokePath {
                moveTo(15.5f, 4.5f)
                lineTo(19.5f, 8.5f)
                lineTo(9f, 19f)
                lineTo(4.5f, 19.5f)
                lineTo(5f, 15f)
                close()
                moveTo(13.5f, 6.5f); lineTo(17.5f, 10.5f)
            }
        }
    }

    val Download: ImageVector by lazy {
        icon("Download") {
            strokePath {
                moveTo(12f, 3.5f); verticalLineTo(15f)
                moveTo(8f, 11f); lineTo(12f, 15f); lineTo(16f, 11f)
                moveTo(4f, 19f); horizontalLineTo(20f)
            }
        }
    }

    val Upload: ImageVector by lazy {
        icon("Upload") {
            strokePath {
                moveTo(12f, 15f); verticalLineTo(3.5f)
                moveTo(8f, 7.5f); lineTo(12f, 3.5f); lineTo(16f, 7.5f)
                moveTo(4f, 19f); horizontalLineTo(20f)
            }
        }
    }

    val Reset: ImageVector by lazy {
        icon("Reset") {
            strokePath {
                moveTo(6f, 9f)
                horizontalLineTo(14f)
                arcTo(5f, 5f, 0f, false, true, 14f, 19f)
                horizontalLineTo(9f)
                moveTo(9.5f, 5.5f); lineTo(6f, 9f); lineTo(9.5f, 12.5f)
            }
        }
    }

    val VisibilityOn: ImageVector by lazy {
        icon("VisibilityOn") {
            strokePath {
                moveTo(2.5f, 12f)
                curveTo(5.2f, 7.2f, 8.5f, 5.5f, 12f, 5.5f)
                curveTo(15.5f, 5.5f, 18.8f, 7.2f, 21.5f, 12f)
                curveTo(18.8f, 16.8f, 15.5f, 18.5f, 12f, 18.5f)
                curveTo(8.5f, 18.5f, 5.2f, 16.8f, 2.5f, 12f)
                close()
                circlePath(12f, 12f, 2.7f)
            }
        }
    }

    val VisibilityOff: ImageVector by lazy {
        icon("VisibilityOff") {
            strokePath {
                moveTo(2.5f, 12f)
                curveTo(5.2f, 7.2f, 8.5f, 5.5f, 12f, 5.5f)
                curveTo(15.5f, 5.5f, 18.8f, 7.2f, 21.5f, 12f)
                curveTo(18.8f, 16.8f, 15.5f, 18.5f, 12f, 18.5f)
                curveTo(8.5f, 18.5f, 5.2f, 16.8f, 2.5f, 12f)
                close()
                circlePath(12f, 12f, 2.5f)
                moveTo(4f, 4f); lineTo(20f, 20f)
            }
        }
    }

    val SnapGrid: ImageVector by lazy {
        icon("SnapGrid") {
            strokePath {
                moveTo(4.5f, 9.2f); horizontalLineTo(19.5f)
                moveTo(4.5f, 14.8f); horizontalLineTo(19.5f)
                moveTo(9.2f, 4.5f); verticalLineTo(19.5f)
                moveTo(14.8f, 4.5f); verticalLineTo(19.5f)
            }
        }
    }

    val Mirror: ImageVector by lazy {
        icon("Mirror") {
            strokePath {
                moveTo(12f, 3.8f); verticalLineTo(20.2f)
                moveTo(8.5f, 7.2f); lineTo(4f, 12f); lineTo(8.5f, 16.8f); close()
                moveTo(15.5f, 7.2f); lineTo(20f, 12f); lineTo(15.5f, 16.8f); close()
            }
        }
    }

    val Collapse: ImageVector by lazy {
        icon("Collapse") {
            strokePath {
                moveTo(9f, 4f); verticalLineTo(9f); horizontalLineTo(4f)
                moveTo(15f, 20f); verticalLineTo(15f); horizontalLineTo(20f)
                moveTo(20f, 9f); horizontalLineTo(15f); verticalLineTo(4f)
                moveTo(4f, 15f); horizontalLineTo(9f); verticalLineTo(20f)
            }
        }
    }

    val Expand: ImageVector by lazy {
        icon("Expand") {
            strokePath {
                moveTo(4f, 9f); verticalLineTo(4f); horizontalLineTo(9f)
                moveTo(20f, 15f); verticalLineTo(20f); horizontalLineTo(15f)
                moveTo(15f, 4f); horizontalLineTo(20f); verticalLineTo(9f)
                moveTo(9f, 20f); horizontalLineTo(4f); verticalLineTo(15f)
            }
        }
    }

    val Update: ImageVector by lazy {
        icon("Update") {
            strokePath {
                moveTo(5.2f, 9.6f)
                arcTo(7.2f, 7.2f, 0f, false, true, 18.8f, 9.6f)
                moveTo(19.2f, 5.4f); verticalLineTo(9.6f); horizontalLineTo(15f)
                moveTo(18.8f, 14.4f)
                arcTo(7.2f, 7.2f, 0f, false, true, 5.2f, 14.4f)
                moveTo(4.8f, 18.6f); verticalLineTo(14.4f); horizontalLineTo(9f)
            }
        }
    }

    val OpenExternal: ImageVector by lazy {
        icon("OpenExternal") {
            strokePath {
                moveTo(18f, 13.5f)
                verticalLineTo(18f)
                arcTo(2f, 2f, 0f, false, true, 16f, 20f)
                horizontalLineTo(6f)
                arcTo(2f, 2f, 0f, false, true, 4f, 18f)
                verticalLineTo(8f)
                arcTo(2f, 2f, 0f, false, true, 6f, 6f)
                horizontalLineTo(10.5f)
                moveTo(14.5f, 4f); horizontalLineTo(20f); verticalLineTo(9.5f)
                moveTo(10.5f, 13.5f); lineTo(20f, 4f)
            }
        }
    }

    private inline fun icon(name: String, build: ImageVector.Builder.() -> Unit): ImageVector =
        ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply(build).build()

    private inline fun ImageVector.Builder.strokePath(block: PathBuilder.() -> Unit) {
        path(
            fill = null,
            stroke = Ink,
            strokeLineWidth = STROKE,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ) { block() }
    }

    private inline fun ImageVector.Builder.fillPath(block: PathBuilder.() -> Unit) {
        path(
            fill = Ink,
            stroke = null,
        ) { block() }
    }

    private fun PathBuilder.starPath() {
        moveTo(12f, 3f)
        lineTo(14.9f, 8.9f)
        lineTo(21.4f, 9.8f)
        lineTo(16.7f, 14.4f)
        lineTo(17.8f, 20.9f)
        lineTo(12f, 17.9f)
        lineTo(6.2f, 20.9f)
        lineTo(7.3f, 14.4f)
        lineTo(2.6f, 9.8f)
        lineTo(9.1f, 8.9f)
        close()
    }

    private fun PathBuilder.circlePath(cx: Float, cy: Float, r: Float) {
        moveTo(cx + r, cy)
        arcTo(r, r, 0f, isMoreThanHalf = false, isPositiveArc = true, cx - r, cy)
        arcTo(r, r, 0f, isMoreThanHalf = false, isPositiveArc = true, cx + r, cy)
        close()
    }

    private fun PathBuilder.roundRectPath(x: Float, y: Float, w: Float, h: Float, r: Float) {
        val cr = r.coerceAtMost(minOf(w, h) / 2f)
        moveTo(x + cr, y)
        lineTo(x + w - cr, y)
        arcTo(cr, cr, 0f, false, true, x + w, y + cr)
        lineTo(x + w, y + h - cr)
        arcTo(cr, cr, 0f, false, true, x + w - cr, y + h)
        lineTo(x + cr, y + h)
        arcTo(cr, cr, 0f, false, true, x, y + h - cr)
        lineTo(x, y + cr)
        arcTo(cr, cr, 0f, false, true, x + cr, y)
        close()
    }
}
