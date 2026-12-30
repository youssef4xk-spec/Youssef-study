package com.example

import com.example.auth.CloudMergeHelper
import com.example.data.local.CoachMessageEntity
import com.example.data.local.FlashcardEntity
import com.example.data.local.StudyBookEntity
import com.example.data.local.StudyPlanMetaEntity
import com.example.data.local.StudyTaskEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CloudMergeHelperUnitTest {

    private fun book(
        id: Long,
        title: String = "Book $id",
        assignedTerm: String = "ALL",
        teacherCoveredTopics: String = "",
        summary: String = "Summary $id",
        chapterCount: Int = 5
    ) = StudyBookEntity(
        id = id,
        title = title,
        subject = "Science",
        fileName = "book_$id.pdf",
        fileSizeBytes = 1024L,
        pageCount = 100,
        summary = summary,
        chapterCount = chapterCount,
        accentKey = "cyan",
        assignedTerm = assignedTerm,
        teacherCoveredTopics = teacherCoveredTopics
    )

    private fun task(
        id: Long,
        bookId: Long,
        title: String = "Task $id",
        isCompleted: Boolean = false,
        examPassed: Boolean = false,
        lastExamScorePercent: Int = 0,
        teacherCovered: Boolean = false,
        aiExplanation: String? = null
    ) = StudyTaskEntity(
        id = id,
        bookId = bookId,
        bookTitle = "Book $bookId",
        subject = "Science",
        accentKey = "cyan",
        title = title,
        chapterName = "Chapter 1",
        description = "Study task $id",
        term = "TERM_1",
        weekNumber = 1,
        estimatedMinutes = 45,
        taskType = "LEARN",
        priority = "CORE",
        isCompleted = isCompleted,
        aiExplanation = aiExplanation,
        examPassed = examPassed,
        lastExamScorePercent = lastExamScorePercent,
        teacherCovered = teacherCovered
    )

    @Test
    fun mergePlanMeta_handlesCloudOnlyLocalOnlyAndNewerTimestamp() {
        val older = StudyPlanMetaEntity(
            yearTitle = "Old Plan",
            strategySummary = "Old summary",
            totalWeeks = 30,
            targetHoursPerWeek = 20,
            lastUpdatedMs = 1_000L
        )
        val newer = StudyPlanMetaEntity(
            yearTitle = "New Plan",
            strategySummary = "New summary",
            totalWeeks = 36,
            targetHoursPerWeek = 28,
            lastUpdatedMs = 2_000L
        )

        val cloudOnly = CloudMergeHelper.mergePlanMeta(local = null, cloud = newer)
        assertEquals(newer, cloudOnly.metaToRestore)
        assertNull(cloudOnly.metaToUpload)

        val localOnly = CloudMergeHelper.mergePlanMeta(local = newer, cloud = null)
        assertNull(localOnly.metaToRestore)
        assertEquals(newer, localOnly.metaToUpload)

        val cloudNewer = CloudMergeHelper.mergePlanMeta(local = older, cloud = newer)
        assertEquals(newer, cloudNewer.metaToRestore)
        assertNull(cloudNewer.metaToUpload)

        val localNewer = CloudMergeHelper.mergePlanMeta(local = newer, cloud = older)
        assertNull(localNewer.metaToRestore)
        assertEquals(newer, localNewer.metaToUpload)

        val identical = CloudMergeHelper.mergePlanMeta(local = newer, cloud = newer)
        assertNull(identical.metaToRestore)
        assertNull(identical.metaToUpload)
    }

    @Test
    fun mergeBooks_mergesDisjointSidesAndDeduplicatesTeacherTopics() {
        val localOnly = book(id = 1L, title = "Local Algebra")
        val cloudOnly = book(id = 2L, title = "Cloud Physics")
        val sharedLocal = book(
            id = 3L,
            assignedTerm = "ALL",
            teacherCoveredTopics = "Kinematics, Forces"
        )
        val sharedCloud = book(
            id = 3L,
            assignedTerm = "TERM_2",
            teacherCoveredTopics = "forces, Energy"
        )

        val result = CloudMergeHelper.mergeBooks(
            localBooks = listOf(localOnly, sharedLocal),
            cloudBooks = listOf(cloudOnly, sharedCloud)
        )

        assertEquals(setOf(2L, 3L), result.booksToRestoreLocally.map { it.id }.toSet())
        assertEquals(setOf(1L, 3L), result.booksToUploadToCloud.map { it.id }.toSet())

        val restoredShared = result.booksToRestoreLocally.first { it.id == 3L }
        assertEquals("TERM_2", restoredShared.assignedTerm)
        assertEquals("Kinematics, Forces, Energy", restoredShared.teacherCoveredTopics)

        val uploadedShared = result.booksToUploadToCloud.first { it.id == 3L }
        assertEquals("TERM_2", uploadedShared.assignedTerm)
        assertEquals("Kinematics, Forces, Energy", uploadedShared.teacherCoveredTopics)
    }

    @Test
    fun mergeBooks_capsMergedTeacherCoveredTopicsAt2000Chars() {
        val localBook = book(id = 1L, teacherCoveredTopics = "A".repeat(1200))
        val cloudBook = book(id = 1L, teacherCoveredTopics = "B".repeat(1200))

        val result = CloudMergeHelper.mergeBooks(listOf(localBook), listOf(cloudBook))
        val restored = result.booksToRestoreLocally.single()
        assertTrue(restored.teacherCoveredTopics.length <= 2000)
    }

    @Test
    fun mergeTasks_mergesProgressWithOrAndMaxAndFiltersInvalidBooks() {
        val localOnly = task(id = 10L, bookId = 1L)
        val cloudOnly = task(id = 20L, bookId = 2L)
        val orphanCloud = task(id = 99L, bookId = 999L)
        val sharedLocal = task(
            id = 30L,
            bookId = 1L,
            isCompleted = false,
            examPassed = true,
            lastExamScorePercent = 82,
            teacherCovered = false,
            aiExplanation = null
        )
        val sharedCloud = task(
            id = 30L,
            bookId = 1L,
            isCompleted = true,
            examPassed = false,
            lastExamScorePercent = 65,
            teacherCovered = true,
            aiExplanation = "Clear explanation from cloud"
        )

        val result = CloudMergeHelper.mergeTasks(
            localTasks = listOf(localOnly, sharedLocal),
            cloudTasks = listOf(cloudOnly, orphanCloud, sharedCloud),
            validBookIds = setOf(1L, 2L)
        )

        assertEquals(setOf(20L, 30L), result.tasksToRestoreLocally.map { it.id }.toSet())
        assertEquals(setOf(10L, 30L), result.tasksToUploadToCloud.map { it.id }.toSet())

        val mergedLocal = result.tasksToRestoreLocally.first { it.id == 30L }
        assertTrue(mergedLocal.isCompleted)
        assertTrue(mergedLocal.examPassed)
        assertEquals(82, mergedLocal.lastExamScorePercent)
        assertTrue(mergedLocal.teacherCovered)
        assertEquals("Clear explanation from cloud", mergedLocal.aiExplanation)

        val mergedCloud = result.tasksToUploadToCloud.first { it.id == 30L }
        assertTrue(mergedCloud.isCompleted)
        assertTrue(mergedCloud.examPassed)
        assertEquals(82, mergedCloud.lastExamScorePercent)
        assertTrue(mergedCloud.teacherCovered)
        assertNotNull(mergedCloud.aiExplanation)
    }

    @Test
    fun mergeCoachMessages_keepsBothSidesAndSkipsBlankLocalUploads() {
        val local = listOf(
            CoachMessageEntity(id = 1L, role = "user", content = "Hello"),
            CoachMessageEntity(id = 2L, role = "user", content = "   ")
        )
        val cloud = listOf(
            CoachMessageEntity(id = 3L, role = "model", content = "Hi there!")
        )

        val result = CloudMergeHelper.mergeCoachMessages(local, cloud)
        assertEquals(listOf(3L), result.toRestoreLocally.map { it.id })
        assertEquals(listOf(1L), result.toUploadToCloud.map { it.id })
    }

    @Test
    fun mergeFlashcards_syncsDisjointAndPicksNewerLastShownAt() {
        val local = listOf(
            FlashcardEntity(id = 1L, frontQuestion = "Q1", backAnswer = "A1", lastShownAtMs = 100L),
            FlashcardEntity(id = 2L, frontQuestion = "Q2", backAnswer = "A2", lastShownAtMs = 500L),
            FlashcardEntity(id = 3L, frontQuestion = "Q3", backAnswer = "A3", lastShownAtMs = 200L)
        )
        val cloud = listOf(
            FlashcardEntity(id = 2L, frontQuestion = "Q2", backAnswer = "A2", lastShownAtMs = 900L),
            FlashcardEntity(id = 3L, frontQuestion = "Q3", backAnswer = "A3", lastShownAtMs = 100L),
            FlashcardEntity(id = 4L, frontQuestion = "Q4", backAnswer = "A4", lastShownAtMs = 300L)
        )

        val result = CloudMergeHelper.mergeFlashcards(local, cloud)
        assertEquals(setOf(2L, 4L), result.toRestoreLocally.map { it.id }.toSet())
        assertEquals(setOf(1L, 3L), result.toUploadToCloud.map { it.id }.toSet())
        assertEquals(900L, result.toRestoreLocally.first { it.id == 2L }.lastShownAtMs)
    }
}
