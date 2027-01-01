package com.dip.attendify.notifications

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
import com.dip.attendify.MainActivity
import com.dip.attendify.R

object AttendifyNotificationHelper {

    const val CHANNEL_ATTENDANCE = "attendance_reminders"
    const val CHANNEL_TASKS = "task_alerts"
    const val CHANNEL_WARNINGS = "attendance_warnings"

    private const val NOTIF_ID_MARK = 1001
    private const val NOTIF_ID_TASKS = 1002
    private const val NOTIF_ID_LOW_ATT = 1003

    fun createChannels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val channels = listOf(
            NotificationChannel(
                CHANNEL_ATTENDANCE,
                "Attendance Reminders",
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = "Daily reminders to mark your classes"
            },
            NotificationChannel(
                CHANNEL_TASKS,
                "Tasks & Termwork Deadlines",
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = "Due today, overdue, and submission imminent alerts"
            },
            NotificationChannel(
                CHANNEL_WARNINGS,
                "Low Attendance Alerts",
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = "Warnings when a subject drops below your target attendance"
            },
        )
        manager.createNotificationChannels(channels)
    }

    fun hasPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun postMarkReminder(context: Context, unmarkedCount: Int) {
        if (!hasPermission(context)) return
        val text = if (unmarkedCount == 1) {
            "You have 1 unmarked session today."
        } else {
            "You have $unmarkedCount unmarked sessions today."
        }
        post(
            context = context,
            id = NOTIF_ID_MARK,
            channelId = CHANNEL_ATTENDANCE,
            title = "Mark Today's Attendance",
            body = text,
        )
    }

    fun postTaskAlert(context: Context, title: String, body: String) {
        if (!hasPermission(context)) return
        post(
            context = context,
            id = NOTIF_ID_TASKS,
            channelId = CHANNEL_TASKS,
            title = title,
            body = body,
        )
    }

    fun postLowAttendanceAlert(context: Context, body: String) {
        if (!hasPermission(context)) return
        post(
            context = context,
            id = NOTIF_ID_LOW_ATT,
            channelId = CHANNEL_WARNINGS,
            title = "Attendance Warning",
            body = body,
        )
    }

    private fun post(
        context: Context,
        id: Int,
        channelId: String,
        title: String,
        body: String,
    ) {
        createChannels(context)
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            id,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.mipmap.av2)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        NotificationManagerCompat.from(context).notify(id, notification)
    }
}
