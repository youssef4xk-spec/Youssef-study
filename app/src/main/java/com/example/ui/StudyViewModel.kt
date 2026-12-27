package com.example.ui

import android.app.Application
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ai.StudyAiService
import com.example.data.ai.StudyMediaAndExamAi
import com.example.data.local.StudyBookEntity
import com.example.data.local.StudyDatabase
import com.example.data.local.StudyPlanMetaEntity
import com.example.data.local.StudyTaskEntity
import com.example.data.pdf.MAX_TOTAL_INLINE_PDF_BYTES
import com.example.data.pdf.PdfHelper
import com.example.data.pdf.SelectedPdfPayload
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
import com.example.firebase.forceRefreshAppCheckToken
import com.example.firebase.formatAiErrorMessage
import com.example.firebase.isAppCheckError
import com.google.firebase.FirebaseApp

private const val TAG = "StudyViewModel"

class StudyViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = StudyRepository(StudyDatabase.getInstance(application).studyDao())
    private val aiService = StudyAiService()
    private val mediaExamAi = StudyMediaAndExamAi()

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

    fun clearSelectedPdfs() {
        _uiState.update {
            it.copy(
                selectedPdfs = emptyList(),
                pdfIngestionState = PdfIngestionState.Idle
            )
        }
    }

    fun removeSelectedPdf(pdf: SelectedPdfPayload) {
        _uiState.update { current ->
            val updated = current.selectedPdfs.filterNot { it == pdf }
            val nextError = validateSelectedPdfs(updated)
            current.copy(
                selectedPdfs = updated,
                pdfIngestionState = if (nextError != null) PdfIngestionState.Error(nextError) else PdfIngestionState.Idle
            )
        }
    }

    private fun validateSelectedPdfs(pdfs: List<SelectedPdfPayload>): String? {
        if (pdfs.isEmpty()) return null
        val oversized = pdfs.firstOrNull { it.isTooLargeForInline }
        if (oversized != null) {
            return "\"${oversized.fileName}\" exceeds 18 MB (${PdfHelper.formatFileSize(oversized.fileSizeBytes)}). Please remove it or use a compressed PDF."
        }
        val totalBytes = pdfs.sumOf { it.fileSizeBytes }
        if (totalBytes > MAX_TOTAL_INLINE_PDF_BYTES) {
            return "Combined size is ${PdfHelper.formatFileSize(totalBytes)}, over the 18 MB AI limit. Remove a PDF or add it in a second batch for this subject."
        }
        return null
    }

    fun dismissStatusBanner() {
        _uiState.update { it.copy(statusBanner = null) }
    }

    fun onPdfsPicked(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            try {
                val updatedList = _uiState.value.selectedPdfs.toMutableList()
                uris.forEachIndexed { index, uri ->
                    _uiState.update {
                        it.copy(
                            pdfIngestionState = PdfIngestionState.ReadingFile(
                                if (uris.size == 1) "Inspecting PDF pages & size..."
                                else "Inspecting PDF ${index + 1} of ${uris.size}..."
                            )
                        )
                    }
                    val payload = PdfHelper.readPdf(getApplication(), uri)
                    if (updatedList.none { it == payload }) {
                        updatedList.add(payload)
                    }
                }
                val validationError = validateSelectedPdfs(updatedList)
                _uiState.update {
                    it.copy(
                        selectedPdfs = updatedList,
                        pdfIngestionState = if (validationError != null) {
                            PdfIngestionState.Error(validationError)
                        } else {
                            PdfIngestionState.Idle
                        }
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed reading PDF URI(s)", e)
                _uiState.update {
                    it.copy(
                        pdfIngestionState = PdfIngestionState.Error(
                            e.localizedMessage ?: "Unable to read one or more selected PDF files."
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
        val pdfs = _uiState.value.selectedPdfs
        if (pdfs.isEmpty()) {
            _uiState.update {
                it.copy(pdfIngestionState = PdfIngestionState.Error("Please select at least one PDF first."))
            }
            return
        }
        val validationError = validateSelectedPdfs(pdfs)
        if (validationError != null) {
            _uiState.update {
                it.copy(pdfIngestionState = PdfIngestionState.Error(validationError))
            }
            return
        }

        val currentBooks = _uiState.value.books
        val isMerge = currentBooks.isNotEmpty()
        val isMultiPdf = pdfs.size > 1
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    pdfIngestionState = PdfIngestionState.Generating(
                        status = when {
                            isMerge && isMultiPdf -> "Reading ${pdfs.size} PDFs & checking existing weeks..."
                            isMerge -> "Reading new PDF & checking existing weeks..."
                            isMultiPdf -> "Reading ${pdfs.size} PDFs & building your subject plan..."
                            else -> "Reading PDF chapters & building your year..."
                        },
                        isMerge = isMerge
                    )
                )
            }
            try {
                ensureFirebaseReady()
                val existingMeta = _uiState.value.planMeta
                val existingTasks = repository.getTasksSnapshot()
                val generated = runWithAppCheckRetry {
                    aiService.generateOrMergePlan(
                        pdfs = pdfs,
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
                }

                val meta = StudyPlanMetaEntity(
                    id = 1,
                    yearTitle = generated.yearTitle,
                    strategySummary = generated.strategySummary,
                    totalWeeks = totalWeeks.coerceIn(12, 52),
                    targetHoursPerWeek = generated.targetHoursPerWeek
                )
                val storedFileName = if (pdfs.size == 1) {
                    pdfs.first().fileName
                } else {
                    "${pdfs.first().fileName} (+${pdfs.size - 1} more)"
                }
                val book = StudyBookEntity(
                    title = generated.bookTitle,
                    subject = generated.subject,
                    fileName = storedFileName,
                    fileSizeBytes = pdfs.sumOf { it.fileSizeBytes },
                    pageCount = pdfs.sumOf { it.pageCount },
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
                        selectedPdfs = emptyList(),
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
                            formatAiErrorMessage(e)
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
        val cachedPhoto = _uiState.value.cachedVisualPhotos[task.id]
        val cachedLesson = _uiState.value.cachedLessons[task.id]
        _uiState.update {
            it.copy(
                selectedTask = task,
                explanationState = if (!task.aiExplanation.isNullOrBlank()) {
                    ExplanationState.Success(task.aiExplanation)
                } else {
                    ExplanationState.Idle
                },
                visualPhotoState = if (cachedPhoto != null) {
                    VisualPhotoState.Success(cachedPhoto)
                } else {
                    VisualPhotoState.Idle
                },
                lessonPlayerState = if (cachedLesson != null) {
                    LessonPlayerState.Ready(cachedLesson)
                } else {
                    LessonPlayerState.Idle
                }
            )
        }
    }

    fun dismissTaskDetail() {
        _uiState.update {
            it.copy(
                selectedTask = null,
                explanationState = ExplanationState.Idle,
                visualPhotoState = VisualPhotoState.Idle,
                lessonPlayerState = LessonPlayerState.Idle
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
                val result = runWithAppCheckRetry {
                    aiService.explainTaskStream(task, language) { partial ->
                        _uiState.update { it.copy(explanationState = ExplanationState.Streaming(partial)) }
                    }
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
                            formatAiErrorMessage(e)
                        )
                    )
                }
            }
        }
    }

    fun generateVisualPhotoForSelectedTask() {
        val task = _uiState.value.selectedTask ?: return
        val language = _uiState.value.preferredLanguage
        viewModelScope.launch {
            _uiState.update { it.copy(visualPhotoState = VisualPhotoState.Loading) }
            try {
                ensureFirebaseReady()
                val bitmap = runWithAppCheckRetry {
                    mediaExamAi.generateVisualDiagramPhoto(task, language)
                }
                _uiState.update { current ->
                    current.copy(
                        visualPhotoState = VisualPhotoState.Success(bitmap),
                        cachedVisualPhotos = current.cachedVisualPhotos + (task.id to bitmap)
                    )
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Visual photo generation timed out", e)
                _uiState.update {
                    it.copy(visualPhotoState = VisualPhotoState.Error("Photo generation timed out after 60 seconds. Please try again."))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Visual photo generation failed", e)
                _uiState.update {
                    it.copy(
                        visualPhotoState = VisualPhotoState.Error(
                            if (isAppCheckError(e)) formatAiErrorMessage(e)
                            else e.localizedMessage ?: "AI illustration failed. Note: Gemini image generation requires the Firebase Blaze plan."
                        )
                    )
                }
            }
        }
    }

    fun generateNarratedLessonForSelectedTask() {
        val task = _uiState.value.selectedTask ?: return
        val language = _uiState.value.preferredLanguage
        viewModelScope.launch {
            _uiState.update { it.copy(lessonPlayerState = LessonPlayerState.Loading) }
            try {
                ensureFirebaseReady()
                val lesson = runWithAppCheckRetry {
                    mediaExamAi.generateNarratedLesson(task, language)
                }
                _uiState.update { current ->
                    current.copy(
                        lessonPlayerState = LessonPlayerState.Ready(lesson),
                        cachedLessons = current.cachedLessons + (task.id to lesson)
                    )
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Narrated lesson timed out", e)
                _uiState.update {
                    it.copy(lessonPlayerState = LessonPlayerState.Error("Lesson generation timed out. Please try again."))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Narrated lesson failed", e)
                _uiState.update {
                    it.copy(
                        lessonPlayerState = LessonPlayerState.Error(
                            formatAiErrorMessage(e)
                        )
                    )
                }
            }
        }
    }

    fun startExamForSelectedTask() {
        val task = _uiState.value.selectedTask ?: return
        val language = _uiState.value.preferredLanguage
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    examSheetState = ExamSheetState.Loading(
                        if (language == StudyLanguage.ARABIC) "جاري إعداد امتحان تفاعلي..." else "Building interactive exam..."
                    )
                )
            }
            try {
                ensureFirebaseReady()
                val exam = runWithAppCheckRetry {
                    mediaExamAi.generateExamForTask(task, language)
                }
                _uiState.update { it.copy(examSheetState = ExamSheetState.Active(exam)) }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Exam generation timed out", e)
                _uiState.update { it.copy(examSheetState = ExamSheetState.Error("Exam generation timed out. Please try again.")) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Exam generation failed", e)
                _uiState.update { it.copy(examSheetState = ExamSheetState.Error(formatAiErrorMessage(e))) }
            }
        }
    }

    fun startMockExamFromBooks() {
        val state = _uiState.value
        val language = state.preferredLanguage
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    examSheetState = ExamSheetState.Loading(
                        if (language == StudyLanguage.ARABIC) "جاري إعداد امتحان شامل..." else "Building full-plan mock exam..."
                    )
                )
            }
            try {
                ensureFirebaseReady()
                val exam = runWithAppCheckRetry {
                    mediaExamAi.generateExamForBookSet(state.books, state.tasks, language)
                }
                _uiState.update { it.copy(examSheetState = ExamSheetState.Active(exam)) }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Mock exam timed out", e)
                _uiState.update { it.copy(examSheetState = ExamSheetState.Error("Mock exam timed out. Please try again.")) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Mock exam failed", e)
                _uiState.update { it.copy(examSheetState = ExamSheetState.Error(formatAiErrorMessage(e))) }
            }
        }
    }

    fun selectExamMcqOption(questionId: Int, optionIndex: Int) {
        _uiState.update { current ->
            val active = current.examSheetState as? ExamSheetState.Active ?: return@update current
            if (active.exam.isSubmitted) return@update current
            val updated = active.exam.copy(
                userAnswersMcq = active.exam.userAnswersMcq + (questionId to optionIndex)
            )
            current.copy(examSheetState = ExamSheetState.Active(updated))
        }
    }

    fun updateExamEssayAnswer(questionId: Int, answerText: String) {
        _uiState.update { current ->
            val active = current.examSheetState as? ExamSheetState.Active ?: return@update current
            if (active.exam.isSubmitted) return@update current
            val updated = active.exam.copy(
                userEssayAnswers = active.exam.userEssayAnswers + (questionId to answerText)
            )
            current.copy(examSheetState = ExamSheetState.Active(updated))
        }
    }

    fun submitActiveExam() {
        val active = _uiState.value.examSheetState as? ExamSheetState.Active ?: return
        if (active.exam.isSubmitted) return
        val examSnapshot = active.exam
        _uiState.update {
            it.copy(
                examSheetState = ExamSheetState.Active(
                    examSnapshot.copy(isSubmitted = true, isGrading = true, gradingError = null)
                )
            )
        }

        viewModelScope.launch {
            try {
                ensureFirebaseReady()
                val grades = runWithAppCheckRetry {
                    mediaExamAi.gradeEssayAnswers(examSnapshot, examSnapshot.userEssayAnswers)
                }
                _uiState.update { current ->
                    val latest = current.examSheetState as? ExamSheetState.Active ?: return@update current
                    current.copy(
                        examSheetState = ExamSheetState.Active(
                            latest.exam.copy(isGrading = false, essayGrades = grades)
                        )
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Essay grading failed", e)
                _uiState.update { current ->
                    val latest = current.examSheetState as? ExamSheetState.Active ?: return@update current
                    current.copy(
                        examSheetState = ExamSheetState.Active(
                            latest.exam.copy(
                                isGrading = false,
                                gradingError = formatAiErrorMessage(e)
                            )
                        )
                    )
                }
            }
        }
    }

    fun retakeActiveExam() {
        _uiState.update { current ->
            val active = current.examSheetState as? ExamSheetState.Active ?: return@update current
            current.copy(
                examSheetState = ExamSheetState.Active(
                    active.exam.copy(
                        userAnswersMcq = emptyMap(),
                        userEssayAnswers = emptyMap(),
                        isSubmitted = false,
                        isGrading = false,
                        essayGrades = emptyMap(),
                        gradingError = null
                    )
                )
            )
        }
    }

    fun dismissExamSheet() {
        _uiState.update { it.copy(examSheetState = ExamSheetState.Hidden) }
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
                val reply = runWithAppCheckRetry {
                    aiService.chatCoachStream(
                        userMessage = clean,
                        language = state.preferredLanguage,
                        books = state.books,
                        tasks = state.tasks,
                        recentMessages = state.coachMessages,
                        onChunk = { partial ->
                            _uiState.update { it.copy(coachReplyState = CoachReplyState.Streaming(partial)) }
                        }
                    )
                }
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
                            formatAiErrorMessage(e)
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

    private suspend fun <T> runWithAppCheckRetry(block: suspend () -> T): T {
        return try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isAppCheckError(e)) throw e
            Log.w(TAG, "App Check error detected; attempting guarded token refresh", e)
            val refreshResult = forceRefreshAppCheckToken()
            if (refreshResult.isFailure) {
                throw e
            }
            block()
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
