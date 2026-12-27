package com.example.ui.screens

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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.data.local.StudyTaskEntity
import com.example.ui.StudyUiState
import com.example.ui.TaskFilter
import com.example.ui.components.GlassBadge
import com.example.ui.components.LiquidGlassButton
import com.example.ui.components.LiquidGlassCard
import com.example.ui.components.LiquidGlassChip
import com.example.ui.theme.AuroraMint
import com.example.ui.theme.GlacierCyan
import com.example.ui.theme.IceWhite
import com.example.ui.theme.MistSecondary
import com.example.ui.theme.PeriwinkleIris
import com.example.ui.theme.SkyPrism

@Composable
fun YearPlanScreen(
    state: StudyUiState,
    onSelectFilter: (TaskFilter) -> Unit,
    onToggleTask: (StudyTaskEntity) -> Unit,
    onTaskClick: (StudyTaskEntity) -> Unit,
    onAddPdfClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val grouped = state.filteredTasks.groupBy { it.term }
    val termOrder = listOf("TERM_1", "TERM_2", "TERM_3", "REVIEW")

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 680.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 120.dp),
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
                            text = "ACADEMIC ROADMAP",
                            style = MaterialTheme.typography.labelMedium,
                            color = GlacierCyan
                        )
                        Text(
                            text = "Full-Year Study Plan",
                            style = MaterialTheme.typography.headlineLarge,
                            color = IceWhite
                        )
                    }
                    GlassBadge(
                        text = "${state.tasks.size} tasks",
                        accent = PeriwinkleIris
                    )
                }
            }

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
                            Icon(
                                imageVector = Icons.Rounded.CalendarMonth,
                                contentDescription = null,
                                tint = GlacierCyan
                            )
                            Text(
                                text = "No year plan generated yet",
                                style = MaterialTheme.typography.titleLarge,
                                color = IceWhite
                            )
                            Text(
                                text = "Upload your first study book PDF and AI will organize all 3 terms plus final exam review.",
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
                        items(TaskFilter.entries) { filter ->
                            LiquidGlassChip(
                                label = filter.label,
                                selected = state.activeFilter == filter,
                                onClick = { onSelectFilter(filter) },
                                accent = when (filter) {
                                    TaskFilter.TERM_2 -> SkyPrism
                                    TaskFilter.TERM_3 -> PeriwinkleIris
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
                                Text(
                                    text = "No sessions in ${state.activeFilter.label}",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = IceWhite
                                )
                                Text(
                                    text = "Switch filters or complete sessions to see them here.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MistSecondary
                                )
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
                                    else -> "Exam Review & Mock Tests" to AuroraMint
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 8.dp, bottom = 2.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = title,
                                        style = MaterialTheme.typography.titleLarge,
                                        color = IceWhite
                                    )
                                    GlassBadge(
                                        text = "${termTasks.count { it.isCompleted }}/${termTasks.size}",
                                        accent = accent
                                    )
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
