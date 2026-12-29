package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Female
import androidx.compose.material.icons.rounded.Male
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.data.local.DailyScheduleEngine
import com.example.data.local.ReminderSettings
import com.example.data.local.StudentRoutineProfile
import com.example.data.local.computeRemainingStudyWeeks
import com.example.data.local.defaultStudyYearEndMillis
import com.example.data.local.formatDailyStudyDuration
import com.example.data.local.formatShortDate
import com.example.ui.components.GlassBadge
import com.example.ui.components.LiquidGlassCard
import com.example.ui.components.LiquidGlassChip
import com.example.ui.components.LiquidGlassSecondaryButton
import com.example.ui.theme.AbyssDeep
import com.example.ui.theme.AbyssNight
import com.example.ui.theme.AuroraMint
import com.example.ui.theme.CoralRose
import com.example.ui.theme.GlacierCyan
import com.example.ui.theme.GlassRimMid
import com.example.ui.theme.IceWhite
import com.example.ui.theme.MistSecondary
import com.example.ui.theme.PeriwinkleIris
import com.example.ui.theme.SkyPrism
import com.example.ui.theme.SlateMuted
import java.util.Calendar
import kotlin.math.roundToInt

private const val TOTAL_SETUP_STEPS = 4

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudentSetupScreen(
    initialProfile: StudentRoutineProfile,
    initialSettings: ReminderSettings,
    isEditMode: Boolean = false,
    onBack: (() -> Unit)? = null,
    onComplete: (StudentRoutineProfile, ReminderSettings) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    var step by remember { mutableIntStateOf(0) }
    var gender by remember { mutableStateOf(initialProfile.gender.ifBlank { "male" }) }
    var age by remember { mutableIntStateOf(initialProfile.age.coerceIn(8, 99)) }
    var dailyStudyMinutes by remember { mutableIntStateOf(initialSettings.maxDailyStudyMinutes.coerceIn(30, 600)) }

    var wakeUpEnabled by remember { mutableStateOf(initialSettings.wakeUpAlarmEnabled) }
    var wakeUpHour by remember { mutableIntStateOf(initialSettings.wakeUpHour.coerceIn(0, 23)) }
    var wakeUpMinute by remember { mutableIntStateOf(initialSettings.wakeUpMinute.coerceIn(0, 59)) }

    var sleepEnabled by remember { mutableStateOf(initialSettings.sleepAlarmEnabled) }
    var sleepHour by remember { mutableIntStateOf(initialSettings.sleepHour.coerceIn(0, 23)) }
    var sleepMinute by remember { mutableIntStateOf(initialSettings.sleepMinute.coerceIn(0, 59)) }

    var endDateMillis by remember {
        mutableLongStateOf(
            if (initialSettings.studyYearEndDateMillis > System.currentTimeMillis()) {
                initialSettings.studyYearEndDateMillis
            } else {
                defaultStudyYearEndMillis()
            }
        )
    }
    var numberOfTerms by remember { mutableIntStateOf(initialSettings.numberOfTerms.coerceIn(1, 4)) }

    var showWakePicker by remember { mutableStateOf(false) }
    var showSleepPicker by remember { mutableStateOf(false) }
    var showDatePicker by remember { mutableStateOf(false) }

    var hasNotifPermission by remember {
        mutableStateOf(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                    PackageManager.PERMISSION_GRANTED
            } else {
                true
            }
        )
    }
    var finishPendingAfterPermission by remember { mutableStateOf(false) }

    val finalizeAndSave: () -> Unit = {
        val nextProfile = StudentRoutineProfile(
            gender = gender,
            age = age.coerceIn(8, 99),
            onboardingCompleted = true
        )
        val nextSettings = initialSettings.copy(
            maxDailyStudyMinutes = dailyStudyMinutes.coerceIn(30, 600),
            wakeUpAlarmEnabled = wakeUpEnabled,
            wakeUpHour = wakeUpHour.coerceIn(0, 23),
            wakeUpMinute = wakeUpMinute.coerceIn(0, 59),
            sleepAlarmEnabled = sleepEnabled,
            sleepHour = sleepHour.coerceIn(0, 23),
            sleepMinute = sleepMinute.coerceIn(0, 59),
            studyYearEndDateMillis = endDateMillis,
            numberOfTerms = numberOfTerms.coerceIn(1, 4)
        )
        onComplete(nextProfile, nextSettings)
    }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotifPermission = granted
        if (finishPendingAfterPermission) {
            finishPendingAfterPermission = false
            finalizeAndSave()
        }
    }

    BackHandler(enabled = step > 0 || onBack != null) {
        if (step > 0) step -= 1 else onBack?.invoke()
    }

    val accentColor = when (step) {
        0 -> GlacierCyan
        1 -> PeriwinkleIris
        2 -> AuroraMint
        else -> SkyPrism
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top step bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (step > 0 || onBack != null) {
                    IconButton(
                        onClick = { if (step > 0) step -= 1 else onBack?.invoke() },
                        modifier = Modifier.testTag("setup_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Previous step",
                            tint = IceWhite
                        )
                    }
                } else {
                    Spacer(modifier = Modifier.size(48.dp))
                }
                GlassBadge(
                    text = if (isEditMode) "UPDATE ROUTINE • ${step + 1}/$TOTAL_SETUP_STEPS" else "STEP ${step + 1} OF $TOTAL_SETUP_STEPS",
                    accent = accentColor
                )
                Spacer(modifier = Modifier.size(48.dp))
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Animated dot bar
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                repeat(TOTAL_SETUP_STEPS) { idx ->
                    val selected = idx == step
                    val done = idx < step
                    val width by animateDpAsState(
                        targetValue = if (selected) 28.dp else 10.dp,
                        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                        label = "setup_dot_width"
                    )
                    val color by animateColorAsState(
                        targetValue = when {
                            selected -> accentColor
                            done -> AuroraMint.copy(alpha = 0.7f)
                            else -> Color.White.copy(alpha = 0.22f)
                        },
                        label = "setup_dot_color"
                    )
                    Box(
                        modifier = Modifier
                            .height(8.dp)
                            .width(width)
                            .clip(CircleShape)
                            .background(color)
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Step content
            AnimatedContent(
                targetState = step,
                transitionSpec = {
                    val forward = targetState > initialState
                    (slideInHorizontally { if (forward) it / 4 else -it / 4 } + fadeIn())
                        .togetherWith(slideOutHorizontally { if (forward) -it / 4 else it / 4 } + fadeOut())
                },
                label = "setup_step_content",
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) { activeStep ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    when (activeStep) {
                        0 -> AboutYouStep(
                            gender = gender,
                            onSelectGender = { gender = it },
                            age = age,
                            onAgeChange = { age = it.coerceIn(8, 99) }
                        )
                        1 -> DailyStudyStep(
                            dailyMinutes = dailyStudyMinutes,
                            onDailyMinutesChange = { dailyStudyMinutes = it.coerceIn(30, 600) }
                        )
                        2 -> WakeSleepAlarmsStep(
                            wakeUpEnabled = wakeUpEnabled,
                            onWakeUpEnabledChange = { wakeUpEnabled = it },
                            wakeUpHour = wakeUpHour,
                            wakeUpMinute = wakeUpMinute,
                            onPickWakeUpTime = { showWakePicker = true },
                            sleepEnabled = sleepEnabled,
                            onSleepEnabledChange = { sleepEnabled = it },
                            sleepHour = sleepHour,
                            sleepMinute = sleepMinute,
                            onPickSleepTime = { showSleepPicker = true },
                            hasNotifPermission = hasNotifPermission,
                            onRequestNotifPermission = {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                }
                            }
                        )
                        else -> StudyYearEndStep(
                            endDateMillis = endDateMillis,
                            onSelectEndDate = { endDateMillis = it },
                            onOpenDatePicker = { showDatePicker = true },
                            numberOfTerms = numberOfTerms,
                            onSelectNumberOfTerms = { numberOfTerms = it.coerceIn(1, 4) }
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Primary Next / Finish Button
            val isLast = step == TOTAL_SETUP_STEPS - 1
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(Brush.linearGradient(listOf(GlacierCyan, SkyPrism, PeriwinkleIris)))
                    .border(1.2.dp, Color.White.copy(alpha = 0.72f), RoundedCornerShape(999.dp))
                    .testTag(if (isLast) "setup_finish_button" else "setup_next_button")
                    .clickable {
                        if (!isLast) {
                            step += 1
                        } else {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                !hasNotifPermission &&
                                (wakeUpEnabled || sleepEnabled)
                            ) {
                                finishPendingAfterPermission = true
                                notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                finalizeAndSave()
                            }
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = if (isLast) {
                            if (isEditMode) "Save Routine & Alarms" else "Save & Start Studying"
                        } else {
                            "Continue"
                        },
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = AbyssNight
                    )
                    Icon(
                        imageVector = if (isLast) Icons.Rounded.CheckCircle else Icons.AutoMirrored.Rounded.ArrowForward,
                        contentDescription = null,
                        tint = AbyssNight,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }

    if (showWakePicker) {
        GlassTimePickerDialog(
            title = "Wake-Up Alarm Time",
            initialHour = wakeUpHour,
            initialMinute = wakeUpMinute,
            onDismiss = { showWakePicker = false },
            onConfirm = { h, m ->
                wakeUpHour = h
                wakeUpMinute = m
                wakeUpEnabled = true
                showWakePicker = false
            }
        )
    }

    if (showSleepPicker) {
        GlassTimePickerDialog(
            title = "Sleep Alarm Time",
            initialHour = sleepHour,
            initialMinute = sleepMinute,
            onDismiss = { showSleepPicker = false },
            onConfirm = { h, m ->
                sleepHour = h
                sleepMinute = m
                sleepEnabled = true
                showSleepPicker = false
            }
        )
    }

    if (showDatePicker) {
        val datePickerState = rememberDatePickerState(
            initialSelectedDateMillis = endDateMillis
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        datePickerState.selectedDateMillis?.let { picked ->
                            val minAllowed = System.currentTimeMillis() + 7L * 24L * 60L * 60L * 1000L
                            endDateMillis = picked.coerceAtLeast(minAllowed)
                        }
                        showDatePicker = false
                    }
                ) {
                    Text("Confirm", color = GlacierCyan)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text("Cancel", color = MistSecondary)
                }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }
}

@Composable
private fun AboutYouStep(
    gender: String,
    onSelectGender: (String) -> Unit,
    age: Int,
    onAgeChange: (Int) -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = "Tell Us About You",
            style = MaterialTheme.typography.headlineLarge,
            color = IceWhite,
            textAlign = TextAlign.Center
        )
        Text(
            text = "This helps Full Mark and your AI Coach tailor study pacing and explanations.",
            style = MaterialTheme.typography.bodyMedium,
            color = MistSecondary,
            textAlign = TextAlign.Center
        )
    }

    LiquidGlassCard(
        elevated = true,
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
            Text(
                text = "Gender",
                style = MaterialTheme.typography.titleMedium,
                color = IceWhite
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                GenderOptionCard(
                    label = "Male",
                    icon = Icons.Rounded.Male,
                    selected = gender == "male",
                    accent = GlacierCyan,
                    testTag = "setup_gender_male",
                    onClick = { onSelectGender("male") },
                    modifier = Modifier.weight(1f)
                )
                GenderOptionCard(
                    label = "Female",
                    icon = Icons.Rounded.Female,
                    selected = gender == "female",
                    accent = PeriwinkleIris,
                    testTag = "setup_gender_female",
                    onClick = { onSelectGender("female") },
                    modifier = Modifier.weight(1f)
                )
            }
            GenderOptionCard(
                label = "Prefer not to say",
                icon = Icons.Rounded.Person,
                selected = gender == "other",
                accent = AuroraMint,
                testTag = "setup_gender_other",
                onClick = { onSelectGender("other") },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }

    LiquidGlassCard(
        cornerRadius = 24.dp,
        accentTint = PeriwinkleIris,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Your Age",
                style = MaterialTheme.typography.titleMedium,
                color = IceWhite
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                IconButton(
                    onClick = { onAgeChange(age - 1) },
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.08f))
                        .border(1.dp, GlassRimMid, CircleShape)
                        .testTag("setup_age_minus")
                ) {
                    Icon(Icons.Rounded.Remove, contentDescription = "Decrease age", tint = IceWhite)
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "$age",
                        style = MaterialTheme.typography.displayMedium.copy(fontWeight = FontWeight.Bold),
                        color = IceWhite
                    )
                    Text(
                        text = "years old",
                        style = MaterialTheme.typography.labelSmall,
                        color = MistSecondary
                    )
                }
                IconButton(
                    onClick = { onAgeChange(age + 1) },
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.08f))
                        .border(1.dp, GlassRimMid, CircleShape)
                        .testTag("setup_age_plus")
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = "Increase age", tint = IceWhite)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(14, 16, 17, 18, 20, 22).forEach { preset ->
                    LiquidGlassChip(
                        label = "$preset",
                        selected = age == preset,
                        accent = PeriwinkleIris,
                        onClick = { onAgeChange(preset) }
                    )
                }
            }
        }
    }
}

