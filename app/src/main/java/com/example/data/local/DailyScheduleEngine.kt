package com.example.data.local

import java.util.Calendar
import java.util.Locale

data class ScheduledStudyTask(
    val task: StudyTaskEntity,
    val suggestedStartHour: Int,
    val suggestedStartMinute: Int
)

data class DaySchedule(
    val dayKey: String,
    val dateMillis: Long,
    val dayOfWeek: Int,
    val teacherLessons: List<TeacherLesson>,
    val studyTasks: List<ScheduledStudyTask>
)

object DailyScheduleEngine {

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
        val amPm = if (hour24 >= 12) "PM" else "AM"
        val h12 = when {
            hour24 == 0 -> 12
            hour24 > 12 -> hour24 - 12
            else -> hour24
        }
        return String.format(Locale.US, "%d:%02d %s", h12, minute, amPm)
    }

    fun formatLessonRange(lesson: TeacherLesson): String {
        val endTotal = lesson.endTotalMinutes
        val endH = (endTotal / 60) % 24
        val endM = endTotal % 60
        return "${formatTime12h(lesson.startHour, lesson.startMinute)} – ${formatTime12h(endH, endM)}"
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

    /**
     * Deterministically assigns every StudyTask onto calendar dates starting at [settings.planStartDateMillis],
     * placing lighter study loads on days with heavy teacher lessons and picking non-overlapping clock times.
     */
    fun buildScheduleMap(
        tasks: List<StudyTaskEntity>,
        teacherLessons: List<TeacherLesson>,
        settings: ReminderSettings
    ): Map<String, DaySchedule> {
        val sortedTasks = tasks.sortedWith(compareBy({ it.weekNumber }, { it.id }))
        val startMillis = startOfDayMillis(settings.planStartDateMillis)
        val result = linkedMapOf<String, DaySchedule>()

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

            val busyLessonMins = lessonsToday.sumOf { it.durationMinutes }
            val availableStudyBudget = (settings.maxDailyStudyMinutes - (busyLessonMins / 2))
                .coerceAtLeast(45)

            val assignedTasks = mutableListOf<StudyTaskEntity>()
            var usedStudyMins = 0
            while (taskIdx < sortedTasks.size) {
                val candidate = sortedTasks[taskIdx]
                val nextTotal = usedStudyMins + candidate.estimatedMinutes
                if (assignedTasks.isNotEmpty() && nextTotal > availableStudyBudget) break
                assignedTasks.add(candidate)
                usedStudyMins = nextTotal
                taskIdx++
                if (assignedTasks.size >= 3) break
            }

            // Pick clean non-overlapping start times for self-study tasks respecting wake-up & sleep hours
            val wakeMins = (settings.wakeUpHour * 60 + settings.wakeUpMinute).coerceIn(4 * 60, 14 * 60)
            val sleepMins = (settings.sleepHour * 60 + settings.sleepMinute).let {
                if (it <= wakeMins) 23 * 60 else it.coerceIn(18 * 60, 23 * 60 + 55)
            }
            val scheduled = assignTimeSlots(
                tasks = assignedTasks,
                lessonsToday = lessonsToday,
                preferredStartTotal = (settings.dailyHour * 60 + settings.dailyMinute).coerceIn(wakeMins, (sleepMins - 45).coerceAtLeast(wakeMins)),
                latestEndTotal = sleepMins
            )

            result[key] = DaySchedule(
                dayKey = key,
                dateMillis = dayMillis,
                dayOfWeek = dayOfWeek,
                teacherLessons = lessonsToday,
                studyTasks = scheduled
            )
            dayOffset++
        }

        return result
    }

    fun getScheduleForDate(
        dateMillis: Long,
        scheduleMap: Map<String, DaySchedule>,
        teacherLessons: List<TeacherLesson>
    ): DaySchedule {
        val key = dayKeyFromMillis(dateMillis)
        scheduleMap[key]?.let { return it }
        val normalized = startOfDayMillis(dateMillis)
        val cal = Calendar.getInstance().apply { timeInMillis = normalized }
        val dow = cal.get(Calendar.DAY_OF_WEEK)
        val lessons = teacherLessons.filter { dow in it.daysOfWeek }.sortedBy { it.startTotalMinutes }
        return DaySchedule(
            dayKey = key,
            dateMillis = normalized,
            dayOfWeek = dow,
            teacherLessons = lessons,
            studyTasks = emptyList()
        )
    }

    private fun assignTimeSlots(
        tasks: List<StudyTaskEntity>,
        lessonsToday: List<TeacherLesson>,
        preferredStartTotal: Int,
        latestEndTotal: Int = 23 * 60
    ): List<ScheduledStudyTask> {
        if (tasks.isEmpty()) return emptyList()
        val blocked = lessonsToday.map { it.startTotalMinutes to it.endTotalMinutes }.sortedBy { it.first }
        val maxStart = (latestEndTotal - 30).coerceAtLeast(7 * 60)
        var cursor = preferredStartTotal.coerceIn(6 * 60, maxStart)

        return tasks.map { task ->
            val dur = task.estimatedMinutes.coerceIn(20, 180)
            var start = cursor
            // Push forward until it doesn't overlap any teacher lesson (with 10m break)
            var moved = true
            var guard = 0
            while (moved && guard < 12) {
                moved = false
                guard++
                for ((ls, le) in blocked) {
                    val overlaps = start < (le + 10) && (start + dur) > (ls - 10)
                    if (overlaps) {
                        start = (le + 15).coerceAtMost(maxStart)
                        moved = true
                    }
                }
            }
            val safeStart = start.coerceIn(6 * 60, maxStart)
            cursor = (safeStart + dur + 10).coerceAtMost(maxStart)
            ScheduledStudyTask(
                task = task,
                suggestedStartHour = safeStart / 60,
                suggestedStartMinute = safeStart % 60
            )
        }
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
