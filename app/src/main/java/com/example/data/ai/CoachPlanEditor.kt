package com.example.data.ai

import android.util.Log
import com.example.data.local.CoachMessageEntity
import com.example.data.local.StudyBookEntity
import com.example.data.local.StudyPlanMetaEntity
import com.example.data.local.StudyTaskEntity
import com.example.ui.StudyLanguage
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject

private const val PLAN_EDIT_TAG = "CoachPlanEditor"
private const val PLAN_EDIT_PRIMARY_TIMEOUT_MS = 30_000L
private const val PLAN_EDIT_FALLBACK_TIMEOUT_MS = 40_000L

enum class PlanEditAction {
    ADD_TASK,
    UPDATE_TASK,
    DELETE_TASK,
    MOVE_WEEK_TASKS,
    UPDATE_PLAN_META
}

data class PlanEditOperation(
    val action: PlanEditAction,
    val taskId: Long? = null,
    val bookId: Long? = null,
    val subject: String? = null,
    val title: String? = null,
    val chapterName: String? = null,
    val description: String? = null,
    val term: String? = null,
    val weekNumber: Int? = null,
    val estimatedMinutes: Int? = null,
    val taskType: String? = null,
    val priority: String? = null,
    val isCompleted: Boolean? = null,
    val fromWeek: Int? = null,
    val toWeek: Int? = null,
    val yearTitle: String? = null,
    val strategySummary: String? = null,
    val totalWeeks: Int? = null,
    val targetHoursPerWeek: Int? = null,
    val dailyStudyMinutes: Int? = null
)

data class PlanEditDecision(
    val isPlanEditRequest: Boolean,
    val replyMessage: String,
    val operations: List<PlanEditOperation>
)

enum class PlanDiffKind {
    ADDED,
    UPDATED,
    REMOVED,
    META,
    DAILY_GOAL
}

data class PlanFieldDiff(
    val label: String,
    val before: String,
    val after: String
)

data class PlanEditDiffEntry(
    val kind: PlanDiffKind,
    val title: String,
    val subtitle: String = "",
    val fieldChanges: List<PlanFieldDiff> = emptyList()
)

data class PlanEditDiff(
    val summary: String,
    val entries: List<PlanEditDiffEntry>
) {
    val addedCount: Int get() = entries.count { it.kind == PlanDiffKind.ADDED }
    val updatedCount: Int get() = entries.count { it.kind == PlanDiffKind.UPDATED || it.kind == PlanDiffKind.META || it.kind == PlanDiffKind.DAILY_GOAL }
    val removedCount: Int get() = entries.count { it.kind == PlanDiffKind.REMOVED }

    fun toJson(): String {
        val root = JSONObject()
        root.put("summary", summary)
        val arr = JSONArray()
        entries.take(60).forEach { e ->
            val obj = JSONObject()
            obj.put("kind", e.kind.name)
            obj.put("title", e.title.take(140))
            obj.put("subtitle", e.subtitle.take(180))
            val fields = JSONArray()
            e.fieldChanges.take(12).forEach { f ->
                fields.put(
                    JSONObject().apply {
                        put("label", f.label.take(40))
                        put("before", f.before.take(120))
                        put("after", f.after.take(120))
                    }
                )
            }
            obj.put("fields", fields)
            arr.put(obj)
        }
        root.put("entries", arr)
        return root.toString()
    }

    companion object {
        fun fromJson(raw: String?): PlanEditDiff? {
            val clean = raw?.trim().orEmpty()
            if (clean.isEmpty()) return null
            return runCatching {
                val root = JSONObject(clean)
                val summary = root.optString("summary", "")
                val arr = root.optJSONArray("entries") ?: return@runCatching null
                val list = mutableListOf<PlanEditDiffEntry>()
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val kind = PlanDiffKind.entries.firstOrNull { it.name == o.optString("kind") }
                        ?: PlanDiffKind.UPDATED
                    val fieldsArr = o.optJSONArray("fields")
                    val fieldList = mutableListOf<PlanFieldDiff>()
                    if (fieldsArr != null) {
                        for (j in 0 until fieldsArr.length()) {
                            val fo = fieldsArr.optJSONObject(j) ?: continue
                            fieldList.add(
                                PlanFieldDiff(
                                    label = fo.optString("label"),
                                    before = fo.optString("before"),
                                    after = fo.optString("after")
                                )
                            )
                        }
                    }
                    list.add(
                        PlanEditDiffEntry(
                            kind = kind,
                            title = o.optString("title"),
                            subtitle = o.optString("subtitle"),
                            fieldChanges = fieldList
                        )
                    )
                }
                if (list.isEmpty()) null else PlanEditDiff(summary = summary, entries = list)
            }.getOrNull()
        }
    }
}

