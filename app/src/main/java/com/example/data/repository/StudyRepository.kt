package com.example.data.repository

import com.example.data.local.CoachMessageEntity
import com.example.data.local.FlashcardEntity
import com.example.data.local.StudyBookEntity
import com.example.data.local.StudyDao
import com.example.data.local.StudyPlanMetaEntity
import com.example.data.local.StudyTaskEntity
import kotlinx.coroutines.flow.Flow

class StudyRepository(private val dao: StudyDao) {
    val planMeta: Flow<StudyPlanMetaEntity?> = dao.observePlanMeta()
    val books: Flow<List<StudyBookEntity>> = dao.observeBooks()
    val tasks: Flow<List<StudyTaskEntity>> = dao.observeAllTasks()
    val coachMessages: Flow<List<CoachMessageEntity>> = dao.observeCoachMessages()
    val flashcards: Flow<List<FlashcardEntity>> = dao.observeFlashcards()

    suspend fun getBooksSnapshot(): List<StudyBookEntity> = dao.getBooksSnapshot()
    suspend fun getTasksSnapshot(): List<StudyTaskEntity> = dao.getAllTasksSnapshot()
    suspend fun getPlanMetaSnapshot(): StudyPlanMetaEntity? = dao.getPlanMetaSnapshot()
    suspend fun getCoachMessagesSnapshot(): List<CoachMessageEntity> = dao.getCoachMessagesSnapshot()
    suspend fun getFlashcardsSnapshot(): List<FlashcardEntity> = dao.getFlashcardsSnapshot()

    suspend fun upsertPlanMeta(meta: StudyPlanMetaEntity) {
        dao.upsertPlanMeta(meta)
    }

    suspend fun insertTask(task: StudyTaskEntity): Long = dao.insertTask(task)

    suspend fun updateTask(task: StudyTaskEntity) {
        dao.updateTask(task)
    }

    suspend fun restoreBooksAndTasks(
        meta: StudyPlanMetaEntity?,
        books: List<StudyBookEntity>,
        tasks: List<StudyTaskEntity>
    ) {
        if (meta != null) {
            dao.upsertPlanMeta(meta)
        }
        if (books.isNotEmpty()) {
            val existingPaths = dao.getBooksSnapshot().associate { it.id to it.localFilePath }
            val mergedBooks = books.map { b ->
                if (b.localFilePath.isNullOrBlank()) b.copy(localFilePath = existingPaths[b.id]) else b
            }
            dao.insertBooks(mergedBooks)
        }
        val validBookIds = dao.getBooksSnapshot().map { it.id }.toSet()
        val safeTasks = tasks.filter { it.bookId in validBookIds }
        if (safeTasks.isNotEmpty()) {
            dao.insertTasks(safeTasks)
        }
    }

    suspend fun restoreCoachMessages(messages: List<CoachMessageEntity>) {
        if (messages.isNotEmpty()) {
            dao.insertCoachMessages(messages)
        }
    }

    suspend fun restoreFlashcards(cards: List<FlashcardEntity>) {
        if (cards.isNotEmpty()) {
            dao.insertFlashcards(cards)
        }
    }

    suspend fun clearAllUserLocalData() {
        dao.clearTasks()
        dao.clearBooks()
        dao.clearPlanMeta()
        dao.clearCoachMessages()
        dao.clearFlashcards()
    }

    suspend fun restorePlanSnapshot(
        meta: StudyPlanMetaEntity?,
        tasks: List<StudyTaskEntity>
    ) {
        val validBookIds = dao.getBooksSnapshot().map { it.id }.toSet()
        dao.clearTasks()
        val safeTasks = tasks.filter { it.bookId in validBookIds }
        if (safeTasks.isNotEmpty()) {
            dao.insertTasks(safeTasks)
        }
        if (meta != null) {
            dao.upsertPlanMeta(meta)
        }
    }

    suspend fun saveGeneratedPlan(
        meta: StudyPlanMetaEntity,
        book: StudyBookEntity,
        tasks: List<StudyTaskEntity>
    ): Long {
        dao.upsertPlanMeta(meta)
        val bookId = dao.insertBook(book)
        val linkedTasks = tasks.map { it.copy(bookId = bookId) }
        dao.insertTasks(linkedTasks)
        return bookId
    }

    suspend fun toggleTask(taskId: Long, completed: Boolean) {
        dao.updateTaskCompletion(taskId, completed)
    }

    suspend fun setTaskTeacherCovered(taskId: Long, covered: Boolean) {
        dao.updateTaskTeacherCovered(taskId, covered)
    }

    suspend fun setChapterTeacherCovered(bookId: Long, chapterName: String, covered: Boolean) {
        dao.updateChapterTeacherCovered(bookId, chapterName, covered)
    }

    suspend fun setBookAllChaptersTeacherCovered(bookId: Long, covered: Boolean) {
        dao.updateBookAllChaptersTeacherCovered(bookId, covered)
    }

    suspend fun updateBookTeacherCoveredTopics(bookId: Long, topics: String) {
        dao.updateBookTeacherCoveredTopics(bookId, topics.take(2000))
    }

    suspend fun updateTasks(tasks: List<StudyTaskEntity>) {
        if (tasks.isNotEmpty()) {
            dao.insertTasks(tasks)
        }
    }

    suspend fun updateTaskExamResult(taskId: Long, completed: Boolean, examPassed: Boolean, scorePercent: Int) {
        dao.updateTaskExamResult(taskId, completed, examPassed, scorePercent.coerceIn(0, 100))
    }

    suspend fun saveTaskExplanation(taskId: Long, explanation: String) {
        dao.updateTaskExplanation(taskId, explanation)
    }

    suspend fun insertBook(book: StudyBookEntity): Long = dao.insertBook(book)

    suspend fun updateBookLocalFilePath(bookId: Long, path: String?) {
        dao.updateBookLocalFilePath(bookId, path)
    }

    suspend fun deleteBook(bookId: Long) {
        dao.deleteBookById(bookId)
        val remaining = dao.getBooksSnapshot()
        if (remaining.isEmpty()) {
            dao.clearPlanMeta()
        }
    }

    suspend fun deleteTask(taskId: Long) {
        dao.deleteTaskById(taskId)
    }

    suspend fun clearAllStudyData() {
        dao.clearTasks()
        dao.clearBooks()
        dao.clearPlanMeta()
    }

    suspend fun addCoachMessage(
        role: String,
        content: String,
        planDiffJson: String? = null,
        sessionId: String = "default",
        attachmentName: String? = null,
        imageUrlsJson: String? = null
    ): Long {
        return dao.insertCoachMessage(
            CoachMessageEntity(
                role = role,
                content = content,
                planDiffJson = planDiffJson,
                sessionId = sessionId.ifBlank { "default" },
                attachmentName = attachmentName,
                imageUrlsJson = imageUrlsJson
            )
        )
    }

    suspend fun clearCoachSession(sessionId: String) {
        dao.clearCoachSession(sessionId.ifBlank { "default" })
    }

    suspend fun clearCoachMessages() {
        dao.clearCoachMessages()
    }

    suspend fun insertFlashcards(cards: List<FlashcardEntity>) {
        if (cards.isNotEmpty()) {
            dao.insertFlashcards(cards)
        }
    }

    suspend fun markFlashcardShown(cardId: Long, shownAtMs: Long = System.currentTimeMillis()) {
        dao.markFlashcardShown(cardId, shownAtMs)
    }

    suspend fun deleteFlashcard(cardId: Long) {
        dao.deleteFlashcardById(cardId)
    }

    suspend fun clearFlashcards() {
        dao.clearFlashcards()
    }
}
