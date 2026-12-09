package com.example.ui.viewmodel

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.GeminiStudyService
import com.example.ai.GeneratedStudyQuiz
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.content
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

private const val TAG = "GeminiStudyViewModel"

enum class GeminiAssistantMode(val label: String) {
    TUTOR_CHAT("Tutor Chat"),
    CONCEPT_BRIEF("Study Brief"),
    QUIZ_LAB("Quiz Lab")
}

data class GeminiChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val isUser: Boolean,
    val text: String,
    val hasAttachedPhoto: Boolean = false
)

sealed interface GeminiStreamState {
    data object Idle : GeminiStreamState
    data object Loading : GeminiStreamState
    data class Streaming(val text: String) : GeminiStreamState
    data class Success(val text: String) : GeminiStreamState
    data class Error(val message: String) : GeminiStreamState
}

sealed interface GeminiQuizState {
    data object Idle : GeminiQuizState
    data object Loading : GeminiQuizState
    data class Ready(
        val quiz: GeneratedStudyQuiz,
        val selectedAnswers: Map<Int, Int> = emptyMap()
    ) : GeminiQuizState {
        val answeredCount: Int get() = selectedAnswers.size
        val correctCount: Int
            get() = selectedAnswers.count { (qIdx, ansIdx) ->
                quiz.questions.getOrNull(qIdx)?.correctIndex == ansIdx
            }
        val isComplete: Boolean get() = selectedAnswers.size == quiz.questions.size
    }
    data class Error(val message: String) : GeminiQuizState
}

data class GeminiStudyUiState(
    val mode: GeminiAssistantMode = GeminiAssistantMode.TUTOR_CHAT,
    val messages: List<GeminiChatMessage> = emptyList(),
    val chatState: GeminiStreamState = GeminiStreamState.Idle,
    val attachedPhoto: Bitmap? = null,
    val briefTopic: String = "",
    val briefSubjectName: String = "",
    val briefState: GeminiStreamState = GeminiStreamState.Idle,
    val quizState: GeminiQuizState = GeminiQuizState.Idle
)

