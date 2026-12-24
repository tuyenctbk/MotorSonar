package com.soloprono.motorsonar.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.TwoWheeler
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.soloprono.motorsonar.R
import com.soloprono.motorsonar.data.VehicleProfile

@Composable
fun VehicleGarageDialog(
    viewModel: EngineSoundViewModel,
    onDismiss: () -> Unit
) {
    val vehicles by viewModel.vehicles.collectAsStateWithLifecycle()
    val allScans by viewModel.allScans.collectAsStateWithLifecycle()
    val activeVehicleName by viewModel.vehicleName.collectAsStateWithLifecycle()
    val unitsOfMeasurement by viewModel.unitsOfMeasurement.collectAsStateWithLifecycle()
    val isImperial = unitsOfMeasurement == "Imperial"
    val distanceUnit = if (isImperial) "mi" else "km"

    var isFormVisible by remember { mutableStateOf(vehicles.isEmpty()) }
    var editingVehicleId by remember { mutableStateOf<Int?>(null) }
    var name by remember { mutableStateOf("") }
    var yearText by remember { mutableStateOf("") }
    var odometerText by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("Car") }
    var selectedSubType by remember { mutableStateOf("Inline-4 Cylinder") }

    fun openAddForm() {
        editingVehicleId = null
        name = ""
        yearText = ""
        odometerText = ""
        selectedCategory = "Car"
        selectedSubType = "Inline-4 Cylinder"
        isFormVisible = true
    }

    fun openEditForm(vehicle: VehicleProfile) {
        editingVehicleId = vehicle.id
        name = vehicle.name
        yearText = if (vehicle.year > 0) vehicle.year.toString() else ""
        odometerText = if (vehicle.odometer > 0) vehicle.odometer.toString() else ""
        val parts = vehicle.vehicleType.split(":", limit = 2)
        selectedCategory = parts.getOrNull(0)?.trim()?.takeIf { it in listOf("Car", "Motorcycle", "Scooter") } ?: "Car"
        selectedSubType = parts.getOrNull(1)?.trim().orEmpty().ifBlank { "Inline-4 Cylinder" }
        isFormVisible = true
    }

    val categoryLabels = mapOf(
        "Car" to appString(R.string.car),
        "Motorcycle" to appString(R.string.motorcycle),
        "Scooter" to appString(R.string.scooter)
    )
    val subTypeLabels = mapOf(
        "Inline-4 Cylinder" to appString(R.string.engine_inline_4),
        "V6 Engine" to appString(R.string.engine_v6),
        "V8 Engine" to appString(R.string.engine_v8),
        "Turbo Diesel" to appString(R.string.engine_turbo_diesel),
        "Hybrid" to appString(R.string.engine_hybrid),
        "Single-Cylinder" to appString(R.string.engine_single_cyl),
        "Parallel-Twin" to appString(R.string.engine_parallel_twin),
        "V-Twin" to appString(R.string.engine_v_twin),
        "Inline-4 Sport" to appString(R.string.engine_inline_4_sport),
        "50cc 2-Stroke" to appString(R.string.engine_50cc_2stroke),
        "125cc-150cc CVT" to appString(R.string.engine_125_cvt),
        "Maxi Scooter" to appString(R.string.engine_maxi_scooter),
        "Electric" to appString(R.string.engine_electric)
    )

    val subTypeOptions = remember(selectedCategory) {
        when (selectedCategory) {
            "Car" -> listOf("Inline-4 Cylinder", "V6 Engine", "V8 Engine", "Turbo Diesel", "Hybrid")
            "Motorcycle" -> listOf("Single-Cylinder", "Parallel-Twin", "V-Twin", "Inline-4 Sport")
            "Scooter" -> listOf("50cc 2-Stroke", "125cc-150cc CVT", "Maxi Scooter", "Electric")
            else -> listOf("Inline-4 Cylinder")
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = when {
                        isFormVisible && editingVehicleId != null -> appString(R.string.edit_vehicle_title)
                        isFormVisible -> appString(R.string.add_vehicle_title)
                        else -> appString(R.string.my_garage_title)
                    },
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (!isFormVisible) {
                    TextButton(
                        onClick = { openAddForm() },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("garage_add_vehicle_button")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(appString(R.string.add_vehicle_action), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                if (!isFormVisible) {
                    Text(
                        text = appString(R.string.my_garage_subtitle),
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        lineHeight = 16.sp
                    )
                    Spacer(modifier = Modifier.height(12.dp))

                    vehicles.forEach { vehicle ->
                        val isSelected = vehicle.name == activeVehicleName
                        val scanCount = allScans.count { it.vehicleName == vehicle.name }
                        val icon = if (vehicle.vehicleType.startsWith("Car")) {
                            Icons.Default.DirectionsCar
                        } else {
                            Icons.Default.TwoWheeler
                        }

                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 10.dp)
                                .clickable {
                                    viewModel.selectVehicle(vehicle)
                                    onDismiss()
                                }
                                .testTag("garage_vehicle_card_${vehicle.id}"),
                            colors = CardDefaults.cardColors(
                                containerColor = if (isSelected) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant
                                }
                            ),
                            border = BorderStroke(
                                width = if (isSelected) 1.5.dp else 1.dp,
                                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                            ),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = null,
                                    tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = if (vehicle.year > 0) "${vehicle.year} ${vehicle.name}" else vehicle.name,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                                        )
                                        if (isSelected) {
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Icon(
                                                imageVector = Icons.Default.CheckCircle,
                                                contentDescription = appString(R.string.active_vehicle_badge),
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                    Text(
                                        text = localizedVehicleType(vehicle.vehicleType),
                                        fontSize = 11.sp,
                                        color = if (isSelected) {
                                            MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        }
                                    )
                                    val metaText = buildString {
                                        append(appString(R.string.vehicle_scans_count, scanCount))
                                        if (vehicle.odometer > 0) {
                                            append(" · ${vehicle.odometer} $distanceUnit")
                                        }
                                    }
                                    Text(
                                        text = metaText,
                                        fontSize = 10.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }

                                IconButton(
                                    onClick = { openEditForm(vehicle) },
                                    modifier = Modifier.testTag("edit_vehicle_${vehicle.id}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Edit,
                                        contentDescription = appString(R.string.edit_vehicle_cd),
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }

                                if (vehicles.size > 1) {
                                    IconButton(
                                        onClick = { viewModel.deleteVehicle(vehicle) },
                                        modifier = Modifier.testTag("delete_vehicle_${vehicle.id}")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.DeleteOutline,
                                            contentDescription = appString(R.string.delete_vehicle_cd),
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(19.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else {
                    Text(
                        text = appString(R.string.configure_vehicle_profile_desc),
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        lineHeight = 16.sp
                    )
                    Spacer(modifier = Modifier.height(12.dp))

                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text(appString(R.string.vehicle_name_label)) },
                        placeholder = { Text(appString(R.string.vehicle_name_placeholder)) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("vehicle_name_input")
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = yearText,
                            onValueChange = { input -> yearText = input.filter { it.isDigit() }.take(4) },
                            label = { Text(appString(R.string.vehicle_year_label)) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = odometerText,
                            onValueChange = { input -> odometerText = input.filter { it.isDigit() }.take(7) },
                            label = { Text(appString(R.string.vehicle_odometer_label, distanceUnit)) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("vehicle_odometer_input")
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Text(
                        text = appString(R.string.vehicle_category),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(8.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val categories = listOf(
                            Triple("Car", appString(R.string.car), Icons.Default.DirectionsCar),
                            Triple("Motorcycle", appString(R.string.motorcycle), Icons.Default.TwoWheeler),
                            Triple("Scooter", appString(R.string.scooter), Icons.Default.TwoWheeler)
                        )
                        categories.forEach { (catKey, catLabel, icon) ->
                            val isSelected = selectedCategory == catKey
                            Card(
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .clickable {
                                        selectedCategory = catKey
                                        selectedSubType = when (catKey) {
                                            "Car" -> "Inline-4 Cylinder"
                                            "Motorcycle" -> "Single-Cylinder"
                                            "Scooter" -> "125cc-150cc CVT"
                                            else -> "Inline-4 Cylinder"
                                        }
                                    }
                                    .testTag("vehicle_category_$catKey"),
                                colors = CardDefaults.cardColors(
                                    containerColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant
                                ),
                                border = BorderStroke(
                                    1.dp,
                                    if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                                )
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 10.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Icon(
                                        imageVector = icon,
                                        contentDescription = catLabel,
                                        tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = catLabel,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Text(
                        text = appString(R.string.vehicle_profile_suffix, categoryLabels[selectedCategory] ?: selectedCategory),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(8.dp))

                    subTypeOptions.forEach { sub ->
                        val isSubSelected = selectedSubType == sub
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clickable { selectedSubType = sub }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = isSubSelected,
                                onClick = { selectedSubType = sub }
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = subTypeLabels[sub] ?: sub,
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (isFormVisible) {
                val defaultName = appString(
                    R.string.default_vehicle_name,
                    categoryLabels[selectedCategory] ?: selectedCategory
                )
                Button(
                    onClick = {
                        val fullType = "$selectedCategory: $selectedSubType"
                        val parsedYear = yearText.toIntOrNull() ?: 0
                        val parsedOdo = odometerText.toIntOrNull() ?: 0
                        val targetId = editingVehicleId
                        if (targetId != null) {
                            viewModel.updateVehicleProfile(
                                vehicleId = targetId,
                                newName = name.ifBlank { defaultName },
                                newType = fullType,
                                newYear = parsedYear,
                                newOdometer = parsedOdo
                            )
                        } else {
                            viewModel.addAndSelectVehicle(
                                name = name.ifBlank { defaultName },
                                type = fullType,
                                year = parsedYear,
                                odometer = parsedOdo
                            )
                        }
                        onDismiss()
                    },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("confirm_add_vehicle_button")
                ) {
                    Text(appString(R.string.save_vehicle_action), fontWeight = FontWeight.Bold)
                }
            } else {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(appString(R.string.close))
                }
            }
        },
        dismissButton = {
            if (isFormVisible && vehicles.isNotEmpty()) {
                TextButton(
                    onClick = { isFormVisible = false },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(appString(R.string.cancel))
                }
            }
        }
    )
}

@Composable
internal fun localizedVehicleType(raw: String): String {
    val parts = raw.split(":", limit = 2)
    val cat = parts.getOrNull(0)?.trim().orEmpty()
    val sub = parts.getOrNull(1)?.trim().orEmpty()
    val catLbl = when (cat) {
        "Car" -> appString(R.string.car)
        "Motorcycle" -> appString(R.string.motorcycle)
        "Scooter" -> appString(R.string.scooter)
        else -> cat
    }
    val subLbl = when (sub) {
        "Inline-4 Cylinder" -> appString(R.string.engine_inline_4)
        "V6 Engine" -> appString(R.string.engine_v6)
        "V8 Engine" -> appString(R.string.engine_v8)
        "Turbo Diesel" -> appString(R.string.engine_turbo_diesel)
        "Hybrid" -> appString(R.string.engine_hybrid)
        "Single-Cylinder" -> appString(R.string.engine_single_cyl)
        "Parallel-Twin" -> appString(R.string.engine_parallel_twin)
        "V-Twin" -> appString(R.string.engine_v_twin)
        "Inline-4 Sport" -> appString(R.string.engine_inline_4_sport)
        "50cc 2-Stroke" -> appString(R.string.engine_50cc_2stroke)
        "125cc-150cc CVT" -> appString(R.string.engine_125_cvt)
        "Maxi Scooter" -> appString(R.string.engine_maxi_scooter)
        "Electric" -> appString(R.string.engine_electric)
        else -> sub
    }
    return if (subLbl.isNotBlank()) "$catLbl · $subLbl" else catLbl
}
