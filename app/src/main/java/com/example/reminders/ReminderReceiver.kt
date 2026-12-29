package com.example.reminders

import android.app.AlarmManager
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
import com.example.data.local.StudyDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        StudyReminderScheduler.ensureChannels(context)

        val alarmKind = intent.getStringExtra(StudyReminderScheduler.EXTRA_ALARM_KIND)
        val isDailyRepeat = intent.getBooleanExtra(StudyReminderScheduler.EXTRA_IS_DAILY_REPEAT, false)
        val isTest = intent.getBooleanExtra(StudyReminderScheduler.EXTRA_IS_TEST, false)
        val notifId = intent.getIntExtra(StudyReminderScheduler.EXTRA_NOTIF_ID, 1001)

        if (alarmKind == StudyReminderScheduler.KIND_MISSED_TASKS ||
            alarmKind == StudyReminderScheduler.KIND_FLASHCARD
        ) {
            val pendingResult = goAsync()
            val appContext = context.applicationContext
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    if (alarmKind == StudyReminderScheduler.KIND_MISSED_TASKS) {
                        handleMissedTasksCheck(appContext, notifId, isDailyRepeat, isTest)
                    } else {
                        handleDailyFlashcard(appContext, notifId, isDailyRepeat)
                    }
                } finally {
                    pendingResult.finish()
                }
            }
            return
        }

        val title = intent.getStringExtra(StudyReminderScheduler.EXTRA_TITLE) ?: "Full Mark Reminder"
        val body = intent.getStringExtra(StudyReminderScheduler.EXTRA_BODY) ?: "Open your daily study schedule."
        val alarmStyle = intent.getBooleanExtra(StudyReminderScheduler.EXTRA_ALARM_STYLE, false)
        val lessonId = intent.getStringExtra(StudyReminderScheduler.EXTRA_LESSON_ID)
        val lessonDay = intent.getIntExtra(StudyReminderScheduler.EXTRA_LESSON_DAY, -1)

        postNotification(
            context = context,
            channelId = if (alarmStyle) StudyReminderScheduler.CHANNEL_ALARMS else StudyReminderScheduler.CHANNEL_REMINDERS,
            notifId = notifId,
            title = title,
            body = body,
            alarmStyle = alarmStyle,
            openFlashcards = intent.getBooleanExtra(StudyReminderScheduler.EXTRA_OPEN_FLASHCARDS, false)
        )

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
                val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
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

    private suspend fun handleMissedTasksCheck(
        context: Context,
        notifId: Int,
        reschedule: Boolean,
        isTest: Boolean
    ) {
        val dao = StudyDatabase.getInstance(context).studyDao()
        val settings = SchedulePreferences.loadReminderSettings(context)
        val tasks = dao.getAllTasksSnapshot()
        val daysElapsed = ((System.currentTimeMillis() - settings.planStartDateMillis) / (24L * 60L * 60L * 1000L))
            .coerceAtLeast(0L)
        val currentWeek = (daysElapsed / 7L).toInt() + 1

        val unfinished = tasks.filter { !it.isCompleted }
        val dueOrOverdue = unfinished.filter { it.weekNumber <= currentWeek }.ifEmpty { unfinished.take(3) }

        if (dueOrOverdue.isNotEmpty()) {
            val previewTitles = dueOrOverdue.take(3).joinToString(" • ") { it.title }
            val extra = if (dueOrOverdue.size > 3) " (+${dueOrOverdue.size - 3} more)" else ""
            postNotification(
                context = context,
                channelId = StudyReminderScheduler.CHANNEL_MISSED_TASKS,
                notifId = notifId,
                title = "Missed ${dueOrOverdue.size} study task${if (dueOrOverdue.size == 1) "" else "s"} today",
                body = "Still pending: $previewTitles$extra. Tap to finish them with your mastery check!",
                alarmStyle = false,
                openFlashcards = false
            )
        } else if (isTest) {
            postNotification(
                context = context,
                channelId = StudyReminderScheduler.CHANNEL_MISSED_TASKS,
                notifId = notifId,
                title = "All caught up! • Full Mark",
                body = "You have no forgotten tasks right now. We'll alert you whenever you miss one!",
                alarmStyle = false,
                openFlashcards = false
            )
        }

        if (reschedule && settings.missedTaskReminderEnabled) {
            StudyReminderScheduler.scheduleNextMissedTaskCheck(
                context = context,
                hour = settings.missedTaskHour,
                minute = settings.missedTaskMinute
            )
        }
    }

    private suspend fun handleDailyFlashcard(
        context: Context,
        notifId: Int,
        reschedule: Boolean
    ) {
        val dao = StudyDatabase.getInstance(context).studyDao()
        val settings = SchedulePreferences.loadReminderSettings(context)
        val cards = dao.getFlashcardsSnapshot()
        val card = cards.minByOrNull { it.lastShownAtMs }

        if (card != null) {
            dao.markFlashcardShown(card.id, System.currentTimeMillis())
            val header = if (card.subject.isNotBlank()) "Flashcard • ${card.subject}" else "Daily Flashcard"
            val body = "Q: ${card.frontQuestion}\n\nTap to flip & see the answer!"
            postNotification(
                context = context,
                channelId = StudyReminderScheduler.CHANNEL_FLASHCARDS,
                notifId = notifId,
                title = header,
                body = body,
                alarmStyle = false,
                openFlashcards = true
            )
        } else {
            val task = dao.getAllTasksSnapshot().firstOrNull { !it.isCompleted }
                ?: dao.getAllTasksSnapshot().firstOrNull()
            if (task != null) {
                val body = "Quick recall (${task.chapterName}): Can you explain \"${task.title}\" and its key formula or idea? Tap to open Flashcards!"
                postNotification(
                    context = context,
                    channelId = StudyReminderScheduler.CHANNEL_FLASHCARDS,
                    notifId = notifId,
                    title = "Daily Flashcard • ${task.subject}",
                    body = body,
                    alarmStyle = false,
                    openFlashcards = true
                )
            } else {
                postNotification(
                    context = context,
                    channelId = StudyReminderScheduler.CHANNEL_FLASHCARDS,
                    notifId = notifId,
                    title = "Daily Flashcards Ready",
                    body = "Upload a PDF book so Full Mark can send you daily lesson questions and key points!",
                    alarmStyle = false,
                    openFlashcards = true
                )
            }
        }

        if (reschedule && settings.flashcardReminderEnabled) {
            StudyReminderScheduler.scheduleNextDailyFlashcard(
                context = context,
                hour = settings.flashcardHour,
                minute = settings.flashcardMinute
            )
        }
    }

    private fun postNotification(
        context: Context,
        channelId: String,
        notifId: Int,
        title: String,
        body: String,
        alarmStyle: Boolean,
        openFlashcards: Boolean
    ) {
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (openFlashcards) {
                putExtra(StudyReminderScheduler.EXTRA_OPEN_FLASHCARDS, true)
            }
        }
        val contentPi = PendingIntent.getActivity(
            context,
            notifId,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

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
                .setFullScreenIntent(contentPi, false)
        }

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(notifId, builder.build())
    }
}
