package com.example.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "plan_meta")
data class StudyPlanMetaEntity(
    @PrimaryKey val id: Int = 1,
    val yearTitle: String,
    val strategySummary: String,
    val totalWeeks: Int,
    val targetHoursPerWeek: Int,
    val lastUpdatedMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "study_books")
data class StudyBookEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val subject: String,
    val fileName: String,
    val fileSizeBytes: Long,
    val pageCount: Int,
    val summary: String,
    val chapterCount: Int,
    val accentKey: String,
    val addedAtMs: Long = System.currentTimeMillis(),
    val localFilePath: String? = null,
    val assignedTerm: String = "ALL", // ALL, TERM_1, TERM_2, TERM_3, TERM_4
    val teacherCoveredTopics: String = ""
)

@Entity(
    tableName = "study_tasks",
    foreignKeys = [
        ForeignKey(
            entity = StudyBookEntity::class,
            parentColumns = ["id"],
            childColumns = ["bookId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["bookId"]), Index(value = ["weekNumber"])]
)
data class StudyTaskEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bookId: Long,
    val bookTitle: String,
    val subject: String,
    val accentKey: String,
    val title: String,
    val chapterName: String,
    val description: String,
    val term: String, // TERM_1, TERM_2, TERM_3, TERM_4, REVIEW
    val weekNumber: Int,
    val estimatedMinutes: Int,
    val taskType: String, // LEARN, PRACTICE, REVIEW, MILESTONE
    val priority: String, // CORE, HIGH, REVIEW
    val isCompleted: Boolean = false,
    val aiExplanation: String? = null,
    val examPassed: Boolean = false,
    val lastExamScorePercent: Int = 0,
    val teacherCovered: Boolean = false
)

@Entity(
    tableName = "coach_messages",
    indices = [Index(value = ["sessionId"])]
)
data class CoachMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val role: String, // user, model
    val content: String,
    val timestampMs: Long = System.currentTimeMillis(),
    val planDiffJson: String? = null,
    val sessionId: String = "default",
    val attachmentName: String? = null,
    val imageUrlsJson: String? = null
)

@Entity(tableName = "flashcards")
data class FlashcardEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bookId: Long = 0,
    val subject: String = "",
    val chapterName: String = "",
    val frontQuestion: String,
    val backAnswer: String,
    val createdAtMs: Long = System.currentTimeMillis(),
    val lastShownAtMs: Long = 0L
)
