package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.local.NotificationPreferenceEntity
import com.example.data.local.StudyDaysMask
import com.example.domain.AnalyticsPdfExporter
import com.example.ui.components.*
import com.example.ui.theme.*
import com.example.ui.viewmodel.StudyFlowUiState
import com.example.ui.viewmodel.StudyFlowViewModel
import com.example.worker.NotificationHelper
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class MoreDestination {
    HUB,
    GEMINI_ASSISTANT,
    REVISIONS,
    ANALYTICS,
    NOTES,
    SEMESTERS,
    SETTINGS
}

@Composable
fun MoreHubScreen(
    state: StudyFlowUiState,
    onNavigateSub: (MoreDestination) -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("more_hub_list"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            StudyFlowGlassCard(glowAccent = true, onClick = { onNavigateSub(MoreDestination.SETTINGS) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ProfileAvatar(
                        photoUrl = state.userProfile?.photoUrl ?: "",
                        name = state.userProfile?.displayName ?: "S"
                    )
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = state.userProfile?.displayName ?: "StudyFlow Scholar",
                            style = MaterialTheme.typography.titleLarge,
                            color = TextPrimary
                        )
                        Text(
                            text = state.userProfile?.email?.ifBlank { "Google Account Connected" } ?: "Google Account Connected",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = TextSecondary)
                }
            }
        }

        item {
            MoreMenuItem(
                icon = Icons.Rounded.AutoAwesome,
                accent = ElectricBlueBright,
                title = "Gemini Study Assistant",
                subtitle = "Tutor chat, photo Q&A, study briefs & interactive quizzes",
                testTag = "more_gemini_card",
                onClick = { onNavigateSub(MoreDestination.GEMINI_ASSISTANT) }
            )
        }
        item {
            MoreMenuItem(
                icon = Icons.Rounded.HistoryEdu,
                accent = IndigoAccent,
                title = "Revision Center",
                subtitle = "${state.pendingRevisions.size} pending • ${state.completedRevisions.size} completed",
                testTag = "more_revisions_card",
                onClick = { onNavigateSub(MoreDestination.REVISIONS) }
            )
        }
        item {
            MoreMenuItem(
                icon = Icons.Rounded.BarChart,
                accent = EmeraldSuccess,
                title = "Study Analytics",
                subtitle = "Daily, weekly & monthly reports • PDF export",
                testTag = "more_analytics_card",
                onClick = { onNavigateSub(MoreDestination.ANALYTICS) }
            )
        }
        item {
            MoreMenuItem(
                icon = Icons.Rounded.Description,
                accent = CyanPulse,
                title = "Notes & Bookmarks",
                subtitle = "${state.notes.size} notes • ${state.bookmarks.size} bookmarked lectures",
                testTag = "more_notes_card",
                onClick = { onNavigateSub(MoreDestination.NOTES) }
            )
        }
        item {
            MoreMenuItem(
                icon = Icons.Rounded.School,
                accent = AmberWarning,
                title = "Semester Manager",
                subtitle = "${state.semesters.size} semester(s) • Archive & start fresh",
                testTag = "more_semesters_card",
                onClick = { onNavigateSub(MoreDestination.SEMESTERS) }
            )
        }
        item {
            MoreMenuItem(
                icon = Icons.Rounded.Settings,
                accent = ElectricBlue,
                title = "Settings & Profile",
                subtitle = "Theme, notifications, study days, cloud backup & export",
                testTag = "more_settings_card",
                onClick = { onNavigateSub(MoreDestination.SETTINGS) }
            )
        }
    }
}

@Composable
private fun MoreMenuItem(
    icon: ImageVector,
    accent: Color,
    title: String,
    subtitle: String,
    testTag: String,
    onClick: () -> Unit
) {
    StudyFlowGlassCard(
        onClick = onClick,
        modifier = Modifier.testTag(testTag)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(accent.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = title, tint = accent, modifier = Modifier.size(24.dp))
            }
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
            }
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = TextSecondary)
        }
    }
}

