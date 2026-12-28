package com.example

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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.auth.UserProfileRepository
import com.example.auth.attemptAutoSignIn
import com.example.auth.isVerifiedAdmin
import com.example.auth.signOutUser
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
import com.example.ui.screens.YearPlanScreen
import com.example.ui.sheets.AddPdfSheet
import com.example.ui.sheets.InteractiveExamSheet
import com.example.ui.sheets.TaskDetailSheet
import com.example.ui.sheets.TeacherScheduleSheet
import com.example.ui.theme.AuroraMint
import com.example.ui.theme.IceWhite
import com.example.ui.theme.MistSecondary
import com.example.ui.theme.YoussefStudyTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Configure Firebase App Check with launch intent before UI, ViewModels, or Firebase operations
        configureAppCheck(this, intent)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        )

        setContent {
            YoussefStudyTheme {
                FullMarkRoot()
            }
        }
    }
}

@Composable
private fun FullMarkRoot() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val profileRepository = remember(context) { UserProfileRepository(context) }

    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }
    var showOnboarding by remember { mutableStateOf(true) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    LaunchedEffect(Unit) {
        if (Firebase.auth.currentUser == null) {
            attemptAutoSignIn(
                context = context,
                credentialManager = credentialManager,
                onAuthSuccess = { currentUser = Firebase.auth.currentUser },
                onUnauthenticated = { currentUser = null },
                scope = scope
            )
        }
    }

    LiquidGlassBackground {
        val user = currentUser
        if (user == null) {
            if (showOnboarding) {
                OnboardingScreen(
                    onContinueToAuth = { showOnboarding = false }
                )
            } else {
                BackHandler { showOnboarding = true }
                AuthScreen(
                    onAuthSuccess = { currentUser = Firebase.auth.currentUser },
                    onBackToFeatures = { showOnboarding = true }
                )
            }
        } else {
            val uid = user.uid
            LaunchedEffect(uid) {
                profileRepository.syncCurrentUserProfile()
            }
            key(uid) {
                YoussefStudyApp(
                    signedInEmail = user.email ?: user.displayName ?: "Signed in",
                    isAdmin = isVerifiedAdmin(),
                    onSignOutClick = {
                        signOutUser(
                            credentialManager = credentialManager,
                            scope = scope,
                            onSignOutComplete = { currentUser = null }
                        )
                    },
                    viewModel = viewModel(key = uid)
                )
            }
        }
    }
}

@Composable
private fun YoussefStudyApp(
    signedInEmail: String?,
    isAdmin: Boolean,
    onSignOutClick: () -> Unit,
    viewModel: StudyViewModel = viewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    // Support system back gesture returning from secondary tabs to Home
    BackHandler(enabled = state.activeTab != AppTab.HOME) {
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
                        signedInEmail = signedInEmail,
                        isAdmin = isAdmin,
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
                        onDeleteBook = viewModel::deleteBook
                    )
                    AppTab.COACH -> CoachFocusScreen(
                        state = state,
                        onSelectLanguage = viewModel::setPreferredLanguage,
                        onToggleWebSearch = viewModel::toggleCoachWebSearch,
                        onAttachPhoto = viewModel::attachCoachPhotoFromUri,
                        onClearPendingPhoto = viewModel::clearCoachPendingImage,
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
                onDismiss = viewModel::dismissTeacherScheduleSheet
            )
        }
    }
