package com.example.ui.sheets

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import com.example.data.pdf.PdfHelper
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
    onPdfPicked: (android.net.Uri) -> Unit,
    onClearPdf: () -> Unit,
    onGenerateClick: (subjectHint: String, goalNote: String, totalWeeks: Int, hoursPerWeek: Int) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val isMerge = state.hasPlan
    val isBusy = state.pdfIngestionState is PdfIngestionState.Generating ||
        state.pdfIngestionState is PdfIngestionState.ReadingFile

    var subjectHint by remember { mutableStateOf("") }
    var goalNote by remember { mutableStateOf("") }
    var totalWeeks by remember(state.planMeta?.totalWeeks) {
        mutableIntStateOf(state.planMeta?.totalWeeks ?: 36)
    }
    var hoursPerWeek by remember(state.planMeta?.targetHoursPerWeek) {
        mutableIntStateOf(state.planMeta?.targetHoursPerWeek ?: 10)
    }

    val pdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            onPdfPicked(uri)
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
                            text = if (isMerge) "Merge New PDF Book" else "Create Full-Year Plan",
                            style = MaterialTheme.typography.headlineSmall,
                            color = IceWhite
                        )
                        Text(
                            text = if (isMerge) {
                                "Adds to your existing ${state.books.size} book(s) without losing progress"
                            } else {
                                "Send any textbook PDF • No login needed"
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

            // Selected PDF preview or Picker trigger
            val pdf = state.selectedPdf
            if (pdf == null) {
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
                            contentDescription = "Choose PDF",
                            tint = GlacierCyan,
                            modifier = Modifier.size(34.dp)
                        )
                        Text(
                            text = "Tap to choose a study book PDF",
                            style = MaterialTheme.typography.titleMedium,
                            color = IceWhite
                        )
                        Text(
                            text = "Up to 18 MB • Read directly with Gemini AI",
                            style = MaterialTheme.typography.labelSmall,
                            color = MistSecondary
                        )
                    }
                }
            } else {
                LiquidGlassCard(
                    cornerRadius = 22.dp,
                    accentTint = if (pdf.isTooLargeForInline) CoralRose else AuroraMint,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    (if (pdf.isTooLargeForInline) CoralRose else AuroraMint).copy(alpha = 0.2f)
                                )
                                .border(
                                    1.dp,
                                    (if (pdf.isTooLargeForInline) CoralRose else AuroraMint).copy(alpha = 0.5f),
                                    RoundedCornerShape(12.dp)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PictureAsPdf,
                                contentDescription = null,
                                tint = if (pdf.isTooLargeForInline) CoralRose else AuroraMint
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = pdf.fileName,
                                style = MaterialTheme.typography.titleMedium,
                                color = IceWhite,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = buildString {
                                    append(PdfHelper.formatFileSize(pdf.fileSizeBytes))
                                    if (pdf.pageCount > 0) append(" • ${pdf.pageCount} pages")
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MistSecondary
                            )
                        }
                        if (!isBusy) {
                            LiquidGlassChip(
                                label = "Change",
                                selected = false,
                                onClick = {
                                    onClearPdf()
                                    pdfLauncher.launch(arrayOf("application/pdf"))
                                }
                            )
                        }
                    }
                }
            }

            // Optional Subject & Goal inputs
            OutlinedTextField(
                value = subjectHint,
                onValueChange = { subjectHint = it },
                enabled = !isBusy,
                label = { Text("Subject (optional)", color = MistSecondary) },
                placeholder = { Text("e.g. Organic Chemistry, Math, History", color = SlateMuted) },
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

            OutlinedTextField(
                value = goalNote,
                onValueChange = { goalNote = it },
                enabled = !isBusy,
                label = { Text("Study Goal (optional)", color = MistSecondary) },
                placeholder = { Text("e.g. Extra exam practice & weekly reviews", color = SlateMuted) },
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

            // Target hours/week
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Weekly Pace Target",
                    style = MaterialTheme.typography.labelLarge,
                    color = MistSecondary
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(6, 10, 14, 20).forEach { hrs ->
                        LiquidGlassChip(
                            label = "${hrs}h/w",
                            selected = hoursPerWeek == hrs,
                            accent = PeriwinkleIris,
                            onClick = { if (!isBusy) hoursPerWeek = hrs }
                        )
                    }
                }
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
                    isMerge -> "Add to My Year Plan"
                    else -> "Generate Full-Year Plan"
                },
                icon = if (isMerge) Icons.Rounded.LibraryAdd else Icons.Rounded.AutoAwesome,
                enabled = !isBusy && pdf != null && !pdf.isTooLargeForInline,
                onClick = { onGenerateClick(subjectHint, goalNote, totalWeeks, hoursPerWeek) },
                testTag = "generate_plan_button",
                modifier = Modifier.fillMaxWidth()
            )

            if (pdf == null) {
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
