package au.csiro.atnf.monica.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import au.csiro.atnf.monica.model.PlotStyle
import au.csiro.atnf.monica.model.PointSample
import au.csiro.atnf.monica.model.TimeSeriesConfig
import au.csiro.atnf.monica.protocol.BatTime
import au.csiro.atnf.monica.ui.theme.SeriesPalette
import java.util.Locale
import kotlin.math.abs

data class ScrubReadout(
    val timestampMillis: Long,
    val values: List<Triple<String, PointSample?, Color>>
)

/**
 * Interactive multi-series Time Series chart rendered on Jetpack Compose [Canvas].
 * Mirrors `ATTimeSeries`: lines/dots, gap breaks, alarm highlights, horizontal value markers,
 * auto-scale / include-zero / manual Y range, UTC time axis, and touch crosshair scrubbing.
 */
@Composable
fun TimeSeriesChart(
    config: TimeSeriesConfig,
    seriesData: Map<String, List<PointSample>>,
    modifier: Modifier = Modifier,
    onScrubChange: (ScrubReadout?) -> Unit = {}
) {
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
    val axisTextColor = MaterialTheme.colorScheme.onSurfaceVariant.toArgb()
    val crosshairColor = MaterialTheme.colorScheme.primary
    val alarmDotColor = Color(0xFFE53935)

    var touchX by remember { mutableStateOf<Float?>(null) }

    // Determine time window [minTimeMs, maxTimeMs]
    val allValidSamples = remember(seriesData) {
        seriesData.values.flatten().filter { it.numericValue != null && it.timestampMillis > 0L }
    }

    val nowMs = System.currentTimeMillis()
    val maxTimeMs = remember(config, allValidSamples, nowMs) {
        if (!config.isLive && config.customEndMillis != null) {
            config.customEndMillis
        } else {
            maxOf(allValidSamples.maxOfOrNull { it.timestampMillis } ?: nowMs, nowMs)
        }
    }
    val minTimeMs = remember(config, maxTimeMs) {
        if (!config.isLive && config.customStartMillis != null) {
            config.customStartMillis
        } else {
            maxTimeMs - config.spanMillis
        }
    }
    val timeSpanMs = (maxTimeMs - minTimeMs).coerceAtLeast(1_000L)

    // Determine Y range [minY, maxY]
    val (minY, maxY) = remember(config, allValidSamples) {
        if (!config.autoScale && config.manualMinY != null && config.manualMaxY != null &&
            config.manualMaxY > config.manualMinY
        ) {
            config.manualMinY to config.manualMaxY
        } else {
            val numericValues = allValidSamples.mapNotNull { it.numericValue } +
                config.markers.map { it.value }
            if (numericValues.isEmpty()) {
                0.0 to 1.0
            } else {
                var lo = numericValues.min()
                var hi = numericValues.max()
                if (config.includeZero) {
                    lo = minOf(lo, 0.0)
                    hi = maxOf(hi, 0.0)
                }
                if (abs(hi - lo) < 1e-9) {
                    val pad = if (abs(lo) > 1e-6) abs(lo) * 0.1 else 1.0
                    (lo - pad) to (hi + pad)
                } else {
                    val pad = (hi - lo) * 0.08
                    (lo - pad) to (hi + pad)
                }
            }
        }
    }
    val ySpan = (maxY - minY).coerceAtLeast(1e-9)

    Box(modifier = modifier) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(config.id, minTimeMs, maxTimeMs, seriesData) {
                    detectTapGestures(
                        onTap = { offset ->
                            touchX = offset.x
                            val readout = computeScrubReadout(
                                x = offset.x,
                                canvasWidth = size.width.toFloat(),
                                leftPadPx = 56.dp.toPx(),
                                rightPadPx = 14.dp.toPx(),
                                minTimeMs = minTimeMs,
                                timeSpanMs = timeSpanMs,
                                pointNames = config.pointNames,
                                seriesData = seriesData
                            )
                            onScrubChange(readout)
                        },
                        onDoubleTap = {
                            touchX = null
                            onScrubChange(null)
                        }
                    )
                }
                .pointerInput(config.id, minTimeMs, maxTimeMs, seriesData) {
                    detectHorizontalDragGestures(
                        onDragEnd = {
                            // Keep crosshair visible until double-tap or clear
                        },
                        onHorizontalDrag = { change, _ ->
                            val x = change.position.x
                            touchX = x
                            val readout = computeScrubReadout(
                                x = x,
                                canvasWidth = size.width.toFloat(),
                                leftPadPx = 56.dp.toPx(),
                                rightPadPx = 14.dp.toPx(),
                                minTimeMs = minTimeMs,
                                timeSpanMs = timeSpanMs,
                                pointNames = config.pointNames,
                                seriesData = seriesData
                            )
                            onScrubChange(readout)
                        }
                    )
                }
        ) {
            val leftPad = 56.dp.toPx()
            val rightPad = 14.dp.toPx()
            val topPad = 14.dp.toPx()
            val bottomPad = 28.dp.toPx()

            val plotWidth = (size.width - leftPad - rightPad).coerceAtLeast(1f)
            val plotHeight = (size.height - topPad - bottomPad).coerceAtLeast(1f)

            fun timeToX(tMs: Long): Float {
                val frac = ((tMs - minTimeMs).toDouble() / timeSpanMs.toDouble()).toFloat()
                return leftPad + frac * plotWidth
            }

            fun valueToY(v: Double): Float {
                val frac = ((v - minY) / ySpan).toFloat().coerceIn(-0.2f, 1.2f)
                return topPad + plotHeight * (1f - frac)
            }

            val textPaint = android.graphics.Paint().apply {
                color = axisTextColor
                textSize = 10.dp.toPx()
                isAntiAlias = true
            }

            // Horizontal grid lines & Y axis labels (5 ticks)
            val yTicks = 4
            for (i in 0..yTicks) {
                val frac = i.toFloat() / yTicks.toFloat()
                val y = topPad + plotHeight * frac
                val v = maxY - frac * ySpan
                drawLine(
                    color = gridColor,
                    start = Offset(leftPad, y),
                    end = Offset(leftPad + plotWidth, y),
                    strokeWidth = 1f
                )
                val label = formatAxisValue(v)
                drawContext.canvas.nativeCanvas.drawText(
                    label,
                    4.dp.toPx(),
                    y + 3.dp.toPx(),
                    textPaint
                )
            }

            // Vertical grid lines & UTC X axis labels (4 ticks)
            val xTicks = 3
            for (i in 0..xTicks) {
                val frac = i.toFloat() / xTicks.toFloat()
                val x = leftPad + plotWidth * frac
                val tMs = minTimeMs + (frac * timeSpanMs).toLong()
                drawLine(
                    color = gridColor,
                    start = Offset(x, topPad),
                    end = Offset(x, topPad + plotHeight),
                    strokeWidth = 1f
                )
                val label = BatTime.formatUtcAxis(tMs, timeSpanMs)
                val textWidth = textPaint.measureText(label)
                val labelX = (x - textWidth / 2f).coerceIn(leftPad, size.width - textWidth - 4f)
                drawContext.canvas.nativeCanvas.drawText(
                    label,
                    labelX,
                    size.height - 6.dp.toPx(),
                    textPaint
                )
            }

            // Plot border
            drawLine(gridColor, Offset(leftPad, topPad), Offset(leftPad, topPad + plotHeight), 1.5f)
            drawLine(gridColor, Offset(leftPad, topPad + plotHeight), Offset(leftPad + plotWidth, topPad + plotHeight), 1.5f)

            // Draw horizontal Value Markers (dashed threshold lines)
            val dashEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f)
            config.markers.forEach { marker ->
                if (marker.value in minY..maxY) {
                    val my = valueToY(marker.value)
                    val markerColor = Color(marker.colorArgb)
                    drawLine(
                        color = markerColor.copy(alpha = 0.85f),
                        start = Offset(leftPad, my),
                        end = Offset(leftPad + plotWidth, my),
                        strokeWidth = 1.6.dp.toPx(),
                        pathEffect = dashEffect
                    )
                    val markerPaint = android.graphics.Paint().apply {
                        color = markerColor.toArgb()
                        textSize = 10.dp.toPx()
                        isAntiAlias = true
                    }
                    drawContext.canvas.nativeCanvas.drawText(
                        "${marker.label} (${formatAxisValue(marker.value)})",
                        leftPad + 6.dp.toPx(),
                        my - 4.dp.toPx(),
                        markerPaint
                    )
                }
            }

            // Draw each monitor point series
            config.pointNames.forEachIndexed { idx, pointName ->
                val color = SeriesPalette[idx % SeriesPalette.size]
                val samples = seriesData[pointName]
                    .orEmpty()
                    .filter { it.numericValue != null && it.timestampMillis in minTimeMs..maxTimeMs }
                if (samples.isEmpty()) return@forEachIndexed

                // Estimate gap threshold for discontinuous lines
                val gapThresholdMs = if (config.allowLineBreaks && samples.size >= 3) {
                    val deltas = samples.zipWithNext { a, b -> b.timestampMillis - a.timestampMillis }
                        .filter { it > 0L }
                        .sorted()
                    val medianDelta = deltas.getOrNull(deltas.size / 2) ?: (timeSpanMs / 50L)
                    maxOf(medianDelta * 4L, timeSpanMs / 12L)
                } else {
                    Long.MAX_VALUE
                }

                // Lines
                if (config.plotStyle == PlotStyle.LINES || config.plotStyle == PlotStyle.LINES_AND_DOTS) {
                    val path = Path()
                    var prevT: Long? = null
                    for (s in samples) {
                        val x = timeToX(s.timestampMillis)
                        val y = valueToY(s.numericValue!!)
                        if (prevT == null || (s.timestampMillis - prevT) > gapThresholdMs) {
                            path.moveTo(x, y)
                        } else {
                            path.lineTo(x, y)
                        }
                        prevT = s.timestampMillis
                    }
                    drawPath(
                        path = path,
                        color = color,
                        style = Stroke(
                            width = 2.dp.toPx(),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round
                        )
                    )
                }

                // Dots & Alarm highlights
                val drawAllDots = config.plotStyle == PlotStyle.DOTS || config.plotStyle == PlotStyle.LINES_AND_DOTS
                val dotRadius = if (config.plotStyle == PlotStyle.DOTS) 3.dp.toPx() else 2.2.dp.toPx()
                for (s in samples) {
                    val x = timeToX(s.timestampMillis)
                    val y = valueToY(s.numericValue!!)
                    if (drawAllDots) {
                        drawCircle(color = color, radius = dotRadius, center = Offset(x, y))
                    }
                    if (s.isAlarm) {
                        drawCircle(color = alarmDotColor, radius = 4.dp.toPx(), center = Offset(x, y))
                    }
                }
            }

            // Touch crosshair
            touchX?.let { rawX ->
                val clampedX = rawX.coerceIn(leftPad, leftPad + plotWidth)
                drawLine(
                    color = crosshairColor.copy(alpha = 0.8f),
                    start = Offset(clampedX, topPad),
                    end = Offset(clampedX, topPad + plotHeight),
                    strokeWidth = 1.5.dp.toPx()
                )
            }
        }
    }
}

