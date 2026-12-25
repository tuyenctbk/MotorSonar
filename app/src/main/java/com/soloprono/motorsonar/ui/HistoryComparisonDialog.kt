package com.soloprono.motorsonar.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CompareArrows
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.soloprono.motorsonar.R
import com.soloprono.motorsonar.data.EngineScan
import com.soloprono.motorsonar.data.TranslationManager
import com.soloprono.motorsonar.ui.theme.AlertRed
import com.soloprono.motorsonar.ui.theme.AmberOrange
import com.soloprono.motorsonar.ui.theme.SafeGreen
import com.soloprono.motorsonar.ui.theme.WarnYellow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

private fun extractNoiseDb(scan: EngineScan): Float {
    val regex = Regex("""(\d+(?:[.,]\d+)?)\s*dB""", RegexOption.IGNORE_CASE)
    val match = regex.find(scan.rawAudioAnalysisSummary)
    return match?.groupValues?.get(1)?.replace(',', '.')?.toFloatOrNull()
        ?: (70f + (100 - scan.healthScore) * 0.25f)
}

private fun extractNoiseRpm(scan: EngineScan): Int {
    val regex = Regex("""(\d+)\s*RPM""", RegexOption.IGNORE_CASE)
    val match = regex.find(scan.rawAudioAnalysisSummary)
    return match?.groupValues?.get(1)?.toIntOrNull() ?: 1200
}

