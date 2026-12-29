package com.example.ui.screens

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.LibraryAdd
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.runtime.remember
import com.example.data.local.DailyScheduleEngine
import com.example.data.local.defaultTodayStartMillis
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.auth.LocalAccount
import com.example.data.local.StudyTaskEntity
import com.example.ui.StudyUiState
import com.example.ui.components.GlassBadge
import com.example.ui.components.LiquidGlassButton
import com.example.ui.components.LiquidGlassCard
import com.example.ui.components.LiquidGlassSecondaryButton
import com.example.ui.components.LiquidProgressRing
import com.example.ui.theme.AuroraMint
import com.example.ui.theme.GlacierCyan
import com.example.ui.theme.IceWhite
import com.example.ui.theme.MistSecondary
import com.example.ui.theme.PeriwinkleIris
import com.example.ui.theme.SkyPrism
import com.example.ui.theme.SlateMuted
import com.example.ui.theme.accentColorForKey

@Composable
fun HomeScreen(
    state: StudyUiState,
    account: LocalAccount? = null,
    avatarBitmap: Bitmap? = null,
    onOpenProfile: () -> Unit = {},
    onSignOutClick: () -> Unit = {},
    onAddPdfClick: () -> Unit,
    onOpenYearPlan: () -> Unit,
    onOpenTeacherSchedule: () -> Unit,
    onStartMockExam: () -> Unit,
    onToggleTask: (StudyTaskEntity) -> Unit,
    onTaskClick: (StudyTaskEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    val todayMillis = remember { defaultTodayStartMillis() }
    val todaySchedule = remember(state.tasks, state.teacherLessons, state.reminderSettings) {
        val map = DailyScheduleEngine.buildScheduleMap(state.tasks, state.teacherLessons, state.reminderSettings)
        DailyScheduleEngine.getScheduleForDate(todayMillis, map, state.teacherLessons)
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 680.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 120.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "FULL MARK • v9.0",
                            style = MaterialTheme.typography.labelMedium,
                            color = GlacierCyan
                        )
                        Text(
                            text = if (state.hasPlan) {
                                state.planMeta?.yearTitle ?: "My Study Year"
                            } else {
                                "Your AI Study Studio"
                            },
                            style = MaterialTheme.typography.headlineLarge,
                            color = IceWhite,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    LiquidGlassSecondaryButton(
                        text = "Alarms",
                        icon = Icons.Rounded.Alarm,
                        onClick = onOpenTeacherSchedule,
                        testTag = "home_alarms_icon_button"
                    )
                }
            }

            if (account != null) {
                item {
                    LiquidGlassCard(
                        cornerRadius = 20.dp,
                        accentTint = PeriwinkleIris,
                        onClick = onOpenProfile,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("home_profile_card")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 12.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .border(1.2.dp, GlacierCyan.copy(alpha = 0.6f), CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                if (avatarBitmap != null) {
                                    Image(
                                        bitmap = avatarBitmap.asImageBitmap(),
                                        contentDescription = "Profile photo",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Image(
                                        painter = painterResource(R.drawable.ic_full_mark_mascot_1798426604435),
                                        contentDescription = "Default profile avatar",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = account.username,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = IceWhite,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = account.email,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MistSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                text = "Profile",
                                style = MaterialTheme.typography.labelLarge,
                                color = AuroraMint,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .testTag("home_open_profile_button")
                                    .clickable(onClick = onOpenProfile)
                                    .padding(horizontal = 10.dp, vertical = 12.dp)
                            )
                            Text(
                                text = "Sign out",
                                style = MaterialTheme.typography.labelLarge,
                                color = GlacierCyan,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .testTag("home_sign_out_button")
                                    .clickable(onClick = onSignOutClick)
                                    .padding(horizontal = 10.dp, vertical = 12.dp)
                            )
                        }
                    }
                }
            }

            if (!state.hasPlan) {
                item {
                    EmptyHomeOnboarding(
                        onAddPdfClick = onAddPdfClick,
                        onOpenCalendar = onOpenYearPlan,
                        onOpenTeacherSchedule = onOpenTeacherSchedule
                    )
                }
            } else {
                item {
                    ActiveHeroCard(
                        state = state,
                        onAddPdfClick = onAddPdfClick,
                        onOpenYearPlan = onOpenYearPlan,
                        onStartMockExam = onStartMockExam
                    )
                }

                // Today's Calendar snapshot card
                item {
                    LiquidGlassCard(
                        cornerRadius = 22.dp,
                        accentTint = PeriwinkleIris,
                        onClick = onOpenYearPlan,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CalendarMonth,
                                contentDescription = null,
                                tint = GlacierCyan,
                                modifier = Modifier.size(22.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Today • ${DailyScheduleEngine.fullDateLabel(todayMillis)}",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = IceWhite
                                )
                                Text(
                                    text = "${todaySchedule.studyTasks.size} study session(s) • ${todaySchedule.teacherLessons.size} teacher lesson(s)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MistSecondary
                                )
                            }
                            Icon(Icons.Rounded.ChevronRight, contentDescription = "Open calendar", tint = MistSecondary)
                        }
                    }
                }

                item {
                    TermBreakdownRow(state = state)
                }

                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Up Next • Week ${state.currentWeek}",
                            style = MaterialTheme.typography.titleLarge,
                            color = IceWhite
                        )
                        Text(
                            text = "Calendar",
                            style = MaterialTheme.typography.labelLarge,
                            color = GlacierCyan,
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .clickable(onClick = onOpenYearPlan)
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                        )
                    }
                }

                val nextTasks = state.tasks.filter { !it.isCompleted }.take(6)
                    .ifEmpty { state.tasks.takeLast(4) }

                items(nextTasks, key = { it.id }) { task ->
                    StudyTaskGlassRow(
                        task = task,
                        onToggle = { onToggleTask(task) },
                        onClick = { onTaskClick(task) }
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyHomeOnboarding(
    onAddPdfClick: () -> Unit,
    onOpenCalendar: () -> Unit,
    onOpenTeacherSchedule: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        LiquidGlassCard(
            elevated = true,
            cornerRadius = 30.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                val previewPainter = if (LocalInspectionMode.current) {
                    painterResource(R.drawable.img_empty_books_glass_1798357186051)
                } else null

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(4f / 3f)
                        .clip(RoundedCornerShape(22.dp))
                ) {
                    AsyncImage(
                        model = R.drawable.img_empty_books_glass_1798357186051,
                        contentDescription = "Floating frosted glass study books",
                        placeholder = previewPainter,
                        error = previewPainter,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(Color.Transparent, Color(0x99060C22))
                                )
                            )
                    )
                }

                Spacer(modifier = Modifier.height(18.dp))

                Text(
                    text = "Turn PDF books into a daily plan",
                    style = MaterialTheme.typography.headlineSmall,
                    color = IceWhite
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Upload your PDFs and add your teacher lesson times. Full Mark schedules what to study every day, sends alarms, and connects your AI Coach to Google Search & photos.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MistSecondary
                )

                Spacer(modifier = Modifier.height(20.dp))

                LiquidGlassButton(
                    text = "Upload First Study PDF",
                    icon = Icons.Rounded.UploadFile,
                    onClick = onAddPdfClick,
                    testTag = "empty_upload_pdf_button",
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    LiquidGlassSecondaryButton(
                        text = "Calendar",
                        icon = Icons.Rounded.CalendarMonth,
                        onClick = onOpenCalendar,
                        testTag = "empty_open_calendar_button",
                        modifier = Modifier.weight(1f)
                    )
                    LiquidGlassSecondaryButton(
                        text = "Teachers & Alarms",
                        icon = Icons.Rounded.Alarm,
                        onClick = onOpenTeacherSchedule,
                        testTag = "empty_open_alarms_button",
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            FeatureGlassRow(
                icon = Icons.Rounded.CalendarMonth,
                title = "Daily Calendar & Teacher Lessons",
                subtitle = "Add your private lesson times manually or paste text for AI to slot around your daily study.",
                accent = GlacierCyan
            )
            FeatureGlassRow(
                icon = Icons.Rounded.Alarm,
                title = "Notifications & Alarm Reminders",
                subtitle = "Set daily study alarms and weekly alerts before each teacher lesson starts.",
                accent = PeriwinkleIris
            )
            FeatureGlassRow(
                icon = Icons.Rounded.AutoAwesome,
                title = "Coach with Google Search & Photos",
                subtitle = "Browse live web sources, upload homework photos, and request educational diagrams.",
                accent = AuroraMint
            )
        }
    }
}

