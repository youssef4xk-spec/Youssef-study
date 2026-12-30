package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface StudyDao {
    @Query("SELECT * FROM plan_meta WHERE id = 1")
    fun observePlanMeta(): Flow<StudyPlanMetaEntity?>

    @Query("SELECT * FROM plan_meta WHERE id = 1")
    suspend fun getPlanMetaSnapshot(): StudyPlanMetaEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPlanMeta(meta: StudyPlanMetaEntity)

    @Query("SELECT * FROM study_books ORDER BY addedAtMs DESC")
    fun observeBooks(): Flow<List<StudyBookEntity>>

    @Query("SELECT * FROM study_books ORDER BY addedAtMs ASC")
    suspend fun getBooksSnapshot(): List<StudyBookEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBook(book: StudyBookEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBooks(books: List<StudyBookEntity>)

    @Query("DELETE FROM study_books WHERE id = :bookId")
    suspend fun deleteBookById(bookId: Long)

    @Query("UPDATE study_books SET localFilePath = :path WHERE id = :bookId")
    suspend fun updateBookLocalFilePath(bookId: Long, path: String?)

    @Query("UPDATE study_books SET teacherCoveredTopics = :topics WHERE id = :bookId")
    suspend fun updateBookTeacherCoveredTopics(bookId: Long, topics: String)

    @Query("SELECT * FROM study_tasks ORDER BY weekNumber ASC, id ASC")
    fun observeAllTasks(): Flow<List<StudyTaskEntity>>

    @Query("SELECT * FROM study_tasks ORDER BY weekNumber ASC, id ASC")
    suspend fun getAllTasksSnapshot(): List<StudyTaskEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTask(task: StudyTaskEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTasks(tasks: List<StudyTaskEntity>)

    @Update
    suspend fun updateTask(task: StudyTaskEntity)

    @Query("UPDATE study_tasks SET isCompleted = :completed WHERE id = :taskId")
    suspend fun updateTaskCompletion(taskId: Long, completed: Boolean)

    @Query("UPDATE study_tasks SET teacherCovered = :covered WHERE id = :taskId")
    suspend fun updateTaskTeacherCovered(taskId: Long, covered: Boolean)

    @Query("UPDATE study_tasks SET teacherCovered = :covered WHERE bookId = :bookId AND TRIM(chapterName) = TRIM(:chapterName)")
    suspend fun updateChapterTeacherCovered(bookId: Long, chapterName: String, covered: Boolean)

    @Query("UPDATE study_tasks SET teacherCovered = :covered WHERE bookId = :bookId")
    suspend fun updateBookAllChaptersTeacherCovered(bookId: Long, covered: Boolean)

    @Query("UPDATE study_tasks SET isCompleted = :completed, examPassed = :examPassed, lastExamScorePercent = :scorePercent WHERE id = :taskId")
    suspend fun updateTaskExamResult(taskId: Long, completed: Boolean, examPassed: Boolean, scorePercent: Int)

    @Query("UPDATE study_tasks SET aiExplanation = :explanation WHERE id = :taskId")
    suspend fun updateTaskExplanation(taskId: Long, explanation: String)

    @Query("DELETE FROM study_tasks WHERE id = :taskId")
    suspend fun deleteTaskById(taskId: Long)

    @Query("DELETE FROM plan_meta")
    suspend fun clearPlanMeta()

    @Query("DELETE FROM study_books")
    suspend fun clearBooks()

    @Query("DELETE FROM study_tasks")
    suspend fun clearTasks()

    @Query("SELECT * FROM coach_messages ORDER BY timestampMs ASC, id ASC")
    fun observeCoachMessages(): Flow<List<CoachMessageEntity>>

    @Query("SELECT * FROM coach_messages ORDER BY timestampMs ASC, id ASC")
    suspend fun getCoachMessagesSnapshot(): List<CoachMessageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCoachMessage(message: CoachMessageEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCoachMessages(messages: List<CoachMessageEntity>)

    @Query("DELETE FROM coach_messages WHERE sessionId = :sessionId")
    suspend fun clearCoachSession(sessionId: String)

    @Query("DELETE FROM coach_messages")
    suspend fun clearCoachMessages()

    @Query("SELECT * FROM flashcards ORDER BY lastShownAtMs ASC, createdAtMs DESC")
    fun observeFlashcards(): Flow<List<FlashcardEntity>>

    @Query("SELECT * FROM flashcards ORDER BY lastShownAtMs ASC, createdAtMs ASC")
    suspend fun getFlashcardsSnapshot(): List<FlashcardEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFlashcards(cards: List<FlashcardEntity>)

    @Query("UPDATE flashcards SET lastShownAtMs = :shownAtMs WHERE id = :cardId")
    suspend fun markFlashcardShown(cardId: Long, shownAtMs: Long)

    @Query("DELETE FROM flashcards WHERE id = :cardId")
    suspend fun deleteFlashcardById(cardId: Long)

    @Query("DELETE FROM flashcards")
    suspend fun clearFlashcards()
}
