package com.example.auth

import android.content.Context
import android.util.Log
import com.example.data.local.CoachMessageEntity
import com.example.data.local.FlashcardEntity
import com.example.data.local.ReminderSettings
import com.example.data.local.SchedulePreferences
import com.example.data.local.StudentRoutineProfile
import com.example.data.local.StudyBookEntity
import com.example.data.local.StudyPlanMetaEntity
import com.example.data.local.StudyTaskEntity
import com.example.data.repository.StudyRepository
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.tasks.await

data class CloudSyncOutcome(
    val restoredCount: Int = 0,
    val backedUpCount: Int = 0,
    val restoredLanguageName: String? = null,
    val restoredSettings: Boolean = false
)

/**
 * Automatically backs up and restores all student study data in Firebase Firestore
 * under /users/{uid}/... so accounts, PDFs (metadata/summaries), study plans, tasks,
 * completion progress, AI explanations, teacher lessons, reminder settings, AI Coach chat,
 * preferences, and compressed profile avatars survive app updates, deletion, or reinstalls.
 */
object FirestoreAppDataSync {
    private const val TAG = "FirestoreAppDataSync"
    private const val USERS = "users"
    private const val APP_DATA = "appData"
    private const val BOOKS = "books"
    private const val TASKS = "tasks"
    private const val COACH_MESSAGES = "coachMessages"
    private const val FLASHCARDS = "flashcards"

    private const val DOC_PLAN_META = "planMeta"
    private const val DOC_SETTINGS = "settings"
    private const val DOC_AVATAR = "avatar"

    private val VALID_TERMS = setOf("TERM_1", "TERM_2", "TERM_3", "TERM_4", "REVIEW")
    private val VALID_BOOK_TERMS = setOf("ALL", "TERM_1", "TERM_2", "TERM_3", "TERM_4")
    private val VALID_TYPES = setOf("LEARN", "PRACTICE", "REVIEW", "MILESTONE")
    private val VALID_PRIORITIES = setOf("CORE", "HIGH", "REVIEW")
    private val VALID_LANGUAGES = setOf("AUTO", "ARABIC", "ENGLISH")
    private val VALID_GENDERS = setOf("", "male", "female", "other")

    private fun userRoot(context: Context): Pair<String, DocumentReference>? {
        val uid = EmailAuthHelper.getCurrentUser(context)?.uid?.takeIf { it.isNotBlank() } ?: return null
        val db: FirebaseFirestore = FirestoreUserSync.getDb(context) ?: return null
        return uid to db.collection(USERS).document(uid)
    }

    private fun safeDocId(localId: Long): String? = localId.takeIf { it > 0L }?.toString()

    suspend fun upsertPlanMeta(context: Context, meta: StudyPlanMetaEntity) {
        val (uid, root) = userRoot(context) ?: return
        runSafely("upsertPlanMeta") {
            root.collection(APP_DATA).document(DOC_PLAN_META).set(buildPlanMetaMap(uid, meta)).await()
        }
    }

    suspend fun deletePlanMeta(context: Context) {
        val (_, root) = userRoot(context) ?: return
        runSafely("deletePlanMeta") {
            root.collection(APP_DATA).document(DOC_PLAN_META).delete().await()
        }
    }

