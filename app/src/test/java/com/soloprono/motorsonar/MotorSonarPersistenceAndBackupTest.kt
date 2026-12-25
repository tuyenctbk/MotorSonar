package com.soloprono.motorsonar

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.soloprono.motorsonar.data.AppDatabase
import com.soloprono.motorsonar.data.BackupOperationResult
import com.soloprono.motorsonar.data.EngineScan
import com.soloprono.motorsonar.data.EngineScanRepository
import com.soloprono.motorsonar.data.LocalBackupManager
import com.soloprono.motorsonar.data.MaintenanceActivity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MotorSonarPersistenceAndBackupTest {

    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private lateinit var repository: EngineScanRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = EngineScanRepository(
            engineScanDao = database.engineScanDao(),
            maintenanceActivityDao = database.maintenanceActivityDao(),
            diagnosticRecordDao = database.diagnosticRecordDao(),
            vehicleProfileDao = database.vehicleProfileDao()
        )
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `updating vehicle name cascades across scans and maintenance records`() = runTest {
        val vehicle = repository.saveAndActivateVehicle(
            name = "Old Sedan",
            vehicleType = "Car: Inline-4 Cylinder",
            year = 2018,
            odometer = 42_000
        )

        repository.insertScan(
            EngineScan(
                vehicleName = "Old Sedan",
                vehicleType = "Car: Inline-4 Cylinder",
                healthScore = 88,
                timestamp = 1000L,
                isBaseline = true,
                issueName = "Healthy Idle",
                issueDescription = "Smooth rhythm",
                urgency = "MONITOR",
                repairCostEstimate = "$0",
                mechanicRecommendation = "No action needed",
                mechanicPhrase = "Normal idle"
            )
        )
        repository.insertActivity(
            MaintenanceActivity(
                vehicleName = "Old Sedan",
                title = "Oil Change",
                type = "MAINTENANCE",
                status = "COMPLETED",
                dateEpochMs = 2000L,
                mileage = 42_000,
                cost = 70.0
            )
        )

        val updated = repository.updateVehicleProfile(
            vehicleId = vehicle.id,
            newName = "Honda Accord",
            newType = "Car: V6",
            newYear = 2019,
            newOdometer = 45_500
        )

        assertNotNull(updated)
        assertEquals("Honda Accord", updated!!.name)
        assertEquals(45_500, updated.odometer)

        val renamedScans = repository.getScansForVehicle("Honda Accord").first()
        val oldScans = repository.getScansForVehicle("Old Sedan").first()
        val renamedActivities = repository.getActivitiesForVehicle("Honda Accord").first()

        assertEquals(1, renamedScans.size)
        assertEquals(0, oldScans.size)
        assertEquals(1, renamedActivities.size)
    }

    @Test
    fun `baseline promotion ensures only one reference scan per vehicle`() = runTest {
        val id1 = repository.insertScan(
            EngineScan(
                vehicleName = "Civic",
                vehicleType = "Car: Inline-4 Cylinder",
                healthScore = 92,
                timestamp = 1000L,
                isBaseline = true,
                issueName = "Clean Idle",
                issueDescription = "Normal",
                urgency = "MONITOR",
                repairCostEstimate = "$0",
                mechanicRecommendation = "Continue routine maintenance",
                mechanicPhrase = "Normal"
            )
        ).toInt()

        val id2 = repository.insertScan(
            EngineScan(
                vehicleName = "Civic",
                vehicleType = "Car: Inline-4 Cylinder",
                healthScore = 95,
                timestamp = 2000L,
                isBaseline = false,
                issueName = "Post-Service Idle",
                issueDescription = "Fresh oil",
                urgency = "MONITOR",
                repairCostEstimate = "$0",
                mechanicRecommendation = "No action needed",
                mechanicPhrase = "Quiet"
            )
        ).toInt()

        repository.setBaselineScan("Civic", id2)

        val allCivicScans = repository.getScansForVehicle("Civic").first()
        val scan1 = allCivicScans.first { it.id == id1 }
        val scan2 = allCivicScans.first { it.id == id2 }
        assertFalse(scan1.isBaseline)
        assertTrue(scan2.isBaseline)
    }

    @Test
    fun `deleting a scan removes its stored audio file from disk`() = runTest {
        val tempAudio = File(context.filesDir, "test_engine_scan_${System.nanoTime()}.wav").apply {
            writeBytes(byteArrayOf(1, 2, 3, 4))
        }
        assertTrue(tempAudio.exists())

        val scanId = repository.insertScan(
            EngineScan(
                vehicleName = "Civic",
                vehicleType = "Car: Inline-4 Cylinder",
                healthScore = 80,
                timestamp = 5000L,
                isBaseline = false,
                issueName = "Belt Chirp",
                issueDescription = "Squeak at idle",
                urgency = "SCHEDULE_CHECK",
                repairCostEstimate = "$90 - $150",
                mechanicRecommendation = "Inspect serpentine belt tension",
                mechanicPhrase = "Belt squeak",
                audioFilePath = tempAudio.absolutePath
            )
        ).toInt()

        repository.deleteScanById(scanId)

        assertFalse("Orphan audio file should be deleted when scan is removed", tempAudio.exists())
        assertEquals(0, repository.getAllScansOnce().size)
    }

    @Test
    fun `backup export and repeated restore deduplicates scans and service items`() = runTest {
        val vehicle = repository.saveAndActivateVehicle("Yamaha MT-07", "Motorcycle: Parallel-Twin", 2022, 9500)
        repository.insertScan(
            EngineScan(
                vehicleName = vehicle.name,
                vehicleType = vehicle.vehicleType,
                healthScore = 90,
                timestamp = 123_456_789L,
                isBaseline = true,
                issueName = "Normal Twin Hum",
                issueDescription = "Balanced",
                urgency = "MONITOR",
                repairCostEstimate = "$0",
                mechanicRecommendation = "No action needed",
                mechanicPhrase = "Healthy"
            )
        )
        repository.insertActivity(
            MaintenanceActivity(
                vehicleName = vehicle.name,
                title = "Chain Lubrication",
                type = "MAINTENANCE",
                status = "COMPLETED",
                dateEpochMs = 123_456_000L,
                mileage = 9500,
                cost = 15.0
            )
        )

        val json = LocalBackupManager.serializeToJson(
            vehicles = listOf(vehicle),
            scans = repository.getAllScansOnce(),
            activities = repository.getAllActivitiesOnce()
        )

        // First re-import against existing DB: all scans and activities already exist -> skipped
        val firstReimport = LocalBackupManager.importFromJson(json, repository)
        assertTrue(firstReimport is BackupOperationResult.Success)
        val summary1 = (firstReimport as BackupOperationResult.Success).summary
        assertEquals(0, summary1.scansCount)
        assertEquals(0, summary1.activitiesCount)
        assertEquals(2, summary1.skippedDuplicates)
        assertEquals(1, repository.getAllScansOnce().size)
        assertEquals(1, repository.getAllActivitiesOnce().size)

        // Wipe DB and restore from backup JSON -> restores cleanly once
        repository.clearAll()
        assertEquals(0, repository.getAllScansOnce().size)

        val cleanRestore = LocalBackupManager.importFromJson(json, repository)
        assertTrue(cleanRestore is BackupOperationResult.Success)
        val summary2 = (cleanRestore as BackupOperationResult.Success).summary
        assertEquals(1, summary2.scansCount)
        assertEquals(1, summary2.activitiesCount)
        assertEquals(0, summary2.skippedDuplicates)
        assertEquals(1, repository.getAllScansOnce().size)
        assertEquals(1, repository.getAllActivitiesOnce().size)
    }

    @Test
    fun `migration 5 to 6 preserves scans and backfills vehicle profiles`() = runTest {
        val dbName = "migration_test_${System.nanoTime()}.db"
        val dbFile = context.getDatabasePath(dbName)
        dbFile.parentFile?.mkdirs()

        // Create a v5 schema database with one scan (without customTag/userNotes/vehicle_profiles)
        val rawDb = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        rawDb.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `engine_scans` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `vehicleName` TEXT NOT NULL,
                `vehicleType` TEXT NOT NULL,
                `healthScore` INTEGER NOT NULL,
                `timestamp` INTEGER NOT NULL,
                `isBaseline` INTEGER NOT NULL,
                `issueName` TEXT NOT NULL,
                `issueDescription` TEXT NOT NULL,
                `urgency` TEXT NOT NULL,
                `repairCostEstimate` TEXT NOT NULL,
                `mechanicPhrase` TEXT NOT NULL,
                `mechanicRecommendation` TEXT NOT NULL,
                `audioFilePath` TEXT,
                `symptomNotes` TEXT NOT NULL,
                `rawAudioAnalysisSummary` TEXT NOT NULL,
                `voiceNotePath` TEXT,
                `voiceNoteDurationMs` INTEGER NOT NULL
            )
            """.trimIndent()
        )
        rawDb.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `maintenance_activities` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `vehicleName` TEXT NOT NULL,
                `title` TEXT NOT NULL,
                `type` TEXT NOT NULL,
                `status` TEXT NOT NULL,
                `dateEpochMs` INTEGER NOT NULL,
                `cost` REAL NOT NULL,
                `notes` TEXT NOT NULL,
                `mileage` INTEGER NOT NULL,
                `intervalMiles` INTEGER NOT NULL,
                `intervalDays` INTEGER NOT NULL
            )
            """.trimIndent()
        )
        rawDb.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `diagnostic_records` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `vehicleName` TEXT NOT NULL,
                `timestamp` INTEGER NOT NULL,
                `soundFrequencyData` TEXT NOT NULL,
                `healthStatus` TEXT NOT NULL,
                `healthScore` INTEGER NOT NULL,
                `aiDiagnosticSummary` TEXT NOT NULL,
                `errorDetails` TEXT
            )
            """.trimIndent()
        )
        rawDb.execSQL(
            """
            INSERT INTO engine_scans (
                vehicleName, vehicleType, healthScore, timestamp, isBaseline,
                issueName, issueDescription, urgency, repairCostEstimate,
                mechanicPhrase, mechanicRecommendation, audioFilePath,
                symptomNotes, rawAudioAnalysisSummary, voiceNotePath, voiceNoteDurationMs
            ) VALUES (
                'Legacy Civic', 'Car: Inline-4 Cylinder', 87, 1700000000000, 1,
                'Normal Idle', 'Quiet idle', 'SAFE', '$0',
                'Normal', 'No action needed', NULL,
                '', '48 dB RMS', NULL, 0
            )
            """.trimIndent()
        )
        rawDb.version = 5
        rawDb.close()

        val migratedDb = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
            .addMigrations(AppDatabase.MIGRATION_5_6)
            .fallbackToDestructiveMigrationFrom(1, 2, 3, 4)
            .allowMainThreadQueries()
            .build()

        try {
            val scans = migratedDb.engineScanDao().getAllScansOnce()
            assertEquals(1, scans.size)
            assertEquals("Legacy Civic", scans.first().vehicleName)
            assertEquals("", scans.first().customTag)
            assertEquals("", scans.first().userNotes)

            val vehicles = migratedDb.vehicleProfileDao().getAllVehicles().first()
            assertEquals(1, vehicles.size)
            assertEquals("Legacy Civic", vehicles.first().name)
            assertTrue(vehicles.first().isActive)
        } finally {
            migratedDb.close()
            dbFile.delete()
        }
    }
}
