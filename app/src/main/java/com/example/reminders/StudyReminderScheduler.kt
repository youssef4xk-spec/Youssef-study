package com.example.reminders

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import android.util.Log
import com.example.data.local.DailyScheduleEngine
import com.example.data.local.SchedulePreferences
import com.example.data.local.TeacherLesson
import java.util.Calendar

object StudyReminderScheduler {
    private const val TAG = "StudyReminderScheduler"

    const val CHANNEL_REMINDERS = "full_mark_reminders"
    const val CHANNEL_ALARMS = "full_mark_alarms"

    const val EXTRA_TITLE = "extra_title"
    const val EXTRA_BODY = "extra_body"
    const val EXTRA_ALARM_STYLE = "extra_alarm_style"
    const val EXTRA_IS_DAILY_REPEAT = "extra_is_daily_repeat"
    const val EXTRA_LESSON_ID = "extra_lesson_id"
    const val EXTRA_LESSON_DAY = "extra_lesson_day"
    const val EXTRA_NOTIF_ID = "extra_notif_id"

    private const val REQ_DAILY_REMINDER = 1001
    private const val REQ_TEACHER_BASE = 2000

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val reminderChannel = NotificationChannel(
            CHANNEL_REMINDERS,
            "Daily Study Reminders",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Reminds you about today's Full Mark study plan and teacher lessons"
            enableVibration(true)
        }