@Composable
fun EngineNoiseComparisonDialog(
    scans: List<EngineScan>,
    onDismiss: () -> Unit,
    onSelectScan: (EngineScan) -> Unit
) {
    if (scans.size < 2) return

    val sortedScans = remember(scans) { scans.sortedBy { it.timestamp } }
    var scan1Index by remember { mutableIntStateOf(0) }
    var scan2Index by remember { mutableIntStateOf(sortedScans.lastIndex) }

    val scan1 = sortedScans.getOrElse(scan1Index) { sortedScans.first() }
    val scan2 = sortedScans.getOrElse(scan2Index) { sortedScans.last() }

    val scan1Db = extractNoiseDb(scan1)
    val scan2Db = extractNoiseDb(scan2)
    val scan1Rpm = extractNoiseRpm(scan1)
    val scan2Rpm = extractNoiseRpm(scan2)

    val dbDelta = scan2Db - scan1Db
    val rpmDelta = scan2Rpm - scan1Rpm
    val healthDelta = scan2.healthScore - scan1.healthScore

    val selectedLang by TranslationManager.selectedLanguage.collectAsStateWithLifecycle()
    val dateFormatter = remember(selectedLang) {
        SimpleDateFormat("MMM dd, yyyy · HH:mm", Locale.forLanguageTag(selectedLang))
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.90f)
                .testTag("engine_noise_comparison_dialog"),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            shape = RoundedCornerShape(24.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(20.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.CompareArrows,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = appString(R.string.compare_noise_title),
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Text(
                            text = appString(R.string.compare_noise_subtitle),
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("close_comparison_dialog_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = appString(R.string.close),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Column {
                                Text(
                                    text = appString(R.string.select_scan_1),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    sortedScans.forEachIndexed { index, item ->
                                        FilterChip(
                                            selected = index == scan1Index,
                                            onClick = { scan1Index = index },
                                            label = {
                                                Text(
                                                    text = "${dateFormatter.format(Date(item.timestamp))} (${item.healthScore}%)",
                                                    fontSize = 11.sp
                                                )
                                            },
                                            leadingIcon = if (item.isBaseline) {
                                                { Icon(Icons.Default.Star, contentDescription = null, modifier = Modifier.size(14.dp)) }
                                            } else null
                                        )
                                    }
                                }
                            }

                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                            Column {
                                Text(
                                    text = appString(R.string.select_scan_2),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = AmberOrange
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    sortedScans.forEachIndexed { index, item ->
                                        FilterChip(
                                            selected = index == scan2Index,
                                            onClick = { scan2Index = index },
                                            label = {
                                                Text(
                                                    text = "${dateFormatter.format(Date(item.timestamp))} (${item.healthScore}%)",
                                                    fontSize = 11.sp
                                                )
                                            },
                                            leadingIcon = if (item.isBaseline) {
                                                { Icon(Icons.Default.Star, contentDescription = null, modifier = Modifier.size(14.dp)) }
                                            } else null
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Text(
                        text = appString(R.string.comparison_acoustic_delta_header),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Black,
                        color = MaterialTheme.colorScheme.primary,
                        letterSpacing = 1.2.sp
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Card(
                            modifier = Modifier.weight(1f),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(
                                    text = appString(R.string.noise_delta_title),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = "${if (dbDelta >= 0) "+" else ""}${"%.1f".format(dbDelta)} dB",
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Black,
                                    color = if (abs(dbDelta) < 3.0f) SafeGreen else if (abs(dbDelta) < 6.0f) WarnYellow else AlertRed
                                )
                                Text(
                                    text = "${"%.1f".format(scan1Db)} → ${"%.1f".format(scan2Db)} dB",
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Card(
                            modifier = Modifier.weight(1f),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(
                                    text = appString(R.string.rpm_delta_title),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = "${if (rpmDelta >= 0) "+" else ""}$rpmDelta RPM",
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Black,
                                    color = if (abs(rpmDelta) < 150) SafeGreen else WarnYellow
                                )
                                Text(
                                    text = "$scan1Rpm → $scan2Rpm RPM",
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Card(
                            modifier = Modifier.weight(1f),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(
                                    text = appString(R.string.health_delta_title),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = "${if (healthDelta >= 0) "+" else ""}$healthDelta%",
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Black,
                                    color = if (healthDelta >= 0) SafeGreen else if (healthDelta >= -15) WarnYellow else AlertRed
                                )
                                Text(
                                    text = "${scan1.healthScore}% → ${scan2.healthScore}%",
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = appString(R.string.comparison_status_header),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Black,
                                color = MaterialTheme.colorScheme.primary,
                                letterSpacing = 1.sp
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(10.dp))
                                        .padding(12.dp)
                                ) {
                                    Column {
                                        Text(
                                            text = "A (${dateFormatter.format(Date(scan1.timestamp))})",
                                            fontSize = 9.sp,
                                            color = MaterialTheme.colorScheme.primary,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = scan1.issueName,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = when (scan1.urgency) {
                                                "SAFE" -> appString(R.string.status_healthy_plain)
                                                "STOP_DRIVING" -> appString(R.string.status_urgent_plain)
                                                else -> appString(R.string.status_attention_plain)
                                            },
                                            fontSize = 10.sp,
                                            color = when {
                                                scan1.urgency == "STOP_DRIVING" || scan1.healthScore < 60 -> AlertRed
                                                scan1.urgency == "SCHEDULE_CHECK" || scan1.healthScore < 85 -> WarnYellow
                                                else -> SafeGreen
                                            },
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }

                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(10.dp))
                                        .padding(12.dp)
                                ) {
                                    Column {
                                        Text(
                                            text = "B (${dateFormatter.format(Date(scan2.timestamp))})",
                                            fontSize = 9.sp,
                                            color = AmberOrange,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = scan2.issueName,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = when (scan2.urgency) {
                                                "SAFE" -> appString(R.string.status_healthy_plain)
                                                "STOP_DRIVING" -> appString(R.string.status_urgent_plain)
                                                else -> appString(R.string.status_attention_plain)
                                            },
                                            fontSize = 10.sp,
                                            color = when {
                                                scan2.urgency == "STOP_DRIVING" || scan2.healthScore < 60 -> AlertRed
                                                scan2.urgency == "SCHEDULE_CHECK" || scan2.healthScore < 85 -> WarnYellow
                                                else -> SafeGreen
                                            },
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }

                            if (scan1.rawAudioAnalysisSummary.isNotBlank() || scan2.rawAudioAnalysisSummary.isNotBlank()) {
                                Column {
                                    Text(
                                        text = appString(R.string.frequency_shift_title),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = scan2.rawAudioAnalysisSummary.ifBlank { scan1.rawAudioAnalysisSummary },
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        lineHeight = 16.sp
                                    )
                                }
                            }

                            if (scan2.mechanicRecommendation.isNotBlank()) {
                                Column {
                                    Text(
                                        text = appString(R.string.mechanic_recommendations_title),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = scan2.mechanicRecommendation,
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        lineHeight = 16.sp
                                    )
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = { onSelectScan(scan1) },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("view_scan_1_report_button"),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text(appString(R.string.open_scan_a_report), fontSize = 11.sp)
                        }
                        Button(
                            onClick = { onSelectScan(scan2) },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("view_scan_2_report_button"),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text(appString(R.string.open_scan_b_report), fontSize = 11.sp)
                        }
                    }
                }
            }
        }
    }
}
