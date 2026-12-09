package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        UserProfileEntity::class,
        SemesterEntity::class,
        SubjectEntity::class,
        UnitEntity::class,
        ChapterEntity::class,
        LectureEntity::class,
        DailyPlanEntity::class,
        PlannedLectureEntity::class,
        TaskEntity::class,
        RevisionEntity::class,
        NoteEntity::class,
        BookmarkEntity::class,
        NotificationPreferenceEntity::class,
        AnalyticsSnapshotEntity::class,
        BackupMetadataEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class StudyFlowDatabase : RoomDatabase() {
    abstract fun userProfileDao(): UserProfileDao
    abstract fun semesterDao(): SemesterDao
    abstract fun syllabusDao(): SyllabusDao
    abstract fun plannerDao(): PlannerDao
    abstract fun taskDao(): TaskDao
    abstract fun revisionDao(): RevisionDao
    abstract fun notesBookmarksDao(): NotesBookmarksDao
    abstract fun settingsAnalyticsDao(): SettingsAnalyticsDao

    companion object {
        @Volatile
        private var instance: StudyFlowDatabase? = null

        fun getInstance(context: Context): StudyFlowDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    StudyFlowDatabase::class.java,
                    "studyflow_offline_first.db"
                )
                    .fallbackToDestructiveMigration(dropAllTables = false)
                    .build()
                    .also { instance = it }
            }
        }
    }
}