        val alarmSound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        val audioAttrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        val alarmChannel = NotificationChannel(
            CHANNEL_ALARMS,
            "Study Alarms",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "High-priority alarm sound for scheduled study sessions and lessons"
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 500, 250, 500, 250, 600)
            setSound(alarmSound, audioAttrs)
        }

        nm.createNotificationChannel(reminderChannel)
        nm.createNotificationChannel(alarmChannel)
    }

    fun rescheduleAll(context: Context) {
        ensureChannels(context)
        val settings = SchedulePreferences.loadReminderSettings(context)
        val lessons = SchedulePreferences.loadTeacherLessons(context)
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

        cancelDailyReminder(context, alarmManager)
        cancelTeacherReminders(context, alarmManager, lessons)

        if (settings.dailyEnabled) {
            scheduleNextDailyReminder(context, alarmManager, settings.dailyHour, settings.dailyMinute, settings.alarmStyle)
        }

        if (settings.teacherRemindersEnabled) {
            lessons.forEachIndexed { idx, lesson ->
                lesson.daysOfWeek.forEach { dayOfWeek ->
                    scheduleNextTeacherLessonReminder(context, alarmManager, lesson, dayOfWeek, idx, settings.alarmStyle)
                }
            }
        }
    }

    fun scheduleNextDailyReminder(
        context: Context,
        alarmManager: AlarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager,
        hour: Int,
        minute: Int,
        alarmStyle: Boolean
    ) {
        val now = Calendar.getInstance()
        val target = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (before(now) || timeInMillis <= now.timeInMillis + 5_000L) {
                add(Calendar.DAY_OF_YEAR, 1)
            }
        }

        val intent = Intent(context, ReminderReceiver::class.java).apply {
            putExtra(EXTRA_TITLE, if (alarmStyle) "Full Mark Study Alarm" else "Time to Study • Full Mark")
            putExtra(EXTRA_BODY, "Tap to see today's calendar sessions and keep your streak alive!")
            putExtra(EXTRA_ALARM_STYLE, alarmStyle)
            putExtra(EXTRA_IS_DAILY_REPEAT, true)
            putExtra(EXTRA_NOTIF_ID, REQ_DAILY_REMINDER)
        }

        val pi = PendingIntent.getBroadcast(
            context,
            REQ_DAILY_REMINDER,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        scheduleExactOrAllowWhileIdle(alarmManager, target.timeInMillis, pi)
        Log.d(TAG, "Scheduled daily reminder for ${target.time} (alarm=$alarmStyle)")
    }

    fun scheduleNextTeacherLessonReminder(
        context: Context,
        alarmManager: AlarmManager,
        lesson: TeacherLesson,
        dayOfWeek: Int,
        lessonIndex: Int,
        alarmStyle: Boolean
    ) {
        val now = Calendar.getInstance()
        val target = Calendar.getInstance().apply {
            set(Calendar.DAY_OF_WEEK, dayOfWeek)
            set(Calendar.HOUR_OF_DAY, lesson.startHour)
            set(Calendar.MINUTE, lesson.startMinute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            add(Calendar.MINUTE, -lesson.reminderMinutesBefore)
            if (before(now) || timeInMillis <= now.timeInMillis + 5_000L) {
                add(Calendar.WEEK_OF_YEAR, 1)
            }
        }

        val reqCode = REQ_TEACHER_BASE + (lessonIndex * 10) + dayOfWeek
        val teacherPart = if (lesson.teacherName.isNotBlank()) " with ${lesson.teacherName}" else ""
        val minText = if (lesson.reminderMinutesBefore > 0) "in ${lesson.reminderMinutesBefore} min" else "now"

        val intent = Intent(context, ReminderReceiver::class.java).apply {
            putExtra(EXTRA_TITLE, "${lesson.subject} Lesson $minText")
            putExtra(
                EXTRA_BODY,
                "Teacher lesson$teacherPart (${DailyScheduleEngine.formatLessonRange(lesson)})"
            )
            putExtra(EXTRA_ALARM_STYLE, alarmStyle)
            putExtra(EXTRA_IS_DAILY_REPEAT, false)
            putExtra(EXTRA_LESSON_ID, lesson.id)
            putExtra(EXTRA_LESSON_DAY, dayOfWeek)
            putExtra(EXTRA_NOTIF_ID, reqCode)
        }

        val pi = PendingIntent.getBroadcast(
            context,
            reqCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        scheduleExactOrAllowWhileIdle(alarmManager, target.timeInMillis, pi)
    }

    fun triggerImmediateTestReminder(context: Context, alarmStyle: Boolean, message: String) {
        ensureChannels(context)
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            putExtra(EXTRA_TITLE, if (alarmStyle) "Full Mark Test Alarm" else "Full Mark Reminder")
            putExtra(EXTRA_BODY, message)
            putExtra(EXTRA_ALARM_STYLE, alarmStyle)
            putExtra(EXTRA_IS_DAILY_REPEAT, false)
            putExtra(EXTRA_NOTIF_ID, 9991)
        }
        context.sendBroadcast(intent)
    }

    private fun cancelDailyReminder(context: Context, alarmManager: AlarmManager) {
        val intent = Intent(context, ReminderReceiver::class.java)
        val pi = PendingIntent.getBroadcast(
            context,
            REQ_DAILY_REMINDER,
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (pi != null) alarmManager.cancel(pi)
    }

    private fun cancelTeacherReminders(
        context: Context,
        alarmManager: AlarmManager,
        lessons: List<TeacherLesson>
    ) {
        val maxIdx = (lessons.size + 10).coerceAtMost(40)
        for (i in 0 until maxIdx) {
            for (d in Calendar.SUNDAY..Calendar.SATURDAY) {
                val reqCode = REQ_TEACHER_BASE + (i * 10) + d
                val intent = Intent(context, ReminderReceiver::class.java)
                val pi = PendingIntent.getBroadcast(
                    context,
                    reqCode,
                    intent,
                    PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
                )
                if (pi != null) alarmManager.cancel(pi)
            }
        }
    }

    private fun scheduleExactOrAllowWhileIdle(
        alarmManager: AlarmManager,
        triggerAtMillis: Long,
        pendingIntent: PendingIntent
    ) {
        val canExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            alarmManager.canScheduleExactAlarms()
        } else {
            true
        }
        try {
            if (canExact) {
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerAtMillis,
                    pendingIntent
                )
            } else {
                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerAtMillis,
                    pendingIntent
                )
            }
        } catch (e: SecurityException) {
            Log.w(TAG, "Exact alarm permission missing; falling back to inexact allowWhileIdle", e)
            alarmManager.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                triggerAtMillis,
                pendingIntent
            )
        }
    }
}
