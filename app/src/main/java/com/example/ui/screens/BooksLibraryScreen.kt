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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.LibraryAdd
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.StudyBookEntity
import com.example.data.pdf.PdfHelper
import com.example.ui.StudyUiState
import com.example.ui.components.GlassBadge
import com.example.ui.components.LiquidGlassButton
import com.example.ui.components.LiquidGlassCard
import com.example.ui.theme.AbyssDeep
import com.example.ui.theme.AuroraMint
import com.example.ui.theme.CoralRose
import com.example.ui.theme.GlacierCyan
import com.example.ui.theme.IceWhite
import com.example.ui.theme.MistSecondary
import com.example.ui.theme.SlateMuted
import com.example.ui.theme.accentColorForKey

@Composable
fun BooksLibraryScreen(
    state: StudyUiState,
    onAddPdfClick: () -> Unit,
    onDeleteBook: (StudyBookEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    var bookToDelete by remember { mutableStateOf<StudyBookEntity?>(null) }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 680.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 120.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "CLOUD-SYNCED LIBRARY",
                            style = MaterialTheme.typography.labelMedium,
                            color = GlacierCyan
                        )
                        Text(
                            text = "Study Books",
                            style = MaterialTheme.typography.headlineLarge,
                            color = IceWhite
                        )
                    }
                    GlassBadge(
                        text = "${state.books.size} PDF${if (state.books.size == 1) "" else "s"}",
                        accent = GlacierCyan
                    )
                }
            }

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
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.LibraryAdd,
                                contentDescription = null,
                                tint = GlacierCyan
                            )
                            Text(
                                text = if (state.hasPlan) "Add a New PDF to Your Plan" else "Upload Your First Textbook",
                                style = MaterialTheme.typography.titleLarge,
                                color = IceWhite
                            )
                        }
                        Text(
                            text = if (state.hasPlan) {
                                "Upload another PDF anytime. AI reads its chapters and merges them into your existing full-year timeline without deleting your progress."
                            } else {
                                "Pick any textbook PDF from your device. AI extracts chapters and builds a complete studying schedule saved to your account."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MistSecondary
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        LiquidGlassButton(
                            text = if (state.hasPlan) "Merge New PDF Into Plan" else "Choose PDF Book",
                            icon = Icons.Rounded.PictureAsPdf,
                            onClick = onAddPdfClick,
                            testTag = "books_add_pdf_button",
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            items(state.books, key = { it.id }) { book ->
                val bookTasks = state.tasks.filter { it.bookId == book.id }
                val doneCount = bookTasks.count { it.isCompleted }
                val progress = if (bookTasks.isEmpty()) 0f else doneCount.toFloat() / bookTasks.size
                val accent = accentColorForKey(book.accentKey)

                LiquidGlassCard(
                    cornerRadius = 24.dp,
                    accentTint = accent,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(46.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(accent.copy(alpha = 0.20f))
                                    .border(1.dp, accent.copy(alpha = 0.50f), RoundedCornerShape(14.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PictureAsPdf,
                                    contentDescription = "PDF Book",
                                    tint = accent,
                                    modifier = Modifier.size(24.dp)
                                )
                            }

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = book.title,
                                    style = MaterialTheme.typography.titleLarge,
                                    color = IceWhite,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${book.subject} • ${book.chapterCount} ch • ${if (book.pageCount > 0) "${book.pageCount} pg" else PdfHelper.formatFileSize(book.fileSizeBytes)}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = accent
                                )
                            }

                            IconButton(
                                onClick = { bookToDelete = book },
                                modifier = Modifier.testTag("delete_book_${book.id}")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = "Remove book",
                                    tint = MistSecondary
                                )
                            }
                        }

                        Text(
                            text = book.summary,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MistSecondary,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = book.fileName,
                                style = MaterialTheme.typography.labelSmall,
                                color = SlateMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "$doneCount / ${bookTasks.size} sessions",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = if (progress >= 1f) AuroraMint else IceWhite
                            )
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.14f))
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(progress.coerceIn(0f, 1f))
                                    .height(6.dp)
                                    .clip(CircleShape)
                                    .background(if (progress >= 1f) AuroraMint else accent)
                            )
                        }
                    }
                }
            }
        }
    }

    bookToDelete?.let { book ->
        AlertDialog(
            onDismissRequest = { bookToDelete = null },
            containerColor = AbyssDeep,
            titleContentColor = IceWhite,
            textContentColor = MistSecondary,
            title = { Text("Remove \"${book.title}\"?") },
            text = { Text("This deletes the book and all its scheduled study sessions from this device.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteBook(book)
                        bookToDelete = null
                    }
                ) {
                    Text("Remove", color = CoralRose)
                }
            },
            dismissButton = {
                TextButton(onClick = { bookToDelete = null }) {
                    Text("Cancel", color = MistSecondary)
                }
            }
        )
    }
}
