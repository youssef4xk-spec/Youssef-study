package com.example.data.ai

import android.graphics.Bitmap
import android.util.Log
import com.example.data.local.CoachMessageEntity
import com.example.data.local.DailyScheduleEngine
import com.example.data.local.StudyBookEntity
import com.example.data.local.StudyPlanMetaEntity
import com.example.data.local.StudyTaskEntity
import com.example.data.local.TeacherLesson
import com.example.data.pdf.SelectedPdfPayload
import com.example.ui.StudyLanguage
import com.example.ui.WebSourceLink
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.Tool
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import java.net.URLEncoder
import java.util.Calendar
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "StudyAiService"
private const val PRIMARY_TIMEOUT_MS = 45_000L
private const val FALLBACK_TIMEOUT_MS = 60_000L
private const val HEAVY_PDF_PRIMARY_TIMEOUT_MS = 90_000L
private const val HEAVY_PDF_FALLBACK_TIMEOUT_MS = 120_000L
private const val HEAVY_PDF_BYTES_THRESHOLD = 3L * 1024 * 1024
private const val HEAVY_PDF_PAGES_THRESHOLD = 60

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

data class GeneratedBookPlan(
    val yearTitle: String,
    val strategySummary: String,
    val targetHoursPerWeek: Int,
    val bookTitle: String,
    val subject: String,
    val bookSummary: String,
    val chapterCount: Int,
    val accentKey: String,
    val tasks: List<StudyTaskEntity>,
    val mergeNote: String
)

class StudyAiService {

    private val studyPlanSchema = Schema.obj(
        properties = mapOf(
            "yearTitle" to Schema.string(description = "Inspiring concise title for the full-year study plan"),
            "strategySummary" to Schema.string(description = "2 sentence overview of the pacing strategy across the year"),
            "targetHoursPerWeek" to Schema.integer(description = "Recommended weekly study hours across all books"),
            "bookTitle" to Schema.string(description = "Clean readable title of the uploaded PDF textbook"),
            "subject" to Schema.string(description = "Academic subject name, e.g. Physics, Calculus, History"),
            "bookSummary" to Schema.string(description = "Concise 2 sentence summary of what this PDF covers"),
            "chapterCount" to Schema.integer(description = "Estimated number of chapters or units found in the book"),
            "accentKey" to Schema.enumeration(
                values = listOf("cyan", "indigo", "mint", "iris", "amber", "rose"),
                description = "Distinct color accent for this book"
            ),
            "mergeNote" to Schema.string(description = "1 sentence describing how this book fits into the year schedule"),
            "tasks" to Schema.array(
                description = "18 to 28 well-spaced study sessions spanning the full academic year",
                items = Schema.obj(
                    properties = mapOf(
                        "title" to Schema.string(description = "Actionable short session title"),
                        "chapterName" to Schema.string(description = "Chapter or unit name from the book"),
                        "description" to Schema.string(description = "Concrete learning objective and study method"),
                        "term" to Schema.enumeration(
                            values = listOf("TERM_1", "TERM_2", "TERM_3", "TERM_4", "REVIEW"),
                            description = "Academic term placement"
                        ),
                        "weekNumber" to Schema.integer(description = "Week number within the full study year (1 to totalWeeks)"),
                        "estimatedMinutes" to Schema.integer(description = "Session duration between 30 and 120 minutes"),
                        "taskType" to Schema.enumeration(
                            values = listOf("LEARN", "PRACTICE", "REVIEW", "MILESTONE"),
                            description = "Kind of study session"
                        ),
                        "priority" to Schema.enumeration(
                            values = listOf("CORE", "HIGH", "REVIEW"),
                            description = "Priority level"
                        ),
                        "teacherCovered" to Schema.boolean(
                            description = "True ONLY for early sessions covering topics the student explicitly said their teacher already finished."
                        )
                    )
                )
            )
        )
    )

