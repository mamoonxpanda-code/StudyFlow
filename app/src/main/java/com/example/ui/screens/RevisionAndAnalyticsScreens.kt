package com.example.ui.screens

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.example.data.local.LectureEntity
import com.example.data.local.RevisionEntity
import com.example.data.repository.DateUtils
import com.example.domain.AnalyticsPdfExporter
import com.example.ui.components.*
import com.example.ui.theme.*
import com.example.ui.viewmodel.StudyFlowUiState
import com.example.ui.viewmodel.StudyFlowViewModel
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Locale

private enum class RevisionTab(val label: String) {
    PENDING("Pending"),
    HISTORY("History")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RevisionCenterScreen(
    state: StudyFlowUiState,
    viewModel: StudyFlowViewModel,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    var selectedTab by remember { mutableStateOf(RevisionTab.PENDING) }
    var showAddDialog by remember { mutableStateOf(false) }
    var editingRevision by remember { mutableStateOf<RevisionEntity?>(null) }
    var confirmDeleteRev by remember { mutableStateOf<RevisionEntity?>(null) }

    val subjectMap = remember(state.subjects) { state.subjects.associateBy { it.id } }
    val visibleList = if (selectedTab == RevisionTab.PENDING) state.pendingRevisions else state.completedRevisions

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("Revision Center") },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("revision_back_button")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showAddDialog = true },
                containerColor = ElectricBlue,
                contentColor = MidnightBlack,
                modifier = Modifier.testTag("add_revision_fab")
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "Schedule manual revision")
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
                StudyFlowGlassCard(glowAccent = true) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Manual Revision Queue", style = MaterialTheme.typography.titleLarge, color = TextPrimary)
                            Text(
                                "You control every revision date — reminders notify you when revisions are due.",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                        }
                        AnimatedCounterText(
                            targetValue = state.pendingRevisions.size,
                            style = MaterialTheme.typography.displayMedium,
                            color = IndigoAccent
                        )
                    }
                }
            }

            item {
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    RevisionTab.entries.forEachIndexed { idx, tab ->
                        SegmentedButton(
                            selected = selectedTab == tab,
                            onClick = { selectedTab = tab },
                            shape = SegmentedButtonDefaults.itemShape(idx, RevisionTab.entries.size)
                        ) {
                            Text("${tab.label} (${if (tab == RevisionTab.PENDING) state.pendingRevisions.size else state.completedRevisions.size})")
                        }
                    }
                }
            }

            if (visibleList.isEmpty()) {
                item {
                    StudyFlowEmptyState(
                        icon = Icons.Rounded.HistoryEdu,
                        title = if (selectedTab == RevisionTab.PENDING) "No Pending Revisions" else "No Revision History Yet",
                        subtitle = if (selectedTab == RevisionTab.PENDING) {
                            "Select any lecture and pick your preferred revision date manually."
                        } else {
                            "Completed revisions will appear here as a permanent record."
                        },
                        actionLabel = if (selectedTab == RevisionTab.PENDING) "Schedule Revision" else null,
                        onAction = if (selectedTab == RevisionTab.PENDING) { { showAddDialog = true } } else null
                    )
                }
            } else {
                items(visibleList, key = { it.id }) { rev ->
                    val sub = subjectMap[rev.subjectId]
                    val isDue = !rev.completed && rev.scheduledDate <= state.todayIso
                    StudyFlowGlassCard(
                        glowAccent = isDue,
                        contentPadding = PaddingValues(12.dp)
                    ) {
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            AnimatedLectureCheckbox(
                                checked = rev.completed,
                                onCheckedChange = { viewModel.toggleRevisionCompleted(rev, it) }
                            )
                            Spacer(Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        text = rev.lectureTitle,
                                        style = MaterialTheme.typography.titleSmall.copy(
                                            textDecoration = if (rev.completed) TextDecoration.LineThrough else TextDecoration.None
                                        ),
                                        color = if (rev.completed) TextMuted else TextPrimary
                                    )
                                    if (isDue) {
                                        Surface(shape = RoundedCornerShape(6.dp), color = CoralDanger.copy(alpha = 0.18f)) {
                                            Text("DUE", style = MaterialTheme.typography.labelSmall, color = CoralDanger, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                                        }
                                    }
                                }
                                Text(
                                    text = "${sub?.name ?: "Subject"} • ${DateUtils.shortLabel(rev.scheduledDate)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary
                                )
                                if (rev.notes.isNotBlank()) {
                                    Text(rev.notes, style = MaterialTheme.typography.labelSmall, color = TextMuted)
                                }
                            }
                            IconButton(onClick = { editingRevision = rev }) {
                                Icon(Icons.Rounded.Edit, contentDescription = "Edit revision", tint = TextSecondary, modifier = Modifier.size(18.dp))
                            }
                            IconButton(onClick = { confirmDeleteRev = rev }) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete revision", tint = CoralDanger, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog || editingRevision != null) {
        RevisionEditorDialog(
            existing = editingRevision,
            lectures = state.lectures,
            onDismiss = {
                showAddDialog = false
                editingRevision = null
            },
            onSave = { lecture, dateIso, notes ->
                viewModel.scheduleRevision(editingRevision, lecture, dateIso, notes)
                showAddDialog = false
                editingRevision = null
            }
        )
    }

    confirmDeleteRev?.let { rev ->
        AlertDialog(
            onDismissRequest = { confirmDeleteRev = null },
            title = { Text("Remove Revision") },
            text = { Text("Delete revision entry for '${rev.lectureTitle}'?") },
            confirmButton = {
                Button(
                    onClick = { viewModel.deleteRevision(rev); confirmDeleteRev = null },
                    colors = ButtonDefaults.buttonColors(containerColor = CoralDanger)
                ) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { confirmDeleteRev = null }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun RevisionEditorDialog(
    existing: RevisionEntity?,
    lectures: List<LectureEntity>,
    onDismiss: () -> Unit,
    onSave: (LectureEntity?, String, String) -> Unit
) {
    var selectedLecture by remember { mutableStateOf(lectures.firstOrNull()) }
    var dateIso by remember { mutableStateOf(existing?.scheduledDate ?: DateUtils.addDays(DateUtils.todayIso(), 1)) }
    var notes by remember { mutableStateOf(existing?.notes ?: "") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "Schedule Revision" else "Edit Revision") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (existing == null) {
                    if (lectures.isEmpty()) {
                        Text(
                            "Add lectures in the Syllabus tab first to mark them for revision.",
                            style = MaterialTheme.typography.bodySmall,
                            color = AmberWarning
                        )
                    } else {
                        Text("Select Lecture", style = MaterialTheme.typography.labelLarge, color = TextSecondary)
                        lectures.take(6).forEach { lec ->
                            FilterChip(
                                selected = selectedLecture?.id == lec.id,
                                onClick = { selectedLecture = lec },
                                label = { Text(lec.title.take(32)) }
                            )
                        }
                    }
                } else {
                    Text(existing.lectureTitle, style = MaterialTheme.typography.titleSmall, color = ElectricBlueBright)
                }
                OutlinedTextField(
                    value = dateIso,
                    onValueChange = { dateIso = it },
                    label = { Text("Revision Date (YYYY-MM-DD)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Notes (optional)") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(selectedLecture, dateIso, notes) },
                enabled = existing != null || selectedLecture != null
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

private enum class AnalyticsPeriod(val label: String) {
    DAILY("Daily"),
    WEEKLY("Weekly"),
    MONTHLY("Monthly")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudyAnalyticsScreen(
    state: StudyFlowUiState,
    viewModel: StudyFlowViewModel,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var period by remember { mutableStateOf(AnalyticsPeriod.WEEKLY) }
    var isExportingPdf by remember { mutableStateOf(false) }
    var exportStatus by remember { mutableStateOf<String?>(null) }

    val subjectStats = remember(state.subjects, state.lectures) {
        state.subjects.map { sub ->
            val lecs = state.lectures.filter { it.subjectId == sub.id }
            val done = lecs.count { it.completed }
            val pct = if (lecs.isEmpty()) 0 else ((done * 100f) / lecs.size).toInt()
            Triple(sub, done to lecs.size, pct)
        }
    }

    val chartPoints = remember(period, state.snapshots, state.todayIso, state.todayPlannedLectures) {
        val snapMap = state.snapshots.associateBy { it.snapshotDate }
        val dayFmt = SimpleDateFormat("EEE", Locale.US)
        val mdFmt = SimpleDateFormat("MM/dd", Locale.US)
        when (period) {
            AnalyticsPeriod.DAILY -> {
                val done = state.todayPlannedLectures.count { it.completed }
                val pending = state.todayPlannedLectures.count { !it.completed }
                listOf(
                    WeeklyBarPoint("Done", done),
                    WeeklyBarPoint("Pending", pending),
                    WeeklyBarPoint("Revs", state.completedRevisions.size)
                )
            }
            AnalyticsPeriod.WEEKLY -> {
                (6 downTo 0).map { back ->
                    val d = DateUtils.addDays(state.todayIso, -back)
                    val cur = snapMap[d]?.completedLectures ?: 0
                    val prev = snapMap[DateUtils.addDays(d, -1)]?.completedLectures ?: 0
                    WeeklyBarPoint(dayFmt.format(DateUtils.parseCalendar(d).time), (cur - prev).coerceAtLeast(0))
                }
            }
            AnalyticsPeriod.MONTHLY -> {
                (3 downTo 0).map { wk ->
                    val end = DateUtils.addDays(state.todayIso, -wk * 7)
                    val start = DateUtils.addDays(end, -6)
                    val endVal = snapMap[end]?.completedLectures ?: state.completedLectures
                    val startVal = snapMap[start]?.completedLectures ?: 0
                    WeeklyBarPoint("W${4 - wk} ${mdFmt.format(DateUtils.parseCalendar(end).time)}", (endVal - startVal).coerceAtLeast(0))
                }
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("Study Analytics") },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("analytics_back_button")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    FilledTonalButton(
                        onClick = {
                            scope.launch {
                                isExportingPdf = true
                                val res = viewModel.exportAnalyticsPdf(context)
                                isExportingPdf = false
                                res.onSuccess { file ->
                                    exportStatus = "Exported ${file.name}"
                                    val uri = AnalyticsPdfExporter.getShareUri(context, file)
                                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "application/pdf"
                                        putExtra(Intent.EXTRA_STREAM, uri)
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    runCatching {
                                        context.startActivity(Intent.createChooser(shareIntent, "Share StudyFlow Analytics PDF"))
                                    }
                                }.onFailure {
                                    exportStatus = "Export failed: ${it.localizedMessage}"
                                }
                            }
                        },
                        enabled = !isExportingPdf,
                        modifier = Modifier.padding(end = 8.dp).testTag("export_pdf_button")
                    ) {
                        if (isExportingPdf) {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Rounded.PictureAsPdf, contentDescription = "Export PDF", modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("PDF")
                        }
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
            if (exportStatus != null) {
                item {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = EmeraldSuccess.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, EmeraldSuccess.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(exportStatus!!, style = MaterialTheme.typography.bodySmall, color = EmeraldSuccess, modifier = Modifier.padding(12.dp))
                    }
                }
            }

            // Overall Semester Progress Ring + Breakdown
            item {
                StudyFlowGlassCard(glowAccent = true) {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        AnimatedCircularProgressRing(
                            progressPercent = state.overallProgressPercent,
                            size = 132.dp,
                            centerLabel = "Semester"
                        )
                        Spacer(Modifier.width(16.dp))
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(state.viewingSemester?.name ?: "Semester", style = MaterialTheme.typography.titleLarge, color = TextPrimary)
                            Text("Completed Lectures: ${state.completedLectures}", style = MaterialTheme.typography.bodyMedium, color = EmeraldSuccess)
                            Text("Pending Lectures: ${state.pendingLectures}", style = MaterialTheme.typography.bodyMedium, color = AmberWarning)
                            Text("Revisions Completed: ${state.completedRevisions.size}", style = MaterialTheme.typography.bodySmall, color = IndigoAccent)
                        }
                    }
                }
            }

            // Period Selector (Daily / Weekly / Monthly)
            item {
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    AnalyticsPeriod.entries.forEachIndexed { idx, p ->
                        SegmentedButton(
                            selected = period == p,
                            onClick = { period = p },
                            shape = SegmentedButtonDefaults.itemShape(idx, AnalyticsPeriod.entries.size)
                        ) { Text(p.label) }
                    }
                }
            }

            // Chart Card
            item {
                StudyFlowGlassCard {
                    Text(
                        text = "${period.label} Lecture Completion Report",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary
                    )
                    Text(
                        text = "Measured strictly by completed lecture counts (no study-hour tracking)",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    Spacer(Modifier.height(14.dp))
                    AnimatedWeeklyProgressChart(points = chartPoints)
                }
            }

            // Subject-wise Performance
            item {
                SectionHeader(title = "Subject-Wise Performance")
            }

            if (subjectStats.isEmpty()) {
                item {
                    StudyFlowEmptyState(
                        icon = Icons.Rounded.BarChart,
                        title = "No Subject Analytics Yet",
                        subtitle = "Add subjects and mark lectures complete in Syllabus to visualize subject-wise mastery."
                    )
                }
            } else {
                items(subjectStats, key = { it.first.id }) { (subject, counts, pct) ->
                    val accent = parseColorSafe(subject.colorHex)
                    StudyFlowGlassCard(contentPadding = PaddingValues(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(subject.name, style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                                Text("${counts.first} of ${counts.second} lectures completed", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                PriorityBadge(subject.priority)
                                Text(
                                    "$pct%",
                                    style = MaterialTheme.typography.titleMedium.copy(fontFamily = MonoFontFamily),
                                    color = accent
                                )
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        AnimatedGlowProgressBar(progress = pct / 100f, accentColor = accent)
                    }
                }
            }
        }
    }
}
