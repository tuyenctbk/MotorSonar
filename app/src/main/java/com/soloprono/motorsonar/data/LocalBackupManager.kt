package com.soloprono.motorsonar.data

import android.content.Context
import android.net.Uri
import android.util.Log
import com.soloprono.motorsonar.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class BackupSummary(
    val vehiclesCount: Int,
    val scansCount: Int,
    val activitiesCount: Int,
    val skippedDuplicates: Int = 0
)

sealed class BackupOperationResult {
    data class Success(val summary: BackupSummary) : BackupOperationResult()
    data class Error(val message: String) : BackupOperationResult()
}

/**
 * Zero-permission local JSON backup & restore using Android Storage Access Framework (SAF).
 * Deduplicates vehicles, diagnostic scans, and maintenance activities cleanly so repeated
 * restores never create duplicate records.
 */
object LocalBackupManager {
    private const val TAG = "LocalBackupManager"
    private const val BACKUP_SCHEMA_VERSION = 1

    fun serializeToJson(
        vehicles: List<VehicleProfile>,
        scans: List<EngineScan>,
        activities: List<MaintenanceActivity>
    ): String {
        val root = JSONObject().apply {
            put("app", "MotorSonar")
            put("schemaVersion", BACKUP_SCHEMA_VERSION)
            put("exportedAtEpochMs", System.currentTimeMillis())

            val vehiclesArr = JSONArray()
            vehicles.forEach { v ->
                vehiclesArr.put(
                    JSONObject().apply {
                        put("name", v.name)
                        put("vehicleType", v.vehicleType)
                        put("year", v.year)
                        put("odometer", v.odometer)
                        put("isActive", v.isActive)
                        put("createdAt", v.createdAt)
                    }
                )
            }
            put("vehicles", vehiclesArr)

            val scansArr = JSONArray()
            scans.forEach { s ->
                scansArr.put(
                    JSONObject().apply {
                        put("vehicleName", s.vehicleName)
                        put("vehicleType", s.vehicleType)
                        put("healthScore", s.healthScore)
                        put("timestamp", s.timestamp)
                        put("isBaseline", s.isBaseline)
                        put("issueName", s.issueName)
                        put("issueDescription", s.issueDescription)
                        put("urgency", s.urgency)
                        put("repairCostEstimate", s.repairCostEstimate)
                        put("mechanicPhrase", s.mechanicPhrase)
                        put("mechanicRecommendation", s.mechanicRecommendation)
                        put("symptomNotes", s.symptomNotes)
                        put("rawAudioAnalysisSummary", s.rawAudioAnalysisSummary)
                        put("customTag", s.customTag)
                        put("userNotes", s.userNotes)
                    }
                )
            }
            put("scans", scansArr)

            val activitiesArr = JSONArray()
            activities.forEach { a ->
                activitiesArr.put(
                    JSONObject().apply {
                        put("vehicleName", a.vehicleName)
                        put("title", a.title)
                        put("type", a.type)
                        put("status", a.status)
                        put("dateEpochMs", a.dateEpochMs)
                        put("cost", a.cost)
                        put("notes", a.notes)
                        put("mileage", a.mileage)
                        put("intervalMiles", a.intervalMiles)
                        put("intervalDays", a.intervalDays)
                    }
                )
            }
            put("maintenanceActivities", activitiesArr)
        }
        return root.toString(2)
    }

    suspend fun exportToUri(
        context: Context,
        uri: Uri,
        vehicles: List<VehicleProfile>,
        scans: List<EngineScan>,
        activities: List<MaintenanceActivity>
    ): BackupOperationResult = withContext(Dispatchers.IO) {
        try {
            val json = serializeToJson(vehicles, scans, activities)
            context.contentResolver.openOutputStream(uri)?.use { stream ->
                stream.write(json.toByteArray(Charsets.UTF_8))
                stream.flush()
            } ?: return@withContext BackupOperationResult.Error(
                TranslationManager.getString(context, R.string.backup_open_dest_error)
            )

            BackupOperationResult.Success(
                BackupSummary(
                    vehiclesCount = vehicles.size,
                    scansCount = scans.size,
                    activitiesCount = activities.size
                )
            )
        } catch (e: Exception) {
            Log.e(TAG, "Backup export failed", e)
            BackupOperationResult.Error(
                e.localizedMessage ?: TranslationManager.getString(context, R.string.backup_export_error)
            )
        }
    }

