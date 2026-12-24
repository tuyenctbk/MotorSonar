package com.soloprono.motorsonar.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface EngineScanDao {
    @Query("SELECT * FROM engine_scans ORDER BY timestamp DESC")
    fun getAllScans(): Flow<List<EngineScan>>

    @Query("SELECT * FROM engine_scans WHERE vehicleName = :vehicleName ORDER BY timestamp DESC")
    fun getScansForVehicle(vehicleName: String): Flow<List<EngineScan>>

    @Query("SELECT * FROM engine_scans WHERE vehicleName = :vehicleName AND isBaseline = 1 LIMIT 1")
    suspend fun getBaselineForVehicle(vehicleName: String): EngineScan?

    @Query("UPDATE engine_scans SET isBaseline = 0 WHERE vehicleName = :vehicleName")
    suspend fun clearBaselineForVehicle(vehicleName: String)

    @Query("UPDATE engine_scans SET isBaseline = 1 WHERE id = :scanId")
    suspend fun markScanAsBaseline(scanId: Int)

    @Transaction
    suspend fun setBaselineScan(vehicleName: String, scanId: Int) {
        clearBaselineForVehicle(vehicleName)
        markScanAsBaseline(scanId)
    }

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertScan(scan: EngineScan): Long

    @Update
    suspend fun updateScan(scan: EngineScan)

    @Query("SELECT * FROM engine_scans WHERE id = :id LIMIT 1")
    suspend fun getScanById(id: Int): EngineScan?

    @Query("SELECT * FROM engine_scans ORDER BY timestamp DESC")
    suspend fun getAllScansOnce(): List<EngineScan>

    @Query("UPDATE engine_scans SET vehicleName = :newName WHERE vehicleName = :oldName")
    suspend fun renameVehicle(oldName: String, newName: String)

    @Query("DELETE FROM engine_scans WHERE id = :id")
    suspend fun deleteScanById(id: Int)

    @Query("DELETE FROM engine_scans")
    suspend fun deleteAllScans()
}

