package com.soloprono.motorsonar.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        EngineScan::class,
        MaintenanceActivity::class,
        DiagnosticRecord::class,
        VehicleProfile::class
    ],
    version = 6,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun engineScanDao(): EngineScanDao
    abstract fun maintenanceActivityDao(): MaintenanceActivityDao
    abstract fun diagnosticRecordDao(): DiagnosticRecordDao
    abstract fun vehicleProfileDao(): VehicleProfileDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        /**
         * Safe non-destructive migration from v5 -> v6:
         * Adds the `vehicle_profiles` table and backfills any existing vehicles from `engine_scans`
         * so zero user scan history is lost on upgrade.
         */
        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Ensure customTag and userNotes columns exist safely on older v5 installs if needed
                val cursor = db.query("PRAGMA table_info(engine_scans)")
                val existingCols = mutableSetOf<String>()
                cursor.use {
                    val nameIdx = it.getColumnIndex("name")
                    while (it.moveToNext()) {
                        if (nameIdx >= 0) existingCols.add(it.getString(nameIdx))
                    }
                }
                if ("customTag" !in existingCols) {
                    db.execSQL("ALTER TABLE engine_scans ADD COLUMN customTag TEXT NOT NULL DEFAULT ''")
                }
                if ("userNotes" !in existingCols) {
                    db.execSQL("ALTER TABLE engine_scans ADD COLUMN userNotes TEXT NOT NULL DEFAULT ''")
                }

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `vehicle_profiles` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `name` TEXT NOT NULL,
                        `vehicleType` TEXT NOT NULL,
                        `year` INTEGER NOT NULL DEFAULT 0,
                        `odometer` INTEGER NOT NULL DEFAULT 0,
                        `isActive` INTEGER NOT NULL DEFAULT 0,
                        `createdAt` INTEGER NOT NULL DEFAULT 0
                    )
                    """.trimIndent()
                )

                // Backfill distinct vehicles from existing scan history
                db.execSQL(
                    """
                    INSERT INTO vehicle_profiles (name, vehicleType, year, odometer, isActive, createdAt)
                    SELECT vehicleName, MAX(vehicleType), 0, 0, 0, MIN(timestamp)
                    FROM engine_scans
                    WHERE vehicleName != ''
                    GROUP BY vehicleName
                    """.trimIndent()
                )

                // Mark the most recently created vehicle as active if any exist
                db.execSQL(
                    """
                    UPDATE vehicle_profiles
                    SET isActive = 1
                    WHERE id = (SELECT id FROM vehicle_profiles ORDER BY createdAt DESC LIMIT 1)
                    """.trimIndent()
                )
            }
        }

        fun getDatabase(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "enginesound_database"
                )
                    .addMigrations(MIGRATION_5_6)
                    .fallbackToDestructiveMigrationFrom(1, 2, 3, 4)
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
