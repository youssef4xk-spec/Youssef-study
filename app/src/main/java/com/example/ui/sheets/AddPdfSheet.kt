package com.example.ui.sheets

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.LibraryAdd
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.computeRemainingStudyWeeks
import com.example.data.local.formatHoursPerDayLabel
import com.example.data.local.termKeysForCount
import com.example.data.local.termLabelForKey
import com.example.data.pdf.LARGE_PDF_WARNING_BYTES
import com.example.data.pdf.MAX_TOTAL_INLINE_PDF_BYTES
import com.example.data.pdf.PdfHelper
import com.example.data.pdf.SelectedPdfPayload
import com.example.ui.PdfIngestionState
import com.example.ui.StudyLanguage
import com.example.ui.StudyUiState
import com.example.ui.components.GlassBadge
import com.example.ui.components.LiquidGlassButton
import com.example.ui.components.LiquidGlassCard
import com.example.ui.components.LiquidGlassChip
import com.example.ui.components.LiquidGlassSecondaryButton
import com.example.ui.theme.AbyssDeep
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
fun AddPdfSheet(
    state: StudyUiState,
    onSelectLanguage: (StudyLanguage) -> Unit,
    onDismiss: () -> Unit,
    onPdfsPicked: (List<android.net.Uri>) -> Unit,
    onRemovePdf: (SelectedPdfPayload) -> Unit,
    onClearPdfs: () -> Unit,
    onGenerateClick: (
        subjectHint: String,
        goalNote: String,
        totalWeeks: Int,
        dailyStudyMinutes: Int,
        numberOfTerms: Int,
        assignedTerm: String,
        teacherCoveredTopics: String
    ) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val isMerge = state.hasPlan
    val isBusy = state.pdfIngestionState is PdfIngestionState.Generating ||
        state.pdfIngestionState is PdfIngestionState.ReadingFile

    val pdfs = state.selectedPdfs
    val totalBytes = state.totalSelectedPdfBytes
    val totalPages = state.totalSelectedPdfPages
    val isCombinedValid = pdfs.isNotEmpty() &&
        !state.hasOversizedPdf &&
        !state.hasInvalidPdf &&
        totalBytes <= MAX_TOTAL_INLINE_PDF_BYTES

    var subjectHint by remember { mutableStateOf("") }
    var goalNote by remember { mutableStateOf("") }
    var teacherCoveredTopics by remember { mutableStateOf("") }
    var numberOfTerms by remember(state.reminderSettings.numberOfTerms) {
        mutableIntStateOf(state.reminderSettings.numberOfTerms.coerceIn(1, 4))
    }
    var assignedTerm by remember { mutableStateOf("ALL") }
    val defaultWeeks = remember(state.planMeta?.totalWeeks, state.reminderSettings.studyYearEndDateMillis) {
        state.planMeta?.totalWeeks
            ?: computeRemainingStudyWeeks(state.reminderSettings.studyYearEndDateMillis).coerceIn(12, 52)
    }
    val defaultDailyMinutes = remember(state.reminderSettings.maxDailyStudyMinutes) {
        state.reminderSettings.maxDailyStudyMinutes.coerceIn(30, 600)
    }
    var totalWeeks by remember(defaultWeeks) {
        mutableIntStateOf(defaultWeeks)
    }
    var dailyStudyMinutes by remember(defaultDailyMinutes) {
        mutableIntStateOf(defaultDailyMinutes)
    }

    val pdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            onPdfsPicked(uris)
        }
    }

    ModalBottomSheet(
        onDismissRequest = { if (!isBusy) onDismiss() },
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
                    Icon(
                        imageVector = if (isMerge) Icons.Rounded.LibraryAdd else Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = if (isMerge) PeriwinkleIris else GlacierCyan
                    )
                    Column {
                        Text(
                            text = if (isMerge) "Merge Subject PDFs" else "Create Full-Year Plan",
                            style = MaterialTheme.typography.headlineSmall,
                            color = IceWhite
                        )
                        Text(
                            text = if (isMerge) {
                                "Adds 1 or more PDFs without losing progress"
                            } else {
                                "Pick 1 or multiple PDFs for the same subject"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MistSecondary
                        )
                    }
                }
                IconButton(
                    onClick = { if (!isBusy) onDismiss() },
                    enabled = !isBusy
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close",
                        tint = MistSecondary
                    )
                }
            }

            // Multi-PDF Picker or Selected List
            if (pdfs.isEmpty()) {
                LiquidGlassCard(
                    cornerRadius = 24.dp,
                    accentTint = GlacierCyan,
                    onClick = { pdfLauncher.launch(arrayOf("application/pdf")) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pick_pdf_card")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 26.dp, horizontal = 18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.UploadFile,
                            contentDescription = "Choose PDFs",
                            tint = GlacierCyan,
                            modifier = Modifier.size(34.dp)
                        )
                        Text(
                            text = "Tap to choose 1 or more PDFs",
                            style = MaterialTheme.typography.titleMedium,
                            color = IceWhite
                        )
                        Text(
                            text = "Long-press files to multi-select for the same subject • Up to 25 MB total",
                            style = MaterialTheme.typography.labelSmall,
                            color = MistSecondary
                        )
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            GlassBadge(
                                text = "${pdfs.size} PDF${if (pdfs.size > 1) "S" else ""} SELECTED",
                                accent = if (isCombinedValid) AuroraMint else CoralRose
                            )
                            Text(
                                text = buildString {
                                    append("${PdfHelper.formatFileSize(totalBytes)} / 25 MB")
                                    if (totalPages > 0) append(" • $totalPages p.")
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isCombinedValid) MistSecondary else CoralRose
                            )
                        }
                        if (!isBusy && pdfs.size > 1) {
                            LiquidGlassChip(
                                label = "Clear all",
                                selected = false,
                                accent = CoralRose,
                                onClick = onClearPdfs
                            )
                        }
                    }

                    pdfs.forEachIndexed { index, pdf ->
                        val hasIssue = pdf.isTooLargeForInline || pdf.validationError != null || pdf.pdfBytes == null
                        val itemAccent = if (hasIssue) CoralRose else AuroraMint
                        LiquidGlassCard(
                            cornerRadius = 20.dp,
                            accentTint = itemAccent,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("selected_pdf_item_$index")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 12.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(itemAccent.copy(alpha = 0.2f))
                                        .border(
                                            1.dp,
                                            itemAccent.copy(alpha = 0.5f),
                                            RoundedCornerShape(12.dp)
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.PictureAsPdf,
                                        contentDescription = null,
                                        tint = itemAccent,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = pdf.fileName,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = IceWhite,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = pdf.validationError ?: buildString {
                                            append(PdfHelper.formatFileSize(pdf.fileSizeBytes))
                                            if (pdf.pageCount > 0) append(" • ${pdf.pageCount} pages")
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (hasIssue) CoralRose else MistSecondary
                                    )
                                }
                                IconButton(
                                    onClick = { if (!isBusy) onRemovePdf(pdf) },
                                    enabled = !isBusy,
                                    modifier = Modifier.testTag("remove_pdf_button_$index")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Remove ${pdf.fileName}",
                                        tint = MistSecondary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }

                    if (!isBusy) {
                        LiquidGlassSecondaryButton(
                            text = "Add More PDFs for This Subject",
                            icon = Icons.Rounded.Add,
                            onClick = { pdfLauncher.launch(arrayOf("application/pdf")) },
                            testTag = "add_more_pdfs_button",
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            // Optional Subject & Goal inputs
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = subjectHint,
                    onValueChange = { subjectHint = it },
                    enabled = !isBusy,
                    label = { Text("Subject (optional)", color = MistSecondary) },
                    placeholder = { Text("e.g. Math, Physics, اللغة العربية", color = SlateMuted) },
                    singleLine = true,
                    shape = RoundedCornerShape(18.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = IceWhite,
                        unfocusedTextColor = IceWhite,
                        focusedBorderColor = GlacierCyan,
                        unfocusedBorderColor = GlassRimMid,
                        focusedContainerColor = Color.White.copy(alpha = 0.06f),
                        unfocusedContainerColor = Color.White.copy(alpha = 0.04f),
                        cursorColor = GlacierCyan
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("subject_hint_input")
                )

                if (state.existingSubjects.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Existing:",
                            style = MaterialTheme.typography.labelSmall,
                            color = SlateMuted
                        )
                        state.existingSubjects.forEach { subj ->
                            LiquidGlassChip(
                                label = subj,
                                selected = subjectHint.equals(subj, ignoreCase = true),
                                accent = PeriwinkleIris,
                                onClick = { if (!isBusy) subjectHint = subj }
                            )
                        }
                    }
                }
            }

            OutlinedTextField(
                value = goalNote,
                onValueChange = { goalNote = it },
                enabled = !isBusy,
                label = { Text("Study Goal (optional)", color = MistSecondary) },
                placeholder = { Text("e.g. Combine textbook & exercises for full marks", color = SlateMuted) },
                singleLine = true,
                shape = RoundedCornerShape(18.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = IceWhite,
                    unfocusedTextColor = IceWhite,
                    focusedBorderColor = GlacierCyan,
                    unfocusedBorderColor = GlassRimMid,
                    focusedContainerColor = Color.White.copy(alpha = 0.06f),
                    unfocusedContainerColor = Color.White.copy(alpha = 0.04f),
                    cursorColor = GlacierCyan
                ),
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = teacherCoveredTopics,
                onValueChange = { teacherCoveredTopics = it },
                enabled = !isBusy,
                label = { Text("What has your teacher already finished? (optional)", color = MistSecondary) },
                placeholder = { Text("e.g. Chapter 1, Unit 2 Lessons 1-3 — placed first in Term 1", color = SlateMuted) },
                minLines = 2,
                maxLines = 3,
                shape = RoundedCornerShape(18.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = IceWhite,
                    unfocusedTextColor = IceWhite,
                    focusedBorderColor = AuroraMint,
                    unfocusedBorderColor = GlassRimMid,
                    focusedContainerColor = Color.White.copy(alpha = 0.06f),
                    unfocusedContainerColor = Color.White.copy(alpha = 0.04f),
                    cursorColor = AuroraMint
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("pdf_teacher_progress_input")
            )

            // Number of terms (when creating initial plan) + Assigned Term picker
            if (!isMerge) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Terms in Your Study Year",
                        style = MaterialTheme.typography.labelLarge,
                        color = MistSecondary
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(1, 2, 3, 4).forEach { count ->
                            LiquidGlassChip(
                                label = if (count == 1) "1 Term" else "$count Terms",
                                selected = numberOfTerms == count,
                                accent = PeriwinkleIris,
                                onClick = {
                                    if (!isBusy) {
                                        numberOfTerms = count
                                        val allowed = listOf("ALL") + termKeysForCount(count)
                                        if (assignedTerm !in allowed) assignedTerm = "ALL"
                                    }
                                }
                            )
                        }
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Which Term Is This PDF For?",
                    style = MaterialTheme.typography.labelLarge,
                    color = MistSecondary
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val termOptions = listOf("ALL") + termKeysForCount(numberOfTerms)
                    termOptions.forEach { key ->
                        LiquidGlassChip(
                            label = termLabelForKey(key),
                            selected = assignedTerm == key,
                            accent = if (key == "TERM_1") AuroraMint else GlacierCyan,
                            onClick = { if (!isBusy) assignedTerm = key }
                        )
                    }
                }
                Text(
                    text = "Plans always start with Term 1, putting teacher-finished lessons first.",
                    style = MaterialTheme.typography.labelSmall,
                    color = SlateMuted
                )
            }

            // Plan & AI Language selector
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Plan & Explanation Language",
                    style = MaterialTheme.typography.labelLarge,
                    color = MistSecondary
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StudyLanguage.entries.forEach { lang ->
                        LiquidGlassChip(
                            label = lang.label,
                            selected = state.preferredLanguage == lang,
                            accent = if (lang == StudyLanguage.ARABIC) AuroraMint else GlacierCyan,
                            onClick = { if (!isBusy) onSelectLanguage(lang) }
                        )
                    }
                }
            }

            // Year length selector
            if (!isMerge) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Study Year Length",
                        style = MaterialTheme.typography.labelLarge,
                        color = MistSecondary
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(24, 32, 36, 42).forEach { weeks ->
                            LiquidGlassChip(
                                label = "${weeks}w",
                                selected = totalWeeks == weeks,
                                onClick = { if (!isBusy) totalWeeks = weeks }
                            )
                        }
                    }
                }
            } else {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    GlassBadge(text = "MERGING INTO ${totalWeeks}-WEEK PLAN", accent = PeriwinkleIris)
                }
            }

            // Target hours / day
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Daily Study Pace (hours / day)",
                        style = MaterialTheme.typography.labelLarge,
                        color = MistSecondary
                    )
                    GlassBadge(
                        text = formatHoursPerDayLabel(dailyStudyMinutes),
                        accent = PeriwinkleIris
                    )
                }
                Slider(
                    value = dailyStudyMinutes.toFloat(),
                    onValueChange = { raw ->
                        if (!isBusy) {
                            val snapped = ((raw / 30f).toInt() * 30).coerceIn(30, 600)
                            dailyStudyMinutes = snapped
                        }
                    },
                    valueRange = 30f..600f,
                    steps = 18,
                    enabled = !isBusy,
                    colors = SliderDefaults.colors(
                        thumbColor = GlacierCyan,
                        activeTrackColor = PeriwinkleIris,
                        inactiveTrackColor = Color.White.copy(alpha = 0.16f)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pdf_daily_hours_slider")
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        60 to "1h/day",
                        90 to "1.5h/day",
                        120 to "2h/day",
                        180 to "3h/day",
                        240 to "4h/day",
                        360 to "6h/day"
                    ).forEach { (mins, label) ->
                        LiquidGlassChip(
                            label = label,
                            selected = dailyStudyMinutes == mins,
                            accent = PeriwinkleIris,
                            onClick = { if (!isBusy) dailyStudyMinutes = mins }
                        )
                    }
                }
            }

            // Large PDF heads-up when between 18 MB and 25 MB
            if (isCombinedValid && totalBytes > LARGE_PDF_WARNING_BYTES) {
                StatusGlassBanner(
                    text = "Large PDF (${PdfHelper.formatFileSize(totalBytes)}): analysis may take 1–2 min. If the AI server rejects it after encoding, try a compressed copy.",
                    isLoading = false,
                    isError = false
                )
            }

            // Live status or Error box
            when (val status = state.pdfIngestionState) {
                is PdfIngestionState.ReadingFile -> {
                    StatusGlassBanner(text = status.status, isLoading = true, isError = false)
                }
                is PdfIngestionState.Generating -> {
                    StatusGlassBanner(text = status.status, isLoading = true, isError = false)
                }
                is PdfIngestionState.Error -> {
                    StatusGlassBanner(text = status.message, isLoading = false, isError = true)
                }
                else -> Unit
            }

            Spacer(modifier = Modifier.height(2.dp))

            LiquidGlassButton(
                text = when {
                    isBusy -> if (isMerge) "Merging with AI..." else "Building Year Plan..."
                    isMerge && pdfs.size > 1 -> "Add ${pdfs.size} PDFs to Year Plan"
                    isMerge -> "Add to My Year Plan"
                    pdfs.size > 1 -> "Build Plan from ${pdfs.size} PDFs"
                    else -> "Generate Full-Year Plan"
                },
                icon = if (isMerge) Icons.Rounded.LibraryAdd else Icons.Rounded.AutoAwesome,
                enabled = !isBusy && isCombinedValid,
                onClick = {
                    onGenerateClick(
                        subjectHint,
                        goalNote,
                        totalWeeks,
                        dailyStudyMinutes,
                        numberOfTerms,
                        assignedTerm,
                        teacherCoveredTopics.trim()
                    )
                },
                testTag = "generate_plan_button",
                modifier = Modifier.fillMaxWidth()
            )

            if (pdfs.isEmpty()) {
                LiquidGlassSecondaryButton(
                    text = "Browse PDFs",
                    icon = Icons.Rounded.UploadFile,
                    onClick = { pdfLauncher.launch(arrayOf("application/pdf")) },
                    testTag = "browse_pdf_secondary_button",
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Spacer(modifier = Modifier.height(10.dp))
        }
    }
}

@Composable
private fun StatusGlassBanner(
    text: String,
    isLoading: Boolean,
    isError: Boolean
) {
    val accent = if (isError) CoralRose else GlacierCyan
    LiquidGlassCard(
        cornerRadius = 18.dp,
        accentTint = accent,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    color = GlacierCyan,
                    strokeWidth = 2.dp
                )
            }
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                color = if (isError) CoralRose else IceWhite
            )
        }
    }
}
