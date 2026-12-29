package com.example.reminders

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.data.local.SchedulePreferences

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        StudyReminderScheduler.ensureChannels(context)

        val title = intent.getStringExtra(StudyReminderScheduler.EXTRA_TITLE) ?: "Full Mark Reminder"
        val body = intent.getStringExtra(StudyReminderScheduler.EXTRA_BODY) ?: "Open your daily study schedule."
        val alarmStyle = intent.getBooleanExtra(StudyReminderScheduler.EXTRA_ALARM_STYLE, false)
        val isDailyRepeat = intent.getBooleanExtra(StudyReminderScheduler.EXTRA_IS_DAILY_REPEAT, false)
        val alarmKind = intent.getStringExtra(StudyReminderScheduler.EXTRA_ALARM_KIND)
        val lessonId = intent.getStringExtra(StudyReminderScheduler.EXTRA_LESSON_ID)
        val lessonDay = intent.getIntExtra(StudyReminderScheduler.EXTRA_LESSON_DAY, -1)
        val notifId = intent.getIntExtra(StudyReminderScheduler.EXTRA_NOTIF_ID, 1001)

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPi = PendingIntent.getActivity(
            context,
            notifId,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val channelId = if (alarmStyle) {
            StudyReminderScheduler.CHANNEL_ALARMS
        } else {
            StudyReminderScheduler.CHANNEL_REMINDERS
        }

        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(contentPi)
            .setAutoCancel(true)
            .setPriority(if (alarmStyle) NotificationCompat.PRIORITY_MAX else NotificationCompat.PRIORITY_HIGH)

        if (alarmStyle) {
            val alarmSound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            builder.setCategory(NotificationCompat.CATEGORY_ALARM)
                .setSound(alarmSound)
                .setVibrate(longArrayOf(0, 500, 250, 500, 250, 600))
        }

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(notifId, builder.build())

        // Reschedule recurring daily / wake-up / sleep / weekly teacher alarm
        if (isDailyRepeat) {
            val settings = SchedulePreferences.loadReminderSettings(context)
            when (alarmKind) {
                StudyReminderScheduler.KIND_WAKE_UP -> if (settings.wakeUpAlarmEnabled) {
                    StudyReminderScheduler.scheduleNextWakeUpAlarm(
                        context = context,
                        hour = settings.wakeUpHour,
                        minute = settings.wakeUpMinute
                    )
                }
                StudyReminderScheduler.KIND_SLEEP -> if (settings.sleepAlarmEnabled) {
                    StudyReminderScheduler.scheduleNextSleepAlarm(
                        context = context,
                        hour = settings.sleepHour,
                        minute = settings.sleepMinute
                    )
                }
                else -> if (settings.dailyEnabled) {
                    StudyReminderScheduler.scheduleNextDailyReminder(
                        context = context,
                        hour = settings.dailyHour,
                        minute = settings.dailyMinute,
                        alarmStyle = settings.alarmStyle
                    )
                }
            }
        } else if (!lessonId.isNullOrBlank() && lessonDay in 1..7) {
            val lessons = SchedulePreferences.loadTeacherLessons(context)
            val settings = SchedulePreferences.loadReminderSettings(context)
            val idx = lessons.indexOfFirst { it.id == lessonId }
            if (idx >= 0 && settings.teacherRemindersEnabled) {
                val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as android.app.AlarmManager
                StudyReminderScheduler.scheduleNextTeacherLessonReminder(
                    context = context,
                    alarmManager = alarmManager,
                    lesson = lessons[idx],
                    dayOfWeek = lessonDay,
                    lessonIndex = idx,
                    alarmStyle = settings.alarmStyle
                )
            }
        }
    }
}
