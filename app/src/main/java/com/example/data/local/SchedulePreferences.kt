package com.example.data.local

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import java.util.Locale
import java.util.UUID

data class TeacherLesson(
    val id: String = UUID.randomUUID().toString(),
    val subject: String,
    val teacherName: String = "",
    val daysOfWeek: Set<Int>, // Calendar.SUNDAY (1) .. Calendar.SATURDAY (7)
    val startHour: Int,       // 0..23
    val startMinute: Int,     // 0..59
    val durationMinutes: Int = 60,
    val reminderMinutesBefore: Int = 20
) {
    val startTotalMinutes: Int get() = startHour * 60 + startMinute
    val endTotalMinutes: Int get() = (startTotalMinutes + durationMinutes).coerceAtMost(24 * 60)
}

data class ReminderSettings(
    val dailyEnabled: Boolean = true,
    val alarmStyle: Boolean = false,
    val dailyHour: Int = 16,
    val dailyMinute: Int = 0,
    val teacherRemindersEnabled: Boolean = true,
    val planStartDateMillis: Long = defaultTodayStartMillis(),
    val maxDailyStudyMinutes: Int = 120,
    val wakeUpAlarmEnabled: Boolean = true,
    val wakeUpHour: Int = 7,
    val wakeUpMinute: Int = 0,
    val sleepAlarmEnabled: Boolean = true,
    val sleepHour: Int = 23,
    val sleepMinute: Int = 0,
    val studyYearEndDateMillis: Long = defaultStudyYearEndMillis(),
    val numberOfTerms: Int = 3,
    val missedTaskReminderEnabled: Boolean = true,
    val missedTaskHour: Int = 21,
    val missedTaskMinute: Int = 0,
    val flashcardReminderEnabled: Boolean = true,
    val flashcardHour: Int = 19,
    val flashcardMinute: Int = 0
)

fun termKeysForCount(numberOfTerms: Int): List<String> {
    val count = numberOfTerms.coerceIn(1, 4)
    return (1..count).map { "TERM_$it" }
}

fun termLabelForKey(key: String): String = when (key.uppercase(Locale.ROOT)) {
    "TERM_1" -> "Term 1"
    "TERM_2" -> "Term 2"
    "TERM_3" -> "Term 3"
    "TERM_4" -> "Term 4"
    "REVIEW" -> "Review"
    "ALL" -> "Full Year"
    else -> key.replace("_", " ")
}

/**
 * Splits totalWeeks deterministically across Term 1..N plus a final REVIEW block.
 * Always starts Term 1 at Week 1.
 */
fun termWeekRanges(totalWeeks: Int, numberOfTerms: Int): List<Triple<String, Int, Int>> {
    val safeWeeks = totalWeeks.coerceIn(4, 104)
    val count = numberOfTerms.coerceIn(1, 4)
    val reviewWeeks = when {
        safeWeeks >= 24 -> (safeWeeks * 0.12f).toInt().coerceAtLeast(2)
        safeWeeks >= 10 -> 2
        else -> 1
    }
    val studyWeeks = (safeWeeks - reviewWeeks).coerceAtLeast(count)
    val base = studyWeeks / count
    val rem = studyWeeks % count
    val ranges = mutableListOf<Triple<String, Int, Int>>()
    var cursor = 1
    for (i in 1..count) {
        val len = base + if (i <= rem) 1 else 0
        val end = (cursor + len - 1).coerceAtMost(safeWeeks)
        ranges.add(Triple("TERM_$i", cursor, end))
        cursor = end + 1
    }
    if (cursor <= safeWeeks) {
        ranges.add(Triple("REVIEW", cursor, safeWeeks))
    }
    return ranges
}

fun weekRangeForTerm(termKey: String, totalWeeks: Int, numberOfTerms: Int): Pair<Int, Int> {
    val ranges = termWeekRanges(totalWeeks, numberOfTerms)
    val match = ranges.firstOrNull { it.first == termKey.uppercase(Locale.ROOT) }
    return if (match != null) match.second to match.third else 1 to totalWeeks.coerceIn(4, 104)
}

