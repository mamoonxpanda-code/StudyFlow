package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.example.data.local.*
import com.example.data.repository.DateUtils
import com.example.ui.components.*
import com.example.ui.theme.*
import com.example.ui.viewmodel.StudyFlowUiState
import com.example.ui.viewmodel.StudyFlowViewModel
import java.util.Calendar
import java.util.Locale

@Composable
fun CalendarScreen(
    state: StudyFlowUiState,
    viewModel: StudyFlowViewModel,
    modifier: Modifier = Modifier
) {
    val todayIso = state.todayIso
    val todayCal = remember(todayIso) { DateUtils.parseCalendar(todayIso) }

    var displayedYear by remember { mutableIntStateOf(todayCal.get(Calendar.YEAR)) }
    var displayedMonth by remember { mutableIntStateOf(todayCal.get(Calendar.MONTH)) }
    var selectedDateIso by remember { mutableStateOf(todayIso) }

    var showTaskDialog by remember { mutableStateOf(false) }
    var editingTask by remember { mutableStateOf<TaskEntity?>(null) }

    val plannedDates = remember(state.plannedLectures) { state.plannedLectures.map { it.planDate }.toSet() }
    val taskDates = remember(state.tasks) { state.tasks.filter { !it.completed }.map { it.dueDate }.toSet() }
    val revisionDates = remember(state.revisions) { state.revisions.filter { !it.completed }.map { it.scheduledDate }.toSet() }

    val lectureMap = remember(state.lectures) { state.lectures.associateBy { it.id } }
    val subjectMap = remember(state.subjects) { state.subjects.associateBy { it.id } }

    val selectedPlanned = remember(state.plannedLectures, selectedDateIso) {
        state.plannedLectures.filter { it.planDate == selectedDateIso }
    }
    val selectedTasks = remember(state.tasks, selectedDateIso) {
        state.tasks.filter { it.dueDate == selectedDateIso }
    }
    val selectedRevisions = remember(state.revisions, selectedDateIso) {
        state.revisions.filter { it.scheduledDate == selectedDateIso }
    }

    // Build month calendar grid (Monday-first)
    val calendarCells = remember(displayedYear, displayedMonth) {
        val cal = Calendar.getInstance().apply {
            set(Calendar.YEAR, displayedYear)
            set(Calendar.MONTH, displayedMonth)
            set(Calendar.DAY_OF_MONTH, 1)
        }
        val firstDow = when (cal.get(Calendar.DAY_OF_WEEK)) {
            Calendar.MONDAY -> 0
            Calendar.TUESDAY -> 1
            Calendar.WEDNESDAY -> 2
            Calendar.THURSDAY -> 3
            Calendar.FRIDAY -> 4
            Calendar.SATURDAY -> 5
            else -> 6
        }
        val daysInMonth = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
        val cells = mutableListOf<String?>()
        repeat(firstDow) { cells += null }
        for (day in 1..daysInMonth) {
            cells += String.format(Locale.US, "%04d-%02d-%02d", displayedYear, displayedMonth + 1, day)
        }
        while (cells.size % 7 != 0) { cells += null }
        cells
    }

    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("calendar_screen_list"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 92.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Monthly Calendar Card
            item {
                StudyFlowGlassCard(glowAccent = true) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = {
                            if (displayedMonth == 0) {
                                displayedMonth = 11; displayedYear--
                            } else displayedMonth--
                        }) {
                            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, contentDescription = "Previous month", tint = TextPrimary)
                        }
                        Text(
                            text = DateUtils.monthYearLabel(displayedYear, displayedMonth),
                            style = MaterialTheme.typography.titleLarge,
                            color = TextPrimary
                        )
                        IconButton(onClick = {
                            if (displayedMonth == 11) {
                                displayedMonth = 0; displayedYear++
                            } else displayedMonth++
                        }) {
                            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = "Next month", tint = TextPrimary)
                        }
                    }

                    Spacer(Modifier.height(8.dp))

                    // Day-of-week header
                    Row(modifier = Modifier.fillMaxWidth()) {
                        listOf("M", "T", "W", "T", "F", "S", "S").forEach { d ->
                            Text(
                                text = d,
                                style = MaterialTheme.typography.labelSmall,
                                color = TextMuted,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    Spacer(Modifier.height(8.dp))

                    // Weeks Grid
                    calendarCells.chunked(7).forEach { week ->
                        Row(modifier = Modifier.fillMaxWidth()) {
                            week.forEach { dateIso ->
                                if (dateIso == null) {
                                    Spacer(Modifier.weight(1f).height(46.dp))
                                } else {
                                    val isSelected = dateIso == selectedDateIso
                                    val isToday = dateIso == todayIso
                                    val dayNum = dateIso.takeLast(2).toIntOrNull() ?: 1
                                    val hasPlan = dateIso in plannedDates
                                    val hasTask = dateIso in taskDates
                                    val hasRev = dateIso in revisionDates

                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(46.dp)
                                            .padding(2.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(
                                                when {
                                                    isSelected -> ElectricBlue
                                                    isToday -> ElectricBlue.copy(alpha = 0.2f)
                                                    else -> Color.Transparent
                                                }
                                            )
                                            .clickable { selectedDateIso = dateIso },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                            Text(
                                                text = "$dayNum",
                                                style = MaterialTheme.typography.labelLarge.copy(
                                                    fontFamily = MonoFontFamily,
                                                    fontWeight = if (isSelected || isToday) FontWeight.Bold else FontWeight.Medium
                                                ),
                                                color = if (isSelected) Color(0xFF001426) else TextPrimary
                                            )
                                            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                                if (hasPlan) DotIndicator(if (isSelected) Color(0xFF001426) else ElectricBlueBright)
                                                if (hasTask) DotIndicator(if (isSelected) Color(0xFF001426) else AmberWarning)
                                                if (hasRev) DotIndicator(if (isSelected) Color(0xFF001426) else IndigoAccent)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    // Legend
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        LegendItem(ElectricBlueBright, "Lectures")
                        LegendItem(AmberWarning, "Tasks / Deadlines")
                        LegendItem(IndigoAccent, "Revisions")
                    }
                }
            }

            // Selected Day Header + Add Task/Deadline Button
            item {
                SectionHeader(
                    title = DateUtils.shortLabel(selectedDateIso),
                    actionLabel = "+ Add Task / Deadline",
                    onAction = { showTaskDialog = true }
                )
            }

            // Tasks & Deadlines on Selected Day
            if (selectedTasks.isNotEmpty()) {
                item {
                    Text("Tasks & Deadlines", style = MaterialTheme.typography.labelLarge, color = AmberWarning)
                }
                items(selectedTasks, key = { it.id }) { task ->
                    StudyFlowGlassCard(contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AnimatedLectureCheckbox(
                                checked = task.completed,
                                onCheckedChange = { viewModel.toggleTaskCompleted(task, it) },
                                testTag = "calendar_task_check_${task.id}"
                            )
                            Spacer(Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        text = task.title,
                                        style = MaterialTheme.typography.titleSmall.copy(
                                            textDecoration = if (task.completed) TextDecoration.LineThrough else TextDecoration.None
                                        ),
                                        color = if (task.completed) TextMuted else TextPrimary
                                    )
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = if (task.taskType == TaskType.EXAM.name) CoralDanger.copy(alpha = 0.2f) else ElectricBlue.copy(alpha = 0.16f)
                                    ) {
                                        Text(
                                            text = task.taskType,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (task.taskType == TaskType.EXAM.name) CoralDanger else ElectricBlueBright,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                                if (task.details.isNotBlank()) {
                                    Text(task.details, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                                }
                            }
                            IconButton(onClick = { editingTask = task }) {
                                Icon(Icons.Rounded.Edit, contentDescription = "Edit task", tint = TextSecondary, modifier = Modifier.size(18.dp))
                            }
                            IconButton(onClick = { viewModel.deleteTask(task) }) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete task", tint = CoralDanger, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }

            // Planned Lectures on Selected Day
            if (selectedPlanned.isNotEmpty()) {
                item {
                    Text("Planned Lectures", style = MaterialTheme.typography.labelLarge, color = ElectricBlueBright)
                }
                items(selectedPlanned, key = { it.id }) { pl ->
                    val lec = lectureMap[pl.lectureId]
                    val sub = subjectMap[pl.subjectId]
                    StudyFlowGlassCard(contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            AnimatedLectureCheckbox(
                                checked = pl.completed,
                                onCheckedChange = { viewModel.togglePlannedLectureCompleted(pl, it) }
                            )
                            Spacer(Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(sub?.name ?: "Subject", style = MaterialTheme.typography.labelSmall, color = ElectricBlueBright)
                                Text(
                                    text = lec?.title ?: "Lecture",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = if (pl.completed) TextMuted else TextPrimary
                                )
                            }
                        }
                    }
                }
            }

            // Revisions on Selected Day
            if (selectedRevisions.isNotEmpty()) {
                item {
                    Text("Scheduled Revisions", style = MaterialTheme.typography.labelLarge, color = IndigoAccent)
                }
                items(selectedRevisions, key = { it.id }) { rev ->
                    StudyFlowGlassCard(contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            AnimatedLectureCheckbox(
                                checked = rev.completed,
                                onCheckedChange = { viewModel.toggleRevisionCompleted(rev, it) }
                            )
                            Spacer(Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(rev.lectureTitle, style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                                if (rev.notes.isNotBlank()) {
                                    Text(rev.notes, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                                }
                            }
                        }
                    }
                }
            }

            if (selectedTasks.isEmpty() && selectedPlanned.isEmpty() && selectedRevisions.isEmpty()) {
                item {
                    StudyFlowEmptyState(
                        icon = Icons.Rounded.EventAvailable,
                        title = "Clear Day",
                        subtitle = "No lectures, revisions, or deadlines scheduled for ${DateUtils.shortLabel(selectedDateIso)}.",
                        actionLabel = "Add Task or Deadline",
                        onAction = { showTaskDialog = true }
                    )
                }
            }
        }

        FloatingActionButton(
            onClick = { showTaskDialog = true },
            containerColor = ElectricBlue,
            contentColor = Color(0xFF001426),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp)
                .testTag("calendar_add_task_fab")
        ) {
            Icon(Icons.Rounded.Add, contentDescription = "Create task or deadline")
        }
    }

    if (showTaskDialog || editingTask != null) {
        TaskEditorDialog(
            existing = editingTask,
            defaultDateIso = selectedDateIso,
            subjects = state.subjects,
            onDismiss = {
                showTaskDialog = false
                editingTask = null
            },
            onSave = { title, details, dueDate, type, priority, subId ->
                viewModel.addOrUpdateTask(editingTask, title, details, dueDate, type, priority, subId)
                showTaskDialog = false
                editingTask = null
            }
        )
    }
}

@Composable
private fun DotIndicator(color: Color) {
    Box(
        modifier = Modifier
            .size(4.dp)
            .clip(CircleShape)
            .background(color)
    )
}

@Composable
private fun LegendItem(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(color))
        Text(label, style = MaterialTheme.typography.labelSmall, color = TextSecondary)
    }
}

@Composable
private fun TaskEditorDialog(
    existing: TaskEntity?,
    defaultDateIso: String,
    subjects: List<SubjectEntity>,
    onDismiss: () -> Unit,
    onSave: (String, String, String, TaskType, SubjectPriority, String) -> Unit
) {
    var title by remember { mutableStateOf(existing?.title ?: "") }
    var details by remember { mutableStateOf(existing?.details ?: "") }
    var dueDate by remember { mutableStateOf(existing?.dueDate ?: defaultDateIso) }
    var type by remember { mutableStateOf(TaskType.fromRaw(existing?.taskType)) }
    var priority by remember { mutableStateOf(SubjectPriority.fromRaw(existing?.priority)) }
    var selectedSubjectId by remember { mutableStateOf(existing?.subjectId ?: "") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "Add Task or Deadline" else "Edit Entry") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Title *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("task_title_input")
                )
                OutlinedTextField(
                    value = details,
                    onValueChange = { details = it },
                    label = { Text("Notes / Details (optional)") },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = dueDate,
                    onValueChange = { dueDate = it },
                    label = { Text("Due Date (YYYY-MM-DD)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TaskType.entries.forEach { t ->
                        FilterChip(selected = type == t, onClick = { type = t }, label = { Text(t.label) })
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SubjectPriority.entries.forEach { p ->
                        FilterChip(selected = priority == p, onClick = { priority = p }, label = { Text(p.label) })
                    }
                }
                if (subjects.isNotEmpty()) {
                    Text("Link Subject (optional)", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(
                            selected = selectedSubjectId.isBlank(),
                            onClick = { selectedSubjectId = "" },
                            label = { Text("None") }
                        )
                        subjects.take(3).forEach { s ->
                            FilterChip(
                                selected = selectedSubjectId == s.id,
                                onClick = { selectedSubjectId = s.id },
                                label = { Text(s.name.take(10)) }
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(title, details, dueDate, type, priority, selectedSubjectId) },
                enabled = title.isNotBlank(),
                modifier = Modifier.testTag("save_task_button")
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