    suspend fun upsertSettings(context: Context) {
        val (uid, root) = userRoot(context) ?: return
        val settings = SchedulePreferences.loadReminderSettings(context)
        val profile = SchedulePreferences.loadStudentRoutineProfile(context)
        val canEdit = SchedulePreferences.loadCoachCanEditPlan(context)
        val lang = SchedulePreferences.loadPreferredLanguageName(context)
        val lessonsJson = SchedulePreferences.loadTeacherLessonsRawJson(context).take(100_000)
        val (studiedDateKey, studiedSecs) = SchedulePreferences.loadStudiedSecondsRaw(context)
        runSafely("upsertSettings") {
            root.collection(APP_DATA).document(DOC_SETTINGS).set(
                mapOf(
                    "userId" to uid,
                    "dailyEnabled" to settings.dailyEnabled,
                    "alarmStyle" to settings.alarmStyle,
                    "dailyHour" to settings.dailyHour.coerceIn(0, 23),
                    "dailyMinute" to settings.dailyMinute.coerceIn(0, 59),
                    "teacherRemindersEnabled" to settings.teacherRemindersEnabled,
                    "planStartDateMillis" to settings.planStartDateMillis.coerceAtLeast(0L),
                    "maxDailyStudyMinutes" to settings.maxDailyStudyMinutes.coerceIn(30, 600),
                    "wakeUpAlarmEnabled" to settings.wakeUpAlarmEnabled,
                    "wakeUpHour" to settings.wakeUpHour.coerceIn(0, 23),
                    "wakeUpMinute" to settings.wakeUpMinute.coerceIn(0, 59),
                    "sleepAlarmEnabled" to settings.sleepAlarmEnabled,
                    "sleepHour" to settings.sleepHour.coerceIn(0, 23),
                    "sleepMinute" to settings.sleepMinute.coerceIn(0, 59),
                    "studyYearEndDateMillis" to settings.studyYearEndDateMillis.coerceAtLeast(0L),
                    "numberOfTerms" to settings.numberOfTerms.coerceIn(1, 4),
                    "missedTaskReminderEnabled" to settings.missedTaskReminderEnabled,
                    "missedTaskHour" to settings.missedTaskHour.coerceIn(0, 23),
                    "missedTaskMinute" to settings.missedTaskMinute.coerceIn(0, 59),
                    "flashcardReminderEnabled" to settings.flashcardReminderEnabled,
                    "flashcardHour" to settings.flashcardHour.coerceIn(0, 23),
                    "flashcardMinute" to settings.flashcardMinute.coerceIn(0, 59),
                    "gender" to (profile.gender.lowercase().takeIf { it in VALID_GENDERS } ?: ""),
                    "age" to profile.age.coerceIn(8, 99),
                    "onboardingCompleted" to profile.onboardingCompleted,
                    "coachCanEditPlan" to canEdit,
                    "preferredLanguage" to (lang.takeIf { it in VALID_LANGUAGES } ?: "AUTO"),
                    "lessonsJson" to lessonsJson,
                    "studiedSecondsDateKey" to studiedDateKey.take(20),
                    "studiedSecondsToday" to studiedSecs.coerceIn(0, 86_400),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        }
    }

    suspend fun upsertAvatar(context: Context, accountStore: LocalAccountStore, avatarPath: String?) {
        val (uid, root) = userRoot(context) ?: return
        if (avatarPath.isNullOrBlank()) {
            deleteAvatar(context)
            return
        }
        val b64 = accountStore.encodeAvatarForCloud(avatarPath) ?: return
        runSafely("upsertAvatar") {
            root.collection(APP_DATA).document(DOC_AVATAR).set(
                mapOf(
                    "userId" to uid,
                    "imageBase64" to b64,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        }
    }

    suspend fun deleteAvatar(context: Context) {
        val (_, root) = userRoot(context) ?: return
        runSafely("deleteAvatar") {
            root.collection(APP_DATA).document(DOC_AVATAR).delete().await()
        }
    }

    suspend fun upsertBook(context: Context, book: StudyBookEntity) {
        val (uid, root) = userRoot(context) ?: return
        val docId = safeDocId(book.id) ?: return
        runSafely("upsertBook") {
            root.collection(BOOKS).document(docId).set(buildBookMap(uid, book)).await()
        }
    }

    suspend fun deleteBookAndTasks(context: Context, bookId: Long, taskIdsToDelete: List<Long>) {
        val (_, root) = userRoot(context) ?: return
        val docId = safeDocId(bookId) ?: return
        runSafely("deleteBookAndTasks") {
            val db = FirestoreUserSync.getDb(context) ?: return@runSafely
            val taskRefs = taskIdsToDelete.mapNotNull { tid ->
                safeDocId(tid)?.let { root.collection(TASKS).document(it) }
            }
            val allRefs = taskRefs + root.collection(BOOKS).document(docId)
            allRefs.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { batch.delete(it) }
                batch.commit().await()
            }
        }
    }

    suspend fun upsertTask(context: Context, task: StudyTaskEntity) {
        val (uid, root) = userRoot(context) ?: return
        val docId = safeDocId(task.id) ?: return
        runSafely("upsertTask") {
            root.collection(TASKS).document(docId).set(buildTaskMap(uid, task)).await()
        }
    }

    suspend fun deleteTask(context: Context, taskId: Long) {
        val (_, root) = userRoot(context) ?: return
        val docId = safeDocId(taskId) ?: return
        runSafely("deleteTask") {
            root.collection(TASKS).document(docId).delete().await()
        }
    }

    suspend fun upsertTasksBatch(context: Context, tasks: List<StudyTaskEntity>) {
        val (uid, root) = userRoot(context) ?: return
        if (tasks.isEmpty()) return
        runSafely("upsertTasksBatch") {
            val db = FirestoreUserSync.getDb(context) ?: return@runSafely
            tasks.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { task ->
                    val docId = safeDocId(task.id) ?: return@forEach
                    batch.set(root.collection(TASKS).document(docId), buildTaskMap(uid, task))
                }
                batch.commit().await()
            }
        }
    }

    suspend fun replaceAllTasks(context: Context, tasks: List<StudyTaskEntity>) {
        val (_, root) = userRoot(context) ?: return
        runSafely("replaceAllTasks") {
            val db = FirestoreUserSync.getDb(context) ?: return@runSafely
            val existing = root.collection(TASKS).get().await()
            val keepIds = tasks.mapNotNull { safeDocId(it.id) }.toSet()
            val toDelete = existing.documents.filter { it.id !in keepIds }
            toDelete.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { batch.delete(it.reference) }
                batch.commit().await()
            }
            upsertTasksBatch(context, tasks)
        }
    }

    suspend fun upsertCoachMessage(context: Context, message: CoachMessageEntity) {
        val (uid, root) = userRoot(context) ?: return
        val docId = safeDocId(message.id) ?: return
        if (message.content.isBlank()) return
        runSafely("upsertCoachMessage") {
            root.collection(COACH_MESSAGES).document(docId).set(buildCoachMessageMap(uid, message)).await()
        }
    }

    suspend fun clearCoachMessages(context: Context) {
        val (_, root) = userRoot(context) ?: return
        runSafely("clearCoachMessages") {
            val docs = root.collection(COACH_MESSAGES).get().await().documents
            docs.chunked(400).forEach { chunk ->
                val db = FirestoreUserSync.getDb(context) ?: return@runSafely
                val batch = db.batch()
                chunk.forEach { batch.delete(it.reference) }
                batch.commit().await()
            }
        }
    }

    suspend fun deleteCoachSessionMessages(context: Context, sessionId: String) {
        val (_, root) = userRoot(context) ?: return
        val target = sessionId.ifBlank { "default" }
        runSafely("deleteCoachSessionMessages") {
            val docs = root.collection(COACH_MESSAGES).get().await().documents.filter { doc ->
                val docSession = doc.getString("sessionId")?.ifBlank { "default" } ?: "default"
                docSession == target
            }
            docs.chunked(400).forEach { chunk ->
                val db = FirestoreUserSync.getDb(context) ?: return@runSafely
                val batch = db.batch()
                chunk.forEach { batch.delete(it.reference) }
                batch.commit().await()
            }
        }
    }

    suspend fun upsertFlashcardsBatch(context: Context, cards: List<FlashcardEntity>) {
        val (uid, root) = userRoot(context) ?: return
        if (cards.isEmpty()) return
        runSafely("upsertFlashcardsBatch") {
            val db = FirestoreUserSync.getDb(context) ?: return@runSafely
            cards.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { card ->
                    val docId = safeDocId(card.id) ?: return@forEach
                    batch.set(root.collection(FLASHCARDS).document(docId), buildFlashcardMap(uid, card))
                }
                batch.commit().await()
            }
        }
    }