fun inferTermForWeek(week: Int, totalWeeks: Int, numberOfTerms: Int = 3): String {
    val ranges = termWeekRanges(totalWeeks, numberOfTerms)
    return ranges.firstOrNull { week in it.second..it.third }?.first ?: ranges.last().first
}

data class StudentRoutineProfile(
    val gender: String = "", // "", "male", "female", "other"
    val age: Int = 17,
    val onboardingCompleted: Boolean = false
)

fun defaultTodayStartMillis(): Long {
    val cal = Calendar.getInstance()
    cal.set(Calendar.HOUR_OF_DAY, 0)
    cal.set(Calendar.MINUTE, 0)
    cal.set(Calendar.SECOND, 0)
    cal.set(Calendar.MILLISECOND, 0)
    return cal.timeInMillis
}

fun defaultStudyYearEndMillis(): Long {
    val cal = Calendar.getInstance()
    cal.set(Calendar.HOUR_OF_DAY, 0)
    cal.set(Calendar.MINUTE, 0)
    cal.set(Calendar.SECOND, 0)
    cal.set(Calendar.MILLISECOND, 0)
    cal.add(Calendar.DAY_OF_YEAR, 36 * 7)
    return cal.timeInMillis
}

fun computeRemainingStudyWeeks(endDateMillis: Long, nowMillis: Long = System.currentTimeMillis()): Int {
    if (endDateMillis <= nowMillis) return 12
    val diffDays = ((endDateMillis - nowMillis) / (24L * 60L * 60L * 1000L)).toInt()
    return (diffDays / 7).coerceIn(4, 104)
}

fun formatDailyStudyDuration(totalMinutes: Int): String {
    val clamped = totalMinutes.coerceIn(30, 600)
    val h = clamped / 60
    val m = clamped % 60
    return when {
        h > 0 && m > 0 -> "${h}h ${m}m"
        h > 0 -> "${h}h"
        else -> "${m}m"
    }
}

fun formatHoursPerDayLabel(totalMinutes: Int): String {
    val clamped = totalMinutes.coerceIn(30, 600)
    val hours = clamped / 60.0
    return if (clamped % 60 == 0) {
        "${clamped / 60}h/day"
    } else {
        String.format(Locale.US, "%.1fh/day", hours)
    }
}

fun formatStudiedElapsed(totalSeconds: Int): String {
    val safe = totalSeconds.coerceAtLeast(0)
    val h = safe / 3600
    val m = (safe % 3600) / 60
    val s = safe % 60
    return when {
        h > 0 -> "${h}h ${m}m"
        m > 0 -> "${m}m ${s}s"
        else -> "${s}s"
    }
}

fun formatShortDate(millis: Long): String {
    val cal = Calendar.getInstance().apply { timeInMillis = millis }
    val month = cal.getDisplayName(Calendar.MONTH, Calendar.SHORT, Locale.getDefault()) ?: ""
    val day = cal.get(Calendar.DAY_OF_MONTH)
    val year = cal.get(Calendar.YEAR)
    return "$month $day, $year"
}

fun formatGenderLabel(gender: String): String = when (gender.lowercase(Locale.ROOT)) {
    "male" -> "Male"
    "female" -> "Female"
    "other" -> "Prefer not to say"
    else -> "Not set"
}

