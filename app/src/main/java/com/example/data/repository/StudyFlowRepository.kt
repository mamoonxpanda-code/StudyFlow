package com.example.data.repository

import com.example.data.local.*
import com.example.data.remote.FirestoreCloudSyncManager
import kotlinx.coroutines.flow.Flow
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

object DateUtils {
    private val isoFormat: SimpleDateFormat
        get() = SimpleDateFormat("yyyy-MM-dd", Locale.US)

    fun todayIso(timeZone: TimeZone = TimeZone.getDefault()): String {
        val fmt = isoFormat
        fmt.timeZone = timeZone
        return fmt.format(Date())
    }

    fun addDays(isoDate: String, days: Int): String {
        val cal = parseCalendar(isoDate)
        cal.add(Calendar.DAY_OF_YEAR, days)
        return isoFormat.format(cal.time)
    }

    fun parseCalendar(isoDate: String): Calendar {
        val cal = Calendar.getInstance()
        val parsed = runCatching { isoFormat.parse(isoDate) }.getOrNull()
        if (parsed != null) {
            cal.time = parsed
        }
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal
    }

    fun dayOfWeekIso1To7(isoDate: String): Int {
        val cal = parseCalendar(isoDate)
        return when (cal.get(Calendar.DAY_OF_WEEK)) {
            Calendar.MONDAY -> 1
            Calendar.TUESDAY -> 2
            Calendar.WEDNESDAY -> 3
            Calendar.THURSDAY -> 4
            Calendar.FRIDAY -> 5
            Calendar.SATURDAY -> 6
            else -> 7
        }
    }

    fun daysBetween(fromIso: String, toIso: String): Int {
        val start = parseCalendar(fromIso).timeInMillis
        val end = parseCalendar(toIso).timeInMillis
        return ((end - start) / (24L * 60L * 60L * 1000L)).toInt()
    }

    fun shortLabel(isoDate: String): String {
        val cal = parseCalendar(isoDate)
        return SimpleDateFormat("EEE, MMM d", Locale.US).format(cal.time)
    }

    fun monthYearLabel(year: Int, monthZeroBased: Int): String {
        val cal = Calendar.getInstance().apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, monthZeroBased)
            set(Calendar.DAY_OF_MONTH, 1)
        }
        return SimpleDateFormat("MMMM yyyy", Locale.US).format(cal.time)
    }
}

