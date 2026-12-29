package com.example.data.local

import java.util.Calendar
import java.util.Locale

data class ScheduledStudyTask(
    val task: StudyTaskEntity,
    val suggestedStartHour: Int,
    val suggestedStartMinute: Int
) {
    val startTotalMinutes: Int get() = suggestedStartHour * 60 + suggestedStartMinute
    val endTotalMinutes: Int get() = (startTotalMinutes + task.estimatedMinutes.coerceAtLeast(15)).coerceAtMost(24 * 60)
}

sealed interface DailyTimelineEntry {
    val startTotalMinutes: Int
    val endTotalMinutes: Int

    data class LessonEntry(val lesson: TeacherLesson) : DailyTimelineEntry {
        override val startTotalMinutes: Int get() = lesson.startTotalMinutes
        override val endTotalMinutes: Int get() = lesson.endTotalMinutes
    }

    data class StudyEntry(val scheduled: ScheduledStudyTask) : DailyTimelineEntry {
        override val startTotalMinutes: Int get() = scheduled.startTotalMinutes
        override val endTotalMinutes: Int get() = scheduled.endTotalMinutes
    }
}

data class DaySchedule(
    val dayKey: String,
    val dateMillis: Long,
    val dayOfWeek: Int,
    val teacherLessons: List<TeacherLesson>,
    val studyTasks: List<ScheduledStudyTask>,
    val wakeMins: Int = 7 * 60,
    val sleepMins: Int = 23 * 60,
    val totalFreeMinutes: Int = 0,
    val dailyTargetMinutes: Int = 0
) {
    val scheduledStudyMinutes: Int get() = studyTasks.sumOf { it.task.estimatedMinutes }
}

private data class MinuteInterval(val start: Int, val end: Int) {
    val duration: Int get() = (end - start).coerceAtLeast(0)
}

object DailyScheduleEngine {

    private const val LESSON_BUFFER_MINS = 15
    private const val TASK_BREAK_MINS = 10
    private const val ROUTINE_BUFFER_MINS = 15
    private const val MAX_TASKS_PER_DAY = 8

    fun dayKeyFromMillis(millis: Long): String {
        val cal = Calendar.getInstance().apply { timeInMillis = millis }
        return dayKeyFromCalendar(cal)
    }

    fun dayKeyFromCalendar(cal: Calendar): String = String.format(
        Locale.US,
        "%04d-%02d-%02d",
        cal.get(Calendar.YEAR),
        cal.get(Calendar.MONTH) + 1,
        cal.get(Calendar.DAY_OF_MONTH)
    )

