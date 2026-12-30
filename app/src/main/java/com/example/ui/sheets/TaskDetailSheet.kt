package com.example.ui.sheets

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.PlayCircleOutline
import androidx.compose.material.icons.rounded.Quiz
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.School
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.data.local.StudyTaskEntity
import com.example.ui.ExplanationState
import com.example.ui.LessonPlayerState
import com.example.ui.StudyLanguage
import com.example.ui.VisualPhotoState
import com.example.ui.components.GlassBadge
import com.example.ui.components.LiquidGlassButton
import com.example.ui.components.LiquidGlassCard
import com.example.ui.components.LiquidGlassChip
import com.example.ui.components.LiquidGlassSecondaryButton
import com.example.ui.components.NarratedLessonPlayer
import com.example.ui.containsArabic
import com.example.ui.theme.AbyssDeep
import com.example.ui.theme.AuroraMint
import com.example.ui.theme.CoralRose
import com.example.ui.theme.GlacierCyan
import com.example.ui.theme.IceWhite
import com.example.ui.theme.MistSecondary
import com.example.ui.theme.PeriwinkleIris
import com.example.ui.theme.accentColorForKey

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TaskDetailSheet(
    task: StudyTaskEntity,
    preferredLanguage: StudyLanguage,
    explanationState: ExplanationState,
    visualPhotoState: VisualPhotoState,
    lessonPlayerState: LessonPlayerState,
    onSelectLanguage: (StudyLanguage) -> Unit,
    onDismiss: () -> Unit,
    onToggleComplete: () -> Unit,
    onToggleChapterTeacherCovered: () -> Unit,
    onExplainClick: () -> Unit,
    onStartExamClick: () -> Unit,
    onGeneratePhotoClick: () -> Unit,
    onGenerateLessonClick: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val accent = accentColorForKey(task.accentKey)
    val isHeaderRtl = task.title.containsArabic() || task.description.containsArabic()
    val isAr = preferredLanguage == StudyLanguage.ARABIC
    val generatedBitmap = (visualPhotoState as? VisualPhotoState.Success)?.bitmap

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
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                CompositionLocalProvider(
                    LocalLayoutDirection provides if (isHeaderRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            GlassBadge(text = "WEEK ${task.weekNumber}", accent = accent)
                            GlassBadge(text = task.taskType, accent = PeriwinkleIris)
                            GlassBadge(
                                text = task.term.replace("_", " "),
                                accent = if (task.isCompleted) AuroraMint else GlacierCyan
                            )
                            if (task.examPassed) {
                                GlassBadge(text = "EXAM ${task.lastExamScorePercent}%", accent = AuroraMint)
                            }
                            if (task.teacherCovered) {
                                GlassBadge(text = "TEACHER DONE", accent = PeriwinkleIris)
                            }
                        }
                        Text(
                            text = task.title,
                            style = MaterialTheme.typography.headlineSmall,
                            color = IceWhite
                        )
                        Text(
                            text = "${task.bookTitle} • ${task.chapterName}",
                            style = MaterialTheme.typography.labelMedium,
                            color = accent
                        )
                    }
                }
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close",
                        tint = MistSecondary
                    )
                }
            }

            LiquidGlassCard(cornerRadius = 22.dp, accentTint = accent, modifier = Modifier.fillMaxWidth()) {
                CompositionLocalProvider(
                    LocalLayoutDirection provides if (isHeaderRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(text = task.description, style = MaterialTheme.typography.bodyLarge, color = IceWhite)
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.Schedule, contentDescription = null, tint = MistSecondary, modifier = Modifier.size(16.dp))
                            Text(
                                text = "Estimated ${task.estimatedMinutes} minutes",
                                style = MaterialTheme.typography.labelMedium,
                                color = MistSecondary
                            )
                        }
                    }
                }
            }

            // AI Language selector
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(text = "Language:", style = MaterialTheme.typography.labelLarge, color = MistSecondary)
                StudyLanguage.entries.forEach { lang ->
                    LiquidGlassChip(
                        label = lang.label,
                        selected = preferredLanguage == lang,
                        accent = if (lang == StudyLanguage.ARABIC) AuroraMint else GlacierCyan,
                        onClick = { onSelectLanguage(lang) }
                    )
                }
            }

            // Row 1: Explain + Interactive Exam (with Essay Questions!)
            val explainBusy = explanationState is ExplanationState.Loading || explanationState is ExplanationState.Streaming
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                LiquidGlassButton(
                    text = if (isAr) "اشرح الدرس" else "Explain",
                    icon = Icons.Rounded.AutoAwesome,
                    enabled = !explainBusy,
                    onClick = onExplainClick,
                    testTag = "sheet_explain_ai_button",
                    modifier = Modifier.weight(1f)
                )
                LiquidGlassButton(
                    text = if (isAr) "امتحان تفاعلي" else "Take Exam",
                    icon = Icons.Rounded.Quiz,
                    onClick = onStartExamClick,
                    testTag = "sheet_interactive_exam_button",
                    modifier = Modifier.weight(1f)
                )
            }

            // Row 2: Visual Photo Diagram + Narrated Visual Lesson
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                LiquidGlassSecondaryButton(
                    text = if (isAr) "صورة توضيحية" else "Visual Photo",
                    icon = Icons.Rounded.Image,
                    enabled = visualPhotoState !is VisualPhotoState.Loading,
                    onClick = onGeneratePhotoClick,
                    testTag = "sheet_visual_photo_button",
                    modifier = Modifier.weight(1f)
                )
                LiquidGlassSecondaryButton(
                    text = if (isAr) "درس مرئي صوتي" else "Visual Lesson",
                    icon = Icons.Rounded.PlayCircleOutline,
                    enabled = lessonPlayerState !is LessonPlayerState.Loading,
                    onClick = onGenerateLessonClick,
                    testTag = "sheet_visual_lesson_button",
                    modifier = Modifier.weight(1f)
                )
            }

            LiquidGlassSecondaryButton(
                text = when {
                    task.isCompleted -> "Completed (Tap to Undo)"
                    task.examPassed -> "Mark Session Done"
                    else -> "Pass 15-Q Exam to Complete"
                },
                icon = when {
                    task.isCompleted -> Icons.Rounded.CheckCircle
                    task.examPassed -> Icons.Rounded.RadioButtonUnchecked
                    else -> Icons.Rounded.Quiz
                },
                onClick = onToggleComplete,
                testTag = "sheet_toggle_task_button",
                modifier = Modifier.fillMaxWidth()
            )

            LiquidGlassSecondaryButton(
                text = if (task.teacherCovered) {
                    if (isAr) "شرحه المعلم ✓ (اضغط لإلغاء تحديد الفصل)" else "Chapter Done by Teacher (Tap to Unmark)"
                } else {
                    if (isAr) "تحديد هذا الفصل كمكتمل مع المعلم" else "Mark Chapter Done by Teacher"
                },
                icon = Icons.Rounded.School,
                onClick = onToggleChapterTeacherCovered,
                testTag = "sheet_teacher_covered_button",
                modifier = Modifier.fillMaxWidth()
            )

            // AI Visual Diagram Photo
            when (visualPhotoState) {
                VisualPhotoState.Idle -> Unit
                VisualPhotoState.Loading -> LoadingGlassCard(
                    text = if (isAr) "جاري إنشاء صورة توضيحية للدرس (30-60 ثانية)..." else "Generating AI illustration (may take 30-60s)..."
                )
                is VisualPhotoState.Success -> {
                    LiquidGlassCard(cornerRadius = 22.dp, accentTint = GlacierCyan, modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            GlassBadge(
                                text = if (isAr) "صورة توضيحية بالذكاء الاصطناعي" else "AI VISUAL DIAGRAM",
                                accent = GlacierCyan
                            )
                            Image(
                                bitmap = visualPhotoState.bitmap.asImageBitmap(),
                                contentDescription = "AI generated study diagram",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                            )
                        }
                    }
                }
                is VisualPhotoState.Error -> {
                    LiquidGlassCard(cornerRadius = 20.dp, accentTint = CoralRose, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = visualPhotoState.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = CoralRose,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            }

            // AI Narrated Visual Lesson Player (Animated Slides + Voice)
            when (lessonPlayerState) {
                LessonPlayerState.Idle -> Unit
                LessonPlayerState.Loading -> LoadingGlassCard(
                    text = if (isAr) "جاري تحضير الدرس المرئي الصوتي..." else "Preparing 4-scene narrated lesson..."
                )
                is LessonPlayerState.Ready -> {
                    NarratedLessonPlayer(
                        lesson = lessonPlayerState.lesson,
                        backgroundDiagram = generatedBitmap
                    )
                }
                is LessonPlayerState.Error -> {
                    LiquidGlassCard(cornerRadius = 20.dp, accentTint = CoralRose, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = lessonPlayerState.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = CoralRose,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            }

            // AI Text Explanation Card (with automatic RTL for Arabic)
            when (explanationState) {
                ExplanationState.Idle -> Unit
                ExplanationState.Loading -> LoadingGlassCard(
                    text = if (isAr) "جاري كتابة شرح مبسّط للدرس..." else "Writing your concise study guide..."
                )
                is ExplanationState.Streaming -> RtlAwareContentCard(
                    badge = if (explanationState.text.containsArabic()) "شرح بالذكاء الاصطناعي" else "AI STUDY GUIDE",
                    text = explanationState.text,
                    accent = GlacierCyan
                )
                is ExplanationState.Success -> RtlAwareContentCard(
                    badge = if (explanationState.text.containsArabic()) "شرح محفوظ • يعمل بدون نت" else "AI STUDY GUIDE • SAVED OFFLINE",
                    text = explanationState.text,
                    accent = AuroraMint
                )
                is ExplanationState.Error -> {
                    LiquidGlassCard(cornerRadius = 20.dp, accentTint = CoralRose, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = explanationState.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = CoralRose,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
        }
    }
}

@Composable
private fun LoadingGlassCard(text: String) {
    LiquidGlassCard(cornerRadius = 22.dp, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CircularProgressIndicator(modifier = Modifier.size(18.dp), color = GlacierCyan, strokeWidth = 2.dp)
            Text(text = text, style = MaterialTheme.typography.bodyMedium, color = MistSecondary)
        }
    }
}

@Composable
private fun RtlAwareContentCard(badge: String, text: String, accent: Color) {
    val isRtl = text.containsArabic()
    LiquidGlassCard(cornerRadius = 22.dp, accentTint = accent, modifier = Modifier.fillMaxWidth()) {
        CompositionLocalProvider(
            LocalLayoutDirection provides if (isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                GlassBadge(text = badge, accent = accent)
                Text(text = text, style = MaterialTheme.typography.bodyMedium, color = IceWhite)
            }
        }
    }
}