@Composable
private fun GenderOptionCard(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    accent: Color,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .height(56.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(if (selected) accent.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.05f))
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) accent else GlassRimMid,
                shape = RoundedCornerShape(18.dp)
            )
            .testTag(testTag)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (selected) accent else MistSecondary,
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.titleSmall,
            color = if (selected) IceWhite else MistSecondary
        )
    }
}

@Composable
private fun DailyStudyStep(
    dailyMinutes: Int,
    onDailyMinutesChange: (Int) -> Unit
) {
    val weeklyHours = ((dailyMinutes * 7) / 60f).roundToInt().coerceAtLeast(1)

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = "Daily Study Goal",
            style = MaterialTheme.typography.headlineLarge,
            color = IceWhite,
            textAlign = TextAlign.Center
        )
        Text(
            text = "How much time can you realistically study every day?",
            style = MaterialTheme.typography.bodyMedium,
            color = MistSecondary,
            textAlign = TextAlign.Center
        )
    }

    LiquidGlassCard(
        elevated = true,
        cornerRadius = 26.dp,
        accentTint = PeriwinkleIris,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(PeriwinkleIris.copy(alpha = 0.2f))
                    .border(1.2.dp, PeriwinkleIris.copy(alpha = 0.6f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Schedule,
                    contentDescription = null,
                    tint = PeriwinkleIris,
                    modifier = Modifier.size(30.dp)
                )
            }
            Text(
                text = formatDailyStudyDuration(dailyMinutes),
                style = MaterialTheme.typography.displayMedium.copy(fontWeight = FontWeight.Bold),
                color = IceWhite
            )
            GlassBadge(
                text = "≈ $weeklyHours HOURS / WEEK",
                accent = AuroraMint
            )
            Slider(
                value = dailyMinutes.toFloat(),
                onValueChange = { raw ->
                    val snapped = ((raw / 15f).roundToInt() * 15).coerceIn(30, 600)
                    onDailyMinutesChange(snapped)
                },
                valueRange = 30f..600f,
                colors = SliderDefaults.colors(
                    thumbColor = GlacierCyan,
                    activeTrackColor = PeriwinkleIris,
                    inactiveTrackColor = Color.White.copy(alpha = 0.16f)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("setup_daily_study_slider")
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("30m", style = MaterialTheme.typography.labelSmall, color = SlateMuted)
                Text("5h", style = MaterialTheme.typography.labelSmall, color = SlateMuted)
                Text("10h", style = MaterialTheme.typography.labelSmall, color = SlateMuted)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
            ) {
                listOf(60 to "1h", 120 to "2h", 180 to "3h", 240 to "4h").forEach { (mins, label) ->
                    LiquidGlassChip(
                        label = label,
                        selected = dailyMinutes == mins,
                        accent = PeriwinkleIris,
                        onClick = { onDailyMinutesChange(mins) }
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
            ) {
                listOf(300 to "5h", 360 to "6h", 480 to "8h").forEach { (mins, label) ->
                    LiquidGlassChip(
                        label = label,
                        selected = dailyMinutes == mins,
                        accent = GlacierCyan,
                        onClick = { onDailyMinutesChange(mins) }
                    )
                }
            }
        }
    }
}

@Composable
private fun WakeSleepAlarmsStep(
    wakeUpEnabled: Boolean,
    onWakeUpEnabledChange: (Boolean) -> Unit,
    wakeUpHour: Int,
    wakeUpMinute: Int,
    onPickWakeUpTime: () -> Unit,
    sleepEnabled: Boolean,
    onSleepEnabledChange: (Boolean) -> Unit,
    sleepHour: Int,
    sleepMinute: Int,
    onPickSleepTime: () -> Unit,
    hasNotifPermission: Boolean,
    onRequestNotifPermission: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = "Wake-Up & Sleep Alarms",
            style = MaterialTheme.typography.headlineLarge,
            color = IceWhite,
            textAlign = TextAlign.Center
        )
        Text(
            text = "Full Mark schedules your study sessions between these hours and sets real daily alarms.",
            style = MaterialTheme.typography.bodyMedium,
            color = MistSecondary,
            textAlign = TextAlign.Center
        )
    }

    AlarmTimeCard(
        title = "Wake-Up Time",
        subtitle = "Start your day & daily wake-up alarm",
        timeLabel = DailyScheduleEngine.formatTime12h(wakeUpHour, wakeUpMinute),
        icon = Icons.Rounded.WbSunny,
        accent = GlacierCyan,
        enabled = wakeUpEnabled,
        onToggle = onWakeUpEnabledChange,
        onPickTime = onPickWakeUpTime,
        testTagCard = "setup_wake_time_button",
        testTagSwitch = "setup_wake_alarm_switch"
    )

    AlarmTimeCard(
        title = "Sleep Time",
        subtitle = "Rest on time & nightly bedtime alarm",
        timeLabel = DailyScheduleEngine.formatTime12h(sleepHour, sleepMinute),
        icon = Icons.Rounded.Bedtime,
        accent = PeriwinkleIris,
        enabled = sleepEnabled,
        onToggle = onSleepEnabledChange,
        onPickTime = onPickSleepTime,
        testTagCard = "setup_sleep_time_button",
        testTagSwitch = "setup_sleep_alarm_switch"
    )

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasNotifPermission) {
        LiquidGlassCard(
            cornerRadius = 20.dp,
            accentTint = CoralRose,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Rounded.Alarm, contentDescription = null, tint = CoralRose, modifier = Modifier.size(18.dp))
                    Text(
                        text = "Allow notifications so your wake-up and sleep alarms can ring.",
                        style = MaterialTheme.typography.bodySmall,
                        color = IceWhite
                    )
                }
                LiquidGlassSecondaryButton(
                    text = "Allow Alarm Notifications",
                    icon = Icons.Rounded.Alarm,
                    onClick = onRequestNotifPermission,
                    testTag = "setup_notif_permission_button",
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun AlarmTimeCard(
    title: String,
    subtitle: String,
    timeLabel: String,
    icon: ImageVector,
    accent: Color,
    enabled: Boolean,
    onToggle: (Boolean) -> Unit,
    onPickTime: () -> Unit,
    testTagCard: String,
    testTagSwitch: String
) {
    LiquidGlassCard(
        elevated = true,
        cornerRadius = 24.dp,
        accentTint = accent,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(accent.copy(alpha = 0.2f))
                            .border(1.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(14.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(22.dp))
                    }
                    Column {
                        Text(title, style = MaterialTheme.typography.titleMedium, color = IceWhite)
                        Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MistSecondary)
                    }
                }
                Switch(
                    checked = enabled,
                    onCheckedChange = onToggle,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = AbyssNight,
                        checkedTrackColor = accent
                    ),
                    modifier = Modifier.testTag(testTagSwitch)
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.White.copy(alpha = 0.06f))
                    .border(1.dp, if (enabled) accent.copy(alpha = 0.5f) else GlassRimMid, RoundedCornerShape(16.dp))
                    .testTag(testTagCard)
                    .clickable(onClick = onPickTime)
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = timeLabel,
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                    color = if (enabled) IceWhite else MistSecondary
                )
                GlassBadge(
                    text = if (enabled) "TAP TO CHANGE" else "ALARM OFF",
                    accent = if (enabled) accent else SlateMuted
                )
            }
        }
    }
}

