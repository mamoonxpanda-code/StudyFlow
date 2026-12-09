package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface UserProfileDao {
    @Query("SELECT * FROM users WHERE userId = :userId LIMIT 1")
    fun observeUser(userId: String): Flow<UserProfileEntity?>

    @Query("SELECT * FROM users WHERE userId = :userId LIMIT 1")
    suspend fun getUser(userId: String): UserProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(user: UserProfileEntity)
}

@Dao
interface SemesterDao {
    @Query("SELECT * FROM semesters WHERE userId = :userId ORDER BY active DESC, archived ASC, createdAt DESC")
    fun observeSemesters(userId: String): Flow<List<SemesterEntity>>

    @Query("SELECT * FROM semesters WHERE userId = :userId")
    suspend fun getAllSemesters(userId: String): List<SemesterEntity>

    @Query("SELECT * FROM semesters WHERE userId = :userId AND active = 1 AND archived = 0 LIMIT 1")
    suspend fun getActiveSemester(userId: String): SemesterEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(semester: SemesterEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(semesters: List<SemesterEntity>)

    @Query("UPDATE semesters SET active = 0, updatedAt = :now, synced = 0 WHERE userId = :userId AND active = 1")
    suspend fun deactivateAll(userId: String, now: Long)

    @Query("DELETE FROM semesters WHERE id = :id AND userId = :userId")
    suspend fun deleteById(id: String, userId: String)
}

@Dao
interface SyllabusDao {
    // Subjects
    @Query("SELECT * FROM subjects WHERE userId = :userId AND semesterId = :semesterId ORDER BY sortOrder ASC, createdAt ASC")
    fun observeSubjects(userId: String, semesterId: String): Flow<List<SubjectEntity>>

    @Query("SELECT * FROM subjects WHERE userId = :userId ORDER BY sortOrder ASC")
    suspend fun getAllSubjects(userId: String): List<SubjectEntity>

