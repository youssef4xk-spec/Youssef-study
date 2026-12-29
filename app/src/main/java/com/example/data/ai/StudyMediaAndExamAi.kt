package com.example.data.ai

import android.graphics.Bitmap
import android.util.Log
import com.example.data.local.FlashcardEntity
import com.example.data.local.StudyBookEntity
import com.example.data.local.StudyTaskEntity
import com.example.ui.EssayGradeResult
import com.example.ui.ExamQuestion
import com.example.ui.ExamQuestionType
import com.example.ui.InteractiveExam
import com.example.ui.LessonSlideScene
import com.example.ui.NarratedLesson
import com.example.ui.StudyLanguage
import com.example.ui.containsArabic
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.ImagePart
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ResponseModality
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
import org.json.JSONObject

private const val TAG = "StudyMediaAndExamAi"
private const val PRIMARY_TIMEOUT_MS = 60_000L
private const val FALLBACK_TIMEOUT_MS = 70_000L
private const val IMAGE_TIMEOUT_MS = 75_000L

private val TRANSIENT_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_PHRASES = listOf(
    "unavailable", "overloaded", "high demand", "resource exhausted",
    "resource_exhausted", "quota", "rate limit", "too many requests", "deadline exceeded"
)

class StudyMediaAndExamAi {

    // --- 1. Interactive Exam Schema ---
    private val examSchema = Schema.obj(
        properties = mapOf(
            "title" to Schema.string(description = "Short exam title"),
            "subject" to Schema.string(description = "Subject name"),
            "questions" to Schema.array(
                description = "Exactly 15 difficult exam questions: 10 MCQ followed by 5 ESSAY",
                items = Schema.obj(
                    properties = mapOf(
                        "type" to Schema.enumeration(listOf("MCQ", "ESSAY")),
                        "prompt" to Schema.string(description = "Difficult, analytical exam question text"),
                        "options" to Schema.array(
                            items = Schema.string(),
                            description = "4 challenging choices for MCQ, empty list for ESSAY"
                        ),
                        "correctOptionIndex" to Schema.integer(description = "0-based index for MCQ, or -1 for ESSAY"),
                        "explanation" to Schema.string(description = "Concise 1-sentence explanation of the correct answer"),
                        "modelAnswer" to Schema.string(description = "Concise full-mark model answer for ESSAY (empty for MCQ)"),
                        "maxPoints" to Schema.integer(description = "2 for MCQ, 4 for ESSAY")
                    )
                )
            )
        )
    )

    private val flashcardSchema = Schema.obj(
        properties = mapOf(
            "cards" to Schema.array(
                description = "Exactly 10 high-yield lesson flashcards",
                items = Schema.obj(
                    properties = mapOf(
                        "subject" to Schema.string(description = "Subject name"),
                        "chapterName" to Schema.string(description = "Chapter or unit name"),
                        "frontQuestion" to Schema.string(description = "Short active-recall question or key concept prompt"),
                        "backAnswer" to Schema.string(description = "Concise, high-yield answer, formula, or important rule (1-2 sentences)")
                    )
                )
            )
        )
    )

