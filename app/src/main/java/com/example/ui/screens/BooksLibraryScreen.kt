package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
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
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.LibraryAdd
import androidx.compose.material.icons.rounded.MergeType
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.ChapterProgressHelper
import com.example.data.local.StudyBookEntity
import com.example.data.local.StudyTaskEntity
import com.example.data.pdf.MergedPdfResult
import com.example.data.pdf.PdfHelper
import com.example.ui.StudyUiState
import com.example.ui.components.GlassBadge
import com.example.ui.components.LiquidGlassButton
import com.example.ui.components.LiquidGlassCard
import com.example.ui.components.LiquidGlassSecondaryButton
import com.example.ui.sheets.BookChaptersSheet
import com.example.ui.theme.AbyssDeep
import com.example.ui.theme.AuroraMint
import com.example.ui.theme.CoralRose
import com.example.ui.theme.GlacierCyan
import com.example.ui.theme.GlassRimMid
import com.example.ui.theme.IceWhite
import com.example.ui.theme.MistSecondary
import com.example.ui.theme.PeriwinkleIris
import com.example.ui.theme.SlateMuted
import com.example.ui.theme.accentColorForKey
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun BooksLibraryScreen(
    state: StudyUiState,
    onAddPdfClick: () -> Unit,
    onDeleteBook: (StudyBookEntity) -> Unit,
    onMergeLibraryBooks: (List<StudyBookEntity>, String) -> Unit,
    onMergeDevicePdfUris: (List<Uri>, String) -> Unit,
    onDismissMergedPdf: () -> Unit,
    onToggleChapterTeacherCovered: (bookId: Long, chapterName: String, covered: Boolean) -> Unit,
    onToggleTaskTeacherCovered: (StudyTaskEntity) -> Unit,
    onSetAllChaptersTeacherCovered: (bookId: Long, covered: Boolean) -> Unit,
    onPrioritizeTeacherChapters: (bookId: Long) -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    var bookToDelete by remember { mutableStateOf<StudyBookEntity?>(null) }
    var activeChaptersBookId by remember { mutableStateOf<Long?>(null) }
    var selectedBookIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var showMergeTitleDialog by remember { mutableStateOf(false) }
    var mergeTitleInput by remember { mutableStateOf("Merged_Study_Pack") }
    var pendingDeviceUris by remember { mutableStateOf<List<Uri>?>(null) }

    val selectionMode = selectedBookIds.isNotEmpty()
    val selectedBooks = remember(state.books, selectedBookIds) {
        state.books.filter { it.id in selectedBookIds }
    }
    val selectedWithLocalFiles = remember(selectedBooks) {
        selectedBooks.filter { book ->
            val path = book.localFilePath
            !path.isNullOrBlank() && File(path).exists()
        }
    }

    BackHandler(enabled = selectionMode) {
        selectedBookIds = emptySet()
    }

    val deviceMergeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.size >= 2) {
            pendingDeviceUris = uris
            mergeTitleInput = "Merged_${uris.size}_PDFs"
            showMergeTitleDialog = true
        } else if (uris.size == 1) {
            onShowMessage("Select at least 2 PDF files to merge them into one.")
        }
    }

    val saveMergedLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { destUri ->
        val result = state.mergedPdfResult ?: return@rememberLauncherForActivityResult
        if (destUri != null) {
            scope.launch {
                PdfHelper.copyPdfToUri(context, result.filePath, destUri)
                    .onSuccess { onShowMessage("Saved \"${result.fileName}\" to your device.") }
                    .onFailure { err -> onShowMessage(err.message ?: "Could not save merged PDF.") }
            }
        }
    }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 680.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 12.dp, bottom = if (selectionMode) 180.dp else 120.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                if (selectionMode) {
                    LiquidGlassCard(
                        elevated = true,
                        cornerRadius = 22.dp,
                        accentTint = PeriwinkleIris,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("books_selection_bar")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                IconButton(
                                    onClick = { selectedBookIds = emptySet() },
                                    modifier = Modifier.testTag("books_clear_selection_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Cancel selection",
                                        tint = IceWhite
                                    )
                                }
                                Column {
                                    Text(
                                        text = "${selectedBooks.size} selected",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = IceWhite
                                    )
                                    Text(
                                        text = if (selectedWithLocalFiles.size < selectedBooks.size) {
                                            "${selectedWithLocalFiles.size} stored locally on this device"
                                        } else {
                                            "Tap more books to include in merge"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MistSecondary
                                    )
                                }
                            }
                            TextButton(
                                onClick = {
                                    selectedBookIds = if (selectedBookIds.size == state.books.size) {
                                        emptySet()
                                    } else {
                                        state.books.map { it.id }.toSet()
                                    }
                                },
                                modifier = Modifier.testTag("books_select_all_button")
                            ) {
                                Text(
                                    text = if (selectedBookIds.size == state.books.size) "None" else "All",
                                    color = GlacierCyan
                                )
                            }
                        }
                    }
                } else {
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
            }

            if (!selectionMode) {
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
                                    text = if (state.hasPlan) "Add or Merge PDFs" else "Upload Your First Textbook",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = IceWhite
                                )
                            }
                            Text(
                                text = if (state.hasPlan) {
                                    "Long-press any book below to select multiple PDFs and merge them into one file, or merge PDFs directly from your device."
                                } else {
                                    "Pick any textbook PDF from your device. AI extracts chapters and builds a complete studying schedule saved to your account."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MistSecondary
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            LiquidGlassButton(
                                text = if (state.hasPlan) "Add New PDF to Plan" else "Choose PDF Book",
                                icon = Icons.Rounded.PictureAsPdf,
                                onClick = onAddPdfClick,
                                testTag = "books_add_pdf_button",
                                modifier = Modifier.fillMaxWidth()
                            )
                            LiquidGlassSecondaryButton(
                                text = "Merge Device PDFs Into One",
                                icon = Icons.Rounded.MergeType,
                                onClick = { deviceMergeLauncher.launch(arrayOf("application/pdf")) },
                                enabled = !state.pdfMergeInProgress,
                                testTag = "books_merge_device_pdfs_button",
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }

            if (state.pdfMergeInProgress) {
                item {
                    LiquidGlassCard(
                        cornerRadius = 20.dp,
                        accentTint = PeriwinkleIris,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                color = PeriwinkleIris,
                                strokeWidth = 2.dp
                            )
                            Text(
                                text = "Merging PDF pages into one file...",
                                style = MaterialTheme.typography.bodyMedium,
                                color = IceWhite
                            )
                        }
                    }
                }
            }

            if (state.books.isNotEmpty() && !selectionMode) {
                item {
                    Text(
                        text = "Tip: Long-press books to multi-select & merge into one PDF",
                        style = MaterialTheme.typography.labelSmall,
                        color = SlateMuted,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }
            }

            items(state.books, key = { it.id }) { book ->
                val bookTasks = remember(state.tasks, book.id) { state.tasks.filter { it.bookId == book.id } }
                val bookChapters = remember(bookTasks) { ChapterProgressHelper.groupTasksByChapter(bookTasks) }
                val teacherDoneChapters = remember(bookChapters) { bookChapters.count { it.isAllTeacherCovered } }
                val doneCount = bookTasks.count { it.isCompleted }
                val progress = if (bookTasks.isEmpty()) 0f else doneCount.toFloat() / bookTasks.size
                val isSelected = book.id in selectedBookIds
                val hasLocalPdf = !book.localFilePath.isNullOrBlank() && File(book.localFilePath).exists()
                val accent = if (isSelected) GlacierCyan else accentColorForKey(book.accentKey)

                val toggleSelection = {
                    selectedBookIds = if (isSelected) {
                        selectedBookIds - book.id
                    } else {
                        selectedBookIds + book.id
                    }
                }

                LiquidGlassCard(
                    cornerRadius = 24.dp,
                    accentTint = accent,
                    elevated = isSelected,
                    onClick = {
                        if (selectionMode) {
                            toggleSelection()
                        } else if (hasLocalPdf) {
                            val opened = PdfHelper.openPdfWithExternalViewer(context, book.localFilePath)
                            if (!opened) {
                                onShowMessage("No PDF viewer app found on this device.")
                            }
                        } else {
                            onShowMessage("Metadata is synced in the cloud. Re-pick the PDF file on this device to open or merge its pages.")
                        }
                    },
                    onLongClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        toggleSelection()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("book_card_${book.id}")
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
                                    .background(accent.copy(alpha = if (isSelected) 0.30f else 0.20f))
                                    .border(
                                        width = if (isSelected) 1.5.dp else 1.dp,
                                        color = accent.copy(alpha = if (isSelected) 0.85f else 0.50f),
                                        shape = RoundedCornerShape(14.dp)
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = when {
                                        isSelected -> Icons.Rounded.CheckCircle
                                        selectionMode -> Icons.Rounded.RadioButtonUnchecked
                                        else -> Icons.Rounded.PictureAsPdf
                                    },
                                    contentDescription = if (isSelected) "Selected" else "PDF Book",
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

                            if (!selectionMode) {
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
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (hasLocalPdf) Icons.Rounded.Description else Icons.Rounded.CloudDone,
                                contentDescription = null,
                                tint = if (hasLocalPdf) AuroraMint else MistSecondary,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = if (hasLocalPdf) "On device • Ready to merge" else "Cloud metadata synced",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (hasLocalPdf) AuroraMint else MistSecondary,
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

                        if (!selectionMode && bookChapters.isNotEmpty()) {
                            LiquidGlassSecondaryButton(
                                text = if (teacherDoneChapters > 0) {
                                    "Chapters ($teacherDoneChapters/${bookChapters.size} Teacher Done)"
                                } else {
                                    "Chapters (${bookChapters.size}) • Mark Teacher Done"
                                },
                                icon = Icons.Rounded.School,
                                onClick = { activeChaptersBookId = book.id },
                                testTag = "book_chapters_button_${book.id}",
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }
        }

        // Floating multi-select merge action bar
        AnimatedVisibility(
            visible = selectionMode,
            enter = fadeIn() + slideInVertically { it / 2 },
            exit = fadeOut() + slideOutVertically { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(start = 18.dp, end = 18.dp, bottom = 104.dp)
                .widthIn(max = 620.dp)
        ) {
            LiquidGlassCard(
                elevated = true,
                cornerRadius = 24.dp,
                accentTint = PeriwinkleIris,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (selectedBooks.size >= 2 && selectedWithLocalFiles.size < 2) {
                        Text(
                            text = "These books only have cloud metadata on this device. Tap \"Pick Device PDFs\" to merge their original files.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MistSecondary
                        )
                    }
                    LiquidGlassButton(
                        text = when {
                            selectedWithLocalFiles.size >= 2 -> "Merge ${selectedWithLocalFiles.size} PDFs Into One"
                            selectedBooks.size >= 2 -> "Pick Device PDFs to Merge"
                            else -> "Select ${2 - selectedBooks.size} more PDF"
                        },
                        icon = Icons.Rounded.MergeType,
                        enabled = !state.pdfMergeInProgress && selectedBooks.size >= 2,
                        onClick = {
                            if (selectedWithLocalFiles.size >= 2) {
                                pendingDeviceUris = null
                                mergeTitleInput = selectedWithLocalFiles
                                    .map { it.subject }
                                    .distinct()
                                    .joinToString("_")
                                    .ifBlank { "Merged_Study_Pack" } + "_Merged"
                                showMergeTitleDialog = true
                            } else {
                                deviceMergeLauncher.launch(arrayOf("application/pdf"))
                            }
                        },
                        testTag = "books_merge_selected_button",
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }

    if (showMergeTitleDialog) {
        AlertDialog(
            onDismissRequest = {
                showMergeTitleDialog = false
                pendingDeviceUris = null
            },
            containerColor = AbyssDeep,
            titleContentColor = IceWhite,
            textContentColor = MistSecondary,
            title = { Text("Name Merged PDF") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = if (pendingDeviceUris != null) {
                            "Combine ${pendingDeviceUris?.size ?: 0} device PDF files into one single PDF file."
                        } else {
                            "Combine ${selectedWithLocalFiles.size} selected PDF books into one single PDF file."
                        }
                    )
                    OutlinedTextField(
                        value = mergeTitleInput,
                        onValueChange = { mergeTitleInput = it },
                        singleLine = true,
                        label = { Text("File name", color = MistSecondary) },
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = IceWhite,
                            unfocusedTextColor = IceWhite,
                            focusedBorderColor = GlacierCyan,
                            unfocusedBorderColor = GlassRimMid,
                            cursorColor = GlacierCyan
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("merge_pdf_name_input")
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val title = mergeTitleInput.trim().ifBlank { "Merged_Study_Pack" }
                        val uris = pendingDeviceUris
                        showMergeTitleDialog = false
                        pendingDeviceUris = null
                        if (uris != null) {
                            onMergeDevicePdfUris(uris, title)
                        } else {
                            onMergeLibraryBooks(selectedWithLocalFiles, title)
                            selectedBookIds = emptySet()
                        }
                    },
                    modifier = Modifier.testTag("confirm_merge_pdf_button")
                ) {
                    Text("Merge PDFs", color = GlacierCyan)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showMergeTitleDialog = false
                        pendingDeviceUris = null
                    }
                ) {
                    Text("Cancel", color = MistSecondary)
                }
            }
        )
    }

    state.mergedPdfResult?.let { merged: MergedPdfResult ->
        AlertDialog(
            onDismissRequest = onDismissMergedPdf,
            containerColor = AbyssDeep,
            titleContentColor = IceWhite,
            textContentColor = MistSecondary,
            title = { Text("Merged PDF Ready") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "\"${merged.fileName}\" combines ${merged.pageCount} pages (${PdfHelper.formatFileSize(merged.fileSizeBytes)}).",
                        color = IceWhite
                    )
                    LiquidGlassButton(
                        text = "Open PDF",
                        icon = Icons.Rounded.OpenInNew,
                        onClick = {
                            if (!PdfHelper.openPdfWithExternalViewer(context, merged.filePath)) {
                                onShowMessage("No PDF viewer app found on this device.")
                            }
                        },
                        testTag = "open_merged_pdf_button",
                        modifier = Modifier.fillMaxWidth()
                    )
                    LiquidGlassSecondaryButton(
                        text = "Save to Device",
                        icon = Icons.Rounded.SaveAlt,
                        onClick = { saveMergedLauncher.launch(merged.fileName) },
                        testTag = "save_merged_pdf_button",
                        modifier = Modifier.fillMaxWidth()
                    )
                    LiquidGlassSecondaryButton(
                        text = "Share PDF",
                        icon = Icons.Rounded.Share,
                        onClick = {
                            if (!PdfHelper.sharePdfFile(context, merged.filePath, merged.fileName)) {
                                onShowMessage("Could not share merged PDF.")
                            }
                        },
                        testTag = "share_merged_pdf_button",
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = onDismissMergedPdf,
                    modifier = Modifier.testTag("done_merged_pdf_button")
                ) {
                    Text("Done", color = AuroraMint)
                }
            }
        )
    }

    activeChaptersBookId?.let { targetBookId ->
        val targetBook = state.books.firstOrNull { it.id == targetBookId }
        if (targetBook != null) {
            val targetTasks = remember(state.tasks, targetBookId) {
                state.tasks.filter { it.bookId == targetBookId }
            }
            BookChaptersSheet(
                book = targetBook,
                bookTasks = targetTasks,
                onToggleChapterTeacherCovered = onToggleChapterTeacherCovered,
                onToggleTaskTeacherCovered = onToggleTaskTeacherCovered,
                onSetAllChaptersTeacherCovered = onSetAllChaptersTeacherCovered,
                onPrioritizeTeacherChapters = onPrioritizeTeacherChapters,
                onDismiss = { activeChaptersBookId = null }
            )
        } else {
            activeChaptersBookId = null
        }
    }

    bookToDelete?.let { book ->
        AlertDialog(
            onDismissRequest = { bookToDelete = null },
            containerColor = AbyssDeep,
            titleContentColor = IceWhite,
            textContentColor = MistSecondary,
            title = { Text("Remove \"${book.title}\"?") },
            text = { Text("This deletes the book and all its scheduled study sessions from this device and cloud backup.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        selectedBookIds = selectedBookIds - book.id
                        if (activeChaptersBookId == book.id) activeChaptersBookId = null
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
