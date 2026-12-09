package com.example.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.util.UUID

fun newEntityId(): String = UUID.randomUUID().toString()

enum class SubjectPriority(val label: String, val weight: Int) {
    HIGH("High", 3),
    MEDIUM("Medium", 2),
    LOW("Low", 1);

    companion object {
        fun fromRaw(raw: String?): SubjectPriority =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: MEDIUM
    }
}

enum class TaskType(val label: String) {
    TASK("Task"),
    DEADLINE("Deadline"),
    EXAM("Exam");

    companion object {
        fun fromRaw(raw: String?): TaskType =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: TASK
    }
}

object StudyDaysMask {
    const val MON = 1 shl 0
    const val TUE = 1 shl 1
    const val WED = 1 shl 2
    const val THU = 1 shl 3
    const val FRI = 1 shl 4
    const val SAT = 1 shl 5
    const val SUN = 1 shl 6

    // Default: Mon-Sat study, Sunday rest day (63)
    const val DEFAULT_MON_TO_SAT = MON or TUE or WED or THU or FRI or SAT

    val orderedDays = listOf(
        MON to "Mon",
        TUE to "Tue",
        WED to "Wed",
        THU to "Thu",
        FRI to "Fri",
        SAT to "Sat",
        SUN to "Sun"
    )

    fun isDayEnabled(mask: Int, dayOfWeekIso1To7: Int): Boolean {
        val bit = 1 shl ((dayOfWeekIso1To7 - 1).coerceIn(0, 6))
        return (mask and bit) != 0
    }

    fun toggleDay(mask: Int, dayBit: Int): Int {
        val toggled = mask xor dayBit
        // Always keep at least one study day active
        return if (toggled == 0) mask else toggled
    }
}

// 1. User
@Entity(tableName = "users")
data class UserProfileEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val displayName: String,
    val email: String = "",
    val photoUrl: String = "",
    val dailyLectureTarget: Int = 4,
    val studyDaysMask: Int = StudyDaysMask.DEFAULT_MON_TO_SAT,
    val themeMode: String = "MIDNIGHT",
    val streakDays: Int = 0,
    val lastStudyDate: String = "",
    val examDate: String = "",
    val examTitle: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val synced: Boolean = false
)

// 2. Semester
@Entity(
    tableName = "semesters",
    indices = [Index("userId"), Index("active")]
)
data class SemesterEntity(
    @PrimaryKey val id: String = newEntityId(),
    val userId: String,
    val name: String,
    val startDate: String,
    val targetEndDate: String,
    val examDate: String = "",
    val archived: Boolean = false,
    val active: Boolean = true,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val synced: Boolean = false
)