    suspend fun importFromJson(
        rawJson: String,
        repository: EngineScanRepository,
        context: Context? = null
    ): BackupOperationResult = withContext(Dispatchers.IO) {
        try {
            val root = JSONObject(rawJson)
            if (!root.has("scans") && !root.has("vehicles") && !root.has("maintenanceActivities")) {
                val msg = context?.let { TranslationManager.getString(it, R.string.backup_invalid_file) }
                    ?: "Invalid backup file."
                return@withContext BackupOperationResult.Error(msg)
            }

            // Build deduplication keys from existing Room records
            val existingScans = repository.getAllScansOnce()
            val scanKeys = existingScans.mapTo(mutableSetOf()) { scanDedupKey(it.vehicleName, it.timestamp, it.issueName) }
            val vehiclesWithBaseline = existingScans
                .filter { it.isBaseline }
                .mapTo(mutableSetOf()) { it.vehicleName.lowercase() }

            val existingActivities = repository.getAllActivitiesOnce()
            val activityKeys = existingActivities.mapTo(mutableSetOf()) {
                activityDedupKey(it.vehicleName, it.title, it.dateEpochMs, it.status)
            }

            var importedVehicles = 0
            var importedScans = 0
            var importedActivities = 0
            var skippedDuplicates = 0

            val vehiclesArr = root.optJSONArray("vehicles")
            if (vehiclesArr != null) {
                for (i in 0 until vehiclesArr.length()) {
                    val obj = vehiclesArr.optJSONObject(i) ?: continue
                    val name = obj.optString("name", "").trim()
                    if (name.isBlank()) continue
                    repository.upsertImportedVehicle(
                        VehicleProfile(
                            name = name,
                            vehicleType = obj.optString("vehicleType", "Car: Inline-4 Cylinder"),
                            year = obj.optInt("year", 0),
                            odometer = obj.optInt("odometer", 0),
                            isActive = obj.optBoolean("isActive", false),
                            createdAt = obj.optLong("createdAt", System.currentTimeMillis())
                        )
                    )
                    importedVehicles++
                }
            }

            val scansArr = root.optJSONArray("scans")
            if (scansArr != null) {
                for (i in 0 until scansArr.length()) {
                    val obj = scansArr.optJSONObject(i) ?: continue
                    val vName = obj.optString("vehicleName", "").trim().ifBlank { "My Car" }
                    val ts = obj.optLong("timestamp", System.currentTimeMillis())
                    val issue = obj.optString("issueName", "Imported Diagnostic")
                    val key = scanDedupKey(vName, ts, issue)
                    if (!scanKeys.add(key)) {
                        skippedDuplicates++
                        continue
                    }

                    val requestedBaseline = obj.optBoolean("isBaseline", false)
                    val allowBaseline = requestedBaseline && vehiclesWithBaseline.add(vName.lowercase())

                    val scan = EngineScan(
                        vehicleName = vName,
                        vehicleType = obj.optString("vehicleType", "Car: Inline-4 Cylinder"),
                        healthScore = obj.optInt("healthScore", 80).coerceIn(0, 100),
                        timestamp = ts,
                        isBaseline = allowBaseline,
                        issueName = issue,
                        issueDescription = obj.optString("issueDescription", ""),
                        urgency = obj.optString("urgency", "SCHEDULE_CHECK"),
                        repairCostEstimate = obj.optString("repairCostEstimate", "$0"),
                        mechanicPhrase = obj.optString("mechanicPhrase", ""),
                        mechanicRecommendation = obj.optString("mechanicRecommendation", ""),
                        symptomNotes = obj.optString("symptomNotes", ""),
                        rawAudioAnalysisSummary = obj.optString("rawAudioAnalysisSummary", ""),
                        customTag = obj.optString("customTag", ""),
                        userNotes = obj.optString("userNotes", "")
                    )
                    repository.insertScan(scan)
                    importedScans++
                }
            }

            val activitiesArr = root.optJSONArray("maintenanceActivities")
            if (activitiesArr != null) {
                for (i in 0 until activitiesArr.length()) {
                    val obj = activitiesArr.optJSONObject(i) ?: continue
                    val vName = obj.optString("vehicleName", "").trim().ifBlank { "My Car" }
                    val title = obj.optString("title", "Routine Service")
                    val dateMs = obj.optLong("dateEpochMs", System.currentTimeMillis())
                    val status = obj.optString("status", "COMPLETED")
                    val key = activityDedupKey(vName, title, dateMs, status)
                    if (!activityKeys.add(key)) {
                        skippedDuplicates++
                        continue
                    }

                    val activity = MaintenanceActivity(
                        vehicleName = vName,
                        title = title,
                        type = obj.optString("type", "MAINTENANCE"),
                        status = status,
                        dateEpochMs = dateMs,
                        cost = obj.optDouble("cost", 0.0),
                        notes = obj.optString("notes", ""),
                        mileage = obj.optInt("mileage", 0),
                        intervalMiles = obj.optInt("intervalMiles", 0),
                        intervalDays = obj.optInt("intervalDays", 0)
                    )
                    repository.insertActivity(activity)
                    importedActivities++
                }
            }

            BackupOperationResult.Success(
                BackupSummary(
                    vehiclesCount = importedVehicles,
                    scansCount = importedScans,
                    activitiesCount = importedActivities,
                    skippedDuplicates = skippedDuplicates
                )
            )
        } catch (e: Exception) {
            Log.e(TAG, "Backup import failed", e)
            val msg = e.localizedMessage
                ?: context?.let { TranslationManager.getString(it, R.string.backup_restore_error) }
                ?: "Restore failed."
            BackupOperationResult.Error(msg)
        }
    }

    suspend fun importFromUri(
        context: Context,
        uri: Uri,
        repository: EngineScanRepository
    ): BackupOperationResult = withContext(Dispatchers.IO) {
        val rawJson = try {
            context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use {
                it.readText()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed opening backup URI", e)
            return@withContext BackupOperationResult.Error(
                e.localizedMessage ?: TranslationManager.getString(context, R.string.backup_read_error)
            )
        } ?: return@withContext BackupOperationResult.Error(
            TranslationManager.getString(context, R.string.backup_read_error)
        )

        importFromJson(rawJson, repository, context)
    }

    private fun scanDedupKey(vehicleName: String, timestamp: Long, issueName: String): String =
        "${vehicleName.trim().lowercase()}|$timestamp|${issueName.trim().lowercase()}"

    private fun activityDedupKey(vehicleName: String, title: String, dateEpochMs: Long, status: String): String =
        "${vehicleName.trim().lowercase()}|${title.trim().lowercase()}|$dateEpochMs|${status.trim().uppercase()}"
}
