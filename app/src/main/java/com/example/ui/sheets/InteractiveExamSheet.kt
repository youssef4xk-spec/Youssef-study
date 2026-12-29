package com.example.ui.sheets

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.ui.ExamQuestion
import com.example.ui.ExamQuestionType
import com.example.ui.ExamSheetState
import com.example.ui.InteractiveExam
import com.example.ui.components.GlassBadge
import com.example.ui.components.LiquidGlassButton
import com.example.ui.components.LiquidGlassCard
import com.example.ui.components.LiquidGlassSecondaryButton
import com.example.ui.components.LiquidProgressRing
import com.example.ui.theme.AbyssDeep
import com.example.ui.theme.AmberPearl
import com.example.ui.theme.AuroraMint
import com.example.ui.theme.CoralRose
import com.example.ui.theme.GlacierCyan
import com.example.ui.theme.GlassRimMid
import com.example.ui.theme.IceWhite
import com.example.ui.theme.MistSecondary
import com.example.ui.theme.PeriwinkleIris
import com.example.ui.theme.SlateMuted

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InteractiveExamSheet(
    state: ExamSheetState,
    onDismiss: () -> Unit,
    onSelectMcqOption: (questionId: Int, optionIndex: Int) -> Unit,
    onUpdateEssayAnswer: (questionId: Int, answerText: String) -> Unit,
    onSubmitExam: () -> Unit,
    onRetakeExam: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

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
        when (state) {
            ExamSheetState.Hidden -> Unit
            is ExamSheetState.Loading -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 24.dp, vertical = 48.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    CircularProgressIndicator(color = GlacierCyan, strokeWidth = 3.dp)
                    Text(
                        text = state.status,
                        style = MaterialTheme.typography.titleMedium,
                        color = IceWhite
                    )
                    Text(
                        text = "15 difficult questions (10 MCQ + 5 Essay) • Graded by AI",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MistSecondary
                    )
                }
            }
            is ExamSheetState.Error -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Exam Error", style = MaterialTheme.typography.headlineSmall, color = CoralRose)
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Rounded.Close, contentDescription = "Close", tint = MistSecondary)
                        }
                    }
                    LiquidGlassCard(cornerRadius = 20.dp, accentTint = CoralRose, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = state.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = CoralRose,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                    LiquidGlassSecondaryButton(
                        text = "Close",
                        onClick = onDismiss,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
            is ExamSheetState.Active -> {
                ExamContent(
                    exam = state.exam,
                    onDismiss = onDismiss,
                    onSelectMcqOption = onSelectMcqOption,
                    onUpdateEssayAnswer = onUpdateEssayAnswer,
                    onSubmitExam = onSubmitExam,
                    onRetakeExam = onRetakeExam
                )
            }
        }
    }
}

