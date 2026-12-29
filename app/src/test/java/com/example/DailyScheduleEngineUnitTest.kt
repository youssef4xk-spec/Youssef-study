package com.example

import com.example.data.local.DailyScheduleEngine
import com.example.data.local.ReminderSettings
import com.example.data.local.StudyTaskEntity
import com.example.data.local.TeacherLesson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class DailyScheduleEngineUnitTest {

    private fun makeTask(id: Long, week: Int = 1, mins: Int = 45): StudyTaskEntity = StudyTaskEntity(
        id = id,
        bookId = 1L,
        bookTitle = "Physics",
        subject = "Physics",
        accentKey = "cyan",
        title = "Session $id",
        chapterName = "Ch $id",
        description = "Study",
        term = "TERM_1",
        weekNumber = week,
        estimatedMinutes = mins,
        taskType = "LEARN",
        priority = "CORE",
        isCompleted = false
    )

    private fun mondayStartMillis(): Long {
        val cal = Calendar.getInstance().apply {
            set(2026, Calendar.SEPTEMBER, 7, 0, 0, 0) // Monday
            set(Calendar.MILLISECOND, 0)
        }
        return cal.timeInMillis
    }

    @Test
    fun `scheduled tasks stay strictly inside wake and sleep bounds`() {
        val start = mondayStartMillis()
        val settings = ReminderSettings(
            planStartDateMillis = start,
            wakeUpHour = 8,
            wakeUpMinute = 0,
            sleepHour = 22,
            sleepMinute = 0,
            dailyHour = 7, // intentionally earlier than wake-up to verify clamping
            dailyMinute = 0,
            maxDailyStudyMinutes = 180
        )
        val tasks = (1L..6L).map { makeTask(it, mins = 45) }
        val schedule = DailyScheduleEngine.buildScheduleMap(tasks, emptyList(), settings)

        val day1Key = DailyScheduleEngine.dayKeyFromMillis(start)
        val day1 = schedule[day1Key]!!
        assertEquals(8 * 60, day1.wakeMins)
        assertEquals(22 * 60, day1.sleepMins)
        assertTrue(day1.studyTasks.isNotEmpty())
        day1.studyTasks.forEach { st ->
            assertTrue("Task starts after wake+buffer", st.startTotalMinutes >= 8 * 60 + 15)
            assertTrue("Task ends before sleep-buffer", st.endTotalMinutes <= 22 * 60 - 15)
        }
    }

    @Test
    fun `scheduled tasks never overlap teacher lessons or 15 minute buffers`() {
        val start = mondayStartMillis()
        val lessons = listOf(
            TeacherLesson(
                id = "math_mon",
                subject = "Math",
                teacherName = "Mr. Ali",
                daysOfWeek = setOf(Calendar.MONDAY),
                startHour = 17,
                startMinute = 0,
                durationMinutes = 90 // 17:00 - 18:30 (buffer 16:45 - 18:45)
            ),
            TeacherLesson(
                id = "phys_mon",
                subject = "Physics",
                teacherName = "Ms. Sara",
                daysOfWeek = setOf(Calendar.MONDAY),
                startHour = 19,
                startMinute = 0,
                durationMinutes = 60 // 19:00 - 20:00 (buffer 18:45 - 20:15)
            )
        )
        val settings = ReminderSettings(
            planStartDateMillis = start,
            wakeUpHour = 8,
            wakeUpMinute = 0,
            sleepHour = 22,
            sleepMinute = 0,
            dailyHour = 17, // right on top of the Math lesson!
            dailyMinute = 0,
            maxDailyStudyMinutes = 180
        )
        val tasks = (1L..4L).map { makeTask(it, mins = 45) }
        val schedule = DailyScheduleEngine.buildScheduleMap(tasks, lessons, settings)
        val day1 = schedule[DailyScheduleEngine.dayKeyFromMillis(start)]!!

        assertEquals(4, day1.studyTasks.size)
        day1.studyTasks.forEach { st ->
            lessons.forEach { lesson ->
                val overlapsBuffered = st.startTotalMinutes < (lesson.endTotalMinutes + 15) &&
                    st.endTotalMinutes > (lesson.startTotalMinutes - 15)
                assertTrue(
                    "Task ${st.task.id} (${st.startTotalMinutes}..${st.endTotalMinutes}) must not overlap ${lesson.subject}",
                    !overlapsBuffered
                )
            }
        }
    }

    @Test
    fun `daily budget packs more than 3 tasks when user studies 5 hours per day`() {
        val start = mondayStartMillis()
        val settings = ReminderSettings(
            planStartDateMillis = start,
            wakeUpHour = 7,
            wakeUpMinute = 0,
            sleepHour = 23,
            sleepMinute = 0,
            dailyHour = 9,
            dailyMinute = 0,
            maxDailyStudyMinutes = 300 // 5 hours/day
        )
        val tasks = (1L..8L).map { makeTask(it, mins = 45) } // 6 tasks = 270m <= 300m
        val schedule = DailyScheduleEngine.buildScheduleMap(tasks, emptyList(), settings)
        val day1 = schedule[DailyScheduleEngine.dayKeyFromMillis(start)]!!
        assertEquals(6, day1.studyTasks.size)
        assertEquals(270, day1.scheduledStudyMinutes)
        assertTrue(day1.scheduledStudyMinutes <= settings.maxDailyStudyMinutes)
    }

    @Test
    fun `overflow tasks spill cleanly to the next day`() {
        val start = mondayStartMillis()
        val settings = ReminderSettings(
            planStartDateMillis = start,
            wakeUpHour = 8,
            wakeUpMinute = 0,
            sleepHour = 22,
            sleepMinute = 0,
            dailyHour = 10,
            dailyMinute = 0,
            maxDailyStudyMinutes = 90
        )
        val tasks = listOf(makeTask(1L, mins = 45), makeTask(2L, mins = 45), makeTask(3L, mins = 45))
        val schedule = DailyScheduleEngine.buildScheduleMap(tasks, emptyList(), settings)
        val day1 = schedule[DailyScheduleEngine.dayKeyFromMillis(start)]!!
        val day2 = schedule[DailyScheduleEngine.dayKeyFromMillis(DailyScheduleEngine.addDays(start, 1))]!!

        assertEquals(2, day1.studyTasks.size)
        assertEquals(1, day2.studyTasks.size)
    }

    @Test
    fun `buildTimelineEntries mixes lessons and study tasks in chronological order`() {
        val start = mondayStartMillis()
        val lessons = listOf(
            TeacherLesson(
                id = "l1",
                subject = "Chemistry",
                daysOfWeek = setOf(Calendar.MONDAY),
                startHour = 14,
                startMinute = 0,
                durationMinutes = 60
            )
        )
        val settings = ReminderSettings(
            planStartDateMillis = start,
            wakeUpHour = 8,
            wakeUpMinute = 0,
            sleepHour = 22,
            sleepMinute = 0,
            dailyHour = 13,
            dailyMinute = 0,
            maxDailyStudyMinutes = 120
        )
        val tasks = listOf(makeTask(1L, mins = 45), makeTask(2L, mins = 60))
        val schedule = DailyScheduleEngine.buildScheduleMap(tasks, lessons, settings)
        val day1 = schedule[DailyScheduleEngine.dayKeyFromMillis(start)]!!
        val timeline = DailyScheduleEngine.buildTimelineEntries(day1)

        assertEquals(3, timeline.size)
        for (i in 0 until timeline.lastIndex) {
            assertTrue(timeline[i].startTotalMinutes <= timeline[i + 1].startTotalMinutes)
        }
    }

    @Test
    fun `overnight sleep time stays bounded to valid same-day clock range`() {
        val start = mondayStartMillis()
        val settings = ReminderSettings(
            planStartDateMillis = start,
            wakeUpHour = 9,
            wakeUpMinute = 0,
            sleepHour = 1, // 1:00 AM next day
            sleepMinute = 0,
            dailyHour = 18,
            dailyMinute = 0,
            maxDailyStudyMinutes = 180
        )
        val tasks = (1L..3L).map { makeTask(it, mins = 50) }
        val schedule = DailyScheduleEngine.buildScheduleMap(tasks, emptyList(), settings)
        val day1 = schedule[DailyScheduleEngine.dayKeyFromMillis(start)]!!

        assertEquals(3, day1.studyTasks.size)
        day1.studyTasks.forEach { st ->
            assertTrue(st.startTotalMinutes >= 9 * 60)
            assertTrue(st.endTotalMinutes <= 24 * 60)
        }
    }
}