object SchedulePreferences {
    private const val PREFS_NAME = "full_mark_schedule_prefs"
    private const val KEY_LESSONS = "teacher_lessons_json"
    private const val KEY_DAILY_ENABLED = "reminder_daily_enabled"
    private const val KEY_ALARM_STYLE = "reminder_alarm_style"
    private const val KEY_DAILY_HOUR = "reminder_daily_hour"
    private const val KEY_DAILY_MINUTE = "reminder_daily_minute"
    private const val KEY_TEACHER_REMINDERS = "reminder_teacher_enabled"
    private const val KEY_PLAN_START_MILLIS = "plan_start_millis"
    private const val KEY_MAX_DAILY_MINS = "max_daily_study_mins"
    private const val KEY_WAKE_ENABLED = "alarm_wake_enabled"
    private const val KEY_WAKE_HOUR = "alarm_wake_hour"
    private const val KEY_WAKE_MINUTE = "alarm_wake_minute"
    private const val KEY_SLEEP_ENABLED = "alarm_sleep_enabled"
    private const val KEY_SLEEP_HOUR = "alarm_sleep_hour"
    private const val KEY_SLEEP_MINUTE = "alarm_sleep_minute"
    private const val KEY_STUDY_YEAR_END_MILLIS = "study_year_end_millis"
    private const val KEY_GENDER = "student_gender"
    private const val KEY_AGE = "student_age"
    private const val KEY_ONBOARDING_COMPLETED = "student_onboarding_completed"
    private const val KEY_COACH_CAN_EDIT_PLAN = "coach_can_edit_plan"
    private const val KEY_PREFERRED_LANGUAGE = "preferred_language"
    private const val KEY_LAST_SYNCED_UID = "last_synced_firebase_uid"
    private const val KEY_SETTINGS_INITIALIZED = "settings_initialized_locally"
    private const val KEY_STUDIED_DATE_KEY = "studied_seconds_date_key"
    private const val KEY_STUDIED_SECONDS = "studied_seconds_today"
    private const val KEY_NUMBER_OF_TERMS = "study_number_of_terms"
    private const val KEY_MISSED_TASK_ENABLED = "missed_task_reminder_enabled"
    private const val KEY_MISSED_TASK_HOUR = "missed_task_reminder_hour"
    private const val KEY_MISSED_TASK_MINUTE = "missed_task_reminder_minute"
    private const val KEY_FLASHCARD_ENABLED = "flashcard_reminder_enabled"
    private const val KEY_FLASHCARD_HOUR = "flashcard_reminder_hour"
    private const val KEY_FLASHCARD_MINUTE = "flashcard_reminder_minute"
    private const val KEY_PENDING_CLOUD_SYNC = "pending_cloud_sync"
    private const val KEY_LAST_CLOUD_SYNC_MS = "last_cloud_sync_ms"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun hasPendingCloudSync(context: Context): Boolean =
        prefs(context).getBoolean(KEY_PENDING_CLOUD_SYNC, false)

    fun setPendingCloudSync(context: Context, pending: Boolean) {
        prefs(context).edit().putBoolean(KEY_PENDING_CLOUD_SYNC, pending).apply()
    }

    fun loadLastCloudSyncMs(context: Context): Long =
        prefs(context).getLong(KEY_LAST_CLOUD_SYNC_MS, 0L)

    fun saveLastCloudSyncMs(context: Context, timestampMs: Long) {
        prefs(context).edit().putLong(KEY_LAST_CLOUD_SYNC_MS, timestampMs).apply()
    }

    fun loadTeacherLessonsRawJson(context: Context): String =
        prefs(context).getString(KEY_LESSONS, "[]").orEmpty().ifBlank { "[]" }

    fun saveTeacherLessonsRawJson(context: Context, rawJson: String) {
        val safe = rawJson.trim().ifBlank { "[]" }
        prefs(context).edit().putString(KEY_LESSONS, safe).apply()
    }

    fun loadLastSyncedFirebaseUid(context: Context): String? =
        prefs(context).getString(KEY_LAST_SYNCED_UID, null)?.takeIf { it.isNotBlank() }

    fun saveLastSyncedFirebaseUid(context: Context, uid: String?) {
        val editor = prefs(context).edit()
        if (uid.isNullOrBlank()) {
            editor.remove(KEY_LAST_SYNCED_UID)
        } else {
            editor.putString(KEY_LAST_SYNCED_UID, uid)
        }
        editor.apply()
    }

    fun loadPreferredLanguageName(context: Context): String =
        prefs(context).getString(KEY_PREFERRED_LANGUAGE, "AUTO").orEmpty().ifBlank { "AUTO" }