@Composable
private fun ExamContent(
    exam: InteractiveExam,
    onDismiss: () -> Unit,
    onSelectMcqOption: (Int, Int) -> Unit,
    onUpdateEssayAnswer: (Int, String) -> Unit,
    onSubmitExam: () -> Unit,
    onRetakeExam: () -> Unit
) {
    CompositionLocalProvider(
        LocalLayoutDirection provides if (exam.isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                val answeredCount = exam.questions.count { q ->
                    if (q.type == ExamQuestionType.ESSAY) {
                        !exam.userEssayAnswers[q.id].isNullOrBlank()
                    } else {
                        exam.userAnswersMcq[q.id] != null
                    }
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    GlassBadge(
                        text = when {
                            exam.gatedTaskId != null && exam.isRtl -> "شرط الإنجاز • نجاح ${exam.passThresholdPercent}%+"
                            exam.gatedTaskId != null -> "PASS REQUIRED (${exam.passThresholdPercent}%) TO COMPLETE TASK"
                            exam.isRtl -> "امتحان تفاعلي صعب • 10 اختياري + 5 مقالي"
                            else -> "INTERACTIVE EXAM • 10 MCQ + 5 ESSAY"
                        },
                        accent = if (exam.gatedTaskId != null) AmberPearl else PeriwinkleIris
                    )
                    Text(
                        text = exam.title,
                        style = MaterialTheme.typography.headlineSmall,
                        color = IceWhite
                    )
                    Text(
                        text = "${exam.subject} • ${exam.questions.size} ${if (exam.isRtl) "أسئلة" else "Questions"} • ${exam.totalMaxPoints} ${if (exam.isRtl) "درجة" else "pts"} • $answeredCount/${exam.questions.size} ${if (exam.isRtl) "تمت الإجابة" else "answered"}",
                        style = MaterialTheme.typography.labelMedium,
                        color = GlacierCyan
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close", tint = MistSecondary)
                }
            }

            // Result Banner once submitted
            if (exam.isSubmitted) {
                val pct = (exam.scorePercent * 100).toInt()
                LiquidGlassCard(
                    elevated = true,
                    cornerRadius = 26.dp,
                    accentTint = if (pct >= 70) AuroraMint else AmberPearl,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = if (exam.isRtl) "نتيجة الامتحان" else "Exam Result",
                                style = MaterialTheme.typography.titleLarge,
                                color = IceWhite
                            )
                            Text(
                                text = "${exam.earnedPoints} / ${exam.totalMaxPoints} ${if (exam.isRtl) "درجة" else "points"}",
                                style = MaterialTheme.typography.headlineSmall,
                                color = if (pct >= 70) AuroraMint else AmberPearl
                            )
                            if (exam.isGrading) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    CircularProgressIndicator(modifier = Modifier.size(14.dp), color = GlacierCyan, strokeWidth = 2.dp)
                                    Text(
                                        text = if (exam.isRtl) "جاري تصحيح الأسئلة المقالية بالذكاء..." else "AI is grading your essay answers...",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MistSecondary
                                    )
                                }
                            } else if (exam.gradingError != null) {
                                Text(
                                    text = exam.gradingError,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = CoralRose
                                )
                            } else if (exam.gatedTaskId != null && exam.isPassed) {
                                Text(
                                    text = if (exam.isRtl) "ناجح ✓ — تم إنهاء المهمة بنجاح! راجع التوضيحات بالأسفل." else "PASSED ✓ — Task Completed! Review explanations and model answers below.",
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = AuroraMint
                                )
                            } else if (exam.gatedTaskId != null) {
                                Text(
                                    text = if (exam.isRtl) "حصلت على $pct% — تحتاج ${exam.passThresholdPercent}% على الأقل لإنهاء هذه المهمة. راجع التصحيح وأعد المحاولة." else "Score $pct% — need ${exam.passThresholdPercent}% to finish this task. Review feedback & retake.",
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = AmberPearl
                                )
                            } else {
                                Text(
                                    text = if (exam.isRtl) "راجع التصحيح والإجابة النموذجية بالأسفل." else "Review explanations and model essay answers below.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MistSecondary
                                )
                            }
                        }
                        LiquidProgressRing(
                            progress = exam.scorePercent,
                            size = 82.dp,
                            strokeWidth = 8.dp,
                            label = "$pct%"
                        )
                    }
                }
            }

            // Question Cards
            exam.questions.forEach { q ->
                QuestionGlassCard(
                    question = q,
                    isRtl = exam.isRtl,
                    selectedOption = exam.userAnswersMcq[q.id],
                    essayAnswer = exam.userEssayAnswers[q.id].orEmpty(),
                    isSubmitted = exam.isSubmitted,
                    essayGrade = exam.essayGrades[q.id],
                    onSelectOption = { idx -> onSelectMcqOption(q.id, idx) },
                    onEssayChange = { txt -> onUpdateEssayAnswer(q.id, txt) }
                )
            }

            Spacer(modifier = Modifier.height(4.dp))

            if (!exam.isSubmitted) {
                LiquidGlassButton(
                    text = if (exam.isRtl) "تسليم الامتحان والتصحيح بالذكاء" else "Submit Exam & AI Grade",
                    icon = Icons.Rounded.Send,
                    enabled = !exam.isGrading,
                    onClick = onSubmitExam,
                    testTag = "submit_exam_button",
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
                LiquidGlassSecondaryButton(
                    text = if (exam.isRtl) "إعادة الامتحان" else "Retake Exam",
                    icon = Icons.Rounded.Refresh,
                    onClick = onRetakeExam,
                    testTag = "retake_exam_button",
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Spacer(modifier = Modifier.height(14.dp))
        }
    }
}