    @Query("SELECT * FROM subjects WHERE userId = :userId AND semesterId = :semesterId ORDER BY sortOrder ASC")
    suspend fun getSubjectsForSemester(userId: String, semesterId: String): List<SubjectEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSubject(subject: SubjectEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSubjects(subjects: List<SubjectEntity>)

    @Query("DELETE FROM subjects WHERE id = :id AND userId = :userId")
    suspend fun deleteSubject(id: String, userId: String)

    // Units
    @Query("SELECT * FROM units WHERE userId = :userId AND semesterId = :semesterId ORDER BY sortOrder ASC, createdAt ASC")
    fun observeUnits(userId: String, semesterId: String): Flow<List<UnitEntity>>

    @Query("SELECT * FROM units WHERE userId = :userId ORDER BY sortOrder ASC")
    suspend fun getAllUnits(userId: String): List<UnitEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertUnit(unit: UnitEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertUnits(units: List<UnitEntity>)

    @Query("DELETE FROM units WHERE id = :id AND userId = :userId")
    suspend fun deleteUnit(id: String, userId: String)

    // Chapters
    @Query("SELECT * FROM chapters WHERE userId = :userId AND semesterId = :semesterId ORDER BY sortOrder ASC, createdAt ASC")
    fun observeChapters(userId: String, semesterId: String): Flow<List<ChapterEntity>>

    @Query("SELECT * FROM chapters WHERE userId = :userId ORDER BY sortOrder ASC")
    suspend fun getAllChapters(userId: String): List<ChapterEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertChapter(chapter: ChapterEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertChapters(chapters: List<ChapterEntity>)

    @Query("DELETE FROM chapters WHERE id = :id AND userId = :userId")
    suspend fun deleteChapter(id: String, userId: String)

    // Lectures
    @Query("SELECT * FROM lectures WHERE userId = :userId AND semesterId = :semesterId ORDER BY sortOrder ASC, createdAt ASC")
    fun observeLectures(userId: String, semesterId: String): Flow<List<LectureEntity>>

    @Query("SELECT * FROM lectures WHERE userId = :userId ORDER BY sortOrder ASC")
    suspend fun getAllLectures(userId: String): List<LectureEntity>

    @Query("SELECT * FROM lectures WHERE userId = :userId AND semesterId = :semesterId ORDER BY sortOrder ASC")
    suspend fun getLecturesForSemester(userId: String, semesterId: String): List<LectureEntity>

    @Query("SELECT * FROM lectures WHERE id = :id AND userId = :userId LIMIT 1")
    suspend fun getLectureById(id: String, userId: String): LectureEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLecture(lecture: LectureEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLectures(lectures: List<LectureEntity>)

    @Query("DELETE FROM lectures WHERE id = :id AND userId = :userId")
    suspend fun deleteLecture(id: String, userId: String)
}

@Dao
interface PlannerDao {
    @Query("SELECT * FROM daily_plans WHERE userId = :userId AND semesterId = :semesterId ORDER BY planDate ASC")
    fun observeDailyPlans(userId: String, semesterId: String): Flow<List<DailyPlanEntity>>

    @Query("SELECT * FROM daily_plans WHERE userId = :userId ORDER BY planDate ASC")
    suspend fun getAllDailyPlans(userId: String): List<DailyPlanEntity>

    @Query("SELECT * FROM daily_plans WHERE userId = :userId AND semesterId = :semesterId AND planDate = :planDate LIMIT 1")
    suspend fun getDailyPlan(userId: String, semesterId: String, planDate: String): DailyPlanEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDailyPlan(plan: DailyPlanEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDailyPlans(plans: List<DailyPlanEntity>)

    @Query("DELETE FROM daily_plans WHERE userId = :userId AND semesterId = :semesterId AND planDate >= :fromDate")
    suspend fun deletePlansFromDate(userId: String, semesterId: String, fromDate: String)

    @Query("SELECT * FROM planned_lectures WHERE userId = :userId ORDER BY planDate ASC, sortOrder ASC")
    fun observePlannedLectures(userId: String): Flow<List<PlannedLectureEntity>>

    @Query("SELECT * FROM planned_lectures WHERE userId = :userId ORDER BY planDate ASC, sortOrder ASC")
    suspend fun getAllPlannedLectures(userId: String): List<PlannedLectureEntity>

    @Query("SELECT * FROM planned_lectures WHERE userId = :userId AND planDate = :planDate ORDER BY sortOrder ASC")
    suspend fun getPlannedLecturesForDate(userId: String, planDate: String): List<PlannedLectureEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPlannedLecture(item: PlannedLectureEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPlannedLectures(items: List<PlannedLectureEntity>)

    @Query("UPDATE planned_lectures SET completed = :completed, updatedAt = :now, synced = 0 WHERE userId = :userId AND lectureId = :lectureId")
    suspend fun updateCompletionByLectureId(userId: String, lectureId: String, completed: Boolean, now: Long)

    @Query("DELETE FROM planned_lectures WHERE dailyPlanId = :dailyPlanId AND userId = :userId")
    suspend fun deletePlannedLecturesForPlan(dailyPlanId: String, userId: String)
}

@Dao
interface TaskDao {
    @Query("SELECT * FROM tasks WHERE userId = :userId AND semesterId = :semesterId ORDER BY completed ASC, dueDate ASC, createdAt DESC")
    fun observeTasks(userId: String, semesterId: String): Flow<List<TaskEntity>>

    @Query("SELECT * FROM tasks WHERE userId = :userId ORDER BY dueDate ASC")
    suspend fun getAllTasks(userId: String): List<TaskEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(task: TaskEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(tasks: List<TaskEntity>)

    @Query("DELETE FROM tasks WHERE id = :id AND userId = :userId")
    suspend fun deleteById(id: String, userId: String)
}

@Dao
interface RevisionDao {
    @Query("SELECT * FROM revisions WHERE userId = :userId AND semesterId = :semesterId ORDER BY completed ASC, scheduledDate ASC")
    fun observeRevisions(userId: String, semesterId: String): Flow<List<RevisionEntity>>

    @Query("SELECT * FROM revisions WHERE userId = :userId ORDER BY scheduledDate ASC")
    suspend fun getAllRevisions(userId: String): List<RevisionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(revision: RevisionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(revisions: List<RevisionEntity>)

    @Query("DELETE FROM revisions WHERE id = :id AND userId = :userId")
    suspend fun deleteById(id: String, userId: String)
}

@Dao
interface NotesBookmarksDao {
    @Query("SELECT * FROM notes WHERE userId = :userId AND semesterId = :semesterId ORDER BY updatedAt DESC")
    fun observeNotes(userId: String, semesterId: String): Flow<List<NoteEntity>>

    @Query("SELECT * FROM notes WHERE userId = :userId ORDER BY updatedAt DESC")
    suspend fun getAllNotes(userId: String): List<NoteEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertNote(note: NoteEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertNotes(notes: List<NoteEntity>)

    @Query("DELETE FROM notes WHERE id = :id AND userId = :userId")
    suspend fun deleteNote(id: String, userId: String)

    @Query("SELECT * FROM bookmarks WHERE userId = :userId AND semesterId = :semesterId ORDER BY createdAt DESC")
    fun observeBookmarks(userId: String, semesterId: String): Flow<List<BookmarkEntity>>

    @Query("SELECT * FROM bookmarks WHERE userId = :userId ORDER BY createdAt DESC")
    suspend fun getAllBookmarks(userId: String): List<BookmarkEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBookmark(bookmark: BookmarkEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBookmarks(bookmarks: List<BookmarkEntity>)

    @Query("DELETE FROM bookmarks WHERE id = :id AND userId = :userId")
    suspend fun deleteBookmark(id: String, userId: String)

    @Query("DELETE FROM bookmarks WHERE lectureId = :lectureId AND userId = :userId")
    suspend fun deleteBookmarkByLecture(lectureId: String, userId: String)
}

@Dao
interface SettingsAnalyticsDao {
    @Query("SELECT * FROM notification_preferences WHERE userId = :userId LIMIT 1")
    fun observeNotificationPrefs(userId: String): Flow<NotificationPreferenceEntity?>

    @Query("SELECT * FROM notification_preferences WHERE userId = :userId LIMIT 1")
    suspend fun getNotificationPrefs(userId: String): NotificationPreferenceEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertNotificationPrefs(pref: NotificationPreferenceEntity)

    @Query("SELECT * FROM analytics_snapshots WHERE userId = :userId AND semesterId = :semesterId ORDER BY snapshotDate ASC")
    fun observeSnapshots(userId: String, semesterId: String): Flow<List<AnalyticsSnapshotEntity>>

    @Query("SELECT * FROM analytics_snapshots WHERE userId = :userId ORDER BY snapshotDate ASC")
    suspend fun getAllSnapshots(userId: String): List<AnalyticsSnapshotEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSnapshot(snapshot: AnalyticsSnapshotEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSnapshots(snapshots: List<AnalyticsSnapshotEntity>)

    @Query("SELECT * FROM backup_metadata WHERE userId = :userId ORDER BY backupAt DESC")
    fun observeBackups(userId: String): Flow<List<BackupMetadataEntity>>

    @Query("SELECT * FROM backup_metadata WHERE userId = :userId ORDER BY backupAt DESC")
    suspend fun getAllBackups(userId: String): List<BackupMetadataEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBackup(backup: BackupMetadataEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBackups(backups: List<BackupMetadataEntity>)
}
