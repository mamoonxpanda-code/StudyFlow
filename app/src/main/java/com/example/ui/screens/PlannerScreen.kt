package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.example.data.local.StudyDaysMask
import com.example.data.local.SubjectPriority
import com.example.data.repository.DateUtils
import com.example.ui.components.*
import com.example.ui.theme.*
import com.example.ui.viewmodel.StudyFlowUiState
import com.example.ui.viewmodel.StudyFlowViewModel

private enum class PlannerMode(val label: String) {
    DAILY("Daily Plan"),
    WEEKLY("Weekly Plan")
}

@Composable
fun PlannerScreen(
    state: StudyFlowUiState,
    viewModel: StudyFlowViewModel,
    modifier: Modifier = Modifier
) {
    var mode by remember { mutableStateOf(PlannerMode.DAILY) }
    var showQuickSetupWizard by remember { mutableStateOf(false) }
    var showTargetDateDialog by remember { mutableStateOf(false) }

    val lectureMap = remember(state.lectures) { state.lectures.associateBy { it.id } }
    val subjectMap = remember(state.subjects) { state.subjects.associateBy { it.id } }

    val todayIso = state.todayIso
    val todayPlan = state.dailyPlans.firstOrNull { it.planDate == todayIso }
    val todayItems = state.todayPlannedLectures
    val todayDone = todayItems.count { it.completed }
    val studyMask = state.userProfile?.studyDaysMask ?: StudyDaysMask.DEFAULT_MON_TO_SAT
    val dailyTarget = state.userProfile?.dailyLectureTarget ?: 4

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("planner_screen_list"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 92.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Planner Hero Control Card
        item {
            StudyFlowGlassCard(glowAccent = true) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Smart Lecture Planner",
                            style = MaterialTheme.typography.headlineMedium,
                            color = TextPrimary
                        )
                        Text(
                            text = "Target date: ${state.activeSemester?.targetEndDate ?: "Not set"} • Auto midnight generation",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                    IconButton(
                        onClick = { showTargetDateDialog = true },
                        modifier = Modifier.testTag("edit_target_date_button")
                    ) {
                        Icon(Icons.Rounded.EditCalendar, contentDescription = "Edit target date", tint = ElectricBlueBright)
                    }
                }

                Spacer(Modifier.height(14.dp))

                // Daily Target Stepper + Quick Wizard
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text("Daily Lecture Target", style = MaterialTheme.typography.labelLarge, color = TextSecondary)
                        Text("Redistributes missed targets automatically", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalIconButton(
                            onClick = { viewModel.updateDailyTarget(dailyTarget - 1) },
                            modifier = Modifier.size(40.dp).testTag("decrease_target_button")
                        ) {
                            Icon(Icons.Rounded.Remove, contentDescription = "Decrease target")
                        }
                        Text(
                            text = "$dailyTarget",
                            style = MaterialTheme.typography.headlineMedium.copy(fontFamily = MonoFontFamily),
                            color = ElectricBlueBright
                        )
                        FilledTonalIconButton(
                            onClick = { viewModel.updateDailyTarget(dailyTarget + 1) },
                            modifier = Modifier.size(40.dp).testTag("increase_target_button")
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = "Increase target")
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))

                // Weekly Study Days selector (Mon-Sat default, Sun rest day)
                Text("Weekly Study Days (Tap to customize rest days)", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    StudyDaysMask.orderedDays.forEach { (bit, label) ->
                        val enabled = (studyMask and bit) != 0
                        Surface(
                            onClick = { viewModel.toggleStudyDay(bit) },
                            shape = RoundedCornerShape(10.dp),
                            color = if (enabled) ElectricBlue.copy(alpha = 0.22f) else MidnightBlack.copy(alpha = 0.5f),
                            border = BorderStroke(
                                1.dp,
                                if (enabled) ElectricBlue else LocalStudyFlowColors.current.cardBorder
                            ),
                            modifier = Modifier.heightIn(min = 40.dp)
                        ) {
                            Box(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (enabled) ElectricBlueBright else TextMuted
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = { viewModel.generateOrRecalculatePlan(forceRecalculate = true) },
                        enabled = !state.isGeneratingPlan,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("recalculate_plan_button")
                    ) {
                        if (state.isGeneratingPlan) {
                            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                            Spacer(Modifier.width(8.dp))
                            Text("Planning...")
                        } else {
                            Icon(Icons.Rounded.AutoMode, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Recalculate Plan")
                        }
                    }
                    OutlinedButton(
                        onClick = { showQuickSetupWizard = true },
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, CyanPulse.copy(alpha = 0.55f)),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("quick_blueprint_button")
                    ) {
                        Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Quick Setup")
                    }
                }
            }
        }

        // Daily vs Weekly Segmented Switcher
        item {
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                PlannerMode.entries.forEachIndexed { idx, option ->
                    SegmentedButton(
                        selected = mode == option,
                        onClick = { mode = option },
                        shape = SegmentedButtonDefaults.itemShape(idx, PlannerMode.entries.size),
                        modifier = Modifier.testTag("planner_mode_${option.name.lowercase()}")
                    ) {
                        Text(option.label)
                    }
                }
            }
        }

        if (mode == PlannerMode.DAILY) {
            // Today's Summary & Progress
            item {
                StudyFlowGlassCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "Today • ${DateUtils.shortLabel(todayIso)}",
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary
                            )
                            Text(
                                text = if (todayPlan?.recalculated == true) "Adjusted for remaining workload & deadlines" else "Scheduled from your active syllabus",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                        }
                        Text(
                            text = "$todayDone/${todayItems.size}",
                            style = MaterialTheme.typography.headlineMedium.copy(fontFamily = MonoFontFamily),
                            color = ElectricBlueBright
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    val pct = if (todayItems.isEmpty()) 0f else todayDone.toFloat() / todayItems.size.toFloat()
                    AnimatedGlowProgressBar(progress = pct)
                }
            }

            if (todayItems.isEmpty()) {
                item {
                    StudyFlowEmptyState(
                        icon = Icons.Rounded.EventNote,
                        title = if (state.pendingLectures == 0) "All Lectures Completed!" else "No Lectures Planned Today",
                        subtitle = if (state.pendingLectures == 0) {
                            "Add subjects and lectures in Syllabus or use Quick Setup to scaffold your semester."
                        } else {
                            "Tap 'Recalculate Plan' to distribute your ${state.pendingLectures} pending lectures across remaining study days."
                        },
                        actionLabel = if (state.pendingLectures == 0) "Quick Setup Wizard" else "Generate Today's Plan",
                        onAction = {
                            if (state.pendingLectures == 0) showQuickSetupWizard = true
                            else viewModel.generateOrRecalculatePlan(true)
                        }
                    )
                }
            } else {
                items(todayItems, key = { it.id }) { planned ->
                    val lec = lectureMap[planned.lectureId]
                    val sub = subjectMap[planned.subjectId]
                    val subColor = parseColorSafe(sub?.colorHex ?: "#00A3FF")

                    StudyFlowGlassCard(
                        glowAccent = planned.carriedOver && !planned.completed,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        modifier = Modifier.testTag("planned_lecture_card_${planned.id}")
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AnimatedLectureCheckbox(
                                checked = planned.completed,
                                onCheckedChange = { checked ->
                                    viewModel.togglePlannedLectureCompleted(planned, checked)
                                },
                                testTag = "planner_check_${planned.id}"
                            )
                            Spacer(Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(subColor)
                                    )
                                    Text(
                                        text = sub?.name ?: "Subject",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = subColor
                                    )
                                    if (planned.carriedOver && !planned.completed) {
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = AmberWarning.copy(alpha = 0.16f)
                                        ) {
                                            Text(
                                                "CARRIED OVER",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = AmberWarning,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = lec?.title ?: "Scheduled Lecture",
                                    style = MaterialTheme.typography.titleSmall.copy(
                                        textDecoration = if (planned.completed) TextDecoration.LineThrough else TextDecoration.None
                                    ),
                                    color = if (planned.completed) TextSecondary else TextPrimary
                                )
                                if (!lec?.durationLabel.isNullOrBlank()) {
                                    Text(
                                        text = "Ref: ${lec?.durationLabel}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = TextMuted
                                    )
                                }
                            }
                            if (sub != null) {
                                PriorityBadge(sub.priority)
                            }
                        }
                    }
                }
            }
        } else {
            // Weekly Plan View (next 7 days)
            val weekDates = (0..6).map { DateUtils.addDays(todayIso, it) }
            items(weekDates, key = { it }) { dateIso ->
                val dow = DateUtils.dayOfWeekIso1To7(dateIso)
                val isStudyDay = StudyDaysMask.isDayEnabled(studyMask, dow)
                val dayItems = state.plannedLectures.filter { it.planDate == dateIso }
                val dayDone = dayItems.count { it.completed }

                StudyFlowGlassCard(
                    glowAccent = dateIso == todayIso,
                    contentPadding = PaddingValues(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = if (dateIso == todayIso) "Today • ${DateUtils.shortLabel(dateIso)}" else DateUtils.shortLabel(dateIso),
                                style = MaterialTheme.typography.titleMedium,
                                color = if (dateIso == todayIso) ElectricBlueBright else TextPrimary
                            )
                            Text(
                                text = if (!isStudyDay) "Rest Day" else "${dayItems.size} lectures scheduled",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (!isStudyDay) TextMuted else TextSecondary
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (!isStudyDay) LocalStudyFlowColors.current.cardElevated else ElectricBlue.copy(alpha = 0.16f)
                        ) {
                            Text(
                                text = if (!isStudyDay) "REST" else "$dayDone/${dayItems.size}",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (!isStudyDay) TextMuted else ElectricBlueBright,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }
                    if (dayItems.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        dayItems.forEach { pl ->
                            val lec = lectureMap[pl.lectureId]
                            val sub = subjectMap[pl.subjectId]
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = if (pl.completed) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                                    contentDescription = null,
                                    tint = if (pl.completed) EmeraldSuccess else TextMuted,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "${sub?.name ?: ""}: ${lec?.title ?: "Lecture"}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (pl.completed) TextMuted else TextPrimary,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showTargetDateDialog) {
        var dateInput by remember { mutableStateOf(state.activeSemester?.targetEndDate ?: DateUtils.addDays(todayIso, 60)) }
        AlertDialog(
            onDismissRequest = { showTargetDateDialog = false },
            title = { Text("Target Completion Date") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "StudyFlow distributes remaining lectures evenly across your selected study days until this deadline.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    OutlinedTextField(
                        value = dateInput,
                        onValueChange = { dateInput = it },
                        label = { Text("YYYY-MM-DD") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("+30d" to 30, "+60d" to 60, "+90d" to 90).forEach { (lbl, days) ->
                            AssistChip(
                                onClick = { dateInput = DateUtils.addDays(todayIso, days) },
                                label = { Text(lbl) }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.updateTargetCompletionDate(dateInput)
                    showTargetDateDialog = false
                }) { Text("Apply & Recalculate") }
            },
            dismissButton = { TextButton(onClick = { showTargetDateDialog = false }) { Text("Cancel") } }
        )
    }

    if (showQuickSetupWizard) {
        QuickSyllabusPlannerWizardDialog(
            initialEndDate = state.activeSemester?.targetEndDate ?: DateUtils.addDays(todayIso, 60),
            onDismiss = { showQuickSetupWizard = false },
            onConfirm = { subjects, units, chapters, lectures, endDate, priority ->
                viewModel.scaffoldAndPlanSyllabus(subjects, units, chapters, lectures, endDate, priority)
                showQuickSetupWizard = false
            }
        )
    }
}

@Composable
private fun QuickSyllabusPlannerWizardDialog(
    initialEndDate: String,
    onDismiss: () -> Unit,
    onConfirm: (Int, Int, Int, Int, String, SubjectPriority) -> Unit
) {
    var subjects by remember { mutableStateOf("3") }
    var units by remember { mutableStateOf("2") }
    var chapters by remember { mutableStateOf("2") }
    var lectures by remember { mutableStateOf("3") }
    var targetDate by remember { mutableStateOf(initialEndDate) }
    var priority by remember { mutableStateOf(SubjectPriority.MEDIUM) }

    val totalPreview = (subjects.toIntOrNull() ?: 0) *
        (units.toIntOrNull() ?: 0) *
        (chapters.toIntOrNull() ?: 0) *
        (lectures.toIntOrNull() ?: 0)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Quick Syllabus & Plan Setup") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Generate structured syllabus entries and compute your daily lecture schedule automatically.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = subjects,
                        onValueChange = { subjects = it.filter(Char::isDigit).take(2) },
                        label = { Text("Subjects") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = units,
                        onValueChange = { units = it.filter(Char::isDigit).take(2) },
                        label = { Text("Units/Sub") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = chapters,
                        onValueChange = { chapters = it.filter(Char::isDigit).take(2) },
                        label = { Text("Chaps/Unit") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = lectures,
                        onValueChange = { lectures = it.filter(Char::isDigit).take(2) },
                        label = { Text("Lecs/Chap") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                OutlinedTextField(
                    value = targetDate,
                    onValueChange = { targetDate = it },
                    label = { Text("Target Completion Date (YYYY-MM-DD)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SubjectPriority.entries.forEach { p ->
                        FilterChip(selected = priority == p, onClick = { priority = p }, label = { Text(p.label) })
                    }
                }
                Text(
                    text = "Will create $totalPreview editable lectures and calculate daily targets.",
                    style = MaterialTheme.typography.labelMedium,
                    color = ElectricBlueBright
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onConfirm(
                        (subjects.toIntOrNull() ?: 1).coerceIn(1, 15),
                        (units.toIntOrNull() ?: 1).coerceIn(1, 10),
                        (chapters.toIntOrNull() ?: 1).coerceIn(1, 10),
                        (lectures.toIntOrNull() ?: 1).coerceIn(1, 20),
                        targetDate,
                        priority
                    )
                },
                enabled = totalPreview in 1..400
            ) { Text("Create & Plan") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
