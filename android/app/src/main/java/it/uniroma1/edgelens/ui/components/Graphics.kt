package it.uniroma1.edgelens.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.dp
import it.uniroma1.edgelens.domain.OrientationMath
import it.uniroma1.edgelens.domain.ProcessingTier
import it.uniroma1.edgelens.domain.TierStats
import it.uniroma1.edgelens.ml.DetectionFrame
import it.uniroma1.edgelens.ui.theme.TierCloud
import it.uniroma1.edgelens.ui.theme.TierDevice
import it.uniroma1.edgelens.ui.theme.TierEdge
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

fun tierColor(tier: ProcessingTier): Color = when (tier) {
    ProcessingTier.DEVICE -> TierDevice
    ProcessingTier.EDGE -> TierEdge
    ProcessingTier.CLOUD -> TierCloud
    ProcessingTier.AUTO -> Color.Gray
}

private fun textPaint(color: Color, sizePx: Float) = android.graphics.Paint().apply {
    this.color = android.graphics.Color.argb((color.alpha * 255).toInt(), (color.red * 255).toInt(), (color.green * 255).toInt(), (color.blue * 255).toInt())
    textSize = sizePx
    isAntiAlias = true
    textAlign = android.graphics.Paint.Align.CENTER
}

/**
 * 2D compass rose + bubble level drawn with Canvas.
 * The rose counter-rotates by the (unwrapped) heading so North stays fixed in the world;
 * the bubble moves with pitch and roll.
 */
@Composable
fun CompassDial(headingDeg: Float, pitchDeg: Float, rollDeg: Float, modifier: Modifier = Modifier) {
    // plain (non-observable) holder: unwrapping 359 -> 0 into 359 -> 360 avoids a full spin
    val continuous = remember { floatArrayOf(headingDeg) }
    continuous[0] = OrientationMath.unwrap(continuous[0], headingDeg)
    val animated by animateFloatAsState(targetValue = continuous[0], label = "heading")

    Canvas(modifier) {
        val r = min(size.width, size.height) / 2f - 4.dp.toPx()
        val c = center
        drawCircle(Color.Black.copy(alpha = 0.45f), r, c)
        drawCircle(Color.White, r, c, style = Stroke(2.dp.toPx()))
        rotate(-animated, c) {
            for (deg in 0 until 360 step 30) {
                val a = Math.toRadians(deg.toDouble() - 90)
                val inner = if (deg % 90 == 0) r * 0.72f else r * 0.84f
                drawLine(Color.White, Offset(c.x + inner * cos(a).toFloat(), c.y + inner * sin(a).toFloat()),
                    Offset(c.x + r * cos(a).toFloat(), c.y + r * sin(a).toFloat()), strokeWidth = 2.dp.toPx())
            }
            val north = Path().apply {
                moveTo(c.x, c.y - r * 0.68f); lineTo(c.x - r * 0.12f, c.y); lineTo(c.x + r * 0.12f, c.y); close()
            }
            drawPath(north, Color(0xFFE53935))
            drawContext.canvas.nativeCanvas.drawText("N", c.x, c.y - r * 0.74f + 6.dp.toPx(), textPaint(Color.White, 12.dp.toPx()))
        }
        // bubble level: roll -> x, pitch -> y (clamped to the dial)
        val bx = (rollDeg / 45f).coerceIn(-1f, 1f) * r * 0.5f
        val by = (-pitchDeg / 45f).coerceIn(-1f, 1f) * r * 0.5f
        drawCircle(Color.White.copy(alpha = 0.5f), r * 0.18f, c, style = Stroke(1.dp.toPx()))
        drawCircle(Color(0xFF66BB6A), r * 0.12f, Offset(c.x + bx, c.y + by))
    }
}

/** Bounding boxes from ML Kit drawn over the camera preview (FIT_CENTER mapping). */
@Composable
fun DetectionOverlay(frame: DetectionFrame?, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val f = frame ?: return@Canvas
        if (f.imageWidth == 0 || f.imageHeight == 0) return@Canvas
        val scale = min(size.width / f.imageWidth, size.height / f.imageHeight)
        val w = f.imageWidth * scale; val h = f.imageHeight * scale
        val ox = (size.width - w) / 2f; val oy = (size.height - h) / 2f
        val paint = textPaint(Color.Yellow, 14.dp.toPx()).apply { textAlign = android.graphics.Paint.Align.LEFT }
        f.boxes.forEach { b ->
            val left = ox + b.box.left * w; val top = oy + b.box.top * h
            drawRect(Color.Yellow, Offset(left, top), Size(b.box.width() * w, b.box.height() * h), style = Stroke(3.dp.toPx()))
            drawContext.canvas.nativeCanvas.drawText(b.label, left + 4.dp.toPx(), top - 4.dp.toPx(), paint)
        }
    }
}

/** Bar chart of mean latency per tier with p95 whisker (evaluation screen). */
@Composable
fun LatencyBarChart(stats: List<TierStats>, modifier: Modifier = Modifier, axisColor: Color = Color.Gray) {
    Canvas(modifier) {
        if (stats.isEmpty()) return@Canvas
        val maxV = (stats.maxOf { maxOf(it.p95Ms, it.meanMs) }).coerceAtLeast(1.0).toFloat() * 1.15f
        val left = 44.dp.toPx(); val bottom = size.height - 24.dp.toPx(); val top = 8.dp.toPx()
        val plotH = bottom - top
        val slot = (size.width - left) / stats.size
        val label = textPaint(axisColor, 12.dp.toPx())
        // axis + 4 gridlines
        for (i in 0..4) {
            val y = bottom - plotH * i / 4f
            drawLine(axisColor.copy(alpha = 0.3f), Offset(left, y), Offset(size.width, y))
            drawContext.canvas.nativeCanvas.drawText("%.0f".format(maxV * i / 4f), left / 2f, y + 4.dp.toPx(), label)
        }
        stats.forEachIndexed { i, s ->
            val x = left + slot * i + slot * 0.2f
            val bw = slot * 0.6f
            val barH = (s.meanMs.toFloat() / maxV) * plotH
            drawRect(tierColor(s.tier), Offset(x, bottom - barH), Size(bw, barH))
            val p95y = bottom - (s.p95Ms.toFloat() / maxV) * plotH
            drawLine(Color.Black, Offset(x + bw / 2, bottom - barH), Offset(x + bw / 2, p95y), strokeWidth = 2.dp.toPx())
            drawLine(Color.Black, Offset(x + bw * 0.3f, p95y), Offset(x + bw * 0.7f, p95y), strokeWidth = 2.dp.toPx())
            drawContext.canvas.nativeCanvas.drawText(s.tier.name, x + bw / 2, size.height - 6.dp.toPx(), label)
        }
    }
}