@Composable
private fun ProfileAvatar(photoUrl: String, name: String) {
    if (photoUrl.isNotBlank()) {
        AsyncImage(
            model = photoUrl,
            contentDescription = "Profile photo",
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(54.dp)
                .clip(CircleShape)
        )
    } else {
        Box(
            modifier = Modifier
                .size(54.dp)
                .clip(CircleShape)
                .background(ElectricBlue.copy(alpha = 0.22f)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = name.take(1).uppercase(),
                style = MaterialTheme.typography.headlineMedium,
                color = ElectricBlueBright
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsProfileScreen(
    state: StudyFlowUiState,
    viewModel: StudyFlowViewModel,
    onSignOut: () -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var hasNotifPerm by remember { mutableStateOf(NotificationHelper.hasNotificationPermission(context)) }
    val notifPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotifPerm = granted
    }

    var showExamDialog by remember { mutableStateOf(false) }
    var showLogoutDialog by remember { mutableStateOf(false) }

    val prefs = state.notificationPrefs ?: NotificationPreferenceEntity(userId = viewModel.currentUserId)
    val user = state.userProfile
    val studyMask = user?.studyDaysMask ?: StudyDaysMask.DEFAULT_MON_TO_SAT
    val dailyTarget = user?.dailyLectureTarget ?: 4

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("Settings & Profile") },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("settings_back_button")) {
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
            // Google Account Card
            item {
                StudyFlowGlassCard(glowAccent = true) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ProfileAvatar(user?.photoUrl ?: "", user?.displayName ?: "S")
                        Spacer(Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(user?.displayName ?: "Student", style = MaterialTheme.typography.titleLarge, color = TextPrimary)
                            Text(user?.email ?: "", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                            Spacer(Modifier.height(4.dp))
                            Text("Google Account • Offline-First Sync Enabled", style = MaterialTheme.typography.labelSmall, color = EmeraldSuccess)
                        }
                    }
                }
            }

            // Theme Preferences
            item {
                StudyFlowGlassCard {
                    Text("Theme Preferences", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StudyFlowThemeVariant.entries.forEach { variant ->
                            FilterChip(
                                selected = state.themeVariant == variant,
                                onClick = { viewModel.updateThemeVariant(variant) },
                                label = { Text(variant.label.substringBefore(" ")) }
                            )
                        }
                    }
                }
            }

            // Study Target, Weekly Study Days & Exam Countdown
            item {
                StudyFlowGlassCard {
                    Text("Study Schedule & Exam Countdown", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Daily Lecture Target", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalIconButton(onClick = { viewModel.updateDailyTarget(dailyTarget - 1) }) {
                                Icon(Icons.Rounded.Remove, contentDescription = "Decrease")
                            }
                            Text("$dailyTarget", style = MaterialTheme.typography.titleLarge.copy(fontFamily = MonoFontFamily), color = ElectricBlueBright)
                            FilledTonalIconButton(onClick = { viewModel.updateDailyTarget(dailyTarget + 1) }) {
                                Icon(Icons.Rounded.Add, contentDescription = "Increase")
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        StudyDaysMask.orderedDays.forEach { (bit, label) ->
                            val enabled = (studyMask and bit) != 0
                            Surface(
                                onClick = { viewModel.toggleStudyDay(bit) },
                                shape = RoundedCornerShape(10.dp),
                                color = if (enabled) ElectricBlue.copy(alpha = 0.22f) else MidnightBlack.copy(alpha = 0.5f),
                                border = BorderStroke(1.dp, if (enabled) ElectricBlue else LocalStudyFlowColors.current.cardBorder)
                            ) {
                                Text(
                                    label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (enabled) ElectricBlueBright else TextMuted,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    OutlinedButton(
                        onClick = { showExamDialog = true },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Rounded.Timer, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            if (state.effectiveExamDate.isBlank()) "Set Exam Countdown Date"
                            else "Exam: ${user?.examTitle?.ifBlank { "Exam" }} (${state.effectiveExamDate})"
                        )
                    }
                }
            }

            // Notification Preferences (all 6 types + runtime permission)
            item {
                StudyFlowGlassCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Notifications & Reminders", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                        if (!hasNotifPerm && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            FilledTonalButton(
                                onClick = { notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
                            ) { Text("Allow") }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    NotificationToggleRow(
                        title = "Midnight Daily Lecture Plan",
                        subtitle = "Generates next day's plan at 12:00 AM (with offline fallback)",
                        checked = prefs.dailyPlanEnabled,
                        onCheckedChange = { viewModel.updateNotificationPrefs(context, prefs.copy(dailyPlanEnabled = it)) }
                    )
                    NotificationToggleRow(
                        title = "Pending Lecture Reminder",
                        subtitle = "Scheduled at ${prefs.pendingLectureHour}:00 daily",
                        checked = prefs.pendingLectureEnabled,
                        onCheckedChange = { viewModel.updateNotificationPrefs(context, prefs.copy(pendingLectureEnabled = it)) }
                    )
                    NotificationToggleRow(
                        title = "Revision Due Reminder",
                        subtitle = "Alerts at ${prefs.revisionDueHour}:00 when manual revisions are due",
                        checked = prefs.revisionDueEnabled,
                        onCheckedChange = { viewModel.updateNotificationPrefs(context, prefs.copy(revisionDueEnabled = it)) }
                    )
                    NotificationToggleRow(
                        title = "Upcoming Deadline Reminder",
                        subtitle = "Alerts within 48 hours of due dates & exams",
                        checked = prefs.deadlineEnabled,
                        onCheckedChange = { viewModel.updateNotificationPrefs(context, prefs.copy(deadlineEnabled = it)) }
                    )
                    NotificationToggleRow(
                        title = "Daily Progress Summary",
                        subtitle = "Evening recap at ${prefs.dailySummaryHour}:00",
                        checked = prefs.dailySummaryEnabled,
                        onCheckedChange = { viewModel.updateNotificationPrefs(context, prefs.copy(dailySummaryEnabled = it)) }
                    )
                    NotificationToggleRow(
                        title = "Missed Target Reminders (2x/day)",
                        subtitle = "Check-ins at ${prefs.missedTargetFirstHour}:00 & ${prefs.missedTargetSecondHour}:00 if pending",
                        checked = prefs.missedTargetEnabled,
                        onCheckedChange = { viewModel.updateNotificationPrefs(context, prefs.copy(missedTargetEnabled = it)) }
                    )
                }
            }

            // Cloud Sync, Manual Backup, Restore & Data Export
            item {
                StudyFlowGlassCard {
                    Text("Cloud Sync, Backup & Export", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = { viewModel.syncNow(silent = false) },
                            enabled = !state.isSyncing,
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("settings_sync_button")
                        ) {
                            Icon(Icons.Rounded.CloudSync, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Sync Now")
                        }
                        FilledTonalButton(
                            onClick = { viewModel.manualCloudBackup() },
                            enabled = !state.isSyncing,
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("settings_backup_button")
                        ) {
                            Icon(Icons.Rounded.Backup, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Backup")
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(
                            onClick = { viewModel.manualCloudRestore() },
                            enabled = !state.isSyncing,
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("settings_restore_button")
                        ) {
                            Icon(Icons.Rounded.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Restore")
                        }
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    viewModel.exportJsonBackup(context).onSuccess { file ->
                                        val uri = AnalyticsPdfExporter.getShareUri(context, file)
                                        val intent = Intent(Intent.ACTION_SEND).apply {
                                            type = "application/json"
                                            putExtra(Intent.EXTRA_STREAM, uri)
                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        }
                                        runCatching {
                                            context.startActivity(Intent.createChooser(intent, "Export StudyFlow Data JSON"))
                                        }
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("settings_export_json_button")
                        ) {
                            Icon(Icons.Rounded.FileDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Export JSON")
                        }
                    }

                    if (state.backups.isNotEmpty()) {
                        Spacer(Modifier.height(12.dp))
                        Text("Recent Cloud Backups", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
                        val fmt = remember { SimpleDateFormat("MMM d, HH:mm", Locale.US) }
                        state.backups.take(3).forEach { b ->
                            Text(
                                "• ${b.label} (${b.recordCount} records) — ${fmt.format(Date(b.backupAt))}",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextMuted,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        }
                    }
                }
            }

            // App Information & Logout
            item {
                StudyFlowGlassCard {
                    Text("About StudyFlow", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "StudyFlow v1.0 • Plan Smart. Study Better.\nOffline-first architecture with Room + Cloud Firestore and Gemini Study Assistant powered by Firebase AI Logic.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    Spacer(Modifier.height(14.dp))
                    Button(
                        onClick = { showLogoutDialog = true },
                        colors = ButtonDefaults.buttonColors(containerColor = CoralDanger, contentColor = Color.White),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("logout_button")
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Log Out")
                    }
                }
            }
        }
    }

    if (showExamDialog) {
        var title by remember { mutableStateOf(user?.examTitle ?: "") }
        var date by remember { mutableStateOf(user?.examDate ?: "") }
        AlertDialog(
            onDismissRequest = { showExamDialog = false },
            title = { Text("Exam Countdown") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Leave date empty to hide the exam countdown from your Home dashboard.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text("Exam Name (e.g. Finals)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = date,
                        onValueChange = { date = it },
                        label = { Text("Exam Date (YYYY-MM-DD)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.updateExamCountdown(title, date)
                    showExamDialog = false
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = {
                    viewModel.updateExamCountdown("", "")
                    showExamDialog = false
                }) { Text("Clear") }
            }
        )
    }

    if (showLogoutDialog) {
        AlertDialog(
            onDismissRequest = { showLogoutDialog = false },
            title = { Text("Log Out of StudyFlow?") },
            text = { Text("Your local data stays safely stored and your cloud data remains synced to your Google account.") },
            confirmButton = {
                Button(
                    onClick = {
                        showLogoutDialog = false
                        onSignOut()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CoralDanger)
                ) { Text("Log Out") }
            },
            dismissButton = { TextButton(onClick = { showLogoutDialog = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun NotificationToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = TextPrimary)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
