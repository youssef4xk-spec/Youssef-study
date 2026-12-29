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
import com.example.MainActivity
import com.example.data.local.DailyScheduleEngine
import com.example.data.local.SchedulePreferences
import com.example.data.local.TeacherLesson
import java.util.Calendar

object StudyReminderScheduler {
    private const val TAG = "StudyReminderScheduler"

    const val CHANNEL_REMINDERS = "full_mark_reminders"
    const val CHANNEL_ALARMS = "full_mark_alarms"
    const val CHANNEL_MISSED_TASKS = "full_mark_missed_tasks"
    const val CHANNEL_FLASHCARDS = "full_mark_flashcards"

    const val EXTRA_TITLE = "extra_title"
    const val EXTRA_BODY = "extra_body"
    const val EXTRA_ALARM_STYLE = "extra_alarm_style"
    const val EXTRA_IS_DAILY_REPEAT = "extra_is_daily_repeat"
    const val EXTRA_ALARM_KIND = "extra_alarm_kind"
    const val EXTRA_LESSON_ID = "extra_lesson_id"
    const val EXTRA_LESSON_DAY = "extra_lesson_day"
    const val EXTRA_NOTIF_ID = "extra_notif_id"
    const val EXTRA_OPEN_FLASHCARDS = "extra_open_flashcards"
    const val EXTRA_IS_TEST = "extra_is_test"

    const val KIND_DAILY = "daily"
    const val KIND_WAKE_UP = "wake_up"
    const val KIND_SLEEP = "sleep"
    const val KIND_TEACHER = "teacher"
    const val KIND_MISSED_TASKS = "missed_tasks"
    const val KIND_FLASHCARD = "flashcard"

    private const val REQ_DAILY_REMINDER = 1001
    private const val REQ_WAKE_UP_ALARM = 1002
    private const val REQ_SLEEP_ALARM = 1003
    private const val REQ_MISSED_TASKS = 1004
    private const val REQ_FLASHCARD = 1005
    private const val REQ_SHOW_ALARM_INFO = 1099
    private const val REQ_TEACHER_BASE = 2000

