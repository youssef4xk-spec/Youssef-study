package com.example.ui

import com.example.data.local.CoachMessageEntity
import com.example.data.local.StudyBookEntity
import com.example.data.local.StudyPlanMetaEntity
import com.example.data.local.StudyTaskEntity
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
    REVIEW("Review"),
    DONE("Done")
}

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

sealed interface QuizState {
    data object Idle : QuizState
    data object Loading : QuizState
    data class Streaming(val text: String) : QuizState
    data class Success(val text: String) : QuizState
    data class Error(val message: String) : QuizState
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
    val isRunning: Boolean = false
)

data class StudyUiState(
    val activeTab: AppTab = AppTab.HOME,
    val preferredLanguage: StudyLanguage = StudyLanguage.AUTO,
    val planMeta: StudyPlanMetaEntity? = null,
    val books: List<StudyBookEntity> = emptyList(),
    val tasks: List<StudyTaskEntity> = emptyList(),
    val coachMessages: List<CoachMessageEntity> = emptyList(),
    val activeFilter: TaskFilter = TaskFilter.ALL,
    val showAddPdfSheet: Boolean = false,
    val selectedPdf: SelectedPdfPayload? = null,
    val pdfIngestionState: PdfIngestionState = PdfIngestionState.Idle,
    val selectedTask: StudyTaskEntity? = null,
    val explanationState: ExplanationState = ExplanationState.Idle,
    val quizState: QuizState = QuizState.Idle,
    val cachedQuizzes: Map<Long, String> = emptyMap(),
    val coachReplyState: CoachReplyState = CoachReplyState.Idle,
    val focusTimer: FocusTimerState = FocusTimerState(),
    val statusBanner: String? = null
) {
    val hasPlan: Boolean get() = books.isNotEmpty()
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
            TaskFilter.REVIEW -> tasks.filter { it.term == "REVIEW" }
            TaskFilter.DONE -> tasks.filter { it.isCompleted }
        }
}
