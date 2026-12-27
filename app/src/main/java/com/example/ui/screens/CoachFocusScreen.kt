package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.CoachReplyState
import com.example.ui.StudyUiState
import com.example.ui.components.LiquidGlassButton
import com.example.ui.components.LiquidGlassCard
import com.example.ui.components.LiquidGlassChip
import com.example.ui.components.LiquidGlassSecondaryButton
import com.example.ui.components.LiquidProgressRing
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import com.example.ui.StudyLanguage
import com.example.ui.containsArabic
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

@Composable
fun CoachFocusScreen(
    state: StudyUiState,
    onSelectLanguage: (StudyLanguage) -> Unit,
    onSelectFocusMinutes: (Int) -> Unit,
    onToggleFocusTimer: () -> Unit,
    onResetFocusTimer: () -> Unit,
    onSendCoachMessage: (String) -> Unit,
    onClearCoachHistory: () -> Unit,
    modifier: Modifier = Modifier
) {
    var inputText by remember { mutableStateOf("") }
    val quickPrompts = if (state.preferredLanguage == StudyLanguage.ARABIC) {
        listOf(
            "اشرح لي الدرس القادم ببساطة",
            "اعمل اختبار 5 أسئلة مع الإجابة",
            "نصائح للحصول على الدرجة النهائية"
        )
    } else {
        listOf(
            "اشرح لي الدرس القادم",
            "اعمل اختبار 5 أسئلة",
            "What should I study today?",
            "Make a 5-question quiz"
        )
    }

    val timer = state.focusTimer
    val totalSec = (timer.selectedMinutes * 60).coerceAtLeast(1)
    val timerProgress = timer.remainingSeconds.toFloat() / totalSec.toFloat()
    val mm = timer.remainingSeconds / 60
    val ss = timer.remainingSeconds % 60
    val formattedTime = String.format("%02d:%02d", mm, ss)

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 680.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 126.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Column {
                    Text(
                        text = "FOCUS & AI TUTOR",
                        style = MaterialTheme.typography.labelMedium,
                        color = GlacierCyan
                    )
                    Text(
                        text = "Study Coach",
                        style = MaterialTheme.typography.headlineLarge,
                        color = IceWhite
                    )
                }
            }

            // Liquid Glass Focus Timer
            item {
                LiquidGlassCard(
                    elevated = true,
                    cornerRadius = 28.dp,
                    accentTint = PeriwinkleIris,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        LiquidProgressRing(
                            progress = timerProgress,
                            size = 132.dp,
                            strokeWidth = 10.dp,
                            label = formattedTime,
                            subLabel = if (timer.isRunning) "FOCUSING" else "READY"
                        )

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(15, 25, 45, 60).forEach { mins ->
                                LiquidGlassChip(
                                    label = "${mins}m",
                                    selected = timer.selectedMinutes == mins,
                                    onClick = { onSelectFocusMinutes(mins) }
                                )
                            }
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            LiquidGlassButton(
                                text = if (timer.isRunning) "Pause" else "Start Focus",
                                icon = if (timer.isRunning) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                onClick = onToggleFocusTimer,
                                testTag = "focus_timer_toggle_button",
                                modifier = Modifier.weight(1f)
                            )
                            LiquidGlassSecondaryButton(
                                text = "Reset",
                                icon = Icons.Rounded.Refresh,
                                onClick = onResetFocusTimer,
                                testTag = "focus_timer_reset_button"
                            )
                        }
                    }
                }
            }

            // AI Coach Header
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = GlacierCyan,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "Ask AI Coach",
                            style = MaterialTheme.typography.titleLarge,
                            color = IceWhite
                        )
                    }
                    if (state.coachMessages.isNotEmpty()) {
                        LiquidGlassChip(
                            label = "Clear",
                            selected = false,
                            onClick = onClearCoachHistory
                        )
                    }
                }
            }

            // Language selector for Arabic / English / Auto coaching
            item {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StudyLanguage.entries.forEach { lang ->
                        LiquidGlassChip(
                            label = lang.label,
                            selected = state.preferredLanguage == lang,
                            accent = if (lang == StudyLanguage.ARABIC) AuroraMint else GlacierCyan,
                            onClick = { onSelectLanguage(lang) }
                        )
                    }
                }
            }

            // Quick Prompt Chips
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(quickPrompts) { prompt ->
                        LiquidGlassChip(
                            label = prompt,
                            selected = false,
                            accent = SkyPrism,
                            onClick = { onSendCoachMessage(prompt) }
                        )
                    }
                }
            }

            // Conversation messages
            if (state.coachMessages.isEmpty() && state.coachReplyState == CoachReplyState.Idle) {
                item {
                    LiquidGlassCard(cornerRadius = 22.dp, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = if (state.hasPlan) {
                                "Ask about any topic in your ${state.books.size} uploaded books, request a study quiz, or get help catching up on a week."
                            } else {
                                "Ask any study question right away—or upload a PDF book so I can coach you based on your exact syllabus."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MistSecondary,
                            modifier = Modifier.padding(18.dp)
                        )
                    }
                }
            }

            items(state.coachMessages, key = { it.id }) { message ->
                val isUser = message.role == "user"
                val isRtl = message.content.containsArabic()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
                ) {
                    LiquidGlassCard(
                        cornerRadius = 20.dp,
                        accentTint = if (isUser) GlacierCyan else PeriwinkleIris,
                        modifier = Modifier.widthIn(max = 500.dp)
                    ) {
                        CompositionLocalProvider(
                            LocalLayoutDirection provides if (isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
                        ) {
                            Text(
                                text = message.content,
                                style = MaterialTheme.typography.bodyMedium,
                                color = IceWhite,
                                modifier = Modifier.padding(horizontal = 15.dp, vertical = 12.dp)
                            )
                        }
                    }
                }
            }

            when (val reply = state.coachReplyState) {
                CoachReplyState.Loading -> {
                    item {
                        LiquidGlassCard(cornerRadius = 20.dp) {
                            Row(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    color = GlacierCyan,
                                    strokeWidth = 2.dp
                                )
                                Text(
                                    text = "Thinking through your plan...",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MistSecondary
                                )
                            }
                        }
                    }
                }
                is CoachReplyState.Streaming -> {
                    item {
                        val isRtl = reply.text.containsArabic()
                        LiquidGlassCard(cornerRadius = 20.dp, accentTint = AuroraMint) {
                            CompositionLocalProvider(
                                LocalLayoutDirection provides if (isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
                            ) {
                                Text(
                                    text = reply.text,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = IceWhite,
                                    modifier = Modifier.padding(horizontal = 15.dp, vertical = 12.dp)
                                )
                            }
                        }
                    }
                }
                is CoachReplyState.Error -> {
                    item {
                        LiquidGlassCard(cornerRadius = 20.dp, accentTint = CoralRose) {
                            Text(
                                text = reply.message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = CoralRose,
                                modifier = Modifier.padding(horizontal = 15.dp, vertical = 12.dp)
                            )
                        }
                    }
                }
                CoachReplyState.Idle -> Unit
            }

            // Input bar
            item {
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = inputText,
                        onValueChange = { inputText = it },
                        placeholder = {
                            Text("Ask your AI study coach...", color = SlateMuted)
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(999.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = IceWhite,
                            unfocusedTextColor = IceWhite,
                            focusedBorderColor = GlacierCyan,
                            unfocusedBorderColor = GlassRimMid,
                            focusedContainerColor = Color.White.copy(alpha = 0.08f),
                            unfocusedContainerColor = Color.White.copy(alpha = 0.06f),
                            cursorColor = GlacierCyan
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("coach_input_field")
                    )

                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .clip(CircleShape)
                            .background(Brush.linearGradient(listOf(GlacierCyan, SkyPrism)))
                            .border(1.dp, Color.White.copy(alpha = 0.55f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        IconButton(
                            onClick = {
                                if (inputText.isNotBlank()) {
                                    onSendCoachMessage(inputText)
                                    inputText = ""
                                }
                            },
                            modifier = Modifier.testTag("coach_send_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Send,
                                contentDescription = "Send question",
                                tint = AbyssNight,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
