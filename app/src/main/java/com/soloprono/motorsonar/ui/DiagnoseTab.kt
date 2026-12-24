package com.soloprono.motorsonar.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.soloprono.motorsonar.R
import com.soloprono.motorsonar.audio.EngineSoundProcessor
import com.soloprono.motorsonar.ui.theme.AlertRed
import com.soloprono.motorsonar.ui.theme.AmberOrange
import com.soloprono.motorsonar.ui.theme.MonoFontFamily
import com.soloprono.motorsonar.util.MaintenanceAlertManager
import kotlin.math.ceil

@Composable
fun DiagnoseTab(
    viewModel: EngineSoundViewModel,
    hasMicPermission: Boolean,
    onRequestPermission: () -> Unit,
    onOpenVehicleSelection: () -> Unit,
    onOpenCameraScan: () -> Unit = {},
    onOpenMechanicsFinder: () -> Unit = {},
    onOpenMaintenancePlanner: () -> Unit = {}
) {
    val context = LocalContext.current
    val vehicleName by viewModel.vehicleName.collectAsStateWithLifecycle()
    val vehicleType by viewModel.vehicleType.collectAsStateWithLifecycle()
    val isScanning by viewModel.isScanning.collectAsStateWithLifecycle()
    val scanProgress by viewModel.scanProgress.collectAsStateWithLifecycle()
    val amplitude by viewModel.amplitudeFlow.collectAsStateWithLifecycle()
    val spectrumBands by viewModel.spectrumBands.collectAsStateWithLifecycle()
    val dominantFreqHz by viewModel.dominantFreqHz.collectAsStateWithLifecycle()
    val detectedDb by viewModel.detectedDb.collectAsStateWithLifecycle()
    val detectedRpm by viewModel.detectedRpm.collectAsStateWithLifecycle()
    val statusText by viewModel.statusText.collectAsStateWithLifecycle()
    val isCustomBaselineRequested by viewModel.isCustomBaselineRequested.collectAsStateWithLifecycle()
    val dueMaintenanceItems by viewModel.dueMaintenanceItems.collectAsStateWithLifecycle()
    val unitsOfMeasurement by viewModel.unitsOfMeasurement.collectAsStateWithLifecycle()
    val isAiAnalyzingAudio by viewModel.isAiAnalyzingAudio.collectAsStateWithLifecycle()
    val scanError by viewModel.scanError.collectAsStateWithLifecycle()
    val pendingRetry by viewModel.pendingAudioAnalysis.collectAsStateWithLifecycle()
    val currentTag by viewModel.currentRecordingTag.collectAsStateWithLifecycle()
    val currentNotes by viewModel.currentRecordingNotes.collectAsStateWithLifecycle()

    var showOnboarding by remember { mutableStateOf(false) }
    var showOptionalDetails by remember { mutableStateOf(false) }

    val distanceUnit = if (unitsOfMeasurement == "Imperial") "mi" else "km"
    val totalSec = (EngineSoundProcessor.SCAN_DURATION_MS / 1000f)
    val remainingSec = ceil((1f - scanProgress) * totalSec).toInt().coerceIn(0, totalSec.toInt())

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Minimal clean header (App Name + Vehicle Pill)
        AppHeader(
            title = appString(R.string.app_name),
            vehicleName = vehicleName,
            vehicleType = vehicleType,
            onOpenVehicleSelection = onOpenVehicleSelection
        )

        // Subtle Due Service Reminder Banner (only visible when something is actually due/overdue)
        if (dueMaintenanceItems.isNotEmpty() && !isScanning) {
            val topDue = dueMaintenanceItems.first()
            val hasOverdue = dueMaintenanceItems.any { it.isOverdue }
            val containerColor = if (hasOverdue) {
                MaterialTheme.colorScheme.errorContainer
            } else {
                MaterialTheme.colorScheme.secondaryContainer
            }
            val contentColor = if (hasOverdue) {
                MaterialTheme.colorScheme.onErrorContainer
            } else {
                MaterialTheme.colorScheme.onSecondaryContainer
            }

            Spacer(modifier = Modifier.height(16.dp))
            Card(
                onClick = onOpenMaintenancePlanner,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("due_maintenance_banner"),
                colors = CardDefaults.cardColors(containerColor = containerColor),
                shape = RoundedCornerShape(14.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (hasOverdue) Icons.Default.Warning else Icons.Default.NotificationsActive,
                        contentDescription = null,
                        tint = contentColor,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${topDue.activity.vehicleName} · ${topDue.activity.title}",
                            style = MaterialTheme.typography.titleSmall,
                            color = contentColor
                        )
                        val summary = MaintenanceAlertManager.formatDueSummary(context, topDue, distanceUnit)
                        val extra = if (dueMaintenanceItems.size > 1) " (+${dueMaintenanceItems.size - 1})" else ""
                        Text(
                            text = "$summary$extra",
                            style = MaterialTheme.typography.bodySmall,
                            color = contentColor.copy(alpha = 0.85f)
                        )
                    }
                    Text(
                        text = appString(R.string.due_maintenance_view_planner),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = contentColor
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(28.dp))

        // Hero Listen to Engine Button
        Box(
            modifier = Modifier.size(236.dp),
            contentAlignment = Alignment.Center
        ) {
            val infiniteTransition = rememberInfiniteTransition(label = "listen_pulse")
            val ringScale by infiniteTransition.animateFloat(
                initialValue = 0.92f,
                targetValue = 1.24f,
                animationSpec = infiniteRepeatable(
                    animation = tween(1800, easing = LinearEasing),
                    repeatMode = RepeatMode.Restart
                ),
                label = "ring_scale"
            )
            val ringAlpha by infiniteTransition.animateFloat(
                initialValue = 0.45f,
                targetValue = 0f,
                animationSpec = infiniteRepeatable(
                    animation = tween(1800, easing = LinearEasing),
                    repeatMode = RepeatMode.Restart
                ),
                label = "ring_alpha"
            )

            if (isScanning) {
                Box(
                    modifier = Modifier
                        .size(188.dp)
                        .drawBehind {
                            drawCircle(
                                color = AmberOrange.copy(alpha = ringAlpha),
                                radius = size.minDimension / 2f * ringScale,
                                style = Stroke(width = (2.5f + amplitude * 3f).dp.toPx())
                            )
                        }
                )
            }

            val buttonScale by animateFloatAsState(
                targetValue = if (isScanning) 1f + amplitude * 0.08f else 1f,
                animationSpec = spring(dampingRatio = 0.7f, stiffness = 500f),
                label = "hero_btn_scale"
            )

            val dialBg = MaterialTheme.colorScheme.surfaceContainerHigh
            val dialBorder = MaterialTheme.colorScheme.outlineVariant
            val primaryCol = MaterialTheme.colorScheme.primary

            Box(
                modifier = Modifier
                    .size(192.dp)
                    .graphicsLayer {
                        scaleX = buttonScale
                        scaleY = buttonScale
                    }
                    .background(dialBg, CircleShape)
                    .border(
                        BorderStroke(
                            width = if (isScanning) 3.dp else 2.dp,
                            brush = if (isScanning) {
                                Brush.sweepGradient(listOf(primaryCol.copy(alpha = 0.25f), primaryCol, primaryCol.copy(alpha = 0.25f)))
                            } else {
                                Brush.linearGradient(listOf(primaryCol.copy(alpha = 0.55f), dialBorder))
                            }
                        ),
                        CircleShape
                    )
                    .clip(CircleShape)
                    .clickable(enabled = !isAiAnalyzingAudio) {
                        if (isScanning) {
                            viewModel.stopScanning()
                        } else if (!OnboardingPrefs.isOnboardingCompleted(context)) {
                            showOnboarding = true
                        } else if (hasMicPermission) {
                            viewModel.startScanning(context)
                        } else {
                            onRequestPermission()
                        }
                    }
                    .testTag("scan_button"),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(16.dp)
                ) {
                    Icon(
                        imageVector = if (isScanning) Icons.Default.Stop else Icons.Default.Mic,
                        contentDescription = if (isScanning) appString(R.string.stop_scan) else appString(R.string.check_hero_cta),
                        tint = if (isScanning) AlertRed else primaryCol,
                        modifier = Modifier.size(44.dp)
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = if (isScanning) appString(R.string.stop_scan) else appString(R.string.check_hero_cta),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center
                    )
                    if (isScanning) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = appString(R.string.check_hero_listening, remainingSec),
                            fontFamily = MonoFontFamily,
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            if (isScanning) {
                CircularProgressIndicator(
                    progress = { scanProgress },
                    modifier = Modifier.size(210.dp),
                    color = primaryCol,
                    strokeWidth = 3.dp
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Plain-English status helper
        val helperText = when {
            isScanning -> statusText.ifBlank { appString(R.string.check_hero_listening, remainingSec) }
            isAiAnalyzingAudio -> appString(R.string.ai_analyzing_engine_audio)
            else -> appString(R.string.check_hero_idle_hint)
        }
        Text(
            text = helperText,
            style = MaterialTheme.typography.bodyMedium,
            color = if (isScanning) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 12.dp)
        )

        if (isScanning && detectedRpm > 0) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "~$detectedRpm RPM",
                fontFamily = MonoFontFamily,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Spacer(modifier = Modifier.height(20.dp))

        // Minimal Real-Time FFT Spectrum Bar
        RealtimeAudioVisualizer(
            spectrumBands = spectrumBands,
            isRecording = isScanning,
            measuredDb = detectedDb,
            dominantFreqHz = dominantFreqHz,
            modifier = Modifier.fillMaxWidth()
        )

        // Gemini AI Audio Processing Card
        if (isAiAnalyzingAudio) {
            Spacer(modifier = Modifier.height(16.dp))
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("ai_analyzing_card"),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                shape = RoundedCornerShape(16.dp)
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        strokeWidth = 2.5.dp,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Spacer(modifier = Modifier.width(14.dp))
                    Column {
                        Text(
                            text = appString(R.string.ai_analyzing_engine_audio),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Text(
                            text = appString(R.string.ai_analyzing_engine_audio_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                        )
                    }
                }
            }
        }

        // Transparent Error Banner with Offline Retry
        if (!scanError.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(16.dp))
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("scan_error_card"),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.Top) {
                        Icon(
                            imageVector = Icons.Default.ErrorOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = scanError ?: "",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            if (pendingRetry != null) {
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = appString(R.string.retry_analysis_saved_hint),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.8f)
                                )
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        if (pendingRetry != null) {
                            TextButton(
                                onClick = { viewModel.retryPendingAnalysis(context) },
                                enabled = !isAiAnalyzingAudio,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("retry_analysis_button")
                            ) {
                                Text(
                                    text = appString(R.string.retry),
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        TextButton(
                            onClick = {
                                if (pendingRetry != null) viewModel.discardPendingAnalysis()
                                else viewModel.clearScanError()
                            },
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text(
                                text = appString(R.string.dismiss),
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(18.dp))

        // Clean 2-button quick tools row: Photo Check & Find Mechanic
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OutlinedCard(
                onClick = onOpenCameraScan,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 56.dp)
                    .testTag("open_camera_scan_card"),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.CameraAlt,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = appString(R.string.check_photo_action),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            OutlinedCard(
                onClick = onOpenMechanicsFinder,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 56.dp)
                    .testTag("open_mechanics_finder_card"),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Place,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = appString(R.string.check_mechanic_action),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Tucked-away Optional Details (condition tag, notes, save as healthy reference)
        TextButton(
            onClick = { showOptionalDetails = !showOptionalDetails },
            modifier = Modifier
                .heightIn(min = 48.dp)
                .testTag("toggle_optional_details_button")
        ) {
            Text(
                text = if (showOptionalDetails) {
                    appString(R.string.check_hide_details)
                } else {
                    appString(R.string.check_add_details)
                },
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.width(4.dp))
            Icon(
                imageVector = if (showOptionalDetails) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }

        AnimatedVisibility(
            visible = showOptionalDetails || currentNotes.isNotBlank() || isCustomBaselineRequested,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically()
        ) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    val presetTags = listOf(
                        appString(R.string.tag_cold_start),
                        appString(R.string.tag_idling),
                        appString(R.string.tag_accelerating),
                        appString(R.string.tag_warm_engine)
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        presetTags.forEach { tag ->
                            val selected = currentTag == tag
                            FilterChip(
                                selected = selected,
                                onClick = { viewModel.setRecordingTag(if (selected) "" else tag) },
                                label = { Text(tag, fontSize = 12.sp) }
                            )
                        }
                    }

                    OutlinedTextField(
                        value = currentNotes,
                        onValueChange = { viewModel.setRecordingNotes(it) },
                        label = { Text(appString(R.string.diagnostic_context_notes)) },
                        placeholder = { Text(appString(R.string.scan_context_placeholder)) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("scan_context_notes_input"),
                        minLines = 2,
                        maxLines = 3,
                        shape = RoundedCornerShape(12.dp)
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = appString(R.string.check_save_reference_label),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = appString(R.string.check_save_reference_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Switch(
                            checked = isCustomBaselineRequested,
                            onCheckedChange = { viewModel.setBaselineRequest(it) },
                            modifier = Modifier.testTag("baseline_toggle_switch")
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(24.dp))
    }

    if (showOnboarding) {
        AcousticCaptureOnboarding(
            onDismiss = {
                OnboardingPrefs.setOnboardingCompleted(context, true)
                showOnboarding = false
                if (hasMicPermission) {
                    viewModel.startScanning(context)
                } else {
                    onRequestPermission()
                }
            },
            onComplete = {
                OnboardingPrefs.setOnboardingCompleted(context, true)
                showOnboarding = false
                if (hasMicPermission) {
                    viewModel.startScanning(context)
                } else {
                    onRequestPermission()
                }
            }
        )
    }
}