private fun computeScrubReadout(
    x: Float,
    canvasWidth: Float,
    leftPadPx: Float,
    rightPadPx: Float,
    minTimeMs: Long,
    timeSpanMs: Long,
    pointNames: List<String>,
    seriesData: Map<String, List<PointSample>>
): ScrubReadout {
    val plotWidth = (canvasWidth - leftPadPx - rightPadPx).coerceAtLeast(1f)
    val frac = ((x - leftPadPx) / plotWidth).coerceIn(0f, 1f)
    val targetTimeMs = minTimeMs + (frac * timeSpanMs).toLong()

    val values = pointNames.mapIndexed { idx, name ->
        val color = SeriesPalette[idx % SeriesPalette.size]
        val samples = seriesData[name].orEmpty()
        val nearest = samples.minByOrNull { abs(it.timestampMillis - targetTimeMs) }
        Triple(name, nearest, color)
    }
    return ScrubReadout(timestampMillis = targetTimeMs, values = values)
}

private fun formatAxisValue(v: Double): String {
    val absV = abs(v)
    return when {
        absV >= 1000.0 -> String.format(Locale.US, "%.0f", v)
        absV >= 10.0 -> String.format(Locale.US, "%.1f", v)
        absV >= 1.0 -> String.format(Locale.US, "%.2f", v)
        else -> String.format(Locale.US, "%.3f", v)
    }
}
