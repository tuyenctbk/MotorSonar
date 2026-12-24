package com.soloprono.motorsonar.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface MaintenanceActivityDao {
    @Query("SELECT * FROM maintenance_activities ORDER BY dateEpochMs DESC")
    fun getAllActivities(): Flow<List<MaintenanceActivity>>

    @Query("SELECT * FROM maintenance_activities WHERE vehicleName = :vehicleName ORDER BY dateEpochMs DESC")
    fun getActivitiesForVehicle(vehicleName: String): Flow<List<MaintenanceActivity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertActivity(activity: MaintenanceActivity): Long

    @Query("SELECT * FROM maintenance_activities ORDER BY dateEpochMs DESC")
    suspend fun getAllActivitiesOnce(): List<MaintenanceActivity>

    @Query("UPDATE maintenance_activities SET vehicleName = :newName WHERE vehicleName = :oldName")
    suspend fun renameVehicle(oldName: String, newName: String)

    @Query("DELETE FROM maintenance_activities WHERE id = :id")
    suspend fun deleteActivityById(id: Int)

    @Query("DELETE FROM maintenance_activities")
    suspend fun deleteAllActivities()
}