    fun startOfDayMillis(millis: Long): Long {
        val cal = Calendar.getInstance().apply {
            timeInMillis = millis
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return cal.timeInMillis
    }

    fun addDays(startMillis: Long, days: Int): Long {
        val cal = Calendar.getInstance().apply {
            timeInMillis = startOfDayMillis(startMillis)
            add(Calendar.DAY_OF_YEAR, days)
        }
        return cal.timeInMillis
    }

    fun formatTime12h(hour24: Int, minute: Int): String {
        val normalizedH = ((hour24 % 24) + 24) % 24
        val normalizedM = minute.coerceIn(0, 59)
        val amPm = if (normalizedH >= 12) "PM" else "AM"
        val h12 = when {
            normalizedH == 0 -> 12
            normalizedH > 12 -> normalizedH - 12
            else -> normalizedH
        }
        return String.format(Locale.US, "%d:%02d %s", h12, normalizedM, amPm)
    }

    fun formatMinutes12h(totalMinutes: Int): String {
        val clamped = ((totalMinutes % 1440) + 1440) % 1440
        return formatTime12h(clamped / 60, clamped % 60)
    }

    fun formatRange(startTotalMinutes: Int, endTotalMinutes: Int): String =
        "${formatMinutes12h(startTotalMinutes)} – ${formatMinutes12h(endTotalMinutes)}"

    fun formatLessonRange(lesson: TeacherLesson): String =
        formatRange(lesson.startTotalMinutes, lesson.endTotalMinutes)

    fun formatTaskRange(scheduled: ScheduledStudyTask): String =
        formatRange(scheduled.startTotalMinutes, scheduled.endTotalMinutes)

    fun formatDurationCompact(totalMinutes: Int): String {
        val safe = totalMinutes.coerceAtLeast(0)
        val h = safe / 60
        val m = safe % 60
        return when {
            h > 0 && m > 0 -> "${h}h ${m}m"
            h > 0 -> "${h}h"
            else -> "${m}m"
        }
    }

    fun shortDayName(dayOfWeek: Int): String = when (dayOfWeek) {
        Calendar.SUNDAY -> "Sun"
        Calendar.MONDAY -> "Mon"
        Calendar.TUESDAY -> "Tue"
        Calendar.WEDNESDAY -> "Wed"
        Calendar.THURSDAY -> "Thu"
        Calendar.FRIDAY -> "Fri"
        Calendar.SATURDAY -> "Sat"
        else -> ""
    }

    fun monthYearLabel(millis: Long): String {
        val cal = Calendar.getInstance().apply { timeInMillis = millis }
        val month = cal.getDisplayName(Calendar.MONTH, Calendar.LONG, Locale.getDefault()) ?: ""
        return "$month ${cal.get(Calendar.YEAR)}"
    }

    fun fullDateLabel(millis: Long): String {
        val cal = Calendar.getInstance().apply { timeInMillis = millis }
        val day = cal.getDisplayName(Calendar.DAY_OF_WEEK, Calendar.SHORT, Locale.getDefault()) ?: ""
        val month = cal.getDisplayName(Calendar.MONTH, Calendar.SHORT, Locale.getDefault()) ?: ""
        return "$day, $month ${cal.get(Calendar.DAY_OF_MONTH)}"
    }

    fun buildTimelineEntries(day: DaySchedule): List<DailyTimelineEntry> {
        val entries = mutableListOf<DailyTimelineEntry>()
        day.teacherLessons.forEach { entries.add(DailyTimelineEntry.LessonEntry(it)) }
        day.studyTasks.forEach { entries.add(DailyTimelineEntry.StudyEntry(it)) }
        return entries.sortedBy { it.startTotalMinutes }
    }

    /**
     * Computes usable awake study window in minutes from midnight.
     * Handles overnight sleep times cleanly (e.g. wake 7:00 AM, sleep 1:00 AM -> ends at 24:00 within same day).
     */
    internal fun computeAwakeWindow(settings: ReminderSettings): Pair<Int, Int> {
        val wakeRaw = (settings.wakeUpHour * 60 + settings.wakeUpMinute).coerceIn(3 * 60, 15 * 60)
        val sleepRaw = settings.sleepHour * 60 + settings.sleepMinute
        // If sleep time is after midnight (<= wake), cap same-day scheduling at 23:55 so clock times stay valid
        val sleepSameDay = if (sleepRaw <= wakeRaw) 23 * 60 + 55 else sleepRaw.coerceAtMost(23 * 60 + 55)
        return wakeRaw to sleepSameDay
    }

    /**
     * Returns sorted, non-overlapping free study intervals strictly inside [usableStart, usableEnd]
     * after subtracting teacher lessons expanded by [LESSON_BUFFER_MINS] on both sides.
     */
    private fun computeFreeIntervals(
        usableStart: Int,
        usableEnd: Int,
        lessonsToday: List<TeacherLesson>
    ): List<MinuteInterval> {
        if (usableEnd <= usableStart) return emptyList()
        val rawBlocked = lessonsToday
            .map {
                MinuteInterval(
                    start = (it.startTotalMinutes - LESSON_BUFFER_MINS).coerceAtLeast(usableStart),
                    end = (it.endTotalMinutes + LESSON_BUFFER_MINS).coerceAtMost(usableEnd)
                )
            }
            .filter { it.end > it.start }
            .sortedBy { it.start }

        val mergedBlocked = mutableListOf<MinuteInterval>()
        for (interval in rawBlocked) {
            if (mergedBlocked.isEmpty() || interval.start > mergedBlocked.last().end) {
                mergedBlocked.add(interval)
            } else {
                val prev = mergedBlocked.removeAt(mergedBlocked.lastIndex)
                mergedBlocked.add(MinuteInterval(prev.start, maxOf(prev.end, interval.end)))
            }
        }

        val free = mutableListOf<MinuteInterval>()
        var cursor = usableStart
        for (block in mergedBlocked) {
            if (block.start > cursor) {
                free.add(MinuteInterval(cursor, block.start))
            }
            cursor = maxOf(cursor, block.end)
        }
        if (cursor < usableEnd) {
            free.add(MinuteInterval(cursor, usableEnd))
        }
        return free
    }

    /**
     * Deterministically assigns every StudyTask onto calendar dates starting at [settings.planStartDateMillis],
     * placing tasks strictly inside free gaps between wake-up, teacher lessons (+15m buffer), and sleeping time,
     * while respecting the user's daily study budget ([settings.maxDailyStudyMinutes]).
     */
    fun buildScheduleMap(
        tasks: List<StudyTaskEntity>,
        teacherLessons: List<TeacherLesson>,
        settings: ReminderSettings
    ): Map<String, DaySchedule> {
        val sortedTasks = tasks.sortedWith(compareBy({ it.weekNumber }, { it.id }))
        val startMillis = startOfDayMillis(settings.planStartDateMillis)
        val result = linkedMapOf<String, DaySchedule>()

        val (wakeMins, sleepMins) = computeAwakeWindow(settings)
        val awakeSpan = (sleepMins - wakeMins).coerceAtLeast(60)
        val buffer = if (awakeSpan > 180) ROUTINE_BUFFER_MINS else 0
        val usableStart = wakeMins + buffer
        val usableEnd = sleepMins - buffer
        val preferredStart = (settings.dailyHour * 60 + settings.dailyMinute)
            .coerceIn(usableStart, usableEnd)

        var taskIdx = 0
        var dayOffset = 0
        val maxDays = 400 // Safely spans full academic year + buffer

        while (dayOffset < maxDays && (taskIdx < sortedTasks.size || dayOffset < 60)) {
            val dayMillis = addDays(startMillis, dayOffset)
            val cal = Calendar.getInstance().apply { timeInMillis = dayMillis }
            val dayOfWeek = cal.get(Calendar.DAY_OF_WEEK)
            val key = dayKeyFromCalendar(cal)

            val lessonsToday = teacherLessons
                .filter { dayOfWeek in it.daysOfWeek }
                .sortedBy { it.startTotalMinutes }

            val freeIntervals = computeFreeIntervals(usableStart, usableEnd, lessonsToday)
            val totalFreeMins = freeIntervals.sumOf { it.duration }
            val dayStudyBudget = minOf(settings.maxDailyStudyMinutes.coerceAtLeast(30), totalFreeMins)

            val scheduled = mutableListOf<ScheduledStudyTask>()
            val remainingIntervals = freeIntervals.toMutableList()
            var usedStudyMins = 0

            while (taskIdx < sortedTasks.size && scheduled.size < MAX_TASKS_PER_DAY) {
                val candidate = sortedTasks[taskIdx]
                val taskDur = candidate.estimatedMinutes.coerceIn(15, 240)
                if (usedStudyMins + taskDur > dayStudyBudget) {
                    // Only force-fit a single task on an otherwise empty day if there is a gap wide enough
                    if (scheduled.isNotEmpty() || totalFreeMins == 0) break
                    val fitAny = findBestSlot(remainingIntervals, taskDur, preferredStart)
                    if (fitAny == null) break
                    // Allow single task only if it actually fits inside an awake gap between lessons
                    if (taskDur > dayStudyBudget && dayStudyBudget >= 30) break
                }

                val chosenSlot = findBestSlot(remainingIntervals, taskDur, preferredStart) ?: break
                val (intervalIndex, startAt) = chosenSlot
                val interval = remainingIntervals[intervalIndex]
                val endAt = startAt + taskDur

                // Carve out [startAt, endAt] + break from the selected free interval
                remainingIntervals.removeAt(intervalIndex)
                val beforeEnd = (startAt - TASK_BREAK_MINS).coerceAtLeast(interval.start)
                if (beforeEnd - interval.start >= 15) {
                    remainingIntervals.add(intervalIndex, MinuteInterval(interval.start, beforeEnd))
                }
                val afterStart = (endAt + TASK_BREAK_MINS).coerceAtMost(interval.end)
                if (interval.end - afterStart >= 15) {
                    val insertIdx = if (beforeEnd - interval.start >= 15) intervalIndex + 1 else intervalIndex
                    remainingIntervals.add(insertIdx, MinuteInterval(afterStart, interval.end))
                }

                scheduled.add(
                    ScheduledStudyTask(
                        task = candidate,
                        suggestedStartHour = startAt / 60,
                        suggestedStartMinute = startAt % 60
                    )
                )
                usedStudyMins += taskDur
                taskIdx++
            }

            result[key] = DaySchedule(
                dayKey = key,
                dateMillis = dayMillis,
                dayOfWeek = dayOfWeek,
                teacherLessons = lessonsToday,
                studyTasks = scheduled.sortedBy { it.startTotalMinutes },
                wakeMins = wakeMins,
                sleepMins = sleepMins,
                totalFreeMinutes = totalFreeMins,
                dailyTargetMinutes = dayStudyBudget
            )
            dayOffset++
        }

        return result
    }

    /**
     * Picks a non-overlapping start time inside [freeIntervals] for a task of [durationMins]:
     * 1) First tries at or after [preferredStart] to match the student's preferred study hour.
     * 2) Otherwise fills the earliest available free gap (morning/afternoon/evening) inside the awake window.
     */
    private fun findBestSlot(
        freeIntervals: List<MinuteInterval>,
        durationMins: Int,
        preferredStart: Int
    ): Pair<Int, Int>? {
        // Pass 1: Look at or after preferredStart
        for (idx in freeIntervals.indices) {
            val interval = freeIntervals[idx]
            val candidateStart = maxOf(interval.start, preferredStart)
            if (candidateStart + durationMins <= interval.end) {
                return idx to candidateStart
            }
        }
        // Pass 2: Fill earliest available awake free gap
        for (idx in freeIntervals.indices) {
            val interval = freeIntervals[idx]
            if (interval.start + durationMins <= interval.end) {
                return idx to interval.start
            }
        }
        return null
    }

    fun getScheduleForDate(
        dateMillis: Long,
        scheduleMap: Map<String, DaySchedule>,
        teacherLessons: List<TeacherLesson>,
        settings: ReminderSettings? = null
    ): DaySchedule {
        val key = dayKeyFromMillis(dateMillis)
        scheduleMap[key]?.let { return it }
        val normalized = startOfDayMillis(dateMillis)
        val cal = Calendar.getInstance().apply { timeInMillis = normalized }
        val dow = cal.get(Calendar.DAY_OF_WEEK)
        val lessons = teacherLessons.filter { dow in it.daysOfWeek }.sortedBy { it.startTotalMinutes }
        val (wakeMins, sleepMins) = settings?.let { computeAwakeWindow(it) } ?: (7 * 60 to 23 * 60)
        val freeMins = if (settings != null) {
            val awakeSpan = (sleepMins - wakeMins).coerceAtLeast(60)
            val buf = if (awakeSpan > 180) ROUTINE_BUFFER_MINS else 0
            computeFreeIntervals(wakeMins + buf, sleepMins - buf, lessons).sumOf { it.duration }
        } else {
            0
        }
        val targetMins = if (settings != null) {
            minOf(settings.maxDailyStudyMinutes.coerceAtLeast(30), freeMins)
        } else {
            0
        }
        return DaySchedule(
            dayKey = key,
            dateMillis = normalized,
            dayOfWeek = dow,
            teacherLessons = lessons,
            studyTasks = emptyList(),
            wakeMins = wakeMins,
            sleepMins = sleepMins,
            totalFreeMinutes = freeMins,
            dailyTargetMinutes = targetMins
        )
    }

    fun formatTeacherLessonsForPrompt(lessons: List<TeacherLesson>): String {
        if (lessons.isEmpty()) return "No fixed teacher/tutor lessons configured."
        return lessons.joinToString("\n") { lesson ->
            val days = lesson.daysOfWeek.sorted().joinToString(", ") { shortDayName(it) }
            val who = if (lesson.teacherName.isNotBlank()) " with ${lesson.teacherName}" else ""
            "- ${lesson.subject}$who: $days at ${formatLessonRange(lesson)}"
        }
    }
}
