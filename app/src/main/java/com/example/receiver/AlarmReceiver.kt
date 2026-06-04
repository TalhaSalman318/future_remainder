package com.example.receiver

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.data.AppDatabase
import com.example.data.Reminder
import com.example.utils.ReminderScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class AlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        val reminderId = intent.getIntExtra("REMINDER_ID", -1)

        Log.d("AlarmReceiver", "Alarm received! Action: $action, ReminderId: $reminderId")

        if (action == Intent.ACTION_BOOT_COMPLETED) {
            // Reschedule active reminders after reboot
            rescheduleAllActiveReminders(context)
            return
        }

        if (reminderId == -1) return

        val scope = CoroutineScope(Dispatchers.IO)
        scope.launch {
            val db = AppDatabase.getDatabase(context)
            val dao = db.reminderDao()
            val reminder = dao.getReminderById(reminderId)

            if (reminder != null && reminder.isActive) {
                // 1. Show notification to user
                showNotification(context, reminder)

                // 2. Handle rescheduling or updating state
                if (reminder.repeatType != "NONE") {
                    val nextTime = calculateNextTriggerTime(reminder.targetTime, reminder.repeatType)
                    val updatedReminder = reminder.copy(
                        targetTime = nextTime,
                        isSent = false
                    )
                    dao.updateReminder(updatedReminder)
                    // Schedule next occurrence
                    ReminderScheduler.scheduleReminder(context, updatedReminder)
                    Log.d("AlarmReceiver", "Rescheduled recurring reminder: id=${reminder.id}, nextTime=$nextTime")
                } else {
                    val updatedReminder = reminder.copy(isSent = true, isActive = false)
                    dao.updateReminder(updatedReminder)
                    Log.d("AlarmReceiver", "Completed one-time reminder: id=${reminder.id}")
                }
            }
        }
    }

    private fun showNotification(context: Context, reminder: Reminder) {
        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channelId = "reminder_channel_v1"

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channelName = "Smart Reminders Service"
            val channelDescription = "Critical alerts for scheduled reminders & future messages"
            val importance = NotificationManager.IMPORTANCE_HIGH
            val channel = NotificationChannel(channelId, channelName, importance).apply {
                description = channelDescription
                enableLights(true)
                enableVibration(true)
            }
            notificationManager.createNotificationChannel(channel)
        }

        // Tap action: opens MainActivity
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        val pendingIntentFlags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        val pendingIntent = PendingIntent.getActivity(context, reminder.id, openIntent, pendingIntentFlags)

        val categoryLabel = when (reminder.category) {
            "Future Message" -> "📨 Future Message to ${reminder.recipient ?: "Someone"}"
            "Work" -> "💼 Work Task"
            "Personal" -> "🎯 Personal List"
            "Health" -> "💊 Health & Vital"
            else -> "🔔 Scheduled Reminder"
        }

        // Standard icon: can use default application launcher icon
        val iconRes = android.R.drawable.ic_lock_idle_alarm

        val notificationBuilder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(iconRes)
            .setContentTitle(reminder.title)
            .setContentText(reminder.message)
            .setSubText(categoryLabel)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setDefaults(NotificationCompat.DEFAULT_ALL)

        notificationManager.notify(reminder.id, notificationBuilder.build())
    }

    private fun calculateNextTriggerTime(currentTime: Long, repeatType: String): Long {
        val oneDay = 24 * 60 * 60 * 1000L
        return when (repeatType) {
            "DAILY" -> currentTime + oneDay
            "WEEKLY" -> currentTime + 7 * oneDay
            "MONTHLY" -> currentTime + 30 * oneDay
            else -> currentTime + oneDay
        }
    }

    private fun rescheduleAllActiveReminders(context: Context) {
        CoroutineScope(Dispatchers.IO).launch {
            val db = AppDatabase.getDatabase(context)
            val activeList = db.reminderDao().getActiveRemindersList()
            val now = System.currentTimeMillis()
            for (reminder in activeList) {
                if (reminder.targetTime < now && reminder.repeatType == "NONE") {
                    // Missed one-time alarms while device was off, mark them complete but notify user
                    db.reminderDao().updateReminder(reminder.copy(isSent = true, isActive = false))
                } else {
                    // Recurring or future alarm, schedule appropriately
                    var adjustedTime = reminder.targetTime
                    while (adjustedTime < now && reminder.repeatType != "NONE") {
                        adjustedTime = calculateNextTriggerTime(adjustedTime, reminder.repeatType)
                    }
                    val updated = reminder.copy(targetTime = adjustedTime)
                    db.reminderDao().updateReminder(updated)
                    ReminderScheduler.scheduleReminder(context, updated)
                }
            }
        }
    }
}
