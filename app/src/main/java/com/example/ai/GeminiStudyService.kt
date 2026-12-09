package com.example.ai

import android.graphics.Bitmap
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "GeminiStudyService"
private const val PRIMARY_MODEL_NAME = "gemini-4-hydrogen"
private const val FALLBACK_MODEL_NAME = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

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

data class StudyQuizQuestion(
    val question: String,
    val options: List<String>,
    val correctIndex: Int,
    val explanation: String
)

data class GeneratedStudyQuiz(
    val quizTitle: String,
    val subjectLabel: String,
    val questions: List<StudyQuizQuestion>
)

class GeminiStudyService {

    private val studyCoachSystemInstruction: Content by lazy {
        content {
            text(
                "You are StudyFlow's academic study assistant. Help students understand concepts, " +
                    "break down lectures, prepare for exams, and check their knowledge clearly and concisely. " +
                    "Use clean structure with short headings and bullet points when helpful. " +
                    "Focus on lectures, syllabus milestones, and comprehension—never suggest Pomodoro timers or study-hour logs."
            )
        }
    }

    private fun createGeneralModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            systemInstruction = studyCoachSystemInstruction
        )

    private val primaryGeneralModel: GenerativeModel by lazy {
        // gemini-4-hydrogen requires LOW/MEDIUM/HIGH (never MINIMAL)
        createGeneralModel(modelName = PRIMARY_MODEL_NAME, level = ThinkingLevel.LOW)
    }

    private val fallbackGeneralModel: GenerativeModel by lazy {
        createGeneralModel(modelName = FALLBACK_MODEL_NAME, level = ThinkingLevel.MINIMAL)
    }

    private val quizResponseSchema: Schema by lazy {
        Schema.obj(
            properties = mapOf(
                "quizTitle" to Schema.string(description = "Short descriptive title for the quiz"),
                "subjectLabel" to Schema.string(description = "Subject or topic covered"),
                "questions" to Schema.array(
                    items = Schema.obj(
                        properties = mapOf(
                            "question" to Schema.string(description = "Clear multiple-choice question"),
                            "options" to Schema.array(
                                items = Schema.string(),
                                description = "Exactly 4 distinct answer choices"
                            ),
                            "correctIndex" to Schema.integer(description = "Zero-based index (0 to 3) of the correct option"),
                            "explanation" to Schema.string(description = "Concise explanation of why the answer is correct")
                        )
                    ),
                    description = "List of multiple-choice questions"
                )
            )
        )
    }

    private fun createQuizModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = quizResponseSchema
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            systemInstruction = studyCoachSystemInstruction
        )

    private val primaryQuizModel: GenerativeModel by lazy {
        createQuizModel(modelName = PRIMARY_MODEL_NAME, level = ThinkingLevel.LOW)
    }

    private val fallbackQuizModel: GenerativeModel by lazy {
        createQuizModel(modelName = FALLBACK_MODEL_NAME, level = ThinkingLevel.MINIMAL)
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
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    suspend fun streamChatTurn(
        history: List<Content>,
        userPrompt: String,
        attachedImage: Bitmap?,
        syllabusContext: String,
        onResetAttempt: () -> Unit,
        onDelta: (String) -> Unit
    ): String {
        val composedPrompt = buildString {
            if (syllabusContext.isNotBlank() && history.isEmpty()) {
                append("Student StudyFlow Context:\n")
                append(syllabusContext)
                append("\n\nQuestion:\n")
            }
            append(userPrompt)
        }

        val inputContent = content("user") {
            if (attachedImage != null) {
                image(attachedImage)
            }
            text(composedPrompt)
        }

        return runWithFallback(primaryGeneralModel, fallbackGeneralModel) { model ->
            onResetAttempt()
            val accumulated = StringBuilder()
            val chat = model.startChat(history = history)
            chat.sendMessageStream(inputContent).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    accumulated.append(delta)
                    onDelta(accumulated.toString())
                }
            }
            accumulated.toString()
        }
    }

    suspend fun streamConceptBrief(
        subjectName: String,
        topicTitle: String,
        syllabusContext: String,
        onResetAttempt: () -> Unit,
        onDelta: (String) -> Unit
    ): String {
        val prompt = buildString {
            append("Create a crisp, high-yield study brief for:\n")
            if (subjectName.isNotBlank()) append("Subject: $subjectName\n")
            append("Topic / Lecture: $topicTitle\n")
            if (syllabusContext.isNotBlank()) {
                append("\nContext from student's semester:\n$syllabusContext\n")
            }
            append(
                "\nInclude:\n" +
                    "1. Core Intuition (2-3 plain-language sentences)\n" +
                    "2. Key Concepts & Formulas/Definitions (concise bullets)\n" +
                    "3. Common Exam Pitfalls (2-3 bullets)\n" +
                    "4. Quick Self-Check Questions (3 short prompts without spoiling answers immediately)"
            )
        }

        return runWithFallback(primaryGeneralModel, fallbackGeneralModel) { model ->
            onResetAttempt()
            val accumulated = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    accumulated.append(delta)
                    onDelta(accumulated.toString())
                }
            }
            accumulated.toString()
        }
    }

    suspend fun generateStructuredQuiz(
        subjectName: String,
        topic: String,
        difficulty: String,
        questionCount: Int = 5
    ): GeneratedStudyQuiz {
        val clampedCount = questionCount.coerceIn(3, 6)
        val prompt = buildString {
            append("Generate a $clampedCount-question multiple-choice practice quiz.\n")
            if (subjectName.isNotBlank()) append("Subject: $subjectName\n")
            append("Topic: $topic\n")
            append("Difficulty: $difficulty\n")
            append("Each question must have exactly 4 distinct options, a valid 0-3 correctIndex, and a concise explanation.")
        }

        val rawJson = runWithFallback(primaryQuizModel, fallbackQuizModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            buffer.toString()
        }

        if (rawJson.isBlank()) {
            throw IllegalStateException("Model returned an empty quiz response.")
        }

        return parseQuizJson(rawJson)
    }

    companion object {
        fun parseQuizJson(rawJson: String): GeneratedStudyQuiz {
            val root = JSONObject(rawJson)
            val title = root.optString("quizTitle", "Practice Quiz").ifBlank { "Practice Quiz" }
            val subjectLabel = root.optString("subjectLabel", "Study Topic").ifBlank { "Study Topic" }
            val arr = root.getJSONArray("questions")
            val questions = buildList {
                for (i in 0 until arr.length()) {
                    val item = arr.getJSONObject(i)
                    val qText = item.getString("question").trim()
                    val optArr = item.getJSONArray("options")
                    val opts = (0 until optArr.length()).map { optArr.getString(it).trim() }
                    val rawIdx = item.optInt("correctIndex", 0)
                    val safeIdx = if (opts.isNotEmpty()) rawIdx.coerceIn(0, opts.lastIndex) else 0
                    val explanation = item.optString("explanation", "").trim()
                    if (qText.isNotBlank() && opts.size >= 2) {
                        add(
                            StudyQuizQuestion(
                                question = qText,
                                options = opts,
                                correctIndex = safeIdx,
                                explanation = explanation
                            )
                        )
                    }
                }
            }
            if (questions.isEmpty()) {
                throw IllegalStateException("Quiz JSON contained no valid questions.")
            }
            return GeneratedStudyQuiz(
                quizTitle = title,
                subjectLabel = subjectLabel,
                questions = questions
            )
        }
    }
}
