package com.soloprono.motorsonar.util

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.soloprono.motorsonar.MainActivity
import com.soloprono.motorsonar.R
import com.soloprono.motorsonar.data.MaintenanceActivity
import com.soloprono.motorsonar.data.TranslationManager
import com.soloprono.motorsonar.data.VehicleProfile
import java.util.concurrent.TimeUnit

data class DueMaintenanceItem(
    val activity: MaintenanceActivity,
    val isOverdue: Boolean,
    val dueDateEpochMs: Long,
    val daysRemaining: Int? = null,
    val distanceRemaining: Int? = null
)

object MaintenanceAlertManager {
    const val EXTRA_OPEN_DESTINATION = "open_destination"
    const val DESTINATION_PLANNER = "maintenance_planner"

    private const val CHANNEL_ID = "motorsonar_maintenance_alerts"
    private const val UNIQUE_WORK_NAME = "motorsonar_daily_service_check"
    private const val NOTIFICATION_ID = 4102
    private const val PREFS_NAME = "motosonar_prefs"
    private const val KEY_LAST_NOTIFIED_SIGNATURE = "last_maintenance_notified_sig"

    /**
     * Evaluates planned activities and recurring completed intervals using BOTH time (intervalDays)
     * and vehicle odometer mileage (intervalMiles) to identify overdue or upcoming services.
     */
    fun computeDueItems(
        activities: List<MaintenanceActivity>,
        vehiclesByName: Map<String, VehicleProfile> = emptyMap(),
        nowMs: Long = System.currentTimeMillis(),
        lookaheadDays: Int = 14,
        mileageLookahead: Int = 500
    ): List<DueMaintenanceItem> {
        val dayMs = TimeUnit.DAYS.toMillis(1)
        val lookaheadMs = lookaheadDays * dayMs

        return activities.mapNotNull { activity ->
            // 1. Evaluate time-based due status
            val dueMs: Long? = when {
                activity.status.equals("PLANNED", ignoreCase = true) -> activity.dateEpochMs
                activity.status.equals("COMPLETED", ignoreCase = true) && activity.intervalDays > 0 ->
                    activity.dateEpochMs + activity.intervalDays * dayMs
                else -> null
            }
            val diffMs = dueMs?.let { it - nowMs }
            val isTimeDue = diffMs != null && diffMs <= lookaheadMs
            val isTimeOverdue = diffMs != null && diffMs < 0
            val daysRemaining = if (isTimeDue && diffMs != null) (diffMs / dayMs).toInt() else null

            // 2. Evaluate odometer mileage-based due status
            val vehicleOdometer = vehiclesByName[activity.vehicleName]?.odometer ?: 0
            val targetMileage: Int? = when {
                vehicleOdometer <= 0 -> null
                activity.status.equals("COMPLETED", ignoreCase = true) && activity.intervalMiles > 0 && activity.mileage > 0 ->
                    activity.mileage + activity.intervalMiles
                activity.status.equals("PLANNED", ignoreCase = true) && activity.mileage > 0 ->
                    activity.mileage
                else -> null
            }
            val distRemaining = targetMileage?.let { it - vehicleOdometer }
            val isMileageDue = distRemaining != null && distRemaining <= mileageLookahead
            val isMileageOverdue = distRemaining != null && distRemaining <= 0

            if (!isTimeDue && !isMileageDue) {
                return@mapNotNull null
            }

            DueMaintenanceItem(
                activity = activity,
                isOverdue = isTimeOverdue || isMileageOverdue,
                dueDateEpochMs = dueMs ?: nowMs,
                daysRemaining = daysRemaining,
                distanceRemaining = if (isMileageDue) distRemaining else null
            )
        }.sortedWith(
            compareByDescending<DueMaintenanceItem> { it.isOverdue }
                .thenBy { it.distanceRemaining ?: Int.MAX_VALUE }
                .thenBy { it.dueDateEpochMs }
        )
    }

    fun buildNextRecurringActivity(
        completed: MaintenanceActivity,
        nowMs: Long = System.currentTimeMillis()
    ): MaintenanceActivity? {
        if (completed.intervalDays <= 0 && completed.intervalMiles <= 0) return null
        val dayMs = TimeUnit.DAYS.toMillis(1)
        val nextDateMs = if (completed.intervalDays > 0) {
            nowMs + completed.intervalDays * dayMs
        } else {
            nowMs + 90L * dayMs
        }
        val nextMileage = if (completed.intervalMiles > 0 && completed.mileage > 0) {
            completed.mileage + completed.intervalMiles
        } else {
            0
        }
        return MaintenanceActivity(
            vehicleName = completed.vehicleName,
            title = completed.title,
            type = completed.type,
            status = "PLANNED",
            dateEpochMs = nextDateMs,
            cost = completed.cost,
            notes = completed.notes,
            mileage = nextMileage,
            intervalMiles = completed.intervalMiles,
            intervalDays = completed.intervalDays
        )
    }

