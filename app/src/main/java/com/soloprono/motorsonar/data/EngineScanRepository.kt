package com.soloprono.motorsonar.data

import kotlinx.coroutines.flow.Flow
import java.io.File

class EngineScanRepository(
    private val engineScanDao: EngineScanDao,
    private val maintenanceActivityDao: MaintenanceActivityDao,
    private val diagnosticRecordDao: DiagnosticRecordDao? = null,
    private val vehicleProfileDao: VehicleProfileDao? = null
) {
    val allScans: Flow<List<EngineScan>> = engineScanDao.getAllScans()

    fun getScansForVehicle(vehicleName: String): Flow<List<EngineScan>> {
        return engineScanDao.getScansForVehicle(vehicleName)
    }

    suspend fun getAllScansOnce(): List<EngineScan> {
        return engineScanDao.getAllScansOnce()
    }

    suspend fun getScanById(id: Int): EngineScan? {
        return engineScanDao.getScanById(id)
    }

    suspend fun getBaselineForVehicle(vehicleName: String): EngineScan? {
        return engineScanDao.getBaselineForVehicle(vehicleName)
    }

    suspend fun clearBaselineForVehicle(vehicleName: String) {
        engineScanDao.clearBaselineForVehicle(vehicleName)
    }

    suspend fun setBaselineScan(vehicleName: String, scanId: Int) {
        engineScanDao.setBaselineScan(vehicleName, scanId)
    }

    suspend fun insertScan(scan: EngineScan): Long {
        return engineScanDao.insertScan(scan)
    }

    suspend fun updateScan(scan: EngineScan) {
        engineScanDao.updateScan(scan)
    }

    /**
     * Deletes a scan from Room AND removes its stored audio/voice files from disk to prevent orphan storage growth.
     */
    suspend fun deleteScanById(id: Int) {
        val existing = engineScanDao.getScanById(id)
        engineScanDao.deleteScanById(id)
        if (existing != null) {
            deleteFileSafely(existing.audioFilePath)
            deleteFileSafely(existing.voiceNotePath)
        }
    }

    /**
     * Clears all scans, maintenance activities, and diagnostic records while cleaning up all associated audio files.
     */
    suspend fun clearAll() {
        val allExisting = engineScanDao.getAllScansOnce()
        allExisting.forEach { scan ->
            deleteFileSafely(scan.audioFilePath)
            deleteFileSafely(scan.voiceNotePath)
        }
        engineScanDao.deleteAllScans()
        maintenanceActivityDao.deleteAllActivities()
        diagnosticRecordDao?.deleteAllRecords()
    }

    private fun deleteFileSafely(path: String?) {
        if (path.isNullOrBlank()) return
        try {
            val f = File(path)
            if (f.exists() && f.isFile) {
                f.delete()
            }
        } catch (_: Exception) {
        }
    }

    // --- Diagnostic Records ---
    val allDiagnosticRecords: Flow<List<DiagnosticRecord>>? = diagnosticRecordDao?.getAllRecords()

    fun getDiagnosticRecordsForVehicle(vehicleName: String): Flow<List<DiagnosticRecord>>? {
        return diagnosticRecordDao?.getRecordsForVehicle(vehicleName)
    }

    suspend fun insertDiagnosticRecord(record: DiagnosticRecord): Long {
        return diagnosticRecordDao?.insertRecord(record) ?: -1L
    }

    // --- Maintenance & Repairs ---
    val allActivities: Flow<List<MaintenanceActivity>> = maintenanceActivityDao.getAllActivities()

    fun getActivitiesForVehicle(vehicleName: String): Flow<List<MaintenanceActivity>> {
        return maintenanceActivityDao.getActivitiesForVehicle(vehicleName)
    }

    suspend fun getAllActivitiesOnce(): List<MaintenanceActivity> {
        return maintenanceActivityDao.getAllActivitiesOnce()
    }

    suspend fun insertActivity(activity: MaintenanceActivity): Long {
        return maintenanceActivityDao.insertActivity(activity)
    }

    suspend fun deleteActivityById(id: Int) {
        maintenanceActivityDao.deleteActivityById(id)
    }

    // --- Multi-Vehicle Garage ---
    val allVehicles: Flow<List<VehicleProfile>>? = vehicleProfileDao?.getAllVehicles()

    suspend fun getActiveVehicle(): VehicleProfile? {
        return vehicleProfileDao?.getActiveVehicle()
    }

    suspend fun ensureDefaultVehicle(): VehicleProfile {
        val dao = vehicleProfileDao
            ?: return VehicleProfile(name = "My Car", vehicleType = "Car: Inline-4 Cylinder", isActive = true)
        val active = dao.getActiveVehicle()
        if (active != null) return active
        val count = dao.getVehicleCount()
        if (count == 0) {
            val defaultProfile = VehicleProfile(
                name = "My Car",
                vehicleType = "Car: Inline-4 Cylinder",
                isActive = true
            )
            val id = dao.insertVehicle(defaultProfile).toInt()
            return defaultProfile.copy(id = id)
        }
        val first = dao.getFirstVehicle()
        if (first != null) {
            dao.setActiveVehicle(first.id)
            return first.copy(isActive = true)
        }
        return VehicleProfile(name = "My Car", vehicleType = "Car: Inline-4 Cylinder", isActive = true)
    }

    suspend fun saveAndActivateVehicle(
        name: String,
        vehicleType: String,
        year: Int = 0,
        odometer: Int = 0
    ): VehicleProfile {
        val cleanName = name.trim().ifBlank { "My Vehicle" }
        val dao = vehicleProfileDao
            ?: return VehicleProfile(name = cleanName, vehicleType = vehicleType, year = year, odometer = odometer, isActive = true)
        val existing = dao.getVehicleByName(cleanName)
        return if (existing != null) {
            val updated = existing.copy(
                vehicleType = vehicleType,
                year = if (year > 0) year else existing.year,
                odometer = if (odometer > 0) odometer else existing.odometer,
                isActive = true
            )
            dao.clearActiveFlags()
            dao.updateVehicle(updated)
            updated
        } else {
            dao.clearActiveFlags()
            val newVehicle = VehicleProfile(
                name = cleanName,
                vehicleType = vehicleType,
                year = year,
                odometer = odometer,
                isActive = true
            )
            val newId = dao.insertVehicle(newVehicle).toInt()
            newVehicle.copy(id = newId)
        }
    }

    /**
     * Updates an existing vehicle profile (name, engine type, year, odometer).
     * If the vehicle name changed, cascades the rename across scans, maintenance activities,
     * and diagnostic records so no history is orphaned.
     */
    suspend fun updateVehicleProfile(
        vehicleId: Int,
        newName: String,
        newType: String,
        newYear: Int,
        newOdometer: Int
    ): VehicleProfile? {
        val dao = vehicleProfileDao ?: return null
        val existing = dao.getVehicleById(vehicleId) ?: return null
        val requestedName = newName.trim().ifBlank { existing.name }
        val conflicting = dao.getVehicleByName(requestedName)
        val cleanName = if (conflicting != null && conflicting.id != existing.id) {
            existing.name
        } else {
            requestedName
        }
        val updated = existing.copy(
            name = cleanName,
            vehicleType = newType.ifBlank { existing.vehicleType },
            year = newYear.coerceAtLeast(0),
            odometer = newOdometer.coerceAtLeast(0)
        )
        dao.updateVehicle(updated)
        if (existing.name != cleanName) {
            engineScanDao.renameVehicle(existing.name, cleanName)
            maintenanceActivityDao.renameVehicle(existing.name, cleanName)
            diagnosticRecordDao?.renameVehicle(existing.name, cleanName)
        }
        return updated
    }

    suspend fun setActiveVehicle(id: Int) {
        vehicleProfileDao?.setActiveVehicle(id)
    }

    suspend fun deleteVehicle(id: Int) {
        vehicleProfileDao?.deleteVehicleById(id)
    }

    suspend fun upsertImportedVehicle(vehicle: VehicleProfile) {
        val dao = vehicleProfileDao ?: return
        val existing = dao.getVehicleByName(vehicle.name)
        if (existing != null) {
            dao.updateVehicle(
                existing.copy(
                    vehicleType = vehicle.vehicleType,
                    year = if (vehicle.year > 0) vehicle.year else existing.year,
                    odometer = if (vehicle.odometer > 0) vehicle.odometer else existing.odometer
                )
            )
        } else {
            dao.insertVehicle(vehicle.copy(id = 0, isActive = false))
        }
    }
}
