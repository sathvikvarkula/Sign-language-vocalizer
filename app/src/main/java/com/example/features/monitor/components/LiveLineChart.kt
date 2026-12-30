package com.example.features.monitor.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.example.ui.theme.LocalSignVocalColors

data class ChartSeries(
    val label: String,
    val color: Color,
    val values: List<Float>
)

@Composable
fun LiveLineChart(
    timestampsMs: List<Double>,
    series: List<ChartSeries>,
    minY: Float,
    maxY: Float,
    modifier: Modifier = Modifier
) {
    val customColors = LocalSignVocalColors.current
    val gridColor = customColors.cardBorder

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(74.dp)
        ) {
            val width = size.width
            val height = size.height
            if (width <= 0f || height <= 0f) return@Canvas

            // Baseline zero/mid guide
            val midY = height * 0.5f
            drawLine(
                color = gridColor,
                start = Offset(0f, midY),
                end = Offset(width, midY),
                strokeWidth = 1.dp.toPx()
            )
            drawLine(
                color = gridColor.copy(alpha = 0.6f),
                start = Offset(0f, height - 1f),
                end = Offset(width, height - 1f),
                strokeWidth = 1.dp.toPx()
            )

            if (timestampsMs.size < 2) return@Canvas
            val maxTime = timestampsMs.last()
            val minTime = maxTime - 5_000.0
            val rangeY = (maxY - minY).coerceAtLeast(0.001f)

            series.forEach { line ->
                if (line.values.size != timestampsMs.size) return@forEach
                val path = Path()
                var started = false
                for (i in timestampsMs.indices) {
                    val t = timestampsMs[i]
                    if (t < minTime - 200.0) continue
                    val xNorm = ((t - minTime) / 5_000.0).toFloat().coerceIn(0f, 1f)
                    val yNorm = ((line.values[i] - minY) / rangeY).coerceIn(0f, 1f)
                    val x = xNorm * width
                    val y = height - (yNorm * (height - 4.dp.toPx()) + 2.dp.toPx())
                    if (!started) {
                        path.moveTo(x, y)
                        started = true
                    } else {
                        path.lineTo(x, y)
                    }
                }
                if (started) {
                    drawPath(
                        path = path,
                        color = line.color,
                        style = Stroke(
                            width = 2.dp.toPx(),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round
                        )
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Last 5 s",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                series.forEach { item ->
                    Text(
                        text = item.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = item.color,
                        maxLines = 1
                    )
                }
            }
        }
    }
}