    private val essayGradeSchema = Schema.obj(
        properties = mapOf(
            "grades" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "questionId" to Schema.integer(),
                        "score" to Schema.integer(description = "Score from 0 up to maxPoints"),
                        "feedback" to Schema.string(description = "Clear encouraging feedback noting strengths and what was missing"),
                        "modelAnswer" to Schema.string(description = "Concise ideal full-mark answer")
                    )
                )
            )
        )
    )

    private val lessonSchema = Schema.obj(
        properties = mapOf(
            "title" to Schema.string(description = "Animated lesson title"),
            "scenes" to Schema.array(
                description = "4 sequential narrated lesson scenes",
                items = Schema.obj(
                    properties = mapOf(
                        "heading" to Schema.string(description = "Short bold scene heading (3-6 words)"),
                        "keyPoint" to Schema.string(description = "1 punchy takeaway shown on screen"),
                        "narration" to Schema.string(description = "Natural spoken teacher script of 2-3 sentences for TTS"),
                        "durationSeconds" to Schema.integer(description = "Estimated scene reading time 12 to 25 seconds")
                    )
                )
            )
        )
    )

    private fun jsonModel(schema: Schema, modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = schema
                maxOutputTokens = 8192
                thinkingConfig = thinkingConfig { thinkingLevel = level }
            }
        )

    private val primaryExamModel by lazy { jsonModel(examSchema, "gemini-4-hydrogen", ThinkingLevel.LOW) }
    private val fallbackExamModel by lazy { jsonModel(examSchema, "gemini-3.5-flash-lite", ThinkingLevel.MINIMAL) }

    private val primaryGradeModel by lazy { jsonModel(essayGradeSchema, "gemini-4-hydrogen", ThinkingLevel.LOW) }
    private val fallbackGradeModel by lazy { jsonModel(essayGradeSchema, "gemini-3.5-flash-lite", ThinkingLevel.MINIMAL) }

    private val primaryLessonModel by lazy { jsonModel(lessonSchema, "gemini-4-hydrogen", ThinkingLevel.LOW) }
    private val fallbackLessonModel by lazy { jsonModel(lessonSchema, "gemini-3.5-flash-lite", ThinkingLevel.MINIMAL) }

    private val primaryFlashcardModel by lazy { jsonModel(flashcardSchema, "gemini-4-hydrogen", ThinkingLevel.LOW) }
    private val fallbackFlashcardModel by lazy { jsonModel(flashcardSchema, "gemini-3.5-flash-lite", ThinkingLevel.MINIMAL) }

    // Real runtime image generation model (gemini-nano-banana-2.1)
    private val visualImageModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-nano-banana-2.1",
            generationConfig = generationConfig {
                responseModalities = listOf(ResponseModality.IMAGE)
            }
        )
    }

    private fun isTransient(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || NON_TRANSIENT_STATUS_REGEX.containsMatchIn(msg)) return false
            return TRANSIENT_STATUS_REGEX.containsMatchIn(msg) || TRANSIENT_PHRASES.any { it in msg }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransient(e)) throw e
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    private fun languageRule(language: StudyLanguage): String = when (language) {
        StudyLanguage.ARABIC -> "Write ALL user-facing text in clear Modern Standard Arabic (العربية الفصحى المبسطة). Keep enum fields in English."
        StudyLanguage.ENGLISH -> "Write ALL user-facing text in clear English."
        StudyLanguage.AUTO -> "Match the language of the subject/topic (use clear Modern Standard Arabic for Arabic subjects, otherwise English). Keep enum fields in English."
    }

    suspend fun generateExamForTask(
        task: StudyTaskEntity,
        language: StudyLanguage
    ): InteractiveExam {
        val prompt = """
            You are an expert, strict exam designer inside "Full Mark".
            ${languageRule(language)}
            Build a DIFFICULT, rigorous mastery exam required before completing this task:
            - Book: ${task.bookTitle} (${task.subject})
            - Chapter / Unit: ${task.chapterName}
            - Lesson: ${task.title}
            - Goal: ${task.description}

            Produce EXACTLY 15 difficult questions in strict order:
            - First 10 questions: type = "MCQ" (4 challenging, plausible options each with tricky distractors, maxPoints = 2, keep explanation concise to 1 sentence, modelAnswer = "").
            - Next 5 questions: type = "ESSAY" (deep analytical, application, proof, or compare/contrast written questions, options = [], correctOptionIndex = -1, maxPoints = 4, concise 2-3 sentence modelAnswer).
            Focus on real conceptual mastery, edge cases, multi-step reasoning, and exam-level difficulty.
        """.trimIndent()

        return generateExamFromPrompt(
            prompt = prompt,
            fallbackSubject = task.subject,
            gatedTaskId = task.id
        )
    }

    suspend fun generateExamForBookSet(
        books: List<StudyBookEntity>,
        tasks: List<StudyTaskEntity>,
        language: StudyLanguage
    ): InteractiveExam {
        val booksText = books.joinToString("\n") { "- ${it.title} (${it.subject}): ${it.summary}" }
            .ifBlank { "General curriculum review" }
        val topicsText = tasks.take(12).joinToString("\n") { "- ${it.title} (${it.chapterName})" }

        val prompt = """
            You are an expert, strict exam designer inside "Full Mark".
            ${languageRule(language)}
            Create a DIFFICULT comprehensive mock exam covering the student's study plan:
            Books:
            $booksText
            Key Topics:
            $topicsText

            Produce EXACTLY 15 difficult questions in strict order:
            - First 10 questions: type = "MCQ" (4 challenging options each, maxPoints = 2, 1-sentence explanation, modelAnswer = "").
            - Next 5 questions: type = "ESSAY" (deep analytical/problem-solving written questions, options = [], correctOptionIndex = -1, maxPoints = 4, concise 2-3 sentence modelAnswer).
        """.trimIndent()

        return generateExamFromPrompt(
            prompt = prompt,
            fallbackSubject = books.firstOrNull()?.subject ?: "Mock Exam",
            gatedTaskId = null
        )
    }

    private suspend fun generateExamFromPrompt(
        prompt: String,
        fallbackSubject: String,
        gatedTaskId: Long? = null
    ): InteractiveExam {
        val jsonStr = runWithFallback(primaryExamModel, fallbackExamModel) { model ->
            val buf = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                buf.append(chunk.text.orEmpty())
            }
            buf.toString()
        }
        if (jsonStr.isBlank()) throw IllegalStateException("AI returned an empty exam. Please try again.")

        val root = JSONObject(jsonStr)
        val title = root.optString("title").ifBlank { "Interactive Exam" }
        val subject = root.optString("subject").ifBlank { fallbackSubject }
        val qArray = root.optJSONArray("questions")
            ?: throw IllegalStateException("Exam JSON did not contain questions.")

        val questions = mutableListOf<ExamQuestion>()
        for (i in 0 until qArray.length()) {
            val obj = qArray.optJSONObject(i) ?: continue
            val typeStr = obj.optString("type")
            val type = when (typeStr) {
                "TRUE_FALSE" -> ExamQuestionType.TRUE_FALSE
                "ESSAY" -> ExamQuestionType.ESSAY
                else -> ExamQuestionType.MCQ
            }
            val optsArr = obj.optJSONArray("options")
            val options = if (optsArr != null) {
                (0 until optsArr.length()).map { idx -> optsArr.optString(idx) }.filter { it.isNotBlank() }
            } else emptyList()

            val defaultPoints = if (type == ExamQuestionType.ESSAY) 4 else 2
            val maxPts = obj.optInt("maxPoints", defaultPoints).coerceIn(1, 10)
            val correctIdx = if (type == ExamQuestionType.ESSAY) -1
            else obj.optInt("correctOptionIndex", 0).coerceIn(0, (options.size - 1).coerceAtLeast(0))

            questions.add(
                ExamQuestion(
                    id = i + 1,
                    type = type,
                    prompt = obj.optString("prompt").ifBlank { "Question ${i + 1}" },
                    options = options,
                    correctOptionIndex = correctIdx,
                    rubricOrModelAnswer = obj.optString("modelAnswer"),
                    explanation = obj.optString("explanation"),
                    maxPoints = maxPts
                )
            )
        }

        if (questions.isEmpty()) throw IllegalStateException("No questions generated.")
        val isRtl = title.containsArabic() || questions.any { it.prompt.containsArabic() }
        return InteractiveExam(
            title = title,
            subject = subject,
            isRtl = isRtl,
            questions = questions,
            gatedTaskId = gatedTaskId,
            passThresholdPercent = 70
        )
    }

    suspend fun gradeEssayAnswers(
        exam: InteractiveExam,
        userEssayAnswers: Map<Int, String>
    ): Map<Int, EssayGradeResult> {
        val essayQuestions = exam.questions.filter { it.type == ExamQuestionType.ESSAY }
        if (essayQuestions.isEmpty()) return emptyMap()

        val payload = essayQuestions.joinToString("\n\n") { q ->
            val studentAns = userEssayAnswers[q.id].orEmpty().ifBlank { "(No answer submitted)" }
            """
            Question ID: ${q.id}
            Max Points: ${q.maxPoints}
            Question: ${q.prompt}
            Ideal Reference Answer: ${q.rubricOrModelAnswer}
            Student Answer: $studentAns
            """.trimIndent()
        }

        val langNote = if (exam.isRtl) {
            "Write feedback and modelAnswer strictly in clear Modern Standard Arabic (العربية الفصحى المبسطة)."
        } else {
            "Write feedback and modelAnswer clearly in English."
        }

        val prompt = """
            You are a fair, encouraging teacher grading essay exam answers in "Full Mark".
            $langNote
            Grade each essay answer carefully from 0 to maxPoints. If blank, give 0 and show the full-mark answer.

            $payload
        """.trimIndent()

        val jsonStr = runWithFallback(primaryGradeModel, fallbackGradeModel) { model ->
            val buf = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                buf.append(chunk.text.orEmpty())
            }
            buf.toString()
        }

        if (jsonStr.isBlank()) throw IllegalStateException("Grading returned an empty response.")
        val gradesArray = JSONObject(jsonStr).optJSONArray("grades")
            ?: throw IllegalStateException("Missing grades in AI response.")

        val results = mutableMapOf<Int, EssayGradeResult>()
        for (i in 0 until gradesArray.length()) {
            val g = gradesArray.optJSONObject(i) ?: continue
            val qId = g.optInt("questionId", -1)
            val question = essayQuestions.find { it.id == qId } ?: continue
            val score = g.optInt("score", 0).coerceIn(0, question.maxPoints)
            results[qId] = EssayGradeResult(
                questionId = qId,
                score = score,
                maxPoints = question.maxPoints,
                feedback = g.optString("feedback").ifBlank { "Reviewed." },
                modelAnswer = g.optString("modelAnswer").ifBlank { question.rubricOrModelAnswer }
            )
        }
        return results
    }

    suspend fun generateVisualDiagramPhoto(
        task: StudyTaskEntity,
        language: StudyLanguage
    ): Bitmap {
        val labelLang = when (language) {
            StudyLanguage.ARABIC -> "Arabic or minimal universal math/science symbols"
            StudyLanguage.ENGLISH -> "concise crisp English labels"
            StudyLanguage.AUTO -> if (task.title.containsArabic()) "minimal clean symbols" else "concise English labels"
        }
        val prompt = """
            Create a clear, high-resolution educational infographic diagram illustrating this study lesson:
            Subject: ${task.subject}
            Topic: ${task.title} (${task.chapterName})
            Key idea: ${task.description}
            Visual style: sleek modern textbook diagram on a dark navy sapphire background (#081128) with luminous cyan, periwinkle, and mint vector-like visual elements, uncluttered composition, easy to understand at a glance, using $labelLang.
        """.trimIndent()

        val bitmap = withTimeout(IMAGE_TIMEOUT_MS) {
            val response = visualImageModel.generateContent(prompt)
            response.candidates.firstOrNull()
                ?.content?.parts?.filterIsInstance<ImagePart>()
                ?.firstOrNull()
                ?.image
        }

        return bitmap ?: throw IllegalStateException(
            "No illustration was returned. Note: AI photo generation requires Firebase Blaze billing enabled on the project."
        )
    }

    suspend fun generateCoachDiagramPhoto(
        topicPrompt: String,
        language: StudyLanguage
    ): Bitmap {
        val labelLang = when (language) {
            StudyLanguage.ARABIC -> "Arabic or minimal universal math/science symbols"
            StudyLanguage.ENGLISH -> "concise crisp English labels"
            StudyLanguage.AUTO -> if (topicPrompt.containsArabic()) "minimal clean symbols" else "concise English labels"
        }
        val prompt = """
            Create a clear, high-resolution educational study diagram illustrating:
            $topicPrompt
            Visual style: sleek modern textbook infographic on a dark navy sapphire background (#081128) with luminous cyan, periwinkle, and mint vector-like visual elements, uncluttered and easy to read, using $labelLang.
        """.trimIndent()

        val bitmap = withTimeout(IMAGE_TIMEOUT_MS) {
            val response = visualImageModel.generateContent(prompt)
            response.candidates.firstOrNull()
                ?.content?.parts?.filterIsInstance<ImagePart>()
                ?.firstOrNull()
                ?.image
        }

        return bitmap ?: throw IllegalStateException(
            "No photo was returned. Note: AI photo generation requires Firebase Blaze billing enabled on the project."
        )
    }

    suspend fun generateNarratedLesson(
        task: StudyTaskEntity,
        language: StudyLanguage
    ): NarratedLesson {
        val prompt = """
            You are an engaging visual teacher creating a short 4-scene animated lesson inside "Full Mark".
            ${languageRule(language)}
            Topic: ${task.title} (${task.chapterName})
            Book: ${task.bookTitle} (${task.subject})
            Goal: ${task.description}

            Create EXACTLY 4 concise, energetic scenes:
            1. Hook & Big Idea
            2. Core Mechanism / Rule
            3. Worked Example
            4. Exam Tip & Memory Trick
            Each narration should sound natural when read aloud by Text-to-Speech (2-3 smooth sentences, no emojis or markdown symbols).
        """.trimIndent()

        val jsonStr = runWithFallback(primaryLessonModel, fallbackLessonModel) { model ->
            val buf = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                buf.append(chunk.text.orEmpty())
            }
            buf.toString()
        }

        if (jsonStr.isBlank()) throw IllegalStateException("AI returned an empty lesson script.")
        val root = JSONObject(jsonStr)
        val title = root.optString("title").ifBlank { task.title }
        val arr = root.optJSONArray("scenes")
            ?: throw IllegalStateException("No lesson scenes were generated.")

        val scenes = mutableListOf<LessonSlideScene>()
        for (i in 0 until arr.length()) {
            val s = arr.optJSONObject(i) ?: continue
            scenes.add(
                LessonSlideScene(
                    sceneNumber = i + 1,
                    heading = s.optString("heading").ifBlank { "Scene ${i + 1}" },
                    keyPoint = s.optString("keyPoint"),
                    narration = s.optString("narration"),
                    durationSeconds = s.optInt("durationSeconds", 15).coerceIn(8, 35)
                )
            )
        }
        val isRtl = title.containsArabic() || scenes.any { it.narration.containsArabic() }
        return NarratedLesson(title = title, isRtl = isRtl, scenes = scenes)
    }

    suspend fun generateFlashcards(
        books: List<StudyBookEntity>,
        tasks: List<StudyTaskEntity>,
        language: StudyLanguage
    ): List<FlashcardEntity> {
        val booksText = books.take(6).joinToString("\n") { "- ${it.title} (${it.subject}): ${it.summary.take(240)}" }
            .ifBlank { "General curriculum study topics" }
        val activeTasks = tasks.sortedBy { it.isCompleted }.take(14)
        val topicsText = activeTasks.joinToString("\n") { "- [${it.subject}] ${it.chapterName}: ${it.title}" }
        val primaryBookId = books.firstOrNull()?.id ?: 0L

        val prompt = """
            You are an expert study coach inside "Full Mark".
            ${languageRule(language)}
            Generate EXACTLY 10 high-yield daily study flashcards covering key questions, formulas, definitions, and exam traps from these lessons and chapters:
            Books:
            $booksText
            Lessons & Chapters:
            $topicsText

            Rules:
            - frontQuestion: crisp, specific recall question (max 140 chars).
            - backAnswer: clear, memorable answer with the essential takeaway or rule (1-2 sentences, max 260 chars).
            - Include subject and chapterName for each card.
        """.trimIndent()

        val jsonStr = runWithFallback(primaryFlashcardModel, fallbackFlashcardModel) { model ->
            val buf = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                buf.append(chunk.text.orEmpty())
            }
            buf.toString()
        }
        if (jsonStr.isBlank()) throw IllegalStateException("AI returned empty flashcards.")
        val arr = JSONObject(jsonStr).optJSONArray("cards")
            ?: throw IllegalStateException("Flashcards response did not contain cards.")

        val now = System.currentTimeMillis()
        val cards = mutableListOf<FlashcardEntity>()
        for (i in 0 until arr.length()) {
            val c = arr.optJSONObject(i) ?: continue
            val q = c.optString("frontQuestion").trim()
            val a = c.optString("backAnswer").trim()
            if (q.isBlank() || a.isBlank()) continue
            val subj = c.optString("subject").trim().ifBlank { books.firstOrNull()?.subject ?: "Study" }
            val matchedBookId = books.firstOrNull { it.subject.equals(subj, ignoreCase = true) }?.id ?: primaryBookId
            cards.add(
                FlashcardEntity(
                    bookId = matchedBookId,
                    subject = subj,
                    chapterName = c.optString("chapterName").trim(),
                    frontQuestion = q,
                    backAnswer = a,
                    createdAtMs = now + i,
                    lastShownAtMs = 0L
                )
            )
        }
        if (cards.isEmpty()) throw IllegalStateException("No flashcards were generated.")
        return cards
    }
}
