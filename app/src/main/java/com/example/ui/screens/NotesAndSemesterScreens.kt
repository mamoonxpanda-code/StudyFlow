package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.*
import com.example.data.repository.DateUtils
import com.example.ui.components.*
import com.example.ui.theme.*
import com.example.ui.viewmodel.StudyFlowUiState
import com.example.ui.viewmodel.StudyFlowViewModel

private enum class NotesTab(val label: String) {
    NOTES("Notes"),
    BOOKMARKS("Bookmarks")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotesBookmarksScreen(
    state: StudyFlowUiState,
    viewModel: StudyFlowViewModel,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    var activeTab by remember { mutableStateOf(NotesTab.NOTES) }
    var search by remember { mutableStateOf("") }
    var subjectFilterId by remember { mutableStateOf("") }
    var showNoteDialog by remember { mutableStateOf(false) }
    var editingNote by remember { mutableStateOf<NoteEntity?>(null) }
    var confirmDeleteNote by remember { mutableStateOf<NoteEntity?>(null) }

    val subjectMap = remember(state.subjects) { state.subjects.associateBy { it.id } }
    val lectureMap = remember(state.lectures) { state.lectures.associateBy { it.id } }

    val filteredNotes = remember(state.notes, search, subjectFilterId) {
        val q = search.trim().lowercase()
        state.notes.filter { note ->
            val matchSub = subjectFilterId.isBlank() || note.subjectId == subjectFilterId
            val matchQuery = q.isBlank() ||
                note.title.lowercase().contains(q) ||
                note.content.lowercase().contains(q)
            matchSub && matchQuery
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("Notes & Bookmarks") },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("notes_back_button")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        },
        floatingActionButton = {
            if (activeTab == NotesTab.NOTES) {
                FloatingActionButton(
                    onClick = { showNoteDialog = true },
                    containerColor = ElectricBlue,
                    contentColor = MidnightBlack,
                    modifier = Modifier.testTag("add_note_fab")
                ) {
                    Icon(Icons.Rounded.NoteAdd, contentDescription = "Create note")
                }
            }
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 92.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    NotesTab.entries.forEachIndexed { idx, tab ->
                        SegmentedButton(
                            selected = activeTab == tab,
                            onClick = { activeTab = tab },
                            shape = SegmentedButtonDefaults.itemShape(idx, NotesTab.entries.size)
                        ) {
                            Text("${tab.label} (${if (tab == NotesTab.NOTES) state.notes.size else state.bookmarks.size})")
                        }
                    }
                }
            }