    private fun planConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = studyPlanSchema
        maxOutputTokens = 8192
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private fun textConfig(level: ThinkingLevel) = generationConfig {
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryPlanModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = planConfig(ThinkingLevel.LOW)
        )
    }

    private val fallbackPlanModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = planConfig(ThinkingLevel.MINIMAL)
        )
    }

    private val teacherScheduleSchema = Schema.obj(
        properties = mapOf(
            "lessons" to Schema.array(
                description = "Extracted recurring weekly teacher/tutor lessons",
                items = Schema.obj(
                    properties = mapOf(
                        "subject" to Schema.string(description = "Subject name"),
                        "teacherName" to Schema.string(description = "Teacher name if mentioned, else empty"),
                        "daysOfWeek" to Schema.array(
                            items = Schema.integer(),
                            description = "Days using Android Calendar numbering: 1=Sun, 2=Mon, 3=Tue, 4=Wed, 5=Thu, 6=Fri, 7=Sat"
                        ),
                        "startHour" to Schema.integer(description = "24-hour start hour 0..23"),
                        "startMinute" to Schema.integer(description = "Start minute 0..59"),
                        "durationMinutes" to Schema.integer(description = "Duration in minutes (default 60)"),
                        "reminderMinutesBefore" to Schema.integer(description = "Reminder minutes before start (default 20)")
                    )
                )
            )
        )
    )

    private val primaryCoachModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = textConfig(ThinkingLevel.LOW)
        )
    }

    private val fallbackCoachModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = textConfig(ThinkingLevel.MINIMAL)
        )
    }

    private val webSearchCoachModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = textConfig(ThinkingLevel.LOW),
            tools = listOf(Tool.googleSearch())
        )
    }

    private val fallbackWebSearchCoachModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = textConfig(ThinkingLevel.MINIMAL),
            tools = listOf(Tool.googleSearch())
        )
    }

    private val teacherScheduleParserModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = teacherScheduleSchema
                maxOutputTokens = 2048
                thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.MINIMAL }
            }
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        primaryTimeoutMs: Long = PRIMARY_TIMEOUT_MS,
        fallbackTimeoutMs: Long = FALLBACK_TIMEOUT_MS,
        onFallback: (() -> Unit)? = null,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(primaryTimeoutMs) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${primaryTimeoutMs}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        onFallback?.invoke()
        return withTimeout(fallbackTimeoutMs) { block(fallback) }
    }

    suspend fun generateOrMergePlan(
        pdfs: List<SelectedPdfPayload>,
        subjectHint: String,
        goalNote: String,
        totalWeeks: Int,
        dailyStudyMinutes: Int,
        numberOfTerms: Int = 3,
        assignedTerm: String = "ALL",
        teacherCoveredTopics: String = "",
        language: StudyLanguage,
        existingMeta: StudyPlanMetaEntity?,
        existingBooks: List<StudyBookEntity>,
        existingTasks: List<StudyTaskEntity>,
        teacherLessons: List<TeacherLesson> = emptyList(),
        studentProfileContext: String = "",
        onProgressText: (String) -> Unit
    ): GeneratedBookPlan {
        require(pdfs.isNotEmpty()) { "At least one PDF is required." }
        val isMultiPdf = pdfs.size > 1
        val isMerge = existingBooks.isNotEmpty()
        val safeTotalWeeks = totalWeeks.coerceIn(12, 52)
        val safeTerms = numberOfTerms.coerceIn(1, 4)
        val safeAssignedTerm = assignedTerm.trim().uppercase().takeIf { it in setOf("TERM_1", "TERM_2", "TERM_3", "TERM_4") } ?: "ALL"
        val safeTeacherCovered = teacherCoveredTopics.trim()
        val safeDailyMinutes = dailyStudyMinutes.coerceIn(30, 600)
        val derivedHoursPerWeek = ((safeDailyMinutes * 7) / 60).coerceIn(1, 60)
        val dailyHoursLabel = com.example.data.local.formatHoursPerDayLabel(safeDailyMinutes)
        val ranges = com.example.data.local.termWeekRanges(safeTotalWeeks, safeTerms)
        val termScheduleText = ranges.joinToString("\n") { (key, start, end) ->
            "              * $key: weeks $start to $end" + if (key == "REVIEW") " (spaced repetition, mock exams, consolidation)" else ""
        }
        val assignedRange = if (safeAssignedTerm != "ALL") {
            com.example.data.local.weekRangeForTerm(safeAssignedTerm, safeTotalWeeks, safeTerms)
        } else {
            1 to safeTotalWeeks
        }
        val totalPages = pdfs.sumOf { it.pageCount }

        val existingContext = if (isMerge) {
            val booksList = existingBooks.joinToString("\n") {
                "- \"${it.title}\" (${it.subject}, ${it.chapterCount} chapters, accent=${it.accentKey})"
            }
            val loadByTerm = existingTasks.groupingBy { it.term }.eachCount()
            val busierWeeks = existingTasks.groupingBy { it.weekNumber }
                .eachCount()
                .entries
                .sortedByDescending { it.value }
                .take(8)
                .joinToString { "W${it.key}(${it.value})" }
            """
            MODE: MERGE NEW ${if (isMultiPdf) "MULTI-PDF SUBJECT PACK (${pdfs.size} files)" else "BOOK"} INTO EXISTING FULL-YEAR PLAN.
            Current plan title: "${existingMeta?.yearTitle ?: "My Study Year"}"
            Existing books already in plan (do NOT duplicate or remove them):
            $booksList
            Existing term session counts: $loadByTerm
            Currently busiest weeks: ${busierWeeks.ifBlank { "None" }}
            If the optional subject hint matches an existing subject, reuse that exact subject name and complement existing topics smoothly.
            Otherwise pick an accentKey not heavily used by existing books if possible.
            Blend the NEW ${if (isMultiPdf) "PDFs' chapters and exercises" else "book's chapters"} smoothly across all $safeTotalWeeks weeks while respecting existing workload.
            Keep the yearTitle cohesive with ALL subjects combined.
            """.trimIndent()
        } else {
            """
            MODE: CREATE NEW FULL-YEAR STUDY PLAN.
            This is the student's first ${if (isMultiPdf) "subject bundle (${pdfs.size} PDFs for the same subject)" else "textbook PDF"}. Build a motivating, balanced full-year schedule covering all $safeTotalWeeks weeks.
            """.trimIndent()
        }

        val filesManifest = pdfs.mapIndexed { index, payload ->
            val pagesLabel = if (payload.pageCount > 0) "${payload.pageCount} pages" else "unknown pages"
            "  ${index + 1}. ${payload.fileName} ($pagesLabel)"
        }.joinToString("\n")

        val multiPdfRule = if (isMultiPdf) {
            """
            IMPORTANT MULTI-PDF RULE:
            All ${pdfs.size} attached PDFs belong to the SAME academic subject.
            Combine them into ONE unified, well-ordered study roadmap for this subject (do not create duplicate sessions for the same topic across files; pair textbook explanations with workbook/assessment practice sessions where appropriate, and mention the relevant volume/file in chapterName when helpful).
            """.trimIndent()
        } else {
            ""
        }

        val sessionRange = if (isMultiPdf) "22 to 32" else "20 to 26"

        val promptInstructions = """
            You are an expert academic strategist inside the "Full Mark" app.
            Analyze ${if (isMultiPdf) "ALL ${pdfs.size} attached PDF files for the same subject" else "the attached textbook PDF"} carefully (table of contents, units, chapters, key topics, exercises, assessments).
            $existingContext
            $multiPdfRule

            Student's fixed weekly teacher/tutor lessons (schedule self-study around these):
            ${DailyScheduleEngine.formatTeacherLessonsForPrompt(teacherLessons)}
            ${if (studentProfileContext.isNotBlank()) "Student profile & daily routine:\n            $studentProfileContext\n" else ""}
            Student preferences:
            - Uploaded file(s) (${pdfs.size} total):
            $filesManifest
            - Combined page count: ${if (totalPages > 0) "$totalPages pages" else "Unknown"}
            - Optional subject hint: ${subjectHint.ifBlank { "Infer from PDFs" }}
            - Optional focus goal: ${goalNote.ifBlank { "Master the full subject comfortably before final exams" }}
            - Academic year length: $safeTotalWeeks weeks split across $safeTerms term(s) — ALWAYS start the plan with TERM_1 (Week 1):
$termScheduleText
            ${if (safeAssignedTerm != "ALL") "- IMPORTANT TERM ASSIGNMENT: This PDF belongs strictly to $safeAssignedTerm (weeks ${assignedRange.first} to ${assignedRange.second}). Place ALL sessions from this PDF inside term=$safeAssignedTerm and weekNumber between ${assignedRange.first} and ${assignedRange.second}!\n" else ""}
            ${if (safeTeacherCovered.isNotBlank()) "- IMPORTANT TEACHER PROGRESS (START WITH FINISHED TOPICS FIRST): The student's teacher has ALREADY finished: \"$safeTeacherCovered\". Put those exact already-covered topics FIRST at the very beginning (starting from week ${assignedRange.first}, marked teacherCovered=true, taskType=REVIEW or quick catch-up PRACTICE), then continue seamlessly with the remaining unfinished chapters in order (teacherCovered=false)!\n" else ""}
            - Target daily study time: $dailyHoursLabel across all subjects (~$derivedHoursPerWeek hours/week). Keep individual task durations well-sized for the daily budget.
            - Language directive: ${languagePlanRule(language)}

            Generate $sessionRange high-value, concrete study sessions covering real chapters/topics across ${if (isMultiPdf) "all attached PDFs" else "the PDF"} in logical learning order, including LEARN, PRACTICE, REVIEW, and MILESTONE sessions.
            Make sure every weekNumber is strictly within ${assignedRange.first}..${assignedRange.second} and matches its assigned term.
            Keep titles sharp and scannable (4 to 7 words).
        """.trimIndent()

        val validPdfs = pdfs.filter { it.pdfBytes != null && it.pdfBytes.isNotEmpty() }
        if (validPdfs.isEmpty()) {
            throw IllegalStateException("No readable PDF data was attached. Please re-select your PDF file(s).")
        }

        val requestContent: Content = content {
            validPdfs.forEachIndexed { index, payload ->
                val bytes = payload.pdfBytes ?: return@forEachIndexed
                text("Attached PDF ${index + 1} of ${validPdfs.size}: ${payload.fileName}")
                inlineData(bytes, "application/pdf")
            }
            text(promptInstructions)
        }

        val totalBytes = pdfs.sumOf { it.fileSizeBytes }
        val isHeavyBatch = isMultiPdf || totalBytes >= HEAVY_PDF_BYTES_THRESHOLD || totalPages >= HEAVY_PDF_PAGES_THRESHOLD
        val primaryTimeout = if (isHeavyBatch) HEAVY_PDF_PRIMARY_TIMEOUT_MS else PRIMARY_TIMEOUT_MS
        val fallbackTimeout = if (isHeavyBatch) HEAVY_PDF_FALLBACK_TIMEOUT_MS else FALLBACK_TIMEOUT_MS

        if (isHeavyBatch) {
            onProgressText(
                if (totalPages > 0) "Analyzing $totalPages pages (large PDFs can take 1–2 min)..."
                else "Analyzing large PDF textbook (may take 1–2 min)..."
            )
        }

        val jsonText = runWithFallback(
            primary = primaryPlanModel,
            fallback = fallbackPlanModel,
            primaryTimeoutMs = primaryTimeout,
            fallbackTimeoutMs = fallbackTimeout,
            onFallback = {
                onProgressText("Switching to faster AI model for large PDF...")
            }
        ) { model ->
            val buffer = StringBuilder()
            var receivedChars = 0
            model.generateContentStream(requestContent).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                    receivedChars += delta.length
                    if (receivedChars == delta.length) {
                        onProgressText(
                            when {
                                isMerge && isMultiPdf -> "Combining ${pdfs.size} PDFs into your year plan..."
                                isMerge -> "Balancing new chapters into your year plan..."
                                isMultiPdf -> "Combining ${pdfs.size} PDFs for this subject..."
                                else -> "Structuring Term 1–3 & exam review..."
                            }
                        )
                    }
                }
            }
            buffer.toString()
        }

        if (jsonText.isBlank()) {
            throw IllegalStateException("AI returned an empty study plan. Please try again.")
        }

        return parseGeneratedPlan(
            jsonString = jsonText,
            pdfs = pdfs,
            subjectHint = subjectHint,
            totalWeeks = safeTotalWeeks,
            fallbackHours = derivedHoursPerWeek,
            existingBooks = existingBooks,
            numberOfTerms = safeTerms,
            assignedTerm = safeAssignedTerm,
            teacherCoveredTopics = safeTeacherCovered
        )
    }

    private fun parseGeneratedPlan(
        jsonString: String,
        pdfs: List<SelectedPdfPayload>,
        subjectHint: String,
        totalWeeks: Int,
        fallbackHours: Int,
        existingBooks: List<StudyBookEntity>,
        numberOfTerms: Int = 3,
        assignedTerm: String = "ALL",
        teacherCoveredTopics: String = ""
    ): GeneratedBookPlan {
        val primaryPdf = pdfs.first()
        val combinedLabel = if (pdfs.size == 1) {
            primaryPdf.fileName
        } else {
            "${pdfs.size} PDFs: ${primaryPdf.fileName.removeSuffix(".pdf").removeSuffix(".PDF")}"
        }
        val json = JSONObject(jsonString)
        val paletteOrder = listOf("cyan", "indigo", "mint", "iris", "amber", "rose")
        val defaultAccent = paletteOrder[existingBooks.size % paletteOrder.size]

        val yearTitle = json.optString("yearTitle").ifBlank { "My Full-Year Study Plan" }
        val strategySummary = json.optString("strategySummary")
            .ifBlank { "Balanced progression across terms with spaced exam review." }
        val targetHours = json.optInt("targetHoursPerWeek", fallbackHours).coerceIn(2, 60)
        val bookTitle = json.optString("bookTitle")
            .ifBlank {
                if (pdfs.size > 1 && subjectHint.isNotBlank()) {
                    "$subjectHint (${pdfs.size} PDFs)"
                } else {
                    primaryPdf.fileName.removeSuffix(".pdf").removeSuffix(".PDF").replace('_', ' ')
                }
            }
        val subject = json.optString("subject").ifBlank { subjectHint.ifBlank { "General Studies" } }
        val bookSummary = json.optString("bookSummary")
            .ifBlank { "Structured full-year study roadmap derived from $combinedLabel." }
        val chapterCount = json.optInt("chapterCount", 10).coerceAtLeast(1)
        val accentKey = json.optString("accentKey").takeIf { it in paletteOrder } ?: defaultAccent
        val mergeNote = json.optString("mergeNote")
            .ifBlank { "Added $bookTitle across $totalWeeks weeks." }

        val tasksArray = json.optJSONArray("tasks")
            ?: throw IllegalStateException("AI response did not include study tasks.")

        val allowedTermKeys = com.example.data.local.termKeysForCount(numberOfTerms).toSet() + "REVIEW"
        val assignedBounds = if (assignedTerm != "ALL") {
            com.example.data.local.weekRangeForTerm(assignedTerm, totalWeeks, numberOfTerms)
        } else {
            1 to totalWeeks
        }
        val parsedTasks = mutableListOf<StudyTaskEntity>()
        for (i in 0 until tasksArray.length()) {
            val item = tasksArray.optJSONObject(i) ?: continue
            val rawWeek = item.optInt("weekNumber", ((i * (assignedBounds.second - assignedBounds.first + 1)) / tasksArray.length().coerceAtLeast(1)) + assignedBounds.first)
            val week = rawWeek.coerceIn(assignedBounds.first, assignedBounds.second)
            val rawTerm = item.optString("term").uppercase()
            val validTerm = when {
                assignedTerm != "ALL" -> assignedTerm
                rawTerm in allowedTermKeys -> rawTerm
                else -> com.example.data.local.inferTermForWeek(week, totalWeeks, numberOfTerms)
            }
            val rawType = item.optString("taskType")
            val validType = if (rawType in listOf("LEARN", "PRACTICE", "REVIEW", "MILESTONE")) rawType else "LEARN"
            val rawPriority = item.optString("priority")
            val validPriority = if (rawPriority in listOf("CORE", "HIGH", "REVIEW")) rawPriority else "CORE"
            val isCovered = item.optBoolean("teacherCovered", false) && teacherCoveredTopics.isNotBlank()

            parsedTasks.add(
                StudyTaskEntity(
                    bookId = 0L,
                    bookTitle = bookTitle,
                    subject = subject,
                    accentKey = accentKey,
                    title = item.optString("title").ifBlank { "Study Session ${i + 1}" },
                    chapterName = item.optString("chapterName").ifBlank { "Unit ${i + 1}" },
                    description = item.optString("description").ifBlank { "Review concepts and summarize key takeaways." },
                    term = validTerm,
                    weekNumber = week,
                    estimatedMinutes = item.optInt("estimatedMinutes", 60).coerceIn(20, 180),
                    taskType = validType,
                    priority = validPriority,
                    teacherCovered = isCovered
                )
            )
        }

        if (parsedTasks.isEmpty()) {
            throw IllegalStateException("No study sessions could be extracted from the PDF.")
        }

        // Always start with teacher-covered topics first, then chronological week order starting from Term 1
        val orderedTasks = parsedTasks.sortedWith(
            compareByDescending<StudyTaskEntity> { it.teacherCovered }.thenBy { it.weekNumber }
        )

        return GeneratedBookPlan(
            yearTitle = yearTitle,
            strategySummary = strategySummary,
            targetHoursPerWeek = targetHours,
            bookTitle = bookTitle,
            subject = subject,
            bookSummary = bookSummary,
            chapterCount = chapterCount,
            accentKey = accentKey,
            tasks = orderedTasks,
            mergeNote = mergeNote
        )
    }

    private fun languagePlanRule(language: StudyLanguage): String = when (language) {
        StudyLanguage.ARABIC -> "Write yearTitle, strategySummary, bookTitle, subject, bookSummary, mergeNote, and every task title/chapterName/description in clear Modern Standard Arabic (العربية الفصحى المبسطة). Keep enum fields (term, taskType, priority, accentKey) in English."
        StudyLanguage.ENGLISH -> "Write all text fields in clear English."
        StudyLanguage.AUTO -> "Match the primary language of the attached PDF (if it is an Arabic textbook or Arabic matter, write all text fields in clear Modern Standard Arabic; otherwise write in English). Keep enum fields in English."
    }

    private fun languageTutorRule(language: StudyLanguage): String = when (language) {
        StudyLanguage.ARABIC -> "Respond completely in clear, easy-to-understand Modern Standard Arabic (العربية الفصحى المبسطة)."
        StudyLanguage.ENGLISH -> "Respond completely in clear English."
        StudyLanguage.AUTO -> "Respond in the same language as the subject/book or student question (use clear Modern Standard Arabic for Arabic subjects or Arabic questions, and English otherwise)."
    }

    suspend fun explainTaskStream(
        task: StudyTaskEntity,
        language: StudyLanguage,
        onChunk: (String) -> Unit
    ): String {
        val prompt = """
            You are a clear, encouraging tutor inside "Full Mark".
            ${languageTutorRule(language)}
            Prepare a compact, practical study guide for this scheduled session:
            - Book: ${task.bookTitle} (${task.subject})
            - Chapter / Unit: ${task.chapterName}
            - Session: ${task.title}
            - Goal: ${task.description}
            - Time budget: ${task.estimatedMinutes} minutes

            Format cleanly with short plain-text headings (translated to Arabic if replying in Arabic):
            1. Core Concepts / المفاهيم الأساسية (3–4 bullet points, crystal clear)
            2. Simple Explanation / شرح مبسّط (with a helpful example)
            3. Step-by-Step Study Plan / خطة المذاكرة (${task.estimatedMinutes} min)
            4. Quick Recap / ملخص سريع
            Avoid markdown asterisks bloat; keep it clean and easy to read on a phone.
        """.trimIndent()

        return runWithFallback(
            primary = primaryCoachModel,
            fallback = fallbackCoachModel
        ) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                    onChunk(buffer.toString())
                }
            }
            buffer.toString()
        }
    }

    suspend fun generateTaskQuizStream(
        task: StudyTaskEntity,
        language: StudyLanguage,
        onChunk: (String) -> Unit
    ): String {
        val prompt = """
            You are an expert exam writer inside "Full Mark".
            ${languageTutorRule(language)}
            Create a focused 5-question practice quiz to help the student get full marks on this topic:
            - Book: ${task.bookTitle} (${task.subject})
            - Chapter / Unit: ${task.chapterName}
            - Session: ${task.title}
            - Focus Goal: ${task.description}

            Structure cleanly (use Arabic labels if replying in Arabic):
            - Questions 1 to 3: Multiple Choice (A, B, C, D or أ، ب، ج، د)
            - Question 4: True / False with brief justification
            - Question 5: Short Exam Question (full-mark style)
            - At the bottom add a clearly separated Answer Key / نموذج الإجابة with short explanations for each question.
            Avoid markdown asterisks bloat; keep spacing neat and easy to read on mobile.
        """.trimIndent()

        return runWithFallback(
            primary = primaryCoachModel,
            fallback = fallbackCoachModel
        ) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                    onChunk(buffer.toString())
                }
            }
            buffer.toString()
        }
    }

    suspend fun parseTeacherScheduleFromText(
        rawScheduleText: String,
        language: StudyLanguage
    ): List<TeacherLesson> {
        val prompt = """
            Extract all recurring weekly teacher/tutor lessons from the student's text below (it may be Arabic or English).
            Use Android Calendar day numbers: 1=Sunday, 2=Monday, 3=Tuesday, 4=Wednesday, 5=Thursday, 6=Friday, 7=Saturday.
            Convert Arabic day names accurately:
            الأحد=1, الاثنين/الإثنين=2, الثلاثاء=3, الأربعاء=4, الخميس=5, الجمعة=6, السبت=7.
            Convert 12-hour times (like 5pm / 5 مساءً / 10 صباحاً) into 24-hour startHour (0..23) and startMinute (0..59).
            Default durationMinutes to 60 if not mentioned, and reminderMinutesBefore to 20.
            Language hint: ${language.label}

            Student schedule text:
            $rawScheduleText
        """.trimIndent()

        val jsonStr = withTimeout(45_000L) {
            teacherScheduleParserModel.generateContent(prompt).text.orEmpty()
        }
        if (jsonStr.isBlank()) throw IllegalStateException("AI could not read any lesson times from that text.")
        val arr = JSONObject(jsonStr).optJSONArray("lessons")
            ?: throw IllegalStateException("No teacher lessons found in that text.")

        return buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val daysArr = obj.optJSONArray("daysOfWeek") ?: continue
                val days = mutableSetOf<Int>()
                for (j in 0 until daysArr.length()) {
                    val d = daysArr.optInt(j, -1)
                    if (d in Calendar.SUNDAY..Calendar.SATURDAY) days.add(d)
                }
                if (days.isEmpty()) continue
                add(
                    TeacherLesson(
                        subject = obj.optString("subject").ifBlank { "Lesson ${i + 1}" },
                        teacherName = obj.optString("teacherName"),
                        daysOfWeek = days,
                        startHour = obj.optInt("startHour", 17).coerceIn(0, 23),
                        startMinute = obj.optInt("startMinute", 0).coerceIn(0, 59),
                        durationMinutes = obj.optInt("durationMinutes", 60).coerceIn(15, 240),
                        reminderMinutesBefore = obj.optInt("reminderMinutesBefore", 20).coerceIn(0, 120)
                    )
                )
            }
        }
    }

    data class CoachChatResult(
        val text: String,
        val sources: List<WebSourceLink> = emptyList(),
        val imageUrls: List<String> = emptyList(),
        val note: String? = null
    )

    suspend fun chatCoachWithExtras(
        userMessage: String,
        attachedImage: Bitmap?,
        attachedPdf: SelectedPdfPayload? = null,
        useGoogleSearch: Boolean,
        language: StudyLanguage,
        books: List<StudyBookEntity>,
        tasks: List<StudyTaskEntity>,
        teacherLessons: List<TeacherLesson>,
        recentMessages: List<CoachMessageEntity>,
        canEditPlan: Boolean = true,
        studentProfileContext: String = "",
        onChunk: (String) -> Unit
    ): CoachChatResult {
        val completed = tasks.count { it.isCompleted }
        val total = tasks.size
        val bookSummary = if (books.isEmpty()) {
            "No books uploaded yet."
        } else {
            books.joinToString("\n") {
                val teacherNote = if (it.teacherCoveredTopics.isNotBlank()) {
                    " | Already finished by teacher: ${it.teacherCoveredTopics}"
                } else ""
                "- ${it.title} (${it.subject}): ${it.summary}$teacherNote"
            }
        }
        val nextUp = tasks.filter { !it.isCompleted }.take(5)
            .joinToString("\n") {
                val badge = if (it.teacherCovered) " [Teacher Done]" else ""
                "- W${it.weekNumber}: ${it.title} [${it.bookTitle}]$badge"
            }
            .ifBlank { "All scheduled tasks complete!" }
        val lessonsText = DailyScheduleEngine.formatTeacherLessonsForPrompt(teacherLessons)
        val editPermissionNote = if (canEditPlan) {
            "CRITICAL: No database edits were executed on this chat turn. NEVER claim or imply that you already edited, added, moved, renamed, completed, or deleted any task or updated the plan! If the student wants to change their study plan, ask them to write a clear edit command with the exact task/subject and week (for example: 'Move [task title] to week 5' or 'Add a 45m Math review in week 2') so the app's Plan Editor can apply it directly."
        } else {
            "Plan editing permission: OFF. NEVER claim you edited the plan; if the student asks to modify tasks or weeks, politely remind them to turn on 'Can Edit Plan' above the chat."
        }

        val history = mutableListOf<Content>()
        history.add(
            content("user") {
                text(
                    """
                    System context for Full Mark AI Coach:
                    ${languageTutorRule(language)}
                    You support Arabic and English seamlessly, including explanations, quizzes, photo problem-solving, and Google Search when enabled.
                    $editPermissionNote
                    ${if (studentProfileContext.isNotBlank()) "Student profile & daily routine:\n                    $studentProfileContext" else ""}
                    Uploaded books:
                    $bookSummary
                    Teacher lessons schedule:
                    $lessonsText
                    Progress: $completed / $total sessions completed.
                    Next upcoming sessions:
                    $nextUp
                    Reply concisely, warmly, and practically as a personal academic coach.
                    """.trimIndent()
                )
            }
        )
        history.add(
            content("model") {
                text("Got it! I have your Full Mark books, teacher lesson times, and schedule ready.")
            }
        )

        normalizeCoachHistory(recentMessages).forEach { (role, text) ->
            history.add(content(role) { text(text) })
        }

        val outgoingContent: Content = content("user") {
            if (attachedImage != null) {
                image(attachedImage)
            }
            if (attachedPdf?.pdfBytes != null && attachedPdf.pdfBytes.isNotEmpty()) {
                text("Attached PDF file for reference: ${attachedPdf.fileName}")
                inlineData(attachedPdf.pdfBytes, "application/pdf")
            }
            text(
                userMessage.ifBlank {
                    when {
                        attachedPdf != null && language == StudyLanguage.ARABIC -> "لخّص هذا الملف واشرح أهم النقاط فيه"
                        attachedPdf != null -> "Please summarize this attached PDF and explain the most important points."
                        language == StudyLanguage.ARABIC -> "اشرح لي هذه الصورة خطوة بخطوة"
                        else -> "Please explain this study photo step by step."
                    }
                }
            )
        }

        // Try Google Search Grounding first when enabled (primary, then fallback model)
        if (useGoogleSearch) {
            var lastSearchError: Exception? = null
            for (searchModel in listOf(webSearchCoachModel, fallbackWebSearchCoachModel)) {
                try {
                    val response = withTimeout(45_000L) {
                        val chat = searchModel.startChat(history = history)
                        chat.sendMessage(outgoingContent)
                    }
                    val replyText = response.text.orEmpty()
                    val sources = response.candidates.firstOrNull()
                        ?.groundingMetadata
                        ?.groundingChunks
                        ?.mapNotNull { chunk ->
                            val web = chunk.web ?: return@mapNotNull null
                            val uri = web.uri?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                            WebSourceLink(
                                title = web.title?.takeIf { it.isNotBlank() } ?: uri,
                                url = uri
                            )
                        }
                        ?.distinctBy { it.url }
                        ?.take(5)
                        .orEmpty()

                    if (replyText.isNotBlank()) {
                        onChunk(replyText)
                        val visibleImages = runCatching {
                            CoachImageHelper.resolveVisibleImages(replyText, sources)
                        }.getOrDefault(emptyList())
                        val finalSources = sources.ifEmpty { buildGoogleSearchFallbackLinks(userMessage, language) }
                        return CoachChatResult(
                            text = replyText,
                            sources = finalSources,
                            imageUrls = visibleImages
                        )
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    val msg = e.message.orEmpty().lowercase()
                    if ("app check" in msg || "appcheck" in msg) throw e
                    lastSearchError = e
                    Log.w(TAG, "Google Search grounding model attempt failed", e)
                }
            }

            if (lastSearchError != null) {
                val quickLinks = buildGoogleSearchFallbackLinks(userMessage, language)
                val fallbackNote = if (language == StudyLanguage.ARABIC) {
                    "البحث المباشر داخل المحادثة يحتاج باقة Firebase Blaze — استخدم روابط جوجل بالأسفل:"
                } else {
                    "In-chat Google grounding needs Firebase Blaze — tap below to open Google directly:"
                }
                val text = runWithFallback(primaryCoachModel, fallbackCoachModel) { model ->
                    val chat = model.startChat(history = history)
                    val buffer = StringBuilder()
                    chat.sendMessageStream(outgoingContent).collect { chunk ->
                        val delta = chunk.text
                        if (!delta.isNullOrEmpty()) {
                            buffer.append(delta)
                            onChunk(buffer.toString())
                        }
                    }
                    buffer.toString()
                }
                return CoachChatResult(text = text, sources = quickLinks, note = fallbackNote)
            }
        }

        val text = runWithFallback(primaryCoachModel, fallbackCoachModel) { model ->
            val chat = model.startChat(history = history)
            val buffer = StringBuilder()
            chat.sendMessageStream(outgoingContent).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                    onChunk(buffer.toString())
                }
            }
            buffer.toString()
        }
        val directImages = CoachImageHelper.extractDirectImageUrlsFromText(text)
        return CoachChatResult(text = text, imageUrls = directImages)
    }

    private fun buildGoogleSearchFallbackLinks(
        rawQuery: String,
        language: StudyLanguage
    ): List<WebSourceLink> {
        val trimmed = rawQuery.trim()
        if (trimmed.isEmpty()) return emptyList()
        val encoded = runCatching { URLEncoder.encode(trimmed, "UTF-8") }.getOrNull() ?: return emptyList()
        val webLabel = if (language == StudyLanguage.ARABIC) "بحث جوجل: $trimmed" else "Google Search: $trimmed"
        val imgLabel = if (language == StudyLanguage.ARABIC) "صور جوجل: $trimmed" else "Google Images: $trimmed"
        return listOf(
            WebSourceLink(title = webLabel, url = "https://www.google.com/search?q=$encoded"),
            WebSourceLink(title = imgLabel, url = "https://www.google.com/search?tbm=isch&q=$encoded")
        )
    }

    companion object {
        /**
         * Ensures chat history strictly alternates user -> model turns and ends on a model turn
         * before sending the next user message, avoiding Gemini API turn-order rejections.
         */
        internal fun normalizeCoachHistory(
            messages: List<CoachMessageEntity>,
            maxTurns: Int = 8
        ): List<Pair<String, String>> {
            val cleaned = mutableListOf<Pair<String, String>>()
            for (msg in messages.takeLast(maxTurns * 2)) {
                val role = if (msg.role == "model") "model" else "user"
                val text = msg.content.trim()
                if (text.isEmpty()) continue
                if (cleaned.isEmpty()) {
                    if (role == "user") {
                        cleaned.add(role to text)
                    }
                    continue
                }
                val last = cleaned.last()
                if (last.first == role) {
                    cleaned[cleaned.lastIndex] = role to "${last.second}\n$text"
                } else {
                    cleaned.add(role to text)
                }
            }
            // Drop any dangling trailing user turn so the outgoing message never creates user -> user
            while (cleaned.isNotEmpty() && cleaned.last().first != "model") {
                cleaned.removeAt(cleaned.lastIndex)
            }
            return if (cleaned.size > maxTurns) {
                val sliced = cleaned.takeLast(maxTurns).toMutableList()
                while (sliced.isNotEmpty() && sliced.first().first != "user") {
                    sliced.removeAt(0)
                }
                sliced
            } else {
                cleaned
            }
        }
    }
}
