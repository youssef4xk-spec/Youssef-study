package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.EditCalendar
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.AddComment
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.ui.window.Dialog
import coil.compose.AsyncImage
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.ui.CoachReplyState
import com.example.ui.StudyLanguage
import com.example.ui.StudyUiState
import com.example.ui.VisualPhotoState
import com.example.ui.components.GlassBadge
import com.example.ui.components.LiquidGlassButton
import com.example.ui.components.LiquidGlassCard
import com.example.ui.components.LiquidGlassChip
import com.example.ui.components.LiquidGlassSecondaryButton
import com.example.ui.components.LiquidProgressRing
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
    onToggleWebSearch: () -> Unit,
    onToggleCanEditPlan: () -> Unit,
    onUndoCoachEdit: () -> Unit,
    onViewPlanChanges: (com.example.data.ai.PlanEditDiff) -> Unit,
    onAttachPhoto: (Uri) -> Unit,
    onClearPendingPhoto: () -> Unit,
    onAttachPdf: (Uri) -> Unit = {},
    onClearPendingPdf: () -> Unit = {},
    onStartNewChat: () -> Unit = {},
    onSelectChatSession: (String) -> Unit = {},
    onGenerateCoachPhoto: (String) -> Unit,
    onSelectFocusMinutes: (Int) -> Unit,
    onToggleFocusTimer: () -> Unit,
    onResetFocusTimer: () -> Unit,
    onSendCoachMessage: (String) -> Unit,
    onClearCoachHistory: () -> Unit,
    modifier: Modifier = Modifier
) {
    val uriHandler = LocalUriHandler.current
    var inputText by remember { mutableStateOf("") }
    var zoomedImageUrl by remember { mutableStateOf<String?>(null) }
    val listState = rememberLazyListState()

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) onAttachPhoto(uri)
    }

    val pdfPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) onAttachPdf(uri)
    }

    val sessionMessages = remember(state.coachMessages, state.activeCoachSessionId) {
        state.coachMessages.filter { it.sessionId == state.activeCoachSessionId }
    }
    val sessionChips = remember(state.coachMessages, state.activeCoachSessionId) {
        val grouped = state.coachMessages.groupBy { it.sessionId }
        val ids = buildList {
            add(state.activeCoachSessionId)
            grouped.keys.forEach { if (it != state.activeCoachSessionId) add(it) }
        }
        ids.mapIndexed { idx, sid ->
            val firstUser = grouped[sid]?.firstOrNull { it.role == "user" }?.content?.take(18)?.trim()
            val label = when {
                !firstUser.isNullOrBlank() -> firstUser
                sid == "default" -> "Main Chat"
                else -> "Chat ${idx + 1}"
            }
            sid to label
        }
    }

    LaunchedEffect(sessionMessages.size, state.coachReplyState) {
        val lastIndex = listState.layoutInfo.totalItemsCount - 1
        if (lastIndex >= 0 && sessionMessages.isNotEmpty()) {
            listState.animateScrollToItem(lastIndex)
        }
    }

    val quickPrompts = if (state.preferredLanguage == StudyLanguage.ARABIC) {
        buildList {
            if (state.hasPlan && state.coachCanEditPlan) {
                add("أجّل المهمة القادمة أسبوعاً")
            }
            add("اشرح لي الدرس القادم ببساطة")
            add("ابحث في جوجل عن ملخص سهل")
            add("اعمل اختبار 5 أسئلة مع الإجابة")
        }
    } else {
        buildList {
            if (state.hasPlan && state.coachCanEditPlan) {
                add("Move next task to next week")
            }
            add("اشرح لي الدرس القادم")
            add("Search Google for examples")
            add("What should I study today?")
            add("Make a 5-question quiz")
        }
    }

    val timer = state.focusTimer
    val totalSec = (timer.selectedMinutes * 60).coerceAtLeast(1)
    val timerProgress = timer.remainingSeconds.toFloat() / totalSec.toFloat()
    val mm = timer.remainingSeconds / 60
    val ss = timer.remainingSeconds % 60
    val formattedTime = String.format("%02d:%02d", mm, ss)

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .widthIn(max = 680.dp)
                .fillMaxSize()
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
            item {
                Column {
                    Text(
                        text = "FOCUS, WEB & VISION TUTOR",
                        style = MaterialTheme.typography.labelMedium,
                        color = GlacierCyan
                    )
                    Text(
                        text = "Full Mark Coach",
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
                            size = 124.dp,
                            strokeWidth = 10.dp,
                            label = formattedTime,
                            subLabel = if (timer.isRunning) "FOCUSING" else "READY"
                        )

                        GlassBadge(
                            text = "STUDIED TODAY: ${com.example.data.local.formatStudiedElapsed(state.studiedSecondsToday)}",
                            accent = AuroraMint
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
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        LiquidGlassChip(
                            label = "New Chat",
                            selected = true,
                            accent = GlacierCyan,
                            onClick = onStartNewChat,
                            modifier = Modifier.testTag("coach_new_chat_button")
                        )
                        if (sessionMessages.isNotEmpty()) {
                            LiquidGlassChip(
                                label = "Clear",
                                selected = false,
                                onClick = onClearCoachHistory
                            )
                        }
                    }
                }
            }

            // Chat session switcher chips
            if (sessionChips.size > 1) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .testTag("coach_session_chips"),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AddComment,
                            contentDescription = null,
                            tint = SlateMuted,
                            modifier = Modifier.size(16.dp)
                        )
                        sessionChips.forEach { (sid, label) ->
                            LiquidGlassChip(
                                label = label,
                                selected = sid == state.activeCoachSessionId,
                                accent = SkyPrism,
                                onClick = { onSelectChatSession(sid) }
                            )
                        }
                    }
                }
            }

            // Language + Google Search toggle row
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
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
                    LiquidGlassChip(
                        label = if (state.coachWebSearchEnabled) "Google Search ON" else "Google Search OFF",
                        selected = state.coachWebSearchEnabled,
                        accent = PeriwinkleIris,
                        onClick = onToggleWebSearch
                    )
                    LiquidGlassChip(
                        label = if (state.coachCanEditPlan) "Can Edit Plan ON" else "Can Edit Plan OFF",
                        selected = state.coachCanEditPlan,
                        accent = AuroraMint,
                        onClick = onToggleCanEditPlan,
                        modifier = Modifier.testTag("coach_edit_permission_chip")
                    )
                }
            }

            // Quick Prompt Chips
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val isReplying = state.coachReplyState is CoachReplyState.Loading ||
                        state.coachReplyState is CoachReplyState.Streaming
                    items(quickPrompts) { prompt ->
                        LiquidGlassChip(
                            label = prompt,
                            selected = false,
                            accent = SkyPrism,
                            enabled = !isReplying,
                            onClick = { onSendCoachMessage(prompt) }
                        )
                    }
                }
            }

            // Conversation messages
            if (sessionMessages.isEmpty() && state.coachReplyState == CoachReplyState.Idle) {
                item {
                    LiquidGlassCard(cornerRadius = 22.dp, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "Ask anything in Arabic or English, attach a PDF (up to 25 MB) or homework photo, start a New Chat anytime, turn on Google Search to see web photos & sources inline, or ask me to edit your study plan while Can Edit Plan is ON.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MistSecondary,
                            modifier = Modifier.padding(18.dp)
                        )
                    }
                }
            }

            items(sessionMessages, key = { it.id }) { message ->
                val isUser = message.role == "user"
                val isRtl = message.content.containsArabic()
                val sources = state.coachSourcesByMessage[message.id].orEmpty()
                val webImages = state.coachWebImagesByMessage[message.id].orEmpty()
                val note = state.coachNotesByMessage[message.id]
                val generatedPhoto = state.coachPhotosByMessage[message.id]
                val planEdits = state.coachPlanEditsByMessage[message.id].orEmpty()
                val planDiff = state.coachPlanDiffsByMessage[message.id]
                val canUndoThis = state.undoableCoachEditMessageId == message.id

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
                ) {
                    LiquidGlassCard(
                        cornerRadius = 20.dp,
                        accentTint = when {
                            isUser -> GlacierCyan
                            planEdits.isNotEmpty() -> AuroraMint
                            else -> PeriwinkleIris
                        },
                        modifier = Modifier.widthIn(max = 520.dp)
                    ) {
                        CompositionLocalProvider(
                            LocalLayoutDirection provides if (isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 15.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (planEdits.isNotEmpty()) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        GlassBadge(
                                            text = "PLAN UPDATED • ${planEdits.size}",
                                            accent = AuroraMint
                                        )
                                        if (canUndoThis) {
                                            Row(
                                                modifier = Modifier
                                                    .minimumInteractiveComponentSize()
                                                    .clip(RoundedCornerShape(999.dp))
                                                    .background(Color.White.copy(alpha = 0.09f))
                                                    .border(1.dp, CoralRose.copy(alpha = 0.45f), RoundedCornerShape(999.dp))
                                                    .clickable(onClick = onUndoCoachEdit)
                                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                                                    .testTag("coach_undo_plan_edit_button"),
                                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Icon(
                                                    imageVector = Icons.AutoMirrored.Rounded.Undo,
                                                    contentDescription = "Undo plan edit",
                                                    tint = CoralRose,
                                                    modifier = Modifier.size(14.dp)
                                                )
                                                Text(
                                                    text = "Undo",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = IceWhite
                                                )
                                            }
                                        }
                                    }
                                }
                                if (!message.attachmentName.isNullOrBlank()) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.PictureAsPdf,
                                            contentDescription = null,
                                            tint = GlacierCyan,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        GlassBadge(
                                            text = message.attachmentName,
                                            accent = GlacierCyan
                                        )
                                    }
                                }
                                Text(
                                    text = message.content,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = IceWhite
                                )
                                if (planEdits.isNotEmpty()) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(AuroraMint.copy(alpha = 0.1f))
                                            .border(1.dp, AuroraMint.copy(alpha = 0.3f), RoundedCornerShape(12.dp))
                                            .padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        planEdits.forEach { change ->
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                verticalAlignment = Alignment.Top
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.EditCalendar,
                                                    contentDescription = null,
                                                    tint = AuroraMint,
                                                    modifier = Modifier
                                                        .padding(top = 2.dp)
                                                        .size(13.dp)
                                                )
                                                Text(
                                                    text = change,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = IceWhite.copy(alpha = 0.92f)
                                                )
                                            }
                                        }
                                    }
                                }
                                if (planDiff != null && planDiff.entries.isNotEmpty()) {
                                    LiquidGlassSecondaryButton(
                                        text = "View Plan Changes",
                                        icon = Icons.Rounded.EditCalendar,
                                        onClick = { onViewPlanChanges(planDiff) },
                                        testTag = "coach_view_changes_button",
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                                if (generatedPhoto != null) {
                                    Image(
                                        bitmap = generatedPhoto.asImageBitmap(),
                                        contentDescription = "AI generated educational photo",
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(14.dp))
                                    )
                                }
                                if (webImages.isNotEmpty()) {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        GlassBadge(text = "SEARCH PHOTOS • ${webImages.size}", accent = PeriwinkleIris)
                                        webImages.forEach { imageUrl ->
                                            AsyncImage(
                                                model = imageUrl,
                                                contentDescription = "Photo found from Google Search",
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(190.dp)
                                                    .clip(RoundedCornerShape(14.dp))
                                                    .background(Color.White.copy(alpha = 0.06f))
                                                    .border(1.dp, GlassRimMid, RoundedCornerShape(14.dp))
                                                    .clickable { zoomedImageUrl = imageUrl }
                                                    .testTag("coach_web_image")
                                            )
                                        }
                                    }
                                }
                                if (!note.isNullOrBlank()) {
                                    Text(
                                        text = note,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = SlateMuted
                                    )
                                }
                                if (sources.isNotEmpty()) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(Icons.Rounded.Public, contentDescription = null, tint = GlacierCyan, modifier = Modifier.size(14.dp))
                                        Text("Sources:", style = MaterialTheme.typography.labelSmall, color = GlacierCyan)
                                    }
                                    sources.forEach { src ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(Color.White.copy(alpha = 0.07f))
                                                .clickable { runCatching { uriHandler.openUri(src.url) } }
                                                .padding(horizontal = 10.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Icon(Icons.Rounded.OpenInNew, contentDescription = null, tint = GlacierCyan, modifier = Modifier.size(14.dp))
                                            Text(
                                                text = src.title,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = IceWhite,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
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
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), color = GlacierCyan, strokeWidth = 2.dp)
                                Text(
                                    text = if (state.coachWebSearchEnabled) "Searching & thinking..." else "Thinking through your plan...",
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

            // Coach diagram generation status
            when (val imgState = state.coachImageGenState) {
                VisualPhotoState.Loading -> {
                    item {
                        LiquidGlassCard(cornerRadius = 20.dp, accentTint = GlacierCyan) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), color = GlacierCyan, strokeWidth = 2.dp)
                                Text("Generating study diagram photo (30–60s)...", style = MaterialTheme.typography.bodyMedium, color = MistSecondary)
                            }
                        }
                    }
                }
                is VisualPhotoState.Error -> {
                    item {
                        LiquidGlassCard(cornerRadius = 20.dp, accentTint = CoralRose) {
                            Text(
                                text = imgState.message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = CoralRose,
                                modifier = Modifier.padding(14.dp)
                            )
                        }
                    }
                }
                else -> Unit
            }
        }

            // Pinned Multimodal Input Bar sitting cleanly ABOVE the floating bottom toolbar (or right above keyboard)
            val density = LocalDensity.current
            val isKeyboardOpen = WindowInsets.ime.getBottom(density) > 0
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (isKeyboardOpen) {
                            Modifier.imePadding().padding(bottom = 8.dp)
                        } else {
                            Modifier.windowInsetsPadding(WindowInsets.navigationBars).padding(bottom = 94.dp)
                        }
                    )
                    .padding(start = 14.dp, end = 14.dp, top = 6.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                state.coachPendingPdf?.let { pdf ->
                    LiquidGlassCard(cornerRadius = 18.dp, accentTint = GlacierCyan) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(GlacierCyan.copy(alpha = 0.2f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, tint = GlacierCyan, modifier = Modifier.size(22.dp))
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                GlassBadge(text = "PDF ATTACHED", accent = GlacierCyan)
                                Text(
                                    text = "${pdf.fileName} • ${com.example.data.pdf.PdfHelper.formatFileSize(pdf.fileSizeBytes)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = IceWhite,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(onClick = onClearPendingPdf) {
                                Icon(Icons.Rounded.Close, contentDescription = "Remove PDF", tint = MistSecondary)
                            }
                        }
                    }
                }

                state.coachPendingImage?.let { bmp ->
                    LiquidGlassCard(cornerRadius = 18.dp, accentTint = AuroraMint) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "Selected study photo",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(52.dp)
                                    .clip(RoundedCornerShape(12.dp))
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                GlassBadge(text = "PHOTO ATTACHED", accent = AuroraMint)
                                Text("Add a question or tap Send", style = MaterialTheme.typography.labelSmall, color = MistSecondary)
                            }
                            IconButton(onClick = onClearPendingPhoto) {
                                Icon(Icons.Rounded.Close, contentDescription = "Remove photo", tint = MistSecondary)
                            }
                        }
                    }
                }

                LiquidGlassCard(
                    elevated = true,
                    cornerRadius = 999.dp,
                    accentTint = GlacierCyan,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = { pdfPickerLauncher.launch(arrayOf("application/pdf")) },
                            modifier = Modifier.testTag("coach_attach_pdf_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AttachFile,
                                contentDescription = "Attach PDF file",
                                tint = AuroraMint
                            )
                        }

                        IconButton(
                            onClick = {
                                photoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            modifier = Modifier.testTag("coach_attach_photo_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AddPhotoAlternate,
                                contentDescription = "Attach study photo",
                                tint = GlacierCyan
                            )
                        }

                        IconButton(
                            onClick = {
                                val topic = inputText.ifBlank {
                                    state.tasks.firstOrNull { !it.isCompleted }?.title ?: "Key study concept"
                                }
                                onGenerateCoachPhoto(topic)
                                inputText = ""
                            },
                            enabled = state.coachImageGenState !is VisualPhotoState.Loading,
                            modifier = Modifier.testTag("coach_generate_photo_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Image,
                                contentDescription = "Ask coach to send diagram photo",
                                tint = PeriwinkleIris
                            )
                        }

                        OutlinedTextField(
                            value = inputText,
                            onValueChange = { inputText = it },
                            placeholder = {
                                Text(
                                    "Ask or search...",
                                    color = SlateMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(999.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = IceWhite,
                                unfocusedTextColor = IceWhite,
                                focusedBorderColor = Color.Transparent,
                                unfocusedBorderColor = Color.Transparent,
                                focusedContainerColor = Color.Transparent,
                                unfocusedContainerColor = Color.Transparent,
                                cursorColor = GlacierCyan
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("coach_input_field")
                        )

                        val isCoachBusy = state.coachReplyState is CoachReplyState.Loading ||
                            state.coachReplyState is CoachReplyState.Streaming
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(
                                    Brush.linearGradient(
                                        if (isCoachBusy) {
                                            listOf(GlacierCyan.copy(alpha = 0.45f), SkyPrism.copy(alpha = 0.45f))
                                        } else {
                                            listOf(GlacierCyan, SkyPrism)
                                        }
                                    )
                                )
                                .border(1.dp, Color.White.copy(alpha = if (isCoachBusy) 0.28f else 0.55f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            IconButton(
                                enabled = !isCoachBusy,
                                onClick = {
                                    if (inputText.isNotBlank() || state.coachPendingImage != null || state.coachPendingPdf != null) {
                                        onSendCoachMessage(inputText)
                                        inputText = ""
                                    }
                                },
                                modifier = Modifier.testTag("coach_send_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.Send,
                                    contentDescription = "Send question",
                                    tint = AbyssNight.copy(alpha = if (isCoachBusy) 0.5f else 1f),
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    zoomedImageUrl?.let { url ->
        Dialog(onDismissRequest = { zoomedImageUrl = null }) {
            LiquidGlassCard(elevated = true, cornerRadius = 22.dp, accentTint = PeriwinkleIris) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AsyncImage(
                        model = url,
                        contentDescription = "Enlarged search photo",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(340.dp)
                            .clip(RoundedCornerShape(16.dp))
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        LiquidGlassSecondaryButton(
                            text = "Open Source",
                            icon = Icons.Rounded.OpenInNew,
                            onClick = { runCatching { uriHandler.openUri(url) } }
                        )
                        IconButton(onClick = { zoomedImageUrl = null }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Close preview", tint = IceWhite)
                        }
                    }
                }
            }
        }
    }
}
