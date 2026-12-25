package com.soloprono.motorsonar.ui

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.soloprono.motorsonar.R
import com.soloprono.motorsonar.data.EngineScan
import com.soloprono.motorsonar.data.TranslationManager
import com.soloprono.motorsonar.ui.theme.AlertRed
import com.soloprono.motorsonar.ui.theme.AmberOrange
import com.soloprono.motorsonar.ui.theme.MonoFontFamily
import com.soloprono.motorsonar.ui.theme.SafeGreen
import com.soloprono.motorsonar.ui.theme.WarnYellow
import com.soloprono.motorsonar.util.PdfReportGenerator
import com.soloprono.motorsonar.util.RepairCostEstimator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReportDetailsScreen(
    scan: EngineScan,
    viewModel: EngineSoundViewModel,
    onClose: () -> Unit,
    onOpenMechanicsFinder: () -> Unit = {}
) {
    val context = LocalContext.current
    val isPlayingAudio by viewModel.isPlayingAudio.collectAsStateWithLifecycle()
    val aiInsight by viewModel.aiInsight.collectAsStateWithLifecycle()
    val isAiLoading by viewModel.isAiLoading.collectAsStateWithLifecycle()
    val activeVehicle by viewModel.activeVehicle.collectAsStateWithLifecycle()
    val unitsOfMeasurement by viewModel.unitsOfMeasurement.collectAsStateWithLifecycle()
    val selectedLanguage by TranslationManager.selectedLanguage.collectAsStateWithLifecycle()
    val coroutineScope = rememberCoroutineScope()

    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose { viewModel.stopAudio() }
    }

    var showOverflowMenu by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showCostCustomizer by remember { mutableStateOf(false) }
    var isExportingPdf by remember { mutableStateOf(false) }
    var selectedQuality by remember { mutableStateOf(RepairCostEstimator.PartsQuality.STANDARD) }
    var hourlyRate by remember { mutableFloatStateOf(110f) }

    val hasAudioFile = remember(scan.audioFilePath) {
        !scan.audioFilePath.isNullOrBlank() && File(scan.audioFilePath).exists()
    }
    val dateFormat = remember(selectedLanguage) {
        SimpleDateFormat("MMM d, yyyy · h:mm a", Locale.forLanguageTag(selectedLanguage))
    }

    val statusColor = when {
        scan.urgency == "STOP_DRIVING" || scan.healthScore < 60 -> AlertRed
        scan.urgency == "SCHEDULE_CHECK" || scan.healthScore < 85 -> WarnYellow
        else -> SafeGreen
    }
    val statusLabel = when {
        scan.urgency == "STOP_DRIVING" || scan.healthScore < 60 -> appString(R.string.status_urgent_plain)
        scan.urgency == "SCHEDULE_CHECK" || scan.healthScore < 85 -> appString(R.string.status_attention_plain)
        else -> appString(R.string.status_healthy_plain)
    }

    val costSim = remember(scan.issueName, scan.repairCostEstimate, selectedQuality, hourlyRate) {
        RepairCostEstimator.simulate(
            issueName = scan.issueName,
            quality = selectedQuality,
            laborRate = hourlyRate.roundToInt(),
            aiEstimateRange = scan.repairCostEstimate
        )
    }

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                Column {
                    Text(
                        text = scan.vehicleName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = dateFormat.format(Date(scan.timestamp)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            navigationIcon = {
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.testTag("report_back_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = appString(R.string.close))
                }
            },
            actions = {
                Box {
                    IconButton(
                        onClick = { showOverflowMenu = true },
                        modifier = Modifier.testTag("report_overflow_button")
                    ) {
                        Icon(Icons.Default.MoreVert, contentDescription = appString(R.string.report_more_options))
                    }
                    DropdownMenu(
                        expanded = showOverflowMenu,
                        onDismissRequest = { showOverflowMenu = false }
                    ) {
                        if (!scan.isBaseline) {
                            val refSetMsg = appString(R.string.baseline_updated_toast)
                            DropdownMenuItem(
                                text = { Text(appString(R.string.set_as_baseline_action)) },
                                leadingIcon = { Icon(Icons.Default.Star, contentDescription = null) },
                                onClick = {
                                    showOverflowMenu = false
                                    viewModel.promoteScanToBaseline(scan)
                                    Toast.makeText(context, refSetMsg, Toast.LENGTH_SHORT).show()
                                }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text(appString(R.string.report_ask_ai_more)) },
                            leadingIcon = { Icon(Icons.Default.AutoAwesome, contentDescription = null) },
                            onClick = {
                                showOverflowMenu = false
                                viewModel.fetchAiInsight(context, scan)
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(appString(R.string.delete_action), color = AlertRed) },
                            leadingIcon = { Icon(Icons.Default.DeleteOutline, contentDescription = null, tint = AlertRed) },
                            onClick = {
                                showOverflowMenu = false
                                showDeleteConfirm = true
                            }
                        )
                    }
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // 1. Plain-English Verdict Card
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("report_verdict_card"),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, statusColor.copy(alpha = 0.45f)),
                shape = RoundedCornerShape(18.dp)
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            color = statusColor.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(999.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = if (statusColor == SafeGreen) Icons.Default.CheckCircle else Icons.Default.Warning,
                                    contentDescription = null,
                                    tint = statusColor,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = statusLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = statusColor
                                )
                            }
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (scan.isBaseline) {
                                Icon(
                                    imageVector = Icons.Default.Star,
                                    contentDescription = appString(R.string.logbook_reference_badge),
                                    tint = AmberOrange,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                            }
                            Text(
                                text = "${scan.healthScore}/100",
                                fontFamily = MonoFontFamily,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = statusColor
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Text(
                        text = scan.issueName,
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    if (scan.issueDescription.isNotBlank()) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = scan.issueDescription,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    if (hasAudioFile) {
                        Spacer(modifier = Modifier.height(14.dp))
                        OutlinedButton(
                            onClick = { viewModel.toggleAudioPlayback(scan.audioFilePath) },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("play_filtered_audio"),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(
                                imageVector = if (isPlayingAudio) Icons.Default.Stop else Icons.Default.PlayArrow,
                                contentDescription = null,
                                tint = if (isPlayingAudio) AlertRed else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isPlayingAudio) appString(R.string.stop_sound) else appString(R.string.play_noise),
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }

            // 2. What to Do Next & What to Tell Your Mechanic
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                shape = RoundedCornerShape(18.dp)
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = appString(R.string.report_what_to_do),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    if (scan.mechanicRecommendation.isNotBlank()) {
                        Text(
                            text = scan.mechanicRecommendation,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    if (scan.mechanicPhrase.isNotBlank()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(12.dp))
                                .padding(12.dp)
                        ) {
                            Text(
                                text = appString(R.string.report_tell_mechanic),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "\"${scan.mechanicPhrase}\"",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    // Simple Repair Cost Summary + Expandable Customizer
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = appString(R.string.report_estimated_cost),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = costSim.formattedRange,
                                fontFamily = MonoFontFamily,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }

                        if (costSim.totalCost > 0.0) {
                            TextButton(
                                onClick = { showCostCustomizer = !showCostCustomizer },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text(appString(R.string.report_adjust_estimate), fontSize = 12.sp)
                                Icon(
                                    imageVector = if (showCostCustomizer) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }

                    AnimatedVisibility(visible = showCostCustomizer && costSim.totalCost > 0.0) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            val qualityLabels = mapOf(
                                RepairCostEstimator.PartsQuality.BUDGET to appString(R.string.parts_quality_budget),
                                RepairCostEstimator.PartsQuality.STANDARD to appString(R.string.parts_quality_standard),
                                RepairCostEstimator.PartsQuality.OEM to appString(R.string.parts_quality_oem)
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                RepairCostEstimator.PartsQuality.entries.forEach { quality ->
                                    FilterChip(
                                        selected = selectedQuality == quality,
                                        onClick = { selectedQuality = quality },
                                        label = { Text(qualityLabels[quality] ?: quality.label, fontSize = 11.sp) }
                                    )
                                }
                            }
                            Text(
                                text = appString(R.string.hourly_labor_rate_value, hourlyRate.roundToInt()),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Slider(
                                value = hourlyRate,
                                onValueChange = { hourlyRate = it },
                                valueRange = 60f..220f
                            )
                            Text(
                                text = "${appString(R.string.parts_label_value, costSim.formattedParts)} · ${appString(R.string.labor_label_value, costSim.formattedLabor, costSim.standardHours)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // 3. Optional Deeper AI Explanation (only visible when requested)
            if (isAiLoading || !aiInsight.isNullOrBlank()) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = appString(R.string.report_ask_ai_more),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        if (isAiLoading) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = appString(R.string.analyzing),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        } else {
                            Text(
                                text = aiInsight.orEmpty(),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // 4. Primary Bottom Actions: Find Mechanic + Share PDF
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Button(
                    onClick = onOpenMechanicsFinder,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 50.dp)
                        .testTag("report_find_mechanic_button"),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Default.Place, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(appString(R.string.check_mechanic_action), fontWeight = FontWeight.Bold)
                }

                val pdfFailedMsg = appString(R.string.pdf_failed_toast)
                OutlinedButton(
                    enabled = !isExportingPdf,
                    onClick = {
                        isExportingPdf = true
                        coroutineScope.launch {
                            val pdf = withContext(Dispatchers.IO) {
                                PdfReportGenerator.generatePdfReport(
                                    context = context,
                                    scan = scan,
                                    vehicleProfile = activeVehicle,
                                    unitsOfMeasurement = unitsOfMeasurement,
                                    aiExpertInsight = aiInsight
                                )
                            }
                            isExportingPdf = false
                            if (pdf != null) {
                                PdfReportGenerator.sharePdfReport(context, pdf)
                            } else {
                                Toast.makeText(context, pdfFailedMsg, Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 50.dp)
                        .testTag("report_share_pdf_button"),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    if (isExportingPdf) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(appString(R.string.export_pdf_report), fontWeight = FontWeight.SemiBold)
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text(appString(R.string.delete_diagnostic_scan), fontWeight = FontWeight.Bold) },
            text = { Text(appString(R.string.delete_confirm_desc)) },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteConfirm = false
                        viewModel.deleteScan(scan.id)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(appString(R.string.delete_action), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showDeleteConfirm = false },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(appString(R.string.cancel))
                }
            }
        )
    }
}