    fun savePreferredLanguageName(context: Context, name: String) {
        val safe = when (name.uppercase()) {
            "ARABIC", "ENGLISH", "AUTO" -> name.uppercase()
            else -> "AUTO"
        }
        prefs(context).edit().putString(KEY_PREFERRED_LANGUAGE, safe).putBoolean(KEY_SETTINGS_INITIALIZED, true).apply()
    }

    fun isSettingsInitializedLocally(context: Context): Boolean =
        prefs(context).getBoolean(KEY_SETTINGS_INITIALIZED, false)

    fun setSettingsInitializedLocally(context: Context, initialized: Boolean) {
        prefs(context).edit().putBoolean(KEY_SETTINGS_INITIALIZED, initialized).apply()
    }

    fun loadStudiedSecondsForDate(context: Context, dateKey: String): Int {
        val p = prefs(context)
        val savedDate = p.getString(KEY_STUDIED_DATE_KEY, null)
        return if (savedDate == dateKey) p.getInt(KEY_STUDIED_SECONDS, 0).coerceIn(0, 86_400) else 0
    }

    fun loadStudiedSecondsRaw(context: Context): Pair<String, Int> {
        val p = prefs(context)
        val today = DailyScheduleEngine.dayKeyFromMillis(System.currentTimeMillis())
        val savedDate = p.getString(KEY_STUDIED_DATE_KEY, today).orEmpty().ifBlank { today }
        val secs = p.getInt(KEY_STUDIED_SECONDS, 0).coerceIn(0, 86_400)
        return if (savedDate == today) savedDate to secs else today to 0
    }

    fun saveStudiedSecondsForDate(context: Context, dateKey: String, seconds: Int) {
        prefs(context).edit()
            .putString(KEY_STUDIED_DATE_KEY, dateKey)
            .putInt(KEY_STUDIED_SECONDS, seconds.coerceIn(0, 86_400))
            .apply()
    }

    fun loadStudentRoutineProfile(context: Context): StudentRoutineProfile {
        val p = prefs(context)
        val rawGender = p.getString(KEY_GENDER, "").orEmpty().lowercase(Locale.ROOT)
        val safeGender = if (rawGender in setOf("male", "female", "other")) rawGender else ""
        return StudentRoutineProfile(
            gender = safeGender,
            age = p.getInt(KEY_AGE, 17).coerceIn(8, 99),
            onboardingCompleted = p.getBoolean(KEY_ONBOARDING_COMPLETED, false)
        )
    }

    fun saveStudentRoutineProfile(context: Context, profile: StudentRoutineProfile) {
        val safeGender = profile.gender.lowercase(Locale.ROOT).takeIf { it in setOf("male", "female", "other") }.orEmpty()
        prefs(context).edit()
            .putString(KEY_GENDER, safeGender)
            .putInt(KEY_AGE, profile.age.coerceIn(8, 99))
            .putBoolean(KEY_ONBOARDING_COMPLETED, profile.onboardingCompleted)
            .putBoolean(KEY_SETTINGS_INITIALIZED, true)
            .apply()
    }

    fun formatStudentProfileForPrompt(
        profile: StudentRoutineProfile,
        settings: ReminderSettings
    ): String {
        val weeksLeft = computeRemainingStudyWeeks(settings.studyYearEndDateMillis)
        val genderStr = if (profile.gender.isNotBlank()) formatGenderLabel(profile.gender) else "Not specified"
        val dailyStr = formatDailyStudyDuration(settings.maxDailyStudyMinutes)
        val wakeStr = DailyScheduleEngine.formatTime12h(settings.wakeUpHour, settings.wakeUpMinute)
        val sleepStr = DailyScheduleEngine.formatTime12h(settings.sleepHour, settings.sleepMinute)
        val endStr = formatShortDate(settings.studyYearEndDateMillis)
        return "Gender: $genderStr | Age: ${profile.age} | Daily study goal: $dailyStr (${settings.maxDailyStudyMinutes} min/day) | Terms: ${settings.numberOfTerms.coerceIn(1, 4)} | Wake-up: $wakeStr | Sleep: $sleepStr | Studying year ends: $endStr (~$weeksLeft weeks left)"
    }

