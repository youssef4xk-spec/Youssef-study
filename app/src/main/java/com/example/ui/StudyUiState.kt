package com.example.ui

import android.graphics.Bitmap
import com.example.data.local.CoachMessageEntity
import com.example.data.local.ReminderSettings
import com.example.data.local.StudentRoutineProfile
import com.example.data.local.StudyBookEntity
import com.example.data.local.StudyPlanMetaEntity
import com.example.data.local.StudyTaskEntity
import com.example.data.local.TeacherLesson
import com.example.data.local.defaultTodayStartMillis
import com.example.data.pdf.SelectedPdfPayload

enum class StudyLanguage(val label: String) {
    AUTO("Auto"),
    ARABIC("العربية"),
    ENGLISH("English")
}

fun String.containsArabic(): Boolean = any { ch ->
    ch in '\u0600'..'\u06FF' || ch in '\u0750'..'\u077F' || ch in '\u08A0'..'\u08FF'
}

enum class AppTab(val label: String) {
    HOME("Home"),
    YEAR("Year"),
    BOOKS("Books"),
    COACH("Coach")
}

enum class TaskFilter(val label: String) {
    ALL("All"),
    TERM_1("Term 1"),
    TERM_2("Term 2"),
    TERM_3("Term 3"),
    TERM_4("Term 4"),
    REVIEW("Review"),
    DONE("Done")
}

enum class YearViewMode(val label: String) {
    CALENDAR("Calendar"),
    ROADMAP("Roadmap")
}

data class WebSourceLink(
    val title: String,
    val url: String
)

sealed interface TeacherParseState {
    data object Idle : TeacherParseState
    data object Loading : TeacherParseState
    data class Error(val message: String) : TeacherParseState
}

// --- Interactive Exam Models ---
enum class ExamQuestionType { MCQ, TRUE_FALSE, ESSAY }

data class ExamQuestion(
    val id: Int,
    val type: ExamQuestionType,
    val prompt: String,
    val options: List<String> = emptyList(),
    val correctOptionIndex: Int = -1,
    val rubricOrModelAnswer: String = "",
    val explanation: String = "",
    val maxPoints: Int = 2
)

data class EssayGradeResult(
    val questionId: Int,
    val score: Int,
    val maxPoints: Int,
    val feedback: String,
    val modelAnswer: String
)

data class InteractiveExam(
    val title: String,
    val subject: String,
    val isRtl: Boolean,
    val questions: List<ExamQuestion>,
    val userAnswersMcq: Map<Int, Int> = emptyMap(),
    val userEssayAnswers: Map<Int, String> = emptyMap(),
    val isSubmitted: Boolean = false,
    val isGrading: Boolean = false,
    val essayGrades: Map<Int, EssayGradeResult> = emptyMap(),
    val gradingError: String? = null,
    val gatedTaskId: Long? = null,
    val passThresholdPercent: Int = 70
) {
    val totalMaxPoints: Int get() = questions.sumOf { it.maxPoints }
    val earnedPoints: Int
        get() = questions.sumOf { q ->
            when (q.type) {
                ExamQuestionType.MCQ, ExamQuestionType.TRUE_FALSE -> {
                    if (userAnswersMcq[q.id] == q.correctOptionIndex) q.maxPoints else 0
                }
                ExamQuestionType.ESSAY -> essayGrades[q.id]?.score ?: 0
            }
        }
    val scorePercent: Float
        get() = if (totalMaxPoints <= 0) 0f else earnedPoints.toFloat() / totalMaxPoints.toFloat()
    val isPassed: Boolean
        get() = isSubmitted && !isGrading && gradingError == null && (scorePercent * 100f) >= passThresholdPercent
}

// --- AI Narrated Storyboard Video Lesson Models ---
data class LessonSlideScene(
    val sceneNumber: Int,
    val heading: String,
    val keyPoint: String,
    val narration: String,
    val durationSeconds: Int
)

data class NarratedLesson(
    val title: String,
    val isRtl: Boolean,
    val scenes: List<LessonSlideScene>
)

sealed interface PdfIngestionState {
    data object Idle : PdfIngestionState
    data class ReadingFile(val status: String) : PdfIngestionState
    data class Generating(val status: String, val isMerge: Boolean) : PdfIngestionState
    data class Success(val message: String, val addedTasksCount: Int, val isMerge: Boolean) : PdfIngestionState
    data class Error(val message: String) : PdfIngestionState
}

sealed interface ExplanationState {
    data object Idle : ExplanationState
    data object Loading : ExplanationState
    data class Streaming(val text: String) : ExplanationState
    data class Success(val text: String) : ExplanationState
    data class Error(val message: String) : ExplanationState
}

sealed interface VisualPhotoState {
    data object Idle : VisualPhotoState
    data object Loading : VisualPhotoState
    data class Success(val bitmap: Bitmap) : VisualPhotoState
    data class Error(val message: String) : VisualPhotoState
}

sealed interface LessonPlayerState {
    data object Idle : LessonPlayerState
    data object Loading : LessonPlayerState
    data class Ready(val lesson: NarratedLesson) : LessonPlayerState
    data class Error(val message: String) : LessonPlayerState
}

sealed interface ExamSheetState {
    data object Hidden : ExamSheetState
    data class Loading(val status: String) : ExamSheetState
    data class Active(val exam: InteractiveExam) : ExamSheetState
    data class Error(val message: String) : ExamSheetState
}

sealed interface CoachReplyState {
    data object Idle : CoachReplyState
    data object Loading : CoachReplyState
    data class Streaming(val text: String) : CoachReplyState
    data class Error(val message: String) : CoachReplyState
}