@Composable
private fun StudyYearEndStep(
    endDateMillis: Long,
    onSelectEndDate: (Long) -> Unit,
    onOpenDatePicker: () -> Unit,
    numberOfTerms: Int,
    onSelectNumberOfTerms: (Int) -> Unit
) {
    val weeksRemaining = computeRemainingStudyWeeks(endDateMillis)

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = "End of Your Study Year",
            style = MaterialTheme.typography.headlineLarge,
            color = IceWhite,
            textAlign = TextAlign.Center
        )
        Text(
            text = "When do your final exams or studying year finish? We'll pace every PDF plan to match.",
            style = MaterialTheme.typography.bodyMedium,
            color = MistSecondary,
            textAlign = TextAlign.Center
        )
    }

    LiquidGlassCard(
        elevated = true,
        cornerRadius = 26.dp,
        accentTint = SkyPrism,
        onClick = onOpenDatePicker,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("setup_end_date_button")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(SkyPrism.copy(alpha = 0.2f))
                    .border(1.2.dp, SkyPrism.copy(alpha = 0.6f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.CalendarMonth,
                    contentDescription = null,
                    tint = SkyPrism,
                    modifier = Modifier.size(30.dp)
                )
            }
            Text(
                text = formatShortDate(endDateMillis),
                style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                color = IceWhite
            )
            GlassBadge(
                text = "$weeksRemaining WEEKS REMAINING",
                accent = AuroraMint
            )
            Text(
                text = "Tap here to open the calendar picker",
                style = MaterialTheme.typography.labelSmall,
                color = MistSecondary
            )
        }
    }

    LiquidGlassCard(
        cornerRadius = 22.dp,
        accentTint = GlacierCyan,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Quick Select",
                style = MaterialTheme.typography.labelLarge,
                color = MistSecondary
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                QuickDateChip("+3 mo", monthsAheadMillis(3), endDateMillis, onSelectEndDate, Modifier.weight(1f))
                QuickDateChip("+6 mo", monthsAheadMillis(6), endDateMillis, onSelectEndDate, Modifier.weight(1f))
                QuickDateChip("+9 mo", monthsAheadMillis(9), endDateMillis, onSelectEndDate, Modifier.weight(1f))
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                QuickDateChip("Next June", nextMonthOccurrenceMillis(Calendar.JUNE, 20), endDateMillis, onSelectEndDate, Modifier.weight(1f))
                QuickDateChip("Next July", nextMonthOccurrenceMillis(Calendar.JULY, 15), endDateMillis, onSelectEndDate, Modifier.weight(1f))
            }
        }
    }

    LiquidGlassCard(
        cornerRadius = 22.dp,
        accentTint = PeriwinkleIris,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Terms in Your Studying Year",
                style = MaterialTheme.typography.titleMedium,
                color = IceWhite
            )
            Text(
                text = "Plans start with Term 1 and split your syllabus evenly across your terms plus final review.",
                style = MaterialTheme.typography.labelSmall,
                color = MistSecondary
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(1, 2, 3, 4).forEach { count ->
                    LiquidGlassChip(
                        label = if (count == 1) "1 Term" else "$count Terms",
                        selected = numberOfTerms == count,
                        accent = PeriwinkleIris,
                        onClick = { onSelectNumberOfTerms(count) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun QuickDateChip(
    label: String,
    targetMillis: Long,
    currentMillis: Long,
    onSelect: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val selected = kotlin.math.abs(targetMillis - currentMillis) < 2L * 24L * 60L * 60L * 1000L
    Box(
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) GlacierCyan.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.06f))
            .border(1.dp, if (selected) GlacierCyan else GlassRimMid, RoundedCornerShape(14.dp))
            .clickable { onSelect(targetMillis) },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) IceWhite else MistSecondary
        )
    }
}