@Composable
private fun FeatureGlassRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    accent: Color
) {
    LiquidGlassCard(cornerRadius = 22.dp, accentTint = accent, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.20f))
                    .border(1.dp, accent.copy(alpha = 0.45f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(22.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = IceWhite
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MistSecondary
                )
            }
        }
    }
}

@Composable
private fun ActiveHeroCard(
    state: StudyUiState,
    onAddPdfClick: () -> Unit,
    onOpenYearPlan: () -> Unit,
    onStartMockExam: () -> Unit
) {
    val percent = (state.overallProgress * 100).toInt()
    val totalHours = (state.totalMinutes / 60.0).let { String.format("%.1fh", it) }
    val previewPainter = if (LocalInspectionMode.current) {
        painterResource(R.drawable.img_study_hero_glass_1798357185649)
    } else null

    LiquidGlassCard(
        elevated = true,
        cornerRadius = 30.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            AsyncImage(
                model = R.drawable.img_study_hero_glass_1798357185649,
                contentDescription = "Iridescent liquid glass background",
                placeholder = previewPainter,
                error = previewPainter,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .matchParentSize()
            )
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                Color(0xD9071028),
                                Color(0xBF0A1636),
                                Color(0x700B1B40)
                            )
                        )
                    )
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val dailyLabel = com.example.data.local.formatHoursPerDayLabel(state.reminderSettings.maxDailyStudyMinutes)
                        val studiedPart = if (state.studiedSecondsToday > 0) {
                            " • Today ${com.example.data.local.formatStudiedElapsed(state.studiedSecondsToday)}"
                        } else ""
                        Text(
                            text = "${state.books.size} ${if (state.books.size == 1) "Book" else "Books"} • $dailyLabel$studiedPart",
                            style = MaterialTheme.typography.labelMedium,
                            color = GlacierCyan
                        )
                        Text(
                            text = "${state.completedCount} of ${state.tasks.size} sessions done",
                            style = MaterialTheme.typography.headlineSmall,
                            color = IceWhite
                        )
                        AnimatedVisibility(visible = !state.planMeta?.strategySummary.isNullOrBlank()) {
                            Text(
                                text = state.planMeta?.strategySummary.orEmpty(),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MistSecondary,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    LiquidProgressRing(
                        progress = state.overallProgress,
                        size = 86.dp,
                        strokeWidth = 8.dp,
                        label = "$percent%",
                        subLabel = totalHours
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    LiquidGlassButton(
                        text = "Take Exam",
                        icon = Icons.Rounded.AutoAwesome,
                        onClick = onStartMockExam,
                        testTag = "home_mock_exam_button",
                        modifier = Modifier.weight(1f)
                    )
                    LiquidGlassSecondaryButton(
                        text = "Add PDF",
                        icon = Icons.Rounded.AddCircleOutline,
                        onClick = onAddPdfClick,
                        testTag = "home_merge_pdf_button"
                    )
                    LiquidGlassSecondaryButton(
                        text = "Plan",
                        icon = Icons.Rounded.MenuBook,
                        onClick = onOpenYearPlan,
                        testTag = "home_timeline_button"
                    )
                }
            }
        }
    }
}