    fun loadTeacherLessons(context: Context): List<TeacherLesson> {
        val raw = prefs(context).getString(KEY_LESSONS, null).orEmpty()
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val daysArr = obj.optJSONArray("days") ?: JSONArray()
                    val days = mutableSetOf<Int>()
                    for (j in 0 until daysArr.length()) {
                        val d = daysArr.optInt(j, -1)
                        if (d in Calendar.SUNDAY..Calendar.SATURDAY) days.add(d)
                    }
                    if (days.isEmpty()) continue
                    add(
                        TeacherLesson(
                            id = obj.optString("id").ifBlank { UUID.randomUUID().toString() },
                            subject = obj.optString("subject").ifBlank { "Lesson" },
                            teacherName = obj.optString("teacherName"),
                            daysOfWeek = days,
                            startHour = obj.optInt("startHour", 17).coerceIn(0, 23),
                            startMinute = obj.optInt("startMinute", 0).coerceIn(0, 59),
                            durationMinutes = obj.optInt("durationMinutes", 60).coerceIn(15, 240),
                            reminderMinutesBefore = obj.optInt("reminderMinutesBefore", 20).coerceIn(0, 120)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun saveTeacherLessons(context: Context, lessons: List<TeacherLesson>) {
        val arr = JSONArray()
        lessons.forEach { lesson ->
            val daysArr = JSONArray()
            lesson.daysOfWeek.sorted().forEach { daysArr.put(it) }
            arr.put(
                JSONObject().apply {
                    put("id", lesson.id)
                    put("subject", lesson.subject)
                    put("teacherName", lesson.teacherName)
                    put("days", daysArr)
                    put("startHour", lesson.startHour)
                    put("startMinute", lesson.startMinute)
                    put("durationMinutes", lesson.durationMinutes)
                    put("reminderMinutesBefore", lesson.reminderMinutesBefore)
                }
            )
        }
        prefs(context).edit()
            .putString(KEY_LESSONS, arr.toString())
            .putBoolean(KEY_SETTINGS_INITIALIZED, true)
            .apply()
    }

    fun loadReminderSettings(context: Context): ReminderSettings {
        val p = prefs(context)
        val storedStart = p.getLong(KEY_PLAN_START_MILLIS, 0L)
        val startMillis = if (storedStart > 0L) {
            storedStart
        } else {
            val today = defaultTodayStartMillis()
            p.edit().putLong(KEY_PLAN_START_MILLIS, today).apply()
            today
        }
        val storedEnd = p.getLong(KEY_STUDY_YEAR_END_MILLIS, 0L)
        val endMillis = if (storedEnd > 0L) storedEnd else defaultStudyYearEndMillis()
        return ReminderSettings(
            dailyEnabled = p.getBoolean(KEY_DAILY_ENABLED, true),
            alarmStyle = p.getBoolean(KEY_ALARM_STYLE, false),
            dailyHour = p.getInt(KEY_DAILY_HOUR, 16).coerceIn(0, 23),
            dailyMinute = p.getInt(KEY_DAILY_MINUTE, 0).coerceIn(0, 59),
            teacherRemindersEnabled = p.getBoolean(KEY_TEACHER_REMINDERS, true),
            planStartDateMillis = startMillis,
            maxDailyStudyMinutes = p.getInt(KEY_MAX_DAILY_MINS, 120).coerceIn(30, 600),
            wakeUpAlarmEnabled = p.getBoolean(KEY_WAKE_ENABLED, true),
            wakeUpHour = p.getInt(KEY_WAKE_HOUR, 7).coerceIn(0, 23),
            wakeUpMinute = p.getInt(KEY_WAKE_MINUTE, 0).coerceIn(0, 59),
            sleepAlarmEnabled = p.getBoolean(KEY_SLEEP_ENABLED, true),
            sleepHour = p.getInt(KEY_SLEEP_HOUR, 23).coerceIn(0, 23),
            sleepMinute = p.getInt(KEY_SLEEP_MINUTE, 0).coerceIn(0, 59),
            studyYearEndDateMillis = endMillis,
            numberOfTerms = p.getInt(KEY_NUMBER_OF_TERMS, 3).coerceIn(1, 4),
            missedTaskReminderEnabled = p.getBoolean(KEY_MISSED_TASK_ENABLED, true),
            missedTaskHour = p.getInt(KEY_MISSED_TASK_HOUR, 21).coerceIn(0, 23),
            missedTaskMinute = p.getInt(KEY_MISSED_TASK_MINUTE, 0).coerceIn(0, 59),
            flashcardReminderEnabled = p.getBoolean(KEY_FLASHCARD_ENABLED, true),
            flashcardHour = p.getInt(KEY_FLASHCARD_HOUR, 19).coerceIn(0, 23),
            flashcardMinute = p.getInt(KEY_FLASHCARD_MINUTE, 0).coerceIn(0, 59)
        )
    }

    fun saveReminderSettings(context: Context, settings: ReminderSettings) {
        prefs(context).edit()
            .putBoolean(KEY_DAILY_ENABLED, settings.dailyEnabled)
            .putBoolean(KEY_ALARM_STYLE, settings.alarmStyle)
            .putInt(KEY_DAILY_HOUR, settings.dailyHour.coerceIn(0, 23))
            .putInt(KEY_DAILY_MINUTE, settings.dailyMinute.coerceIn(0, 59))
            .putBoolean(KEY_TEACHER_REMINDERS, settings.teacherRemindersEnabled)
            .putLong(KEY_PLAN_START_MILLIS, settings.planStartDateMillis)
            .putInt(KEY_MAX_DAILY_MINS, settings.maxDailyStudyMinutes.coerceIn(30, 600))
            .putBoolean(KEY_WAKE_ENABLED, settings.wakeUpAlarmEnabled)
            .putInt(KEY_WAKE_HOUR, settings.wakeUpHour.coerceIn(0, 23))
            .putInt(KEY_WAKE_MINUTE, settings.wakeUpMinute.coerceIn(0, 59))
            .putBoolean(KEY_SLEEP_ENABLED, settings.sleepAlarmEnabled)
            .putInt(KEY_SLEEP_HOUR, settings.sleepHour.coerceIn(0, 23))
            .putInt(KEY_SLEEP_MINUTE, settings.sleepMinute.coerceIn(0, 59))
            .putLong(KEY_STUDY_YEAR_END_MILLIS, settings.studyYearEndDateMillis)
            .putInt(KEY_NUMBER_OF_TERMS, settings.numberOfTerms.coerceIn(1, 4))
            .putBoolean(KEY_MISSED_TASK_ENABLED, settings.missedTaskReminderEnabled)
            .putInt(KEY_MISSED_TASK_HOUR, settings.missedTaskHour.coerceIn(0, 23))
            .putInt(KEY_MISSED_TASK_MINUTE, settings.missedTaskMinute.coerceIn(0, 59))
            .putBoolean(KEY_FLASHCARD_ENABLED, settings.flashcardReminderEnabled)
            .putInt(KEY_FLASHCARD_HOUR, settings.flashcardHour.coerceIn(0, 23))
            .putInt(KEY_FLASHCARD_MINUTE, settings.flashcardMinute.coerceIn(0, 59))
            .putBoolean(KEY_SETTINGS_INITIALIZED, true)
            .apply()
    }

    fun loadCoachCanEditPlan(context: Context): Boolean =
        prefs(context).getBoolean(KEY_COACH_CAN_EDIT_PLAN, true)

    fun saveCoachCanEditPlan(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_COACH_CAN_EDIT_PLAN, enabled).putBoolean(KEY_SETTINGS_INITIALIZED, true).apply()
    }
}
