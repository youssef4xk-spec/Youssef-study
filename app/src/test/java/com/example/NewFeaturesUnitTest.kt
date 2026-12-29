package com.example

import com.example.data.ai.CoachImageHelper
import com.example.data.local.inferTermForWeek
import com.example.data.local.termKeysForCount
import com.example.data.local.termWeekRanges
import com.example.data.local.weekRangeForTerm
import com.example.reminders.StudyReminderScheduler
import com.example.ui.EssayGradeResult
import com.example.ui.ExamQuestion
import com.example.ui.ExamQuestionType
import com.example.ui.InteractiveExam
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class NewFeaturesUnitTest {

    @Test
    fun termWeekRanges_alwaysStartsTerm1AtWeek1_for1To4Terms() {
        for (terms in 1..4) {
            val ranges = termWeekRanges(totalWeeks = 36, numberOfTerms = terms)
            assertEquals("TERM_1", ranges.first().first)
            assertEquals(1, ranges.first().second)
            assertEquals("REVIEW", ranges.last().first)
            assertEquals(36, ranges.last().third)
            assertEquals(terms, termKeysForCount(terms).size)
            assertEquals(terms + 1, ranges.size)
            // Contiguous with no gaps
            for (i in 1 until ranges.size) {
                assertEquals(ranges[i - 1].third + 1, ranges[i].second)
            }
        }
    }

    @Test
    fun weekRangeForTerm_and_inferTermForWeek_roundTrip() {
        val (t1Start, t1End) = weekRangeForTerm("TERM_1", totalWeeks = 36, numberOfTerms = 4)
        assertEquals(1, t1Start)
        assertTrue(t1End >= 7)
        assertEquals("TERM_1", inferTermForWeek(1, totalWeeks = 36, numberOfTerms = 4))
        assertEquals("TERM_4", inferTermForWeek(30, totalWeeks = 36, numberOfTerms = 4))
        assertEquals("REVIEW", inferTermForWeek(36, totalWeeks = 36, numberOfTerms = 4))
    }

    @Test
    fun coachImageHelper_validatesSafeHttpsUrlsOnly() {
        assertTrue(CoachImageHelper.isSafeHttpsUrl("https://upload.wikimedia.org/wikipedia/commons/a/ab/Atom.png"))
        assertFalse(CoachImageHelper.isSafeHttpsUrl("http://example.com/photo.jpg"))
        assertFalse(CoachImageHelper.isSafeHttpsUrl("https://localhost/image.png"))
        assertFalse(CoachImageHelper.isSafeHttpsUrl("https://127.0.0.1/image.png"))
        assertFalse(CoachImageHelper.isSafeHttpsUrl("https://192.168.1.5/image.png"))
        assertFalse(CoachImageHelper.isSafeHttpsUrl("https://10.0.0.1/image.png"))
        assertFalse(CoachImageHelper.isSafeHttpsUrl("javascript:alert(1)"))
    }

    @Test
    fun coachImageHelper_extractsDirectAndMetaImages() {
        val reply = "See https://cdn.example.org/diagrams/cell.png and https://cdn.example.org/favicon.png for reference."
        val direct = CoachImageHelper.extractDirectImageUrlsFromText(reply)
        assertEquals(listOf("https://cdn.example.org/diagrams/cell.png"), direct)

        val html = """<html><head><meta property="og:image" content="/assets/hero.jpg?v=1&amp;size=lg"></head></html>"""
        assertEquals(
            "https://science.example.org/assets/hero.jpg?v=1&size=lg",
            CoachImageHelper.extractMetaImageUrl(html, "https://science.example.org/lesson/1")
        )
        assertNull(CoachImageHelper.extractMetaImageUrl("<html><head></head></html>", "https://science.example.org"))
    }

    @Test
    fun interactiveExam_isPassed_enforces70PercentThresholdWith10McqAnd5Essay() {
        val mcqs = (1..10).map { id ->
            ExamQuestion(
                id = id,
                type = ExamQuestionType.MCQ,
                prompt = "MCQ $id",
                options = listOf("A", "B", "C", "D"),
                correctOptionIndex = 0,
                maxPoints = 2
            )
        }
        val essays = (11..15).map { id ->
            ExamQuestion(
                id = id,
                type = ExamQuestionType.ESSAY,
                prompt = "Essay $id",
                maxPoints = 4
            )
        }
        val questions = mcqs + essays
        assertEquals(15, questions.size)

        // 10 MCQs right (20 pts) + 2 Essays * 4 pts (8 pts) = 28 / 40 = 70% -> PASS
        val passingExam = InteractiveExam(
            title = "Physics Mastery",
            subject = "Physics",
            isRtl = false,
            questions = questions,
            userAnswersMcq = (1..10).associateWith { 0 },
            isSubmitted = true,
            isGrading = false,
            essayGrades = mapOf(
                11 to EssayGradeResult(11, 4, 4, "Great", "Model"),
                12 to EssayGradeResult(12, 4, 4, "Great", "Model"),
                13 to EssayGradeResult(13, 0, 4, "Miss", "Model"),
                14 to EssayGradeResult(14, 0, 4, "Miss", "Model"),
                15 to EssayGradeResult(15, 0, 4, "Miss", "Model")
            ),
            gatedTaskId = 42L,
            passThresholdPercent = 70
        )
        assertEquals(40, passingExam.totalMaxPoints)
        assertEquals(28, passingExam.earnedPoints)
        assertTrue(passingExam.isPassed)

        // 27 / 40 = 67.5% -> FAIL
        val failingExam = passingExam.copy(
            essayGrades = passingExam.essayGrades + (12 to EssayGradeResult(12, 3, 4, "Almost", "Model"))
        )
        assertEquals(27, failingExam.earnedPoints)
        assertFalse(failingExam.isPassed)

        // Still grading -> cannot pass yet
        assertFalse(passingExam.copy(isGrading = true).isPassed)
    }

    @Test
    fun nextDailyTargetMillis_schedulesLaterTodayOrTomorrowAccurately() {
        val base = Calendar.getInstance().apply {
            set(2026, Calendar.MAY, 10, 14, 30, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val laterToday = StudyReminderScheduler.nextDailyTargetMillis(16, 0, nowMillis = base)
        val laterCal = Calendar.getInstance().apply { timeInMillis = laterToday }
        assertEquals(10, laterCal.get(Calendar.DAY_OF_MONTH))
        assertEquals(16, laterCal.get(Calendar.HOUR_OF_DAY))
        assertEquals(0, laterCal.get(Calendar.MINUTE))

        val tomorrow = StudyReminderScheduler.nextDailyTargetMillis(9, 15, nowMillis = base)
        val tomCal = Calendar.getInstance().apply { timeInMillis = tomorrow }
        assertEquals(11, tomCal.get(Calendar.DAY_OF_MONTH))
        assertEquals(9, tomCal.get(Calendar.HOUR_OF_DAY))
        assertEquals(15, tomCal.get(Calendar.MINUTE))
    }
}
