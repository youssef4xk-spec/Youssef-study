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
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.QuerySnapshot
import com.google.firebase.firestore.Source
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await

data class CloudSyncOutcome(
    val restoredCount: Int = 0,
    val backedUpCount: Int = 0,
    val restoredLanguageName: String? = null,
    val restoredSettings: Boolean = false,
    val errorMessage: String? = null,
    val cloudBooksCount: Int = 0,
    val cloudTasksCount: Int = 0,
    val cloudMessagesCount: Int = 0,
    val cloudFlashcardsCount: Int = 0
)

data class CloudSyncStatus(
    val isSyncing: Boolean = false,
    val isSignedInToFirebase: Boolean = false,
    val lastSyncedAtMs: Long = 0L,
    val lastError: String? = null,
    val cloudBooksCount: Int = 0,
    val cloudTasksCount: Int = 0,
    val cloudMessagesCount: Int = 0,
    val cloudFlashcardsCount: Int = 0,
    val hasPendingLocalChanges: Boolean = false
)

/**
 * Automatically backs up, two-way merges, and restores all student study data in Firebase Firestore
 * under /users/{uid}/... so accounts, PDF metadata/summaries, study plans, tasks, exams,
 * teacher chapter progress, teacher lessons, alarms, settings, AI Coach chats, flashcards,
 * and compressed profile avatars survive app updates, deletion, or reinstalls.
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

    private val syncMutex = Mutex()
    private val _syncStatus = MutableStateFlow(CloudSyncStatus())
    val syncStatus: StateFlow<CloudSyncStatus> = _syncStatus.asStateFlow()

    private fun userRoot(context: Context): Pair<String, DocumentReference>? {
        val user = EmailAuthHelper.getCurrentUser(context)
        val uid = user?.uid?.takeIf { it.isNotBlank() }
        if (uid == null) {
            _syncStatus.update {
                it.copy(
                    isSignedInToFirebase = false,
                    hasPendingLocalChanges = SchedulePreferences.hasPendingCloudSync(context)
                )
            }
            return null
        }
        val db: FirebaseFirestore = FirestoreUserSync.getDb(context) ?: run {
            _syncStatus.update {
                it.copy(
                    isSignedInToFirebase = true,
                    lastError = "Firebase Firestore database is not configured."
                )
            }
            return null
        }
        _syncStatus.update { it.copy(isSignedInToFirebase = true) }
        return uid to db.collection(USERS).document(uid)
    }

    private fun safeDocId(localId: Long): String? = localId.takeIf { it > 0L }?.toString()

    suspend fun upsertPlanMeta(context: Context, meta: StudyPlanMetaEntity) {
        val (uid, root) = userRoot(context) ?: run {
            SchedulePreferences.setPendingCloudSync(context, true)
            return
        }
        runSafely(context, "upsertPlanMeta") {
            root.collection(APP_DATA).document(DOC_PLAN_META).set(buildPlanMetaMap(uid, meta)).await()
        }
    }

    suspend fun deletePlanMeta(context: Context) {
        val (_, root) = userRoot(context) ?: return
        runSafely(context, "deletePlanMeta") {
            root.collection(APP_DATA).document(DOC_PLAN_META).delete().await()
        }
    }

    suspend fun upsertSettings(context: Context) {
        val (uid, root) = userRoot(context) ?: run {
            SchedulePreferences.setPendingCloudSync(context, true)
            return
        }
        val settings = SchedulePreferences.loadReminderSettings(context)
        val profile = SchedulePreferences.loadStudentRoutineProfile(context)
        val canEdit = SchedulePreferences.loadCoachCanEditPlan(context)
        val lang = SchedulePreferences.loadPreferredLanguageName(context)
        val lessonsJson = SchedulePreferences.loadTeacherLessonsRawJson(context).take(100_000)
        val (studiedDateKey, studiedSecs) = SchedulePreferences.loadStudiedSecondsRaw(context)
        runSafely(context, "upsertSettings") {
            root.collection(APP_DATA).document(DOC_SETTINGS).set(
                buildSettingsMap(uid, settings, profile, canEdit, lang, lessonsJson, studiedDateKey, studiedSecs)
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
        runSafely(context, "upsertAvatar") {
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
        runSafely(context, "deleteAvatar") {
            root.collection(APP_DATA).document(DOC_AVATAR).delete().await()
        }
    }

    suspend fun upsertBook(context: Context, book: StudyBookEntity) {
        val (uid, root) = userRoot(context) ?: run {
            SchedulePreferences.setPendingCloudSync(context, true)
            return
        }
        val docId = safeDocId(book.id) ?: return
        runSafely(context, "upsertBook") {
            root.collection(BOOKS).document(docId).set(buildBookMap(uid, book)).await()
        }
    }

    suspend fun deleteBookAndTasks(context: Context, bookId: Long, taskIdsToDelete: List<Long>) {
        val (_, root) = userRoot(context) ?: return
        val docId = safeDocId(bookId) ?: return
        runSafely(context, "deleteBookAndTasks") {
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
        val (uid, root) = userRoot(context) ?: run {
            SchedulePreferences.setPendingCloudSync(context, true)
            return
        }
        val docId = safeDocId(task.id) ?: return
        runSafely(context, "upsertTask") {
            root.collection(TASKS).document(docId).set(buildTaskMap(uid, task)).await()
        }
    }

    suspend fun deleteTask(context: Context, taskId: Long) {
        val (_, root) = userRoot(context) ?: return
        val docId = safeDocId(taskId) ?: return
        runSafely(context, "deleteTask") {
            root.collection(TASKS).document(docId).delete().await()
        }
    }

    suspend fun upsertTasksBatch(context: Context, tasks: List<StudyTaskEntity>) {
        val (uid, root) = userRoot(context) ?: run {
            if (tasks.isNotEmpty()) SchedulePreferences.setPendingCloudSync(context, true)
            return
        }
        if (tasks.isEmpty()) return
        runSafely(context, "upsertTasksBatch") {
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
        val (_, root) = userRoot(context) ?: run {
            SchedulePreferences.setPendingCloudSync(context, true)
            return
        }
        runSafely(context, "replaceAllTasks") {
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
        val (uid, root) = userRoot(context) ?: run {
            SchedulePreferences.setPendingCloudSync(context, true)
            return
        }
        val docId = safeDocId(message.id) ?: return
        if (message.content.isBlank()) return
        runSafely(context, "upsertCoachMessage") {
            root.collection(COACH_MESSAGES).document(docId).set(buildCoachMessageMap(uid, message)).await()
        }
    }

    suspend fun clearCoachMessages(context: Context) {
        val (_, root) = userRoot(context) ?: return
        runSafely(context, "clearCoachMessages") {
            val docs = root.collection(COACH_MESSAGES).get().await().documents
            val db = FirestoreUserSync.getDb(context) ?: return@runSafely
            docs.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { batch.delete(it.reference) }
                batch.commit().await()
            }
        }
    }

    suspend fun deleteCoachSessionMessages(context: Context, sessionId: String) {
        val (_, root) = userRoot(context) ?: return
        val target = sessionId.ifBlank { "default" }
        runSafely(context, "deleteCoachSessionMessages") {
            val docs = root.collection(COACH_MESSAGES).get().await().documents.filter { doc ->
                val docSession = doc.getString("sessionId")?.ifBlank { "default" } ?: "default"
                docSession == target
            }
            val db = FirestoreUserSync.getDb(context) ?: return@runSafely
            docs.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { batch.delete(it.reference) }
                batch.commit().await()
            }
        }
    }

    suspend fun upsertFlashcardsBatch(context: Context, cards: List<FlashcardEntity>) {
        val (uid, root) = userRoot(context) ?: run {
            if (cards.isNotEmpty()) SchedulePreferences.setPendingCloudSync(context, true)
            return
        }
        if (cards.isEmpty()) return
        runSafely(context, "upsertFlashcardsBatch") {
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
        runSafely(context, "deleteFlashcard") {
            root.collection(FLASHCARDS).document(docId).delete().await()
        }
    }

    /**
     * Full two-way cloud sync & restore:
     * - Isolates devices when a different Firebase user logs in (clears old local Room rows).
     * - Fetches fresh data from Firestore SERVER (never mistakes an empty local cache for an empty cloud account).
     * - Merges missing/newer records in BOTH directions so app updates, offline edits, and reinstalls never drop data.
     * - Never overwrites cloud settings with empty defaults when a cloud read fails.
     */
    suspend fun syncOrRestoreAll(
        context: Context,
        repository: StudyRepository,
        accountStore: LocalAccountStore?,
        localAccount: LocalAccount?
    ): CloudSyncOutcome = syncMutex.withLock {
        val (uid, root) = userRoot(context) ?: return@withLock CloudSyncOutcome(
            errorMessage = "Please sign in with Firebase to back up your data."
        )
        val db = FirestoreUserSync.getDb(context) ?: return@withLock CloudSyncOutcome(
            errorMessage = "Firebase Firestore is not configured."
        )

        var restoredCount = 0
        var backedUpCount = 0
        var restoredLanguage: String? = null
        var restoredSettings = false
        var finalError: String? = null
        var finalBooksCount = 0
        var finalTasksCount = 0
        var finalMessagesCount = 0
        var finalFlashcardsCount = 0

        _syncStatus.update {
            it.copy(
                isSyncing = true,
                isSignedInToFirebase = true,
                lastError = null
            )
        }

        try {
            // Proactively refresh token once if user just verified email or returned after reinstall
            val firebaseUser = EmailAuthHelper.getCurrentUser(context)
            if (firebaseUser != null) {
                runCatching { firebaseUser.getIdToken(false).await() }
            }

            val lastUid = SchedulePreferences.loadLastSyncedFirebaseUid(context)
            val switchedAccount = lastUid != null && lastUid != uid
            if (switchedAccount) {
                repository.clearAllUserLocalData()
                SchedulePreferences.saveTeacherLessonsRawJson(context, "[]")
                SchedulePreferences.saveReminderSettings(context, ReminderSettings())
                SchedulePreferences.saveStudentRoutineProfile(context, StudentRoutineProfile())
                SchedulePreferences.saveCoachCanEditPlan(context, true)
                SchedulePreferences.savePreferredLanguageName(context, "AUTO")
                SchedulePreferences.setSettingsInitializedLocally(context, false)
                SchedulePreferences.setPendingCloudSync(context, false)
                restoredSettings = true
            }
            SchedulePreferences.saveLastSyncedFirebaseUid(context, uid)

            // 1. Avatar restore / backup
            if (accountStore != null && localAccount != null) {
                val avatarDoc = runCatching {
                    getDocServerFirst(root.collection(APP_DATA).document(DOC_AVATAR))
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
            }

            // 2. Plan Meta + Books + Tasks (TRUE two-way ID merge!)
            val localMeta = repository.getPlanMetaSnapshot()
            val localBooks = repository.getBooksSnapshot()
            val localTasks = repository.getTasksSnapshot()

            val cloudMetaSnap = getDocServerFirst(root.collection(APP_DATA).document(DOC_PLAN_META))
            val cloudBooksSnap = getCollectionServerFirst(root.collection(BOOKS))
            val cloudTasksSnap = getCollectionServerFirst(root.collection(TASKS))

            val cloudMeta = if (cloudMetaSnap.exists()) parsePlanMeta(cloudMetaSnap.data) else null
            val cloudBooks = cloudBooksSnap.documents.mapNotNull { parseBook(it.data) }
            val cloudTasks = cloudTasksSnap.documents.mapNotNull { parseTask(it.data) }

            val metaMerge = CloudMergeHelper.mergePlanMeta(localMeta, cloudMeta)
            val booksMerge = CloudMergeHelper.mergeBooks(localBooks, cloudBooks)

            val allBookIds = (localBooks.map { it.id } + booksMerge.booksToRestoreLocally.map { it.id }).toSet()
            val tasksMerge = CloudMergeHelper.mergeTasks(localTasks, cloudTasks, allBookIds)

            if (metaMerge.metaToRestore != null ||
                booksMerge.booksToRestoreLocally.isNotEmpty() ||
                tasksMerge.tasksToRestoreLocally.isNotEmpty()
            ) {
                repository.restoreBooksAndTasks(
                    meta = metaMerge.metaToRestore,
                    books = booksMerge.booksToRestoreLocally,
                    tasks = tasksMerge.tasksToRestoreLocally
                )
                restoredCount += booksMerge.booksToRestoreLocally.size +
                    tasksMerge.tasksToRestoreLocally.size +
                    if (metaMerge.metaToRestore != null) 1 else 0
            }

            if (metaMerge.metaToUpload != null) {
                root.collection(APP_DATA).document(DOC_PLAN_META)
                    .set(buildPlanMetaMap(uid, metaMerge.metaToUpload)).await()
                backedUpCount++
            }
            if (booksMerge.booksToUploadToCloud.isNotEmpty()) {
                booksMerge.booksToUploadToCloud.chunked(400).forEach { chunk ->
                    val batch = db.batch()
                    chunk.forEach { book ->
                        val docId = safeDocId(book.id) ?: return@forEach
                        batch.set(root.collection(BOOKS).document(docId), buildBookMap(uid, book))
                    }
                    batch.commit().await()
                }
                backedUpCount += booksMerge.booksToUploadToCloud.size
            }
            if (tasksMerge.tasksToUploadToCloud.isNotEmpty()) {
                tasksMerge.tasksToUploadToCloud.chunked(400).forEach { chunk ->
                    val batch = db.batch()
                    chunk.forEach { task ->
                        val docId = safeDocId(task.id) ?: return@forEach
                        batch.set(root.collection(TASKS).document(docId), buildTaskMap(uid, task))
                    }
                    batch.commit().await()
                }
                backedUpCount += tasksMerge.tasksToUploadToCloud.size
            }

            // 3. Coach Messages (two-way merge!)
            val localMessages = repository.getCoachMessagesSnapshot()
            val cloudMessagesSnap = getCollectionServerFirst(root.collection(COACH_MESSAGES))
            val cloudMessages = cloudMessagesSnap.documents.mapNotNull { parseCoachMessage(it.data) }
            val msgMerge = CloudMergeHelper.mergeCoachMessages(localMessages, cloudMessages)
            if (msgMerge.toRestoreLocally.isNotEmpty()) {
                repository.restoreCoachMessages(msgMerge.toRestoreLocally)
                restoredCount += msgMerge.toRestoreLocally.size
            }
            if (msgMerge.toUploadToCloud.isNotEmpty()) {
                msgMerge.toUploadToCloud.chunked(400).forEach { chunk ->
                    val batch = db.batch()
                    chunk.forEach { msg ->
                        val docId = safeDocId(msg.id) ?: return@forEach
                        batch.set(root.collection(COACH_MESSAGES).document(docId), buildCoachMessageMap(uid, msg))
                    }
                    batch.commit().await()
                }
                backedUpCount += msgMerge.toUploadToCloud.size
            }

            // 3b. Daily Flashcards (two-way merge!)
            val localCards = repository.getFlashcardsSnapshot()
            val cloudCardsSnap = getCollectionServerFirst(root.collection(FLASHCARDS))
            val cloudCards = cloudCardsSnap.documents.mapNotNull { parseFlashcard(it.data) }
            val cardsMerge = CloudMergeHelper.mergeFlashcards(localCards, cloudCards)
            if (cardsMerge.toRestoreLocally.isNotEmpty()) {
                repository.restoreFlashcards(cardsMerge.toRestoreLocally)
                restoredCount += cardsMerge.toRestoreLocally.size
            }
            if (cardsMerge.toUploadToCloud.isNotEmpty()) {
                cardsMerge.toUploadToCloud.chunked(400).forEach { chunk ->
                    val batch = db.batch()
                    chunk.forEach { card ->
                        val docId = safeDocId(card.id) ?: return@forEach
                        batch.set(root.collection(FLASHCARDS).document(docId), buildFlashcardMap(uid, card))
                    }
                    batch.commit().await()
                }
                backedUpCount += cardsMerge.toUploadToCloud.size
            }

            // 4. Settings (teacher lessons, alarms, routine profile, terms, study timer, AI Coach prefs)
            val cloudSettingsSnap = getDocServerFirst(root.collection(APP_DATA).document(DOC_SETTINGS))
            val localLessons = SchedulePreferences.loadTeacherLessons(context)
            val localProfile = SchedulePreferences.loadStudentRoutineProfile(context)
            val localInitialized = SchedulePreferences.isSettingsInitializedLocally(context)
            val hadPendingLocal = SchedulePreferences.hasPendingCloudSync(context)

            if (cloudSettingsSnap.exists()) {
                val cloudLessonsJson = cloudSettingsSnap.getString("lessonsJson").orEmpty()
                val cloudHasLessons = cloudLessonsJson.isNotBlank() && cloudLessonsJson != "[]"
                val localHasLessons = localLessons.isNotEmpty()
                if (!localHasLessons && cloudHasLessons) {
                    SchedulePreferences.saveTeacherLessonsRawJson(context, cloudLessonsJson)
                    restoredSettings = true
                    restoredCount++
                }

                val cloudOnboardingDone = cloudSettingsSnap.getBoolean("onboardingCompleted") ?: false
                val shouldRestoreFullSettings = !localInitialized ||
                    (!localProfile.onboardingCompleted && cloudOnboardingDone) ||
                    switchedAccount ||
                    (localBooks.isEmpty() && cloudBooks.isNotEmpty() && !hadPendingLocal)

                if (shouldRestoreFullSettings) {
                    val curSettings = SchedulePreferences.loadReminderSettings(context)
                    val startMillis = cloudSettingsSnap.get("planStartDateMillis").asLong(0L).coerceAtLeast(0L)
                    val yearEndMillis = cloudSettingsSnap.get("studyYearEndDateMillis").asLong(0L).coerceAtLeast(0L)
                    SchedulePreferences.saveReminderSettings(
                        context,
                        ReminderSettings(
                            dailyEnabled = cloudSettingsSnap.getBoolean("dailyEnabled") ?: true,
                            alarmStyle = cloudSettingsSnap.getBoolean("alarmStyle") ?: false,
                            dailyHour = cloudSettingsSnap.get("dailyHour").asLong(16L).toInt().coerceIn(0, 23),
                            dailyMinute = cloudSettingsSnap.get("dailyMinute").asLong(0L).toInt().coerceIn(0, 59),
                            teacherRemindersEnabled = cloudSettingsSnap.getBoolean("teacherRemindersEnabled") ?: true,
                            planStartDateMillis = if (startMillis > 0L) startMillis else curSettings.planStartDateMillis,
                            maxDailyStudyMinutes = cloudSettingsSnap.get("maxDailyStudyMinutes").asLong(120L).toInt().coerceIn(30, 600),
                            wakeUpAlarmEnabled = cloudSettingsSnap.getBoolean("wakeUpAlarmEnabled") ?: true,
                            wakeUpHour = cloudSettingsSnap.get("wakeUpHour").asLong(7L).toInt().coerceIn(0, 23),
                            wakeUpMinute = cloudSettingsSnap.get("wakeUpMinute").asLong(0L).toInt().coerceIn(0, 59),
                            sleepAlarmEnabled = cloudSettingsSnap.getBoolean("sleepAlarmEnabled") ?: true,
                            sleepHour = cloudSettingsSnap.get("sleepHour").asLong(23L).toInt().coerceIn(0, 23),
                            sleepMinute = cloudSettingsSnap.get("sleepMinute").asLong(0L).toInt().coerceIn(0, 59),
                            studyYearEndDateMillis = if (yearEndMillis > 0L) yearEndMillis else curSettings.studyYearEndDateMillis,
                            numberOfTerms = cloudSettingsSnap.get("numberOfTerms").asLong(3L).toInt().coerceIn(1, 4),
                            missedTaskReminderEnabled = cloudSettingsSnap.getBoolean("missedTaskReminderEnabled") ?: true,
                            missedTaskHour = cloudSettingsSnap.get("missedTaskHour").asLong(21L).toInt().coerceIn(0, 23),
                            missedTaskMinute = cloudSettingsSnap.get("missedTaskMinute").asLong(0L).toInt().coerceIn(0, 59),
                            flashcardReminderEnabled = cloudSettingsSnap.getBoolean("flashcardReminderEnabled") ?: true,
                            flashcardHour = cloudSettingsSnap.get("flashcardHour").asLong(19L).toInt().coerceIn(0, 23),
                            flashcardMinute = cloudSettingsSnap.get("flashcardMinute").asLong(0L).toInt().coerceIn(0, 59)
                        )
                    )
                    val gender = cloudSettingsSnap.getString("gender")?.lowercase()?.takeIf { it in VALID_GENDERS }.orEmpty()
                    val age = cloudSettingsSnap.get("age").asLong(localProfile.age.toLong()).toInt().coerceIn(8, 99)
                    SchedulePreferences.saveStudentRoutineProfile(
                        context,
                        StudentRoutineProfile(
                            gender = gender,
                            age = age,
                            onboardingCompleted = cloudOnboardingDone || localProfile.onboardingCompleted
                        )
                    )
                    SchedulePreferences.saveCoachCanEditPlan(
                        context,
                        cloudSettingsSnap.getBoolean("coachCanEditPlan") ?: true
                    )
                    val langName = cloudSettingsSnap.getString("preferredLanguage")?.takeIf { it in VALID_LANGUAGES }
                    if (langName != null) {
                        SchedulePreferences.savePreferredLanguageName(context, langName)
                        restoredLanguage = langName
                    }
                    val cloudStudiedDate = cloudSettingsSnap.getString("studiedSecondsDateKey").orEmpty()
                    val cloudStudiedSecs = cloudSettingsSnap.get("studiedSecondsToday").asLong(0L).toInt().coerceIn(0, 86_400)
                    if (cloudStudiedDate.isNotBlank() &&
                        cloudStudiedSecs > SchedulePreferences.loadStudiedSecondsForDate(context, cloudStudiedDate)
                    ) {
                        SchedulePreferences.saveStudiedSecondsForDate(context, cloudStudiedDate, cloudStudiedSecs)
                    }
                    restoredSettings = true
                } else if (hadPendingLocal ||
                    (localProfile.onboardingCompleted && !cloudOnboardingDone) ||
                    (localHasLessons && !cloudHasLessons)
                ) {
                    val curSettings = SchedulePreferences.loadReminderSettings(context)
                    val lang = SchedulePreferences.loadPreferredLanguageName(context)
                    val canEdit = SchedulePreferences.loadCoachCanEditPlan(context)
                    val mergedLessonsJson = if (localHasLessons) {
                        SchedulePreferences.loadTeacherLessonsRawJson(context).take(100_000)
                    } else {
                        cloudLessonsJson.ifBlank { "[]" }.take(100_000)
                    }
                    val (dKey, dSecs) = SchedulePreferences.loadStudiedSecondsRaw(context)
                    root.collection(APP_DATA).document(DOC_SETTINGS).set(
                        buildSettingsMap(uid, curSettings, localProfile, canEdit, lang, mergedLessonsJson, dKey, dSecs)
                    ).await()
                    backedUpCount++
                }
            } else if (localInitialized || localProfile.onboardingCompleted || localLessons.isNotEmpty()) {
                val curSettings = SchedulePreferences.loadReminderSettings(context)
                val lang = SchedulePreferences.loadPreferredLanguageName(context)
                val canEdit = SchedulePreferences.loadCoachCanEditPlan(context)
                val lessonsJson = SchedulePreferences.loadTeacherLessonsRawJson(context).take(100_000)
                val (dKey, dSecs) = SchedulePreferences.loadStudiedSecondsRaw(context)
                root.collection(APP_DATA).document(DOC_SETTINGS).set(
                    buildSettingsMap(uid, curSettings, localProfile, canEdit, lang, lessonsJson, dKey, dSecs)
                ).await()
                backedUpCount++
            }

            finalBooksCount = repository.getBooksSnapshot().size
            finalTasksCount = repository.getTasksSnapshot().size
            finalMessagesCount = repository.getCoachMessagesSnapshot().size
            finalFlashcardsCount = repository.getFlashcardsSnapshot().size

            val now = System.currentTimeMillis()
            SchedulePreferences.setPendingCloudSync(context, false)
            SchedulePreferences.saveLastCloudSyncMs(context, now)
            _syncStatus.update {
                it.copy(
                    isSyncing = false,
                    isSignedInToFirebase = true,
                    lastSyncedAtMs = now,
                    lastError = null,
                    cloudBooksCount = finalBooksCount,
                    cloudTasksCount = finalTasksCount,
                    cloudMessagesCount = finalMessagesCount,
                    cloudFlashcardsCount = finalFlashcardsCount,
                    hasPendingLocalChanges = false
                )
            }
        } catch (e: CancellationException) {
            _syncStatus.update { it.copy(isSyncing = false) }
            throw e
        } catch (e: Exception) {
            val friendly = friendlyFirestoreError(e)
            finalError = friendly
            Log.w(TAG, "Cloud sync/restore failed: ${e.message}", e)
            _syncStatus.update {
                it.copy(
                    isSyncing = false,
                    lastError = friendly,
                    hasPendingLocalChanges = SchedulePreferences.hasPendingCloudSync(context)
                )
            }
        }

        CloudSyncOutcome(
            restoredCount = restoredCount,
            backedUpCount = backedUpCount,
            restoredLanguageName = restoredLanguage,
            restoredSettings = restoredSettings,
            errorMessage = finalError,
            cloudBooksCount = finalBooksCount,
            cloudTasksCount = finalTasksCount,
            cloudMessagesCount = finalMessagesCount,
            cloudFlashcardsCount = finalFlashcardsCount
        )
    }

    private suspend fun getDocServerFirst(ref: DocumentReference): DocumentSnapshot {
        return try {
            ref.get(Source.SERVER).await()
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            if (FirestoreUserSync.isAuthOrPermissionError(e)) throw e
            ref.get().await()
        }
    }

    private suspend fun getCollectionServerFirst(ref: CollectionReference): QuerySnapshot {
        return try {
            ref.get(Source.SERVER).await()
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            if (FirestoreUserSync.isAuthOrPermissionError(e)) throw e
            ref.get().await()
        }
    }

    private fun buildSettingsMap(
        uid: String,
        settings: ReminderSettings,
        profile: StudentRoutineProfile,
        canEdit: Boolean,
        lang: String,
        lessonsJson: String,
        studiedDateKey: String,
        studiedSecs: Int
    ): Map<String, Any> = mapOf(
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

    private fun Any?.asLong(default: Long = 0L): Long = (this as? Number)?.toLong() ?: default

    private fun parsePlanMeta(data: Map<String, Any>?): StudyPlanMetaEntity? {
        if (data == null) return null
        val title = (data["yearTitle"] as? String)?.takeIf { it.isNotBlank() } ?: return null
        return StudyPlanMetaEntity(
            id = 1,
            yearTitle = title,
            strategySummary = data["strategySummary"] as? String ?: "",
            totalWeeks = data["totalWeeks"].asLong(36L).toInt().coerceIn(4, 104),
            targetHoursPerWeek = data["targetHoursPerWeek"].asLong(10L).toInt().coerceIn(1, 60),
            lastUpdatedMs = data["lastUpdatedMs"].asLong(System.currentTimeMillis())
        )
    }

    private fun parseBook(data: Map<String, Any>?): StudyBookEntity? {
        if (data == null) return null
        val localId = data["localId"].asLong(0L).takeIf { it > 0L } ?: return null
        val title = (data["title"] as? String)?.takeIf { it.isNotBlank() } ?: return null
        return StudyBookEntity(
            id = localId,
            title = title,
            subject = data["subject"] as? String ?: "",
            fileName = data["fileName"] as? String ?: "Study.pdf",
            fileSizeBytes = data["fileSizeBytes"].asLong(0L),
            pageCount = data["pageCount"].asLong(0L).toInt(),
            summary = data["summary"] as? String ?: "",
            chapterCount = data["chapterCount"].asLong(0L).toInt(),
            accentKey = data["accentKey"] as? String ?: "cyan",
            addedAtMs = data["addedAtMs"].asLong(System.currentTimeMillis()),
            assignedTerm = (data["assignedTerm"] as? String)?.takeIf { it in VALID_BOOK_TERMS } ?: "ALL",
            teacherCoveredTopics = data["teacherCoveredTopics"] as? String ?: ""
        )
    }

    private fun parseTask(data: Map<String, Any>?): StudyTaskEntity? {
        if (data == null) return null
        val localId = data["localId"].asLong(0L).takeIf { it > 0L } ?: return null
        val bookId = data["bookId"].asLong(0L).takeIf { it > 0L } ?: return null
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
            weekNumber = data["weekNumber"].asLong(1L).toInt().coerceIn(1, 104),
            estimatedMinutes = data["estimatedMinutes"].asLong(45L).toInt().coerceIn(5, 360),
            taskType = (data["taskType"] as? String)?.takeIf { it in VALID_TYPES } ?: "LEARN",
            priority = (data["priority"] as? String)?.takeIf { it in VALID_PRIORITIES } ?: "CORE",
            isCompleted = data["isCompleted"] as? Boolean ?: false,
            aiExplanation = data["aiExplanation"] as? String,
            examPassed = data["examPassed"] as? Boolean ?: false,
            lastExamScorePercent = data["lastExamScorePercent"].asLong(0L).toInt().coerceIn(0, 100),
            teacherCovered = data["teacherCovered"] as? Boolean ?: false
        )
    }

    private fun parseCoachMessage(data: Map<String, Any>?): CoachMessageEntity? {
        if (data == null) return null
        val localId = data["localId"].asLong(0L).takeIf { it > 0L } ?: return null
        val content = (data["content"] as? String)?.takeIf { it.isNotBlank() } ?: return null
        return CoachMessageEntity(
            id = localId,
            role = if (data["role"] == "model") "model" else "user",
            content = content,
            timestampMs = data["timestampMs"].asLong(System.currentTimeMillis()),
            planDiffJson = data["planDiffJson"] as? String,
            sessionId = (data["sessionId"] as? String)?.takeIf { it.isNotBlank() } ?: "default",
            attachmentName = data["attachmentName"] as? String,
            imageUrlsJson = data["imageUrlsJson"] as? String
        )
    }

    private fun parseFlashcard(data: Map<String, Any>?): FlashcardEntity? {
        if (data == null) return null
        val localId = data["localId"].asLong(0L).takeIf { it > 0L } ?: return null
        val q = (data["frontQuestion"] as? String)?.takeIf { it.isNotBlank() } ?: return null
        val a = (data["backAnswer"] as? String)?.takeIf { it.isNotBlank() } ?: return null
        return FlashcardEntity(
            id = localId,
            bookId = data["bookId"].asLong(0L),
            subject = data["subject"] as? String ?: "",
            chapterName = data["chapterName"] as? String ?: "",
            frontQuestion = q,
            backAnswer = a,
            createdAtMs = data["createdAtMs"].asLong(System.currentTimeMillis()),
            lastShownAtMs = data["lastShownAtMs"].asLong(0L)
        )
    }

    private fun friendlyFirestoreError(e: Exception): String {
        val code = (e as? FirebaseFirestoreException)?.code
        return when (code) {
            FirebaseFirestoreException.Code.PERMISSION_DENIED ->
                "Firebase blocked saving (PERMISSION_DENIED). Make sure you are signed in with a verified email and App Check is not enforced on Firestore."
            FirebaseFirestoreException.Code.UNAUTHENTICATED ->
                "Firebase session expired. Please sign out and log back in."
            FirebaseFirestoreException.Code.UNAVAILABLE ->
                "Offline — changes are saved locally and will back up automatically when you reconnect."
            else -> e.localizedMessage?.takeIf { it.isNotBlank() } ?: "Cloud backup failed. Will retry automatically."
        }
    }

    private suspend inline fun runSafely(
        context: Context,
        opName: String,
        crossinline block: suspend () -> Unit
    ) {
        try {
            block()
            val now = System.currentTimeMillis()
            SchedulePreferences.saveLastCloudSyncMs(context, now)
            _syncStatus.update { it.copy(lastSyncedAtMs = now, lastError = null) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (FirestoreUserSync.isAuthOrPermissionError(e)) {
                val user = EmailAuthHelper.getCurrentUser(context)
                if (user != null) {
                    runCatching { user.getIdToken(true).await() }
                    try {
                        block()
                        val now = System.currentTimeMillis()
                        SchedulePreferences.saveLastCloudSyncMs(context, now)
                        _syncStatus.update { it.copy(lastSyncedAtMs = now, lastError = null) }
                        return
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (retryErr: Exception) {
                        val friendly = friendlyFirestoreError(retryErr)
                        Log.w(TAG, "$opName retry failed: ${retryErr.message}", retryErr)
                        SchedulePreferences.setPendingCloudSync(context, true)
                        _syncStatus.update { it.copy(lastError = friendly, hasPendingLocalChanges = true) }
                        return
                    }
                }
            }
            val friendly = friendlyFirestoreError(e)
            Log.w(TAG, "$opName failed: ${e.message}", e)
            SchedulePreferences.setPendingCloudSync(context, true)
            _syncStatus.update { it.copy(lastError = friendly, hasPendingLocalChanges = true) }
        }
    }
}
