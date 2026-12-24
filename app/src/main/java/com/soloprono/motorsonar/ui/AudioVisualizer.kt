package com.soloprono.motorsonar.ui

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.soloprono.motorsonar.R
import com.soloprono.motorsonar.ui.theme.AlertRed
import com.soloprono.motorsonar.ui.theme.AmberOrange
import com.soloprono.motorsonar.ui.theme.MonoFontFamily
import com.soloprono.motorsonar.ui.theme.SafeGreen

/**
 * Clean, minimal live acoustic visualizer powered by real 32-band FFT spectrum data.
 */
@Composable
fun RealtimeAudioVisualizer(
    spectrumBands: List<Float>,
    isRecording: Boolean,
    measuredDb: Float = 0f,
    dominantFreqHz: Float = 0f,
    modifier: Modifier = Modifier
) {
    val barCount = 28
    val primaryColor = MaterialTheme.colorScheme.primary
    val surfaceColor = MaterialTheme.colorScheme.surfaceContainer
    val inactiveBarColor = MaterialTheme.colorScheme.outlineVariant

    // Smoothly animate overall energy floor
    val activeScale by animateFloatAsState(
        targetValue = if (isRecording) 1f else 0f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "fft_active_scale"
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(surfaceColor, RoundedCornerShape(16.dp))
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .background(
                            color = if (isRecording) AlertRed else SafeGreen,
                            shape = CircleShape
                        )
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (isRecording) {
                        appString(R.string.visualizer_live_spectrum)
                    } else {
                        appString(R.string.visualizer_sensor_ready)
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.SemiBold
                )
            }

            if (isRecording && measuredDb > 0f) {
                val readout = buildString {
                    append("${measuredDb.toInt()} dB")
                    if (dominantFreqHz >= 40f) {
                        append(" · ${dominantFreqHz.toInt()} Hz")
                    }
                }
                Text(
                    text = readout,
                    fontSize = 12.sp,
                    fontFamily = MonoFontFamily,
                    fontWeight = FontWeight.Bold,
                    color = primaryColor
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
        ) {
            val width = size.width
            val height = size.height
            val centerY = height / 2f
            val spacing = 4.dp.toPx()
            val barWidth = ((width - spacing * (barCount - 1)) / barCount).coerceAtLeast(2f)

            for (i in 0 until barCount) {
                val x = i * (barWidth + spacing)
                val bandIdx = if (spectrumBands.isNotEmpty()) {
                    ((i.toFloat() / barCount) * spectrumBands.size).toInt().coerceIn(0, spectrumBands.lastIndex)
                } else {
                    0
                }
                val rawLevel = if (isRecording && spectrumBands.isNotEmpty()) {
                    spectrumBands[bandIdx].coerceIn(0.08f, 1f)
                } else {
                    0.10f
                }

                val displayLevel = (0.10f + (rawLevel - 0.10f) * activeScale).coerceIn(0.08f, 1f)
                val barHeight = (height * 0.88f * displayLevel).coerceAtLeast(5.dp.toPx())
                val barTop = centerY - barHeight / 2f

                val barColor: Color = when {
                    !isRecording -> inactiveBarColor
                    i >= (barCount * 0.72f).toInt() && rawLevel > 0.65f -> AlertRed
                    i < (barCount * 0.30f).toInt() -> AmberOrange
                    else -> primaryColor
                }

                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(barColor, barColor.copy(alpha = 0.45f))
                    ),
                    topLeft = Offset(x, barTop),
                    size = Size(barWidth, barHeight),
                    cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
                )
            }
        }
    }
}