class GeminiStudyViewModel(
    private val service: GeminiStudyService = GeminiStudyService()
) : ViewModel() {

    private val _uiState = MutableStateFlow(GeminiStudyUiState())
    val uiState: StateFlow<GeminiStudyUiState> = _uiState.asStateFlow()

    private val chatHistory = mutableListOf<Content>()

    fun selectMode(mode: GeminiAssistantMode) {
        _uiState.update { it.copy(mode = mode) }
    }

    fun attachPhotoFromUri(context: Context, uri: Uri) {
        viewModelScope.launch {
            val bitmap = withContext(Dispatchers.IO) { decodeScaledBitmap(context, uri, maxDimension = 1280) }
            if (bitmap != null) {
                _uiState.update { it.copy(attachedPhoto = bitmap) }
            } else {
                _uiState.update {
                    it.copy(chatState = GeminiStreamState.Error("Could not read the selected image."))
                }
            }
        }
    }

    fun clearAttachedPhoto() {
        _uiState.update { it.copy(attachedPhoto = null) }
    }

    fun clearChat() {
        chatHistory.clear()
        _uiState.update {
            it.copy(
                messages = emptyList(),
                chatState = GeminiStreamState.Idle,
                attachedPhoto = null
            )
        }
    }

    fun sendChatMessage(prompt: String, syllabusContext: String) {
        val cleanPrompt = prompt.trim()
        val photo = _uiState.value.attachedPhoto
        if (cleanPrompt.isBlank() && photo == null) return
        if (_uiState.value.chatState is GeminiStreamState.Loading || _uiState.value.chatState is GeminiStreamState.Streaming) {
            return
        }

        val effectivePrompt = cleanPrompt.ifBlank { "Explain this study image step by step." }
        val userMessage = GeminiChatMessage(
            isUser = true,
            text = effectivePrompt,
            hasAttachedPhoto = photo != null
        )

        _uiState.update {
            it.copy(
                messages = it.messages + userMessage,
                chatState = GeminiStreamState.Loading,
                attachedPhoto = null
            )
        }

        viewModelScope.launch {
            try {
                val reply = service.streamChatTurn(
                    history = chatHistory.toList(),
                    userPrompt = effectivePrompt,
                    attachedImage = photo,
                    syllabusContext = syllabusContext,
                    onResetAttempt = {
                        _uiState.update { it.copy(chatState = GeminiStreamState.Loading) }
                    },
                    onDelta = { partial ->
                        _uiState.update { it.copy(chatState = GeminiStreamState.Streaming(partial)) }
                    }
                )
                if (reply.isNotBlank()) {
                    chatHistory.add(content("user") { text(effectivePrompt) })
                    chatHistory.add(content("model") { text(reply) })
                    val assistantMsg = GeminiChatMessage(isUser = false, text = reply)
                    _uiState.update {
                        it.copy(
                            messages = it.messages + assistantMsg,
                            chatState = GeminiStreamState.Success(reply)
                        )
                    }
                } else {
                    _uiState.update {
                        it.copy(chatState = GeminiStreamState.Error("Model returned an empty response."))
                    }
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Chat streaming timed out after fallback attempt", e)
                _uiState.update {
                    it.copy(chatState = GeminiStreamState.Error("Request timed out. Please try again."))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Chat streaming failed", e)
                _uiState.update {
                    it.copy(chatState = GeminiStreamState.Error(e.localizedMessage ?: "Failed to generate response."))
                }
            }
        }
    }

    fun generateConceptBrief(subjectName: String, topicTitle: String, syllabusContext: String) {
        val cleanTopic = topicTitle.trim()
        if (cleanTopic.isBlank()) return
        if (_uiState.value.briefState is GeminiStreamState.Loading || _uiState.value.briefState is GeminiStreamState.Streaming) {
            return
        }

        _uiState.update {
            it.copy(
                briefSubjectName = subjectName.trim(),
                briefTopic = cleanTopic,
                briefState = GeminiStreamState.Loading
            )
        }

        viewModelScope.launch {
            try {
                val fullText = service.streamConceptBrief(
                    subjectName = subjectName.trim(),
                    topicTitle = cleanTopic,
                    syllabusContext = syllabusContext,
                    onResetAttempt = {
                        _uiState.update { it.copy(briefState = GeminiStreamState.Loading) }
                    },
                    onDelta = { partial ->
                        _uiState.update { it.copy(briefState = GeminiStreamState.Streaming(partial)) }
                    }
                )
                if (fullText.isNotBlank()) {
                    _uiState.update { it.copy(briefState = GeminiStreamState.Success(fullText)) }
                } else {
                    _uiState.update {
                        it.copy(briefState = GeminiStreamState.Error("Model returned an empty study brief."))
                    }
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Concept brief timed out after fallback attempt", e)
                _uiState.update {
                    it.copy(briefState = GeminiStreamState.Error("Brief generation timed out. Please try again."))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Concept brief generation failed", e)
                _uiState.update {
                    it.copy(briefState = GeminiStreamState.Error(e.localizedMessage ?: "Failed to generate study brief."))
                }
            }
        }
    }

    fun generateQuiz(subjectName: String, topic: String, difficulty: String, questionCount: Int = 5) {
        val cleanTopic = topic.trim()
        if (cleanTopic.isBlank()) return
        if (_uiState.value.quizState is GeminiQuizState.Loading) return

        _uiState.update { it.copy(quizState = GeminiQuizState.Loading) }

        viewModelScope.launch {
            try {
                val quiz = service.generateStructuredQuiz(
                    subjectName = subjectName.trim(),
                    topic = cleanTopic,
                    difficulty = difficulty,
                    questionCount = questionCount
                )
                _uiState.update { it.copy(quizState = GeminiQuizState.Ready(quiz)) }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Quiz generation timed out after fallback attempt", e)
                _uiState.update {
                    it.copy(quizState = GeminiQuizState.Error("Quiz generation timed out. Please try again."))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Quiz generation failed", e)
                _uiState.update {
                    it.copy(quizState = GeminiQuizState.Error(e.localizedMessage ?: "Failed to generate quiz."))
                }
            }
        }
    }

    fun selectQuizAnswer(questionIndex: Int, optionIndex: Int) {
        _uiState.update { current ->
            val ready = current.quizState as? GeminiQuizState.Ready ?: return@update current
            if (questionIndex in ready.selectedAnswers) return@update current
            current.copy(
                quizState = ready.copy(
                    selectedAnswers = ready.selectedAnswers + (questionIndex to optionIndex)
                )
            )
        }
    }

    fun resetQuizAnswers() {
        _uiState.update { current ->
            val ready = current.quizState as? GeminiQuizState.Ready ?: return@update current
            current.copy(quizState = ready.copy(selectedAnswers = emptyMap()))
        }
    }

    private fun decodeScaledBitmap(context: Context, uri: Uri, maxDimension: Int): Bitmap? {
        return runCatching {
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, boundsOpts)
            }
            val srcW = boundsOpts.outWidth
            val srcH = boundsOpts.outHeight
            if (srcW <= 0 || srcH <= 0) return@runCatching null

            var sampleSize = 1
            while (srcW / sampleSize > maxDimension * 2 || srcH / sampleSize > maxDimension * 2) {
                sampleSize *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val decoded = context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            } ?: return@runCatching null

            val maxSide = maxOf(decoded.width, decoded.height)
            if (maxSide <= maxDimension) {
                decoded
            } else {
                val scale = maxDimension.toFloat() / maxSide.toFloat()
                val targetW = (decoded.width * scale).toInt().coerceAtLeast(1)
                val targetH = (decoded.height * scale).toInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(decoded, targetW, targetH, true)
            }
        }.getOrNull()
    }
}
