package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.*
import com.example.data.repository.DateUtils
import com.example.domain.DraftChapter
import com.example.domain.DraftUnit
import com.example.domain.ParsedSyllabusDraft
import com.example.ui.components.*
import com.example.ui.theme.*
import com.example.ui.viewmodel.StudyFlowUiState
import com.example.ui.viewmodel.StudyFlowViewModel
import kotlinx.coroutines.launch

private enum class LectureFilter(val label: String) {
    ALL("All"),
    PENDING("Pending"),
    COMPLETED("Completed")
}

@Composable
fun SyllabusScreen(
    state: StudyFlowUiState,
    viewModel: StudyFlowViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var searchQuery by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(LectureFilter.ALL) }

    val expandedSubjects = remember { mutableStateMapOf<String, Boolean>() }
    val expandedUnits = remember { mutableStateMapOf<String, Boolean>() }
    val expandedChapters = remember { mutableStateMapOf<String, Boolean>() }

    // Dialog states
    var showSubjectDialog by remember { mutableStateOf<SubjectEntity?>(null) }
    var addingNewSubject by remember { mutableStateOf(false) }

    var unitDialogParentSubjectId by remember { mutableStateOf<String?>(null) }
    var editingUnit by remember { mutableStateOf<UnitEntity?>(null) }

    var chapterDialogTarget by remember { mutableStateOf<Pair<String, String>?>(null) } // subjectId, unitId
    var editingChapter by remember { mutableStateOf<ChapterEntity?>(null) }

    var lectureDialogTarget by remember { mutableStateOf<Triple<String, String, String>?>(null) } // sub, unit, chap
    var editingLecture by remember { mutableStateOf<LectureEntity?>(null) }

    var revisionLectureTarget by remember { mutableStateOf<LectureEntity?>(null) }

    var confirmDeleteTitle by remember { mutableStateOf<String?>(null) }
    var confirmDeleteAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    var pdfDraftReview by remember { mutableStateOf<ParsedSyllabusDraft?>(null) }
    var isExtractingPdf by remember { mutableStateOf(false) }

    val pdfPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                isExtractingPdf = true
                pdfDraftReview = viewModel.extractPdfDraft(context, uri)
                isExtractingPdf = false
            }
        }
    }

    val bookmarkedLectureIds = remember(state.bookmarks) { state.bookmarks.map { it.lectureId }.toSet() }

    val filteredLectures = remember(state.lectures, searchQuery, filter) {
        val q = searchQuery.trim().lowercase()
        state.lectures.filter { lec ->
            val matchesFilter = when (filter) {
                LectureFilter.ALL -> true
                LectureFilter.PENDING -> !lec.completed
                LectureFilter.COMPLETED -> lec.completed
            }
            val matchesQuery = q.isBlank() ||
                lec.title.lowercase().contains(q) ||
                lec.description.lowercase().contains(q)
            matchesFilter && matchesQuery
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("syllabus_list"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 92.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header + Overall Progress Card
            item {
                StudyFlowGlassCard(glowAccent = true) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = state.viewingSemester?.name ?: "Syllabus",
                                style = MaterialTheme.typography.headlineMedium,
                                color = TextPrimary
                            )
                            Text(
                                text = "${state.completedLectures}/${state.totalLectures} lectures completed • ${state.totalSubjects} subjects",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                        }
                        Text(
                            text = "${state.overallProgressPercent}%",
                            style = MaterialTheme.typography.headlineLarge.copy(fontFamily = MonoFontFamily),
                            color = ElectricBlueBright
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    AnimatedGlowProgressBar(progress = state.overallProgressPercent / 100f)
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = { addingNewSubject = true },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("add_subject_button")
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Add Subject")
                        }
                        OutlinedButton(
                            onClick = { pdfPickerLauncher.launch(arrayOf("application/pdf")) },
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("upload_pdf_syllabus_button")
                        ) {
                            if (isExtractingPdf) {
                                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Rounded.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Import PDF")
                            }
                        }
                    }
                }
            }

            // Search + Filter Row
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Search subjects, units, chapters, lectures...") },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = "Search syllabus") },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = { searchQuery = "" }) {
                                    Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("syllabus_search_input")
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        LectureFilter.entries.forEach { option ->
                            FilterChip(
                                selected = filter == option,
                                onClick = { filter = option },
                                label = { Text(option.label) },
                                modifier = Modifier.testTag("syllabus_filter_${option.name.lowercase()}")
                            )
                        }
                    }
                }
            }

            if (state.subjects.isEmpty()) {
                item {
                    StudyFlowEmptyState(
                        icon = Icons.Rounded.MenuBook,
                        title = "Build Your Course Syllabus",
                        subtitle = "Organize any course into Subjects, Units, Chapters, and Lectures manually or by uploading a syllabus PDF.",
                        actionLabel = "Add First Subject",
                        onAction = { addingNewSubject = true }
                    )
                }
            } else {
                items(state.subjects, key = { it.id }) { subject ->
                    val subjectLectures = state.lectures.filter { it.subjectId == subject.id }
                    val subjectDone = subjectLectures.count { it.completed }
                    val subjectPct = if (subjectLectures.isEmpty()) 0 else ((subjectDone * 100f) / subjectLectures.size).toInt()
                    val subjectUnits = state.units.filter { it.subjectId == subject.id }
                    val isSubExpanded = expandedSubjects[subject.id] ?: (searchQuery.isNotBlank())
                    val subColor = parseColorSafe(subject.colorHex)

                    // Filter visibility when searching
                    val q = searchQuery.trim().lowercase()
                    val matchesSubject = q.isBlank() ||
                        subject.name.lowercase().contains(q) ||
                        subject.code.lowercase().contains(q) ||
                        filteredLectures.any { it.subjectId == subject.id }

                    if (matchesSubject) {
                        StudyFlowGlassCard(
                            glowAccent = subjectPct == 100 && subjectLectures.isNotEmpty(),
                            contentPadding = PaddingValues(14.dp),
                            modifier = Modifier.testTag("subject_card_${subject.id}")
                        ) {
                            // Subject Header
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { expandedSubjects[subject.id] = !isSubExpanded },
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(12.dp, 42.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(subColor)
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text(
                                            text = subject.name,
                                            style = MaterialTheme.typography.titleMedium,
                                            color = TextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        PriorityBadge(subject.priority)
                                    }
                                    Text(
                                        text = buildString {
                                            if (subject.code.isNotBlank()) append("${subject.code} • ")
                                            append("${subjectUnits.size} units • $subjectDone/${subjectLectures.size} lectures ($subjectPct%)")
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextSecondary
                                    )
                                }
                                Icon(
                                    imageVector = if (isSubExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                    contentDescription = "Toggle subject",
                                    tint = TextSecondary
                                )
                            }

                            Spacer(Modifier.height(10.dp))
                            AnimatedGlowProgressBar(
                                progress = subjectPct / 100f,
                                height = 6.dp,
                                accentColor = subColor
                            )

                            AnimatedVisibility(
                                visible = isSubExpanded,
                                enter = expandVertically() + fadeIn(),
                                exit = shrinkVertically() + fadeOut()
                            ) {
                                Column(modifier = Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    // Subject Action Row
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        FilledTonalButton(
                                            onClick = { unitDialogParentSubjectId = subject.id },
                                            shape = RoundedCornerShape(10.dp),
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                        ) {
                                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Add Unit")
                                        }
                                        Row {
                                            IconButton(onClick = { viewModel.moveSubject(subject.id, -1) }) {
                                                Icon(Icons.Rounded.ArrowUpward, contentDescription = "Move subject up", tint = TextSecondary, modifier = Modifier.size(18.dp))
                                            }
                                            IconButton(onClick = { viewModel.moveSubject(subject.id, 1) }) {
                                                Icon(Icons.Rounded.ArrowDownward, contentDescription = "Move subject down", tint = TextSecondary, modifier = Modifier.size(18.dp))
                                            }
                                            IconButton(onClick = { showSubjectDialog = subject }) {
                                                Icon(Icons.Rounded.Edit, contentDescription = "Edit subject", tint = ElectricBlue, modifier = Modifier.size(18.dp))
                                            }
                                            IconButton(onClick = {
                                                confirmDeleteTitle = "Delete subject '${subject.name}' and all its units, chapters, and lectures?"
                                                confirmDeleteAction = { viewModel.deleteSubject(subject) }
                                            }) {
                                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete subject", tint = CoralDanger, modifier = Modifier.size(18.dp))
                                            }
                                        }
                                    }

                                    if (subjectUnits.isEmpty()) {
                                        Text(
                                            text = "No units yet. Tap '+ Add Unit' to structure this subject.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = TextMuted
                                        )
                                    } else {
                                        subjectUnits.forEach { unit ->
                                            val unitLectures = state.lectures.filter { it.unitId == unit.id }
                                            val unitDone = unitLectures.count { it.completed }
                                            val unitPct = if (unitLectures.isEmpty()) 0 else ((unitDone * 100f) / unitLectures.size).toInt()
                                            val unitChapters = state.chapters.filter { it.unitId == unit.id }
                                            val isUnitExpanded = expandedUnits[unit.id] ?: true

                                            Surface(
                                                shape = RoundedCornerShape(14.dp),
                                                color = LocalStudyFlowColors.current.cardElevated.copy(alpha = 0.65f),
                                                border = BorderStroke(
                                                    1.dp,
                                                    if (unitPct == 100 && unitLectures.isNotEmpty()) EmeraldSuccess.copy(alpha = 0.55f)
                                                    else LocalStudyFlowColors.current.cardBorder.copy(alpha = 0.6f)
                                                )
                                            ) {
                                                Column(modifier = Modifier.padding(12.dp)) {
                                                    Row(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .clickable { expandedUnits[unit.id] = !isUnitExpanded },
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Column(modifier = Modifier.weight(1f)) {
                                                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                                Text(unit.title, style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                                                                if (unitPct == 100 && unitLectures.isNotEmpty()) {
                                                                    Icon(Icons.Rounded.Verified, contentDescription = "Unit completed", tint = EmeraldSuccess, modifier = Modifier.size(16.dp))
                                                                }
                                                            }
                                                            Text(
                                                                text = "${unitChapters.size} chapters • $unitDone/${unitLectures.size} lectures ($unitPct%)",
                                                                style = MaterialTheme.typography.labelSmall,
                                                                color = TextSecondary
                                                            )
                                                        }
                                                        IconButton(onClick = { chapterDialogTarget = subject.id to unit.id }) {
                                                            Icon(Icons.Rounded.AddCircleOutline, contentDescription = "Add chapter", tint = ElectricBlueBright, modifier = Modifier.size(20.dp))
                                                        }
                                                        IconButton(onClick = { editingUnit = unit }) {
                                                            Icon(Icons.Rounded.Edit, contentDescription = "Edit unit", tint = TextSecondary, modifier = Modifier.size(16.dp))
                                                        }
                                                        IconButton(onClick = {
                                                            confirmDeleteTitle = "Delete unit '${unit.title}' and its chapters?"
                                                            confirmDeleteAction = { viewModel.deleteUnit(unit) }
                                                        }) {
                                                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete unit", tint = CoralDanger, modifier = Modifier.size(16.dp))
                                                        }
                                                    }

                                                    AnimatedVisibility(visible = isUnitExpanded) {
                                                        Column(
                                                            modifier = Modifier.padding(top = 8.dp),
                                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                                        ) {
                                                            if (unitChapters.isEmpty()) {
                                                                Text(
                                                                    text = "No chapters yet. Tap + to add a chapter.",
                                                                    style = MaterialTheme.typography.bodySmall,
                                                                    color = TextMuted
                                                                )
                                                            }
                                                            unitChapters.forEach { chapter ->
                                                                val chapAllLectures = state.lectures.filter { it.chapterId == chapter.id }
                                                                val chapVisibleLectures = filteredLectures.filter { it.chapterId == chapter.id }
                                                                val chapDone = chapAllLectures.count { it.completed }
                                                                val chapPct = if (chapAllLectures.isEmpty()) 0 else ((chapDone * 100f) / chapAllLectures.size).toInt()
                                                                val isChapExpanded = expandedChapters[chapter.id] ?: true

                                                                Surface(
                                                                    shape = RoundedCornerShape(12.dp),
                                                                    color = MidnightBlack.copy(alpha = 0.55f),
                                                                    border = BorderStroke(
                                                                        1.dp,
                                                                        if (chapPct == 100 && chapAllLectures.isNotEmpty()) EmeraldSuccess.copy(alpha = 0.5f)
                                                                        else LocalStudyFlowColors.current.cardBorder.copy(alpha = 0.35f)
                                                                    )
                                                                ) {
                                                                    Column(modifier = Modifier.padding(10.dp)) {
                                                                        Row(
                                                                            modifier = Modifier
                                                                                .fillMaxWidth()
                                                                                .clickable { expandedChapters[chapter.id] = !isChapExpanded },
                                                                            verticalAlignment = Alignment.CenterVertically
                                                                        ) {
                                                                            Column(modifier = Modifier.weight(1f)) {
                                                                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                                                    Text(chapter.title, style = MaterialTheme.typography.titleSmall, color = ElectricBlueBright)
                                                                                    if (chapPct == 100 && chapAllLectures.isNotEmpty()) {
                                                                                        Text("DONE", style = MaterialTheme.typography.labelSmall, color = EmeraldSuccess)
                                                                                    }
                                                                                }
                                                                                Text(
                                                                                    "$chapDone/${chapAllLectures.size} lectures • $chapPct%",
                                                                                    style = MaterialTheme.typography.labelSmall,
                                                                                    color = TextMuted
                                                                                )
                                                                            }
                                                                            IconButton(onClick = {
                                                                                lectureDialogTarget = Triple(subject.id, unit.id, chapter.id)
                                                                            }) {
                                                                                Icon(Icons.Rounded.Add, contentDescription = "Add lecture", tint = CyanPulse, modifier = Modifier.size(18.dp))
                                                                            }
                                                                            IconButton(onClick = { editingChapter = chapter }) {
                                                                                Icon(Icons.Rounded.Edit, contentDescription = "Edit chapter", tint = TextSecondary, modifier = Modifier.size(15.dp))
                                                                            }
                                                                            IconButton(onClick = {
                                                                                confirmDeleteTitle = "Delete chapter '${chapter.title}' and its lectures?"
                                                                                confirmDeleteAction = { viewModel.deleteChapter(chapter) }
                                                                            }) {
                                                                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete chapter", tint = CoralDanger, modifier = Modifier.size(15.dp))
                                                                            }
                                                                        }

                                                                        AnimatedVisibility(visible = isChapExpanded) {
                                                                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                                                if (chapVisibleLectures.isEmpty()) {
                                                                                    Text(
                                                                                        text = if (chapAllLectures.isEmpty()) "No lectures yet. Tap + to add." else "No lectures match current filter.",
                                                                                        style = MaterialTheme.typography.bodySmall,
                                                                                        color = TextMuted,
                                                                                        modifier = Modifier.padding(vertical = 4.dp)
                                                                                    )
                                                                                }
                                                                                chapVisibleLectures.forEach { lecture ->
                                                                                    val isBookmarked = lecture.id in bookmarkedLectureIds
                                                                                    Row(
                                                                                        modifier = Modifier
                                                                                            .fillMaxWidth()
                                                                                            .clip(RoundedCornerShape(10.dp))
                                                                                            .background(
                                                                                                if (lecture.completed) EmeraldSuccess.copy(alpha = 0.08f)
                                                                                                else Color.Transparent
                                                                                            )
                                                                                            .padding(vertical = 2.dp),
                                                                                        verticalAlignment = Alignment.CenterVertically
                                                                                    ) {
                                                                                        AnimatedLectureCheckbox(
                                                                                            checked = lecture.completed,
                                                                                            onCheckedChange = { checked ->
                                                                                                viewModel.toggleLectureCompleted(lecture, checked)
                                                                                            },
                                                                                            testTag = "lecture_check_${lecture.id}"
                                                                                        )
                                                                                        Column(modifier = Modifier.weight(1f)) {
                                                                                            Text(
                                                                                                text = lecture.title,
                                                                                                style = MaterialTheme.typography.bodyMedium.copy(
                                                                                                    textDecoration = if (lecture.completed) TextDecoration.LineThrough else TextDecoration.None
                                                                                                ),
                                                                                                color = if (lecture.completed) TextSecondary else TextPrimary
                                                                                            )
                                                                                            val meta = listOfNotNull(
                                                                                                lecture.durationLabel.takeIf { it.isNotBlank() }?.let { "Ref: $it" },
                                                                                                lecture.description.takeIf { it.isNotBlank() }
                                                                                            ).joinToString(" • ")
                                                                                            if (meta.isNotBlank()) {
                                                                                                Text(
                                                                                                    text = meta,
                                                                                                    style = MaterialTheme.typography.labelSmall,
                                                                                                    color = TextMuted,
                                                                                                    maxLines = 1,
                                                                                                    overflow = TextOverflow.Ellipsis
                                                                                                )
                                                                                            }
                                                                                        }
                                                                                        IconButton(onClick = { viewModel.toggleBookmark(lecture) }) {
                                                                                            Icon(
                                                                                                imageVector = if (isBookmarked) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                                                                                                contentDescription = "Bookmark lecture",
                                                                                                tint = if (isBookmarked) AmberWarning else TextMuted,
                                                                                                modifier = Modifier.size(18.dp)
                                                                                            )
                                                                                        }
                                                                                        IconButton(onClick = { revisionLectureTarget = lecture }) {
                                                                                            Icon(
                                                                                                Icons.Rounded.HistoryEdu,
                                                                                                contentDescription = "Mark for revision",
                                                                                                tint = IndigoAccent,
                                                                                                modifier = Modifier.size(18.dp)
                                                                                            )
                                                                                        }
                                                                                        IconButton(onClick = { editingLecture = lecture }) {
                                                                                            Icon(
                                                                                                Icons.Rounded.MoreVert,
                                                                                                contentDescription = "Edit lecture",
                                                                                                tint = TextSecondary,
                                                                                                modifier = Modifier.size(18.dp)
                                                                                            )
                                                                                        }
                                                                                    }
                                                                                }
                                                                            }
                                                                        }
                                                                    }
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // --- DIALOGS ---

    if (addingNewSubject || showSubjectDialog != null) {
        SubjectEditorDialog(
            existing = showSubjectDialog,
            onDismiss = {
                addingNewSubject = false
                showSubjectDialog = null
            },
            onSave = { name, code, priority, colorHex, examDate ->
                viewModel.addOrUpdateSubject(showSubjectDialog, name, code, priority, colorHex, examDate)
                addingNewSubject = false
                showSubjectDialog = null
            }
        )
    }

    if (unitDialogParentSubjectId != null || editingUnit != null) {
        SimpleTitleDialog(
            dialogTitle = if (editingUnit == null) "Add Unit" else "Edit Unit",
            label = "Unit Title",
            initialValue = editingUnit?.title ?: "",
            onDismiss = {
                unitDialogParentSubjectId = null
                editingUnit = null
            },
            onSave = { title ->
                val subId = editingUnit?.subjectId ?: unitDialogParentSubjectId!!
                viewModel.addOrUpdateUnit(editingUnit, subId, title)
                unitDialogParentSubjectId = null
                editingUnit = null
            }
        )
    }

    if (chapterDialogTarget != null || editingChapter != null) {
        SimpleTitleDialog(
            dialogTitle = if (editingChapter == null) "Add Chapter" else "Edit Chapter",
            label = "Chapter Title",
            initialValue = editingChapter?.title ?: "",
            onDismiss = {
                chapterDialogTarget = null
                editingChapter = null
            },
            onSave = { title ->
                val subId = editingChapter?.subjectId ?: chapterDialogTarget!!.first
                val unitId = editingChapter?.unitId ?: chapterDialogTarget!!.second
                viewModel.addOrUpdateChapter(editingChapter, subId, unitId, title)
                chapterDialogTarget = null
                editingChapter = null
            }
        )
    }

    if (lectureDialogTarget != null || editingLecture != null) {
        LectureEditorDialog(
            existing = editingLecture,
            onDismiss = {
                lectureDialogTarget = null
                editingLecture = null
            },
            onSave = { title, desc, dur ->
                val subId = editingLecture?.subjectId ?: lectureDialogTarget!!.first
                val unitId = editingLecture?.unitId ?: lectureDialogTarget!!.second
                val chapId = editingLecture?.chapterId ?: lectureDialogTarget!!.third
                viewModel.addOrUpdateLecture(editingLecture, subId, unitId, chapId, title, desc, dur)
                lectureDialogTarget = null
                editingLecture = null
            },
            onDelete = editingLecture?.let { lec ->
                {
                    editingLecture = null
                    confirmDeleteTitle = "Delete lecture '${lec.title}'?"
                    confirmDeleteAction = { viewModel.deleteLecture(lec) }
                }
            },
            onMoveUp = editingLecture?.let { lec -> { viewModel.moveLecture(lec.chapterId, lec.id, -1) } },
            onMoveDown = editingLecture?.let { lec -> { viewModel.moveLecture(lec.chapterId, lec.id, 1) } }
        )
    }

    revisionLectureTarget?.let { lec ->
        ScheduleRevisionDialog(
            lectureTitle = lec.title,
            onDismiss = { revisionLectureTarget = null },
            onConfirm = { dateIso, notes ->
                viewModel.scheduleRevision(null, lec, dateIso, notes)
                revisionLectureTarget = null
            }
        )
    }

    pdfDraftReview?.let { draft ->
        PdfSyllabusReviewDialog(
            draft = draft,
            onDismiss = { pdfDraftReview = null },
            onConfirmImport = { editedDraft, priority ->
                viewModel.confirmImportSyllabusDraft(editedDraft, priority)
                pdfDraftReview = null
            }
        )
    }

    if (confirmDeleteTitle != null && confirmDeleteAction != null) {
        AlertDialog(
            onDismissRequest = {
                confirmDeleteTitle = null
                confirmDeleteAction = null
            },
            title = { Text("Confirm Deletion") },
            text = { Text(confirmDeleteTitle!!) },
            confirmButton = {
                Button(
                    onClick = {
                        confirmDeleteAction?.invoke()
                        confirmDeleteTitle = null
                        confirmDeleteAction = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CoralDanger)
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    confirmDeleteTitle = null
                    confirmDeleteAction = null
                }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun SubjectEditorDialog(
    existing: SubjectEntity?,
    onDismiss: () -> Unit,
    onSave: (String, String, SubjectPriority, String, String) -> Unit
) {
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var code by remember { mutableStateOf(existing?.code ?: "") }
    var priority by remember { mutableStateOf(SubjectPriority.fromRaw(existing?.priority)) }
    var colorHex by remember { mutableStateOf(existing?.colorHex ?: SubjectPalette.first()) }
    var examDate by remember { mutableStateOf(existing?.examDate ?: "") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "New Subject" else "Edit Subject") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Subject Name *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("subject_name_input")
                )
                OutlinedTextField(
                    value = code,
                    onValueChange = { code = it },
                    label = { Text("Course Code (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = examDate,
                    onValueChange = { examDate = it },
                    label = { Text("Subject Exam Date (YYYY-MM-DD, optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Priority", style = MaterialTheme.typography.labelLarge, color = TextSecondary)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SubjectPriority.entries.forEach { p ->
                        FilterChip(
                            selected = priority == p,
                            onClick = { priority = p },
                            label = { Text(p.label) }
                        )
                    }
                }
                Text("Accent Color", style = MaterialTheme.typography.labelLarge, color = TextSecondary)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SubjectPalette.forEach { hex ->
                        val c = parseColorSafe(hex)
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(c)
                                .clickable { colorHex = hex },
                            contentAlignment = Alignment.Center
                        ) {
                            if (colorHex == hex) {
                                Icon(Icons.Rounded.Check, contentDescription = null, tint = Color.Black, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(name, code, priority, colorHex, examDate) },
                enabled = name.isNotBlank(),
                modifier = Modifier.testTag("save_subject_button")
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun SimpleTitleDialog(
    dialogTitle: String,
    label: String,
    initialValue: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    var title by remember { mutableStateOf(initialValue) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(dialogTitle) },
        text = {
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text(label) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(onClick = { onSave(title) }, enabled = title.isNotBlank()) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun LectureEditorDialog(
    existing: LectureEntity?,
    onDismiss: () -> Unit,
    onSave: (String, String, String) -> Unit,
    onDelete: (() -> Unit)? = null,
    onMoveUp: (() -> Unit)? = null,
    onMoveDown: (() -> Unit)? = null
) {
    var title by remember { mutableStateOf(existing?.title ?: "") }
    var description by remember { mutableStateOf(existing?.description ?: "") }
    var durationLabel by remember { mutableStateOf(existing?.durationLabel ?: "") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "Add Lecture" else "Edit Lecture") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Lecture Title *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Description (optional)") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = durationLabel,
                    onValueChange = { durationLabel = it },
                    label = { Text("Reference Duration (e.g. 45m, reference only)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (existing != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row {
                            onMoveUp?.let {
                                TextButton(onClick = it) { Text("Move Up") }
                            }
                            onMoveDown?.let {
                                TextButton(onClick = it) { Text("Move Down") }
                            }
                        }
                        onDelete?.let {
                            TextButton(onClick = it, colors = ButtonDefaults.textButtonColors(contentColor = CoralDanger)) {
                                Text("Delete")
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onSave(title, description, durationLabel) }, enabled = title.isNotBlank()) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun ScheduleRevisionDialog(
    lectureTitle: String,
    onDismiss: () -> Unit,
    onConfirm: (String, String) -> Unit
) {
    var dateIso by remember { mutableStateOf(DateUtils.addDays(DateUtils.todayIso(), 1)) }
    var notes by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Schedule Manual Revision") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(lectureTitle, style = MaterialTheme.typography.titleSmall, color = ElectricBlueBright)
                OutlinedTextField(
                    value = dateIso,
                    onValueChange = { dateIso = it },
                    label = { Text("Revision Date (YYYY-MM-DD)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Tomorrow" to 1, "+3 Days" to 3, "+7 Days" to 7).forEach { (lbl, offset) ->
                        AssistChip(
                            onClick = { dateIso = DateUtils.addDays(DateUtils.todayIso(), offset) },
                            label = { Text(lbl) }
                        )
                    }
                }
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Focus Notes (optional)") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(dateIso, notes) }) { Text("Schedule") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun PdfSyllabusReviewDialog(
    draft: ParsedSyllabusDraft,
    onDismiss: () -> Unit,
    onConfirmImport: (ParsedSyllabusDraft, SubjectPriority) -> Unit
) {
    var subjectName by remember { mutableStateOf(draft.subjectName) }
    var subjectCode by remember { mutableStateOf(draft.subjectCode) }
    var priority by remember { mutableStateOf(SubjectPriority.MEDIUM) }
    var editableOutline by remember {
        mutableStateOf(
            buildString {
                draft.units.forEach { u ->
                    appendLine("UNIT: ${u.title}")
                    u.chapters.forEach { c ->
                        appendLine("CHAPTER: ${c.title}")
                        c.lectures.forEach { l -> appendLine("- $l") }
                    }
                }
            }.trim()
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Review Extracted PDF Syllabus") },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (draft.warnings.isNotEmpty()) {
                    Surface(
                        color = AmberWarning.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text(
                            text = draft.warnings.joinToString("\n"),
                            style = MaterialTheme.typography.bodySmall,
                            color = AmberWarning,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
                Text(
                    text = "Verify and edit the extracted hierarchy below before saving. Nothing is imported until you confirm.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
                OutlinedTextField(
                    value = subjectName,
                    onValueChange = { subjectName = it },
                    label = { Text("Subject Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = subjectCode,
                    onValueChange = { subjectCode = it },
                    label = { Text("Course Code (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SubjectPriority.entries.forEach { p ->
                        FilterChip(selected = priority == p, onClick = { priority = p }, label = { Text(p.label) })
                    }
                }
                OutlinedTextField(
                    value = editableOutline,
                    onValueChange = { editableOutline = it },
                    label = { Text("Editable Outline (UNIT: / CHAPTER: / - Lecture)") },
                    minLines = 8,
                    maxLines = 14,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val reparsed = parseEditedOutline(subjectName, subjectCode, editableOutline)
                    onConfirmImport(reparsed, priority)
                },
                enabled = subjectName.isNotBlank()
            ) { Text("Confirm & Import") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

private fun parseEditedOutline(subjectName: String, subjectCode: String, text: String): ParsedSyllabusDraft {
    data class MChap(val title: String, val lectures: MutableList<String> = mutableListOf())
    data class MUnit(val title: String, val chapters: MutableList<MChap> = mutableListOf())

    val units = mutableListOf<MUnit>()
    var curUnit: MUnit? = null
    var curChap: MChap? = null

    text.lines().map { it.trim() }.filter { it.isNotBlank() }.forEach { line ->
        when {
            line.startsWith("UNIT:", ignoreCase = true) -> {
                curUnit = MUnit(line.substringAfter(":").trim().ifBlank { "Unit ${units.size + 1}" })
                units += curUnit!!
                curChap = null
            }
            line.startsWith("CHAPTER:", ignoreCase = true) -> {
                if (curUnit == null) {
                    curUnit = MUnit("Unit 1")
                    units += curUnit!!
                }
                curChap = MChap(line.substringAfter(":").trim().ifBlank { "Chapter 1" })
                curUnit!!.chapters += curChap!!
            }
            else -> {
                if (curUnit == null) {
                    curUnit = MUnit("Unit 1")
                    units += curUnit!!
                }
                if (curChap == null) {
                    curChap = MChap("Chapter 1")
                    curUnit!!.chapters += curChap!!
                }
                val clean = line.removePrefix("-").removePrefix("•").trim()
                if (clean.isNotBlank()) curChap!!.lectures += clean
            }
        }
    }

    val finalUnits = units.map { u ->
        DraftUnit(
            title = u.title,
            chapters = u.chapters.ifEmpty { listOf(MChap("Chapter 1", mutableListOf("Lecture 1"))) }
                .map { c -> DraftChapter(c.title, c.lectures.ifEmpty { listOf("Lecture 1") }) }
        )
    }.ifEmpty {
        listOf(DraftUnit("Unit 1", listOf(DraftChapter("Chapter 1", listOf("Lecture 1")))))
    }

    return ParsedSyllabusDraft(subjectName, subjectCode, finalUnits, text)
}
