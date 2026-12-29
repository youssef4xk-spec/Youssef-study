package com.example.ui.sheets

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Flip
import androidx.compose.material.icons.rounded.Style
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.data.local.FlashcardEntity
import com.example.ui.components.GlassBadge
import com.example.ui.components.LiquidGlassButton
import com.example.ui.components.LiquidGlassCard
import com.example.ui.components.LiquidGlassSecondaryButton
import com.example.ui.containsArabic
import com.example.ui.theme.AbyssDeep
import com.example.ui.theme.AuroraMint
import com.example.ui.theme.CoralRose
import com.example.ui.theme.GlacierCyan
import com.example.ui.theme.IceWhite
import com.example.ui.theme.MistSecondary
import com.example.ui.theme.PeriwinkleIris

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FlashcardsSheet(
    cards: List<FlashcardEntity>,
    isGenerating: Boolean,
    errorMessage: String?,
    hasBooks: Boolean,
    onGenerateClick: () -> Unit,
    onDeleteCard: (Long) -> Unit,
    onMarkCardSeen: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var index by remember(cards.size) { mutableIntStateOf(0) }
    var showAnswer by remember(index, cards.size) { mutableStateOf(false) }
    val safeIndex = if (cards.isEmpty()) 0 else index.coerceIn(0, cards.lastIndex)
    val currentCard = cards.getOrNull(safeIndex)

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
                    Icon(Icons.Rounded.Style, contentDescription = null, tint = PeriwinkleIris)
                    Column {
                        Text(
                            text = "Daily Flashcards",
                            style = MaterialTheme.typography.headlineSmall,
                            color = IceWhite
                        )
                        Text(
                            text = if (cards.isEmpty()) {
                                "Key questions & lesson highlights"
                            } else {
                                "Card ${safeIndex + 1} of ${cards.size} • Sent daily to notifications"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MistSecondary
                        )
                    }
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close", tint = MistSecondary)
                }
            }

            if (!errorMessage.isNullOrBlank()) {
                LiquidGlassCard(cornerRadius = 18.dp, accentTint = CoralRose, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        color = CoralRose,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }

            if (currentCard != null) {
                val isRtl = currentCard.frontQuestion.containsArabic() || currentCard.backAnswer.containsArabic()
                LiquidGlassCard(
                    elevated = true,
                    cornerRadius = 26.dp,
                    accentTint = if (showAnswer) AuroraMint else PeriwinkleIris,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 210.dp)
                        .testTag("flashcard_flip_card")
                        .clickable {
                            showAnswer = !showAnswer
                            if (showAnswer) onMarkCardSeen(currentCard.id)
                        }
                ) {
                    CompositionLocalProvider(
                        LocalLayoutDirection provides if (isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(22.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                GlassBadge(
                                    text = buildString {
                                        append(currentCard.subject.ifBlank { "Study" })
                                        if (currentCard.chapterName.isNotBlank()) {
                                            append(" • ")
                                            append(currentCard.chapterName.take(24))
                                        }
                                    },
                                    accent = if (showAnswer) AuroraMint else GlacierCyan
                                )
                                IconButton(
                                    onClick = { onDeleteCard(currentCard.id) },
                                    modifier = Modifier.testTag("flashcard_delete_button")
                                ) {
                                    Icon(
                                        Icons.Rounded.DeleteOutline,
                                        contentDescription = "Delete flashcard",
                                        tint = CoralRose,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }

                            AnimatedContent(
                                targetState = showAnswer,
                                transitionSpec = { fadeIn() togetherWith fadeOut() },
                                label = "flashcard_side"
                            ) { answerVisible ->
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = if (answerVisible) "ANSWER & KEY TAKEAWAY" else "QUESTION",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = if (answerVisible) AuroraMint else PeriwinkleIris
                                    )
                                    Text(
                                        text = if (answerVisible) currentCard.backAnswer else currentCard.frontQuestion,
                                        style = MaterialTheme.typography.titleLarge,
                                        color = IceWhite,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(4.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Rounded.Flip, contentDescription = null, tint = MistSecondary, modifier = Modifier.size(15.dp))
                                Text(
                                    text = if (showAnswer) "Tap card to see question" else "Tap card to flip & reveal answer",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MistSecondary
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LiquidGlassSecondaryButton(
                        text = "Prev",
                        icon = Icons.AutoMirrored.Rounded.ArrowBack,
                        enabled = cards.size > 1,
                        onClick = {
                            index = if (safeIndex == 0) cards.lastIndex else safeIndex - 1
                        },
                        modifier = Modifier.weight(1f)
                    )
                    LiquidGlassButton(
                        text = if (showAnswer) "Hide Answer" else "Show Answer",
                        icon = Icons.Rounded.Flip,
                        onClick = {
                            showAnswer = !showAnswer
                            if (showAnswer) onMarkCardSeen(currentCard.id)
                        },
                        testTag = "flashcard_toggle_answer_button",
                        modifier = Modifier.weight(1.2f)
                    )
                    LiquidGlassSecondaryButton(
                        text = "Next",
                        icon = Icons.AutoMirrored.Rounded.ArrowForward,
                        enabled = cards.size > 1,
                        onClick = {
                            index = (safeIndex + 1) % cards.size
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            } else {
                LiquidGlassCard(cornerRadius = 24.dp, accentTint = PeriwinkleIris, modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Rounded.Style, contentDescription = null, tint = PeriwinkleIris, modifier = Modifier.size(34.dp))
                        Text("No flashcards yet", style = MaterialTheme.typography.titleMedium, color = IceWhite)
                        Text(
                            text = if (hasBooks) {
                                "Tap below to let AI generate high-yield flashcards from your uploaded lessons & chapters."
                            } else {
                                "Upload your first PDF textbook so AI can generate daily lesson flashcards."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MistSecondary,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }

            if (isGenerating) {
                LiquidGlassCard(cornerRadius = 18.dp, accentTint = GlacierCyan, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), color = GlacierCyan, strokeWidth = 2.dp)
                        Text(
                            text = "Generating 10 smart flashcards from your chapters...",
                            style = MaterialTheme.typography.bodyMedium,
                            color = IceWhite
                        )
                    }
                }
            }

            LiquidGlassButton(
                text = if (cards.isEmpty()) "Generate AI Flashcards" else "Generate 10 More Cards",
                icon = Icons.Rounded.AutoAwesome,
                enabled = !isGenerating && hasBooks,
                onClick = onGenerateClick,
                testTag = "generate_flashcards_button",
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(10.dp))
        }
    }
}