private fun monthsAheadMillis(months: Int): Long {
    val cal = Calendar.getInstance()
    cal.set(Calendar.HOUR_OF_DAY, 0)
    cal.set(Calendar.MINUTE, 0)
    cal.set(Calendar.SECOND, 0)
    cal.set(Calendar.MILLISECOND, 0)
    cal.add(Calendar.MONTH, months)
    return cal.timeInMillis
}

private fun nextMonthOccurrenceMillis(month: Int, dayOfMonth: Int): Long {
    val now = Calendar.getInstance()
    val target = Calendar.getInstance().apply {
        set(Calendar.MONTH, month)
        set(Calendar.DAY_OF_MONTH, dayOfMonth)
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
        if (timeInMillis <= now.timeInMillis + 14L * 24L * 60L * 60L * 1000L) {
            add(Calendar.YEAR, 1)
        }
    }
    return target.timeInMillis
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GlassTimePickerDialog(
    title: String,
    initialHour: Int,
    initialMinute: Int,
    onDismiss: () -> Unit,
    onConfirm: (Int, Int) -> Unit
) {
    val state = rememberTimePickerState(
        initialHour = initialHour,
        initialMinute = initialMinute,
        is24Hour = false
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AbyssDeep,
        titleContentColor = IceWhite,
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        text = {
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                TimePicker(state = state)
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(state.hour, state.minute) }) {
                Text("Save Time", color = GlacierCyan)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = MistSecondary)
            }
        }
    )
}
