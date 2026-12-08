package com.sudiplun.notes

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Draws a row of rounded bars from 0..1 amplitudes, newest values on the right. Missing values are
 * drawn as a short baseline, so the wave is visible before the first sample arrives.
 */
@Composable
fun WaveBars(
    samples: FloatArray,
    modifier: Modifier = Modifier,
    height: Dp = 32.dp,
    barCount: Int = 32,
    progress: Float? = null,
    activeColor: Color = MaterialTheme.colorScheme.primary,
    idleColor: Color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
) {
    Canvas(modifier = modifier.height(height)) {
        val count = barCount.coerceAtLeast(1)
        val slot = size.width / count
        val stroke = (slot * 0.6f).coerceAtLeast(1f)
        val first = (samples.size - count).coerceAtLeast(0)
        val playedWidth = progress?.let { it.coerceIn(0f, 1f) * size.width }
        for (i in 0 until count) {
            val sampleIndex = first + i
            val value =
                if (sampleIndex >= 0 && sampleIndex < samples.size) {
                    samples[sampleIndex].coerceIn(0.05f, 1f)
                } else {
                    BASELINE
                }
            val barHeight = (size.height * value).coerceAtLeast(3.dp.toPx())
            val x = slot * i + slot / 2f
            val top = (size.height - barHeight) / 2f
            val color = if (playedWidth != null && x > playedWidth) idleColor else activeColor
            drawLine(
                color = color,
                start = Offset(x, top),
                end = Offset(x, top + barHeight),
                strokeWidth = stroke,
                cap = StrokeCap.Round,
            )
        }
    }
}

private const val BASELINE = 0.08f