// 3. Subject
@Entity(
    tableName = "subjects",
    foreignKeys = [
        ForeignKey(
            entity = SemesterEntity::class,
            parentColumns = ["id"],
            childColumns = ["semesterId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("userId"), Index("semesterId")]
)
data class SubjectEntity(
    @PrimaryKey val id: String = newEntityId(),
    val userId: String,
    val semesterId: String,
    val name: String,
    val code: String = "",
    val priority: String = SubjectPriority.MEDIUM.name,
    val colorHex: String = "#00A3FF",
    val sortOrder: Int = 0,
    val examDate: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val synced: Boolean = false
)

// 4. Unit
@Entity(
    tableName = "units",
    foreignKeys = [
        ForeignKey(
            entity = SubjectEntity::class,
            parentColumns = ["id"],
            childColumns = ["subjectId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("userId"), Index("semesterId"), Index("subjectId")]
)
data class UnitEntity(
    @PrimaryKey val id: String = newEntityId(),
    val userId: String,
    val semesterId: String,
    val subjectId: String,
    val title: String,
    val sortOrder: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val synced: Boolean = false
)

// 5. Chapter
@Entity(
    tableName = "chapters",
    foreignKeys = [
        ForeignKey(
            entity = UnitEntity::class,
            parentColumns = ["id"],
            childColumns = ["unitId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("userId"), Index("semesterId"), Index("subjectId"), Index("unitId")]
)
data class ChapterEntity(
    @PrimaryKey val id: String = newEntityId(),
    val userId: String,
    val semesterId: String,
    val subjectId: String,
    val unitId: String,
    val title: String,
    val sortOrder: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val synced: Boolean = false
)

// 6. Lecture
@Entity(
    tableName = "lectures",
    foreignKeys = [
        ForeignKey(
            entity = ChapterEntity::class,
            parentColumns = ["id"],
            childColumns = ["chapterId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("userId"), Index("semesterId"), Index("subjectId"), Index("unitId"), Index("chapterId")]
)
data class LectureEntity(
    @PrimaryKey val id: String = newEntityId(),
    val userId: String,
    val semesterId: String,
    val subjectId: String,
    val unitId: String,
    val chapterId: String,
    val title: String,
    val description: String = "",
    val durationLabel: String = "",
    val completed: Boolean = false,
    val completedAt: Long? = null,
    val sortOrder: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val synced: Boolean = false
)

// 7. DailyPlan
@Entity(
    tableName = "daily_plans",
    indices = [Index("userId"), Index("semesterId"), Index(value = ["userId", "semesterId", "planDate"], unique = true)]
)
data class DailyPlanEntity(
    @PrimaryKey val id: String = newEntityId(),
    val userId: String,
    val semesterId: String,
    val planDate: String,
    val targetCount: Int,
    val completedCount: Int = 0,
    val recalculated: Boolean = false,
    val timezoneId: String = "UTC",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val synced: Boolean = false
)

// 8. PlannedLecture
@Entity(
    tableName = "planned_lectures",
    foreignKeys = [
        ForeignKey(
            entity = DailyPlanEntity::class,
            parentColumns = ["id"],
            childColumns = ["dailyPlanId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("userId"), Index("dailyPlanId"), Index("lectureId"), Index("planDate")]
)
data class PlannedLectureEntity(
    @PrimaryKey val id: String = newEntityId(),
    val userId: String,
    val dailyPlanId: String,
    val lectureId: String,
    val subjectId: String,
    val planDate: String,
    val completed: Boolean = false,
    val carriedOver: Boolean = false,
    val sortOrder: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val synced: Boolean = false
)

// 9. Task
@Entity(
    tableName = "tasks",
    indices = [Index("userId"), Index("semesterId"), Index("dueDate")]
)
data class TaskEntity(
    @PrimaryKey val id: String = newEntityId(),
    val userId: String,
    val semesterId: String,
    val subjectId: String = "",
    val title: String,
    val details: String = "",
    val dueDate: String,
    val taskType: String = TaskType.TASK.name,
    val priority: String = SubjectPriority.MEDIUM.name,
    val completed: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val synced: Boolean = false
)

// 10. Revision
@Entity(
    tableName = "revisions",
    indices = [Index("userId"), Index("semesterId"), Index("lectureId"), Index("scheduledDate")]
)
data class RevisionEntity(
    @PrimaryKey val id: String = newEntityId(),
    val userId: String,
    val semesterId: String,
    val subjectId: String,
    val lectureId: String,
    val lectureTitle: String,
    val scheduledDate: String,
    val notes: String = "",
    val completed: Boolean = false,
    val completedAt: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val synced: Boolean = false
)

// 11. Note
@Entity(
    tableName = "notes",
    indices = [Index("userId"), Index("semesterId"), Index("subjectId")]
)
data class NoteEntity(
    @PrimaryKey val id: String = newEntityId(),
    val userId: String,
    val semesterId: String,
    val subjectId: String = "",
    val chapterId: String = "",
    val lectureId: String = "",
    val title: String,
    val content: String,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val synced: Boolean = false
)

// 12. Bookmark
@Entity(
    tableName = "bookmarks",
    indices = [Index("userId"), Index("semesterId"), Index("lectureId")]
)
data class BookmarkEntity(
    @PrimaryKey val id: String = newEntityId(),
    val userId: String,
    val semesterId: String,
    val subjectId: String,
    val lectureId: String,
    val lectureTitle: String,
    val label: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val synced: Boolean = false
)

// 13. NotificationPreference
@Entity(
    tableName = "notification_preferences",
    indices = [Index("userId")]
)
data class NotificationPreferenceEntity(
    @PrimaryKey val id: String = "default",
    val userId: String,
    val dailyPlanEnabled: Boolean = true,
    val pendingLectureEnabled: Boolean = true,
    val pendingLectureHour: Int = 9,
    val pendingLectureMinute: Int = 0,
    val revisionDueEnabled: Boolean = true,
    val revisionDueHour: Int = 10,
    val deadlineEnabled: Boolean = true,
    val dailySummaryEnabled: Boolean = true,
    val dailySummaryHour: Int = 21,
    val missedTargetEnabled: Boolean = true,
    val missedTargetFirstHour: Int = 14,
    val missedTargetSecondHour: Int = 19,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val synced: Boolean = false
)

// 14. AnalyticsSnapshot
@Entity(
    tableName = "analytics_snapshots",
    indices = [Index("userId"), Index("semesterId"), Index(value = ["userId", "semesterId", "snapshotDate"], unique = true)]
)
data class AnalyticsSnapshotEntity(
    @PrimaryKey val id: String = newEntityId(),
    val userId: String,
    val semesterId: String,
    val snapshotDate: String,
    val completedLectures: Int,
    val totalLectures: Int,
    val completedRevisions: Int = 0,
    val progressPercent: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val synced: Boolean = false
)

// 15. BackupMetadata
@Entity(
    tableName = "backup_metadata",
    indices = [Index("userId")]
)
data class BackupMetadataEntity(
    @PrimaryKey val id: String = newEntityId(),
    val userId: String,
    val label: String,
    val recordCount: Int,
    val deviceName: String,
    val backupAt: Long = System.currentTimeMillis(),
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val synced: Boolean = false
)