data class AppliedPlanEditPlan(
    val updatedMeta: StudyPlanMetaEntity?,
    val updatedDailyStudyMinutes: Int?,
    val tasksToInsert: List<StudyTaskEntity>,
    val tasksToUpdate: List<StudyTaskEntity>,
    val taskIdsToDelete: List<Long>,
    val changeSummaries: List<String>,
    val diff: PlanEditDiff = PlanEditDiff("", emptyList())
)

/**
 * Interprets natural-language English/Arabic plan edit requests from AI Coach using
 * structured JSON output via Firebase AI Logic (gemini-4-hydrogen -> gemini-3.5-flash-lite),
 * then validates and clamps every operation deterministically before writing to Room.
 */
class CoachPlanEditor {

    private val planEditSchema = Schema.obj(
        properties = mapOf(
            "isPlanEditRequest" to Schema.boolean(
                description = "True ONLY if the user wants to add, edit, move, reschedule, rename, delete, complete, uncomplete tasks, or update plan goals/weeks/hours/daily study time. False for questions, explanations, quizzes, or general chat."
            ),
            "replyMessage" to Schema.string(
                description = "Friendly concise response in the user's language (Arabic or English) describing the exact edits to apply, or asking for clarification if ambiguous."
            ),
            "operations" to Schema.array(
                description = "Ordered list of atomic plan changes to apply. Empty if isPlanEditRequest is false or clarification is needed.",
                items = Schema.obj(
                    properties = mapOf(
                        "action" to Schema.enumeration(
                            values = listOf("ADD_TASK", "UPDATE_TASK", "DELETE_TASK", "MOVE_WEEK_TASKS", "UPDATE_PLAN_META"),
                            description = "Type of edit operation"
                        ),
                        "taskId" to Schema.integer(description = "Exact existing task id for UPDATE_TASK or DELETE_TASK (0 if unused)"),
                        "bookId" to Schema.integer(description = "Exact existing book id for ADD_TASK (0 to auto-match by subject)"),
                        "subject" to Schema.string(description = "Subject name filter for MOVE_WEEK_TASKS or auto-matching ADD_TASK"),
                        "title" to Schema.string(description = "Task title for ADD_TASK, target title hint or new title for UPDATE_TASK"),
                        "chapterName" to Schema.string(description = "Chapter or unit name"),
                        "description" to Schema.string(description = "Concrete session description"),
                        "term" to Schema.string(description = "One of TERM_1, TERM_2, TERM_3, TERM_4, REVIEW, or empty if unchanged"),
                        "weekNumber" to Schema.integer(description = "Target week number 1..totalWeeks (0 if unchanged)"),
                        "estimatedMinutes" to Schema.integer(description = "Duration in minutes 15..240 (0 if unchanged)"),
                        "taskType" to Schema.string(description = "One of LEARN, PRACTICE, REVIEW, MILESTONE, or empty if unchanged"),
                        "priority" to Schema.string(description = "One of CORE, HIGH, REVIEW, or empty if unchanged"),
                        "completionStatus" to Schema.enumeration(
                            values = listOf("UNCHANGED", "COMPLETED", "INCOMPLETE"),
                            description = "Set COMPLETED or INCOMPLETE only when explicitly marking a task done or undone; otherwise UNCHANGED."
                        ),
                        "fromWeek" to Schema.integer(description = "Source week number for MOVE_WEEK_TASKS (0 if unused)"),
                        "toWeek" to Schema.integer(description = "Destination week number for MOVE_WEEK_TASKS (0 if unused)"),
                        "yearTitle" to Schema.string(description = "New year plan title for UPDATE_PLAN_META"),
                        "strategySummary" to Schema.string(description = "New strategy summary for UPDATE_PLAN_META"),
                        "totalWeeks" to Schema.integer(description = "New total weeks 4..104 for UPDATE_PLAN_META (0 if unchanged)"),
                        "targetHoursPerWeek" to Schema.integer(description = "New target weekly study hours 1..60 for UPDATE_PLAN_META (0 if unchanged)"),
                        "dailyStudyMinutes" to Schema.integer(description = "New daily study target in minutes 30..600 for UPDATE_PLAN_META (0 if unchanged)")
                    )
                )
            )
        )
    )