            if (activeTab == NotesTab.NOTES) {
                item {
                    OutlinedTextField(
                        value = search,
                        onValueChange = { search = it },
                        placeholder = { Text("Search notes...") },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = "Search notes") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (state.subjects.isNotEmpty()) {
                    item {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            item {
                                FilterChip(
                                    selected = subjectFilterId.isBlank(),
                                    onClick = { subjectFilterId = "" },
                                    label = { Text("All Subjects") }
                                )
                            }
                            items(state.subjects, key = { it.id }) { sub ->
                                FilterChip(
                                    selected = subjectFilterId == sub.id,
                                    onClick = { subjectFilterId = sub.id },
                                    label = { Text(sub.name) }
                                )
                            }
                        }
                    }
                }

                if (filteredNotes.isEmpty()) {
                    item {
                        StudyFlowEmptyState(
                            icon = Icons.Rounded.Description,
                            title = "No Notes Found",
                            subtitle = "Capture formulas, summaries, and exam highlights linked directly to your subjects and lectures.",
                            actionLabel = "Create Note",
                            onAction = { showNoteDialog = true }
                        )
                    }
                } else {
                    items(filteredNotes, key = { it.id }) { note ->
                        val sub = subjectMap[note.subjectId]
                        val lec = lectureMap[note.lectureId]
                        StudyFlowGlassCard(onClick = { editingNote = note }) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = note.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = TextPrimary,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                IconButton(onClick = { confirmDeleteNote = note }) {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete note", tint = CoralDanger, modifier = Modifier.size(18.dp))
                                }
                            }
                            if (sub != null || lec != null) {
                                Text(
                                    text = listOfNotNull(sub?.name, lec?.title).joinToString(" • "),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ElectricBlueBright
                                )
                                Spacer(Modifier.height(4.dp))
                            }
                            Text(
                                text = note.content.ifBlank { "(Empty note)" },
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            } else {
                // Bookmarks tab
                if (state.bookmarks.isEmpty()) {
                    item {
                        StudyFlowEmptyState(
                            icon = Icons.Rounded.BookmarkBorder,
                            title = "No Bookmarked Lectures",
                            subtitle = "Tap the bookmark icon beside any lecture in Syllabus to pin important topics here."
                        )
                    }
                } else {
                    items(state.bookmarks, key = { it.id }) { bm ->
                        val sub = subjectMap[bm.subjectId]
                        StudyFlowGlassCard(contentPadding = PaddingValues(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                    Icon(Icons.Rounded.Bookmark, contentDescription = null, tint = AmberWarning)
                                    Spacer(Modifier.width(10.dp))
                                    Column {
                                        Text(bm.lectureTitle, style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                                        Text(sub?.name ?: "Subject", style = MaterialTheme.typography.bodySmall, color = ElectricBlueBright)
                                    }
                                }
                                IconButton(onClick = { viewModel.deleteBookmark(bm) }) {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Remove bookmark", tint = CoralDanger)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showNoteDialog || editingNote != null) {
        NoteEditorDialog(
            existing = editingNote,
            subjects = state.subjects,
            lectures = state.lectures,
            onDismiss = { showNoteDialog = false; editingNote = null },
            onSave = { title, content, subId, chapId, lecId ->
                viewModel.saveNote(editingNote, title, content, subId, chapId, lecId)
                showNoteDialog = false
                editingNote = null
            }
        )
    }

    confirmDeleteNote?.let { note ->
        AlertDialog(
            onDismissRequest = { confirmDeleteNote = null },
            title = { Text("Delete Note") },
            text = { Text("Permanently delete '${note.title}'?") },
            confirmButton = {
                Button(
                    onClick = { viewModel.deleteNote(note); confirmDeleteNote = null },
                    colors = ButtonDefaults.buttonColors(containerColor = CoralDanger)
                ) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { confirmDeleteNote = null }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun NoteEditorDialog(
    existing: NoteEntity?,
    subjects: List<SubjectEntity>,
    lectures: List<LectureEntity>,
    onDismiss: () -> Unit,
    onSave: (String, String, String, String, String) -> Unit
) {
    var title by remember { mutableStateOf(existing?.title ?: "") }
    var content by remember { mutableStateOf(existing?.content ?: "") }
    var subjectId by remember { mutableStateOf(existing?.subjectId ?: "") }
    var lectureId by remember { mutableStateOf(existing?.lectureId ?: "") }

    val subjectLectures = remember(lectures, subjectId) {
        if (subjectId.isBlank()) lectures.take(4) else lectures.filter { it.subjectId == subjectId }.take(4)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "New Study Note" else "Edit Study Note") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Note Title *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = content,
                    onValueChange = { content = it },
                    label = { Text("Content") },
                    minLines = 4,
                    maxLines = 8,
                    modifier = Modifier.fillMaxWidth()
                )
                if (subjects.isNotEmpty()) {
                    Text("Subject Link", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        item {
                            FilterChip(selected = subjectId.isBlank(), onClick = { subjectId = ""; lectureId = "" }, label = { Text("None") })
                        }
                        items(subjects, key = { it.id }) { sub ->
                            FilterChip(
                                selected = subjectId == sub.id,
                                onClick = { subjectId = sub.id; lectureId = "" },
                                label = { Text(sub.name.take(14)) }
                            )
                        }
                    }
                }
                if (subjectLectures.isNotEmpty()) {
                    Text("Lecture Link (optional)", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        item {
                            FilterChip(selected = lectureId.isBlank(), onClick = { lectureId = "" }, label = { Text("None") })
                        }
                        items(subjectLectures, key = { it.id }) { lec ->
                            FilterChip(
                                selected = lectureId == lec.id,
                                onClick = { lectureId = lec.id; subjectId = lec.subjectId },
                                label = { Text(lec.title.take(16)) }
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val linkedChap = lectures.firstOrNull { it.id == lectureId }?.chapterId ?: ""
                    onSave(title, content, subjectId, linkedChap, lectureId)
                },
                enabled = title.isNotBlank()
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SemesterManagerScreen(
    state: StudyFlowUiState,
    viewModel: StudyFlowViewModel,
    onOpenAnalytics: () -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    var showNewSemesterDialog by remember { mutableStateOf(false) }
    var archivePreviousOnNew by remember { mutableStateOf(true) }

    val activeSemesters = state.semesters.filter { !it.archived }
    val archivedSemesters = state.semesters.filter { it.archived }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("Semester Manager") },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("semester_back_button")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Reset & Start Fresh Card
            item {
                StudyFlowGlassCard(glowAccent = true) {
                    Text("End Semester & Start Fresh", style = MaterialTheme.typography.titleLarge, color = TextPrimary)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "When a semester ends, StudyFlow archives your current semester with all syllabus, lectures, notes, and analytics preserved safely, then creates a clean new semester.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    Spacer(Modifier.height(14.dp))
                    Button(
                        onClick = { archivePreviousOnNew = true; showNewSemesterDialog = true },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("reset_semester_button")
                    ) {
                        Icon(Icons.Rounded.Archive, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Archive Current & Start New Semester")
                    }
                }
            }

            item { SectionHeader(title = "Active Semesters") }

            items(activeSemesters, key = { it.id }) { sem ->
                val isViewing = state.viewingSemester?.id == sem.id
                StudyFlowGlassCard(glowAccent = sem.active) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(sem.name, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                                if (sem.active) {
                                    Surface(shape = RoundedCornerShape(6.dp), color = EmeraldSuccess.copy(alpha = 0.18f)) {
                                        Text("ACTIVE", style = MaterialTheme.typography.labelSmall, color = EmeraldSuccess, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                                    }
                                }
                            }
                            Text(
                                "${sem.startDate} → ${sem.targetEndDate}",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                        }
                        if (!sem.active) {
                            FilledTonalButton(onClick = { viewModel.activateSemester(sem.id) }) { Text("Activate") }
                        } else if (!isViewing) {
                            FilledTonalButton(onClick = { viewModel.inspectSemester(null) }) { Text("Return") }
                        }
                    }
                }
            }

            item { SectionHeader(title = "Archived Semesters (${archivedSemesters.size})") }

            if (archivedSemesters.isEmpty()) {
                item {
                    StudyFlowEmptyState(
                        icon = Icons.Rounded.Inventory2,
                        title = "No Archived Semesters",
                        subtitle = "Archived semesters remain permanently accessible here so you never lose historical syllabus or reports."
                    )
                }
            } else {
                items(archivedSemesters, key = { it.id }) { sem ->
                    val isInspecting = state.viewingSemester?.id == sem.id
                    StudyFlowGlassCard(glowAccent = isInspecting) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(sem.name, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                                Text(
                                    "Archived • ${sem.startDate} → ${sem.targetEndDate}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = AmberWarning
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedButton(
                                    onClick = {
                                        viewModel.inspectSemester(sem.id)
                                        onOpenAnalytics()
                                    },
                                    border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.5f))
                                ) {
                                    Text("View Report")
                                }
                                TextButton(onClick = { viewModel.activateSemester(sem.id) }) {
                                    Text("Restore")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showNewSemesterDialog) {
        var semName by remember { mutableStateOf("") }
        var targetEnd by remember { mutableStateOf(DateUtils.addDays(DateUtils.todayIso(), 110)) }
        var examDate by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { showNewSemesterDialog = false },
            title = { Text("Start Fresh Semester") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Your current semester will be archived with all syllabus & progress records preserved. Your new semester starts with a clean syllabus.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    OutlinedTextField(
                        value = semName,
                        onValueChange = { semName = it },
                        label = { Text("New Semester Name (e.g. Spring 2027) *") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = targetEnd,
                        onValueChange = { targetEnd = it },
                        label = { Text("Target Completion Date (YYYY-MM-DD)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = examDate,
                        onValueChange = { examDate = it },
                        label = { Text("Exam Date (optional, YYYY-MM-DD)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.startNewSemester(semName, targetEnd, examDate, archivePreviousOnNew)
                        showNewSemesterDialog = false
                    },
                    enabled = semName.isNotBlank()
                ) { Text("Archive & Create") }
            },
            dismissButton = { TextButton(onClick = { showNewSemesterDialog = false }) { Text("Cancel") } }
        )
    }
}
