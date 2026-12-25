package com.soloprono.motorsonar.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CompareArrows
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.soloprono.motorsonar.R
import com.soloprono.motorsonar.data.EngineScan
import com.soloprono.motorsonar.data.MaintenanceActivity
import com.soloprono.motorsonar.ui.theme.AlertRed
import com.soloprono.motorsonar.ui.theme.AmberOrange
import com.soloprono.motorsonar.ui.theme.MonoFontFamily
import com.soloprono.motorsonar.ui.theme.SafeGreen
import com.soloprono.motorsonar.ui.theme.WarnYellow
import android.widget.Toast
import androidx.compose.ui.platform.LocalContext
import com.soloprono.motorsonar.data.TranslationManager
import com.soloprono.motorsonar.util.DueMaintenanceItem
import com.soloprono.motorsonar.util.MaintenanceAlertManager
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun LogbookTab(
    viewModel: EngineSoundViewModel,
    onOpenVehicleSelection: () -> Unit
) {
    val vehicleName by viewModel.vehicleName.collectAsStateWithLifecycle()
    val vehicleType by viewModel.vehicleType.collectAsStateWithLifecycle()
    val section by viewModel.logbookSection.collectAsStateWithLifecycle()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp, vertical = 20.dp)
    ) {
        AppHeader(
            title = appString(R.string.tab_logbook),
            vehicleName = vehicleName,
            vehicleType = vehicleType,
            onOpenVehicleSelection = onOpenVehicleSelection
        )

        Spacer(modifier = Modifier.height(16.dp))

        // Clean 2-way Segmented Toggle: Scans | Service
        val options = listOf(
            "Scans" to appString(R.string.logbook_scans),
            "Service" to appString(R.string.logbook_service)
        )
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            options.forEachIndexed { idx, (key, label) ->
                SegmentedButton(
                    selected = section == key,
                    onClick = { viewModel.setLogbookSection(key) },
                    shape = SegmentedButtonDefaults.itemShape(index = idx, count = options.size),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("logbook_segment_$key")
                ) {
                    Text(label, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        if (section == "Scans") {
            ScansListSection(viewModel = viewModel)
        } else {
            ServiceLogSection(viewModel = viewModel)
        }
    }
}

@Composable
private fun ScansListSection(viewModel: EngineSoundViewModel) {
    val scans by viewModel.currentVehicleScans.collectAsStateWithLifecycle()
    val baseline by viewModel.currentVehicleBaseline.collectAsStateWithLifecycle()
    var showCompareDialog by remember { mutableStateOf(false) }

    if (scans.isEmpty()) {
        EmptyLogbookCard(
            icon = Icons.Default.GraphicEq,
            title = appString(R.string.logbook_no_scans_title),
            description = appString(R.string.logbook_no_scans_desc)
        )
        return
    }

    val latest = scans.first()
    val selectedLang by TranslationManager.selectedLanguage.collectAsStateWithLifecycle()
    val dateFormat = remember(selectedLang) {
        SimpleDateFormat("MMM d, h:mm a", Locale.forLanguageTag(selectedLang))
    }

    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(bottom = 24.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        // Compact health summary strip
        item(key = "summary_strip") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val deltaText = baseline?.let { ref ->
                    if (ref.id != latest.id) {
                        val delta = latest.healthScore - ref.healthScore
                        val sign = if (delta >= 0) "+" else ""
                        " · ${appString(R.string.logbook_vs_ref, sign, delta)}"
                    } else ""
                } ?: ""

                Text(
                    text = "${scans.size} ${appString(R.string.logbook_scans).lowercase()}$deltaText",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (scans.size >= 2) {
                    TextButton(
                        onClick = { showCompareDialog = true },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("compare_scans_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.CompareArrows, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(appString(R.string.compare_scans_button), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        items(scans, key = { it.id }) { scan ->
            SimpleScanCard(
                scan = scan,
                formattedDate = dateFormat.format(Date(scan.timestamp)),
                onClick = { viewModel.selectScan(scan) }
            )
        }
    }

    if (showCompareDialog && scans.size >= 2) {
        EngineNoiseComparisonDialog(
            scans = scans,
            onDismiss = { showCompareDialog = false },
            onSelectScan = { chosen ->
                showCompareDialog = false
                viewModel.selectScan(chosen)
            }
        )
    }
}

@Composable
private fun SimpleScanCard(
    scan: EngineScan,
    formattedDate: String,
    onClick: () -> Unit
) {
    val statusColor = when {
        scan.urgency == "STOP_DRIVING" || scan.healthScore < 60 -> AlertRed
        scan.urgency == "SCHEDULE_CHECK" || scan.healthScore < 85 -> WarnYellow
        else -> SafeGreen
    }

    Card(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("scan_card_${scan.id}"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = RoundedCornerShape(14.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Health Score Pill
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .background(statusColor.copy(alpha = 0.14f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "${scan.healthScore}",
                    fontFamily = MonoFontFamily,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = statusColor
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = scan.issueName,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (scan.isBaseline) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Surface(
                            color = AmberOrange.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.Star, contentDescription = null, tint = AmberOrange, modifier = Modifier.size(11.dp))
                                Spacer(modifier = Modifier.width(3.dp))
                                Text(
                                    text = appString(R.string.logbook_reference_badge),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = AmberOrange
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(3.dp))

                val subtitle = buildString {
                    append(formattedDate)
                    if (scan.customTag.isNotBlank()) append(" · ${scan.customTag}")
                    if (scan.repairCostEstimate.isNotBlank() && scan.repairCostEstimate != "$0") {
                        append(" · ${scan.repairCostEstimate}")
                    }
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun ServiceLogSection(viewModel: EngineSoundViewModel) {
    val context = LocalContext.current
    val activities by viewModel.currentVehicleActivities.collectAsStateWithLifecycle()
    val activeVehicle by viewModel.activeVehicle.collectAsStateWithLifecycle()
    val dueItems by viewModel.dueMaintenanceItems.collectAsStateWithLifecycle()
    val unitsOfMeasurement by viewModel.unitsOfMeasurement.collectAsStateWithLifecycle()
    val selectedLang by TranslationManager.selectedLanguage.collectAsStateWithLifecycle()
    val distanceUnit = if (unitsOfMeasurement == "Imperial") "mi" else "km"
    val renewedToastMsg = appString(R.string.service_renewed_toast)

    var showAddDialog by remember { mutableStateOf(false) }
    var editingActivity by remember { mutableStateOf<MaintenanceActivity?>(null) }

    val dueByActivityId = remember(dueItems) { dueItems.associateBy { it.activity.id } }
    val upcoming = remember(activities) { activities.filter { it.status == "PLANNED" } }
    val completed = remember(activities) { activities.filter { it.status == "COMPLETED" } }
    val dateFormat = remember(selectedLang) {
        SimpleDateFormat("MMM d, yyyy", Locale.forLanguageTag(selectedLang))
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Button(
            onClick = { showAddDialog = true },
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("add_service_button"),
            shape = RoundedCornerShape(12.dp)
        ) {
            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(appString(R.string.logbook_add_service), fontWeight = FontWeight.Bold)
        }

        Spacer(modifier = Modifier.height(14.dp))

        if (activities.isEmpty()) {
            EmptyLogbookCard(
                icon = Icons.Default.Build,
                title = appString(R.string.logbook_no_service_title),
                description = appString(R.string.logbook_no_service_desc)
            )
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 24.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                if (upcoming.isNotEmpty()) {
                    item(key = "upcoming_header") {
                        Text(
                            text = appString(R.string.logbook_upcoming_header),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                    items(upcoming, key = { "u_${it.id}" }) { item ->
                        SimpleServiceCard(
                            activity = item,
                            dueInfo = dueByActivityId[item.id],
                            distanceUnit = distanceUnit,
                            dateLabel = dateFormat.format(Date(item.dateEpochMs)),
                            onClick = { editingActivity = item },
                            onMarkDone = {
                                viewModel.completeActivityAndRenew(
                                    activity = item,
                                    completedOdometer = activeVehicle?.odometer ?: 0,
                                    onRenewed = { renewed ->
                                        if (renewed) {
                                            Toast.makeText(context, renewedToastMsg, Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                )
                            },
                            onDelete = { viewModel.deleteActivity(item.id) }
                        )
                    }
                }

                if (completed.isNotEmpty()) {
                    item(key = "completed_header") {
                        Text(
                            text = appString(R.string.logbook_completed_header),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                    }
                    items(completed, key = { "c_${it.id}" }) { item ->
                        SimpleServiceCard(
                            activity = item,
                            dueInfo = dueByActivityId[item.id],
                            distanceUnit = distanceUnit,
                            dateLabel = dateFormat.format(Date(item.dateEpochMs)),
                            onClick = { editingActivity = item },
                            onMarkDone = null,
                            onDelete = { viewModel.deleteActivity(item.id) }
                        )
                    }
                }
            }
        }
    }

    if (showAddDialog || editingActivity != null) {
        val currentEdit = editingActivity
        AddServiceDialog(
            currentOdometer = activeVehicle?.odometer ?: 0,
            distanceUnit = distanceUnit,
            editingActivity = currentEdit,
            onDismiss = {
                showAddDialog = false
                editingActivity = null
            },
            onSave = { title, status, cost, mileage, intervalDist, intervalDays, dueDateMs ->
                if (currentEdit != null) {
                    viewModel.updateActivity(
                        currentEdit.copy(
                            title = title,
                            status = status,
                            cost = cost,
                            mileage = mileage,
                            intervalMiles = intervalDist,
                            intervalDays = intervalDays,
                            dateEpochMs = dueDateMs
                        )
                    )
                } else {
                    viewModel.addActivity(
                        title = title,
                        type = "MAINTENANCE",
                        status = status,
                        cost = cost,
                        notes = "",
                        mileage = mileage,
                        dateEpochMs = dueDateMs,
                        intervalMiles = intervalDist,
                        intervalDays = intervalDays
                    )
                }
                showAddDialog = false
                editingActivity = null
            }
        )
    }
}

@Composable
private fun SimpleServiceCard(
    activity: MaintenanceActivity,
    dueInfo: DueMaintenanceItem?,
    distanceUnit: String,
    dateLabel: String,
    onClick: () -> Unit,
    onMarkDone: (() -> Unit)?,
    onDelete: () -> Unit
) {
    val context = LocalContext.current
    val isCompleted = activity.status == "COMPLETED"
    val badgeColor = when {
        dueInfo?.isOverdue == true -> AlertRed
        dueInfo != null -> AmberOrange
        isCompleted -> SafeGreen
        else -> MaterialTheme.colorScheme.primary
    }

    Card(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("service_card_${activity.id}"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            width = if (dueInfo?.isOverdue == true) 1.5.dp else 1.dp,
            color = if (dueInfo?.isOverdue == true) AlertRed.copy(alpha = 0.6f) else MaterialTheme.colorScheme.outlineVariant
        ),
        shape = RoundedCornerShape(14.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (isCompleted && dueInfo == null) Icons.Default.CheckCircle else Icons.Default.Build,
                contentDescription = null,
                tint = badgeColor,
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = activity.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                val meta = buildString {
                    append(dateLabel)
                    if (activity.mileage > 0) append(" · ${activity.mileage} $distanceUnit")
                    if (activity.cost > 0) append(" · $${activity.cost.toInt()}")
                }
                Text(
                    text = meta,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (dueInfo != null) {
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = MaintenanceAlertManager.formatDueSummary(context, dueInfo, distanceUnit),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = badgeColor
                    )
                }
            }

            if (onMarkDone != null) {
                OutlinedButton(
                    onClick = onMarkDone,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(appString(R.string.logbook_mark_done), fontSize = 12.sp)
                }
            }

            IconButton(onClick = onDelete) {
                Icon(
                    imageVector = Icons.Default.DeleteOutline,
                    contentDescription = appString(R.string.delete_action),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun AddServiceDialog(
    currentOdometer: Int,
    distanceUnit: String,
    editingActivity: MaintenanceActivity? = null,
    onDismiss: () -> Unit,
    onSave: (title: String, status: String, cost: Double, mileage: Int, intervalDist: Int, intervalDays: Int, dateEpochMs: Long) -> Unit
) {
    val initialDaysRemaining = remember(editingActivity) {
        if (editingActivity != null && editingActivity.status == "PLANNED") {
            val diffDays = ((editingActivity.dateEpochMs - System.currentTimeMillis()) / 86_400_000L).toInt()
            diffDays.coerceAtLeast(1).toString()
        } else if (editingActivity != null && editingActivity.intervalDays > 0) {
            editingActivity.intervalDays.toString()
        } else {
            "30"
        }
    }
    var title by remember(editingActivity) { mutableStateOf(editingActivity?.title ?: "") }
    var status by remember(editingActivity) { mutableStateOf(editingActivity?.status ?: "PLANNED") }
    var costText by remember(editingActivity) {
        mutableStateOf(editingActivity?.cost?.takeIf { it > 0 }?.let { if (it % 1.0 == 0.0) it.toInt().toString() else it.toString() } ?: "")
    }
    var mileageText by remember(editingActivity, currentOdometer) {
        val m = editingActivity?.mileage?.takeIf { it > 0 } ?: currentOdometer
        mutableStateOf(if (m > 0) m.toString() else "")
    }
    var intervalDistText by remember(editingActivity) {
        mutableStateOf(editingActivity?.intervalMiles?.takeIf { it > 0 }?.toString() ?: "")
    }
    var intervalDaysText by remember(editingActivity) { mutableStateOf(initialDaysRemaining) }

    val oilPreset = appString(R.string.preset_oil_change)
    val brakePreset = appString(R.string.preset_brake_check)
    val tirePreset = appString(R.string.preset_tire_rotation)
    val filterPreset = appString(R.string.preset_air_filter)
    val defaultServiceTitle = appString(R.string.default_service_title)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (editingActivity != null) appString(R.string.edit_service_title) else appString(R.string.logbook_add_service),
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(oilPreset, brakePreset, tirePreset, filterPreset).forEach { preset ->
                        SuggestionChip(
                            onClick = {
                                title = preset
                                if (preset == oilPreset) {
                                    intervalDistText = if (distanceUnit == "mi") "5000" else "8000"
                                    intervalDaysText = "180"
                                }
                            },
                            label = { Text(preset, fontSize = 12.sp) }
                        )
                    }
                }

                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text(appString(R.string.activity_title)) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("service_title_input")
                )

                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    listOf("PLANNED" to appString(R.string.plan_future), "COMPLETED" to appString(R.string.done_past))
                        .forEachIndexed { i, (key, label) ->
                            SegmentedButton(
                                selected = status == key,
                                onClick = { status = key },
                                shape = SegmentedButtonDefaults.itemShape(index = i, count = 2),
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text(label, fontSize = 12.sp)
                            }
                        }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = mileageText,
                        onValueChange = { mileageText = it.filter(Char::isDigit).take(7) },
                        label = { Text(appString(R.string.vehicle_odometer_label, distanceUnit)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = costText,
                        onValueChange = { input ->
                            val filtered = input.filter { ch -> ch.isDigit() || ch == '.' }
                            val firstDot = filtered.indexOf('.')
                            val normalized = if (firstDot >= 0) {
                                filtered.substring(0, firstDot + 1) +
                                    filtered.substring(firstDot + 1).replace(".", "")
                            } else {
                                filtered
                            }
                            costText = normalized.take(8)
                        },
                        label = { Text(appString(R.string.cost_label)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = intervalDistText,
                        onValueChange = { intervalDistText = it.filter(Char::isDigit).take(6) },
                        label = { Text(appString(R.string.repeat_every_dist_label, distanceUnit)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = intervalDaysText,
                        onValueChange = { intervalDaysText = it.filter(Char::isDigit).take(4) },
                        label = {
                            Text(
                                if (status == "PLANNED") appString(R.string.due_in_days_label)
                                else appString(R.string.repeat_every_days)
                            )
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val nowMs = System.currentTimeMillis()
                    val parsedDays = intervalDaysText.toIntOrNull() ?: 0
                    val parsedDist = intervalDistText.toIntOrNull() ?: 0
                    val parsedMileage = mileageText.toIntOrNull() ?: 0
                    val isEditingPlanned = editingActivity != null &&
                        editingActivity.status == "PLANNED" && status == "PLANNED"
                    val daysUnchanged = intervalDaysText == initialDaysRemaining
                    val targetDateMs = when {
                        editingActivity != null && editingActivity.status == status && status == "COMPLETED" ->
                            editingActivity.dateEpochMs
                        isEditingPlanned && daysUnchanged ->
                            editingActivity!!.dateEpochMs
                        status == "PLANNED" -> {
                            val daysAhead = if (parsedDays > 0) parsedDays else 30
                            nowMs + daysAhead * 86_400_000L
                        }
                        else -> nowMs
                    }
                    val effectiveIntervalDays = when {
                        isEditingPlanned && daysUnchanged -> editingActivity!!.intervalDays
                        isEditingPlanned && editingActivity!!.intervalDays > 0 -> editingActivity.intervalDays
                        else -> parsedDays
                    }
                    val effectiveMileage = if (editingActivity == null && status == "PLANNED" && parsedMileage == currentOdometer && parsedDist > 0) {
                        currentOdometer + parsedDist
                    } else {
                        parsedMileage
                    }
                    onSave(
                        title.ifBlank { defaultServiceTitle },
                        status,
                        costText.toDoubleOrNull() ?: 0.0,
                        effectiveMileage,
                        parsedDist,
                        effectiveIntervalDays,
                        targetDateMs
                    )
                },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("save_service_button")
            ) {
                Text(appString(R.string.save), fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text(appString(R.string.cancel))
            }
        }
    )
}

@Composable
private fun EmptyLogbookCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    description: String
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(36.dp)
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}
