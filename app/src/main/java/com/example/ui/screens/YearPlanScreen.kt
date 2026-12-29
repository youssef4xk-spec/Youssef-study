package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.School
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.local.DailyScheduleEngine
import com.example.data.local.DailyTimelineEntry
import com.example.data.local.StudyTaskEntity
import com.example.data.local.defaultTodayStartMillis
import com.example.ui.StudyUiState
import com.example.ui.TaskFilter
import com.example.ui.YearViewMode
import com.example.ui.components.GlassBadge
import com.example.ui.components.LiquidGlassButton
import com.example.ui.components.LiquidGlassCard
import com.example.ui.components.LiquidGlassChip
import com.example.ui.components.LiquidGlassSecondaryButton
import com.example.ui.theme.AuroraMint
import com.example.ui.theme.GlacierCyan
import com.example.ui.theme.IceWhite
import com.example.ui.theme.MistSecondary
import com.example.ui.theme.PeriwinkleIris
import com.example.ui.theme.SkyPrism
import com.example.ui.theme.SlateMuted
import java.util.Calendar

@Composable
fun YearPlanScreen(
    state: StudyUiState,
    onSelectViewMode: (YearViewMode) -> Unit,
    onSelectCalendarDay: (Long) -> Unit,
    onOpenTeacherSchedule: () -> Unit,
    onSelectFilter: (TaskFilter) -> Unit,
    onToggleTask: (StudyTaskEntity) -> Unit,
    onTaskClick: (StudyTaskEntity) -> Unit,
    onAddPdfClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scheduleMap = remember(state.tasks, state.teacherLessons, state.reminderSettings) {
        DailyScheduleEngine.buildScheduleMap(
            tasks = state.tasks,
            teacherLessons = state.teacherLessons,
            settings = state.reminderSettings
        )
    }
    val selectedDaySchedule = remember(state.selectedCalendarDayMillis, scheduleMap, state.teacherLessons, state.reminderSettings) {
        DailyScheduleEngine.getScheduleForDate(
            dateMillis = state.selectedCalendarDayMillis,
            scheduleMap = scheduleMap,
            teacherLessons = state.teacherLessons,
            settings = state.reminderSettings
        )
    }
    val timelineEntries = remember(selectedDaySchedule) {
        DailyScheduleEngine.buildTimelineEntries(selectedDaySchedule)
    }
    val todayMillis = remember { defaultTodayStartMillis() }
    val weekStartMillis = remember(state.selectedCalendarDayMillis) {
        val cal = Calendar.getInstance().apply { timeInMillis = state.selectedCalendarDayMillis }
        cal.set(Calendar.DAY_OF_WEEK, cal.firstDayOfWeek)
        DailyScheduleEngine.startOfDayMillis(cal.timeInMillis)
    }

    val grouped = state.filteredTasks.groupBy { it.term }
    val activeTermKeys = com.example.data.local.termKeysForCount(state.reminderSettings.numberOfTerms)
    val termOrder = activeTermKeys + "REVIEW"

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 680.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 124.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = if (state.yearViewMode == YearViewMode.CALENDAR) "DAILY CALENDAR" else "ACADEMIC ROADMAP",
                            style = MaterialTheme.typography.labelMedium,
                            color = GlacierCyan
                        )
                        Text(
                            text = if (state.yearViewMode == YearViewMode.CALENDAR) "Your Schedule" else "Full-Year Plan",
                            style = MaterialTheme.typography.headlineLarge,
                            color = IceWhite
                        )
                    }
                    LiquidGlassSecondaryButton(
                        text = "Alarms",
                        icon = Icons.Rounded.Alarm,
                        onClick = onOpenTeacherSchedule,
                        testTag = "open_teacher_schedule_button"
                    )
                }
            }

            // View Mode toggle: Calendar vs Roadmap
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    YearViewMode.entries.forEach { mode ->
                        LiquidGlassChip(
                            label = mode.label,
                            selected = state.yearViewMode == mode,
                            accent = if (mode == YearViewMode.CALENDAR) GlacierCyan else PeriwinkleIris,
                            onClick = { onSelectViewMode(mode) }
                        )
                    }
                    Spacer(modifier = Modifier.weight(1f))
                    GlassBadge(
                        text = "${state.teacherLessons.size} lessons",
                        accent = PeriwinkleIris
                    )
                }
            }

            if (state.yearViewMode == YearViewMode.CALENDAR) {
                // Interactive 7-day calendar strip card
                item {
                    LiquidGlassCard(
                        elevated = true,
                        cornerRadius = 26.dp,
                        accentTint = GlacierCyan,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(
                                    onClick = {
                                        onSelectCalendarDay(DailyScheduleEngine.addDays(state.selectedCalendarDayMillis, -7))
                                    }
                                ) {
                                    Icon(Icons.Rounded.ChevronLeft, contentDescription = "Previous week", tint = GlacierCyan)
                                }
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(
                                        text = DailyScheduleEngine.monthYearLabel(state.selectedCalendarDayMillis),
                                        style = MaterialTheme.typography.titleMedium,
                                        color = IceWhite
                                    )
                                    Text(
                                        text = DailyScheduleEngine.fullDateLabel(state.selectedCalendarDayMillis),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MistSecondary
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        onSelectCalendarDay(DailyScheduleEngine.addDays(state.selectedCalendarDayMillis, 7))
                                    }
                                ) {
                                    Icon(Icons.Rounded.ChevronRight, contentDescription = "Next week", tint = GlacierCyan)
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                (0 until 7).forEach { offset ->
                                    val dayMillis = DailyScheduleEngine.addDays(weekStartMillis, offset)
                                    val dayKey = DailyScheduleEngine.dayKeyFromMillis(dayMillis)
                                    val cal = Calendar.getInstance().apply { timeInMillis = dayMillis }
                                    val dayNum = cal.get(Calendar.DAY_OF_MONTH)
                                    val dayLabel = DailyScheduleEngine.shortDayName(cal.get(Calendar.DAY_OF_WEEK))
                                    val dayInfo = scheduleMap[dayKey]
                                    val hasTasks = dayInfo?.studyTasks?.isNotEmpty() == true
                                    val hasLessons = dayInfo?.teacherLessons?.isNotEmpty() == true ||
                                        state.teacherLessons.any { cal.get(Calendar.DAY_OF_WEEK) in it.daysOfWeek }
                                    val isSelected = dayKey == DailyScheduleEngine.dayKeyFromMillis(state.selectedCalendarDayMillis)
                                    val isToday = dayKey == DailyScheduleEngine.dayKeyFromMillis(todayMillis)

                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(16.dp))
                                            .background(
                                                when {
                                                    isSelected -> GlacierCyan.copy(alpha = 0.24f)
                                                    isToday -> Color.White.copy(alpha = 0.08f)
                                                    else -> Color.Transparent
                                                }
                                            )
                                            .border(
                                                width = if (isSelected || isToday) 1.dp else 0.dp,
                                                color = when {
                                                    isSelected -> GlacierCyan
                                                    isToday -> PeriwinkleIris.copy(alpha = 0.6f)
                                                    else -> Color.Transparent
                                                },
                                                shape = RoundedCornerShape(16.dp)
                                            )
                                            .clickable { onSelectCalendarDay(dayMillis) }
                                            .padding(vertical = 10.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = dayLabel,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (isSelected) GlacierCyan else SlateMuted
                                        )
                                        Text(
                                            text = "$dayNum",
                                            style = MaterialTheme.typography.titleMedium.copy(
                                                fontWeight = if (isSelected || isToday) FontWeight.Bold else FontWeight.Medium
                                            ),
                                            color = if (isSelected) IceWhite else MistSecondary
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                            if (hasTasks) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(5.dp)
                                                        .clip(CircleShape)
                                                        .background(AuroraMint)
                                                )
                                            }
                                            if (hasLessons) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(5.dp)
                                                        .clip(CircleShape)
                                                        .background(PeriwinkleIris)
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            if (DailyScheduleEngine.dayKeyFromMillis(state.selectedCalendarDayMillis) != DailyScheduleEngine.dayKeyFromMillis(todayMillis)) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                                    LiquidGlassChip(
                                        label = "Jump to Today",
                                        selected = false,
                                        accent = AuroraMint,
                                        onClick = { onSelectCalendarDay(todayMillis) }
                                    )
                                }
                            }
                        }
                    }
                }

                // Daily awake window & study budget summary
                item {
                    LiquidGlassCard(
                        cornerRadius = 20.dp,
                        accentTint = GlacierCyan,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("daily_budget_summary_card")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Awake ${DailyScheduleEngine.formatRange(selectedDaySchedule.wakeMins, selectedDaySchedule.sleepMins)}",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = IceWhite
                                )
                                Text(
                                    text = "Free ${DailyScheduleEngine.formatDurationCompact(selectedDaySchedule.totalFreeMinutes)} • Goal ${DailyScheduleEngine.formatDurationCompact(state.reminderSettings.maxDailyStudyMinutes)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MistSecondary
                                )
                            }
                            GlassBadge(
                                text = "Planned ${DailyScheduleEngine.formatDurationCompact(selectedDaySchedule.scheduledStudyMinutes)}",
                                accent = AuroraMint
                            )
                        }
                    }
                }

                // Unified chronological timeline header
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Daily Timeline",
                            style = MaterialTheme.typography.titleLarge,
                            color = IceWhite
                        )
                        GlassBadge(
                            text = "${selectedDaySchedule.teacherLessons.size} lessons • ${selectedDaySchedule.studyTasks.size} study",
                            accent = AuroraMint
                        )
                    }
                }

                if (timelineEntries.isEmpty()) {
                    item {
                        LiquidGlassCard(cornerRadius = 22.dp, modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(Icons.Rounded.CalendarMonth, contentDescription = null, tint = GlacierCyan)
                                Text(
                                    text = if (!state.hasPlan) "No study books uploaded yet" else "Light review / rest day",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = IceWhite
                                )
                                Text(
                                    text = if (!state.hasPlan) {
                                        "Upload a PDF book and Full Mark will fit every session into your free hours between lessons, wake-up, and sleep."
                                    } else {
                                        "No lessons or sessions assigned for this date. Use it for rest, revision, or a mock exam."
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MistSecondary
                                )
                                if (!state.hasPlan) {
                                    LiquidGlassButton(
                                        text = "Add Study PDF",
                                        icon = Icons.Rounded.AddCircleOutline,
                                        onClick = onAddPdfClick,
                                        testTag = "calendar_empty_add_pdf_button"
                                    )
                                }
                            }
                        }
                    }
                } else {
                    items(
                        items = timelineEntries,
                        key = { entry ->
                            when (entry) {
                                is DailyTimelineEntry.LessonEntry -> "lesson_${entry.lesson.id}"
                                is DailyTimelineEntry.StudyEntry -> "sched_${entry.scheduled.task.id}"
                            }
                        }
                    ) { entry ->
                        when (entry) {
                            is DailyTimelineEntry.LessonEntry -> {
                                val lesson = entry.lesson
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        text = "${DailyScheduleEngine.formatLessonRange(lesson)} • Teacher Lesson",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = PeriwinkleIris,
                                        modifier = Modifier.padding(start = 6.dp)
                                    )
                                    LiquidGlassCard(
                                        cornerRadius = 22.dp,
                                        accentTint = PeriwinkleIris,
                                        onClick = onOpenTeacherSchedule,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(16.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(42.dp)
                                                    .clip(CircleShape)
                                                    .background(PeriwinkleIris.copy(alpha = 0.22f)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    Icons.Rounded.School,
                                                    contentDescription = null,
                                                    tint = PeriwinkleIris,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            }
                                            Column(
                                                modifier = Modifier.weight(1f),
                                                verticalArrangement = Arrangement.spacedBy(2.dp)
                                            ) {
                                                Text(
                                                    text = if (lesson.teacherName.isNotBlank()) "${lesson.subject} • ${lesson.teacherName}" else lesson.subject,
                                                    style = MaterialTheme.typography.titleMedium,
                                                    color = IceWhite
                                                )
                                                Text(
                                                    text = "15m buffer before & after reserved",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MistSecondary
                                                )
                                            }
                                            GlassBadge(text = "${lesson.durationMinutes}m", accent = PeriwinkleIris)
                                        }
                                    }
                                }
                            }
                            is DailyTimelineEntry.StudyEntry -> {
                                val scheduled = entry.scheduled
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        text = "${DailyScheduleEngine.formatTaskRange(scheduled)} • Self-Study",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = GlacierCyan,
                                        modifier = Modifier.padding(start = 6.dp)
                                    )
                                    StudyTaskGlassRow(
                                        task = scheduled.task,
                                        onToggle = { onToggleTask(scheduled.task) },
                                        onClick = { onTaskClick(scheduled.task) }
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                // Full-Year Roadmap view
                if (!state.hasPlan) {
                    item {
                        LiquidGlassCard(cornerRadius = 26.dp, modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(Icons.Rounded.CalendarMonth, contentDescription = null, tint = GlacierCyan)
                                Text("No year plan generated yet", style = MaterialTheme.typography.titleLarge, color = IceWhite)
                                Text(
                                    "Upload your first study book PDF and AI will organize all ${state.reminderSettings.numberOfTerms} ${if (state.reminderSettings.numberOfTerms == 1) "term" else "terms"} plus final exam review.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MistSecondary
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                LiquidGlassButton(
                                    text = "Add Study PDF",
                                    icon = Icons.Rounded.AddCircleOutline,
                                    onClick = onAddPdfClick,
                                    testTag = "year_empty_add_pdf_button"
                                )
                            }
                        }
                    }
                } else {
                    item {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(vertical = 4.dp)
                        ) {
                            val visibleFilters = buildList {
                                add(TaskFilter.ALL)
                                activeTermKeys.forEach { key ->
                                    when (key) {
                                        "TERM_1" -> add(TaskFilter.TERM_1)
                                        "TERM_2" -> add(TaskFilter.TERM_2)
                                        "TERM_3" -> add(TaskFilter.TERM_3)
                                        "TERM_4" -> add(TaskFilter.TERM_4)
                                    }
                                }
                                add(TaskFilter.REVIEW)
                                add(TaskFilter.DONE)
                            }
                            items(visibleFilters) { filter ->
                                LiquidGlassChip(
                                    label = filter.label,
                                    selected = state.activeFilter == filter,
                                    onClick = { onSelectFilter(filter) },
                                    accent = when (filter) {
                                        TaskFilter.TERM_2 -> SkyPrism
                                        TaskFilter.TERM_3 -> PeriwinkleIris
                                        TaskFilter.TERM_4 -> com.example.ui.theme.AmberPearl
                                        TaskFilter.REVIEW, TaskFilter.DONE -> AuroraMint
                                        else -> GlacierCyan
                                    }
                                )
                            }
                        }
                    }

                    if (state.filteredTasks.isEmpty()) {
                        item {
                            LiquidGlassCard(cornerRadius = 22.dp, modifier = Modifier.fillMaxWidth()) {
                                Column(
                                    modifier = Modifier.padding(20.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text("No sessions in ${state.activeFilter.label}", style = MaterialTheme.typography.titleMedium, color = IceWhite)
                                    Text("Switch filters or complete sessions to see them here.", style = MaterialTheme.typography.bodyMedium, color = MistSecondary)
                                }
                            }
                        }
                    } else {
                        termOrder.forEach { termKey ->
                            val termTasks = grouped[termKey].orEmpty()
                            if (termTasks.isNotEmpty()) {
                                item(key = "header_$termKey") {
                                    val (title, accent) = when (termKey) {
                                        "TERM_1" -> "Term 1 • Foundations" to GlacierCyan
                                        "TERM_2" -> "Term 2 • Core Mastery" to SkyPrism
                                        "TERM_3" -> "Term 3 • Advanced Units" to PeriwinkleIris
                                        "TERM_4" -> "Term 4 • Final Units" to com.example.ui.theme.AmberPearl
                                        else -> "Exam Review & Mock Tests" to AuroraMint
                                    }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 8.dp, bottom = 2.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(text = title, style = MaterialTheme.typography.titleLarge, color = IceWhite)
                                        GlassBadge(text = "${termTasks.count { it.isCompleted }}/${termTasks.size}", accent = accent)
                                    }
                                }
                                items(termTasks, key = { it.id }) { task ->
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
            }
        }
    }
}
