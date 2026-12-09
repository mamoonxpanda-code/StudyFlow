package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.components.StudyFlowGlassCard
import com.example.ui.theme.*
import com.example.ui.viewmodel.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GeminiAssistantScreen(
    studyState: StudyFlowUiState,
    onSaveNote: (title: String, content: String, subjectId: String) -> Unit,
    onBack: () -> Unit,
    geminiViewModel: GeminiStudyViewModel = viewModel()
) {
    BackHandler(onBack = onBack)

    val aiState by geminiViewModel.uiState.collectAsStateWithLifecycle()

    val syllabusContext = remember(
        studyState.viewingSemester,
        studyState.subjects,
        studyState.lectures,
        studyState.upcomingDeadlines,
        studyState.pendingRevisions
    ) {
        buildSyllabusContextSummary(studyState)
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Gemini Study Assistant", style = MaterialTheme.typography.titleLarge)
                        Text(
                            text = "Powered by Firebase AI Logic",
                            style = MaterialTheme.typography.labelSmall,
                            color = ElectricBlueBright
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("gemini_back_button")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (aiState.mode == GeminiAssistantMode.TUTOR_CHAT && aiState.messages.isNotEmpty()) {
                        IconButton(
                            onClick = { geminiViewModel.clearChat() },
                            modifier = Modifier.testTag("gemini_clear_chat_button")
                        ) {
                            Icon(Icons.Rounded.DeleteSweep, contentDescription = "Clear conversation", tint = TextSecondary)
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            // Mode Selector Strip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                GeminiAssistantMode.entries.forEach { mode ->
                    val selected = aiState.mode == mode
                    FilterChip(
                        selected = selected,
                        onClick = { geminiViewModel.selectMode(mode) },
                        label = {
                            Text(
                                text = mode.label,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        leadingIcon = {
                            val icon = when (mode) {
                                GeminiAssistantMode.TUTOR_CHAT -> Icons.Rounded.AutoAwesome
                                GeminiAssistantMode.CONCEPT_BRIEF -> Icons.Rounded.Summarize
                                GeminiAssistantMode.QUIZ_LAB -> Icons.Rounded.Quiz
                            }
                            Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("gemini_mode_${mode.name.lowercase()}")
                    )
                }
            }

            AnimatedContent(
                targetState = aiState.mode,
                transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
                label = "gemini_mode_transition",
                modifier = Modifier.weight(1f)
            ) { mode ->
                when (mode) {
                    GeminiAssistantMode.TUTOR_CHAT -> TutorChatPane(
                        studyState = studyState,
                        aiState = aiState,
                        syllabusContext = syllabusContext,
                        viewModel = geminiViewModel,
                        onSaveNote = onSaveNote
                    )
                    GeminiAssistantMode.CONCEPT_BRIEF -> ConceptBriefPane(
                        studyState = studyState,
                        aiState = aiState,
                        syllabusContext = syllabusContext,
                        viewModel = geminiViewModel,
                        onSaveNote = onSaveNote
                    )
                    GeminiAssistantMode.QUIZ_LAB -> QuizLabPane(
                        studyState = studyState,
                        aiState = aiState,
                        viewModel = geminiViewModel
                    )
                }
            }
        }
    }
}

@Composable
private fun TutorChatPane(
    studyState: StudyFlowUiState,
    aiState: GeminiStudyUiState,
    syllabusContext: String,
    viewModel: GeminiStudyViewModel,
    onSaveNote: (title: String, content: String, subjectId: String) -> Unit
) {
    val context = LocalContext.current
    var inputText by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    // Zero-permission Android Photo Picker for multimodal diagram/note Q&A
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.attachPhotoFromUri(context, uri)
        }
    }

    val isBusy = aiState.chatState is GeminiStreamState.Loading || aiState.chatState is GeminiStreamState.Streaming

    LaunchedEffect(aiState.messages.size, aiState.chatState) {
        val totalItems = aiState.messages.size + if (isBusy) 1 else 0
        if (totalItems > 0) {
            listState.animateScrollToItem(totalItems)
        }
    }

    val quickPrompts = remember(studyState.subjects, studyState.lectures, studyState.upcomingDeadlines) {
        buildList {
            val pendingLec = studyState.lectures.firstOrNull { !it.completed }
            if (pendingLec != null) {
                add("Explain \"${pendingLec.title}\" simply with key exam takeaways")
            }
            val firstSub = studyState.subjects.firstOrNull()
            if (firstSub != null) {
                add("Give me a high-yield revision checklist for ${firstSub.name}")
            }
            if (studyState.upcomingDeadlines.isNotEmpty()) {
                add("How should I prioritize my upcoming deadlines and pending lectures?")
            }
            add("Help me break down a difficult concept using an analogy")
        }.take(4)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .testTag("gemini_chat_list"),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (aiState.messages.isEmpty() && !isBusy) {
                item {
                    StudyFlowGlassCard(glowAccent = true) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .background(ElectricBlue.copy(alpha = 0.2f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = ElectricBlueBright)
                            }
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text("Ask Gemini Anything", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                                Text(
                                    "Context-aware tutor connected to your ${studyState.viewingSemester?.name ?: "current"} syllabus. Attach a photo of notes or diagrams too.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary
                                )
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        Text("Suggested prompts", style = MaterialTheme.typography.labelMedium, color = ElectricBlueBright)
                        Spacer(Modifier.height(8.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            quickPrompts.forEachIndexed { idx, prompt ->
                                Surface(
                                    onClick = { viewModel.sendChatMessage(prompt, syllabusContext) },
                                    shape = RoundedCornerShape(12.dp),
                                    color = MidnightBlack.copy(alpha = 0.55f),
                                    border = BorderStroke(1.dp, LocalStudyFlowColors.current.cardBorder),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("gemini_quick_prompt_$idx")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            Icons.Rounded.Bolt,
                                            contentDescription = null,
                                            tint = CyanPulse,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text(prompt, style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            items(aiState.messages, key = { it.id }) { msg ->
                ChatBubbleItem(
                    message = msg,
                    onSaveToNotes = if (!msg.isUser) {
                        {
                            val title = msg.text.lineSequence().firstOrNull { it.isNotBlank() }
                                ?.removePrefix("#")?.trim()?.take(80)
                                ?: "Gemini Study Note"
                            val defaultSubjectId = studyState.subjects.firstOrNull()?.id ?: ""
                            onSaveNote(title, msg.text, defaultSubjectId)
                        }
                    } else null
                )
            }

            when (val st = aiState.chatState) {
                is GeminiStreamState.Loading -> {
                    item(key = "loading_indicator") {
                        StudyFlowGlassCard {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = ElectricBlueBright
                                )
                                Spacer(Modifier.width(12.dp))
                                Text("Gemini is thinking…", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                            }
                        }
                    }
                }
                is GeminiStreamState.Streaming -> {
                    item(key = "streaming_bubble") {
                        ChatBubbleItem(
                            message = GeminiChatMessage(id = "streaming", isUser = false, text = st.text),
                            onSaveToNotes = null,
                            isStreaming = true
                        )
                    }
                }
                is GeminiStreamState.Error -> {
                    item(key = "chat_error") {
                        GeminiErrorBanner(message = st.message)
                    }
                }
                else -> Unit
            }
        }

        // Attached photo preview chip
        val photo = aiState.attachedPhoto
        if (photo != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Image(
                    bitmap = photo.asImageBitmap(),
                    contentDescription = "Attached study photo",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(52.dp)
                        .clip(RoundedCornerShape(10.dp))
                )
                Spacer(Modifier.width(10.dp))
                Text("Study image attached", style = MaterialTheme.typography.bodySmall, color = ElectricBlueBright, modifier = Modifier.weight(1f))
                IconButton(onClick = { viewModel.clearAttachedPhoto() }) {
                    Icon(Icons.Rounded.Close, contentDescription = "Remove attached photo", tint = TextSecondary)
                }
            }
        }

        // Input Composer
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(
                    onClick = {
                        photoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    enabled = !isBusy,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("gemini_attach_photo_button")
                ) {
                    Icon(Icons.Rounded.AddPhotoAlternate, contentDescription = "Attach study image", tint = ElectricBlueBright)
                }

                OutlinedTextField(
                    value = inputText,
                    onValueChange = { inputText = it },
                    placeholder = { Text("Ask a question or paste a concept…") },
                    maxLines = 4,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("gemini_chat_input")
                )

                FilledIconButton(
                    onClick = {
                        val toSend = inputText
                        inputText = ""
                        viewModel.sendChatMessage(toSend, syllabusContext)
                    },
                    enabled = !isBusy && (inputText.isNotBlank() || aiState.attachedPhoto != null),
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("gemini_send_button")
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Send prompt")
                }
            }
        }
    }
}

@Composable
private fun ChatBubbleItem(
    message: GeminiChatMessage,
    onSaveToNotes: (() -> Unit)?,
    isStreaming: Boolean = false
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (message.isUser) Arrangement.End else Arrangement.Start
    ) {
        Surface(
            shape = RoundedCornerShape(
                topStart = 18.dp,
                topEnd = 18.dp,
                bottomStart = if (message.isUser) 18.dp else 4.dp,
                bottomEnd = if (message.isUser) 4.dp else 18.dp
            ),
            color = if (message.isUser) ElectricBlue.copy(alpha = 0.24f) else LocalStudyFlowColors.current.cardSurface,
            border = BorderStroke(
                1.dp,
                if (message.isUser) ElectricBlue.copy(alpha = 0.55f) else LocalStudyFlowColors.current.cardBorder
            ),
            modifier = Modifier.widthIn(max = 330.dp)
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                if (message.hasAttachedPhoto) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 6.dp)) {
                        Icon(Icons.Rounded.Image, contentDescription = null, tint = CyanPulse, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Photo attached", style = MaterialTheme.typography.labelSmall, color = CyanPulse)
                    }
                }
                Text(
                    text = message.text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextPrimary
                )
                if (isStreaming) {
                    Spacer(Modifier.height(6.dp))
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.dp),
                        color = ElectricBlueBright
                    )
                } else if (onSaveToNotes != null) {
                    Spacer(Modifier.height(8.dp))
                    TextButton(
                        onClick = onSaveToNotes,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        modifier = Modifier.heightIn(min = 36.dp)
                    ) {
                        Icon(Icons.Rounded.BookmarkAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Save to Notes", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}

@Composable
private fun ConceptBriefPane(
    studyState: StudyFlowUiState,
    aiState: GeminiStudyUiState,
    syllabusContext: String,
    viewModel: GeminiStudyViewModel,
    onSaveNote: (title: String, content: String, subjectId: String) -> Unit
) {
    var selectedSubjectId by remember(studyState.subjects) {
        mutableStateOf(studyState.subjects.firstOrNull()?.id ?: "")
    }
    var topicInput by remember { mutableStateOf("") }

    val selectedSubject = studyState.subjects.firstOrNull { it.id == selectedSubjectId }
    val matchingLectures = remember(studyState.lectures, selectedSubjectId) {
        if (selectedSubjectId.isBlank()) studyState.lectures.take(8)
        else studyState.lectures.filter { it.subjectId == selectedSubjectId }.take(8)
    }
    val isBusy = aiState.briefState is GeminiStreamState.Loading || aiState.briefState is GeminiStreamState.Streaming

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("gemini_brief_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            StudyFlowGlassCard(glowAccent = true) {
                Text("Generate High-Yield Study Brief", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Pick a syllabus lecture or enter any topic to stream structured revision notes and exam takeaways.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
                if (studyState.subjects.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(studyState.subjects, key = { it.id }) { subject ->
                            FilterChip(
                                selected = subject.id == selectedSubjectId,
                                onClick = { selectedSubjectId = subject.id },
                                label = { Text(subject.name, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                            )
                        }
                    }
                }
                if (matchingLectures.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(matchingLectures, key = { it.id }) { lecture ->
                            AssistChip(
                                onClick = { topicInput = lecture.title },
                                label = { Text(lecture.title, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                            )
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = topicInput,
                    onValueChange = { topicInput = it },
                    label = { Text("Lecture or Concept Topic") },
                    placeholder = { Text("e.g., Dijkstra's Algorithm or Cellular Respiration") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("gemini_brief_topic_input")
                )
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = {
                        viewModel.generateConceptBrief(
                            subjectName = selectedSubject?.name ?: "",
                            topicTitle = topicInput,
                            syllabusContext = syllabusContext
                        )
                    },
                    enabled = !isBusy && topicInput.isNotBlank(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("gemini_generate_brief_button")
                ) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (isBusy) "Generating Brief…" else "Generate Study Brief")
                }
            }
        }

        when (val st = aiState.briefState) {
            is GeminiStreamState.Loading -> {
                item {
                    StudyFlowGlassCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = ElectricBlueBright)
                            Spacer(Modifier.width(12.dp))
                            Text("Crafting your study brief…", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                        }
                    }
                }
            }
            is GeminiStreamState.Streaming -> {
                item {
                    StudyFlowGlassCard {
                        Text(aiState.briefTopic, style = MaterialTheme.typography.titleMedium, color = ElectricBlueBright)
                        Spacer(Modifier.height(8.dp))
                        Text(st.text, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                        Spacer(Modifier.height(10.dp))
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(3.dp), color = ElectricBlueBright)
                    }
                }
            }
            is GeminiStreamState.Success -> {
                item {
                    StudyFlowGlassCard(glowAccent = true) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                if (aiState.briefSubjectName.isNotBlank()) {
                                    Text(aiState.briefSubjectName, style = MaterialTheme.typography.labelSmall, color = CyanPulse)
                                }
                                Text(aiState.briefTopic, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                            }
                            FilledTonalButton(
                                onClick = {
                                    onSaveNote(
                                        "Brief: ${aiState.briefTopic}".take(120),
                                        st.text,
                                        selectedSubjectId
                                    )
                                },
                                modifier = Modifier.testTag("gemini_save_brief_note_button")
                            ) {
                                Icon(Icons.Rounded.BookmarkAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Save Note")
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Text(st.text, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                    }
                }
            }
            is GeminiStreamState.Error -> {
                item { GeminiErrorBanner(st.message) }
            }
            is GeminiStreamState.Idle -> Unit
        }
    }
}

@Composable
private fun QuizLabPane(
    studyState: StudyFlowUiState,
    aiState: GeminiStudyUiState,
    viewModel: GeminiStudyViewModel
) {
    var selectedSubjectId by remember(studyState.subjects) {
        mutableStateOf(studyState.subjects.firstOrNull()?.id ?: "")
    }
    var topicInput by remember { mutableStateOf("") }
    var difficulty by remember { mutableStateOf("Exam Ready") }
    val difficulties = listOf("Foundations", "Exam Ready", "Challenge")

    val selectedSubject = studyState.subjects.firstOrNull { it.id == selectedSubjectId }
    val isLoading = aiState.quizState is GeminiQuizState.Loading

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("gemini_quiz_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            StudyFlowGlassCard(glowAccent = true) {
                Text("Interactive Practice Quiz Lab", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Generate a structured 5-question multiple-choice quiz with instant explanations.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
                if (studyState.subjects.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(studyState.subjects, key = { it.id }) { subject ->
                            FilterChip(
                                selected = subject.id == selectedSubjectId,
                                onClick = {
                                    selectedSubjectId = subject.id
                                    if (topicInput.isBlank()) topicInput = subject.name
                                },
                                label = { Text(subject.name, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                            )
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = topicInput,
                    onValueChange = { topicInput = it },
                    label = { Text("Quiz Topic or Chapter") },
                    placeholder = { Text("e.g., Operating Systems Scheduling") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("gemini_quiz_topic_input")
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    difficulties.forEach { level ->
                        FilterChip(
                            selected = difficulty == level,
                            onClick = { difficulty = level },
                            label = { Text(level) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = {
                        viewModel.generateQuiz(
                            subjectName = selectedSubject?.name ?: "",
                            topic = topicInput,
                            difficulty = difficulty
                        )
                    },
                    enabled = !isLoading && topicInput.isNotBlank(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("gemini_generate_quiz_button")
                ) {
                    Icon(Icons.Rounded.Quiz, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (isLoading) "Generating Quiz…" else "Generate 5-Question Quiz")
                }
            }
        }

        when (val st = aiState.quizState) {
            is GeminiQuizState.Loading -> {
                item {
                    StudyFlowGlassCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = ElectricBlueBright)
                            Spacer(Modifier.width(12.dp))
                            Text("Building structured practice questions…", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                        }
                    }
                }
            }
            is GeminiQuizState.Error -> {
                item { GeminiErrorBanner(st.message) }
            }
            is GeminiQuizState.Ready -> {
                item {
                    StudyFlowGlassCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(st.quiz.quizTitle, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                                Text(
                                    "Score: ${st.correctCount}/${st.quiz.questions.size} • Answered ${st.answeredCount}/${st.quiz.questions.size}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (st.isComplete) EmeraldSuccess else ElectricBlueBright
                                )
                            }
                            if (st.answeredCount > 0) {
                                TextButton(onClick = { viewModel.resetQuizAnswers() }) {
                                    Text("Retry")
                                }
                            }
                        }
                    }
                }

                itemsIndexed(st.quiz.questions) { qIdx, question ->
                    val chosen = st.selectedAnswers[qIdx]
                    StudyFlowGlassCard {
                        Text(
                            text = "Q${qIdx + 1}. ${question.question}",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = TextPrimary
                        )
                        Spacer(Modifier.height(10.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            question.options.forEachIndexed { oIdx, option ->
                                val isChosen = chosen == oIdx
                                val isCorrect = oIdx == question.correctIndex
                                val bg = when {
                                    chosen == null -> MidnightBlack.copy(alpha = 0.5f)
                                    isCorrect -> EmeraldSuccess.copy(alpha = 0.2f)
                                    isChosen -> CoralDanger.copy(alpha = 0.2f)
                                    else -> MidnightBlack.copy(alpha = 0.35f)
                                }
                                val border = when {
                                    chosen == null -> LocalStudyFlowColors.current.cardBorder
                                    isCorrect -> EmeraldSuccess
                                    isChosen -> CoralDanger
                                    else -> LocalStudyFlowColors.current.cardBorder.copy(alpha = 0.4f)
                                }
                                Surface(
                                    onClick = { viewModel.selectQuizAnswer(qIdx, oIdx) },
                                    shape = RoundedCornerShape(12.dp),
                                    color = bg,
                                    border = BorderStroke(1.dp, border),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "${('A' + oIdx)}.",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = ElectricBlueBright
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            text = option,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = TextPrimary,
                                            modifier = Modifier.weight(1f)
                                        )
                                        if (chosen != null && isCorrect) {
                                            Icon(Icons.Rounded.CheckCircle, contentDescription = "Correct", tint = EmeraldSuccess, modifier = Modifier.size(18.dp))
                                        } else if (isChosen && !isCorrect) {
                                            Icon(Icons.Rounded.Cancel, contentDescription = "Incorrect", tint = CoralDanger, modifier = Modifier.size(18.dp))
                                        }
                                    }
                                }
                            }
                        }
                        if (chosen != null && question.explanation.isNotBlank()) {
                            Spacer(Modifier.height(10.dp))
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = ElectricBlue.copy(alpha = 0.12f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "Explanation: ${question.explanation}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextPrimary,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }
                    }
                }
            }
            is GeminiQuizState.Idle -> Unit
        }
    }
}

@Composable
private fun GeminiErrorBanner(message: String) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = CoralDanger.copy(alpha = 0.16f),
        border = BorderStroke(1.dp, CoralDanger.copy(alpha = 0.55f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("gemini_error_banner")
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(Icons.Rounded.ErrorOutline, contentDescription = "Error", tint = CoralDanger)
            Spacer(Modifier.width(10.dp))
            Column {
                Text("Gemini Request Failed", style = MaterialTheme.typography.titleSmall, color = Color.White)
                Spacer(Modifier.height(2.dp))
                Text(message, style = MaterialTheme.typography.bodySmall, color = TextPrimary)
            }
        }
    }
}

private fun buildSyllabusContextSummary(state: StudyFlowUiState): String {
    val semName = state.viewingSemester?.name ?: "Active Semester"
    val subjectNames = state.subjects.take(8).joinToString(", ") { "${it.name} (${it.priority})" }
    val pendingSample = state.lectures.filter { !it.completed }.take(6).joinToString("; ") { it.title }
    val deadlineSample = state.upcomingDeadlines.take(4).joinToString("; ") { "${it.title} due ${it.dueDate}" }
    return buildString {
        append("Semester: $semName\n")
        append("Progress: ${state.completedLectures}/${state.totalLectures} lectures completed (${state.overallProgressPercent}%)\n")
        if (subjectNames.isNotBlank()) append("Subjects: $subjectNames\n")
        if (pendingSample.isNotBlank()) append("Next pending lectures: $pendingSample\n")
        if (deadlineSample.isNotBlank()) append("Upcoming deadlines: $deadlineSample\n")
        if (state.pendingRevisions.isNotEmpty()) append("Pending revisions: ${state.pendingRevisions.size}")
    }.trim()
}
