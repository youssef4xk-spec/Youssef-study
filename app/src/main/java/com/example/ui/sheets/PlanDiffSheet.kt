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
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CompareArrows
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Tune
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.ai.PlanDiffKind
import com.example.data.ai.PlanEditDiff
import com.example.data.ai.PlanEditDiffEntry
import com.example.ui.components.GlassBadge
import com.example.ui.components.LiquidGlassButton
import com.example.ui.components.LiquidGlassCard
import com.example.ui.theme.AbyssDeep
import com.example.ui.theme.AuroraMint
import com.example.ui.theme.CoralRose
import com.example.ui.theme.GlacierCyan
import com.example.ui.theme.IceWhite
import com.example.ui.theme.MistSecondary
import com.example.ui.theme.PeriwinkleIris
import com.example.ui.theme.SlateMuted

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlanDiffSheet(
    diff: PlanEditDiff,
    onDismiss: () -> Unit,
    onOpenYearPlan: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val addedCount = diff.entries.count { it.kind == PlanDiffKind.ADDED }
    val updatedCount = diff.entries.count { it.kind == PlanDiffKind.UPDATED }
    val removedCount = diff.entries.count { it.kind == PlanDiffKind.REMOVED }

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
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .testTag("plan_diff_sheet"),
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
                    Icon(
                        imageVector = Icons.Rounded.CompareArrows,
                        contentDescription = null,
                        tint = GlacierCyan
                    )
                    Column {
                        Text(
                            text = "Plan Changes Made",
                            style = MaterialTheme.typography.headlineSmall,
                            color = IceWhite
                        )
                        Text(
                            text = "Exact before & after diff from AI Coach",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MistSecondary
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

            if (addedCount > 0 || updatedCount > 0 || removedCount > 0) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (addedCount > 0) {
                        GlassBadge(text = "+$addedCount ADDED", accent = AuroraMint)
                    }
                    if (updatedCount > 0) {
                        GlassBadge(text = "~$updatedCount UPDATED", accent = GlacierCyan)
                    }
                    if (removedCount > 0) {
                        GlassBadge(text = "-$removedCount REMOVED", accent = CoralRose)
                    }
                }
            }

            if (diff.entries.isEmpty()) {
                LiquidGlassCard(
                    cornerRadius = 18.dp,
                    accentTint = MistSecondary,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "No detailed item differences were recorded for this edit.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MistSecondary,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            } else {
                diff.entries.forEach { entry ->
                    DiffEntryCard(entry = entry)
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            LiquidGlassButton(
                text = "Open Updated Plan",
                icon = Icons.Rounded.CompareArrows,
                onClick = {
                    onDismiss()
                    onOpenYearPlan()
                },
                testTag = "plan_diff_open_year_button",
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(10.dp))
        }
    }
}

@Composable
private fun DiffEntryCard(entry: PlanEditDiffEntry) {
    val (accent, badgeLabel, icon) = when (entry.kind) {
        PlanDiffKind.ADDED -> Triple(AuroraMint, "ADDED", Icons.Rounded.AddCircleOutline)
        PlanDiffKind.UPDATED -> Triple(GlacierCyan, "UPDATED", Icons.Rounded.Edit)
        PlanDiffKind.REMOVED -> Triple(CoralRose, "REMOVED", Icons.Rounded.RemoveCircleOutline)
        PlanDiffKind.DAILY_GOAL -> Triple(PeriwinkleIris, "DAILY GOAL", Icons.Rounded.Schedule)
        PlanDiffKind.META -> Triple(PeriwinkleIris, "PLAN SETTING", Icons.Rounded.Tune)
    }

    LiquidGlassCard(
        cornerRadius = 20.dp,
        accentTint = accent,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = entry.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = IceWhite,
                    modifier = Modifier.weight(1f)
                )
                GlassBadge(text = badgeLabel, accent = accent)
            }

            if (entry.subtitle.isNotBlank()) {
                Text(
                    text = entry.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MistSecondary
                )
            }

            entry.fieldChanges.forEach { field ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.White.copy(alpha = 0.05f))
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = field.label,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = SlateMuted
                    )
                    if (field.before.isNotBlank()) {
                        Text(
                            text = field.before,
                            style = MaterialTheme.typography.labelSmall,
                            color = CoralRose,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(CoralRose.copy(alpha = 0.14f))
                                .padding(horizontal = 7.dp, vertical = 3.dp)
                        )
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                            contentDescription = "changed to",
                            tint = MistSecondary,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                    Text(
                        text = field.after,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = AuroraMint,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(AuroraMint.copy(alpha = 0.14f))
                            .padding(horizontal = 7.dp, vertical = 3.dp)
                    )
                }
            }
        }
    }
}
