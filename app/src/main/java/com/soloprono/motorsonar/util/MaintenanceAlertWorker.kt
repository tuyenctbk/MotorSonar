package com.soloprono.motorsonar.util

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.soloprono.motorsonar.data.AppDatabase
import com.soloprono.motorsonar.data.TranslationManager
import com.soloprono.motorsonar.data.UserPreferencesManager
import kotlinx.coroutines.flow.first

/**
 * Periodic daily background worker that evaluates both date-based and odometer-based
 * maintenance reminders even when the app is not actively open.
 */
class MaintenanceAlertWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        return try {
            TranslationManager.initialize(applicationContext)
            val prefs = UserPreferencesManager.getInstance(applicationContext)
            val notificationsEnabled = prefs.notificationsEnabled.first()
            if (!notificationsEnabled) {
                MaintenanceAlertManager.cancelNotifications(applicationContext)
                return Result.success()
            }

            val units = prefs.unitsOfMeasurement.first()
            val distanceUnit = if (units == "Imperial") "mi" else "km"

            val db = AppDatabase.getDatabase(applicationContext)
            val activities = db.maintenanceActivityDao().getAllActivities().first()
            val vehicles = db.vehicleProfileDao().getAllVehicles().first()
            val dueItems = MaintenanceAlertManager.computeDueItems(
                activities = activities,
                vehiclesByName = vehicles.associateBy { it.name }
            )

            if (dueItems.isNotEmpty()) {
                MaintenanceAlertManager.notifyIfDue(
                    context = applicationContext,
                    dueItems = dueItems,
                    notificationsEnabled = true,
                    distanceUnit = distanceUnit,
                    force = false
                )
            }
            Result.success()
        } catch (_: Exception) {
            Result.retry()
        }
    }
}