    fun formatDueSummary(item: DueMaintenanceItem, distanceUnit: String = "km"): String {
        val dist = item.distanceRemaining
        val days = item.daysRemaining
        return when {
            dist != null && dist <= 0 -> "Overdue by ${kotlin.math.abs(dist)} $distanceUnit"
            days != null && days < 0 -> "${kotlin.math.abs(days).coerceAtLeast(1)}d overdue"
            dist != null -> "Due in $dist $distanceUnit"
            days != null && days == 0 -> "Due today"
            days != null -> "Due in ${days}d"
            else -> "Due soon"
        }
    }

    fun formatDueSummary(context: Context, item: DueMaintenanceItem, distanceUnit: String = "km"): String {
        val dist = item.distanceRemaining
        val days = item.daysRemaining
        return when {
            dist != null && dist <= 0 ->
                TranslationManager.getString(context, R.string.due_overdue_distance, kotlin.math.abs(dist), distanceUnit)
            days != null && days < 0 ->
                TranslationManager.getString(context, R.string.due_overdue_days, kotlin.math.abs(days).coerceAtLeast(1))
            dist != null ->
                TranslationManager.getString(context, R.string.due_in_distance, dist, distanceUnit)
            days != null && days == 0 ->
                TranslationManager.getString(context, R.string.due_today)
            days != null ->
                TranslationManager.getString(context, R.string.due_in_days, days)
            else ->
                TranslationManager.getString(context, R.string.due_soon)
        }
    }

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun ensureNotificationChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                ?: return
            val channelName = TranslationManager.getString(context, R.string.settings_maintenance_alerts_title)
            val channelDesc = TranslationManager.getString(context, R.string.settings_maintenance_alerts_desc)
            if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    channelName,
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = channelDesc
                }
                manager.createNotificationChannel(channel)
            }
        }
    }

    fun scheduleDailyCheck(context: Context) {
        try {
            val request = PeriodicWorkRequestBuilder<MaintenanceAlertWorker>(24, TimeUnit.HOURS)
                .setInitialDelay(12, TimeUnit.HOURS)
                .build()
            WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
                UNIQUE_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        } catch (_: Exception) {
        }
    }

    fun cancelDailyCheck(context: Context) {
        try {
            WorkManager.getInstance(context.applicationContext).cancelUniqueWork(UNIQUE_WORK_NAME)
        } catch (_: Exception) {
        }
    }

    fun notifyIfDue(
        context: Context,
        dueItems: List<DueMaintenanceItem>,
        notificationsEnabled: Boolean,
        distanceUnit: String = "km",
        force: Boolean = false
    ) {
        if (!notificationsEnabled || dueItems.isEmpty() || !hasNotificationPermission(context)) {
            return
        }

        val todayBucket = System.currentTimeMillis() / TimeUnit.DAYS.toMillis(1)
        val signature = "$todayBucket:${dueItems.joinToString(",") { "${it.activity.id}_${it.isOverdue}_${it.distanceRemaining}" }}"
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (!force && prefs.getString(KEY_LAST_NOTIFIED_SIGNATURE, null) == signature) {
            return
        }

        ensureNotificationChannel(context)

        val topItem = dueItems.first()
        val overdueCount = dueItems.count { it.isOverdue }
        val title = if (overdueCount > 0) {
            TranslationManager.getString(context, R.string.notif_service_overdue_title, topItem.activity.vehicleName)
        } else {
            TranslationManager.getString(context, R.string.notif_service_due_title, topItem.activity.vehicleName)
        }
        val summary = formatDueSummary(context, topItem, distanceUnit)
        val body = if (dueItems.size == 1) {
            TranslationManager.getString(context, R.string.notif_service_single_body, topItem.activity.title, summary)
        } else {
            TranslationManager.getString(context, R.string.notif_service_multi_body, topItem.activity.title, dueItems.size - 1)
        }

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_OPEN_DESTINATION, DESTINATION_PLANNER)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            NOTIFICATION_ID,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()

        try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
            prefs.edit().putString(KEY_LAST_NOTIFIED_SIGNATURE, signature).apply()
        } catch (_: SecurityException) {
        }
    }

    fun cancelNotifications(context: Context) {
        try {
            NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
        } catch (_: Exception) {
        }
    }
}
