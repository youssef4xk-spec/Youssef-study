package com.example.ui.screens

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.auth.AuthResult
import com.example.auth.CloudSyncStatus
import com.example.auth.EmailAuthHelper
import com.example.auth.FirestoreAppDataSync
import com.example.auth.FirestoreUserSync
import com.example.auth.LocalAccount
import com.example.auth.LocalAccountStore
import com.example.data.local.DailyScheduleEngine
import com.example.data.local.ReminderSettings
import com.example.data.local.StudentRoutineProfile
import com.example.data.local.computeRemainingStudyWeeks
import com.example.data.local.formatDailyStudyDuration
import com.example.data.local.formatGenderLabel
import com.example.data.local.formatShortDate
import com.example.ui.StudyLanguage
import com.example.ui.components.GlassBadge
import com.example.ui.components.LiquidGlassButton
import com.example.ui.components.LiquidGlassCard
import com.example.ui.components.LiquidGlassChip
import com.example.ui.components.LiquidGlassSecondaryButton
import com.example.ui.theme.AbyssNight
import com.example.ui.theme.AuroraMint
import com.example.ui.theme.CoralRose
import com.example.ui.theme.GlacierCyan
import com.example.ui.theme.GlassRimMid
import com.example.ui.theme.IceWhite
import com.example.ui.theme.MistSecondary
import com.example.ui.theme.PeriwinkleIris
import com.example.ui.theme.SkyPrism
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun ProfileScreen(
    account: LocalAccount,
    accountStore: LocalAccountStore,
    preferredLanguage: StudyLanguage,
    studentProfile: StudentRoutineProfile,
    reminderSettings: ReminderSettings,
    booksCount: Int,
    completedTasksCount: Int,
    totalTasksCount: Int,
    teacherLessonsCount: Int,
    cloudSyncStatus: CloudSyncStatus,
    onSyncNowClick: () -> Unit,
    onSelectLanguage: (StudyLanguage) -> Unit,
    onOpenTeacherSchedule: () -> Unit,
    onOpenRoutineEditor: () -> Unit,
    onAccountUpdated: (LocalAccount) -> Unit,
    onBack: () -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var avatarBitmap by remember(account.avatarPath) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(account.avatarPath) {
        avatarBitmap = withContext(Dispatchers.IO) {
            accountStore.loadAvatarBitmap(account.avatarPath)
        }
    }

    var username by remember(account.id, account.username) { mutableStateOf(account.username) }
    var gradeOrGoal by remember(account.id, account.gradeOrGoal) { mutableStateOf(account.gradeOrGoal) }
    var bio by remember(account.id, account.bio) { mutableStateOf(account.bio) }

    var profileMessage by remember { mutableStateOf<String?>(null) }
    var profileIsError by remember { mutableStateOf(false) }

    var currentPassword by remember { mutableStateOf("") }
    var newPassword by remember { mutableStateOf("") }
    var confirmNewPassword by remember { mutableStateOf("") }
    var showCurrentPass by remember { mutableStateOf(false) }
    var showNewPass by remember { mutableStateOf(false) }
    var showConfirmPass by remember { mutableStateOf(false) }
    var isUpdatingPassword by remember { mutableStateOf(false) }
    var passwordMessage by remember { mutableStateOf<String?>(null) }
    var passwordIsError by remember { mutableStateOf(false) }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val res = accountStore.saveAvatarFromUri(account.id, uri)
                when (res) {
                    is AuthResult.Success -> {
                        onAccountUpdated(res.account)
                        profileIsError = false
                        profileMessage = "Profile photo updated & backed up!"
                        scope.launch {
                            FirestoreAppDataSync.upsertAvatar(context, accountStore, res.account.avatarPath)
                        }
                    }
                    is AuthResult.Error -> {
                        profileIsError = true
                        profileMessage = res.message
                    }
                }
            }
        }
    }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = IceWhite,
        unfocusedTextColor = IceWhite,
        focusedBorderColor = GlacierCyan,
        unfocusedBorderColor = GlassRimMid,
        focusedLabelColor = GlacierCyan,
        unfocusedLabelColor = MistSecondary,
        focusedContainerColor = Color.White.copy(alpha = 0.08f),
        unfocusedContainerColor = Color.White.copy(alpha = 0.05f),
        cursorColor = GlacierCyan,
        focusedLeadingIconColor = GlacierCyan,
        unfocusedLeadingIconColor = MistSecondary,
        focusedTrailingIconColor = GlacierCyan,
        unfocusedTrailingIconColor = MistSecondary
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars)
            .imePadding(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Top Header
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("profile_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back to Home",
                            tint = IceWhite
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "MY PROFILE",
                            style = MaterialTheme.typography.labelMedium,
                            color = GlacierCyan
                        )
                        Text(
                            text = account.username,
                            style = MaterialTheme.typography.headlineMedium,
                            color = IceWhite
                        )
                    }
                }
            }

            // Avatar + Email + Quick Stats Card
            item {
                LiquidGlassCard(
                    elevated = true,
                    cornerRadius = 28.dp,
                    accentTint = GlacierCyan,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Box(
                            modifier = Modifier.size(116.dp),
                            contentAlignment = Alignment.BottomEnd
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(112.dp)
                                    .align(Alignment.Center)
                                    .clip(CircleShape)
                                    .background(
                                        Brush.linearGradient(
                                            listOf(GlacierCyan.copy(alpha = 0.3f), PeriwinkleIris.copy(alpha = 0.3f))
                                        )
                                    )
                                    .border(
                                        width = 2.dp,
                                        brush = Brush.verticalGradient(
                                            listOf(Color.White.copy(alpha = 0.78f), GlacierCyan.copy(alpha = 0.4f))
                                        ),
                                        shape = CircleShape
                                    )
                                    .testTag("profile_avatar_picker")
                                    .clickable {
                                        photoPickerLauncher.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                val bmp = avatarBitmap
                                if (bmp != null) {
                                    Image(
                                        bitmap = bmp.asImageBitmap(),
                                        contentDescription = "Your profile photo",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Image(
                                        painter = painterResource(R.drawable.ic_full_mark_mascot_1798426604435),
                                        contentDescription = "Default Full Mark avatar",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                            }

                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(Brush.linearGradient(listOf(GlacierCyan, SkyPrism)))
                                    .border(1.5.dp, AbyssNight, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CameraAlt,
                                    contentDescription = "Change profile photo",
                                    tint = AbyssNight,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = account.username,
                                style = MaterialTheme.typography.titleLarge,
                                color = IceWhite
                            )
                            Text(
                                text = account.email,
                                style = MaterialTheme.typography.bodySmall,
                                color = MistSecondary
                            )
                            if (account.isEmailVerified) {
                                GlassBadge(text = "EMAIL VERIFIED", accent = AuroraMint)
                            } else {
                                GlassBadge(text = "EMAIL UNVERIFIED", accent = CoralRose)
                            }
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            LiquidGlassSecondaryButton(
                                text = "Choose Photo",
                                icon = Icons.Rounded.CameraAlt,
                                onClick = {
                                    photoPickerLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                testTag = "profile_choose_photo_button",
                                modifier = Modifier.weight(1f)
                            )
                            if (account.avatarPath != null) {
                                LiquidGlassSecondaryButton(
                                    text = "Remove",
                                    icon = Icons.Rounded.DeleteOutline,
                                    onClick = {
                                        when (val res = accountStore.removeAvatar(account.id)) {
                                            is AuthResult.Success -> {
                                                onAccountUpdated(res.account)
                                                profileIsError = false
                                                profileMessage = "Profile photo removed."
                                                scope.launch {
                                                    FirestoreAppDataSync.deleteAvatar(context)
                                                }
                                            }
                                            is AuthResult.Error -> {
                                                profileIsError = true
                                                profileMessage = res.message
                                            }
                                        }
                                    },
                                    testTag = "profile_remove_photo_button"
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ProfileStatPill("Books", "$booksCount", GlacierCyan, Modifier.weight(1f))
                            ProfileStatPill("Done", "$completedTasksCount/$totalTasksCount", AuroraMint, Modifier.weight(1f))
                            ProfileStatPill("Lessons", "$teacherLessonsCount", PeriwinkleIris, Modifier.weight(1f))
                        }
                    }
                }
            }

            // Firebase Cloud Backup & Sync Card
            item {
                val hasError = !cloudSyncStatus.lastError.isNullOrBlank()
                val syncAccent = when {
                    hasError -> CoralRose
                    cloudSyncStatus.isSyncing -> PeriwinkleIris
                    cloudSyncStatus.isSignedInToFirebase -> AuroraMint
                    else -> CoralRose
                }
                val syncBadgeText = when {
                    cloudSyncStatus.isSyncing -> "SYNCING..."
                    hasError -> "SYNC ISSUE"
                    !cloudSyncStatus.isSignedInToFirebase -> "NOT CONNECTED"
                    cloudSyncStatus.hasPendingLocalChanges -> "PENDING SYNC"
                    else -> "BACKED UP"
                }
                LiquidGlassCard(
                    cornerRadius = 24.dp,
                    accentTint = syncAccent,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = if (hasError || !cloudSyncStatus.isSignedInToFirebase) {
                                        Icons.Rounded.CloudOff
                                    } else {
                                        Icons.Rounded.CloudDone
                                    },
                                    contentDescription = null,
                                    tint = syncAccent,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text("Firebase Cloud Backup", style = MaterialTheme.typography.titleMedium, color = IceWhite)
                            }
                            GlassBadge(text = syncBadgeText, accent = syncAccent)
                        }

                        Text(
                            text = "Books, chapters, teacher progress, tasks, exams, chats, flashcards, alarms, and settings sync to your account so updates or reinstalls keep your data.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MistSecondary
                        )

                        if (cloudSyncStatus.lastSyncedAtMs > 0L) {
                            Text(
                                text = "Saved in cloud: ${cloudSyncStatus.cloudBooksCount} books • ${cloudSyncStatus.cloudTasksCount} sessions • ${cloudSyncStatus.cloudMessagesCount} chats • ${cloudSyncStatus.cloudFlashcardsCount} flashcards",
                                style = MaterialTheme.typography.labelSmall,
                                color = AuroraMint
                            )
                        }

                        cloudSyncStatus.lastError?.let { err ->
                            Text(
                                text = err,
                                style = MaterialTheme.typography.bodySmall,
                                color = CoralRose
                            )
                        }

                        LiquidGlassSecondaryButton(
                            text = if (cloudSyncStatus.isSyncing) "Syncing With Firebase..." else "Back Up & Sync Now",
                            icon = if (cloudSyncStatus.isSyncing) null else Icons.Rounded.Sync,
                            enabled = !cloudSyncStatus.isSyncing,
                            onClick = onSyncNowClick,
                            testTag = "profile_sync_now_button",
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            // Edit Username / Goal / Bio Card
            item {
                LiquidGlassCard(
                    cornerRadius = 24.dp,
                    accentTint = PeriwinkleIris,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Rounded.Badge, contentDescription = null, tint = PeriwinkleIris, modifier = Modifier.size(20.dp))
                            Text("Profile Details", style = MaterialTheme.typography.titleMedium, color = IceWhite)
                        }

                        OutlinedTextField(
                            value = if (account.isEmailVerified) "${account.email} (Verified)" else account.email,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Email") },
                            leadingIcon = { Icon(Icons.Rounded.Email, contentDescription = null) },
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            colors = fieldColors,
                            modifier = Modifier.fillMaxWidth()
                        )

                        OutlinedTextField(
                            value = username,
                            onValueChange = { username = it; profileMessage = null },
                            label = { Text("Username") },
                            leadingIcon = { Icon(Icons.Rounded.Person, contentDescription = null) },
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            colors = fieldColors,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("profile_username_input")
                        )

                        OutlinedTextField(
                            value = gradeOrGoal,
                            onValueChange = { gradeOrGoal = it; profileMessage = null },
                            label = { Text("Grade / Study Goal") },
                            leadingIcon = { Icon(Icons.Rounded.School, contentDescription = null) },
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            colors = fieldColors,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("profile_goal_input")
                        )

                        OutlinedTextField(
                            value = bio,
                            onValueChange = { bio = it; profileMessage = null },
                            label = { Text("Short Bio / Note") },
                            maxLines = 3,
                            shape = RoundedCornerShape(16.dp),
                            colors = fieldColors,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("profile_bio_input")
                        )

                        if (profileMessage != null) {
                            Text(
                                text = profileMessage.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = if (profileIsError) CoralRose else AuroraMint
                            )
                        }

                        LiquidGlassButton(
                            text = "Save Profile",
                            icon = Icons.Rounded.CheckCircle,
                            onClick = {
                                when (val res = accountStore.updateProfile(account.id, username, gradeOrGoal, bio)) {
                                    is AuthResult.Success -> {
                                        onAccountUpdated(res.account)
                                        profileIsError = false
                                        profileMessage = "Profile saved!"
                                        scope.launch {
                                            FirestoreUserSync.upsertUserProfile(
                                                context = context,
                                                account = res.account,
                                                allowClearFields = true
                                            )
                                        }
                                    }
                                    is AuthResult.Error -> {
                                        profileIsError = true
                                        profileMessage = res.message
                                    }
                                }
                            },
                            testTag = "profile_save_button",
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            // Change Password Card (updates Firebase Auth password)
            item {
                LiquidGlassCard(
                    cornerRadius = 24.dp,
                    accentTint = AuroraMint,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Rounded.Lock, contentDescription = null, tint = AuroraMint, modifier = Modifier.size(20.dp))
                            Text("Change Password", style = MaterialTheme.typography.titleMedium, color = IceWhite)
                        }

                        OutlinedTextField(
                            value = currentPassword,
                            onValueChange = { currentPassword = it; passwordMessage = null },
                            label = { Text("Current Password") },
                            leadingIcon = { Icon(Icons.Rounded.Lock, contentDescription = null) },
                            trailingIcon = {
                                IconButton(onClick = { showCurrentPass = !showCurrentPass }) {
                                    Icon(
                                        imageVector = if (showCurrentPass) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                        contentDescription = if (showCurrentPass) "Hide password" else "Show password"
                                    )
                                }
                            },
                            visualTransformation = if (showCurrentPass) VisualTransformation.None else PasswordVisualTransformation(),
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            shape = RoundedCornerShape(16.dp),
                            colors = fieldColors,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("profile_current_password_input")
                        )

                        OutlinedTextField(
                            value = newPassword,
                            onValueChange = { newPassword = it; passwordMessage = null },
                            label = { Text("New Password") },
                            leadingIcon = { Icon(Icons.Rounded.Lock, contentDescription = null) },
                            trailingIcon = {
                                IconButton(onClick = { showNewPass = !showNewPass }) {
                                    Icon(
                                        imageVector = if (showNewPass) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                        contentDescription = if (showNewPass) "Hide password" else "Show password"
                                    )
                                }
                            },
                            visualTransformation = if (showNewPass) VisualTransformation.None else PasswordVisualTransformation(),
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            shape = RoundedCornerShape(16.dp),
                            colors = fieldColors,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("profile_new_password_input")
                        )

                        OutlinedTextField(
                            value = confirmNewPassword,
                            onValueChange = { confirmNewPassword = it; passwordMessage = null },
                            label = { Text("Confirm New Password") },
                            leadingIcon = { Icon(Icons.Rounded.Lock, contentDescription = null) },
                            trailingIcon = {
                                IconButton(onClick = { showConfirmPass = !showConfirmPass }) {
                                    Icon(
                                        imageVector = if (showConfirmPass) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                        contentDescription = if (showConfirmPass) "Hide password" else "Show password"
                                    )
                                }
                            },
                            visualTransformation = if (showConfirmPass) VisualTransformation.None else PasswordVisualTransformation(),
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            shape = RoundedCornerShape(16.dp),
                            colors = fieldColors,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("profile_confirm_password_input")
                        )

                        if (passwordMessage != null) {
                            Text(
                                text = passwordMessage.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = if (passwordIsError) CoralRose else AuroraMint
                            )
                        }

                        LiquidGlassSecondaryButton(
                            text = if (isUpdatingPassword) "Updating..." else "Update Password",
                            icon = if (isUpdatingPassword) null else Icons.Rounded.Lock,
                            onClick = {
                                if (isUpdatingPassword) return@LiquidGlassSecondaryButton
                                passwordMessage = null
                                isUpdatingPassword = true
                                val cur = currentPassword
                                val next = newPassword
                                val conf = confirmNewPassword
                                val validationError = accountStore.validatePasswordChangeInput(cur, next, conf)
                                if (validationError != null) {
                                    isUpdatingPassword = false
                                    passwordIsError = true
                                    passwordMessage = validationError
                                    return@LiquidGlassSecondaryButton
                                }
                                scope.launch {
                                    val res = EmailAuthHelper.changePassword(context, account.email, cur, next)
                                    isUpdatingPassword = false
                                    res.onSuccess {
                                        accountStore.updateLocalPasswordHashIfMatched(account.id, next)
                                        currentPassword = ""
                                        newPassword = ""
                                        confirmNewPassword = ""
                                        passwordIsError = false
                                        passwordMessage = "Password updated in Firebase!"
                                    }.onFailure { err ->
                                        passwordIsError = true
                                        passwordMessage = err.message ?: "Could not update password."
                                    }
                                }
                            },
                            testTag = "profile_update_password_button",
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            // Study Preferences & Alarms
            item {
                LiquidGlassCard(
                    cornerRadius = 24.dp,
                    accentTint = GlacierCyan,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text("Study Preferences", style = MaterialTheme.typography.titleMedium, color = IceWhite)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StudyLanguage.entries.forEach { lang ->
                                LiquidGlassChip(
                                    label = lang.label,
                                    selected = preferredLanguage == lang,
                                    accent = if (lang == StudyLanguage.ARABIC) AuroraMint else GlacierCyan,
                                    onClick = { onSelectLanguage(lang) }
                                )
                            }
                        }
                        LiquidGlassSecondaryButton(
                            text = "Manage Teachers & Alarms",
                            icon = Icons.Rounded.Alarm,
                            onClick = onOpenTeacherSchedule,
                            testTag = "profile_alarms_button",
                            modifier = Modifier.fillMaxWidth()
                        )
                        val wakeTxt = DailyScheduleEngine.formatTime12h(reminderSettings.wakeUpHour, reminderSettings.wakeUpMinute)
                        val sleepTxt = DailyScheduleEngine.formatTime12h(reminderSettings.sleepHour, reminderSettings.sleepMinute)
                        val weeksLeft = computeRemainingStudyWeeks(reminderSettings.studyYearEndDateMillis)
                        Text(
                            text = "${formatGenderLabel(studentProfile.gender)} • Age ${studentProfile.age} • ${formatDailyStudyDuration(reminderSettings.maxDailyStudyMinutes)}/day\n" +
                                "Wake: $wakeTxt (${if (reminderSettings.wakeUpAlarmEnabled) "Alarm ON" else "OFF"}) • Sleep: $sleepTxt (${if (reminderSettings.sleepAlarmEnabled) "Alarm ON" else "OFF"})\n" +
                                "Study year ends: ${formatShortDate(reminderSettings.studyYearEndDateMillis)} (~${weeksLeft}w left)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MistSecondary
                        )
                        LiquidGlassSecondaryButton(
                            text = "Edit Routine, Wake/Sleep & Year End",
                            icon = Icons.Rounded.School,
                            onClick = onOpenRoutineEditor,
                            testTag = "profile_edit_routine_button",
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            // Sign Out
            item {
                LiquidGlassCard(
                    cornerRadius = 20.dp,
                    accentTint = CoralRose,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("profile_sign_out_button")
                            .clickable(onClick = onSignOut)
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Logout,
                            contentDescription = null,
                            tint = CoralRose,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.size(8.dp))
                        Text(
                            text = "Sign Out",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = CoralRose
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileStatPill(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(accent.copy(alpha = 0.14f))
            .border(1.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
            .padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = IceWhite
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MistSecondary
        )
    }
}
