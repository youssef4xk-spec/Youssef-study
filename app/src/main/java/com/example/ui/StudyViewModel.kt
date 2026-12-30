package com.example.ui

import android.app.Application
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.auth.FirestoreAppDataSync
import com.example.auth.LocalAccount
import com.example.auth.LocalAccountStore
import android.os.SystemClock
import com.example.data.ai.CoachImageHelper
import com.example.data.ai.CoachPlanEditor
import com.example.data.ai.PlanEditDiff
import com.example.data.ai.StudyAiService
import com.example.data.ai.StudyMediaAndExamAi
import com.example.data.local.ChapterProgressHelper
import com.example.data.local.DailyScheduleEngine
import com.example.data.local.FlashcardEntity
import com.example.data.local.ReminderSettings
import com.example.data.local.SchedulePreferences
import com.example.data.local.StudentRoutineProfile
import com.example.data.local.StudyBookEntity
import com.example.data.local.StudyDatabase
import com.example.data.local.StudyPlanMetaEntity
import com.example.data.local.StudyTaskEntity
import com.example.data.local.TeacherLesson
import java.util.UUID
import com.example.data.pdf.MAX_TOTAL_INLINE_PDF_BYTES
import com.example.data.pdf.PdfHelper
import com.example.data.pdf.SelectedPdfPayload
import com.example.data.repository.StudyRepository
import com.example.reminders.StudyReminderScheduler
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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
import java.io.File

private const val TAG = "StudyViewModel"

private data class CoachEditSnapshot(
    val meta: StudyPlanMetaEntity?,
    val tasks: List<StudyTaskEntity>,
    val maxDailyStudyMinutes: Int
)

class StudyViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = StudyRepository(StudyDatabase.getInstance(application).studyDao())
    private val aiService = StudyAiService()
    private val coachPlanEditor = CoachPlanEditor()
    private val mediaExamAi = StudyMediaAndExamAi()

    private val _uiState = MutableStateFlow(StudyUiState())
    val uiState: StateFlow<StudyUiState> = _uiState.asStateFlow()

    private var timerJob: Job? = null
    private var timerSessionStartElapsedMs: Long = 0L
    private var timerLastCommittedSeconds: Long = 0L
    private var lastCoachEditSnapshot: CoachEditSnapshot? = null

    init {
        val loadedLessons = SchedulePreferences.loadTeacherLessons(application)
        val loadedSettings = SchedulePreferences.loadReminderSettings(application)
        val loadedProfile = SchedulePreferences.loadStudentRoutineProfile(application)
        val loadedCoachCanEdit = SchedulePreferences.loadCoachCanEditPlan(application)
        val loadedLangName = SchedulePreferences.loadPreferredLanguageName(application)
        val loadedLang = StudyLanguage.entries.firstOrNull { it.name == loadedLangName } ?: StudyLanguage.AUTO
        val todayKey = DailyScheduleEngine.dayKeyFromMillis(System.currentTimeMillis())
        val loadedStudiedToday = SchedulePreferences.loadStudiedSecondsForDate(application, todayKey)
        _uiState.update {
            it.copy(
                teacherLessons = loadedLessons,
                reminderSettings = loadedSettings,
                studentProfile = loadedProfile,
                coachCanEditPlan = loadedCoachCanEdit,
                preferredLanguage = loadedLang,
                studiedSecondsToday = loadedStudiedToday
            )
        }
        runCatching { StudyReminderScheduler.rescheduleAll(application) }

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
                _uiState.update { current ->
                    val hydratedDiffs = current.coachPlanDiffsByMessage.toMutableMap()
                    val hydratedEdits = current.coachPlanEditsByMessage.toMutableMap()
                    val hydratedWebImages = current.coachWebImagesByMessage.toMutableMap()
                    messages.forEach { msg ->
                        if (msg.planDiffJson != null && !hydratedDiffs.containsKey(msg.id)) {
                            val parsed = PlanEditDiff.fromJson(msg.planDiffJson)
                            if (parsed != null && parsed.entries.isNotEmpty()) {
                                hydratedDiffs[msg.id] = parsed
                                if (!hydratedEdits.containsKey(msg.id)) {
                                    hydratedEdits[msg.id] = parsed.entries.map { entry ->
                                        entry.subtitle.ifBlank { entry.title }
                                    }
                                }
                            }
                        }
                        if (!msg.imageUrlsJson.isNullOrBlank() && !hydratedWebImages.containsKey(msg.id)) {
                            val urls = CoachImageHelper.fromJson(msg.imageUrlsJson)
                            if (urls.isNotEmpty()) {
                                hydratedWebImages[msg.id] = urls
                            }
                        }
                    }
                    current.copy(
                        coachMessages = messages,
                        coachPlanDiffsByMessage = hydratedDiffs,
                        coachPlanEditsByMessage = hydratedEdits,
                        coachWebImagesByMessage = hydratedWebImages
                    )
                }
            }
        }
        viewModelScope.launch {
            repository.flashcards.collect { cards ->
                _uiState.update { it.copy(flashcards = cards) }
            }
        }
    }

    fun selectTab(tab: AppTab) {
        _uiState.update { it.copy(activeTab = tab) }
    }

    fun selectFilter(filter: TaskFilter) {
        _uiState.update { it.copy(activeFilter = filter) }
    }

    fun selectYearViewMode(mode: YearViewMode) {
        _uiState.update { it.copy(yearViewMode = mode) }
    }

    fun selectCalendarDay(dayMillis: Long) {
        _uiState.update { it.copy(selectedCalendarDayMillis = dayMillis) }
    }

    fun openTeacherScheduleSheet() {
        _uiState.update {
            it.copy(
                showTeacherScheduleSheet = true,
                teacherParseState = TeacherParseState.Idle
            )
        }
    }

    fun dismissTeacherScheduleSheet() {
        _uiState.update {
            it.copy(
                showTeacherScheduleSheet = false,
                teacherParseState = TeacherParseState.Idle
            )
        }
    }

    fun syncWithCloudOnLogin(
        accountStore: LocalAccountStore,
        account: LocalAccount,
        onAccountUpdated: (LocalAccount) -> Unit,
        onComplete: ((onboardingCompleted: Boolean) -> Unit)? = null
    ) {
        viewModelScope.launch {
            val outcome = FirestoreAppDataSync.syncOrRestoreAll(
                context = getApplication(),
                repository = repository,
                accountStore = accountStore,
                localAccount = account
            )
            val refreshedAccount = accountStore.getCurrentAccount()
            if (refreshedAccount != null && refreshedAccount != account) {
                onAccountUpdated(refreshedAccount)
            }
            val latestProfile = SchedulePreferences.loadStudentRoutineProfile(getApplication())
            if (outcome.restoredSettings) {
                val lessons = SchedulePreferences.loadTeacherLessons(getApplication())
                val settings = SchedulePreferences.loadReminderSettings(getApplication())
                val canEdit = SchedulePreferences.loadCoachCanEditPlan(getApplication())
                val lang = outcome.restoredLanguageName?.let { name ->
                    StudyLanguage.entries.firstOrNull { it.name == name }
                }
                val todayKey = DailyScheduleEngine.dayKeyFromMillis(System.currentTimeMillis())
                val studiedToday = SchedulePreferences.loadStudiedSecondsForDate(getApplication(), todayKey)
                _uiState.update { current ->
                    current.copy(
                        teacherLessons = lessons,
                        reminderSettings = settings,
                        studentProfile = latestProfile,
                        coachCanEditPlan = canEdit,
                        preferredLanguage = lang ?: current.preferredLanguage,
                        studiedSecondsToday = studiedToday
                    )
                }
                runCatching { StudyReminderScheduler.rescheduleAll(getApplication()) }
            } else {
                _uiState.update { it.copy(studentProfile = latestProfile) }
            }
            if (outcome.errorMessage != null) {
                _uiState.update {
                    it.copy(statusBanner = "Cloud sync warning: ${outcome.errorMessage}")
                }
            } else if (outcome.restoredCount > 0) {
                _uiState.update {
                    it.copy(statusBanner = "Restored ${outcome.restoredCount} item(s) from your Firebase account!")
                }
            }
            onComplete?.invoke(latestProfile.onboardingCompleted)
        }
    }

    private var lastAutoResumeSyncMs: Long = 0L

    fun syncIfNeededOnResume() {
        val now = System.currentTimeMillis()
        val pending = SchedulePreferences.hasPendingCloudSync(getApplication())
        if (!pending && now - lastAutoResumeSyncMs < 45_000L) return
        if (com.example.auth.EmailAuthHelper.getCurrentUser(getApplication()) == null) return
        lastAutoResumeSyncMs = now
        viewModelScope.launch {
            val outcome = FirestoreAppDataSync.syncOrRestoreAll(
                context = getApplication(),
                repository = repository,
                accountStore = null,
                localAccount = null
            )
            if (outcome.restoredSettings) {
                val lessons = SchedulePreferences.loadTeacherLessons(getApplication())
                val settings = SchedulePreferences.loadReminderSettings(getApplication())
                val profile = SchedulePreferences.loadStudentRoutineProfile(getApplication())
                val canEdit = SchedulePreferences.loadCoachCanEditPlan(getApplication())
                val lang = outcome.restoredLanguageName?.let { name ->
                    StudyLanguage.entries.firstOrNull { it.name == name }
                }
                val todayKey = DailyScheduleEngine.dayKeyFromMillis(System.currentTimeMillis())
                val studiedToday = SchedulePreferences.loadStudiedSecondsForDate(getApplication(), todayKey)
                _uiState.update { current ->
                    current.copy(
                        teacherLessons = lessons,
                        reminderSettings = settings,
                        studentProfile = profile,
                        coachCanEditPlan = canEdit,
                        preferredLanguage = lang ?: current.preferredLanguage,
                        studiedSecondsToday = studiedToday
                    )
                }
                runCatching { StudyReminderScheduler.rescheduleAll(getApplication()) }
            }
        }
    }

    fun forceCloudSyncNow(accountStore: LocalAccountStore, account: LocalAccount, onAccountUpdated: (LocalAccount) -> Unit) {
        viewModelScope.launch {
            val outcome = FirestoreAppDataSync.syncOrRestoreAll(
                context = getApplication(),
                repository = repository,
                accountStore = accountStore,
                localAccount = account
            )
            val refreshed = accountStore.getCurrentAccount()
            if (refreshed != null && refreshed != account) {
                onAccountUpdated(refreshed)
            }
            if (outcome.restoredSettings) {
                val lessons = SchedulePreferences.loadTeacherLessons(getApplication())
                val settings = SchedulePreferences.loadReminderSettings(getApplication())
                val profile = SchedulePreferences.loadStudentRoutineProfile(getApplication())
                val canEdit = SchedulePreferences.loadCoachCanEditPlan(getApplication())
                val lang = outcome.restoredLanguageName?.let { name ->
                    StudyLanguage.entries.firstOrNull { it.name == name }
                }
                _uiState.update { current ->
                    current.copy(
                        teacherLessons = lessons,
                        reminderSettings = settings,
                        studentProfile = profile,
                        coachCanEditPlan = canEdit,
                        preferredLanguage = lang ?: current.preferredLanguage
                    )
                }
                runCatching { StudyReminderScheduler.rescheduleAll(getApplication()) }
            }
            _uiState.update {
                it.copy(
                    statusBanner = when {
                        outcome.errorMessage != null -> "Cloud backup failed: ${outcome.errorMessage}"
                        outcome.restoredCount > 0 && outcome.backedUpCount > 0 ->
                            "Synced! Restored ${outcome.restoredCount} and backed up ${outcome.backedUpCount} item(s)."
                        outcome.restoredCount > 0 ->
                            "Restored ${outcome.restoredCount} item(s) from Firebase!"
                        outcome.backedUpCount > 0 ->
                            "Backed up ${outcome.backedUpCount} item(s) to Firebase!"
                        else -> "Everything is already safely backed up in Firebase!"
                    }
                )
            }
        }
    }

    fun saveStudentRoutineSetup(profile: StudentRoutineProfile, settings: ReminderSettings) {
        val completedProfile = profile.copy(onboardingCompleted = true)
        SchedulePreferences.saveStudentRoutineProfile(getApplication(), completedProfile)
        SchedulePreferences.saveReminderSettings(getApplication(), settings)
        runCatching { StudyReminderScheduler.rescheduleAll(getApplication()) }
        _uiState.update {
            it.copy(
                studentProfile = completedProfile,
                reminderSettings = settings,
                statusBanner = "Saved your routine! Wake-up & sleep alarms are set."
            )
        }
        viewModelScope.launch { FirestoreAppDataSync.upsertSettings(getApplication()) }
    }

    fun addTeacherLesson(lesson: TeacherLesson) {
        val updated = _uiState.value.teacherLessons + lesson
        SchedulePreferences.saveTeacherLessons(getApplication(), updated)
        runCatching { StudyReminderScheduler.rescheduleAll(getApplication()) }
        _uiState.update {
            it.copy(
                teacherLessons = updated,
                statusBanner = "Added ${lesson.subject} lesson to your calendar & reminders."
            )
        }
        viewModelScope.launch { FirestoreAppDataSync.upsertSettings(getApplication()) }
    }

    fun deleteTeacherLesson(lessonId: String) {
        val updated = _uiState.value.teacherLessons.filterNot { it.id == lessonId }
        SchedulePreferences.saveTeacherLessons(getApplication(), updated)
        runCatching { StudyReminderScheduler.rescheduleAll(getApplication()) }
        _uiState.update { it.copy(teacherLessons = updated) }
        viewModelScope.launch { FirestoreAppDataSync.upsertSettings(getApplication()) }
    }

    fun parseAndAddTeacherSchedule(rawText: String) {
        val clean = rawText.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            _uiState.update { it.copy(teacherParseState = TeacherParseState.Loading) }
            try {
                ensureFirebaseReady()
                val parsed = runWithAppCheckRetry {
                    aiService.parseTeacherScheduleFromText(clean, _uiState.value.preferredLanguage)
                }
                if (parsed.isEmpty()) {
                    _uiState.update {
                        it.copy(teacherParseState = TeacherParseState.Error("No lesson days/times found. Try adding subject, day, and time (e.g. Math Sun & Wed 5:00 PM)."))
                    }
                    return@launch
                }
                val updated = _uiState.value.teacherLessons + parsed
                SchedulePreferences.saveTeacherLessons(getApplication(), updated)
                runCatching { StudyReminderScheduler.rescheduleAll(getApplication()) }
                _uiState.update {
                    it.copy(
                        teacherLessons = updated,
                        teacherParseState = TeacherParseState.Idle,
                        statusBanner = "Added ${parsed.size} teacher lesson(s) to your calendar & alarms!"
                    )
                }
                FirestoreAppDataSync.upsertSettings(getApplication())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Teacher schedule AI parse failed", e)
                _uiState.update {
                    it.copy(teacherParseState = TeacherParseState.Error(formatAiErrorMessage(e)))
                }
            }
        }
    }

    fun updateReminderSettings(newSettings: ReminderSettings) {
        SchedulePreferences.saveReminderSettings(getApplication(), newSettings)
        runCatching { StudyReminderScheduler.rescheduleAll(getApplication()) }
        _uiState.update { it.copy(reminderSettings = newSettings) }
        viewModelScope.launch { FirestoreAppDataSync.upsertSettings(getApplication()) }
    }

    fun testReminderNotification() {
        val settings = _uiState.value.reminderSettings
        val nextTask = _uiState.value.tasks.firstOrNull { !it.isCompleted }
        val msg = if (nextTask != null) {
            "Up next: ${nextTask.title} (${nextTask.estimatedMinutes} min)"
        } else {
            "Your Full Mark daily study reminders & alarms are working!"
        }
        StudyReminderScheduler.triggerImmediateTestReminder(getApplication(), settings.alarmStyle, msg)
        _uiState.update {
            it.copy(
                statusBanner = if (settings.alarmStyle) "Test alarm sent!" else "Test notification sent!"
            )
        }
    }

    fun testMissedTaskAlert() {
        StudyReminderScheduler.triggerImmediateMissedTaskCheck(getApplication())
        _uiState.update { it.copy(statusBanner = "Checking missed tasks & sending alert...") }
    }

    fun testFlashcardNotification() {
        StudyReminderScheduler.triggerImmediateFlashcardPreview(getApplication())
        _uiState.update { it.copy(statusBanner = "Daily flashcard notification sent!") }
    }

    fun openFlashcardsSheet() {
        _uiState.update { it.copy(showFlashcardsSheet = true, flashcardsError = null) }
    }

    fun dismissFlashcardsSheet() {
        _uiState.update { it.copy(showFlashcardsSheet = false, flashcardsError = null) }
    }

    fun generateAiFlashcards() {
        val state = _uiState.value
        if (state.flashcardsGenerating) return
        viewModelScope.launch {
            _uiState.update { it.copy(flashcardsGenerating = true, flashcardsError = null) }
            try {
                ensureFirebaseReady()
                val generated = runWithAppCheckRetry {
                    mediaExamAi.generateFlashcards(state.books, state.tasks, state.preferredLanguage)
                }
                repository.insertFlashcards(generated)
                val savedCards = repository.getFlashcardsSnapshot()
                FirestoreAppDataSync.upsertFlashcardsBatch(getApplication(), savedCards)
                _uiState.update {
                    it.copy(
                        flashcardsGenerating = false,
                        statusBanner = "Added ${generated.size} new study flashcards!"
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Flashcard generation failed", e)
                _uiState.update {
                    it.copy(
                        flashcardsGenerating = false,
                        flashcardsError = formatAiErrorMessage(e)
                    )
                }
            }
        }
    }

    fun deleteFlashcard(cardId: Long) {
        viewModelScope.launch {
            repository.deleteFlashcard(cardId)
            FirestoreAppDataSync.deleteFlashcard(getApplication(), cardId)
        }
    }

    fun markFlashcardSeen(cardId: Long) {
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            repository.markFlashcardShown(cardId, now)
            val card = repository.getFlashcardsSnapshot().firstOrNull { it.id == cardId }
            if (card != null) {
                FirestoreAppDataSync.upsertFlashcardsBatch(getApplication(), listOf(card))
            }
        }
    }

    fun toggleCoachWebSearch() {
        _uiState.update { it.copy(coachWebSearchEnabled = !it.coachWebSearchEnabled) }
    }

    fun toggleCoachCanEditPlan() {
        val next = !_uiState.value.coachCanEditPlan
        SchedulePreferences.saveCoachCanEditPlan(getApplication(), next)
        _uiState.update {
            it.copy(
                coachCanEditPlan = next,
                statusBanner = if (next) {
                    "AI Coach can now edit your study plan when you ask."
                } else {
                    "AI Coach plan editing turned off (read-only mode)."
                }
            )
        }
        viewModelScope.launch { FirestoreAppDataSync.upsertSettings(getApplication()) }
    }

    fun openPlanDiff(diff: PlanEditDiff) {
        _uiState.update { it.copy(activePlanDiff = diff) }
    }

    fun dismissPlanDiff() {
        _uiState.update { it.copy(activePlanDiff = null) }
    }

    fun showStatusMessage(message: String) {
        _uiState.update { it.copy(statusBanner = message) }
    }

    fun undoLastCoachPlanEdit() {
        val snapshot = lastCoachEditSnapshot ?: return
        viewModelScope.launch {
            try {
                repository.restorePlanSnapshot(snapshot.meta, snapshot.tasks)
                val restoredSettings = _uiState.value.reminderSettings.copy(
                    maxDailyStudyMinutes = snapshot.maxDailyStudyMinutes.coerceIn(30, 600)
                )
                SchedulePreferences.saveReminderSettings(getApplication(), restoredSettings)
                lastCoachEditSnapshot = null
                runCatching { StudyReminderScheduler.rescheduleAll(getApplication()) }
                snapshot.meta?.let { FirestoreAppDataSync.upsertPlanMeta(getApplication(), it) }
                FirestoreAppDataSync.upsertSettings(getApplication())
                FirestoreAppDataSync.replaceAllTasks(getApplication(), repository.getTasksSnapshot())
                _uiState.update {
                    it.copy(
                        reminderSettings = restoredSettings,
                        undoableCoachEditMessageId = null,
                        statusBanner = "Undid the last AI Coach plan edit."
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed undoing coach plan edit", e)
                _uiState.update {
                    it.copy(statusBanner = "Could not undo that edit. Please try again.")
                }
            }
        }
    }

    fun attachCoachPhotoFromUri(uri: Uri) {
        viewModelScope.launch {
            try {
                val bitmap = withContext(Dispatchers.IO) {
                    val resolver = getApplication<Application>().contentResolver
                    val maxDim = 1280
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    resolver.openInputStream(uri)?.use { stream ->
                        BitmapFactory.decodeStream(stream, null, bounds)
                    }
                    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                        return@withContext null
                    }
                    var sampleSize = 1
                    while (bounds.outWidth / (sampleSize * 2) >= maxDim ||
                        bounds.outHeight / (sampleSize * 2) >= maxDim
                    ) {
                        sampleSize *= 2
                    }
                    val decodeOptions = BitmapFactory.Options().apply { inSampleSize = sampleSize }
                    val decoded = resolver.openInputStream(uri)?.use { stream ->
                        BitmapFactory.decodeStream(stream, null, decodeOptions)
                    } ?: return@withContext null

                    if (decoded.width > maxDim || decoded.height > maxDim) {
                        val ratio = minOf(maxDim.toFloat() / decoded.width, maxDim.toFloat() / decoded.height)
                        val scaled = android.graphics.Bitmap.createScaledBitmap(
                            decoded,
                            (decoded.width * ratio).toInt().coerceAtLeast(1),
                            (decoded.height * ratio).toInt().coerceAtLeast(1),
                            true
                        )
                        if (scaled !== decoded) {
                            decoded.recycle()
                        }
                        scaled
                    } else {
                        decoded
                    }
                }
                if (bitmap != null) {
                    _uiState.update { it.copy(coachPendingImage = bitmap) }
                } else {
                    _uiState.update { it.copy(statusBanner = "Could not load that photo.") }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed decoding coach image", e)
                _uiState.update { it.copy(statusBanner = "Could not read the selected photo.") }
            }
        }
    }

    fun clearCoachPendingImage() {
        _uiState.update { it.copy(coachPendingImage = null) }
    }

    fun startNewCoachChat() {
        val newSessionId = "chat_" + UUID.randomUUID().toString().replace("-", "").take(8)
        _uiState.update {
            it.copy(
                activeCoachSessionId = newSessionId,
                coachPendingImage = null,
                coachPendingPdf = null,
                coachReplyState = CoachReplyState.Idle,
                coachImageGenState = VisualPhotoState.Idle,
                statusBanner = "Started a new AI Coach chat."
            )
        }
    }

    fun selectCoachSession(sessionId: String) {
        val target = sessionId.ifBlank { "default" }
        _uiState.update {
            it.copy(
                activeCoachSessionId = target,
                coachPendingImage = null,
                coachPendingPdf = null,
                coachReplyState = CoachReplyState.Idle
            )
        }
    }

    fun attachCoachPdfFromUri(uri: Uri) {
        viewModelScope.launch {
            try {
                val payload = PdfHelper.readPdf(getApplication(), uri)
                when {
                    !payload.validationError.isNullOrBlank() -> {
                        _uiState.update { it.copy(statusBanner = payload.validationError) }
                    }
                    payload.isTooLargeForInline -> {
                        _uiState.update {
                            it.copy(
                                statusBanner = "\"${payload.fileName}\" exceeds 25 MB (${PdfHelper.formatFileSize(payload.fileSizeBytes)})."
                            )
                        }
                    }
                    payload.pdfBytes == null || payload.pdfBytes.isEmpty() -> {
                        _uiState.update { it.copy(statusBanner = "Could not read the selected PDF file.") }
                    }
                    else -> {
                        _uiState.update {
                            it.copy(
                                coachPendingPdf = payload,
                                statusBanner = "Attached ${payload.fileName} (${PdfHelper.formatFileSize(payload.fileSizeBytes)}) to AI Coach."
                            )
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed attaching PDF to AI Coach", e)
                _uiState.update { it.copy(statusBanner = "Could not attach that PDF file.") }
            }
        }
    }

    fun clearCoachPendingPdf() {
        _uiState.update { it.copy(coachPendingPdf = null) }
    }

    fun requestCoachDiagramPhoto(topicPrompt: String) {
        val clean = topicPrompt.trim()
        if (clean.isEmpty()) return
        val language = _uiState.value.preferredLanguage
        val sessionId = _uiState.value.activeCoachSessionId
        viewModelScope.launch {
            _uiState.update { it.copy(coachImageGenState = VisualPhotoState.Loading) }
            try {
                ensureFirebaseReady()
                val bitmap = runWithAppCheckRetry {
                    mediaExamAi.generateCoachDiagramPhoto(clean, language)
                }
                val label = if (language == StudyLanguage.ARABIC) {
                    "صورة توضيحية لـ: $clean"
                } else {
                    "Here is a visual diagram for: $clean"
                }
                val targetId = repository.addCoachMessage("model", label, sessionId = sessionId)
                if (targetId > 0L) {
                    FirestoreAppDataSync.upsertCoachMessage(
                        getApplication(),
                        com.example.data.local.CoachMessageEntity(
                            id = targetId,
                            role = "model",
                            content = label,
                            sessionId = sessionId
                        )
                    )
                }
                _uiState.update { current ->
                    current.copy(
                        coachImageGenState = VisualPhotoState.Idle,
                        coachPhotosByMessage = if (targetId > 0L) {
                            current.coachPhotosByMessage + (targetId to bitmap)
                        } else {
                            current.coachPhotosByMessage
                        }
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Coach diagram generation failed", e)
                _uiState.update {
                    it.copy(
                        coachImageGenState = VisualPhotoState.Error(
                            if (isAppCheckError(e)) formatAiErrorMessage(e)
                            else e.localizedMessage ?: "AI photo generation requires the Firebase Blaze plan."
                        )
                    )
                }
            }
        }
    }

    fun setPreferredLanguage(language: StudyLanguage) {
        SchedulePreferences.savePreferredLanguageName(getApplication(), language.name)
        _uiState.update { it.copy(preferredLanguage = language) }
        viewModelScope.launch { FirestoreAppDataSync.upsertSettings(getApplication()) }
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
        val invalid = pdfs.firstOrNull { !it.validationError.isNullOrBlank() }
        if (invalid != null) {
            return invalid.validationError
        }
        val oversized = pdfs.firstOrNull { it.isTooLargeForInline }
        if (oversized != null) {
            return "\"${oversized.fileName}\" exceeds 25 MB (${PdfHelper.formatFileSize(oversized.fileSizeBytes)}). Please remove it or use a compressed PDF."
        }
        val unreadable = pdfs.firstOrNull { it.pdfBytes == null || it.pdfBytes.isEmpty() }
        if (unreadable != null) {
            return "\"${unreadable.fileName}\" could not be read or is empty. Please remove it and pick another PDF."
        }
        val totalBytes = pdfs.sumOf { it.fileSizeBytes }
        if (totalBytes > MAX_TOTAL_INLINE_PDF_BYTES) {
            return "Combined size is ${PdfHelper.formatFileSize(totalBytes)}, over the 25 MB limit. Remove a PDF or add it in a second batch for this subject."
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
        dailyStudyMinutes: Int,
        numberOfTerms: Int = _uiState.value.reminderSettings.numberOfTerms,
        assignedTerm: String = "ALL",
        teacherCoveredTopics: String = ""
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
        val safeDailyMinutes = dailyStudyMinutes.coerceIn(30, 600)
        val safeTerms = numberOfTerms.coerceIn(1, 4)
        val cleanAssignedTerm = assignedTerm.ifBlank { "ALL" }
        val cleanCovered = teacherCoveredTopics.trim()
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
                    val profileContext = SchedulePreferences.formatStudentProfileForPrompt(
                        _uiState.value.studentProfile,
                        _uiState.value.reminderSettings
                    )
                    aiService.generateOrMergePlan(
                        pdfs = pdfs,
                        subjectHint = subjectHint,
                        goalNote = goalNote,
                        totalWeeks = totalWeeks,
                        dailyStudyMinutes = safeDailyMinutes,
                        numberOfTerms = safeTerms,
                        assignedTerm = cleanAssignedTerm,
                        teacherCoveredTopics = cleanCovered,
                        language = _uiState.value.preferredLanguage,
                        existingMeta = existingMeta,
                        existingBooks = currentBooks,
                        existingTasks = existingTasks,
                        teacherLessons = _uiState.value.teacherLessons,
                        studentProfileContext = profileContext,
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

                // Keep user's daily study budget & term count synced with their PDF sheet choice
                val curSettings = _uiState.value.reminderSettings
                val nextTerms = if (!isMerge) safeTerms else curSettings.numberOfTerms
                if (curSettings.maxDailyStudyMinutes != safeDailyMinutes || curSettings.numberOfTerms != nextTerms) {
                    val updatedSettings = curSettings.copy(
                        maxDailyStudyMinutes = safeDailyMinutes,
                        numberOfTerms = nextTerms
                    )
                    SchedulePreferences.saveReminderSettings(getApplication(), updatedSettings)
                    _uiState.update { it.copy(reminderSettings = updatedSettings) }
                    FirestoreAppDataSync.upsertSettings(getApplication())
                }

                val meta = StudyPlanMetaEntity(
                    id = 1,
                    yearTitle = generated.yearTitle,
                    strategySummary = generated.strategySummary,
                    totalWeeks = totalWeeks.coerceIn(12, 52),
                    targetHoursPerWeek = ((safeDailyMinutes * 7) / 60).coerceIn(1, 60)
                )
                val storedFileName = if (pdfs.size == 1) {
                    pdfs.first().fileName
                } else {
                    "${pdfs.first().fileName} (+${pdfs.size - 1} more)"
                }
                // Save PDF file locally so the user can open and merge it later via long-press
                val savedLocalPath: String? = if (pdfs.size == 1) {
                    val bytes = pdfs.first().pdfBytes
                    if (bytes != null) {
                        PdfHelper.savePdfBytesToLibrary(getApplication(), bytes, pdfs.first().fileName)
                    } else null
                } else {
                    val tempSources = mutableListOf<File>()
                    try {
                        pdfs.forEachIndexed { idx, payload ->
                            val b = payload.pdfBytes ?: return@forEachIndexed
                            val f = File(getApplication<Application>().cacheDir, "upload_tmp_${System.currentTimeMillis()}_$idx.pdf")
                            f.writeBytes(b)
                            tempSources.add(f)
                        }
                        if (tempSources.size >= 2) {
                            PdfHelper.mergePdfFiles(getApplication(), tempSources, generated.bookTitle)
                                .getOrNull()?.filePath
                        } else {
                            tempSources.firstOrNull()?.let { first ->
                                PdfHelper.savePdfBytesToLibrary(getApplication(), first.readBytes(), pdfs.first().fileName)
                            }
                        }
                    } finally {
                        tempSources.forEach { runCatching { it.delete() } }
                    }
                }
                val book = StudyBookEntity(
                    title = generated.bookTitle,
                    subject = generated.subject,
                    fileName = storedFileName,
                    fileSizeBytes = pdfs.sumOf { it.fileSizeBytes },
                    pageCount = pdfs.sumOf { it.pageCount },
                    summary = generated.bookSummary,
                    chapterCount = generated.chapterCount,
                    accentKey = generated.accentKey,
                    localFilePath = savedLocalPath,
                    assignedTerm = cleanAssignedTerm,
                    teacherCoveredTopics = cleanCovered
                )

                val savedBookId = repository.saveGeneratedPlan(
                    meta = meta,
                    book = book,
                    tasks = generated.tasks
                )
                FirestoreAppDataSync.upsertPlanMeta(getApplication(), meta)
                FirestoreAppDataSync.upsertBook(getApplication(), book.copy(id = savedBookId))
                val latestBookTasks = repository.getTasksSnapshot().filter { it.bookId == savedBookId }
                FirestoreAppDataSync.upsertTasksBatch(getApplication(), latestBookTasks)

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
        if (!task.isCompleted && !task.examPassed) {
            _uiState.update {
                it.copy(
                    statusBanner = "Pass the 15-question exam (70%+) to finish \"${task.title}\"!"
                )
            }
            startMandatoryExamForTask(task)
            return
        }
        val updated = task.copy(isCompleted = !task.isCompleted)
        viewModelScope.launch {
            repository.toggleTask(task.id, updated.isCompleted)
            FirestoreAppDataSync.upsertTask(getApplication(), updated)
        }
    }

    fun toggleChapterTeacherCovered(bookId: Long, chapterName: String, covered: Boolean) {
        val cleanChapter = chapterName.trim().ifBlank { "General" }
        viewModelScope.launch {
            repository.setChapterTeacherCovered(bookId, cleanChapter, covered)
            syncBookTeacherProgressToCloud(bookId)
            _uiState.update {
                it.copy(
                    statusBanner = if (covered) {
                        "Marked \"$cleanChapter\" as done by teacher."
                    } else {
                        "Unmarked \"$cleanChapter\" as teacher-done."
                    }
                )
            }
        }
    }

    fun toggleTaskTeacherCovered(task: StudyTaskEntity) {
        val nextCovered = !task.teacherCovered
        viewModelScope.launch {
            repository.setTaskTeacherCovered(task.id, nextCovered)
            syncBookTeacherProgressToCloud(task.bookId, listOf(task.id))
            _uiState.update {
                it.copy(
                    statusBanner = if (nextCovered) {
                        "Marked \"${task.title}\" as done by teacher."
                    } else {
                        "Unmarked \"${task.title}\" as teacher-done."
                    }
                )
            }
        }
    }

    fun setAllChaptersTeacherCovered(bookId: Long, covered: Boolean) {
        viewModelScope.launch {
            repository.setBookAllChaptersTeacherCovered(bookId, covered)
            syncBookTeacherProgressToCloud(bookId)
            _uiState.update {
                it.copy(
                    statusBanner = if (covered) {
                        "Marked all chapters in this book as done by teacher."
                    } else {
                        "Cleared teacher-done marks for this book."
                    }
                )
            }
        }
    }

    fun prioritizeTeacherCoveredChapters(bookId: Long) {
        viewModelScope.launch {
            val book = repository.getBooksSnapshot().firstOrNull { it.id == bookId } ?: return@launch
            val bookTasks = repository.getTasksSnapshot().filter { it.bookId == bookId }
            if (bookTasks.size <= 1) return@launch
            val totalWeeks = (_uiState.value.planMeta?.totalWeeks ?: 36).coerceIn(4, 104)
            val numTerms = _uiState.value.reminderSettings.numberOfTerms.coerceIn(1, 4)
            val reordered = ChapterProgressHelper.prioritizeTeacherCoveredTasks(
                tasks = bookTasks,
                totalWeeks = totalWeeks,
                numberOfTerms = numTerms,
                assignedTerm = book.assignedTerm
            )
            val originalById = bookTasks.associateBy { it.id }
            val changed = reordered.filter { updated ->
                val prev = originalById[updated.id]
                prev != null && (prev.weekNumber != updated.weekNumber || prev.term != updated.term)
            }
            if (changed.isEmpty()) {
                _uiState.update {
                    it.copy(statusBanner = "Teacher-done chapters are already scheduled first!")
                }
                return@launch
            }
            repository.updateTasks(changed)
            FirestoreAppDataSync.upsertTasksBatch(getApplication(), changed)
            runCatching { StudyReminderScheduler.rescheduleAll(getApplication()) }
            _uiState.update {
                it.copy(
                    statusBanner = "Moved teacher-done chapters to the start of \"${book.title}\"."
                )
            }
        }
    }

    private suspend fun syncBookTeacherProgressToCloud(
        bookId: Long,
        onlyTaskIds: List<Long>? = null
    ) {
        val allBookTasks = repository.getTasksSnapshot().filter { it.bookId == bookId }
        val summary = ChapterProgressHelper.buildTeacherCoveredTopicsSummary(allBookTasks)
        repository.updateBookTeacherCoveredTopics(bookId, summary)
        val updatedBook = repository.getBooksSnapshot().firstOrNull { it.id == bookId }
        if (updatedBook != null) {
            FirestoreAppDataSync.upsertBook(getApplication(), updatedBook.copy(teacherCoveredTopics = summary))
        }
        val tasksToSync = if (onlyTaskIds != null) {
            val idSet = onlyTaskIds.toSet()
            allBookTasks.filter { it.id in idSet }
        } else {
            allBookTasks
        }
        FirestoreAppDataSync.upsertTasksBatch(getApplication(), tasksToSync)
    }

    fun deleteBook(book: StudyBookEntity) {
        viewModelScope.launch {
            val taskIdsToRemove = repository.getTasksSnapshot()
                .filter { it.bookId == book.id }
                .map { it.id }
            PdfHelper.deleteLocalPdf(book.localFilePath)
            repository.deleteBook(book.id)
            FirestoreAppDataSync.deleteBookAndTasks(getApplication(), book.id, taskIdsToRemove)
            if (repository.getBooksSnapshot().isEmpty()) {
                FirestoreAppDataSync.deletePlanMeta(getApplication())
            }
            _uiState.update {
                it.copy(statusBanner = "Removed \"${book.title}\" and its sessions from your plan.")
            }
        }
    }

    fun mergeLibraryBooks(books: List<StudyBookEntity>, outputTitle: String) {
        val files = books.mapNotNull { book ->
            book.localFilePath?.takeIf { it.isNotBlank() }?.let { File(it) }
        }.filter { it.exists() && it.length() > 0L }
        if (files.size < 2) {
            _uiState.update {
                it.copy(statusBanner = "Select at least 2 books stored on this device to merge them.")
            }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(pdfMergeInProgress = true) }
            val result = PdfHelper.mergePdfFiles(getApplication(), files, outputTitle)
            result.onSuccess { merged ->
                _uiState.update {
                    it.copy(
                        pdfMergeInProgress = false,
                        mergedPdfResult = merged,
                        statusBanner = "Merged ${files.size} PDFs into \"${merged.fileName}\" (${merged.pageCount} pages)."
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        pdfMergeInProgress = false,
                        statusBanner = err.message ?: "Failed to merge selected PDFs."
                    )
                }
            }
        }
    }

    fun mergeDevicePdfUris(uris: List<Uri>, outputTitle: String) {
        if (uris.size < 2) {
            _uiState.update { it.copy(statusBanner = "Select at least 2 PDF files to merge.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(pdfMergeInProgress = true) }
            val result = PdfHelper.mergePdfUris(getApplication(), uris, outputTitle)
            result.onSuccess { merged ->
                _uiState.update {
                    it.copy(
                        pdfMergeInProgress = false,
                        mergedPdfResult = merged,
                        statusBanner = "Merged ${uris.size} PDFs into \"${merged.fileName}\" (${merged.pageCount} pages)."
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        pdfMergeInProgress = false,
                        statusBanner = err.message ?: "Failed to merge device PDFs."
                    )
                }
            }
        }
    }

    fun dismissMergedPdfResult() {
        _uiState.update { it.copy(mergedPdfResult = null) }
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
                    FirestoreAppDataSync.upsertTask(getApplication(), task.copy(aiExplanation = result))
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
        startMandatoryExamForTask(task)
    }

    private fun startMandatoryExamForTask(task: StudyTaskEntity) {
        val language = _uiState.value.preferredLanguage
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    examSheetState = ExamSheetState.Loading(
                        if (language == StudyLanguage.ARABIC) "جاري إعداد امتحان صعب (15 سؤال: 10 اختياري + 5 مقالي)..."
                        else "Building 15-question exam (10 MCQ + 5 Essay)..."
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
                val gradedExam = examSnapshot.copy(isGrading = false, essayGrades = grades)
                _uiState.update { current ->
                    val latest = current.examSheetState as? ExamSheetState.Active ?: return@update current
                    current.copy(
                        examSheetState = ExamSheetState.Active(
                            latest.exam.copy(isGrading = false, essayGrades = grades)
                        )
                    )
                }
                val gatedId = gradedExam.gatedTaskId
                if (gatedId != null) {
                    val pct = (gradedExam.scorePercent * 100f).toInt().coerceIn(0, 100)
                    val passed = gradedExam.isPassed
                    val existingTask = repository.getTasksSnapshot().firstOrNull { it.id == gatedId }
                    if (existingTask != null) {
                        val updatedTask = existingTask.copy(
                            isCompleted = if (passed) true else existingTask.isCompleted,
                            examPassed = existingTask.examPassed || passed,
                            lastExamScorePercent = maxOf(existingTask.lastExamScorePercent, pct)
                        )
                        repository.updateTaskExamResult(
                            taskId = gatedId,
                            completed = updatedTask.isCompleted,
                            examPassed = updatedTask.examPassed,
                            scorePercent = updatedTask.lastExamScorePercent
                        )
                        FirestoreAppDataSync.upsertTask(getApplication(), updatedTask)
                        _uiState.update {
                            it.copy(
                                statusBanner = if (passed) {
                                    "Passed with $pct%! \"${existingTask.title}\" is now completed."
                                } else {
                                    "Scored $pct% — need ${gradedExam.passThresholdPercent}% to complete this task. Review & retake!"
                                }
                            )
                        }
                    }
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
        val currentSnapshot = _uiState.value
        if (currentSnapshot.coachReplyState is CoachReplyState.Loading ||
            currentSnapshot.coachReplyState is CoachReplyState.Streaming
        ) {
            return
        }
        val pendingImage = currentSnapshot.coachPendingImage
        val pendingPdf = currentSnapshot.coachPendingPdf
        val sessionId = currentSnapshot.activeCoachSessionId.ifBlank { "default" }
        val clean = prompt.trim()
        if (clean.isEmpty() && pendingImage == null && pendingPdf == null) return
        val displayPrompt = buildString {
            if (pendingPdf != null) append("📄 ${pendingPdf.fileName}\n")
            if (pendingImage != null) append("📷 ")
            when {
                clean.isNotEmpty() -> append(clean)
                pendingImage != null -> append("Explain this photo")
                pendingPdf != null -> append("Summarize and explain this PDF")
            }
        }
        val useSearch = currentSnapshot.coachWebSearchEnabled
        val canEditPlan = currentSnapshot.coachCanEditPlan
        val priorHistory = currentSnapshot.coachMessages.filter { it.sessionId == sessionId }
        _uiState.update {
            it.copy(
                coachPendingImage = null,
                coachPendingPdf = null,
                coachImageGenState = VisualPhotoState.Idle,
                coachReplyState = CoachReplyState.Loading
            )
        }

        viewModelScope.launch {
            val userMsgId = repository.addCoachMessage(
                role = "user",
                content = displayPrompt,
                sessionId = sessionId,
                attachmentName = pendingPdf?.fileName
            )
            if (userMsgId > 0L) {
                FirestoreAppDataSync.upsertCoachMessage(
                    getApplication(),
                    com.example.data.local.CoachMessageEntity(
                        id = userMsgId,
                        role = "user",
                        content = displayPrompt,
                        sessionId = sessionId,
                        attachmentName = pendingPdf?.fileName
                    )
                )
            }
            try {
                ensureFirebaseReady()
                val state = _uiState.value

                val profileContext = SchedulePreferences.formatStudentProfileForPrompt(
                    state.studentProfile,
                    state.reminderSettings
                )

                // Check if the user is asking AI Coach to edit their study plan (when permitted)
                if (canEditPlan && pendingImage == null && pendingPdf == null &&
                    CoachPlanEditor.looksLikePlanEditIntent(clean, priorHistory)
                ) {
                    val currentMeta = repository.getPlanMetaSnapshot()
                    val currentBooks = repository.getBooksSnapshot()
                    val currentTasks = repository.getTasksSnapshot()

                    val decisionResult = runCatching {
                        runWithAppCheckRetry {
                            coachPlanEditor.analyzeEditRequest(
                                userMessage = clean,
                                language = state.preferredLanguage,
                                meta = currentMeta,
                                books = currentBooks,
                                tasks = currentTasks,
                                recentMessages = priorHistory,
                                studentProfileContext = profileContext
                            )
                        }
                    }

                    if (decisionResult.isFailure) {
                        val err = decisionResult.exceptionOrNull()!!
                        if (err is CancellationException && err !is TimeoutCancellationException) throw err
                        if (isAppCheckError(err)) throw err
                        Log.e(TAG, "Plan editor request failed", err)
                        val honestFail = if (state.preferredLanguage == StudyLanguage.ARABIC) {
                            "تعذر تطبيق التعديل على خطتك الآن (${formatAiErrorMessage(err)}). لم يتم تغيير أي مهمة في الخطة — حاول مرة أخرى أو اكتب اسم المهمة ورقم الأسبوع بدقة."
                        } else {
                            "I couldn't apply that edit right now (${formatAiErrorMessage(err)}). Nothing in your plan was changed — please try again with the exact task title and week number."
                        }
                        val errMsgId = repository.addCoachMessage("model", honestFail, sessionId = sessionId)
                        if (errMsgId > 0L) {
                            FirestoreAppDataSync.upsertCoachMessage(
                                getApplication(),
                                com.example.data.local.CoachMessageEntity(
                                    id = errMsgId,
                                    role = "model",
                                    content = honestFail,
                                    sessionId = sessionId
                                )
                            )
                        }
                        _uiState.update { it.copy(coachReplyState = CoachReplyState.Idle) }
                        return@launch
                    }

                    val decision = decisionResult.getOrNull()
                    if (decision != null && decision.isPlanEditRequest) {
                        if (decision.operations.isNotEmpty()) {
                            val plan = CoachPlanEditor.computePlanEditChanges(
                                currentMeta = currentMeta,
                                books = currentBooks,
                                currentTasks = currentTasks,
                                operations = decision.operations,
                                currentDailyStudyMinutes = state.reminderSettings.maxDailyStudyMinutes
                            )
                            if (plan.changeSummaries.isNotEmpty()) {
                                lastCoachEditSnapshot = CoachEditSnapshot(
                                    meta = currentMeta,
                                    tasks = currentTasks,
                                    maxDailyStudyMinutes = state.reminderSettings.maxDailyStudyMinutes
                                )
                                plan.updatedMeta?.let {
                                    repository.upsertPlanMeta(it)
                                    FirestoreAppDataSync.upsertPlanMeta(getApplication(), it)
                                }
                                plan.updatedDailyStudyMinutes?.let { newDailyMins ->
                                    val updatedSettings = _uiState.value.reminderSettings.copy(
                                        maxDailyStudyMinutes = newDailyMins.coerceIn(30, 600)
                                    )
                                    SchedulePreferences.saveReminderSettings(getApplication(), updatedSettings)
                                    _uiState.update { it.copy(reminderSettings = updatedSettings) }
                                    FirestoreAppDataSync.upsertSettings(getApplication())
                                }
                                plan.tasksToUpdate.forEach {
                                    repository.updateTask(it)
                                    FirestoreAppDataSync.upsertTask(getApplication(), it)
                                }
                                plan.tasksToInsert.forEach {
                                    val insertedId = repository.insertTask(it)
                                    FirestoreAppDataSync.upsertTask(getApplication(), it.copy(id = insertedId))
                                }
                                plan.taskIdsToDelete.forEach {
                                    repository.deleteTask(it)
                                    FirestoreAppDataSync.deleteTask(getApplication(), it)
                                }
                                runCatching { StudyReminderScheduler.rescheduleAll(getApplication()) }

                                val confirmation = decision.replyMessage.ifBlank {
                                    "Done! I updated your study plan (${plan.changeSummaries.size} change${if (plan.changeSummaries.size == 1) "" else "s"})."
                                }
                                val diffJson = plan.diff.takeIf { it.entries.isNotEmpty() }?.toJson()
                                val msgId = repository.addCoachMessage(
                                    role = "model",
                                    content = confirmation,
                                    planDiffJson = diffJson,
                                    sessionId = sessionId
                                )
                                if (msgId > 0L) {
                                    FirestoreAppDataSync.upsertCoachMessage(
                                        getApplication(),
                                        com.example.data.local.CoachMessageEntity(
                                            id = msgId,
                                            role = "model",
                                            content = confirmation,
                                            planDiffJson = diffJson,
                                            sessionId = sessionId
                                        )
                                    )
                                }
                                _uiState.update { current ->
                                    current.copy(
                                        coachReplyState = CoachReplyState.Idle,
                                        coachPlanEditsByMessage = current.coachPlanEditsByMessage + (msgId to plan.changeSummaries),
                                        coachPlanDiffsByMessage = if (plan.diff.entries.isNotEmpty()) {
                                            current.coachPlanDiffsByMessage + (msgId to plan.diff)
                                        } else {
                                            current.coachPlanDiffsByMessage
                                        },
                                        undoableCoachEditMessageId = msgId,
                                        statusBanner = "Plan updated by AI Coach (${plan.changeSummaries.size} change${if (plan.changeSummaries.size == 1) "" else "s"})."
                                    )
                                }
                                return@launch
                            } else {
                                // CRITICAL: Never post decision.replyMessage claiming edits worked when 0 DB rows changed!
                                val noMatchMsg = if (state.preferredLanguage == StudyLanguage.ARABIC) {
                                    if (currentBooks.isEmpty()) {
                                        "لم يتم تعديل الخطة لأنه لا توجد كتب مرفوعة بعد. ارفع ملف PDF أولاً ثم أخبرني بالتعديل المطلوب."
                                    } else {
                                        "لم أتمكن من تطبيق أي تعديل فعلي على الخطة (لم أجد مهمة مطابقة أو القيمة الجديدة مطابقة للحالية). من فضلك اذكر اسم المهمة ورقم الأسبوع بدقة."
                                    }
                                } else {
                                    if (currentBooks.isEmpty()) {
                                        "Nothing was changed because you haven't uploaded any PDF books yet. Upload a PDF first, then ask me to edit your plan."
                                    } else {
                                        "No changes were applied to your plan — I couldn't match a specific task or the value was already the same. Please tell me the exact task title and week number."
                                    }
                                }
                                val replyId = repository.addCoachMessage("model", noMatchMsg, sessionId = sessionId)
                                if (replyId > 0L) {
                                    FirestoreAppDataSync.upsertCoachMessage(
                                        getApplication(),
                                        com.example.data.local.CoachMessageEntity(
                                            id = replyId,
                                            role = "model",
                                            content = noMatchMsg,
                                            sessionId = sessionId
                                        )
                                    )
                                }
                                _uiState.update { it.copy(coachReplyState = CoachReplyState.Idle) }
                                return@launch
                            }
                        }
                        if (decision.replyMessage.isNotBlank()) {
                            val replyId = repository.addCoachMessage("model", decision.replyMessage, sessionId = sessionId)
                            if (replyId > 0L) {
                                FirestoreAppDataSync.upsertCoachMessage(
                                    getApplication(),
                                    com.example.data.local.CoachMessageEntity(
                                        id = replyId,
                                        role = "model",
                                        content = decision.replyMessage,
                                        sessionId = sessionId
                                    )
                                )
                            }
                            _uiState.update { it.copy(coachReplyState = CoachReplyState.Idle) }
                            return@launch
                        }
                    }
                }

                val result = runWithAppCheckRetry {
                    aiService.chatCoachWithExtras(
                        userMessage = clean,
                        attachedImage = pendingImage,
                        attachedPdf = pendingPdf,
                        useGoogleSearch = useSearch,
                        language = state.preferredLanguage,
                        books = state.books,
                        tasks = state.tasks,
                        teacherLessons = state.teacherLessons,
                        recentMessages = priorHistory,
                        canEditPlan = canEditPlan,
                        studentProfileContext = profileContext,
                        onChunk = { partial ->
                            _uiState.update { it.copy(coachReplyState = CoachReplyState.Streaming(partial)) }
                        }
                    )
                }
                if (result.text.isNotBlank()) {
                    val imageUrlsJson = CoachImageHelper.toJson(result.imageUrls)
                    val msgId = repository.addCoachMessage(
                        role = "model",
                        content = result.text,
                        sessionId = sessionId,
                        imageUrlsJson = imageUrlsJson
                    )
                    if (msgId > 0L) {
                        FirestoreAppDataSync.upsertCoachMessage(
                            getApplication(),
                            com.example.data.local.CoachMessageEntity(
                                id = msgId,
                                role = "model",
                                content = result.text,
                                sessionId = sessionId,
                                imageUrlsJson = imageUrlsJson
                            )
                        )
                    }
                    _uiState.update { current ->
                        var nextSources = current.coachSourcesByMessage
                        var nextNotes = current.coachNotesByMessage
                        var nextWebImages = current.coachWebImagesByMessage
                        if (msgId > 0L && result.sources.isNotEmpty()) {
                            nextSources = nextSources + (msgId to result.sources)
                        }
                        if (msgId > 0L && !result.note.isNullOrBlank()) {
                            nextNotes = nextNotes + (msgId to result.note)
                        }
                        if (msgId > 0L && result.imageUrls.isNotEmpty()) {
                            nextWebImages = nextWebImages + (msgId to result.imageUrls)
                        }
                        current.copy(
                            coachReplyState = CoachReplyState.Idle,
                            coachSourcesByMessage = nextSources,
                            coachNotesByMessage = nextNotes,
                            coachWebImagesByMessage = nextWebImages
                        )
                    }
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
        val sessionId = _uiState.value.activeCoachSessionId.ifBlank { "default" }
        viewModelScope.launch {
            repository.clearCoachSession(sessionId)
            FirestoreAppDataSync.deleteCoachSessionMessages(getApplication(), sessionId)
        }
    }

    private fun commitActiveTimerElapsed(syncToCloud: Boolean) {
        if (timerSessionStartElapsedMs <= 0L) return
        val elapsedTotalSec = ((SystemClock.elapsedRealtime() - timerSessionStartElapsedMs) / 1000L).coerceAtLeast(0L)
        val deltaSec = (elapsedTotalSec - timerLastCommittedSeconds).coerceAtLeast(0L).toInt()
        if (deltaSec > 0) {
            timerLastCommittedSeconds += deltaSec
            val todayKey = DailyScheduleEngine.dayKeyFromMillis(System.currentTimeMillis())
            val prev = SchedulePreferences.loadStudiedSecondsForDate(getApplication(), todayKey)
            val updated = (prev + deltaSec).coerceAtMost(86_400)
            SchedulePreferences.saveStudiedSecondsForDate(getApplication(), todayKey, updated)
            _uiState.update { it.copy(studiedSecondsToday = updated) }
            if (syncToCloud) {
                viewModelScope.launch { FirestoreAppDataSync.upsertSettings(getApplication()) }
            }
        }
    }

    fun setFocusMinutes(minutes: Int) {
        if (_uiState.value.focusTimer.isRunning) {
            commitActiveTimerElapsed(syncToCloud = true)
        }
        timerJob?.cancel()
        timerSessionStartElapsedMs = 0L
        timerLastCommittedSeconds = 0L
        val safeMins = minutes.coerceIn(1, 180)
        _uiState.update {
            it.copy(
                focusTimer = FocusTimerState(
                    selectedMinutes = safeMins,
                    remainingSeconds = safeMins * 60,
                    isRunning = false,
                    endElapsedRealtimeMs = 0L,
                    remainingMsWhenPaused = safeMins * 60L * 1000L
                )
            )
        }
    }

    fun toggleFocusTimer() {
        val current = _uiState.value.focusTimer
        if (current.isRunning) {
            val remainingMs = (current.endElapsedRealtimeMs - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
            commitActiveTimerElapsed(syncToCloud = true)
            timerJob?.cancel()
            timerSessionStartElapsedMs = 0L
            timerLastCommittedSeconds = 0L
            _uiState.update {
                it.copy(
                    focusTimer = current.copy(
                        remainingSeconds = ((remainingMs + 999L) / 1000L).toInt(),
                        remainingMsWhenPaused = remainingMs,
                        endElapsedRealtimeMs = 0L,
                        isRunning = false
                    )
                )
            }
        } else {
            val baseRemainingMs = if (current.remainingMsWhenPaused > 0L) {
                current.remainingMsWhenPaused
            } else {
                current.selectedMinutes * 60L * 1000L
            }
            val nowElapsed = SystemClock.elapsedRealtime()
            val endElapsed = nowElapsed + baseRemainingMs
            timerSessionStartElapsedMs = nowElapsed
            timerLastCommittedSeconds = 0L
            _uiState.update {
                it.copy(
                    focusTimer = current.copy(
                        remainingSeconds = ((baseRemainingMs + 999L) / 1000L).toInt(),
                        endElapsedRealtimeMs = endElapsed,
                        remainingMsWhenPaused = baseRemainingMs,
                        isRunning = true
                    )
                )
            }
            timerJob?.cancel()
            timerJob = viewModelScope.launch {
                var ticksSinceSync = 0
                while (_uiState.value.focusTimer.isRunning) {
                    delay(250L)
                    val remainingMs = (_uiState.value.focusTimer.endElapsedRealtimeMs - SystemClock.elapsedRealtime())
                        .coerceAtLeast(0L)
                    val displaySeconds = ((remainingMs + 999L) / 1000L).toInt()
                    ticksSinceSync++
                    if (remainingMs <= 0L) {
                        commitActiveTimerElapsed(syncToCloud = true)
                        timerSessionStartElapsedMs = 0L
                        timerLastCommittedSeconds = 0L
                        _uiState.update { state ->
                            state.copy(
                                focusTimer = state.focusTimer.copy(
                                    remainingSeconds = 0,
                                    remainingMsWhenPaused = 0L,
                                    endElapsedRealtimeMs = 0L,
                                    isRunning = false
                                ),
                                statusBanner = "Focus session complete! Great work."
                            )
                        }
                        break
                    } else {
                        if (ticksSinceSync >= 60) { // Every ~15 seconds commit locally & sync
                            ticksSinceSync = 0
                            commitActiveTimerElapsed(syncToCloud = false)
                        }
                        _uiState.update { state ->
                            if (state.focusTimer.remainingSeconds == displaySeconds) {
                                state
                            } else {
                                state.copy(
                                    focusTimer = state.focusTimer.copy(remainingSeconds = displaySeconds)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    fun resetFocusTimer() {
        if (_uiState.value.focusTimer.isRunning) {
            commitActiveTimerElapsed(syncToCloud = true)
        }
        timerJob?.cancel()
        timerSessionStartElapsedMs = 0L
        timerLastCommittedSeconds = 0L
        val safeMins = _uiState.value.focusTimer.selectedMinutes.coerceIn(1, 180)
        _uiState.update {
            it.copy(
                focusTimer = it.focusTimer.copy(
                    remainingSeconds = safeMins * 60,
                    remainingMsWhenPaused = safeMins * 60L * 1000L,
                    endElapsedRealtimeMs = 0L,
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
