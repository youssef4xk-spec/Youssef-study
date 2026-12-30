package com.example

import com.example.data.local.ChapterProgressHelper
import com.example.data.local.StudyTaskEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TeacherChapterProgressUnitTest {

    private fun sampleTask(
        id: Long,
        chapter: String,
        week: Int,
        term: String = "TERM_1",
        teacherCovered: Boolean = false,
        completed: Boolean = false,
        examPassed: Boolean = false,
        score: Int = 0
    ): StudyTaskEntity = StudyTaskEntity(
        id = id,
        bookId = 7L,
        bookTitle = "Physics",
        subject = "Physics",
        accentKey = "cyan",
        title = "Lesson $id",
        chapterName = chapter,
        description = "Study lesson $id",
        term = term,
        weekNumber = week,
        estimatedMinutes = 45,
        taskType = "LEARN",
        priority = "CORE",
        isCompleted = completed,
        examPassed = examPassed,
        lastExamScorePercent = score,
        teacherCovered = teacherCovered
    )

    @Test
    fun groupTasksByChapter_preservesOrderAndCountsTeacherProgress() {
        val tasks = listOf(
            sampleTask(1, "  Kinematics ", 1, teacherCovered = true, completed = true),
            sampleTask(2, "Kinematics", 2, teacherCovered = false),
            sampleTask(3, "Forces", 3, teacherCovered = true),
            sampleTask(4, "Forces", 4, teacherCovered = true),
            sampleTask(5, "Energy", 5, teacherCovered = false)
        )

        val chapters = ChapterProgressHelper.groupTasksByChapter(tasks)
        assertEquals(3, chapters.size)

        assertEquals("Kinematics", chapters[0].chapterName)
        assertEquals(1, chapters[0].minWeek)
        assertEquals(2, chapters[0].maxWeek)
        assertEquals(1, chapters[0].completedCount)
        assertTrue(chapters[0].isPartiallyTeacherCovered)
        assertFalse(chapters[0].isAllTeacherCovered)

        assertEquals("Forces", chapters[1].chapterName)
        assertTrue(chapters[1].isAllTeacherCovered)

        assertEquals("Energy", chapters[2].chapterName)
        assertFalse(chapters[2].isPartiallyTeacherCovered)
        assertFalse(chapters[2].isAllTeacherCovered)
    }

    @Test
    fun buildTeacherCoveredTopicsSummary_deduplicatesAndCapsAt2000Chars() {
        val tasks = listOf(
            sampleTask(1, "Algebra", 1, teacherCovered = true),
            sampleTask(2, "Algebra", 2, teacherCovered = true),
            sampleTask(3, "Calculus", 3, teacherCovered = false),
            sampleTask(4, "Vectors", 4, teacherCovered = true)
        )
        assertEquals("Algebra, Vectors", ChapterProgressHelper.buildTeacherCoveredTopicsSummary(tasks))

        val hugeChapter = "C".repeat(1200)
        val hugeChapter2 = "D".repeat(1200)
        val capped = ChapterProgressHelper.buildTeacherCoveredTopicsSummary(
            listOf(
                sampleTask(1, hugeChapter, 1, teacherCovered = true),
                sampleTask(2, hugeChapter2, 2, teacherCovered = true)
            )
        )
        assertTrue(capped.length <= ChapterProgressHelper.MAX_TEACHER_TOPICS_LEN)
    }

    @Test
    fun prioritizeTeacherCoveredTasks_movesCoveredFirstAndPreservesProgressState() {
        val tasks = listOf(
            sampleTask(1, "Ch 1", 1, term = "TERM_1", teacherCovered = false, completed = false),
            sampleTask(2, "Ch 2", 2, term = "TERM_1", teacherCovered = false, completed = false),
            sampleTask(3, "Ch 3", 15, term = "TERM_2", teacherCovered = true, completed = true, examPassed = true, score = 88)
        )

        val reordered = ChapterProgressHelper.prioritizeTeacherCoveredTasks(
            tasks = tasks,
            totalWeeks = 36,
            numberOfTerms = 3,
            assignedTerm = "ALL"
        )

        val ch3 = reordered.first { it.id == 3L }
        assertEquals(1, ch3.weekNumber)
        assertEquals("TERM_1", ch3.term)
        assertTrue(ch3.isCompleted)
        assertTrue(ch3.examPassed)
        assertEquals(88, ch3.lastExamScorePercent)

        val ch1 = reordered.first { it.id == 1L }
        val ch2 = reordered.first { it.id == 2L }
        assertEquals(2, ch1.weekNumber)
        assertEquals(15, ch2.weekNumber)
        assertEquals("TERM_2", ch2.term)
    }

    @Test
    fun prioritizeTeacherCoveredTasks_keepsFixedAssignedTerm() {
        val tasks = listOf(
            sampleTask(1, "Ch 1", 10, term = "TERM_2", teacherCovered = false),
            sampleTask(2, "Ch 2", 14, term = "TERM_2", teacherCovered = true)
        )

        val reordered = ChapterProgressHelper.prioritizeTeacherCoveredTasks(
            tasks = tasks,
            totalWeeks = 36,
            numberOfTerms = 3,
            assignedTerm = "TERM_2"
        )

        assertTrue(reordered.all { it.term == "TERM_2" })
        assertEquals(10, reordered.first { it.id == 2L }.weekNumber)
        assertEquals(14, reordered.first { it.id == 1L }.weekNumber)
    }
}