    private fun editorConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = planEditSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryEditorModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = editorConfig(ThinkingLevel.LOW)
        )
    }

    private val fallbackEditorModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = editorConfig(ThinkingLevel.MINIMAL)
        )
    }

    suspend fun analyzeEditRequest(
        userMessage: String,
        language: StudyLanguage,
        meta: StudyPlanMetaEntity?,
        books: List<StudyBookEntity>,
        tasks: List<StudyTaskEntity>,
        recentMessages: List<CoachMessageEntity>,
        studentProfileContext: String = ""
    ): PlanEditDecision {
        val metaText = if (meta != null) {
            "yearTitle=${meta.yearTitle}, totalWeeks=${meta.totalWeeks}, targetHoursPerWeek=${meta.targetHoursPerWeek}, strategy=${meta.strategySummary}"
        } else {
            "No plan metadata yet."
        }
        val booksText = if (books.isEmpty()) {
            "No books uploaded yet."
        } else {
            books.joinToString("\n") { "- bookId=${it.id} | ${it.title} | subject=${it.subject}" }
        }
        // Prioritize incomplete tasks first so large plans never hide upcoming editable sessions
        val orderedTasks = tasks.sortedWith(compareBy<StudyTaskEntity> { it.isCompleted }.thenBy { it.weekNumber }.thenBy { it.id })
        val tasksText = if (orderedTasks.isEmpty()) {
            "No tasks yet."
        } else {
            orderedTasks.take(200).joinToString("\n") { t ->
                "- taskId=${t.id} | bookId=${t.bookId} | ${t.subject} | W${t.weekNumber} (${t.term}) | ${t.estimatedMinutes}m | ${t.taskType} | ${t.priority} | done=${t.isCompleted} | title=\"${t.title}\""
            }
        }
        val recentText = recentMessages.takeLast(6)
            .joinToString("\n") { "${it.role}: ${it.content.take(240)}" }
            .ifBlank { "None" }

        val langRule = when (language) {
            StudyLanguage.ARABIC -> "Write replyMessage in clear, friendly Arabic."
            StudyLanguage.ENGLISH -> "Write replyMessage in clear, friendly English."
            StudyLanguage.AUTO -> "Write replyMessage in the SAME language as the user's message (Arabic if Arabic, English if English)."
        }

        val profileBlock = if (studentProfileContext.isNotBlank()) {
            "Student profile & daily schedule:\n$studentProfileContext"
        } else {
            ""
        }

        val prompt = """
            You are the Full Mark AI Study Plan Editor.
            Decide whether the student is asking to MODIFY their study plan (add/edit/rename/reschedule/move/delete/complete/uncomplete tasks, or update plan title/weeks/weekly hours/daily study minutes).

            If the user is ONLY asking a question (e.g. "what should I study today?", "explain week 3", "quiz me", "search Google"), set isPlanEditRequest=false and operations=[].
            If the user IS requesting a plan edit:
            - Set isPlanEditRequest=true.
            - Use EXACT taskId / bookId values from the lists below. Never invent IDs.
            - For UPDATE_TASK, only populate fields you want to change (leave numeric fields 0 and strings empty if unchanged).
            - For marking a task done or undone, set completionStatus="COMPLETED" or "INCOMPLETE"; otherwise "UNCHANGED".
            - For shifting an entire week (optionally for one subject), use MOVE_WEEK_TASKS with fromWeek and toWeek.
            - For changing daily study time (e.g. "study 3 hours daily"), use UPDATE_PLAN_META with dailyStudyMinutes=180 (and targetHoursPerWeek if appropriate).
            - Never claim in replyMessage that you already changed something if operations is empty.
            - If no books exist yet and the user wants to ADD_TASK, set operations=[] and politely tell them to upload a PDF first.
            - $langRule

            $profileBlock

            Current plan metadata:
            $metaText

            Uploaded books:
            $booksText

            Existing tasks (${tasks.size} total, showing up to 200):
            $tasksText

            Recent chat context:
            $recentText

            Student message:
            $userMessage
        """.trimIndent()

        val jsonText = runWithFailover(prompt)
        return parsePlanEditDecision(jsonText)
    }

    private suspend fun runWithFailover(prompt: String): String {
        return try {
            withTimeout(PLAN_EDIT_PRIMARY_TIMEOUT_MS) {
                val buffer = StringBuilder()
                primaryEditorModel.generateContentStream(prompt).collect { chunk ->
                    chunk.text?.let { buffer.append(it) }
                }
                buffer.toString()
            }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(PLAN_EDIT_TAG, "Primary plan editor timed out, falling back", e)
            runFallback(prompt)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || "appcheck" in msg) throw e
            if (e is QuotaExceededException || e is RequestTimeoutException || e is ServerException ||
                "429" in msg || "503" in msg || "504" in msg || "overload" in msg || "quota" in msg
            ) {
                Log.w(PLAN_EDIT_TAG, "Primary plan editor transient error, falling back", e)
                runFallback(prompt)
            } else {
                throw e
            }
        }
    }

    private suspend fun runFallback(prompt: String): String = withTimeout(PLAN_EDIT_FALLBACK_TIMEOUT_MS) {
        val buffer = StringBuilder()
        fallbackEditorModel.generateContentStream(prompt).collect { chunk ->
            chunk.text?.let { buffer.append(it) }
        }
        buffer.toString()
    }

    companion object {
        private val VALID_TERMS = setOf("TERM_1", "TERM_2", "TERM_3", "TERM_4", "REVIEW")
        private val VALID_TYPES = setOf("LEARN", "PRACTICE", "REVIEW", "MILESTONE")
        private val VALID_PRIORITIES = setOf("CORE", "HIGH", "REVIEW")

        private val ENGLISH_EDIT_REGEX = Regex(
            """\b(add|create|insert|put|schedule|move|shift|reschedule|delay|postpone|push|pull|bring|change|update|edit|modify|rename|delete|remove|drop|cancel|mark|complete|done|finish|unmark|incomplete|shorten|extend|longer|shorter|increase|decrease|adjust|reorganize|swap|set|reduce|cut|double|make|switch|replace|skip|clear)\b""",
            RegexOption.IGNORE_CASE
        )
        private val ENGLISH_PLAN_NOUN_REGEX = Regex(
            """\b(plan|task|tasks|session|sessions|week|weeks|term|schedule|study|studying|goal|hour|hours|hr|hrs|minute|minutes|mins|min|duration|deadline|chapter|revision|review|quiz|lesson|today|tomorrow|done|completed|daily|day|days|time|homework|it|that|this|next|last)\b""",
            RegexOption.IGNORE_CASE
        )
        private val ENGLISH_CONFIRM_REGEX = Regex(
            """^(yes|yep|yeah|sure|ok|okay|do it|apply|go ahead|confirm|please do|yes please)[\s!.?]*$""",
            RegexOption.IGNORE_CASE
        )
        private val ARABIC_EDIT_KEYWORDS = listOf(
            "اضف", "أضف", "ضيف", "ازود", "أزود", "زود", "قلل", "نقص", "احذف", "امسح", "شيل", "الغي", "ألغي",
            "عدل", "عدّل", "تعديل", "غير", "غيّر", "تغيير", "انقل", "نقل", "اجل", "أجل", "أجّل",
            "اخر", "أخر", "قدم", "قدّم", "خلي", "خلّي", "اجعل", "سمي", "سمّي", "عيد تسمية",
            "علم", "علّم", "خلصت", "انهيت", "أنهيت", "انجزت", "أنجزت", "غير مكتمل", "خطتي", "الخطة",
            "اعمل جلسة", "ضيف مهمة", "امسح مهمة", "حط", "بدل", "ظبط", "نظم", "رتب", "اختصر", "خفف",
            "ضاعف", "عايز", "ابغى", "أبغى", "محتاج اعدل", "نفذ", "تمام عدل", "النهاردة", "بكرة",
            "ساعات المذاكرة", "وقت المذاكرة", "مهمة", "جلسة", "الأسبوع", "الاسبوع"
        )
        private val ARABIC_CONFIRM_WORDS = listOf("تمام", "اه", "أه", "ايوة", "أيوه", "نعم", "نفذ", "موافق", "اوك", "أوك")

        /**
         * Lightweight bilingual pre-check so normal Q&A/explanations stream immediately with
         * zero extra latency while edit commands route cleanly through the structured plan editor.
         */
        internal fun looksLikePlanEditIntent(
            rawMessage: String,
            recentMessages: List<CoachMessageEntity> = emptyList()
        ): Boolean {
            val trimmed = rawMessage.trim()
            if (trimmed.length < 2) return false
            val lower = trimmed.lowercase()

            // Follow-up confirmation after the coach asked/mentioned editing the plan
            val lastModelMsg = recentMessages.lastOrNull { it.role == "model" }?.content?.lowercase().orEmpty()
            val coachMentionedPlanEdit = lastModelMsg.contains("plan") || lastModelMsg.contains("task") ||
                lastModelMsg.contains("week") || lastModelMsg.contains("خطة") || lastModelMsg.contains("مهمة") ||
                lastModelMsg.contains("أسبوع") || lastModelMsg.contains("اسبوع")
            if (coachMentionedPlanEdit &&
                (ENGLISH_CONFIRM_REGEX.matches(lower) || ARABIC_CONFIRM_WORDS.any { lower == it || lower.startsWith("$it ") })
            ) {
                return true
            }

            if (trimmed.length < 4) return false
            if (ARABIC_EDIT_KEYWORDS.any { lower.contains(it) }) return true
            val hasEnVerb = ENGLISH_EDIT_REGEX.containsMatchIn(lower)
            val hasEnNoun = ENGLISH_PLAN_NOUN_REGEX.containsMatchIn(lower)
            return hasEnVerb && hasEnNoun
        }

        internal fun parsePlanEditDecision(jsonText: String): PlanEditDecision {
            val cleaned = jsonText.trim()
            if (cleaned.isEmpty()) {
                return PlanEditDecision(false, "", emptyList())
            }
            val root = JSONObject(cleaned)
            val isEdit = root.optBoolean("isPlanEditRequest", false)
            val reply = root.optString("replyMessage", "").trim()
            val arr = root.optJSONArray("operations")
            val ops = mutableListOf<PlanEditOperation>()
            if (isEdit && arr != null) {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val actionStr = obj.optString("action", "").uppercase()
                    val action = PlanEditAction.entries.firstOrNull { it.name == actionStr } ?: continue

                    val completionStatus = obj.optString("completionStatus", "UNCHANGED").uppercase()
                    val parsedCompleted: Boolean? = when (completionStatus) {
                        "COMPLETED" -> true
                        "INCOMPLETE" -> false
                        else -> {
                            // Backwards-compatibility if legacy schema fields appear
                            if (obj.optBoolean("hasIsCompleted", false)) {
                                obj.optBoolean("isCompleted", false)
                            } else {
                                null
                            }
                        }
                    }

                    ops.add(
                        PlanEditOperation(
                            action = action,
                            taskId = obj.optLong("taskId", 0L).takeIf { it > 0L },
                            bookId = obj.optLong("bookId", 0L).takeIf { it > 0L },
                            subject = obj.optString("subject", "").trim().ifEmpty { null },
                            title = obj.optString("title", "").trim().ifEmpty { null },
                            chapterName = obj.optString("chapterName", "").trim().ifEmpty { null },
                            description = obj.optString("description", "").trim().ifEmpty { null },
                            term = obj.optString("term", "").trim().uppercase().ifEmpty { null },
                            weekNumber = obj.optInt("weekNumber", 0).takeIf { it > 0 },
                            estimatedMinutes = obj.optInt("estimatedMinutes", 0).takeIf { it > 0 },
                            taskType = obj.optString("taskType", "").trim().uppercase().ifEmpty { null },
                            priority = obj.optString("priority", "").trim().uppercase().ifEmpty { null },
                            isCompleted = parsedCompleted,
                            fromWeek = obj.optInt("fromWeek", 0).takeIf { it > 0 },
                            toWeek = obj.optInt("toWeek", 0).takeIf { it > 0 },
                            yearTitle = obj.optString("yearTitle", "").trim().ifEmpty { null },
                            strategySummary = obj.optString("strategySummary", "").trim().ifEmpty { null },
                            totalWeeks = obj.optInt("totalWeeks", 0).takeIf { it > 0 },
                            targetHoursPerWeek = obj.optInt("targetHoursPerWeek", 0).takeIf { it > 0 },
                            dailyStudyMinutes = obj.optInt("dailyStudyMinutes", 0).takeIf { it > 0 }
                        )
                    )
                }
            }
            return PlanEditDecision(
                isPlanEditRequest = isEdit,
                replyMessage = reply,
                operations = ops
            )
        }

        /**
         * Validates and computes exact Room mutations deterministically from AI operations.
         * Never inserts orphan tasks, never writes invalid enums, and clamps all numeric bounds.
         */
        internal fun computePlanEditChanges(
            currentMeta: StudyPlanMetaEntity?,
            books: List<StudyBookEntity>,
            currentTasks: List<StudyTaskEntity>,
            operations: List<PlanEditOperation>,
            currentDailyStudyMinutes: Int? = null
        ): AppliedPlanEditPlan {
            var nextMeta = currentMeta
            var metaChanged = false
            var nextDailyMinutes: Int? = null
            val taskMap = currentTasks.associateBy { it.id }.toMutableMap()
            val updatedIds = linkedSetOf<Long>()
            val deletedIds = linkedSetOf<Long>()
            val inserts = mutableListOf<StudyTaskEntity>()
            val summaries = mutableListOf<String>()
            val diffEntries = mutableListOf<PlanEditDiffEntry>()
            val updatedDiffByTaskId = linkedMapOf<Long, PlanEditDiffEntry>()
            val initialTasksById = currentTasks.associateBy { it.id }

            // Apply meta changes first so totalWeeks bounds are up to date for task moves/inserts
            val orderedOps = operations.sortedBy { if (it.action == PlanEditAction.UPDATE_PLAN_META) 0 else 1 }

            fun effectiveTotalWeeks(): Int = (nextMeta?.totalWeeks ?: 36).coerceIn(4, 104)

            fun resolveTaskByIdOrUniqueTitle(id: Long?, titleHint: String?): StudyTaskEntity? {
                if (id != null && id > 0L && id !in deletedIds) {
                    taskMap[id]?.let { return it }
                }
                val cleanHint = titleHint?.trim().orEmpty()
                if (cleanHint.length < 3) return null
                val candidates = taskMap.values.filter { it.id !in deletedIds }
                val exact = candidates.filter { it.title.equals(cleanHint, ignoreCase = true) }
                if (exact.size == 1) return exact.first()
                val partial = candidates.filter {
                    it.title.contains(cleanHint, ignoreCase = true) || cleanHint.contains(it.title, ignoreCase = true)
                }
                return if (partial.size == 1) partial.first() else null
            }

            for (op in orderedOps) {
                when (op.action) {
                    PlanEditAction.UPDATE_PLAN_META -> {
                        op.dailyStudyMinutes?.coerceIn(30, 600)?.let { newDaily ->
                            if (currentDailyStudyMinutes == null || newDaily != currentDailyStudyMinutes) {
                                nextDailyMinutes = newDaily
                                val hrs = newDaily / 60
                                val mins = newDaily % 60
                                val formatted = if (mins > 0) "${hrs}h ${mins}m" else "${hrs}h"
                                summaries.add("Updated daily study target to $formatted/day")
                                val oldStr = currentDailyStudyMinutes?.let { old ->
                                    val oh = old / 60
                                    val om = old % 60
                                    if (om > 0) "${oh}h ${om}m/day" else "${oh}h/day"
                                } ?: "Unset"
                                diffEntries.add(
                                    PlanEditDiffEntry(
                                        kind = PlanDiffKind.DAILY_GOAL,
                                        title = "Daily Study Target",
                                        subtitle = "Updated your daily budget",
                                        fieldChanges = listOf(PlanFieldDiff("Daily Goal", oldStr, "$formatted/day"))
                                    )
                                )
                            }
                        }

                        val base = nextMeta ?: continue
                        val newTitle = op.yearTitle ?: base.yearTitle
                        val newSummary = op.strategySummary ?: base.strategySummary
                        val newWeeks = op.totalWeeks?.coerceIn(4, 104) ?: base.totalWeeks
                        val newHours = op.targetHoursPerWeek?.coerceIn(1, 60) ?: base.targetHoursPerWeek
                        if (newTitle != base.yearTitle ||
                            newSummary != base.strategySummary ||
                            newWeeks != base.totalWeeks ||
                            newHours != base.targetHoursPerWeek
                        ) {
                            nextMeta = base.copy(
                                yearTitle = newTitle,
                                strategySummary = newSummary,
                                totalWeeks = newWeeks,
                                targetHoursPerWeek = newHours,
                                lastUpdatedMs = System.currentTimeMillis()
                            )
                            metaChanged = true
                            val parts = mutableListOf<String>()
                            if (newTitle != base.yearTitle) parts.add("title → \"$newTitle\"")
                            if (newWeeks != base.totalWeeks) parts.add("$newWeeks weeks")
                            if (newHours != base.targetHoursPerWeek) parts.add("$newHours hrs/week")
                            if (newSummary != base.strategySummary) parts.add("strategy updated")
                            summaries.add("Updated plan: ${parts.joinToString(", ")}")
                            val metaFields = mutableListOf<PlanFieldDiff>()
                            if (newTitle != base.yearTitle) metaFields.add(PlanFieldDiff("Title", base.yearTitle, newTitle))
                            if (newWeeks != base.totalWeeks) metaFields.add(PlanFieldDiff("Weeks", "${base.totalWeeks}w", "${newWeeks}w"))
                            if (newHours != base.targetHoursPerWeek) metaFields.add(PlanFieldDiff("Weekly Target", "${base.targetHoursPerWeek}h", "${newHours}h"))
                            if (newSummary != base.strategySummary) metaFields.add(PlanFieldDiff("Strategy", base.strategySummary.take(60), newSummary.take(60)))
                            diffEntries.add(
                                PlanEditDiffEntry(
                                    kind = PlanDiffKind.META,
                                    title = "Study Plan Settings",
                                    subtitle = newTitle,
                                    fieldChanges = metaFields
                                )
                            )
                        }
                    }

                    PlanEditAction.ADD_TASK -> {
                        val title = op.title ?: continue
                        val targetBook = op.bookId?.let { id -> books.firstOrNull { it.id == id } }
                            ?: op.subject?.let { subj ->
                                books.firstOrNull { it.subject.equals(subj, ignoreCase = true) }
                                    ?: books.firstOrNull { it.subject.contains(subj, ignoreCase = true) || subj.contains(it.subject, ignoreCase = true) }
                            }
                            ?: books.firstOrNull()
                            ?: continue
                        val week = (op.weekNumber ?: 1).coerceIn(1, effectiveTotalWeeks())
                        val term = op.term?.takeIf { it in VALID_TERMS } ?: inferTerm(week, effectiveTotalWeeks())
                        val mins = (op.estimatedMinutes ?: 45).coerceIn(15, 240)
                        val type = op.taskType?.takeIf { it in VALID_TYPES } ?: "LEARN"
                        val priority = op.priority?.takeIf { it in VALID_PRIORITIES } ?: "CORE"
                        val newTask = StudyTaskEntity(
                            bookId = targetBook.id,
                            bookTitle = targetBook.title,
                            subject = op.subject ?: targetBook.subject,
                            accentKey = targetBook.accentKey,
                            title = title.take(90),
                            chapterName = (op.chapterName ?: "Custom Session").take(80),
                            description = (op.description ?: "Added by Full Mark AI Coach.").take(400),
                            term = term,
                            weekNumber = week,
                            estimatedMinutes = mins,
                            taskType = type,
                            priority = priority,
                            isCompleted = op.isCompleted ?: false
                        )
                        inserts.add(newTask)
                        summaries.add("Added \"${newTask.title}\" (W$week, ${mins}m)")
                        diffEntries.add(
                            PlanEditDiffEntry(
                                kind = PlanDiffKind.ADDED,
                                title = newTask.title,
                                subtitle = "${newTask.subject} • ${newTask.chapterName}",
                                fieldChanges = listOf(
                                    PlanFieldDiff("Week", "—", "W$week ($term)"),
                                    PlanFieldDiff("Duration", "—", "${mins} min"),
                                    PlanFieldDiff("Type", "—", "$type • $priority")
                                )
                            )
                        )
                    }

                    PlanEditAction.UPDATE_TASK -> {
                        val existing = resolveTaskByIdOrUniqueTitle(op.taskId, op.title) ?: continue
                        val id = existing.id
                        val newWeek = op.weekNumber?.coerceIn(1, effectiveTotalWeeks()) ?: existing.weekNumber
                        val newTerm = op.term?.takeIf { it in VALID_TERMS } ?: existing.term
                        val newMins = op.estimatedMinutes?.coerceIn(15, 240) ?: existing.estimatedMinutes
                        val newType = op.taskType?.takeIf { it in VALID_TYPES } ?: existing.taskType
                        val newPriority = op.priority?.takeIf { it in VALID_PRIORITIES } ?: existing.priority
                        val newCompleted = op.isCompleted ?: existing.isCompleted
                        val newTitle = op.title?.take(90) ?: existing.title
                        val newChapter = op.chapterName?.take(80) ?: existing.chapterName
                        val newDesc = op.description?.take(400) ?: existing.description

                        val updated = existing.copy(
                            title = newTitle,
                            chapterName = newChapter,
                            description = newDesc,
                            term = newTerm,
                            weekNumber = newWeek,
                            estimatedMinutes = newMins,
                            taskType = newType,
                            priority = newPriority,
                            isCompleted = newCompleted
                        )
                        if (updated != existing) {
                            taskMap[id] = updated
                            updatedIds.add(id)
                            val changes = mutableListOf<String>()
                            if (updated.title != existing.title) changes.add("renamed")
                            if (updated.weekNumber != existing.weekNumber) changes.add("W${existing.weekNumber}→W${updated.weekNumber}")
                            if (updated.estimatedMinutes != existing.estimatedMinutes) changes.add("${updated.estimatedMinutes}m")
                            if (updated.isCompleted != existing.isCompleted) changes.add(if (updated.isCompleted) "completed" else "reopened")
                            if (updated.priority != existing.priority) changes.add(updated.priority)
                            if (updated.taskType != existing.taskType) changes.add(updated.taskType)
                            if (updated.term != existing.term) changes.add(updated.term)
                            val detail = if (changes.isNotEmpty()) " (${changes.joinToString(", ")})" else ""
                            summaries.add("Updated \"${updated.title}\"$detail")
                            val orig = initialTasksById[id] ?: existing
                            val fDiffs = mutableListOf<PlanFieldDiff>()
                            if (updated.title != orig.title) fDiffs.add(PlanFieldDiff("Title", orig.title, updated.title))
                            if (updated.weekNumber != orig.weekNumber) fDiffs.add(PlanFieldDiff("Week", "W${orig.weekNumber}", "W${updated.weekNumber}"))
                            if (updated.estimatedMinutes != orig.estimatedMinutes) fDiffs.add(PlanFieldDiff("Duration", "${orig.estimatedMinutes}m", "${updated.estimatedMinutes}m"))
                            if (updated.isCompleted != orig.isCompleted) fDiffs.add(PlanFieldDiff("Status", if (orig.isCompleted) "Done" else "Pending", if (updated.isCompleted) "Done" else "Pending"))
                            if (updated.priority != orig.priority) fDiffs.add(PlanFieldDiff("Priority", orig.priority, updated.priority))
                            if (updated.taskType != orig.taskType) fDiffs.add(PlanFieldDiff("Type", orig.taskType, updated.taskType))
                            if (updated.term != orig.term) fDiffs.add(PlanFieldDiff("Term", orig.term, updated.term))
                            if (updated.chapterName != orig.chapterName) fDiffs.add(PlanFieldDiff("Chapter", orig.chapterName, updated.chapterName))
                            if (updated.description != orig.description) fDiffs.add(PlanFieldDiff("Notes", orig.description.take(50), updated.description.take(50)))
                            updatedDiffByTaskId[id] = PlanEditDiffEntry(
                                kind = PlanDiffKind.UPDATED,
                                title = updated.title,
                                subtitle = "${updated.subject} • W${updated.weekNumber}",
                                fieldChanges = fDiffs
                            )
                        }
                    }

                    PlanEditAction.DELETE_TASK -> {
                        val existing = resolveTaskByIdOrUniqueTitle(op.taskId, op.title) ?: continue
                        val id = existing.id
                        taskMap.remove(id)
                        updatedIds.remove(id)
                        updatedDiffByTaskId.remove(id)
                        deletedIds.add(id)
                        summaries.add("Removed \"${existing.title}\" (W${existing.weekNumber})")
                        diffEntries.add(
                            PlanEditDiffEntry(
                                kind = PlanDiffKind.REMOVED,
                                title = existing.title,
                                subtitle = "${existing.subject} • W${existing.weekNumber}",
                                fieldChanges = listOf(
                                    PlanFieldDiff("Week", "W${existing.weekNumber}", "Removed"),
                                    PlanFieldDiff("Duration", "${existing.estimatedMinutes}m", "—")
                                )
                            )
                        )
                    }

                    PlanEditAction.MOVE_WEEK_TASKS -> {
                        val from = op.fromWeek ?: continue
                        val to = op.toWeek?.coerceIn(1, effectiveTotalWeeks()) ?: continue
                        if (from == to) continue
                        val subjectFilter = op.subject?.trim().orEmpty()
                        var movedCount = 0
                        for ((id, task) in taskMap.toMap()) {
                            if (task.weekNumber != from) continue
                            if (subjectFilter.isNotEmpty() &&
                                !task.subject.equals(subjectFilter, ignoreCase = true) &&
                                !task.subject.contains(subjectFilter, ignoreCase = true) &&
                                !subjectFilter.contains(task.subject, ignoreCase = true)
                            ) continue
                            val nextTerm = inferTerm(to, effectiveTotalWeeks())
                            taskMap[id] = task.copy(weekNumber = to, term = nextTerm)
                            updatedIds.add(id)
                            val orig = initialTasksById[id] ?: task
                            val moveFields = mutableListOf<PlanFieldDiff>()
                            if (orig.weekNumber != to) moveFields.add(PlanFieldDiff("Week", "W${orig.weekNumber}", "W$to"))
                            if (orig.term != nextTerm) moveFields.add(PlanFieldDiff("Term", orig.term, nextTerm))
                            updatedDiffByTaskId[id] = PlanEditDiffEntry(
                                kind = PlanDiffKind.UPDATED,
                                title = task.title,
                                subtitle = "${task.subject} • Moved",
                                fieldChanges = moveFields
                            )
                            movedCount++
                        }
                        if (movedCount > 0) {
                            val label = if (subjectFilter.isNotEmpty()) "$subjectFilter task(s)" else "task(s)"
                            summaries.add("Moved $movedCount $label from W$from to W$to")
                        }
                    }
                }
            }

            val allDiffEntries = diffEntries + updatedDiffByTaskId.values
            val diffSummary = "${allDiffEntries.size} change${if (allDiffEntries.size == 1) "" else "s"} applied to your plan"

            return AppliedPlanEditPlan(
                updatedMeta = if (metaChanged) nextMeta else null,
                updatedDailyStudyMinutes = nextDailyMinutes,
                tasksToInsert = inserts,
                tasksToUpdate = updatedIds.mapNotNull { taskMap[it] },
                taskIdsToDelete = deletedIds.toList(),
                changeSummaries = summaries,
                diff = PlanEditDiff(summary = diffSummary, entries = allDiffEntries)
            )
        }

        private fun inferTerm(week: Int, totalWeeks: Int): String {
            val safeTotal = totalWeeks.coerceAtLeast(4)
            val ratio = week.toFloat() / safeTotal.toFloat()
            return when {
                ratio <= 0.30f -> "TERM_1"
                ratio <= 0.60f -> "TERM_2"
                ratio <= 0.85f -> "TERM_3"
                else -> "REVIEW"
            }
        }
    }
}
