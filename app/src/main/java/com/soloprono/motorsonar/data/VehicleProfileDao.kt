package com.soloprono.motorsonar.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface VehicleProfileDao {
    @Query("SELECT * FROM vehicle_profiles ORDER BY isActive DESC, createdAt DESC")
    fun getAllVehicles(): Flow<List<VehicleProfile>>

    @Query("SELECT * FROM vehicle_profiles WHERE isActive = 1 LIMIT 1")
    suspend fun getActiveVehicle(): VehicleProfile?

    @Query("SELECT * FROM vehicle_profiles ORDER BY createdAt DESC LIMIT 1")
    suspend fun getFirstVehicle(): VehicleProfile?

    @Query("SELECT * FROM vehicle_profiles WHERE id = :id LIMIT 1")
    suspend fun getVehicleById(id: Int): VehicleProfile?

    @Query("SELECT * FROM vehicle_profiles WHERE name = :name LIMIT 1")
    suspend fun getVehicleByName(name: String): VehicleProfile?

    @Query("SELECT COUNT(*) FROM vehicle_profiles")
    suspend fun getVehicleCount(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertVehicle(vehicle: VehicleProfile): Long

    @Update
    suspend fun updateVehicle(vehicle: VehicleProfile)

    @Query("UPDATE vehicle_profiles SET isActive = 0")
    suspend fun clearActiveFlags()

    @Query("UPDATE vehicle_profiles SET isActive = 1 WHERE id = :id")
    suspend fun markActive(id: Int)

    @Transaction
    suspend fun setActiveVehicle(id: Int) {
        clearActiveFlags()
        markActive(id)
    }

    @Query("DELETE FROM vehicle_profiles WHERE id = :id")
    suspend fun deleteVehicleById(id: Int)
}