    suspend fun deleteFlashcard(context: Context, cardId: Long) {
        val (_, root) = userRoot(context) ?: return
        val docId = safeDocId(cardId) ?: return
        runSafely("deleteFlashcard") {
            root.collection(FLASHCARDS).document(docId).delete().await()
        }
    }

    /**
     * Runs once after login / app start:
     * - Isolates devices when a different Firebase user logs in (clears old local Room rows).
     * - Restores cloud profile, avatar, planMeta, books, tasks, coach history, and settings when local is empty.
     * - Backs up existing local data automatically when cloud is empty (seamless upgrade for current users).
     */
    suspend fun syncOrRestoreAll(
        context: Context,
        repository: StudyRepository,
        accountStore: LocalAccountStore,
        localAccount: LocalAccount
    ): CloudSyncOutcome {
        val (uid, root) = userRoot(context) ?: return CloudSyncOutcome()
        var restoredCount = 0
        var backedUpCount = 0
        var restoredLanguage: String? = null
        var restoredSettings = false

        try {
            val lastUid = SchedulePreferences.loadLastSyncedFirebaseUid(context)
            if (lastUid != null && lastUid != uid) {
                repository.clearAllUserLocalData()
                SchedulePreferences.saveTeacherLessonsRawJson(context, "[]")
                SchedulePreferences.saveReminderSettings(context, ReminderSettings())
                SchedulePreferences.saveStudentRoutineProfile(context, StudentRoutineProfile())
                SchedulePreferences.saveCoachCanEditPlan(context, true)
                SchedulePreferences.savePreferredLanguageName(context, "AUTO")
                SchedulePreferences.setSettingsInitializedLocally(context, false)
                restoredSettings = true
            }
            SchedulePreferences.saveLastSyncedFirebaseUid(context, uid)

            // 1. Restore compressed avatar if local avatar is missing; otherwise back up local avatar
            val avatarDoc = runCatching {
                root.collection(APP_DATA).document(DOC_AVATAR).get().await()
            }.getOrNull()
            val cloudAvatarB64 = avatarDoc?.getString("imageBase64")
            if (localAccount.avatarPath.isNullOrBlank() && !cloudAvatarB64.isNullOrBlank()) {
                if (accountStore.restoreAvatarFromBase64(localAccount.id, cloudAvatarB64) != null) {
                    restoredCount++
                }
            } else if (!localAccount.avatarPath.isNullOrBlank() && cloudAvatarB64.isNullOrBlank()) {
                upsertAvatar(context, accountStore, localAccount.avatarPath)
                backedUpCount++
            }

            // 2. Plan Meta + Books + Tasks
            val localMeta = repository.getPlanMetaSnapshot()
            val localBooks = repository.getBooksSnapshot()
            val localTasks = repository.getTasksSnapshot()

            val cloudMetaSnap = root.collection(APP_DATA).document(DOC_PLAN_META).get().await()
            val cloudBooksSnap = root.collection(BOOKS).get().await()
            val cloudTasksSnap = root.collection(TASKS).get().await()

            val cloudMeta = if (cloudMetaSnap.exists()) parsePlanMeta(cloudMetaSnap.data) else null
            val cloudBooks = cloudBooksSnap.documents.mapNotNull { parseBook(it.data) }
            val cloudTasks = cloudTasksSnap.documents.mapNotNull { parseTask(it.data) }

            if (localBooks.isEmpty() && cloudBooks.isNotEmpty()) {
                repository.restoreBooksAndTasks(cloudMeta, cloudBooks, cloudTasks)
                restoredCount += cloudBooks.size + cloudTasks.size + if (cloudMeta != null) 1 else 0
            } else if (localBooks.isNotEmpty() && cloudBooks.isEmpty()) {
                localMeta?.let { upsertPlanMeta(context, it); backedUpCount++ }
                localBooks.forEach { upsertBook(context, it); backedUpCount++ }
                upsertTasksBatch(context, localTasks)
                backedUpCount += localTasks.size
            }

            // 3. Coach Messages
            val localMessages = repository.getCoachMessagesSnapshot()
            val cloudMessagesSnap = root.collection(COACH_MESSAGES).get().await()
            val cloudMessages = cloudMessagesSnap.documents.mapNotNull { parseCoachMessage(it.data) }
            if (localMessages.isEmpty() && cloudMessages.isNotEmpty()) {
                repository.restoreCoachMessages(cloudMessages)
                restoredCount += cloudMessages.size
            } else if (localMessages.isNotEmpty() && cloudMessages.isEmpty()) {
                localMessages.forEach { upsertCoachMessage(context, it); backedUpCount++ }
            }

            // 3b. Daily Flashcards
            val localCards = repository.getFlashcardsSnapshot()
            val cloudCardsSnap = runCatching { root.collection(FLASHCARDS).get().await() }.getOrNull()
            val cloudCards = cloudCardsSnap?.documents?.mapNotNull { parseFlashcard(it.data) }.orEmpty()
            if (localCards.isEmpty() && cloudCards.isNotEmpty()) {
                repository.restoreFlashcards(cloudCards)
                restoredCount += cloudCards.size
            } else if (localCards.isNotEmpty() && cloudCards.isEmpty()) {
                upsertFlashcardsBatch(context, localCards)
                backedUpCount += localCards.size
            }

            // 4. Settings (teacher lessons, reminders, AI Coach edit permission, language)
            val cloudSettingsSnap = root.collection(APP_DATA).document(DOC_SETTINGS).get().await()
            val localLessons = SchedulePreferences.loadTeacherLessons(context)
            if (cloudSettingsSnap.exists()) {
                val cloudLessonsJson = cloudSettingsSnap.getString("lessonsJson").orEmpty()
                val shouldRestoreLessons = localLessons.isEmpty() && cloudLessonsJson.isNotBlank() && cloudLessonsJson != "[]"
                if (shouldRestoreLessons) {
                    SchedulePreferences.saveTeacherLessonsRawJson(context, cloudLessonsJson)
                    restoredSettings = true
                    restoredCount++
                }
                val curProfile = SchedulePreferences.loadStudentRoutineProfile(context)
                val cloudOnboardingDone = cloudSettingsSnap.getBoolean("onboardingCompleted") ?: false
                val localInitialized = SchedulePreferences.isSettingsInitializedLocally(context)
                val shouldRestoreFullSettings = !localInitialized ||
                    (localBooks.isEmpty() && cloudBooks.isNotEmpty()) ||
                    (!curProfile.onboardingCompleted && cloudOnboardingDone) ||
                    (lastUid != null && lastUid != uid)
                if (shouldRestoreFullSettings) {
                    val dailyEnabled = cloudSettingsSnap.getBoolean("dailyEnabled") ?: true
                    val alarmStyle = cloudSettingsSnap.getBoolean("alarmStyle") ?: false
                    val dailyHour = (cloudSettingsSnap.getLong("dailyHour") ?: 16L).toInt().coerceIn(0, 23)
                    val dailyMinute = (cloudSettingsSnap.getLong("dailyMinute") ?: 0L).toInt().coerceIn(0, 59)
                    val teacherEnabled = cloudSettingsSnap.getBoolean("teacherRemindersEnabled") ?: true
                    val startMillis = (cloudSettingsSnap.getLong("planStartDateMillis") ?: 0L).coerceAtLeast(0L)
                    val maxMins = (cloudSettingsSnap.getLong("maxDailyStudyMinutes") ?: 120L).toInt().coerceIn(30, 600)
                    val wakeEnabled = cloudSettingsSnap.getBoolean("wakeUpAlarmEnabled") ?: true
                    val wakeHour = (cloudSettingsSnap.getLong("wakeUpHour") ?: 7L).toInt().coerceIn(0, 23)
                    val wakeMinute = (cloudSettingsSnap.getLong("wakeUpMinute") ?: 0L).toInt().coerceIn(0, 59)
                    val sleepEnabled = cloudSettingsSnap.getBoolean("sleepAlarmEnabled") ?: true
                    val sleepHour = (cloudSettingsSnap.getLong("sleepHour") ?: 23L).toInt().coerceIn(0, 23)
                    val sleepMinute = (cloudSettingsSnap.getLong("sleepMinute") ?: 0L).toInt().coerceIn(0, 59)
                    val yearEndMillis = (cloudSettingsSnap.getLong("studyYearEndDateMillis") ?: 0L).coerceAtLeast(0L)
                    val numberOfTerms = (cloudSettingsSnap.getLong("numberOfTerms") ?: 3L).toInt().coerceIn(1, 4)
                    val missedEnabled = cloudSettingsSnap.getBoolean("missedTaskReminderEnabled") ?: true
                    val missedHour = (cloudSettingsSnap.getLong("missedTaskHour") ?: 21L).toInt().coerceIn(0, 23)
                    val missedMinute = (cloudSettingsSnap.getLong("missedTaskMinute") ?: 0L).toInt().coerceIn(0, 59)
                    val flashEnabled = cloudSettingsSnap.getBoolean("flashcardReminderEnabled") ?: true
                    val flashHour = (cloudSettingsSnap.getLong("flashcardHour") ?: 19L).toInt().coerceIn(0, 23)
                    val flashMinute = (cloudSettingsSnap.getLong("flashcardMinute") ?: 0L).toInt().coerceIn(0, 59)
                    val canEdit = cloudSettingsSnap.getBoolean("coachCanEditPlan") ?: true
                    val langName = cloudSettingsSnap.getString("preferredLanguage")?.takeIf { it in VALID_LANGUAGES }
                    val gender = cloudSettingsSnap.getString("gender")?.lowercase()?.takeIf { it in VALID_GENDERS }.orEmpty()
                    val age = (cloudSettingsSnap.getLong("age") ?: curProfile.age.toLong()).toInt().coerceIn(8, 99)
                    val cloudStudiedDate = cloudSettingsSnap.getString("studiedSecondsDateKey").orEmpty()
                    val cloudStudiedSecs = (cloudSettingsSnap.getLong("studiedSecondsToday") ?: 0L).toInt().coerceIn(0, 86_400)
                    if (cloudStudiedDate.isNotBlank() && cloudStudiedSecs > SchedulePreferences.loadStudiedSecondsForDate(context, cloudStudiedDate)) {
                        SchedulePreferences.saveStudiedSecondsForDate(context, cloudStudiedDate, cloudStudiedSecs)
                    }

                    val curSettings = SchedulePreferences.loadReminderSettings(context)
                    SchedulePreferences.saveReminderSettings(
                        context,
                        ReminderSettings(
                            dailyEnabled = dailyEnabled,
                            alarmStyle = alarmStyle,
                            dailyHour = dailyHour,
                            dailyMinute = dailyMinute,
                            teacherRemindersEnabled = teacherEnabled,
                            planStartDateMillis = if (startMillis > 0L) startMillis else curSettings.planStartDateMillis,
                            maxDailyStudyMinutes = maxMins,
                            wakeUpAlarmEnabled = wakeEnabled,
                            wakeUpHour = wakeHour,
                            wakeUpMinute = wakeMinute,
                            sleepAlarmEnabled = sleepEnabled,
                            sleepHour = sleepHour,
                            sleepMinute = sleepMinute,
                            studyYearEndDateMillis = if (yearEndMillis > 0L) yearEndMillis else curSettings.studyYearEndDateMillis,
                            numberOfTerms = numberOfTerms,
                            missedTaskReminderEnabled = missedEnabled,
                            missedTaskHour = missedHour,
                            missedTaskMinute = missedMinute,
                            flashcardReminderEnabled = flashEnabled,
                            flashcardHour = flashHour,
                            flashcardMinute = flashMinute
                        )
                    )
                    SchedulePreferences.saveStudentRoutineProfile(
                        context,
                        StudentRoutineProfile(
                            gender = gender,
                            age = age,
                            onboardingCompleted = cloudOnboardingDone || curProfile.onboardingCompleted
                        )
                    )
                    SchedulePreferences.saveCoachCanEditPlan(context, canEdit)
                    if (langName != null) {
                        SchedulePreferences.savePreferredLanguageName(context, langName)
                        restoredLanguage = langName
                    }
                    restoredSettings = true
                } else if (curProfile.onboardingCompleted && !cloudOnboardingDone) {
                    upsertSettings(context)
                    backedUpCount++
                }
            } else {
                upsertSettings(context)
                backedUpCount++
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Cloud sync/restore failed: ${e.message}", e)
        }

        return CloudSyncOutcome(
            restoredCount = restoredCount,
            backedUpCount = backedUpCount,
            restoredLanguageName = restoredLanguage,
            restoredSettings = restoredSettings
        )
    }

    private fun buildPlanMetaMap(uid: String, meta: StudyPlanMetaEntity): Map<String, Any> = mapOf(
        "userId" to uid,
        "yearTitle" to meta.yearTitle.ifBlank { "My Study Plan" }.take(200),
        "strategySummary" to meta.strategySummary.take(2000),
        "totalWeeks" to meta.totalWeeks.coerceIn(4, 104),
        "targetHoursPerWeek" to meta.targetHoursPerWeek.coerceIn(1, 60),
        "lastUpdatedMs" to meta.lastUpdatedMs.coerceAtLeast(0L),
        "updatedAt" to FieldValue.serverTimestamp()
    )

    private fun buildBookMap(uid: String, book: StudyBookEntity): Map<String, Any> = mapOf(
        "userId" to uid,
        "localId" to book.id,
        "title" to book.title.ifBlank { "Study PDF" }.take(250),
        "subject" to book.subject.take(120),
        "fileName" to book.fileName.take(300),
        "fileSizeBytes" to book.fileSizeBytes.coerceAtLeast(0L),
        "pageCount" to book.pageCount.coerceAtLeast(0),
        "summary" to book.summary.take(4000),
        "chapterCount" to book.chapterCount.coerceAtLeast(0),
        "accentKey" to book.accentKey.take(40),
        "addedAtMs" to book.addedAtMs.coerceAtLeast(0L),
        "assignedTerm" to (book.assignedTerm.takeIf { it in VALID_BOOK_TERMS } ?: "ALL"),
        "teacherCoveredTopics" to book.teacherCoveredTopics.take(2000),
        "updatedAt" to FieldValue.serverTimestamp()
    )

    private fun buildTaskMap(uid: String, task: StudyTaskEntity): Map<String, Any?> = mapOf(
        "userId" to uid,
        "localId" to task.id,
        "bookId" to task.bookId,
        "bookTitle" to task.bookTitle.take(250),
        "subject" to task.subject.take(120),
        "accentKey" to task.accentKey.take(40),
        "title" to task.title.ifBlank { "Study Session" }.take(250),
        "chapterName" to task.chapterName.take(200),
        "description" to task.description.take(2000),
        "term" to (task.term.takeIf { it in VALID_TERMS } ?: "TERM_1"),
        "weekNumber" to task.weekNumber.coerceIn(1, 104),
        "estimatedMinutes" to task.estimatedMinutes.coerceIn(5, 360),
        "taskType" to (task.taskType.takeIf { it in VALID_TYPES } ?: "LEARN"),
        "priority" to (task.priority.takeIf { it in VALID_PRIORITIES } ?: "CORE"),
        "isCompleted" to task.isCompleted,
        "aiExplanation" to task.aiExplanation?.take(20_000),
        "examPassed" to task.examPassed,
        "lastExamScorePercent" to task.lastExamScorePercent.coerceIn(0, 100),
        "teacherCovered" to task.teacherCovered,
        "updatedAt" to FieldValue.serverTimestamp()
    )

    private fun buildCoachMessageMap(uid: String, msg: CoachMessageEntity): Map<String, Any?> = mapOf(
        "userId" to uid,
        "localId" to msg.id,
        "role" to (if (msg.role == "model") "model" else "user"),
        "content" to msg.content.trim().take(16_000),
        "timestampMs" to msg.timestampMs.coerceAtLeast(0L),
        "planDiffJson" to msg.planDiffJson?.take(30_000),
        "sessionId" to msg.sessionId.ifBlank { "default" }.take(64),
        "attachmentName" to msg.attachmentName?.take(300),
        "imageUrlsJson" to msg.imageUrlsJson?.take(4_000),
        "updatedAt" to FieldValue.serverTimestamp()
    ).filterValues { it != null }

    private fun buildFlashcardMap(uid: String, card: FlashcardEntity): Map<String, Any> = mapOf(
        "userId" to uid,
        "localId" to card.id,
        "bookId" to card.bookId.coerceAtLeast(0L),
        "subject" to card.subject.take(120),
        "chapterName" to card.chapterName.take(200),
        "frontQuestion" to card.frontQuestion.ifBlank { "Study Question" }.take(500),
        "backAnswer" to card.backAnswer.ifBlank { "Key Answer" }.take(1000),
        "createdAtMs" to card.createdAtMs.coerceAtLeast(0L),
        "lastShownAtMs" to card.lastShownAtMs.coerceAtLeast(0L),
        "updatedAt" to FieldValue.serverTimestamp()
    )

    private fun parsePlanMeta(data: Map<String, Any>?): StudyPlanMetaEntity? {
        if (data == null) return null
        val title = (data["yearTitle"] as? String)?.takeIf { it.isNotBlank() } ?: return null
        return StudyPlanMetaEntity(
            id = 1,
            yearTitle = title,
            strategySummary = data["strategySummary"] as? String ?: "",
            totalWeeks = ((data["totalWeeks"] as? Long) ?: 36L).toInt().coerceIn(4, 104),
            targetHoursPerWeek = ((data["targetHoursPerWeek"] as? Long) ?: 10L).toInt().coerceIn(1, 60),
            lastUpdatedMs = (data["lastUpdatedMs"] as? Long) ?: System.currentTimeMillis()
        )
    }

    private fun parseBook(data: Map<String, Any>?): StudyBookEntity? {
        if (data == null) return null
        val localId = (data["localId"] as? Long)?.takeIf { it > 0L } ?: return null
        val title = (data["title"] as? String)?.takeIf { it.isNotBlank() } ?: return null
        return StudyBookEntity(
            id = localId,
            title = title,
            subject = data["subject"] as? String ?: "",
            fileName = data["fileName"] as? String ?: "Study.pdf",
            fileSizeBytes = (data["fileSizeBytes"] as? Long) ?: 0L,
            pageCount = ((data["pageCount"] as? Long) ?: 0L).toInt(),
            summary = data["summary"] as? String ?: "",
            chapterCount = ((data["chapterCount"] as? Long) ?: 0L).toInt(),
            accentKey = data["accentKey"] as? String ?: "cyan",
            addedAtMs = (data["addedAtMs"] as? Long) ?: System.currentTimeMillis(),
            assignedTerm = (data["assignedTerm"] as? String)?.takeIf { it in VALID_BOOK_TERMS } ?: "ALL",
            teacherCoveredTopics = data["teacherCoveredTopics"] as? String ?: ""
        )
    }

    private fun parseTask(data: Map<String, Any>?): StudyTaskEntity? {
        if (data == null) return null
        val localId = (data["localId"] as? Long)?.takeIf { it > 0L } ?: return null
        val bookId = (data["bookId"] as? Long)?.takeIf { it > 0L } ?: return null
        val title = (data["title"] as? String)?.takeIf { it.isNotBlank() } ?: return null
        return StudyTaskEntity(
            id = localId,
            bookId = bookId,
            bookTitle = data["bookTitle"] as? String ?: "",
            subject = data["subject"] as? String ?: "",
            accentKey = data["accentKey"] as? String ?: "cyan",
            title = title,
            chapterName = data["chapterName"] as? String ?: "",
            description = data["description"] as? String ?: "",
            term = (data["term"] as? String)?.takeIf { it in VALID_TERMS } ?: "TERM_1",
            weekNumber = ((data["weekNumber"] as? Long) ?: 1L).toInt().coerceIn(1, 104),
            estimatedMinutes = ((data["estimatedMinutes"] as? Long) ?: 45L).toInt().coerceIn(5, 360),
            taskType = (data["taskType"] as? String)?.takeIf { it in VALID_TYPES } ?: "LEARN",
            priority = (data["priority"] as? String)?.takeIf { it in VALID_PRIORITIES } ?: "CORE",
            isCompleted = data["isCompleted"] as? Boolean ?: false,
            aiExplanation = data["aiExplanation"] as? String,
            examPassed = data["examPassed"] as? Boolean ?: false,
            lastExamScorePercent = ((data["lastExamScorePercent"] as? Long) ?: 0L).toInt().coerceIn(0, 100),
            teacherCovered = data["teacherCovered"] as? Boolean ?: false
        )
    }

    private fun parseCoachMessage(data: Map<String, Any>?): CoachMessageEntity? {
        if (data == null) return null
        val localId = (data["localId"] as? Long)?.takeIf { it > 0L } ?: return null
        val content = (data["content"] as? String)?.takeIf { it.isNotBlank() } ?: return null
        return CoachMessageEntity(
            id = localId,
            role = if (data["role"] == "model") "model" else "user",
            content = content,
            timestampMs = (data["timestampMs"] as? Long) ?: System.currentTimeMillis(),
            planDiffJson = data["planDiffJson"] as? String,
            sessionId = (data["sessionId"] as? String)?.takeIf { it.isNotBlank() } ?: "default",
            attachmentName = data["attachmentName"] as? String,
            imageUrlsJson = data["imageUrlsJson"] as? String
        )
    }

    private fun parseFlashcard(data: Map<String, Any>?): FlashcardEntity? {
        if (data == null) return null
        val localId = (data["localId"] as? Long)?.takeIf { it > 0L } ?: return null
        val q = (data["frontQuestion"] as? String)?.takeIf { it.isNotBlank() } ?: return null
        val a = (data["backAnswer"] as? String)?.takeIf { it.isNotBlank() } ?: return null
        return FlashcardEntity(
            id = localId,
            bookId = (data["bookId"] as? Long) ?: 0L,
            subject = data["subject"] as? String ?: "",
            chapterName = data["chapterName"] as? String ?: "",
            frontQuestion = q,
            backAnswer = a,
            createdAtMs = (data["createdAtMs"] as? Long) ?: System.currentTimeMillis(),
            lastShownAtMs = (data["lastShownAtMs"] as? Long) ?: 0L
        )
    }

    private suspend inline fun runSafely(opName: String, block: suspend () -> Unit) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "$opName failed: ${e.message}", e)
        }
    }
}
