package com.example

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.auth.FirestoreAppDataSync
import com.example.auth.FirestoreUserSync
import com.example.auth.LocalAccount
import com.example.auth.LocalAccountStore
import com.example.auth.EmailAuthHelper
import com.example.data.local.SchedulePreferences
import com.example.firebase.configureAppCheck
import com.example.ui.AppTab
import com.example.ui.ExamSheetState
import com.example.ui.StudyViewModel
import com.example.ui.components.LiquidGlassBackground
import com.example.ui.components.LiquidGlassCard
import com.example.ui.components.MotionLiquidToolbar
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.BooksLibraryScreen
import com.example.ui.screens.CoachFocusScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.OnboardingScreen
import com.example.ui.screens.ProfileScreen
import com.example.ui.screens.StudentSetupScreen
import com.example.ui.screens.YearPlanScreen
import com.example.reminders.StudyReminderScheduler
import com.example.ui.sheets.AddPdfSheet
import com.example.ui.sheets.FlashcardsSheet
import com.example.ui.sheets.InteractiveExamSheet
import com.example.ui.sheets.PlanDiffSheet
import com.example.ui.sheets.TaskDetailSheet
import com.example.ui.sheets.TeacherScheduleSheet
import com.example.ui.theme.AuroraMint
import com.example.ui.theme.IceWhite
import com.example.ui.theme.MistSecondary
import com.example.ui.theme.YoussefStudyTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private val pendingOpenFlashcards = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Configure Firebase App Check with launch intent before UI, ViewModels, or Firebase operations
        configureAppCheck(this, intent)
        pendingOpenFlashcards.value = intent?.getBooleanExtra(StudyReminderScheduler.EXTRA_OPEN_FLASHCARDS, false) == true

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        )

        setContent {
            YoussefStudyTheme {
                FullMarkRoot(
                    openFlashcardsRequest = pendingOpenFlashcards.value,
                    onConsumeFlashcardsRequest = { pendingOpenFlashcards.value = false }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(StudyReminderScheduler.EXTRA_OPEN_FLASHCARDS, false)) {
            pendingOpenFlashcards.value = true
        }
    }
}

