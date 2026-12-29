package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        StudyPlanMetaEntity::class,
        StudyBookEntity::class,
        StudyTaskEntity::class,
        CoachMessageEntity::class,
        FlashcardEntity::class
    ],
    version = 3,
    exportSchema = false
)
abstract class StudyDatabase : RoomDatabase() {
    abstract fun studyDao(): StudyDao

    companion object {
        @Volatile
        private var INSTANCE: StudyDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE study_books ADD COLUMN localFilePath TEXT")
                db.execSQL("ALTER TABLE coach_messages ADD COLUMN planDiffJson TEXT")
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE study_books ADD COLUMN assignedTerm TEXT NOT NULL DEFAULT 'ALL'")
                db.execSQL("ALTER TABLE study_books ADD COLUMN teacherCoveredTopics TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE study_tasks ADD COLUMN examPassed INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE study_tasks ADD COLUMN lastExamScorePercent INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE study_tasks ADD COLUMN teacherCovered INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE coach_messages ADD COLUMN sessionId TEXT NOT NULL DEFAULT 'default'")
                db.execSQL("ALTER TABLE coach_messages ADD COLUMN attachmentName TEXT")
                db.execSQL("ALTER TABLE coach_messages ADD COLUMN imageUrlsJson TEXT")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_coach_messages_sessionId ON coach_messages(sessionId)")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS flashcards (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        bookId INTEGER NOT NULL,
                        subject TEXT NOT NULL,
                        chapterName TEXT NOT NULL,
                        frontQuestion TEXT NOT NULL,
                        backAnswer TEXT NOT NULL,
                        createdAtMs INTEGER NOT NULL,
                        lastShownAtMs INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        fun getInstance(context: Context): StudyDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    StudyDatabase::class.java,
                    "youssef_study.db"
                ).addMigrations(MIGRATION_1_2, MIGRATION_2_3).build().also { INSTANCE = it }
            }
        }
    }
}