    fun canScheduleExactAlarms(context: Context): Boolean {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            alarmManager.canScheduleExactAlarms()
        } else {
            true
        }
    }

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
            "Study, Wake-Up & Sleep Alarms",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Exact high-priority alarm sound for wake-up, sleep, study sessions, and lessons"
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 500, 250, 500, 250, 600)
            setSound(alarmSound, audioAttrs)
            lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
        }

        val missedChannel = NotificationChannel(
            CHANNEL_MISSED_TASKS,
            "Unfinished & Missed Task Alerts",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Reminds you when you have forgotten or unfinished study tasks"
            enableVibration(true)
        }

        val flashcardsChannel = NotificationChannel(
            CHANNEL_FLASHCARDS,
            "Daily Lesson Flashcards",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Sends daily questions and key takeaways from your chapters and lessons"
            enableVibration(true)
        }

        nm.createNotificationChannel(reminderChannel)
        nm.createNotificationChannel(alarmChannel)
        nm.createNotificationChannel(missedChannel)
        nm.createNotificationChannel(flashcardsChannel)
    }

    fun rescheduleAll(context: Context) {
        ensureChannels(context)
        val settings = SchedulePreferences.loadReminderSettings(context)
        val lessons = SchedulePreferences.loadTeacherLessons(context)
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

        cancelByRequestCode(context, alarmManager, REQ_DAILY_REMINDER)
        cancelByRequestCode(context, alarmManager, REQ_WAKE_UP_ALARM)
        cancelByRequestCode(context, alarmManager, REQ_SLEEP_ALARM)
        cancelByRequestCode(context, alarmManager, REQ_MISSED_TASKS)
        cancelByRequestCode(context, alarmManager, REQ_FLASHCARD)
        cancelTeacherReminders(context, alarmManager, lessons)

        if (settings.dailyEnabled) {
            scheduleNextDailyReminder(context, alarmManager, settings.dailyHour, settings.dailyMinute, settings.alarmStyle)
        }

        if (settings.wakeUpAlarmEnabled) {
            scheduleNextWakeUpAlarm(context, alarmManager, settings.wakeUpHour, settings.wakeUpMinute)
        }

        if (settings.sleepAlarmEnabled) {
            scheduleNextSleepAlarm(context, alarmManager, settings.sleepHour, settings.sleepMinute)
        }

        if (settings.missedTaskReminderEnabled) {
            scheduleNextMissedTaskCheck(context, alarmManager, settings.missedTaskHour, settings.missedTaskMinute)
        }

        if (settings.flashcardReminderEnabled) {
            scheduleNextDailyFlashcard(context, alarmManager, settings.flashcardHour, settings.flashcardMinute)
        }

        if (settings.teacherRemindersEnabled) {
            lessons.forEachIndexed { idx, lesson ->
                lesson.daysOfWeek.forEach { dayOfWeek ->
                    scheduleNextTeacherLessonReminder(context, alarmManager, lesson, dayOfWeek, idx, settings.alarmStyle)
                }
            }
        }
    }

    internal fun nextDailyTargetMillis(hour: Int, minute: Int, nowMillis: Long = System.currentTimeMillis()): Long {
        val now = Calendar.getInstance().apply { timeInMillis = nowMillis }
        return Calendar.getInstance().apply {
            timeInMillis = nowMillis
            set(Calendar.HOUR_OF_DAY, hour.coerceIn(0, 23))
            set(Calendar.MINUTE, minute.coerceIn(0, 59))
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (before(now) || timeInMillis <= now.timeInMillis + 2_000L) {
                add(Calendar.DAY_OF_YEAR, 1)
            }
        }.timeInMillis
    }

    fun scheduleNextDailyReminder(
        context: Context,
        alarmManager: AlarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager,
        hour: Int,
        minute: Int,
        alarmStyle: Boolean
    ) {
        val triggerMs = nextDailyTargetMillis(hour, minute)
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            putExtra(EXTRA_TITLE, if (alarmStyle) "Full Mark Study Alarm" else "Time to Study • Full Mark")
            putExtra(EXTRA_BODY, "Tap to see today's calendar sessions and keep your streak alive!")
            putExtra(EXTRA_ALARM_STYLE, alarmStyle)
            putExtra(EXTRA_IS_DAILY_REPEAT, true)
            putExtra(EXTRA_ALARM_KIND, KIND_DAILY)
            putExtra(EXTRA_NOTIF_ID, REQ_DAILY_REMINDER)
        }
        val pi = PendingIntent.getBroadcast(
            context,
            REQ_DAILY_REMINDER,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        scheduleExact(context, alarmManager, triggerMs, pi, useAlarmClock = alarmStyle)
        Log.d(TAG, "Scheduled daily reminder at %02d:%02d (alarm=$alarmStyle)".format(hour, minute))
    }

    fun scheduleNextWakeUpAlarm(
        context: Context,
        alarmManager: AlarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager,
        hour: Int,
        minute: Int
    ) {
        val triggerMs = nextDailyTargetMillis(hour, minute)
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            putExtra(EXTRA_TITLE, "Good Morning • Wake-Up Alarm")
            putExtra(EXTRA_BODY, "Time to wake up and start your Full Mark study day strong!")
            putExtra(EXTRA_ALARM_STYLE, true)
            putExtra(EXTRA_IS_DAILY_REPEAT, true)
            putExtra(EXTRA_ALARM_KIND, KIND_WAKE_UP)
            putExtra(EXTRA_NOTIF_ID, REQ_WAKE_UP_ALARM)
        }
        val pi = PendingIntent.getBroadcast(
            context,
            REQ_WAKE_UP_ALARM,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        scheduleExact(context, alarmManager, triggerMs, pi, useAlarmClock = true)
        Log.d(TAG, "Scheduled exact wake-up alarm at %02d:%02d".format(hour, minute))
    }

    fun scheduleNextSleepAlarm(
        context: Context,
        alarmManager: AlarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager,
        hour: Int,
        minute: Int
    ) {
        val triggerMs = nextDailyTargetMillis(hour, minute)
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            putExtra(EXTRA_TITLE, "Bedtime • Sleep Alarm")
            putExtra(EXTRA_BODY, "Time to sleep so your mind stays sharp for tomorrow's study!")
            putExtra(EXTRA_ALARM_STYLE, true)
            putExtra(EXTRA_IS_DAILY_REPEAT, true)
            putExtra(EXTRA_ALARM_KIND, KIND_SLEEP)
            putExtra(EXTRA_NOTIF_ID, REQ_SLEEP_ALARM)
        }
        val pi = PendingIntent.getBroadcast(
            context,
            REQ_SLEEP_ALARM,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        scheduleExact(context, alarmManager, triggerMs, pi, useAlarmClock = true)
        Log.d(TAG, "Scheduled exact sleep alarm at %02d:%02d".format(hour, minute))
    }

    fun scheduleNextMissedTaskCheck(
        context: Context,
        alarmManager: AlarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager,
        hour: Int,
        minute: Int
    ) {
        val triggerMs = nextDailyTargetMillis(hour, minute)
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            putExtra(EXTRA_TITLE, "Don't Forget Your Tasks")
            putExtra(EXTRA_BODY, "Checking for any unfinished study sessions...")
            putExtra(EXTRA_ALARM_STYLE, false)
            putExtra(EXTRA_IS_DAILY_REPEAT, true)
            putExtra(EXTRA_ALARM_KIND, KIND_MISSED_TASKS)
            putExtra(EXTRA_NOTIF_ID, REQ_MISSED_TASKS)
        }
        val pi = PendingIntent.getBroadcast(
            context,
            REQ_MISSED_TASKS,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        scheduleExact(context, alarmManager, triggerMs, pi, useAlarmClock = false)
        Log.d(TAG, "Scheduled missed-task check at %02d:%02d".format(hour, minute))
    }

    fun scheduleNextDailyFlashcard(
        context: Context,
        alarmManager: AlarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager,
        hour: Int,
        minute: Int
    ) {
        val triggerMs = nextDailyTargetMillis(hour, minute)
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            putExtra(EXTRA_TITLE, "Daily Flashcard • Full Mark")
            putExtra(EXTRA_BODY, "Tap to review today's lesson flashcard.")
            putExtra(EXTRA_ALARM_STYLE, false)
            putExtra(EXTRA_IS_DAILY_REPEAT, true)
            putExtra(EXTRA_ALARM_KIND, KIND_FLASHCARD)
            putExtra(EXTRA_OPEN_FLASHCARDS, true)
            putExtra(EXTRA_NOTIF_ID, REQ_FLASHCARD)
        }
        val pi = PendingIntent.getBroadcast(
            context,
            REQ_FLASHCARD,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        scheduleExact(context, alarmManager, triggerMs, pi, useAlarmClock = false)
        Log.d(TAG, "Scheduled daily flashcard notification at %02d:%02d".format(hour, minute))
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
            if (before(now) || timeInMillis <= now.timeInMillis + 2_000L) {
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
            putExtra(EXTRA_ALARM_KIND, KIND_TEACHER)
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

        scheduleExact(context, alarmManager, target.timeInMillis, pi, useAlarmClock = alarmStyle)
    }

    fun triggerImmediateTestReminder(context: Context, alarmStyle: Boolean, message: String) {
        ensureChannels(context)
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            putExtra(EXTRA_TITLE, if (alarmStyle) "Full Mark Test Alarm" else "Full Mark Reminder")
            putExtra(EXTRA_BODY, message)
            putExtra(EXTRA_ALARM_STYLE, alarmStyle)
            putExtra(EXTRA_IS_DAILY_REPEAT, false)
            putExtra(EXTRA_IS_TEST, true)
            putExtra(EXTRA_NOTIF_ID, 9991)
        }
        context.sendBroadcast(intent)
    }

    fun triggerImmediateMissedTaskCheck(context: Context) {
        ensureChannels(context)
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            putExtra(EXTRA_ALARM_KIND, KIND_MISSED_TASKS)
            putExtra(EXTRA_IS_DAILY_REPEAT, false)
            putExtra(EXTRA_IS_TEST, true)
            putExtra(EXTRA_NOTIF_ID, 9992)
        }
        context.sendBroadcast(intent)
    }

    fun triggerImmediateFlashcardPreview(context: Context) {
        ensureChannels(context)
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            putExtra(EXTRA_ALARM_KIND, KIND_FLASHCARD)
            putExtra(EXTRA_IS_DAILY_REPEAT, false)
            putExtra(EXTRA_OPEN_FLASHCARDS, true)
            putExtra(EXTRA_IS_TEST, true)
            putExtra(EXTRA_NOTIF_ID, 9993)
        }
        context.sendBroadcast(intent)
    }

    private fun cancelByRequestCode(context: Context, alarmManager: AlarmManager, reqCode: Int) {
        val intent = Intent(context, ReminderReceiver::class.java)
        val pi = PendingIntent.getBroadcast(
            context,
            reqCode,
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
                cancelByRequestCode(context, alarmManager, reqCode)
            }
        }
    }

    private fun scheduleExact(
        context: Context,
        alarmManager: AlarmManager,
        triggerAtMillis: Long,
        pendingIntent: PendingIntent,
        useAlarmClock: Boolean
    ) {
        val canExact = canScheduleExactAlarms(context)
        try {
            if (useAlarmClock && canExact) {
                val showIntent = Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                }
                val showPi = PendingIntent.getActivity(
                    context,
                    REQ_SHOW_ALARM_INFO,
                    showIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                alarmManager.setAlarmClock(
                    AlarmManager.AlarmClockInfo(triggerAtMillis, showPi),
                    pendingIntent
                )
            } else if (canExact) {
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
