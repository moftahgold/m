package ly.zadalmuslim.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import ly.zadalmuslim.app.model.IslamicPatternStyle
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun IslamicPatternCanvas(
    style: IslamicPatternStyle,
    color: Color,
    alpha: Float = 0.06f,
    modifier: Modifier = Modifier
) {
    if (style == IslamicPatternStyle.NONE) return

    Canvas(modifier = modifier) {
        val strokeColor = color.copy(alpha = alpha)
        when (style) {
            IslamicPatternStyle.EIGHT_POINT_STAR -> drawEightPointStarPattern(strokeColor)
            IslamicPatternStyle.ARABESQUE -> drawArabesquePattern(strokeColor)
            IslamicPatternStyle.ZELLIGE -> drawZelligePattern(strokeColor)
            IslamicPatternStyle.NONE -> Unit
        }
    }
}

private fun DrawScope.drawEightPointStarPattern(color: Color) {
    val cellSize = 140f
    val stroke = Stroke(width = 2.2f)
    val cols = (size.width / cellSize).toInt() + 2
    val rows = (size.height / cellSize).toInt() + 2

    for (r in 0..rows) {
        for (c in 0..cols) {
            val cx = c * cellSize
            val cy = r * cellSize
            val half = cellSize * 0.34f

            drawRect(
                color = color,
                topLeft = Offset(cx - half, cy - half),
                size = Size(half * 2, half * 2),
                style = stroke
            )
            rotate(degrees = 45f, pivot = Offset(cx, cy)) {
                drawRect(
                    color = color,
                    topLeft = Offset(cx - half, cy - half),
                    size = Size(half * 2, half * 2),
                    style = stroke
                )
            }
            drawCircle(
                color = color,
                radius = half * 0.32f,
                center = Offset(cx, cy),
                style = stroke
            )
        }
    }
}

private fun DrawScope.drawArabesquePattern(color: Color) {
    val radius = 72f
    val stroke = Stroke(width = 2f)
    val cols = (size.width / radius).toInt() + 2
    val rows = (size.height / radius).toInt() + 2

    for (r in 0..rows) {
        for (c in 0..cols) {
            val offsetX = if (r % 2 == 0) 0f else radius * 0.5f
            val cx = c * radius + offsetX
            val cy = r * radius * 0.86f
            drawCircle(
                color = color,
                radius = radius * 0.52f,
                center = Offset(cx, cy),
                style = stroke
            )
        }
    }
}

private fun DrawScope.drawZelligePattern(color: Color) {
    val step = 128f
    val stroke = Stroke(width = 2.2f)
    val cols = (size.width / step).toInt() + 2
    val rows = (size.height / step).toInt() + 2

    for (r in 0..rows) {
        for (c in 0..cols) {
            val cx = c * step
            val cy = r * step
            val octRadius = step * 0.42f
            val path = Path()
            for (i in 0 until 8) {
                val angle = Math.toRadians((i * 45.0) + 22.5)
                val px = cx + (octRadius * cos(angle)).toFloat()
                val py = cy + (octRadius * sin(angle)).toFloat()
                if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
            }
            path.close()
            drawPath(path = path, color = color, style = stroke)

            // Connecting diagonal cross
            drawLine(
                color = color,
                start = Offset(cx - step * 0.5f, cy),
                end = Offset(cx + step * 0.5f, cy),
                strokeWidth = 1.4f
            )
            drawLine(
                color = color,
                start = Offset(cx, cy - step * 0.5f),
                end = Offset(cx, cy + step * 0.5f),
                strokeWidth = 1.4f
            )
        }
    }
}
