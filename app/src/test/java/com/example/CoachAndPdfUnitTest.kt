package com.example

import com.example.data.ai.StudyAiService
import com.example.data.local.CoachMessageEntity
import com.example.data.local.computeRemainingStudyWeeks
import com.example.data.pdf.LARGE_PDF_WARNING_BYTES
import com.example.data.pdf.MAX_INLINE_PDF_BYTES
import com.example.data.pdf.MAX_TOTAL_INLINE_PDF_BYTES
import com.example.data.pdf.PdfHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CoachAndPdfUnitTest {

    private fun msg(role: String, content: String, id: Long = 0L) = CoachMessageEntity(
        id = id,
        role = role,
        content = content
    )

    @Test
    fun `normalizeCoachHistory handles empty list`() {
        assertTrue(StudyAiService.normalizeCoachHistory(emptyList()).isEmpty())
    }

    @Test
    fun `normalizeCoachHistory drops leading model and trailing user turns`() {
        val input = listOf(
            msg("model", "Welcome"),
            msg("user", "What is photosynthesis?"),
            msg("model", "It converts light into chemical energy."),
            msg("user", "Dangling question after failed reply")
        )
        val result = StudyAiService.normalizeCoachHistory(input)
        assertEquals(
            listOf(
                "user" to "What is photosynthesis?",
                "model" to "It converts light into chemical energy."
            ),
            result
        )
    }

    @Test
    fun `normalizeCoachHistory merges consecutive same-role turns and skips blanks`() {
        val input = listOf(
            msg("user", "First part"),
            msg("user", "   "),
            msg("user", "Second part"),
            msg("model", "Answer line 1"),
            msg("model", "Answer line 2")
        )
        val result = StudyAiService.normalizeCoachHistory(input)
        assertEquals(
            listOf(
                "user" to "First part\nSecond part",
                "model" to "Answer line 1\nAnswer line 2"
            ),
            result
        )
    }

    @Test
    fun `normalizeCoachHistory respects maxTurns and starts on user ending on model`() {
        val input = (1..10).flatMap { i ->
            listOf(msg("user", "Q$i"), msg("model", "A$i"))
        }
        val result = StudyAiService.normalizeCoachHistory(input, maxTurns = 4)
        assertEquals(4, result.size)
        assertEquals("user", result.first().first)
        assertEquals("model", result.last().first)
        assertEquals("Q9", result.first().second)
        assertEquals("A10", result.last().second)
    }

    @Test
    fun `hasPdfHeader accepts valid pdf signature at start or offset`() {
        val standard = "%PDF-1.7\n1 0 obj".toByteArray(Charsets.US_ASCII)
        val offset = ("\r\n\r\n" + "%PDF-1.4\n").toByteArray(Charsets.US_ASCII)
        assertTrue(PdfHelper.hasPdfHeader(standard))
        assertTrue(PdfHelper.hasPdfHeader(offset))
    }

    @Test
    fun `hasPdfHeader rejects non-pdf and empty payloads`() {
        assertFalse(PdfHelper.hasPdfHeader(ByteArray(0)))
        assertFalse(PdfHelper.hasPdfHeader("%PDF".toByteArray(Charsets.US_ASCII)))
        assertFalse(PdfHelper.hasPdfHeader("<html>Not a PDF</html>".toByteArray(Charsets.US_ASCII)))
        val farOffset = ByteArray(1100) + "%PDF-1.7".toByteArray(Charsets.US_ASCII)
        assertFalse(PdfHelper.hasPdfHeader(farOffset))
    }

    @Test
    fun `formatFileSize formats zero kb and mb cleanly`() {
        assertEquals("PDF", PdfHelper.formatFileSize(0L))
        assertEquals("512 KB", PdfHelper.formatFileSize(512L * 1024L))
        assertEquals("2.5 MB", PdfHelper.formatFileSize((2.5 * 1024 * 1024).toLong()))
    }

    @Test
    fun `pdf limits are extended to 25 MB`() {
        val twentyFiveMb = 25 * 1024 * 1024
        assertEquals(twentyFiveMb, MAX_INLINE_PDF_BYTES)
        assertEquals(twentyFiveMb, MAX_TOTAL_INLINE_PDF_BYTES)
        assertEquals(18 * 1024 * 1024, LARGE_PDF_WARNING_BYTES)
    }

    @Test
    fun `computeRemainingStudyWeeks returns bounded weeks`() {
        val now = 1_700_000_000_000L
        val tenWeeksLater = now + 10L * 7L * 24L * 60L * 60L * 1000L
        val weeks = computeRemainingStudyWeeks(tenWeeksLater, now)
        assertEquals(10, weeks)

        val pastDate = now - 5L * 24L * 60L * 60L * 1000L
        assertEquals(12, computeRemainingStudyWeeks(pastDate, now))

        val veryFarDate = now + 200L * 7L * 24L * 60L * 60L * 1000L
        assertEquals(104, computeRemainingStudyWeeks(veryFarDate, now))
    }

    @Test
    fun `formatHoursPerDayLabel formats minutes into clear hours per day labels`() {
        assertEquals("0.8h/day", com.example.data.local.formatHoursPerDayLabel(45))
        assertEquals("1h/day", com.example.data.local.formatHoursPerDayLabel(60))
        assertEquals("1.5h/day", com.example.data.local.formatHoursPerDayLabel(90))
        assertEquals("3h/day", com.example.data.local.formatHoursPerDayLabel(180))
    }

    @Test
    fun `formatStudiedElapsed formats seconds accurately`() {
        assertEquals("0s", com.example.data.local.formatStudiedElapsed(0))
        assertEquals("45s", com.example.data.local.formatStudiedElapsed(45))
        assertEquals("12m 5s", com.example.data.local.formatStudiedElapsed(12 * 60 + 5))
        assertEquals("1h 2m", com.example.data.local.formatStudiedElapsed(3720))
    }

    @Test
    fun `sanitizePdfFileName keeps safe characters and appends pdf extension`() {
        assertEquals("Physics_Merged.pdf", PdfHelper.sanitizePdfFileName("Physics/Merged?.pdf"))
        assertEquals("Merged_Study_Pack.pdf", PdfHelper.sanitizePdfFileName("   "))
    }
}
