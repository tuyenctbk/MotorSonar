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
import com.soloprono.motorsonar.MainActivity
import com.soloprono.motorsonar.R
import com.soloprono.motorsonar.data.MaintenanceActivity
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
    private const val CHANNEL_NAME = "Service Reminders"
    private const val CHANNEL_DESC = "Alerts when scheduled vehicle maintenance or mileage service is due"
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
            if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    CHANNEL_NAME,
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = CHANNEL_DESC
                }
                manager.createNotificationChannel(channel)
            }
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
            "Service Overdue: ${topItem.activity.vehicleName}"
        } else {
            "Service Reminder: ${topItem.activity.vehicleName}"
        }
        val body = if (dueItems.size == 1) {
            "${topItem.activity.title} (${formatDueSummary(topItem, distanceUnit)}). Tap to open Service log."
        } else {
            "${topItem.activity.title} and ${dueItems.size - 1} more service item(s) need attention."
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
