package com.example.ui.sheets

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material.icons.rounded.Today
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.data.local.DailyScheduleEngine
import com.example.data.local.ReminderSettings
import com.example.data.local.TeacherLesson
import com.example.data.local.defaultTodayStartMillis
import com.example.reminders.StudyReminderScheduler
import com.example.ui.TeacherParseState
import com.example.ui.components.GlassBadge
import com.example.ui.components.LiquidGlassButton
import com.example.ui.components.LiquidGlassCard
import com.example.ui.components.LiquidGlassChip
import com.example.ui.components.LiquidGlassSecondaryButton
import com.example.ui.theme.AbyssDeep
import com.example.ui.theme.AuroraMint
import com.example.ui.theme.CoralRose
import com.example.ui.theme.GlacierCyan
import com.example.ui.theme.GlassRimMid
import com.example.ui.theme.IceWhite
import com.example.ui.theme.MistSecondary
import com.example.ui.theme.PeriwinkleIris
import com.example.ui.theme.SlateMuted
import java.util.Calendar

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TeacherScheduleSheet(
    teacherLessons: List<TeacherLesson>,
    reminderSettings: ReminderSettings,
    parseState: TeacherParseState,
    onAddLesson: (TeacherLesson) -> Unit,
    onDeleteLesson: (String) -> Unit,
    onParseScheduleText: (String) -> Unit,
    onUpdateSettings: (ReminderSettings) -> Unit,
    onTestNotification: () -> Unit,
    onTestMissedTaskAlert: () -> Unit = {},
    onTestFlashcardNotification: () -> Unit = {},
    onOpenFlashcards: () -> Unit = {},
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var pasteText by remember { mutableStateOf("") }
    var subject by remember { mutableStateOf("") }
    var teacherName by remember { mutableStateOf("") }
    var selectedDays by remember { mutableStateOf(setOf(Calendar.SUNDAY, Calendar.WEDNESDAY)) }
    var startHour by remember { mutableIntStateOf(17) }
    var startMinute by remember { mutableIntStateOf(0) }
    var durationMinutes by remember { mutableIntStateOf(60) }
    var reminderBefore by remember { mutableIntStateOf(20) }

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
    var canExactAlarms by remember { mutableStateOf(StudyReminderScheduler.canScheduleExactAlarms(context)) }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotifPermission = granted
        if (granted) {
            onTestNotification()
        }
    }

    val dayOrder = listOf(
        Calendar.SATURDAY,
        Calendar.SUNDAY,
        Calendar.MONDAY,
        Calendar.TUESDAY,
        Calendar.WEDNESDAY,
        Calendar.THURSDAY,
        Calendar.FRIDAY
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = AbyssDeep,
        contentColor = IceWhite,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 12.dp, bottom = 6.dp)
                    .size(width = 42.dp, height = 4.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color.White.copy(alpha = 0.28f))
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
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
                    Icon(Icons.Rounded.Alarm, contentDescription = null, tint = GlacierCyan)
                    Column {
                        Text(
                            text = "Teachers & Alarms",
                            style = MaterialTheme.typography.headlineSmall,
                            color = IceWhite
                        )
                        Text(
                            text = "Add teacher times & daily study reminders",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MistSecondary
                        )
                    }
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close", tint = MistSecondary)
                }
            }

            // Notifications & Alarm Settings Card
            LiquidGlassCard(cornerRadius = 22.dp, accentTint = GlacierCyan, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.NotificationsActive, contentDescription = null, tint = GlacierCyan, modifier = Modifier.size(18.dp))
                        Text("Daily Reminders & Alarms", style = MaterialTheme.typography.titleMedium, color = IceWhite)
                    }

                    ToggleSettingRow(
                        title = "Daily Study Reminder",
                        subtitle = "Reminds you every day at ${DailyScheduleEngine.formatTime12h(reminderSettings.dailyHour, reminderSettings.dailyMinute)}",
                        checked = reminderSettings.dailyEnabled,
                        onCheckedChange = { onUpdateSettings(reminderSettings.copy(dailyEnabled = it)) }
                    )

                    ToggleSettingRow(
                        title = "Alarm Sound Mode",
                        subtitle = "Uses loud alarm ringtone & vibration",
                        checked = reminderSettings.alarmStyle,
                        onCheckedChange = { onUpdateSettings(reminderSettings.copy(alarmStyle = it)) }
                    )

                    ToggleSettingRow(
                        title = "Teacher Lesson Alerts",
                        subtitle = "Reminds you before each weekly lesson",
                        checked = reminderSettings.teacherRemindersEnabled,
                        onCheckedChange = { onUpdateSettings(reminderSettings.copy(teacherRemindersEnabled = it)) }
                    )

                    // Daily time steppers
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Daily Time", style = MaterialTheme.typography.labelLarge, color = MistSecondary)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            IconButton(
                                onClick = {
                                    val nextH = (reminderSettings.dailyHour + 23) % 24
                                    onUpdateSettings(reminderSettings.copy(dailyHour = nextH))
                                }
                            ) {
                                Icon(Icons.Rounded.Remove, contentDescription = "Previous hour", tint = GlacierCyan)
                            }
                            GlassBadge(
                                text = DailyScheduleEngine.formatTime12h(reminderSettings.dailyHour, reminderSettings.dailyMinute),
                                accent = GlacierCyan
                            )
                            IconButton(
                                onClick = {
                                    val nextH = (reminderSettings.dailyHour + 1) % 24
                                    onUpdateSettings(reminderSettings.copy(dailyHour = nextH))
                                }
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = "Next hour", tint = GlacierCyan)
                            }
                            LiquidGlassChip(
                                label = if (reminderSettings.dailyMinute == 0) ":00" else ":30",
                                selected = false,
                                onClick = {
                                    val nextM = if (reminderSettings.dailyMinute == 0) 30 else 0
                                    onUpdateSettings(reminderSettings.copy(dailyMinute = nextM))
                                }
                            )
                        }
                    }

                    // Daily study budget
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Daily Self-Study Limit", style = MaterialTheme.typography.labelLarge, color = MistSecondary)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(60, 90, 120, 180).forEach { mins ->
                                LiquidGlassChip(
                                    label = "${mins}m",
                                    selected = reminderSettings.maxDailyStudyMinutes == mins,
                                    accent = AuroraMint,
                                    onClick = { onUpdateSettings(reminderSettings.copy(maxDailyStudyMinutes = mins)) }
                                )
                            }
                        }
                    }

                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !canExactAlarms) {
                        LiquidGlassCard(cornerRadius = 16.dp, accentTint = CoralRose, modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = CoralRose, modifier = Modifier.size(18.dp))
                                    Text(
                                        text = "Enable Exact Alarms so wake-up, sleep, and lesson alerts ring on the exact second.",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = IceWhite
                                    )
                                }
                                LiquidGlassSecondaryButton(
                                    text = "Enable Exact Alarms",
                                    icon = Icons.Rounded.Alarm,
                                    onClick = {
                                        runCatching {
                                            val exactIntent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                                                data = Uri.parse("package:${context.packageName}")
                                            }
                                            context.startActivity(exactIntent)
                                        }
                                        canExactAlarms = StudyReminderScheduler.canScheduleExactAlarms(context)
                                    },
                                    testTag = "request_exact_alarm_button",
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        LiquidGlassSecondaryButton(
                            text = if (reminderSettings.alarmStyle) "Test Alarm" else "Test Alert",
                            icon = Icons.Rounded.NotificationsActive,
                            onClick = {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasNotifPermission) {
                                    notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                } else {
                                    onTestNotification()
                                }
                            },
                            testTag = "test_reminder_button",
                            modifier = Modifier.weight(1f)
                        )
                        LiquidGlassSecondaryButton(
                            text = "Start Today",
                            icon = Icons.Rounded.Today,
                            onClick = {
                                onUpdateSettings(reminderSettings.copy(planStartDateMillis = defaultTodayStartMillis()))
                            },
                            testTag = "reset_plan_start_today_button",
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // Missed Tasks & Daily Flashcards Card
            LiquidGlassCard(cornerRadius = 22.dp, accentTint = PeriwinkleIris, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Style, contentDescription = null, tint = PeriwinkleIris, modifier = Modifier.size(18.dp))
                        Text("Missed Tasks & Daily Flashcards", style = MaterialTheme.typography.titleMedium, color = IceWhite)
                    }

                    ToggleSettingRow(
                        title = "Missed / Forgotten Task Alert",
                        subtitle = "Checks daily at ${DailyScheduleEngine.formatTime12h(reminderSettings.missedTaskHour, reminderSettings.missedTaskMinute)} for unfinished tasks",
                        checked = reminderSettings.missedTaskReminderEnabled,
                        onCheckedChange = { onUpdateSettings(reminderSettings.copy(missedTaskReminderEnabled = it)) }
                    )

                    if (reminderSettings.missedTaskReminderEnabled) {
                        CompactTimeStepperRow(
                            label = "Check Time",
                            hour = reminderSettings.missedTaskHour,
                            minute = reminderSettings.missedTaskMinute,
                            accent = CoralRose,
                            onTimeChange = { h, m ->
                                onUpdateSettings(reminderSettings.copy(missedTaskHour = h, missedTaskMinute = m))
                            }
                        )
                    }

                    ToggleSettingRow(
                        title = "Daily Flashcard Notification",
                        subtitle = "Sends a lesson Q&A card daily at ${DailyScheduleEngine.formatTime12h(reminderSettings.flashcardHour, reminderSettings.flashcardMinute)}",
                        checked = reminderSettings.flashcardReminderEnabled,
                        onCheckedChange = { onUpdateSettings(reminderSettings.copy(flashcardReminderEnabled = it)) }
                    )

                    if (reminderSettings.flashcardReminderEnabled) {
                        CompactTimeStepperRow(
                            label = "Card Time",
                            hour = reminderSettings.flashcardHour,
                            minute = reminderSettings.flashcardMinute,
                            accent = PeriwinkleIris,
                            onTimeChange = { h, m ->
                                onUpdateSettings(reminderSettings.copy(flashcardHour = h, flashcardMinute = m))
                            }
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        LiquidGlassSecondaryButton(
                            text = "Test Missed",
                            icon = Icons.Rounded.NotificationsActive,
                            onClick = onTestMissedTaskAlert,
                            testTag = "test_missed_task_alert_button",
                            modifier = Modifier.weight(1f)
                        )
                        LiquidGlassSecondaryButton(
                            text = "Test Card",
                            icon = Icons.Rounded.Style,
                            onClick = onTestFlashcardNotification,
                            testTag = "test_flashcard_notif_button",
                            modifier = Modifier.weight(1f)
                        )
                    }

                    LiquidGlassButton(
                        text = "Open Daily Flashcards Deck",
                        icon = Icons.Rounded.Style,
                        onClick = onOpenFlashcards,
                        testTag = "open_flashcards_from_sheet_button",
                        modifier = Modifier.fillMaxWidth()
                    )

                    // Number of Terms selector
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Terms in Your Study Year",
                            style = MaterialTheme.typography.labelLarge,
                            color = MistSecondary
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(1, 2, 3, 4).forEach { count ->
                                LiquidGlassChip(
                                    label = "$count ${if (count == 1) "Term" else "Terms"}",
                                    selected = reminderSettings.numberOfTerms.coerceIn(1, 4) == count,
                                    accent = AuroraMint,
                                    onClick = { onUpdateSettings(reminderSettings.copy(numberOfTerms = count)) }
                                )
                            }
                        }
                    }
                }
            }

            // AI Paste Schedule Section
            LiquidGlassCard(cornerRadius = 22.dp, accentTint = PeriwinkleIris, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = PeriwinkleIris, modifier = Modifier.size(18.dp))
                        Text("Paste Teacher Schedule (AI)", style = MaterialTheme.typography.titleMedium, color = IceWhite)
                    }
                    OutlinedTextField(
                        value = pasteText,
                        onValueChange = { pasteText = it },
                        placeholder = {
                            Text(
                                "e.g. Math with Mr. Ahmed Sun & Wed 5pm 90m\nأو: فيزياء يوم الثلاثاء الساعة 6 مساءً",
                                color = SlateMuted
                            )
                        },
                        minLines = 2,
                        maxLines = 4,
                        shape = RoundedCornerShape(16.dp),
                        colors = fieldColors(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("teacher_schedule_paste_input")
                    )
                    when (parseState) {
                        TeacherParseState.Loading -> {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), color = PeriwinkleIris, strokeWidth = 2.dp)
                                Text("Reading lesson times with AI...", style = MaterialTheme.typography.bodyMedium, color = MistSecondary)
                            }
                        }
                        is TeacherParseState.Error -> {
                            Text(parseState.message, style = MaterialTheme.typography.bodyMedium, color = CoralRose)
                        }
                        TeacherParseState.Idle -> Unit
                    }
                    LiquidGlassButton(
                        text = "Add Schedule with AI",
                        icon = Icons.Rounded.AutoAwesome,
                        enabled = pasteText.isNotBlank() && parseState !is TeacherParseState.Loading,
                        onClick = {
                            onParseScheduleText(pasteText)
                            pasteText = ""
                        },
                        testTag = "ai_parse_teacher_schedule_button",
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            // Manual Add Teacher Lesson Form
            LiquidGlassCard(cornerRadius = 22.dp, accentTint = AuroraMint, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.School, contentDescription = null, tint = AuroraMint, modifier = Modifier.size(18.dp))
                        Text("Add Lesson Manually", style = MaterialTheme.typography.titleMedium, color = IceWhite)
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedTextField(
                            value = subject,
                            onValueChange = { subject = it },
                            label = { Text("Subject", color = MistSecondary) },
                            placeholder = { Text("Math / عربي", color = SlateMuted) },
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            colors = fieldColors(),
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = teacherName,
                            onValueChange = { teacherName = it },
                            label = { Text("Teacher", color = MistSecondary) },
                            placeholder = { Text("Optional", color = SlateMuted) },
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            colors = fieldColors(),
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        dayOrder.forEach { day ->
                            LiquidGlassChip(
                                label = DailyScheduleEngine.shortDayName(day),
                                selected = day in selectedDays,
                                accent = AuroraMint,
                                onClick = {
                                    selectedDays = if (day in selectedDays) {
                                        if (selectedDays.size > 1) selectedDays - day else selectedDays
                                    } else {
                                        selectedDays + day
                                    }
                                }
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Start Time", style = MaterialTheme.typography.labelLarge, color = MistSecondary)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            IconButton(onClick = { startHour = (startHour + 23) % 24 }) {
                                Icon(Icons.Rounded.Remove, contentDescription = "Earlier hour", tint = AuroraMint)
                            }
                            GlassBadge(
                                text = DailyScheduleEngine.formatTime12h(startHour, startMinute),
                                accent = AuroraMint
                            )
                            IconButton(onClick = { startHour = (startHour + 1) % 24 }) {
                                Icon(Icons.Rounded.Add, contentDescription = "Later hour", tint = AuroraMint)
                            }
                            LiquidGlassChip(
                                label = if (startMinute == 0) ":00" else ":30",
                                selected = false,
                                onClick = { startMinute = if (startMinute == 0) 30 else 0 }
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(45, 60, 90, 120).forEach { dur ->
                            LiquidGlassChip(
                                label = "${dur}m",
                                selected = durationMinutes == dur,
                                accent = GlacierCyan,
                                onClick = { durationMinutes = dur }
                            )
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Alert:", style = MaterialTheme.typography.labelSmall, color = MistSecondary)
                        listOf(0, 15, 20, 30).forEach { before ->
                            LiquidGlassChip(
                                label = if (before == 0) "On time" else "-${before}m",
                                selected = reminderBefore == before,
                                accent = PeriwinkleIris,
                                onClick = { reminderBefore = before }
                            )
                        }
                    }

                    LiquidGlassSecondaryButton(
                        text = "Save Teacher Lesson",
                        icon = Icons.Rounded.Add,
                        enabled = subject.isNotBlank() && selectedDays.isNotEmpty(),
                        onClick = {
                            onAddLesson(
                                TeacherLesson(
                                    subject = subject.trim(),
                                    teacherName = teacherName.trim(),
                                    daysOfWeek = selectedDays,
                                    startHour = startHour,
                                    startMinute = startMinute,
                                    durationMinutes = durationMinutes,
                                    reminderMinutesBefore = reminderBefore
                                )
                            )
                            subject = ""
                            teacherName = ""
                        },
                        testTag = "save_manual_teacher_lesson_button",
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            // Saved teacher lessons list
            if (teacherLessons.isNotEmpty()) {
                Text(
                    text = "Saved Teacher Lessons (${teacherLessons.size})",
                    style = MaterialTheme.typography.titleMedium,
                    color = IceWhite
                )
                teacherLessons.forEach { lesson ->
                    val daysText = lesson.daysOfWeek.sorted().joinToString(", ") { DailyScheduleEngine.shortDayName(it) }
                    LiquidGlassCard(cornerRadius = 18.dp, accentTint = PeriwinkleIris, modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(Icons.Rounded.Schedule, contentDescription = null, tint = PeriwinkleIris, modifier = Modifier.size(20.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (lesson.teacherName.isNotBlank()) "${lesson.subject} • ${lesson.teacherName}" else lesson.subject,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = IceWhite
                                )
                                Text(
                                    text = "$daysText • ${DailyScheduleEngine.formatLessonRange(lesson)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MistSecondary
                                )
                            }
                            IconButton(onClick = { onDeleteLesson(lesson.id) }) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete lesson", tint = CoralRose, modifier = Modifier.size(20.dp))
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
        }
    }
}

@Composable
private fun ToggleSettingRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall, color = IceWhite)
            Text(text = subtitle, style = MaterialTheme.typography.labelSmall, color = MistSecondary)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = AbyssDeep,
                checkedTrackColor = GlacierCyan,
                uncheckedThumbColor = MistSecondary,
                uncheckedTrackColor = Color.White.copy(alpha = 0.12f)
            )
        )
    }
}

@Composable
private fun CompactTimeStepperRow(
    label: String,
    hour: Int,
    minute: Int,
    accent: Color,
    onTimeChange: (Int, Int) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = MistSecondary)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            IconButton(onClick = { onTimeChange((hour + 23) % 24, minute) }) {
                Icon(Icons.Rounded.Remove, contentDescription = "Previous hour", tint = accent)
            }
            GlassBadge(
                text = DailyScheduleEngine.formatTime12h(hour, minute),
                accent = accent
            )
            IconButton(onClick = { onTimeChange((hour + 1) % 24, minute) }) {
                Icon(Icons.Rounded.Add, contentDescription = "Next hour", tint = accent)
            }
            LiquidGlassChip(
                label = if (minute == 0) ":00" else ":30",
                selected = false,
                onClick = { onTimeChange(hour, if (minute == 0) 30 else 0) }
            )
        }
    }
}

@Composable
private fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = IceWhite,
    unfocusedTextColor = IceWhite,
    focusedBorderColor = GlacierCyan,
    unfocusedBorderColor = GlassRimMid,
    focusedContainerColor = Color.White.copy(alpha = 0.06f),
    unfocusedContainerColor = Color.White.copy(alpha = 0.04f),
    cursorColor = GlacierCyan
)
