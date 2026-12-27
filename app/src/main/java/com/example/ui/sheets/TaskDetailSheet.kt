package com.example.ui.sheets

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
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.local.StudyTaskEntity
import com.example.ui.ExplanationState
import com.example.ui.components.GlassBadge
import com.example.ui.components.LiquidGlassButton
import com.example.ui.components.LiquidGlassCard
import com.example.ui.components.LiquidGlassSecondaryButton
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
    explanationState: ExplanationState,
    onDismiss: () -> Unit,
    onToggleComplete: () -> Unit,
    onExplainClick: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val accent = accentColorForKey(task.accentKey)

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
                verticalAlignment = Alignment.Top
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
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close",
                        tint = MistSecondary
                    )
                }
            }

            LiquidGlassCard(cornerRadius = 22.dp, accentTint = accent, modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = task.description,
                        style = MaterialTheme.typography.bodyLarge,
                        color = IceWhite
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Schedule,
                            contentDescription = null,
                            tint = MistSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Estimated ${task.estimatedMinutes} minutes",
                            style = MaterialTheme.typography.labelMedium,
                            color = MistSecondary
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                LiquidGlassSecondaryButton(
                    text = if (task.isCompleted) "Completed" else "Mark Done",
                    icon = if (task.isCompleted) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                    onClick = onToggleComplete,
                    testTag = "sheet_toggle_task_button",
                    modifier = Modifier.weight(1f)
                )
                LiquidGlassButton(
                    text = if (explanationState is ExplanationState.Success) "Refresh Guide" else "Explain with AI",
                    icon = Icons.Rounded.AutoAwesome,
                    enabled = explanationState !is ExplanationState.Loading && explanationState !is ExplanationState.Streaming,
                    onClick = onExplainClick,
                    testTag = "sheet_explain_ai_button",
                    modifier = Modifier.weight(1f)
                )
            }

            // AI Study Guide section
            when (explanationState) {
                ExplanationState.Idle -> Unit
                ExplanationState.Loading -> {
                    LiquidGlassCard(cornerRadius = 22.dp, modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                color = GlacierCyan,
                                strokeWidth = 2.dp
                            )
                            Text(
                                text = "Writing your concise study guide & quiz...",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MistSecondary
                            )
                        }
                    }
                }
                is ExplanationState.Streaming -> {
                    LiquidGlassCard(cornerRadius = 22.dp, accentTint = GlacierCyan, modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            GlassBadge(text = "AI STUDY GUIDE", accent = GlacierCyan)
                            Text(
                                text = explanationState.text,
                                style = MaterialTheme.typography.bodyMedium,
                                color = IceWhite
                            )
                        }
                    }
                }
                is ExplanationState.Success -> {
                    LiquidGlassCard(cornerRadius = 22.dp, accentTint = AuroraMint, modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            GlassBadge(text = "AI STUDY GUIDE • SAVED OFFLINE", accent = AuroraMint)
                            Text(
                                text = explanationState.text,
                                style = MaterialTheme.typography.bodyMedium,
                                color = IceWhite
                            )
                        }
                    }
                }
                is ExplanationState.Error -> {
                    LiquidGlassCard(cornerRadius = 22.dp, accentTint = CoralRose, modifier = Modifier.fillMaxWidth()) {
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
