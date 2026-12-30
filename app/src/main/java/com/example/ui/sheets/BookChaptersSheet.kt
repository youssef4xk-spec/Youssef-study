package com.example.ui.sheets

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.LowPriority
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.School
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.data.local.ChapterProgressHelper
import com.example.data.local.StudyBookEntity
import com.example.data.local.StudyTaskEntity
import com.example.data.local.termLabelForKey
import com.example.ui.components.GlassBadge
import com.example.ui.components.LiquidGlassCard
import com.example.ui.components.LiquidGlassChip
import com.example.ui.components.LiquidGlassSecondaryButton
import com.example.ui.containsArabic
import com.example.ui.theme.AbyssDeep
import com.example.ui.theme.AuroraMint
import com.example.ui.theme.GlacierCyan
import com.example.ui.theme.IceWhite
import com.example.ui.theme.MistSecondary
import com.example.ui.theme.PeriwinkleIris
import com.example.ui.theme.SlateMuted
import com.example.ui.theme.accentColorForKey

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookChaptersSheet(
    book: StudyBookEntity,
    bookTasks: List<StudyTaskEntity>,
    onToggleChapterTeacherCovered: (bookId: Long, chapterName: String, covered: Boolean) -> Unit,
    onToggleTaskTeacherCovered: (StudyTaskEntity) -> Unit,
    onSetAllChaptersTeacherCovered: (bookId: Long, covered: Boolean) -> Unit,
    onPrioritizeTeacherChapters: (bookId: Long) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val accent = accentColorForKey(book.accentKey)
    val chapters = remember(bookTasks) { ChapterProgressHelper.groupTasksByChapter(bookTasks) }
    val fullyCoveredCount = remember(chapters) { chapters.count { it.isAllTeacherCovered } }
    val anyCovered = remember(chapters) { chapters.any { it.teacherCoveredCount > 0 } }
    var expandedChapter by remember(book.id) { mutableStateOf<String?>(null) }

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
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        GlassBadge(text = "TEACHER PROGRESS", accent = PeriwinkleIris)
                        if (book.assignedTerm != "ALL") {
                            GlassBadge(text = termLabelForKey(book.assignedTerm).uppercase(), accent = accent)
                        }
                    }
                    Text(
                        text = book.title,
                        style = MaterialTheme.typography.headlineSmall,
                        color = IceWhite,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "$fullyCoveredCount / ${chapters.size} chapters done by teacher",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (fullyCoveredCount > 0) AuroraMint else MistSecondary
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("chapters_sheet_close_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close chapters sheet",
                        tint = MistSecondary
                    )
                }
            }

            Text(
                text = "Toggle any chapter your teacher has finished — even after uploading the PDF. Everything saves to your account automatically.",
                style = MaterialTheme.typography.bodySmall,
                color = MistSecondary
            )

            // Quick batch actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                LiquidGlassChip(
                    label = "Mark All",
                    selected = chapters.isNotEmpty() && fullyCoveredCount == chapters.size,
                    accent = AuroraMint,
                    onClick = { onSetAllChaptersTeacherCovered(book.id, true) },
                    modifier = Modifier.testTag("chapters_mark_all_button")
                )
                LiquidGlassChip(
                    label = "Clear All",
                    selected = false,
                    accent = GlacierCyan,
                    onClick = { onSetAllChaptersTeacherCovered(book.id, false) },
                    modifier = Modifier.testTag("chapters_clear_all_button")
                )
            }

            if (anyCovered && chapters.size > 1) {
                LiquidGlassSecondaryButton(
                    text = "Start Plan With Teacher-Done Chapters First",
                    icon = Icons.Rounded.LowPriority,
                    onClick = { onPrioritizeTeacherChapters(book.id) },
                    testTag = "chapters_prioritize_button",
                    modifier = Modifier.fillMaxWidth()
                )
            }

            if (chapters.isEmpty()) {
                LiquidGlassCard(
                    cornerRadius = 20.dp,
                    accentTint = accent,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MenuBook,
                            contentDescription = null,
                            tint = MistSecondary
                        )
                        Text(
                            text = "No chapters found yet for this book.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MistSecondary
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 430.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    itemsIndexed(chapters, key = { _, ch -> ch.chapterName }) { index, chapter ->
                        val isRtl = chapter.chapterName.containsArabic()
                        val isExpanded = expandedChapter == chapter.chapterName
                        val weekLabel = if (chapter.minWeek == chapter.maxWeek) {
                            "W${chapter.minWeek}"
                        } else {
                            "W${chapter.minWeek}–W${chapter.maxWeek}"
                        }
                        val cardAccent = when {
                            chapter.isAllTeacherCovered -> AuroraMint
                            chapter.isPartiallyTeacherCovered -> PeriwinkleIris
                            else -> accent
                        }

                        LiquidGlassCard(
                            cornerRadius = 20.dp,
                            accentTint = cardAccent,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("chapter_card_$index")
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    CompositionLocalProvider(
                                        LocalLayoutDirection provides if (isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .weight(1f)
                                                .minimumInteractiveComponentSize()
                                                .clickable {
                                                    expandedChapter = if (isExpanded) null else chapter.chapterName
                                                },
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                GlassBadge(text = weekLabel, accent = cardAccent)
                                                when {
                                                    chapter.isAllTeacherCovered -> {
                                                        GlassBadge(text = "TEACHER DONE", accent = AuroraMint)
                                                    }
                                                    chapter.isPartiallyTeacherCovered -> {
                                                        GlassBadge(
                                                            text = "${chapter.teacherCoveredCount}/${chapter.totalCount} DONE",
                                                            accent = PeriwinkleIris
                                                        )
                                                    }
                                                }
                                            }
                                            Text(
                                                text = chapter.chapterName,
                                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                                color = IceWhite,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = "${chapter.totalCount} session${if (chapter.totalCount == 1) "" else "s"} • ${chapter.completedCount} studied",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MistSecondary
                                                )
                                                Icon(
                                                    imageVector = if (isExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                                    contentDescription = if (isExpanded) "Hide lessons" else "Show lessons",
                                                    tint = SlateMuted,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }
                                    }

                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Switch(
                                            checked = chapter.isAllTeacherCovered,
                                            onCheckedChange = { checked ->
                                                onToggleChapterTeacherCovered(book.id, chapter.chapterName, checked)
                                            },
                                            colors = SwitchDefaults.colors(
                                                checkedThumbColor = AbyssDeep,
                                                checkedTrackColor = AuroraMint,
                                                uncheckedThumbColor = IceWhite,
                                                uncheckedTrackColor = Color.White.copy(alpha = 0.18f),
                                                uncheckedBorderColor = Color.White.copy(alpha = 0.26f)
                                            ),
                                            modifier = Modifier
                                                .semantics {
                                                    contentDescription = "Mark ${chapter.chapterName} as done by teacher"
                                                }
                                                .testTag("chapter_teacher_toggle_$index")
                                        )
                                        Text(
                                            text = if (chapter.isAllTeacherCovered) "Done" else "Teacher",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (chapter.isAllTeacherCovered) AuroraMint else SlateMuted
                                        )
                                    }
                                }

                                AnimatedVisibility(visible = isExpanded) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 4.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        HorizontalDivider(color = Color.White.copy(alpha = 0.10f))
                                        chapter.tasks.forEachIndexed { taskIdx, task ->
                                            val taskRtl = task.title.containsArabic()
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .minimumInteractiveComponentSize()
                                                    .clip(RoundedCornerShape(12.dp))
                                                    .background(
                                                        if (task.teacherCovered) AuroraMint.copy(alpha = 0.10f)
                                                        else Color.White.copy(alpha = 0.04f)
                                                    )
                                                    .clickable { onToggleTaskTeacherCovered(task) }
                                                    .padding(horizontal = 10.dp, vertical = 8.dp)
                                                    .testTag("chapter_${index}_task_toggle_$taskIdx"),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                Icon(
                                                    imageVector = if (task.teacherCovered) {
                                                        Icons.Rounded.CheckCircle
                                                    } else {
                                                        Icons.Rounded.RadioButtonUnchecked
                                                    },
                                                    contentDescription = if (task.teacherCovered) {
                                                        "Lesson done by teacher"
                                                    } else {
                                                        "Mark lesson done by teacher"
                                                    },
                                                    tint = if (task.teacherCovered) AuroraMint else MistSecondary,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                                CompositionLocalProvider(
                                                    LocalLayoutDirection provides if (taskRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
                                                ) {
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(
                                                            text = task.title,
                                                            style = MaterialTheme.typography.bodyMedium,
                                                            color = IceWhite,
                                                            maxLines = 2,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                        Text(
                                                            text = "W${task.weekNumber} • ${task.estimatedMinutes}m",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = if (task.teacherCovered) AuroraMint else MistSecondary
                                                        )
                                                    }
                                                }
                                                if (task.teacherCovered) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.School,
                                                        contentDescription = null,
                                                        tint = AuroraMint,
                                                        modifier = Modifier.size(16.dp)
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
            }

            Spacer(modifier = Modifier.height(6.dp))
        }
    }
}
