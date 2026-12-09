package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.TaskEntity
import com.example.data.repository.DateUtils
import com.example.domain.MotivationalQuotes
import com.example.ui.components.*
import com.example.ui.theme.*
import com.example.ui.viewmodel.StudyFlowUiState
import java.text.SimpleDateFormat
import java.util.Locale

@Composable
fun HomeDashboardScreen(
    state: StudyFlowUiState,
    onNavigateTab: (Int) -> Unit,
    onOpenGemini: () -> Unit,
    onOpenRevisions: () -> Unit,
    onOpenAnalytics: () -> Unit,
    onToggleTask: (TaskEntity, Boolean) -> Unit,
    onGeneratePlan: () -> Unit,
    onSyncNow: () -> Unit,
    modifier: Modifier = Modifier
) {
    val todayQuote = remember(state.todayIso) { MotivationalQuotes.quoteForToday(state.todayIso) }

    // Build real 7-day weekly progress graph from snapshots + today's actual completions
    val weeklyPoints = remember(state.snapshots, state.completedLectures, state.todayIso) {
        val snapMap = state.snapshots.associateBy { it.snapshotDate }
        val dayFmt = SimpleDateFormat("EEE", Locale.US)
        (6 downTo 0).map { back ->
            val date = DateUtils.addDays(state.todayIso, -back)
            val label = dayFmt.format(DateUtils.parseCalendar(date).time)
            val value = if (date == state.todayIso) {
                state.todayPlannedLectures.count { it.completed }.coerceAtLeast(
                    snapMap[date]?.completedLectures?.let { todayTotal ->
                        val prevTotal = snapMap[DateUtils.addDays(date, -1)]?.completedLectures ?: 0
                        (todayTotal - prevTotal).coerceAtLeast(0)
                    } ?: 0
                )
            } else {
                val cur = snapMap[date]?.completedLectures ?: 0
                val prev = snapMap[DateUtils.addDays(date, -1)]?.completedLectures ?: 0
                (cur - prev).coerceAtLeast(0)
            }
            WeeklyBarPoint(dayLabel = label, value = value)
        }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("home_dashboard_list"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header + Streak + Sync status
        item {
            StaggeredEntrance(0) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = state.viewingSemester?.name ?: "StudyFlow",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "Welcome, ${state.userProfile?.displayName?.substringBefore(" ") ?: "Scholar"}",
                            style = MaterialTheme.typography.headlineLarge,
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        // Study Streak Badge
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = AmberWarning.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, AmberWarning.copy(alpha = 0.45f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Rounded.LocalFireDepartment,
                                    contentDescription = "Study streak",
                                    tint = AmberWarning,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = "${state.userProfile?.streakDays ?: 0}d",
                                    style = MaterialTheme.typography.labelLarge.copy(fontFamily = MonoFontFamily),
                                    color = AmberWarning
                                )
                            }
                        }

                        IconButton(
                            onClick = onSyncNow,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("home_sync_button")
                        ) {
                            if (state.isSyncing) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            } else {
                                Icon(
                                    Icons.Rounded.CloudSync,
                                    contentDescription = "Sync cloud data",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }
        }

        // Archived banner if viewing an archived semester
        if (state.isViewingArchived) {
            item {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = AmberWarning.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, AmberWarning.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Inventory2, contentDescription = null, tint = AmberWarning)
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = "Viewing archived semester (${state.viewingSemester?.name}). Open Semester Manager in More to switch back.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextPrimary
                        )
                    }
                }
            }
        }

        // Hero Progress Ring Card with futuristic backdrop
        item {
            StaggeredEntrance(1) {
                StudyFlowGlassCard(
                    glowAccent = true,
                    contentPadding = PaddingValues(0.dp)
                ) {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        Image(
                            painter = painterResource(id = R.drawable.img_studyflow_hero_1796795747713),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .matchParentSize()
                                .alpha(0.18f)
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(18.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AnimatedCircularProgressRing(
                                progressPercent = state.todayProgressPercent,
                                size = 136.dp,
                                strokeWidth = 12.dp,
                                centerLabel = if (state.todayPlannedLectures.isNotEmpty()) "Today" else "Overall"
                            )
                            Spacer(Modifier.width(18.dp))
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = "Today's Focus",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = TextPrimary
                                )
                                val doneToday = state.todayPlannedLectures.count { it.completed }
                                val totalToday = state.todayPlannedLectures.size
                                Text(
                                    text = if (totalToday > 0) {
                                        "$doneToday of $totalToday planned lectures completed"
                                    } else {
                                        "${state.completedLectures} of ${state.totalLectures} syllabus lectures completed"
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextSecondary
                                )
                                AnimatedGlowProgressBar(
                                    progress = state.overallProgressPercent / 100f,
                                    height = 7.dp
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "Overall Syllabus",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = TextMuted
                                    )
                                    Text(
                                        text = "${state.overallProgressPercent}%",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = ElectricBlueBright
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Exam Countdown Card (ONLY shown when an exam date is entered)
        val examDays = state.examCountdownDays
        if (examDays != null) {
            item {
                StaggeredEntrance(2) {
                    StudyFlowGlassCard(
                        glowAccent = true,
                        modifier = Modifier.testTag("exam_countdown_card")
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(CircleShape)
                                        .background(CoralDanger.copy(alpha = 0.16f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Rounded.Timer, contentDescription = "Exam countdown", tint = CoralDanger)
                                }
                                Spacer(Modifier.width(12.dp))
                                Column {
                                    Text(
                                        text = state.userProfile?.examTitle?.ifBlank { "Upcoming Exam" } ?: "Upcoming Exam",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = TextPrimary
                                    )
                                    Text(
                                        text = DateUtils.shortLabel(state.effectiveExamDate),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextSecondary
                                    )
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = CoralDanger.copy(alpha = 0.18f)
                            ) {
                                Text(
                                    text = when {
                                        examDays > 0 -> "$examDays days"
                                        examDays == 0 -> "Today!"
                                        else -> "Passed"
                                    },
                                    style = MaterialTheme.typography.titleMedium.copy(fontFamily = MonoFontFamily),
                                    color = CoralDanger,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Quick Access Strip
        item {
            StaggeredEntrance(2) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    item {
                        QuickAccessChip(
                            label = "Gemini AI",
                            icon = Icons.Rounded.AutoAwesome,
                            accent = ElectricBlueBright,
                            testTag = "home_quick_gemini",
                            onClick = onOpenGemini
                        )
                    }
                    item {
                        QuickAccessChip("Syllabus", Icons.Rounded.MenuBook, ElectricBlue) { onNavigateTab(1) }
                    }
                    item {
                        QuickAccessChip("Smart Plan", Icons.Rounded.AutoGraph, CyanPulse) { onGeneratePlan(); onNavigateTab(2) }
                    }
                    item {
                        QuickAccessChip("Revisions (${state.pendingRevisions.size})", Icons.Rounded.HistoryEdu, IndigoAccent) { onOpenRevisions() }
                    }
                    item {
                        QuickAccessChip("Analytics", Icons.Rounded.BarChart, EmeraldSuccess) { onOpenAnalytics() }
                    }
                    item {
                        QuickAccessChip("Calendar", Icons.Rounded.CalendarMonth, AmberWarning) { onNavigateTab(3) }
                    }
                }
            }
        }

        // Compact Statistics Grid (Subjects, Units, Chapters, Total Lectures, Completed, Pending, Pending Revisions)
        item {
            StaggeredEntrance(3) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionHeader(title = "Syllabus Overview", actionLabel = "Open Syllabus", onAction = { onNavigateTab(1) })
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CompactStatCard("Subjects", state.totalSubjects, Icons.Rounded.Class, ElectricBlue, Modifier.weight(1f))
                        CompactStatCard("Units", state.totalUnits, Icons.Rounded.FolderCopy, CyanPulse, Modifier.weight(1f))
                        CompactStatCard("Chapters", state.totalChapters, Icons.Rounded.BookmarkBorder, IndigoAccent, Modifier.weight(1f))
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CompactStatCard("Lectures", state.totalLectures, Icons.Rounded.PlayLesson, TextPrimary, Modifier.weight(1f))
                        CompactStatCard("Completed", state.completedLectures, Icons.Rounded.CheckCircle, EmeraldSuccess, Modifier.weight(1f))
                        CompactStatCard("Pending", state.pendingLectures, Icons.Rounded.PendingActions, AmberWarning, Modifier.weight(1f))
                    }
                    StudyFlowGlassCard(onClick = onOpenRevisions) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.EventRepeat, contentDescription = "Pending revisions", tint = IndigoAccent)
                                Spacer(Modifier.width(10.dp))
                                Column {
                                    Text("Pending Revisions", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                                    Text(
                                        text = if (state.pendingRevisions.isEmpty()) "All scheduled revisions complete" else "Tap to review your revision queue",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextSecondary
                                    )
                                }
                            }
                            AnimatedCounterText(
                                targetValue = state.pendingRevisions.size,
                                style = MaterialTheme.typography.headlineMedium,
                                color = IndigoAccent
                            )
                        }
                    }
                }
            }
        }

        // Weekly Progress Graph
        item {
            StaggeredEntrance(4) {
                StudyFlowGlassCard {
                    SectionHeader(title = "Weekly Activity", actionLabel = "Reports", onAction = onOpenAnalytics)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Lectures completed per day (last 7 days)",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    Spacer(Modifier.height(14.dp))
                    AnimatedWeeklyProgressChart(points = weeklyPoints)
                }
            }
        }

        // Today's Tasks Section
        item {
            StaggeredEntrance(5) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionHeader(title = "Today's Tasks", actionLabel = "Calendar", onAction = { onNavigateTab(3) })
                    if (state.todayTasks.isEmpty()) {
                        StudyFlowGlassCard {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.TaskAlt, contentDescription = null, tint = EmeraldSuccess)
                                Spacer(Modifier.width(12.dp))
                                Text(
                                    "No pending tasks due today. Stay focused on your planned lectures!",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextSecondary
                                )
                            }
                        }
                    } else {
                        state.todayTasks.take(5).forEach { task ->
                            StudyFlowGlassCard(contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    AnimatedLectureCheckbox(
                                        checked = task.completed,
                                        onCheckedChange = { onToggleTask(task, it) },
                                        testTag = "home_task_check_${task.id}"
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(task.title, style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                                        Text(
                                            text = "Due ${DateUtils.shortLabel(task.dueDate)}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = TextSecondary
                                        )
                                    }
                                    PriorityBadge(task.priority)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Upcoming Deadlines Section
        item {
            StaggeredEntrance(6) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionHeader(title = "Upcoming Deadlines", actionLabel = "Add", onAction = { onNavigateTab(3) })
                    if (state.upcomingDeadlines.isEmpty()) {
                        StudyFlowGlassCard {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.EventAvailable, contentDescription = null, tint = ElectricBlue)
                                Spacer(Modifier.width(12.dp))
                                Text(
                                    "No upcoming deadlines scheduled. Add exams or assignment deadlines in Calendar.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextSecondary
                                )
                            }
                        }
                    } else {
                        state.upcomingDeadlines.take(4).forEach { deadline ->
                            val daysLeft = DateUtils.daysBetween(state.todayIso, deadline.dueDate)
                            StudyFlowGlassCard(contentPadding = PaddingValues(14.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(deadline.title, style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                                        Text(
                                            text = "${deadline.taskType} • ${DateUtils.shortLabel(deadline.dueDate)}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = TextSecondary
                                        )
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = if (daysLeft <= 2) CoralDanger.copy(alpha = 0.18f) else ElectricBlue.copy(alpha = 0.16f)
                                    ) {
                                        Text(
                                            text = if (daysLeft == 0) "Today" else "${daysLeft}d left",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = if (daysLeft <= 2) CoralDanger else ElectricBlueBright,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Daily Motivational Quote Card
        item {
            StaggeredEntrance(7) {
                StudyFlowGlassCard {
                    Row(verticalAlignment = Alignment.Top) {
                        Icon(
                            Icons.Rounded.FormatQuote,
                            contentDescription = "Daily quote",
                            tint = ElectricBlue,
                            modifier = Modifier.size(26.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "DAILY FOCUS QUOTE",
                                style = MaterialTheme.typography.labelSmall,
                                color = ElectricBlueBright
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "\"$todayQuote\"",
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                color = TextPrimary
                            )
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun CompactStatCard(
    label: String,
    value: Int,
    icon: ImageVector,
    accent: Color,
    modifier: Modifier = Modifier
) {
    StudyFlowGlassCard(
        modifier = modifier,
        cornerRadius = 16.dp,
        contentPadding = PaddingValues(12.dp)
    ) {
        Icon(icon, contentDescription = label, tint = accent, modifier = Modifier.size(20.dp))
        Spacer(Modifier.height(8.dp))
        AnimatedCounterText(
            targetValue = value,
            style = MaterialTheme.typography.headlineMedium,
            color = TextPrimary
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun QuickAccessChip(
    label: String,
    icon: ImageVector,
    accent: Color,
    testTag: String? = null,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = LocalStudyFlowColors.current.cardSurface,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.42f)),
        modifier = Modifier
            .heightIn(min = 48.dp)
            .let { if (testTag != null) it.testTag(testTag) else it }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = label, tint = accent, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(label, style = MaterialTheme.typography.labelLarge, color = TextPrimary)
        }
    }
}