data class FocusTimerState(
    val selectedMinutes: Int = 25,
    val remainingSeconds: Int = 25 * 60,
    val isRunning: Boolean = false,
    val endElapsedRealtimeMs: Long = 0L,
    val remainingMsWhenPaused: Long = 25L * 60L * 1000L
)

data class StudyUiState(
    val activeTab: AppTab = AppTab.HOME,
    val preferredLanguage: StudyLanguage = StudyLanguage.AUTO,
    val planMeta: StudyPlanMetaEntity? = null,
    val books: List<StudyBookEntity> = emptyList(),
    val tasks: List<StudyTaskEntity> = emptyList(),
    val coachMessages: List<CoachMessageEntity> = emptyList(),
    val activeFilter: TaskFilter = TaskFilter.ALL,
    val yearViewMode: YearViewMode = YearViewMode.CALENDAR,
    val selectedCalendarDayMillis: Long = defaultTodayStartMillis(),
    val teacherLessons: List<TeacherLesson> = emptyList(),
    val reminderSettings: ReminderSettings = ReminderSettings(),
    val studentProfile: StudentRoutineProfile = StudentRoutineProfile(),
    val showTeacherScheduleSheet: Boolean = false,
    val teacherParseState: TeacherParseState = TeacherParseState.Idle,
    val showAddPdfSheet: Boolean = false,
    val selectedPdfs: List<SelectedPdfPayload> = emptyList(),
    val pdfIngestionState: PdfIngestionState = PdfIngestionState.Idle,
    val selectedTask: StudyTaskEntity? = null,
    val explanationState: ExplanationState = ExplanationState.Idle,
    val visualPhotoState: VisualPhotoState = VisualPhotoState.Idle,
    val cachedVisualPhotos: Map<Long, Bitmap> = emptyMap(),
    val lessonPlayerState: LessonPlayerState = LessonPlayerState.Idle,
    val cachedLessons: Map<Long, NarratedLesson> = emptyMap(),
    val examSheetState: ExamSheetState = ExamSheetState.Hidden,
    val coachReplyState: CoachReplyState = CoachReplyState.Idle,
    val coachWebSearchEnabled: Boolean = true,
    val coachCanEditPlan: Boolean = true,
    val coachPendingImage: Bitmap? = null,
    val coachPendingPdf: SelectedPdfPayload? = null,
    val activeCoachSessionId: String = "default",
    val coachSourcesByMessage: Map<Long, List<WebSourceLink>> = emptyMap(),
    val coachNotesByMessage: Map<Long, String> = emptyMap(),
    val coachPhotosByMessage: Map<Long, Bitmap> = emptyMap(),
    val coachWebImagesByMessage: Map<Long, List<String>> = emptyMap(),
    val coachPlanEditsByMessage: Map<Long, List<String>> = emptyMap(),
    val coachPlanDiffsByMessage: Map<Long, com.example.data.ai.PlanEditDiff> = emptyMap(),
    val activePlanDiff: com.example.data.ai.PlanEditDiff? = null,
    val undoableCoachEditMessageId: Long? = null,
    val coachImageGenState: VisualPhotoState = VisualPhotoState.Idle,
    val flashcards: List<com.example.data.local.FlashcardEntity> = emptyList(),
    val showFlashcardsSheet: Boolean = false,
    val flashcardsGenerating: Boolean = false,
    val flashcardsError: String? = null,
    val focusTimer: FocusTimerState = FocusTimerState(),
    val studiedSecondsToday: Int = 0,
    val pdfMergeInProgress: Boolean = false,
    val mergedPdfResult: com.example.data.pdf.MergedPdfResult? = null,
    val statusBanner: String? = null
) {
    val hasPlan: Boolean get() = books.isNotEmpty()
    val totalSelectedPdfBytes: Long get() = selectedPdfs.sumOf { it.fileSizeBytes }
    val totalSelectedPdfPages: Int get() = selectedPdfs.sumOf { it.pageCount }
    val hasOversizedPdf: Boolean get() = selectedPdfs.any { it.isTooLargeForInline }
    val hasInvalidPdf: Boolean get() = selectedPdfs.any { it.validationError != null || it.pdfBytes == null || it.pdfBytes.isEmpty() }
    val existingSubjects: List<String>
        get() = books.map { it.subject.trim() }.filter { it.isNotEmpty() }.distinct()
    val completedCount: Int get() = tasks.count { it.isCompleted }
    val totalMinutes: Int get() = tasks.sumOf { it.estimatedMinutes }
    val completedMinutes: Int get() = tasks.filter { it.isCompleted }.sumOf { it.estimatedMinutes }
    val overallProgress: Float
        get() = if (tasks.isEmpty()) 0f else completedCount.toFloat() / tasks.size.toFloat()
    val currentWeek: Int
        get() = tasks.firstOrNull { !it.isCompleted }?.weekNumber
            ?: tasks.lastOrNull()?.weekNumber
            ?: 1
    val filteredTasks: List<StudyTaskEntity>
        get() = when (activeFilter) {
            TaskFilter.ALL -> tasks
            TaskFilter.TERM_1 -> tasks.filter { it.term == "TERM_1" }
            TaskFilter.TERM_2 -> tasks.filter { it.term == "TERM_2" }
            TaskFilter.TERM_3 -> tasks.filter { it.term == "TERM_3" }
            TaskFilter.TERM_4 -> tasks.filter { it.term == "TERM_4" }
            TaskFilter.REVIEW -> tasks.filter { it.term == "REVIEW" }
            TaskFilter.DONE -> tasks.filter { it.isCompleted }
        }
}
