package com.example.worker

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.work.*
import com.example.data.local.StudyFlowDatabase
import com.example.data.local.TaskType
import com.example.data.remote.FirestoreCloudSyncManager
import com.example.data.repository.DateUtils
import com.example.data.repository.StudyFlowRepository
import com.example.domain.SmartLecturePlannerEngine
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import java.util.Calendar
import java.util.concurrent.TimeUnit

class MidnightPlanWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val uid = Firebase.auth.currentUser?.uid ?: return Result.success()
        val db = StudyFlowDatabase.getInstance(applicationContext)
        val repo = StudyFlowRepository(db, FirestoreCloudSyncManager(applicationContext, db))
        val engine = SmartLecturePlannerEngine(repo)

        val activeSem = db.semesterDao().getActiveSemester(uid) ?: return Result.success()
        val profile = db.userProfileDao().getUser(uid) ?: return Result.success()
        val today = DateUtils.todayIso()

        val result = engine.generateOrRecalculatePlan(
            userId = uid,
            semester = activeSem,
            userProfile = profile,
            startDateIso = today,
            forceRecalculate = false
        )

        val prefs = db.settingsAnalyticsDao().getNotificationPrefs(uid)
        if (prefs == null || prefs.dailyPlanEnabled) {
            val todayItems = db.plannerDao().getPlannedLecturesForDate(uid, today)
            val msg = if (todayItems.isEmpty()) {
                "All planned lectures are complete for ${activeSem.name}. Great work!"
            } else {
                "Your plan for today is ready: ${todayItems.size} lectures scheduled (${result.carriedOverCount} carried over)."
            }
            NotificationHelper.postNotification(
                context = applicationContext,
                channelId = NotificationHelper.CHANNEL_DAILY_PLAN,
                notificationId = NotificationHelper.ID_DAILY_PLAN,
                title = "StudyFlow • Daily Lecture Plan",
                message = msg,
                dedupKey = "daily_plan_$today"
            )
        }

        // Schedule next midnight run safely
        StudyFlowWorkScheduler.scheduleMidnightPlan(applicationContext)
        return Result.success()
    }
}

class StudyReminderWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val uid = Firebase.auth.currentUser?.uid ?: return Result.success()
        val db = StudyFlowDatabase.getInstance(applicationContext)
        val activeSem = db.semesterDao().getActiveSemester(uid) ?: return Result.success()
        val prefs = db.settingsAnalyticsDao().getNotificationPrefs(uid) ?: return Result.success()

        val today = DateUtils.todayIso()
        val currentHour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)

        // Ensure today's plan exists even if midnight worker was delayed by Doze/offline
        val existingToday = db.plannerDao().getDailyPlan(uid, activeSem.id, today)
        if (existingToday == null) {
            val profile = db.userProfileDao().getUser(uid)
            if (profile != null) {
                val repo = StudyFlowRepository(db, FirestoreCloudSyncManager(applicationContext, db))
                SmartLecturePlannerEngine(repo).generateOrRecalculatePlan(uid, activeSem, profile, today, false)
            }
        }

        val todayPlanned = db.plannerDao().getPlannedLecturesForDate(uid, today)
        val pendingToday = todayPlanned.count { !it.completed }
        val completedToday = todayPlanned.count { it.completed }

        // 1. Pending lecture reminder
        if (prefs.pendingLectureEnabled && currentHour >= prefs.pendingLectureHour && pendingToday > 0) {
            NotificationHelper.postNotification(
                context = applicationContext,
                channelId = NotificationHelper.CHANNEL_REMINDERS,
                notificationId = NotificationHelper.ID_PENDING_LECTURES,
                title = "Pending Lectures Today",
                message = "You have $pendingToday planned lecture(s) left for today.",
                dedupKey = "pending_lec_${today}_${prefs.pendingLectureHour}"
            )
        }

        // 2. Revision due reminder
        if (prefs.revisionDueEnabled && currentHour >= prefs.revisionDueHour) {
            val dueRevisions = db.revisionDao().getAllRevisions(uid)
                .filter { it.semesterId == activeSem.id && !it.completed && it.scheduledDate <= today }
            if (dueRevisions.isNotEmpty()) {
                NotificationHelper.postNotification(
                    context = applicationContext,
                    channelId = NotificationHelper.CHANNEL_REMINDERS,
                    notificationId = NotificationHelper.ID_REVISION_DUE,
                    title = "Revisions Due",
                    message = "${dueRevisions.size} scheduled revision(s) are due today: ${dueRevisions.first().lectureTitle}.",
                    dedupKey = "rev_due_$today"
                )
            }
        }

        // 3. Upcoming deadline reminder (within next 2 days)
        if (prefs.deadlineEnabled) {
            val cutoff = DateUtils.addDays(today, 2)
            val urgentDeadlines = db.taskDao().getAllTasks(uid)
                .filter {
                    it.semesterId == activeSem.id &&
                        !it.completed &&
                        it.taskType != TaskType.TASK.name &&
                        it.dueDate >= today &&
                        it.dueDate <= cutoff
                }
            if (urgentDeadlines.isNotEmpty()) {
                val next = urgentDeadlines.first()
                NotificationHelper.postNotification(
                    context = applicationContext,
                    channelId = NotificationHelper.CHANNEL_REMINDERS,
                    notificationId = NotificationHelper.ID_DEADLINE,
                    title = "Upcoming Deadline",
                    message = "${next.title} is due on ${DateUtils.shortLabel(next.dueDate)}.",
                    dedupKey = "deadline_${today}_${next.id}"
                )
            }
        }

        // 4. Missed target reminders twice daily
        if (prefs.missedTargetEnabled && pendingToday > 0) {
            if (currentHour >= prefs.missedTargetFirstHour && currentHour < prefs.missedTargetSecondHour) {
                NotificationHelper.postNotification(
                    context = applicationContext,
                    channelId = NotificationHelper.CHANNEL_SUMMARY,
                    notificationId = NotificationHelper.ID_MISSED_TARGET_1,
                    title = "Stay On Track",
                    message = "$pendingToday lecture(s) remaining to hit today's StudyFlow target.",
                    dedupKey = "missed_1_$today"
                )
            } else if (currentHour >= prefs.missedTargetSecondHour) {
                NotificationHelper.postNotification(
                    context = applicationContext,
                    channelId = NotificationHelper.CHANNEL_SUMMARY,
                    notificationId = NotificationHelper.ID_MISSED_TARGET_2,
                    title = "Evening Target Check-In",
                    message = "$pendingToday lecture(s) still pending today. Finish them before midnight or let StudyFlow redistribute them.",
                    dedupKey = "missed_2_$today"
                )
            }
        }

        // 5. Daily progress summary
        if (prefs.dailySummaryEnabled && currentHour >= prefs.dailySummaryHour) {
            val allLectures = db.syllabusDao().getLecturesForSemester(uid, activeSem.id)
            val totalDone = allLectures.count { it.completed }
            val pct = if (allLectures.isEmpty()) 0 else ((totalDone * 100f) / allLectures.size).toInt()
            NotificationHelper.postNotification(
                context = applicationContext,
                channelId = NotificationHelper.CHANNEL_SUMMARY,
                notificationId = NotificationHelper.ID_DAILY_SUMMARY,
                title = "Daily Study Summary",
                message = "Completed $completedToday/${todayPlanned.size} planned lectures today • Overall syllabus: $pct%.",
                dedupKey = "summary_$today"
            )
        }

        return Result.success()
    }
}

class CloudSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        if (Firebase.auth.currentUser == null) return Result.success()
        val db = StudyFlowDatabase.getInstance(applicationContext)
        val syncManager = FirestoreCloudSyncManager(applicationContext, db)
        val push = syncManager.pushAllToCloud(label = null)
        return if (push.isSuccess) Result.success() else Result.retry()
    }
}

object StudyFlowWorkScheduler {
    private const val WORK_MIDNIGHT_PLAN = "studyflow_midnight_plan"
    private const val WORK_REMINDERS = "studyflow_periodic_reminders"
    private const val WORK_CLOUD_SYNC = "studyflow_cloud_sync"

    private fun workManagerOrNull(context: Context): WorkManager? =
        runCatching { WorkManager.getInstance(context) }.getOrNull()

    fun scheduleAll(context: Context) {
        scheduleMidnightPlan(context)
        schedulePeriodicReminders(context)
        enqueueCloudSync(context)
    }

    fun scheduleMidnightPlan(context: Context) {
        val wm = workManagerOrNull(context) ?: return
        val delayMs = millisUntilNextMidnight()
        val request = OneTimeWorkRequestBuilder<MidnightPlanWorker>()
            .setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
            .addTag(WORK_MIDNIGHT_PLAN)
            .build()
        wm.enqueueUniqueWork(
            WORK_MIDNIGHT_PLAN,
            ExistingWorkPolicy.REPLACE,
            request
        )
    }

    fun schedulePeriodicReminders(context: Context) {
        val wm = workManagerOrNull(context) ?: return
        val request = PeriodicWorkRequestBuilder<StudyReminderWorker>(2, TimeUnit.HOURS)
            .addTag(WORK_REMINDERS)
            .build()
        wm.enqueueUniquePeriodicWork(
            WORK_REMINDERS,
            ExistingPeriodicWorkPolicy.UPDATE,
            request
        )
    }

    fun enqueueCloudSync(context: Context) {
        val wm = workManagerOrNull(context) ?: return
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val request = OneTimeWorkRequestBuilder<CloudSyncWorker>()
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .addTag(WORK_CLOUD_SYNC)
            .build()
        wm.enqueueUniqueWork(
            WORK_CLOUD_SYNC,
            ExistingWorkPolicy.KEEP,
            request
        )
    }

    private fun millisUntilNextMidnight(): Long {
        val now = Calendar.getInstance()
        val nextMidnight = Calendar.getInstance().apply {
            add(Calendar.DAY_OF_YEAR, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 1)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return (nextMidnight.timeInMillis - now.timeInMillis).coerceAtLeast(60_000L)
    }
}

class StudyFlowBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (
            action == Intent.ACTION_BOOT_COMPLETED ||
            action == Intent.ACTION_TIMEZONE_CHANGED ||
            action == Intent.ACTION_TIME_CHANGED ||
            action == Intent.ACTION_DATE_CHANGED
        ) {
            NotificationHelper.ensureChannels(context)
            StudyFlowWorkScheduler.scheduleAll(context)
        }
    }
}