@Composable
private fun QuestionGlassCard(
    question: ExamQuestion,
    isRtl: Boolean,
    selectedOption: Int?,
    essayAnswer: String,
    isSubmitted: Boolean,
    essayGrade: com.example.ui.EssayGradeResult?,
    onSelectOption: (Int) -> Unit,
    onEssayChange: (String) -> Unit
) {
    val isEssay = question.type == ExamQuestionType.ESSAY
    val accent = when {
        isSubmitted && !isEssay -> if (selectedOption == question.correctOptionIndex) AuroraMint else CoralRose
        isEssay -> AmberPearl
        else -> GlacierCyan
    }

    LiquidGlassCard(cornerRadius = 22.dp, accentTint = accent, modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val label = when (question.type) {
                    ExamQuestionType.MCQ -> if (isRtl) "س${question.id} • اختيار من متعدد" else "Q${question.id} • MCQ"
                    ExamQuestionType.TRUE_FALSE -> if (isRtl) "س${question.id} • صواب أم خطأ" else "Q${question.id} • True/False"
                    ExamQuestionType.ESSAY -> if (isRtl) "س${question.id} • سؤال مقالي" else "Q${question.id} • Essay"
                }
                GlassBadge(text = label, accent = accent)
                Text(
                    text = "${question.maxPoints} ${if (isRtl) "درجات" else "pts"}",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MistSecondary
                )
            }

            Text(
                text = question.prompt,
                style = MaterialTheme.typography.titleMedium,
                color = IceWhite
            )

            if (!isEssay) {
                question.options.forEachIndexed { idx, optionText ->
                    val isSelected = selectedOption == idx
                    val isCorrect = idx == question.correctOptionIndex
                    val borderColor = when {
                        isSubmitted && isCorrect -> AuroraMint
                        isSubmitted && isSelected && !isCorrect -> CoralRose
                        isSelected -> GlacierCyan
                        else -> GlassRimMid
                    }
                    val fillColor = when {
                        isSubmitted && isCorrect -> AuroraMint.copy(alpha = 0.20f)
                        isSubmitted && isSelected && !isCorrect -> CoralRose.copy(alpha = 0.20f)
                        isSelected -> GlacierCyan.copy(alpha = 0.22f)
                        else -> Color.White.copy(alpha = 0.06f)
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(fillColor)
                            .border(1.dp, borderColor, RoundedCornerShape(14.dp))
                            .clickable(enabled = !isSubmitted) { onSelectOption(idx) }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (isSubmitted && isCorrect) {
                            Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = AuroraMint, modifier = Modifier.size(18.dp))
                        } else if (isSubmitted && isSelected && !isCorrect) {
                            Icon(Icons.Rounded.Cancel, contentDescription = null, tint = CoralRose, modifier = Modifier.size(18.dp))
                        }
                        Text(
                            text = optionText,
                            style = MaterialTheme.typography.bodyMedium,
                            color = IceWhite,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                if (isSubmitted && question.explanation.isNotBlank()) {
                    Text(
                        text = question.explanation,
                        style = MaterialTheme.typography.bodyMedium,
                        color = AuroraMint
                    )
                }
            } else {
                // Essay Answer Input
                OutlinedTextField(
                    value = essayAnswer,
                    onValueChange = onEssayChange,
                    enabled = !isSubmitted,
                    minLines = 3,
                    maxLines = 6,
                    leadingIcon = {
                        Icon(Icons.Rounded.EditNote, contentDescription = null, tint = AmberPearl)
                    },
                    placeholder = {
                        Text(
                            text = if (isRtl) "اكتب إجابتك المقالية هنا..." else "Write your essay answer here...",
                            color = SlateMuted
                        )
                    },
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = IceWhite,
                        unfocusedTextColor = IceWhite,
                        disabledTextColor = MistSecondary,
                        focusedBorderColor = AmberPearl,
                        unfocusedBorderColor = GlassRimMid,
                        disabledBorderColor = GlassRimMid,
                        focusedContainerColor = Color.White.copy(alpha = 0.06f),
                        unfocusedContainerColor = Color.White.copy(alpha = 0.04f),
                        cursorColor = AmberPearl
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("essay_input_${question.id}")
                )

                if (isSubmitted && essayGrade != null) {
                    LiquidGlassCard(
                        cornerRadius = 16.dp,
                        accentTint = if (essayGrade.score >= question.maxPoints * 0.6f) AuroraMint else AmberPearl,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = GlacierCyan, modifier = Modifier.size(16.dp))
                                Text(
                                    text = "${if (isRtl) "التقييم:" else "AI Score:"} ${essayGrade.score} / ${essayGrade.maxPoints}",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = IceWhite
                                )
                            }
                            Text(
                                text = essayGrade.feedback,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MistSecondary
                            )
                            Text(
                                text = "${if (isRtl) "الإجابة النموذجية: " else "Model Answer: "}${essayGrade.modelAnswer}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = AuroraMint
                            )
                        }
                    }
                }
            }
        }
    }
}
