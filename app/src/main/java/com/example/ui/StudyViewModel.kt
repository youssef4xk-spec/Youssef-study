package com.example.ui

import android.app.Application
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ai.StudyAiService
import com.example.data.local.StudyBookEntity
import com.example.data.local.StudyDatabase
import com.example.data.local.StudyPlanMetaEntity
import com.example.data.local.StudyTaskEntity
import com.example.data.pdf.PdfHelper
import com.example.data.repository.StudyRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import com.google.firebase.FirebaseApp

private const val TAG = "StudyViewModel"

class StudyViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = StudyRepository(StudyDatabase.getInstance(application).studyDao())
    private val aiService = StudyAiService()

    private val _uiState = MutableStateFlow(StudyUiState())
    val uiState: StateFlow<StudyUiState> = _uiState.asStateFlow()

    private var timerJob: Job? = null

    init {
        viewModelScope.launch {
            repository.planMeta.collect { meta ->
                _uiState.update { it.copy(planMeta = meta) }
            }
        }
        viewModelScope.launch {
            repository.books.collect { books ->
                _uiState.update { it.copy(books = books) }
            }
        }
        viewModelScope.launch {
            repository.tasks.collect { tasks ->
                _uiState.update { current ->
                    val refreshedSelected = current.selectedTask?.let { sel ->
                        tasks.find { it.id == sel.id }
                    }
                    current.copy(tasks = tasks, selectedTask = refreshedSelected)
                }
            }
        }
        viewModelScope.launch {
            repository.coachMessages.collect { messages ->
                _uiState.update { it.copy(coachMessages = messages) }
            }
        }
    }

    fun selectTab(tab: AppTab) {
        _uiState.update { it.copy(activeTab = tab) }
    }

    fun selectFilter(filter: TaskFilter) {
        _uiState.update { it.copy(activeFilter = filter) }
    }

    fun setPreferredLanguage(language: StudyLanguage) {
        _uiState.update { it.copy(preferredLanguage = language) }
    }

    fun openAddPdfSheet() {
        _uiState.update {
            it.copy(
                showAddPdfSheet = true,
                pdfIngestionState = PdfIngestionState.Idle
            )
        }
    }

    fun dismissAddPdfSheet() {
        _uiState.update {
            it.copy(
                showAddPdfSheet = false,
                pdfIngestionState = PdfIngestionState.Idle
            )
        }
    }

    fun clearSelectedPdf() {
        _uiState.update {
            it.copy(
                selectedPdf = null,
                pdfIngestionState = PdfIngestionState.Idle
            )
        }
    }

    fun dismissStatusBanner() {
        _uiState.update { it.copy(statusBanner = null) }
    }

    fun onPdfPicked(uri: Uri) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    pdfIngestionState = PdfIngestionState.ReadingFile("Inspecting PDF pages & size...")
                )
            }
            try {
                val payload = PdfHelper.readPdf(getApplication(), uri)
                if (payload.isTooLargeForInline) {
                    _uiState.update {
                        it.copy(
                            selectedPdf = payload,
                            pdfIngestionState = PdfIngestionState.Error(
                                "This PDF is larger than 18 MB (${PdfHelper.formatFileSize(payload.fileSizeBytes)}). Please choose a compressed PDF or individual textbook volume."
                            )
                        )
                    }
                } else {
                    _uiState.update {
                        it.copy(
                            selectedPdf = payload,
                            pdfIngestionState = PdfIngestionState.Idle
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed reading PDF URI", e)
                _uiState.update {
                    it.copy(
                        pdfIngestionState = PdfIngestionState.Error(
                            e.localizedMessage ?: "Unable to read the selected PDF file."
                        )
                    )
                }
            }
        }
    }

    fun generateOrMergeFromPdf(
        subjectHint: String,
        goalNote: String,
        totalWeeks: Int,
        hoursPerWeek: Int
    ) {
        val pdf = _uiState.value.selectedPdf
        if (pdf == null || pdf.isTooLargeForInline) {
            _uiState.update {
                it.copy(pdfIngestionState = PdfIngestionState.Error("Please select a valid PDF under 18 MB first."))
            }
            return
        }

        val currentBooks = _uiState.value.books
        val isMerge = currentBooks.isNotEmpty()
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    pdfIngestionState = PdfIngestionState.Generating(
                        status = if (isMerge) "Reading new PDF & checking existing weeks..."
                        else "Reading PDF chapters & building your year...",
                        isMerge = isMerge
                    )
                )
            }
            try {
                ensureFirebaseReady()
                val existingMeta = _uiState.value.planMeta
                val existingTasks = repository.getTasksSnapshot()
                val generated = aiService.generateOrMergePlan(
                    pdf = pdf,
                    subjectHint = subjectHint,
                    goalNote = goalNote,
                    totalWeeks = totalWeeks,
                    hoursPerWeek = hoursPerWeek,
                    language = _uiState.value.preferredLanguage,
                    existingMeta = existingMeta,
                    existingBooks = currentBooks,
                    existingTasks = existingTasks,
                    onProgressText = { progressMsg ->
                        _uiState.update {
                            it.copy(
                                pdfIngestionState = PdfIngestionState.Generating(
                                    status = progressMsg,
                                    isMerge = isMerge
                                )
                            )
                        }
                    }
                )

                val meta = StudyPlanMetaEntity(
                    id = 1,
                    yearTitle = generated.yearTitle,
                    strategySummary = generated.strategySummary,
                    totalWeeks = totalWeeks.coerceIn(12, 52),
                    targetHoursPerWeek = generated.targetHoursPerWeek
                )
                val book = StudyBookEntity(
                    title = generated.bookTitle,
                    subject = generated.subject,
                    fileName = pdf.fileName,
                    fileSizeBytes = pdf.fileSizeBytes,
                    pageCount = pdf.pageCount,
                    summary = generated.bookSummary,
                    chapterCount = generated.chapterCount,
                    accentKey = generated.accentKey
                )

                repository.saveGeneratedPlan(
                    meta = meta,
                    book = book,
                    tasks = generated.tasks
                )

                _uiState.update {
                    it.copy(
                        selectedPdf = null,
                        showAddPdfSheet = false,
                        activeTab = if (isMerge) it.activeTab else AppTab.YEAR,
                        pdfIngestionState = PdfIngestionState.Success(
                            message = generated.mergeNote,
                            addedTasksCount = generated.tasks.size,
                            isMerge = isMerge
                        ),
                        statusBanner = if (isMerge) {
                            "Merged \"${generated.bookTitle}\" (+${generated.tasks.size} sessions) into your year plan."
                        } else {
                            "Created \"${generated.yearTitle}\" with ${generated.tasks.size} sessions!"
                        }
                    )
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "AI plan generation timed out", e)
                _uiState.update {
                    it.copy(
                        pdfIngestionState = PdfIngestionState.Error(
                            "AI analysis timed out. Please try again with a smaller PDF or stronger connection."
                        )
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "AI plan generation failed", e)
                _uiState.update {
                    it.copy(
                        pdfIngestionState = PdfIngestionState.Error(
                            e.localizedMessage ?: "Failed to generate study plan from PDF."
                        )
                    )
                }
            }
        }
    }

    fun toggleTask(task: StudyTaskEntity) {
        viewModelScope.launch {
            repository.toggleTask(task.id, !task.isCompleted)
        }
    }

    fun deleteBook(book: StudyBookEntity) {
        viewModelScope.launch {
            repository.deleteBook(book.id)
            _uiState.update {
                it.copy(statusBanner = "Removed \"${book.title}\" and its sessions from your plan.")
            }
        }
    }

    fun openTaskDetail(task: StudyTaskEntity) {
        val cachedQuiz = _uiState.value.cachedQuizzes[task.id]
        _uiState.update {
            it.copy(
                selectedTask = task,
                explanationState = if (!task.aiExplanation.isNullOrBlank()) {
                    ExplanationState.Success(task.aiExplanation)
                } else {
                    ExplanationState.Idle
                },
                quizState = if (!cachedQuiz.isNullOrBlank()) {
                    QuizState.Success(cachedQuiz)
                } else {
                    QuizState.Idle
                }
            )
        }
    }

    fun dismissTaskDetail() {
        _uiState.update {
            it.copy(
                selectedTask = null,
                explanationState = ExplanationState.Idle,
                quizState = QuizState.Idle
            )
        }
    }

    fun explainSelectedTask() {
        val task = _uiState.value.selectedTask ?: return
        val language = _uiState.value.preferredLanguage
        viewModelScope.launch {
            _uiState.update { it.copy(explanationState = ExplanationState.Loading) }
            try {
                ensureFirebaseReady()
                val result = aiService.explainTaskStream(task, language) { partial ->
                    _uiState.update { it.copy(explanationState = ExplanationState.Streaming(partial)) }
                }
                if (result.isNotBlank()) {
                    repository.saveTaskExplanation(task.id, result)
                    _uiState.update { it.copy(explanationState = ExplanationState.Success(result)) }
                } else {
                    _uiState.update { it.copy(explanationState = ExplanationState.Error("Empty response from AI.")) }
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Task explanation timed out", e)
                _uiState.update {
                    it.copy(explanationState = ExplanationState.Error("Explanation timed out. Please try again."))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Task explanation failed", e)
                _uiState.update {
                    it.copy(
                        explanationState = ExplanationState.Error(
                            e.localizedMessage ?: "Could not generate explanation."
                        )
                    )
                }
            }
        }
    }

    fun generateQuizForSelectedTask() {
        val task = _uiState.value.selectedTask ?: return
        val language = _uiState.value.preferredLanguage
        viewModelScope.launch {
            _uiState.update { it.copy(quizState = QuizState.Loading) }
            try {
                ensureFirebaseReady()
                val result = aiService.generateTaskQuizStream(task, language) { partial ->
                    _uiState.update { it.copy(quizState = QuizState.Streaming(partial)) }
                }
                if (result.isNotBlank()) {
                    _uiState.update { current ->
                        current.copy(
                            quizState = QuizState.Success(result),
                            cachedQuizzes = current.cachedQuizzes + (task.id to result)
                        )
                    }
                } else {
                    _uiState.update { it.copy(quizState = QuizState.Error("Empty quiz response from AI.")) }
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Task quiz timed out", e)
                _uiState.update {
                    it.copy(quizState = QuizState.Error("Quiz generation timed out. Please try again."))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Task quiz failed", e)
                _uiState.update {
                    it.copy(
                        quizState = QuizState.Error(
                            e.localizedMessage ?: "Could not generate quiz."
                        )
                    )
                }
            }
        }
    }

    fun sendCoachMessage(prompt: String) {
        val clean = prompt.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            repository.addCoachMessage("user", clean)
            _uiState.update { it.copy(coachReplyState = CoachReplyState.Loading) }
            try {
                ensureFirebaseReady()
                val state = _uiState.value
                val reply = aiService.chatCoachStream(
                    userMessage = clean,
                    language = state.preferredLanguage,
                    books = state.books,
                    tasks = state.tasks,
                    recentMessages = state.coachMessages,
                    onChunk = { partial ->
                        _uiState.update { it.copy(coachReplyState = CoachReplyState.Streaming(partial)) }
                    }
                )
                if (reply.isNotBlank()) {
                    repository.addCoachMessage("model", reply)
                    _uiState.update { it.copy(coachReplyState = CoachReplyState.Idle) }
                } else {
                    _uiState.update { it.copy(coachReplyState = CoachReplyState.Error("AI returned an empty reply.")) }
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Coach reply timed out", e)
                _uiState.update {
                    it.copy(coachReplyState = CoachReplyState.Error("Reply timed out. Please try again."))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Coach reply failed", e)
                _uiState.update {
                    it.copy(
                        coachReplyState = CoachReplyState.Error(
                            e.localizedMessage ?: "Unable to reach AI coach right now."
                        )
                    )
                }
            }
        }
    }

    fun clearCoachHistory() {
        viewModelScope.launch {
            repository.clearCoachMessages()
        }
    }

    fun setFocusMinutes(minutes: Int) {
        timerJob?.cancel()
        _uiState.update {
            it.copy(
                focusTimer = FocusTimerState(
                    selectedMinutes = minutes,
                    remainingSeconds = minutes * 60,
                    isRunning = false
                )
            )
        }
    }

    fun toggleFocusTimer() {
        val current = _uiState.value.focusTimer
        if (current.isRunning) {
            timerJob?.cancel()
            _uiState.update { it.copy(focusTimer = current.copy(isRunning = false)) }
        } else {
            val startSeconds = if (current.remainingSeconds <= 0) current.selectedMinutes * 60 else current.remainingSeconds
            _uiState.update { it.copy(focusTimer = current.copy(remainingSeconds = startSeconds, isRunning = true)) }
            timerJob?.cancel()
            timerJob = viewModelScope.launch {
                while (_uiState.value.focusTimer.isRunning && _uiState.value.focusTimer.remainingSeconds > 0) {
                    delay(1000L)
                    _uiState.update { state ->
                        val next = (state.focusTimer.remainingSeconds - 1).coerceAtLeast(0)
                        state.copy(
                            focusTimer = state.focusTimer.copy(
                                remainingSeconds = next,
                                isRunning = next > 0
                            )
                        )
                    }
                }
            }
        }
    }

    fun resetFocusTimer() {
        timerJob?.cancel()
        _uiState.update {
            it.copy(
                focusTimer = it.focusTimer.copy(
                    remainingSeconds = it.focusTimer.selectedMinutes * 60,
                    isRunning = false
                )
            )
        }
    }

    private fun ensureFirebaseReady() {
        val appContext = getApplication<Application>()
        if (FirebaseApp.getApps(appContext).isEmpty()) {
            val initialized = FirebaseApp.initializeApp(appContext)
            if (initialized == null) {
                throw IllegalStateException(
                    "Firebase config (google-services.json) is missing in this APK build. Add app/google-services.json to your GitHub repo and rebuild the APK."
                )
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        timerJob?.cancel()
    }
}