@Composable
private fun TermBreakdownRow(state: StudyUiState) {
    val accents = listOf(GlacierCyan, SkyPrism, PeriwinkleIris, com.example.ui.theme.AmberPearl)
    val dynamicTerms = com.example.data.local.termKeysForCount(state.reminderSettings.numberOfTerms)
        .mapIndexed { idx, key ->
            Triple(key, com.example.data.local.termLabelForKey(key), accents.getOrElse(idx) { GlacierCyan })
        }
    val terms = dynamicTerms + Triple("REVIEW", "Review", AuroraMint)

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        terms.forEach { (key, label, accent) ->
            val termTasks = state.tasks.filter { it.term == key }
            val done = termTasks.count { it.isCompleted }
            val progress = if (termTasks.isEmpty()) 0f else done.toFloat() / termTasks.size

            LiquidGlassCard(
                cornerRadius = 20.dp,
                accentTint = accent,
                modifier = Modifier.weight(1f)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MistSecondary
                    )
                    Text(
                        text = "$done/${termTasks.size}",
                        style = MaterialTheme.typography.titleMedium,
                        color = IceWhite
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(5.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.14f))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(progress.coerceIn(0f, 1f))
                                .height(5.dp)
                                .clip(CircleShape)
                                .background(accent)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun StudyTaskGlassRow(
    task: StudyTaskEntity,
    onToggle: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = accentColorForKey(task.accentKey)

    LiquidGlassCard(
        cornerRadius = 22.dp,
        accentTint = if (task.isCompleted) AuroraMint else accent,
        onClick = onClick,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onToggle,
                modifier = Modifier.testTag("task_toggle_${task.id}")
            ) {
                Icon(
                    imageVector = if (task.isCompleted) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                    contentDescription = if (task.isCompleted) "Mark incomplete" else "Mark complete",
                    tint = if (task.isCompleted) AuroraMint else accent,
                    modifier = Modifier.size(24.dp)
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    GlassBadge(text = "W${task.weekNumber}", accent = accent)
                    if (task.examPassed) {
                        GlassBadge(text = "Exam ${task.lastExamScorePercent}%", accent = AuroraMint)
                    } else if (!task.isCompleted) {
                        GlassBadge(text = "15-Q Exam", accent = com.example.ui.theme.AmberPearl)
                    }
                    if (task.teacherCovered) {
                        GlassBadge(text = "Teacher Done", accent = PeriwinkleIris)
                    }
                    Text(
                        text = task.bookTitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = SlateMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = task.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (task.isCompleted) MistSecondary else IceWhite,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = task.chapterName,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MistSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Schedule,
                            contentDescription = null,
                            tint = SlateMuted,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = "${task.estimatedMinutes}m",
                            style = MaterialTheme.typography.labelSmall,
                            color = SlateMuted
                        )
                    }
                }
            }

            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = "Open study guide",
                tint = MistSecondary.copy(alpha = 0.65f),
                modifier = Modifier
                    .padding(end = 8.dp)
                    .size(20.dp)
            )
        }
    }
}