@Composable
private fun FullMarkRoot(
    openFlashcardsRequest: Boolean = false,
    onConsumeFlashcardsRequest: () -> Unit = {}
) {
    val context = LocalContext.current
    val accountStore = remember(context) { LocalAccountStore(context) }

    var currentAccount by remember { mutableStateOf(accountStore.getCurrentAccount()) }
    var showOnboarding by remember { mutableStateOf(true) }
    var showProfile by remember { mutableStateOf(false) }

    LiquidGlassBackground {
        val account = currentAccount
        if (account == null) {
            if (showOnboarding) {
                OnboardingScreen(
                    onContinueToAuth = { showOnboarding = false }
                )
            } else {
                BackHandler { showOnboarding = true }
                AuthScreen(
                    accountStore = accountStore,
                    onAuthSuccess = { signedInAccount ->
                        currentAccount = signedInAccount
                        showProfile = false
                    },
                    onBackToFeatures = { showOnboarding = true }
                )
            }
        } else {
            key(account.id) {
                val vm: StudyViewModel = viewModel(key = account.id)
                val uiState by vm.uiState.collectAsStateWithLifecycle()
                var cloudChecked by remember(account.id) {
                    val activeUid = EmailAuthHelper.getCurrentUser(context)?.uid
                    val lastSyncedUid = SchedulePreferences.loadLastSyncedFirebaseUid(context)
                    mutableStateOf(
                        activeUid == null ||
                            (lastSyncedUid == activeUid &&
                                SchedulePreferences.loadStudentRoutineProfile(context).onboardingCompleted)
                    )
                }
                var showRoutineEditor by remember(account.id) { mutableStateOf(false) }

                LaunchedEffect(account.id) {
                    if (EmailAuthHelper.getCurrentUser(context) != null) {
                        val restoredProfile = FirestoreUserSync.pullUserProfile(context, accountStore, account)
                        val activeAccount = restoredProfile ?: account
                        if (restoredProfile != null && restoredProfile != account) {
                            currentAccount = restoredProfile
                        }
                        FirestoreUserSync.upsertUserProfile(context, activeAccount)
                        vm.syncWithCloudOnLogin(
                            accountStore = accountStore,
                            account = activeAccount,
                            onAccountUpdated = { updatedAccount -> currentAccount = updatedAccount },
                            onComplete = { cloudChecked = true }
                        )
                    } else {
                        cloudChecked = true
                    }
                }

                LaunchedEffect(openFlashcardsRequest) {
                    if (openFlashcardsRequest) {
                        vm.openFlashcardsSheet()
                        onConsumeFlashcardsRequest()
                    }
                }

                when {
                    !cloudChecked -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    }
                    !uiState.studentProfile.onboardingCompleted || showRoutineEditor -> {
                        StudentSetupScreen(
                            initialProfile = uiState.studentProfile,
                            initialSettings = uiState.reminderSettings,
                            isEditMode = showRoutineEditor,
                            onBack = if (showRoutineEditor) ({ showRoutineEditor = false }) else null,
                            onComplete = { profile, settings ->
                                vm.saveStudentRoutineSetup(profile, settings)
                                showRoutineEditor = false
                            }
                        )
                    }
                    else -> {
                        YoussefStudyApp(
                            account = account,
                            accountStore = accountStore,
                            showProfile = showProfile,
                            onOpenProfile = { showProfile = true },
                            onCloseProfile = { showProfile = false },
                            onOpenRoutineEditor = { showRoutineEditor = true },
                            onAccountUpdated = { updated -> currentAccount = updated },
                            onSignOutClick = {
                                EmailAuthHelper.signOut(context)
                                accountStore.signOut()
                                currentAccount = null
                                showProfile = false
                                showOnboarding = false
                            },
                            viewModel = vm
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun YoussefStudyApp(
    account: LocalAccount,
    accountStore: LocalAccountStore,
    showProfile: Boolean,
    onOpenProfile: () -> Unit,
    onCloseProfile: () -> Unit,
    onOpenRoutineEditor: () -> Unit,
    onAccountUpdated: (LocalAccount) -> Unit,
    onSignOutClick: () -> Unit,
    viewModel: StudyViewModel = viewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val cloudSyncStatus by FirestoreAppDataSync.syncStatus.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner, account.id) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.syncIfNeededOnResume()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var avatarBitmap by remember(account.avatarPath) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(account.avatarPath) {
        avatarBitmap = withContext(Dispatchers.IO) {
            accountStore.loadAvatarBitmap(account.avatarPath)
        }
    }

    // Support system back gesture returning from secondary tabs to Home
    BackHandler(enabled = !showProfile && state.activeTab != AppTab.HOME) {
        viewModel.selectTab(AppTab.HOME)
    }

    // Auto-dismiss transient success banner after 4.5 seconds
    LaunchedEffect(state.statusBanner) {
        if (state.statusBanner != null) {
            delay(4500L)
            viewModel.dismissStatusBanner()
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        if (showProfile) {
            ProfileScreen(
                account = account,
                accountStore = accountStore,
                preferredLanguage = state.preferredLanguage,
                studentProfile = state.studentProfile,
                reminderSettings = state.reminderSettings,
                booksCount = state.books.size,
                completedTasksCount = state.completedCount,
                totalTasksCount = state.tasks.size,
                teacherLessonsCount = state.teacherLessons.size,
                cloudSyncStatus = cloudSyncStatus,
                onSyncNowClick = {
                    viewModel.forceCloudSyncNow(accountStore, account, onAccountUpdated)
                },
                onSelectLanguage = viewModel::setPreferredLanguage,
                onOpenTeacherSchedule = viewModel::openTeacherScheduleSheet,
                onOpenRoutineEditor = onOpenRoutineEditor,
                onAccountUpdated = onAccountUpdated,
                onBack = onCloseProfile,
                onSignOut = onSignOutClick
            )
        } else {
            AnimatedContent(
                targetState = state.activeTab,
                transitionSpec = {
                    (fadeIn(tween(240)) + slideInVertically(tween(260)) { it / 28 })
                        .togetherWith(fadeOut(tween(180)))
                },
                label = "tab_content",
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.statusBars)
            ) { tab ->
                when (tab) {
                    AppTab.HOME -> HomeScreen(
                        state = state,
                        account = account,
                        avatarBitmap = avatarBitmap,
                        onOpenProfile = onOpenProfile,
                        onSignOutClick = onSignOutClick,
                        onAddPdfClick = viewModel::openAddPdfSheet,
                        onOpenYearPlan = { viewModel.selectTab(AppTab.YEAR) },
                        onOpenTeacherSchedule = viewModel::openTeacherScheduleSheet,
                        onStartMockExam = viewModel::startMockExamFromBooks,
                        onToggleTask = viewModel::toggleTask,
                        onTaskClick = viewModel::openTaskDetail
                    )
                    AppTab.YEAR -> YearPlanScreen(
                        state = state,
                        onSelectViewMode = viewModel::selectYearViewMode,
                        onSelectCalendarDay = viewModel::selectCalendarDay,
                        onOpenTeacherSchedule = viewModel::openTeacherScheduleSheet,
                        onSelectFilter = viewModel::selectFilter,
                        onToggleTask = viewModel::toggleTask,
                        onTaskClick = viewModel::openTaskDetail,
                        onAddPdfClick = viewModel::openAddPdfSheet
                    )
                    AppTab.BOOKS -> BooksLibraryScreen(
                        state = state,
                        onAddPdfClick = viewModel::openAddPdfSheet,
                        onDeleteBook = viewModel::deleteBook,
                        onMergeLibraryBooks = viewModel::mergeLibraryBooks,
                        onMergeDevicePdfUris = viewModel::mergeDevicePdfUris,
                        onDismissMergedPdf = viewModel::dismissMergedPdfResult,
                        onToggleChapterTeacherCovered = viewModel::toggleChapterTeacherCovered,
                        onToggleTaskTeacherCovered = viewModel::toggleTaskTeacherCovered,
                        onSetAllChaptersTeacherCovered = viewModel::setAllChaptersTeacherCovered,
                        onPrioritizeTeacherChapters = viewModel::prioritizeTeacherCoveredChapters,
                        onShowMessage = viewModel::showStatusMessage
                    )
                    AppTab.COACH -> CoachFocusScreen(
                        state = state,
                        onSelectLanguage = viewModel::setPreferredLanguage,
                        onToggleWebSearch = viewModel::toggleCoachWebSearch,
                        onToggleCanEditPlan = viewModel::toggleCoachCanEditPlan,
                        onUndoCoachEdit = viewModel::undoLastCoachPlanEdit,
                        onViewPlanChanges = viewModel::openPlanDiff,
                        onAttachPhoto = viewModel::attachCoachPhotoFromUri,
                        onClearPendingPhoto = viewModel::clearCoachPendingImage,
                        onAttachPdf = viewModel::attachCoachPdfFromUri,
                        onClearPendingPdf = viewModel::clearCoachPendingPdf,
                        onStartNewChat = viewModel::startNewCoachChat,
                        onSelectChatSession = viewModel::selectCoachSession,
                        onGenerateCoachPhoto = viewModel::requestCoachDiagramPhoto,
                        onSelectFocusMinutes = viewModel::setFocusMinutes,
                        onToggleFocusTimer = viewModel::toggleFocusTimer,
                        onResetFocusTimer = viewModel::resetFocusTimer,
                        onSendCoachMessage = viewModel::sendCoachMessage,
                        onClearCoachHistory = viewModel::clearCoachHistory
                    )
                }
            }

            // Floating liquid glass confirmation banner
            AnimatedVisibility(
                visible = state.statusBanner != null,
                enter = slideInVertically { -it } + fadeIn(),
                exit = slideOutVertically { -it } + fadeOut(),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .padding(horizontal = 18.dp, vertical = 12.dp)
            ) {
                state.statusBanner?.let { bannerText ->
                    LiquidGlassCard(
                        elevated = true,
                        cornerRadius = 20.dp,
                        accentTint = AuroraMint,
                        modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = AuroraMint,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = bannerText,
                                style = MaterialTheme.typography.bodyMedium,
                                color = IceWhite,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = viewModel::dismissStatusBanner) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Dismiss notification",
                                    tint = MistSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Signature floating Motion Liquid Glass Toolbar
            MotionLiquidToolbar(
                activeTab = state.activeTab,
                onTabSelected = viewModel::selectTab,
                onAddPdfClick = viewModel::openAddPdfSheet,
                modifier = Modifier.align(Alignment.BottomCenter)
            )
        }
    }

        if (state.showAddPdfSheet) {
            AddPdfSheet(
                state = state,
                onSelectLanguage = viewModel::setPreferredLanguage,
                onDismiss = viewModel::dismissAddPdfSheet,
                onPdfsPicked = viewModel::onPdfsPicked,
                onRemovePdf = viewModel::removeSelectedPdf,
                onClearPdfs = viewModel::clearSelectedPdfs,
                onGenerateClick = viewModel::generateOrMergeFromPdf
            )
        }

        state.selectedTask?.let { task ->
            TaskDetailSheet(
                task = task,
                preferredLanguage = state.preferredLanguage,
                explanationState = state.explanationState,
                visualPhotoState = state.visualPhotoState,
                lessonPlayerState = state.lessonPlayerState,
                onSelectLanguage = viewModel::setPreferredLanguage,
                onDismiss = viewModel::dismissTaskDetail,
                onToggleComplete = { viewModel.toggleTask(task) },
                onToggleChapterTeacherCovered = {
                    viewModel.toggleChapterTeacherCovered(task.bookId, task.chapterName, !task.teacherCovered)
                },
                onExplainClick = viewModel::explainSelectedTask,
                onStartExamClick = viewModel::startExamForSelectedTask,
                onGeneratePhotoClick = viewModel::generateVisualPhotoForSelectedTask,
                onGenerateLessonClick = viewModel::generateNarratedLessonForSelectedTask
            )
        }

        if (state.examSheetState !is ExamSheetState.Hidden) {
            InteractiveExamSheet(
                state = state.examSheetState,
                onDismiss = viewModel::dismissExamSheet,
                onSelectMcqOption = viewModel::selectExamMcqOption,
                onUpdateEssayAnswer = viewModel::updateExamEssayAnswer,
                onSubmitExam = viewModel::submitActiveExam,
                onRetakeExam = viewModel::retakeActiveExam
            )
        }

        if (state.showTeacherScheduleSheet) {
            TeacherScheduleSheet(
                teacherLessons = state.teacherLessons,
                reminderSettings = state.reminderSettings,
                parseState = state.teacherParseState,
                onAddLesson = viewModel::addTeacherLesson,
                onDeleteLesson = viewModel::deleteTeacherLesson,
                onParseScheduleText = viewModel::parseAndAddTeacherSchedule,
                onUpdateSettings = viewModel::updateReminderSettings,
                onTestNotification = viewModel::testReminderNotification,
                onTestMissedTaskAlert = viewModel::testMissedTaskAlert,
                onTestFlashcardNotification = viewModel::testFlashcardNotification,
                onOpenFlashcards = viewModel::openFlashcardsSheet,
                onDismiss = viewModel::dismissTeacherScheduleSheet
            )
        }

        if (state.showFlashcardsSheet) {
            FlashcardsSheet(
                cards = state.flashcards,
                isGenerating = state.flashcardsGenerating,
                errorMessage = state.flashcardsError,
                hasBooks = state.hasPlan,
                onGenerateClick = viewModel::generateAiFlashcards,
                onDeleteCard = viewModel::deleteFlashcard,
                onMarkCardSeen = viewModel::markFlashcardSeen,
                onDismiss = viewModel::dismissFlashcardsSheet
            )
        }

        state.activePlanDiff?.let { diff ->
            PlanDiffSheet(
                diff = diff,
                onDismiss = viewModel::dismissPlanDiff,
                onOpenYearPlan = { viewModel.selectTab(AppTab.YEAR) }
            )
        }
    }