class StudyFlowRepository(
    val db: StudyFlowDatabase,
    val cloudSync: FirestoreCloudSyncManager
) {
    fun observeUser(userId: String): Flow<UserProfileEntity?> = db.userProfileDao().observeUser(userId)
    fun observeSemesters(userId: String): Flow<List<SemesterEntity>> = db.semesterDao().observeSemesters(userId)
    fun observeSubjects(userId: String, semesterId: String): Flow<List<SubjectEntity>> =
        db.syllabusDao().observeSubjects(userId, semesterId)
    fun observeUnits(userId: String, semesterId: String): Flow<List<UnitEntity>> =
        db.syllabusDao().observeUnits(userId, semesterId)
    fun observeChapters(userId: String, semesterId: String): Flow<List<ChapterEntity>> =
        db.syllabusDao().observeChapters(userId, semesterId)
    fun observeLectures(userId: String, semesterId: String): Flow<List<LectureEntity>> =
        db.syllabusDao().observeLectures(userId, semesterId)
    fun observeDailyPlans(userId: String, semesterId: String): Flow<List<DailyPlanEntity>> =
        db.plannerDao().observeDailyPlans(userId, semesterId)
    fun observePlannedLectures(userId: String): Flow<List<PlannedLectureEntity>> =
        db.plannerDao().observePlannedLectures(userId)
    fun observeTasks(userId: String, semesterId: String): Flow<List<TaskEntity>> =
        db.taskDao().observeTasks(userId, semesterId)
    fun observeRevisions(userId: String, semesterId: String): Flow<List<RevisionEntity>> =
        db.revisionDao().observeRevisions(userId, semesterId)
    fun observeNotes(userId: String, semesterId: String): Flow<List<NoteEntity>> =
        db.notesBookmarksDao().observeNotes(userId, semesterId)
    fun observeBookmarks(userId: String, semesterId: String): Flow<List<BookmarkEntity>> =
        db.notesBookmarksDao().observeBookmarks(userId, semesterId)
    fun observeNotificationPrefs(userId: String): Flow<NotificationPreferenceEntity?> =
        db.settingsAnalyticsDao().observeNotificationPrefs(userId)
    fun observeSnapshots(userId: String, semesterId: String): Flow<List<AnalyticsSnapshotEntity>> =
        db.settingsAnalyticsDao().observeSnapshots(userId, semesterId)
    fun observeBackups(userId: String): Flow<List<BackupMetadataEntity>> =
        db.settingsAnalyticsDao().observeBackups(userId)

    suspend fun ensureInitialized(
        userId: String,
        displayName: String,
        email: String,
        photoUrl: String
    ): SemesterEntity {
        val now = System.currentTimeMillis()
        val existingUser = db.userProfileDao().getUser(userId)
        if (existingUser == null) {
            db.userProfileDao().upsert(
                UserProfileEntity(
                    id = userId,
                    userId = userId,
                    displayName = displayName.ifBlank { "Student" },
                    email = email,
                    photoUrl = photoUrl,
                    createdAt = now,
                    updatedAt = now
                )
            )
        } else if (existingUser.email != email || existingUser.photoUrl != photoUrl) {
            db.userProfileDao().upsert(
                existingUser.copy(
                    displayName = existingUser.displayName.ifBlank { displayName.ifBlank { "Student" } },
                    email = email.ifBlank { existingUser.email },
                    photoUrl = photoUrl.ifBlank { existingUser.photoUrl },
                    updatedAt = now,
                    synced = false
                )
            )
        }

        if (db.settingsAnalyticsDao().getNotificationPrefs(userId) == null) {
            db.settingsAnalyticsDao().upsertNotificationPrefs(
                NotificationPreferenceEntity(
                    id = "default",
                    userId = userId,
                    createdAt = now,
                    updatedAt = now
                )
            )
        }

        val active = db.semesterDao().getActiveSemester(userId)
        if (active != null) return active

        val all = db.semesterDao().getAllSemesters(userId)
        val nonArchived = all.firstOrNull { !it.archived }
        if (nonArchived != null) {
            val activated = nonArchived.copy(active = true, updatedAt = now, synced = false)
            db.semesterDao().upsert(activated)
            return activated
        }

        val today = DateUtils.todayIso()
        val end = DateUtils.addDays(today, 90)
        val defaultSem = SemesterEntity(
            userId = userId,
            name = "Current Semester",
            startDate = today,
            targetEndDate = end,
            archived = false,
            active = true,
            createdAt = now,
            updatedAt = now
        )
        db.semesterDao().upsert(defaultSem)
        return defaultSem
    }

    suspend fun updateUserProfile(profile: UserProfileEntity) {
        db.userProfileDao().upsert(profile.copy(updatedAt = System.currentTimeMillis(), synced = false))
    }

    suspend fun updateNotificationPrefs(pref: NotificationPreferenceEntity) {
        db.settingsAnalyticsDao().upsertNotificationPrefs(pref.copy(updatedAt = System.currentTimeMillis(), synced = false))
    }

    // Semester Management (never permanently deletes archived semesters during reset)
    suspend fun createAndActivateSemester(
        userId: String,
        name: String,
        startDate: String,
        targetEndDate: String,
        examDate: String = "",
        archiveCurrent: Boolean = true
    ): SemesterEntity {
        val now = System.currentTimeMillis()
        if (archiveCurrent) {
            val current = db.semesterDao().getActiveSemester(userId)
            if (current != null) {
                db.semesterDao().upsert(
                    current.copy(active = false, archived = true, updatedAt = now, synced = false)
                )
            }
        }
        db.semesterDao().deactivateAll(userId, now)
        val fresh = SemesterEntity(
            userId = userId,
            name = name.trim().ifBlank { "New Semester" },
            startDate = startDate,
            targetEndDate = targetEndDate,
            examDate = examDate,
            archived = false,
            active = true,
            createdAt = now,
            updatedAt = now,
            synced = false
        )
        db.semesterDao().upsert(fresh)
        return fresh
    }

    suspend fun switchActiveSemester(userId: String, semesterId: String) {
        val now = System.currentTimeMillis()
        val all = db.semesterDao().getAllSemesters(userId)
        all.forEach { sem ->
            val shouldBeActive = sem.id == semesterId
            if (sem.active != shouldBeActive) {
                db.semesterDao().upsert(
                    sem.copy(
                        active = shouldBeActive,
                        archived = if (shouldBeActive) false else sem.archived,
                        updatedAt = now,
                        synced = false
                    )
                )
            }
        }
    }

    suspend fun archiveSemester(semester: SemesterEntity) {
        val now = System.currentTimeMillis()
        db.semesterDao().upsert(
            semester.copy(archived = true, active = false, updatedAt = now, synced = false)
        )
    }

    suspend fun renameSemester(semester: SemesterEntity, newName: String, targetEndDate: String, examDate: String) {
        db.semesterDao().upsert(
            semester.copy(
                name = newName.trim().ifBlank { semester.name },
                targetEndDate = targetEndDate,
                examDate = examDate,
                updatedAt = System.currentTimeMillis(),
                synced = false
            )
        )
    }

    // Syllabus CRUD + Reordering
    suspend fun saveSubject(subject: SubjectEntity) {
        db.syllabusDao().upsertSubject(subject.copy(updatedAt = System.currentTimeMillis(), synced = false))
    }

    suspend fun deleteSubject(userId: String, subjectId: String) {
        db.syllabusDao().deleteSubject(subjectId, userId)
        cloudSync.deleteRemoteDocument("subjects", subjectId)
    }

    suspend fun reorderSubjects(subjects: List<SubjectEntity>) {
        val now = System.currentTimeMillis()
        db.syllabusDao().upsertSubjects(
            subjects.mapIndexed { idx, s -> s.copy(sortOrder = idx, updatedAt = now, synced = false) }
        )
    }

    suspend fun saveUnit(unit: UnitEntity) {
        db.syllabusDao().upsertUnit(unit.copy(updatedAt = System.currentTimeMillis(), synced = false))
    }

    suspend fun deleteUnit(userId: String, unitId: String) {
        db.syllabusDao().deleteUnit(unitId, userId)
        cloudSync.deleteRemoteDocument("units", unitId)
    }

    suspend fun saveChapter(chapter: ChapterEntity) {
        db.syllabusDao().upsertChapter(chapter.copy(updatedAt = System.currentTimeMillis(), synced = false))
    }

    suspend fun deleteChapter(userId: String, chapterId: String) {
        db.syllabusDao().deleteChapter(chapterId, userId)
        cloudSync.deleteRemoteDocument("chapters", chapterId)
    }

    suspend fun saveLecture(lecture: LectureEntity) {
        db.syllabusDao().upsertLecture(lecture.copy(updatedAt = System.currentTimeMillis(), synced = false))
        recordTodayAnalyticsSnapshot(lecture.userId, lecture.semesterId)
    }

    suspend fun deleteLecture(userId: String, semesterId: String, lectureId: String) {
        db.syllabusDao().deleteLecture(lectureId, userId)
        db.notesBookmarksDao().deleteBookmarkByLecture(lectureId, userId)
        cloudSync.deleteRemoteDocument("lectures", lectureId)
        recordTodayAnalyticsSnapshot(userId, semesterId)
    }

    suspend fun reorderLectures(lectures: List<LectureEntity>) {
        val now = System.currentTimeMillis()
        db.syllabusDao().upsertLectures(
            lectures.mapIndexed { idx, l -> l.copy(sortOrder = idx, updatedAt = now, synced = false) }
        )
    }

    suspend fun toggleLectureCompleted(lecture: LectureEntity, completed: Boolean) {
        val now = System.currentTimeMillis()
        val updated = lecture.copy(
            completed = completed,
            completedAt = if (completed) now else null,
            updatedAt = now,
            synced = false
        )
        db.syllabusDao().upsertLecture(updated)
        db.plannerDao().updateCompletionByLectureId(lecture.userId, lecture.id, completed, now)

        // Update today's plan completedCount if applicable
        val today = DateUtils.todayIso()
        val todayPlan = db.plannerDao().getDailyPlan(lecture.userId, lecture.semesterId, today)
        if (todayPlan != null) {
            val items = db.plannerDao().getPlannedLecturesForDate(lecture.userId, today)
            val doneCount = items.count { it.completed }
            db.plannerDao().upsertDailyPlan(
                todayPlan.copy(completedCount = doneCount, updatedAt = now, synced = false)
            )
        }

        // Update streak when marking completed
        if (completed) {
            updateStudyStreak(lecture.userId, today)
        }

        recordTodayAnalyticsSnapshot(lecture.userId, lecture.semesterId)
    }

    private suspend fun updateStudyStreak(userId: String, todayIso: String) {
        val user = db.userProfileDao().getUser(userId) ?: return
        if (user.lastStudyDate == todayIso) return
        val yesterday = DateUtils.addDays(todayIso, -1)
        val newStreak = if (user.lastStudyDate == yesterday) user.streakDays + 1 else 1
        db.userProfileDao().upsert(
            user.copy(
                streakDays = newStreak,
                lastStudyDate = todayIso,
                updatedAt = System.currentTimeMillis(),
                synced = false
            )
        )
    }

    suspend fun recordTodayAnalyticsSnapshot(userId: String, semesterId: String) {
        val lectures = db.syllabusDao().getLecturesForSemester(userId, semesterId)
        val revisions = db.revisionDao().getAllRevisions(userId).filter { it.semesterId == semesterId }
        val today = DateUtils.todayIso()
        val completed = lectures.count { it.completed }
        val total = lectures.size
        val pct = if (total == 0) 0 else ((completed * 100f) / total).toInt().coerceIn(0, 100)
        val doneRevs = revisions.count { it.completed }
        val now = System.currentTimeMillis()
        val snapshotId = "snap_${semesterId.take(12)}_${today.replace("-", "_")}"
        db.settingsAnalyticsDao().upsertSnapshot(
            AnalyticsSnapshotEntity(
                id = snapshotId,
                userId = userId,
                semesterId = semesterId,
                snapshotDate = today,
                completedLectures = completed,
                totalLectures = total,
                completedRevisions = doneRevs,
                progressPercent = pct,
                createdAt = now,
                updatedAt = now,
                synced = false
            )
        )
    }

    // Tasks
    suspend fun saveTask(task: TaskEntity) {
        db.taskDao().upsert(task.copy(updatedAt = System.currentTimeMillis(), synced = false))
    }

    suspend fun deleteTask(userId: String, taskId: String) {
        db.taskDao().deleteById(taskId, userId)
        cloudSync.deleteRemoteDocument("tasks", taskId)
    }

    suspend fun rollOverIncompletePastTasks(userId: String, semesterId: String) {
        val today = DateUtils.todayIso()
        val now = System.currentTimeMillis()
        val all = db.taskDao().getAllTasks(userId)
            .filter { it.semesterId == semesterId && !it.completed && it.taskType == TaskType.TASK.name && it.dueDate < today }
        all.forEach { task ->
            db.taskDao().upsert(task.copy(dueDate = today, updatedAt = now, synced = false))
        }
    }

    // Revisions (manual scheduling only - no auto spaced repetition)
    suspend fun saveRevision(revision: RevisionEntity) {
        db.revisionDao().upsert(revision.copy(updatedAt = System.currentTimeMillis(), synced = false))
        recordTodayAnalyticsSnapshot(revision.userId, revision.semesterId)
    }

    suspend fun deleteRevision(userId: String, semesterId: String, revisionId: String) {
        db.revisionDao().deleteById(revisionId, userId)
        cloudSync.deleteRemoteDocument("revisions", revisionId)
        recordTodayAnalyticsSnapshot(userId, semesterId)
    }

    // Notes & Bookmarks
    suspend fun saveNote(note: NoteEntity) {
        db.notesBookmarksDao().upsertNote(note.copy(updatedAt = System.currentTimeMillis(), synced = false))
    }

    suspend fun deleteNote(userId: String, noteId: String) {
        db.notesBookmarksDao().deleteNote(noteId, userId)
        cloudSync.deleteRemoteDocument("notes", noteId)
    }

    suspend fun toggleBookmark(
        userId: String,
        semesterId: String,
        subjectId: String,
        lectureId: String,
        lectureTitle: String,
        label: String = ""
    ): Boolean {
        val existing = db.notesBookmarksDao().getAllBookmarks(userId).firstOrNull { it.lectureId == lectureId }
        return if (existing != null) {
            db.notesBookmarksDao().deleteBookmark(existing.id, userId)
            cloudSync.deleteRemoteDocument("bookmarks", existing.id)
            false
        } else {
            val now = System.currentTimeMillis()
            db.notesBookmarksDao().upsertBookmark(
                BookmarkEntity(
                    userId = userId,
                    semesterId = semesterId,
                    subjectId = subjectId,
                    lectureId = lectureId,
                    lectureTitle = lectureTitle,
                    label = label,
                    createdAt = now,
                    updatedAt = now,
                    synced = false
                )
            )
            true
        }
    }

    suspend fun deleteBookmark(userId: String, bookmarkId: String) {
        db.notesBookmarksDao().deleteBookmark(bookmarkId, userId)
        cloudSync.deleteRemoteDocument("bookmarks", bookmarkId)
    }

    suspend fun syncWithCloud(): Result<String> {
        val push = cloudSync.pushAllToCloud(label = null)
        if (push.isFailure) return Result.failure(push.exceptionOrNull() ?: Exception("Sync push failed"))
        val pull = cloudSync.pullAllFromCloud()
        if (pull.isFailure) return Result.failure(pull.exceptionOrNull() ?: Exception("Sync pull failed"))
        return Result.success("Synced ${push.getOrDefault(0)} local & ${pull.getOrDefault(0)} cloud records")
    }

    suspend fun manualBackup(label: String): Result<Int> = cloudSync.pushAllToCloud(label = label)

    suspend fun manualRestore(): Result<Int> = cloudSync.pullAllFromCloud()

    suspend fun exportJson(userId: String): String = cloudSync.exportAllAsJson(userId)
}
