package com.soloprono.motorsonar.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.soloprono.motorsonar.ui.theme.AmberOrange
import com.soloprono.motorsonar.ui.theme.SafeGreen
import kotlin.math.sin

@Composable
fun RealtimeAudioVisualizer(
    amplitude: Int,
    isRecording: Boolean,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "audio_visualizer")
    val phase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 6.28318f,
        animationSpec = infiniteRepeatable(
            animation = tween(1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "phase_anim"
    )

    // Normalize amplitude from 0..32767 to 0f..1f
    val normalizedAmp = remember(amplitude) {
        (amplitude / 25000f).coerceIn(0.05f, 1f)
    }

    val smoothedAmp by animateFloatAsState(
        targetValue = if (isRecording) normalizedAmp else 0.05f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "smoothed_amp"
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(130.dp)
            .background(
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = RoundedCornerShape(16.dp)
            )
            .padding(12.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Live Status Header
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
                                color = if (isRecording) Color.Red else SafeGreen,
                                shape = androidx.compose.foundation.shape.CircleShape
                            )
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (isRecording) "LIVE ENGINE SPECTRUM" else "AUDIO SENSOR READY",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Black,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        letterSpacing = 1.sp
                    )
                }

                val dbValue = (45 + (smoothedAmp * 40)).toInt()
                Text(
                    text = "$dbValue dB SPL",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = AmberOrange
                )
            }

            // Interactive Canvas Waveform & Frequency Spectrum Bars
            val primaryColor = MaterialTheme.colorScheme.primary
            val secondaryColor = MaterialTheme.colorScheme.secondary
            val surfaceContainerColor = MaterialTheme.colorScheme.surfaceContainer

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(75.dp)
            ) {
                val width = size.width
                val height = size.height
                val centerY = height / 2f

                // Draw Background Grid Lines
                val gridLineCount = 4
                for (i in 1..gridLineCount) {
                    val yPos = height * (i / (gridLineCount + 1f))
                    drawLine(
                        color = secondaryColor.copy(alpha = 0.15f),
                        start = Offset(0f, yPos),
                        end = Offset(width, yPos),
                        strokeWidth = 1f
                    )
                }

                // Spectrum Bar Visualizer
                val barCount = 32
                val barSpacing = 4.dp.toPx()
                val totalSpacing = barSpacing * (barCount - 1)
                val barWidth = (width - totalSpacing) / barCount

                for (i in 0 until barCount) {
                    val x = i * (barWidth + barSpacing)
                    // Create realistic frequency spectrum curve
                    val freqMultiplier = sin((i.toFloat() / barCount) * 3.14159f)
                    val waveFactor = sin(phase + (i * 0.3f))
                    val barHeightFraction = ((freqMultiplier * 0.7f + waveFactor * 0.3f) * smoothedAmp).coerceIn(0.08f, 1f)
                    val barHeight = height * 0.85f * barHeightFraction

                    val barTop = centerY - (barHeight / 2f)

                    val barColor = if (i % 3 == 0) AmberOrange else primaryColor

                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                barColor,
                                barColor.copy(alpha = 0.4f)
                            )
                        ),
                        topLeft = Offset(x, barTop),
                        size = Size(barWidth, barHeight),
                        cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
                    )
                }

                // Oscilloscope Overlay Wave Line
                val wavePath = Path()
                wavePath.moveTo(0f, centerY)

                for (x in 0..width.toInt() step 6) {
                    val normX = x / width
                    val sineVal = sin((normX * 12.5f) + phase)
                    val waveY = centerY + (sineVal * (height * 0.35f * smoothedAmp))
                    wavePath.lineTo(x.toFloat(), waveY)
                }

                drawPath(
                    path = wavePath,
                    color = Color.White.copy(alpha = 0.7f),
                    style = Stroke(width = 2.dp.toPx())
                )
            }

            Text(
                text = "Real-time acoustic harmonics & engine frequency response",
                fontSize = 9.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
            )
        }
    }
}
