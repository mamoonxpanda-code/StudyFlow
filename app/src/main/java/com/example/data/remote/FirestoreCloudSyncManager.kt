package com.example.data.remote

import android.content.Context
import android.os.Build
import com.example.R
import com.example.data.local.*
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import org.json.JSONArray
import org.json.JSONObject

class FirestoreCloudSyncManager(
    private val db: FirebaseFirestore,
    private val localDb: StudyFlowDatabase,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context, localDb: StudyFlowDatabase) : this(
        db = FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        ),
        localDb = localDb
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    private fun userDoc(uid: String): DocumentReference = db.collection("users").document(uid)

    private suspend fun upsertDoc(
        docRef: DocumentReference,
        createPayload: Map<String, Any?>,
        updatePayload: Map<String, Any?>
    ) {
        val snap = docRef.get().await()
        if (!snap.exists()) {
            val cleanCreate = createPayload.filterValues { it != null } as Map<String, Any>
            docRef.set(cleanCreate).await()
        } else {
            val cleanUpdate = updatePayload.filterValues { it != null } as Map<String, Any>
            docRef.update(cleanUpdate).await()
        }
    }

    suspend fun syncUserProfile(profile: UserProfileEntity): Result<Unit> {
        var path = "users/${profile.userId}"
        return try {
            val uid = requireUserId()
            check(uid == profile.userId) { "Refusing cross-user write" }
            val ref = userDoc(uid)
            path = ref.path
            val baseFields = mapOf(
                "displayName" to profile.displayName.take(100).ifBlank { "Student" },
                "email" to profile.email.take(254),
                "photoUrl" to profile.photoUrl.take(1000),
                "dailyLectureTarget" to profile.dailyLectureTarget.coerceIn(1, 50),
                "studyDaysMask" to profile.studyDaysMask.coerceIn(1, 127),
                "themeMode" to profile.themeMode,
                "streakDays" to profile.streakDays.coerceIn(0, 10000),
                "lastStudyDate" to profile.lastStudyDate.take(20),
                "examDate" to profile.examDate.take(20),
                "examTitle" to profile.examTitle.take(120),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            upsertDoc(
                ref,
                baseFields + mapOf("userId" to uid, "createdAt" to FieldValue.serverTimestamp()),
                baseFields
            )
            localDb.userProfileDao().upsert(profile.copy(synced = true))
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteRemoteDocument(collectionName: String, docId: String): Result<Unit> {
        var path = "users/unauthenticated/$collectionName/$docId"
        return try {
            val uid = requireUserId()
            require(docId.isNotBlank()) { "Document ID must not be blank" }
            val ref = userDoc(uid).collection(collectionName).document(docId)
            path = ref.path
            ref.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun pushAllToCloud(label: String? = null): Result<Int> {
        var currentPath = "users/unauthenticated"
        return try {
            val uid = requireUserId()
            val root = userDoc(uid)
            currentPath = root.path
            var count = 0

            localDb.userProfileDao().getUser(uid)?.let {
                syncUserProfile(it).getOrThrow()
                count++
            }

            for (sem in localDb.semesterDao().getAllSemesters(uid)) {
                val ref = root.collection("semesters").document(sem.id)
                currentPath = ref.path
                val mutable = mapOf(
                    "name" to sem.name.take(120),
                    "startDate" to sem.startDate.take(20),
                    "targetEndDate" to sem.targetEndDate.take(20),
                    "examDate" to sem.examDate.take(20),
                    "archived" to sem.archived,
                    "active" to sem.active,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                upsertDoc(ref, mutable + mapOf("userId" to uid, "createdAt" to FieldValue.serverTimestamp()), mutable)
                localDb.semesterDao().upsert(sem.copy(synced = true))
                count++
            }

            for (sub in localDb.syllabusDao().getAllSubjects(uid)) {
                val ref = root.collection("subjects").document(sub.id)
                currentPath = ref.path
                val mutable = mapOf(
                    "name" to sub.name.take(120),
                    "code" to sub.code.take(40),
                    "priority" to SubjectPriority.fromRaw(sub.priority).name,
                    "colorHex" to sub.colorHex.take(16),
                    "sortOrder" to sub.sortOrder.coerceIn(0, 10000),
                    "examDate" to sub.examDate.take(20),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                upsertDoc(ref, mutable + mapOf("userId" to uid, "semesterId" to sub.semesterId, "createdAt" to FieldValue.serverTimestamp()), mutable)
                localDb.syllabusDao().upsertSubject(sub.copy(synced = true))
                count++
            }

            for (unit in localDb.syllabusDao().getAllUnits(uid)) {
                val ref = root.collection("units").document(unit.id)
                currentPath = ref.path
                val mutable = mapOf(
                    "title" to unit.title.take(160),
                    "sortOrder" to unit.sortOrder.coerceIn(0, 10000),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                upsertDoc(ref, mutable + mapOf("userId" to uid, "semesterId" to unit.semesterId, "subjectId" to unit.subjectId, "createdAt" to FieldValue.serverTimestamp()), mutable)
                localDb.syllabusDao().upsertUnit(unit.copy(synced = true))
                count++
            }

            for (chapter in localDb.syllabusDao().getAllChapters(uid)) {
                val ref = root.collection("chapters").document(chapter.id)
                currentPath = ref.path
                val mutable = mapOf(
                    "title" to chapter.title.take(180),
                    "sortOrder" to chapter.sortOrder.coerceIn(0, 10000),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                upsertDoc(ref, mutable + mapOf("userId" to uid, "semesterId" to chapter.semesterId, "subjectId" to chapter.subjectId, "unitId" to chapter.unitId, "createdAt" to FieldValue.serverTimestamp()), mutable)
                localDb.syllabusDao().upsertChapter(chapter.copy(synced = true))
                count++
            }

            for (lec in localDb.syllabusDao().getAllLectures(uid)) {
                val ref = root.collection("lectures").document(lec.id)
                currentPath = ref.path
                val mutable = mapOf<String, Any?>(
                    "title" to lec.title.take(200),
                    "description" to lec.description.take(1000),
                    "durationLabel" to lec.durationLabel.take(40),
                    "completed" to lec.completed,
                    "completedAt" to lec.completedAt,
                    "sortOrder" to lec.sortOrder.coerceIn(0, 10000),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                upsertDoc(ref, mutable + mapOf("userId" to uid, "semesterId" to lec.semesterId, "subjectId" to lec.subjectId, "unitId" to lec.unitId, "chapterId" to lec.chapterId, "createdAt" to FieldValue.serverTimestamp()), mutable)
                localDb.syllabusDao().upsertLecture(lec.copy(synced = true))
                count++
            }

            for (plan in localDb.plannerDao().getAllDailyPlans(uid)) {
                val ref = root.collection("daily_plans").document(plan.id)
                currentPath = ref.path
                val mutable = mapOf(
                    "targetCount" to plan.targetCount.coerceIn(0, 100),
                    "completedCount" to plan.completedCount.coerceIn(0, 100),
                    "recalculated" to plan.recalculated,
                    "timezoneId" to plan.timezoneId.take(80).ifBlank { "UTC" },
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                upsertDoc(ref, mutable + mapOf("userId" to uid, "semesterId" to plan.semesterId, "planDate" to plan.planDate.take(20), "createdAt" to FieldValue.serverTimestamp()), mutable)
                localDb.plannerDao().upsertDailyPlan(plan.copy(synced = true))
                count++
            }

            for (pl in localDb.plannerDao().getAllPlannedLectures(uid)) {
                val ref = root.collection("planned_lectures").document(pl.id)
                currentPath = ref.path
                val mutable = mapOf(
                    "planDate" to pl.planDate.take(20),
                    "completed" to pl.completed,
                    "carriedOver" to pl.carriedOver,
                    "sortOrder" to pl.sortOrder.coerceIn(0, 10000),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                upsertDoc(ref, mutable + mapOf("userId" to uid, "dailyPlanId" to pl.dailyPlanId, "lectureId" to pl.lectureId, "subjectId" to pl.subjectId, "createdAt" to FieldValue.serverTimestamp()), mutable)
                localDb.plannerDao().upsertPlannedLecture(pl.copy(synced = true))
                count++
            }

            for (task in localDb.taskDao().getAllTasks(uid)) {
                val ref = root.collection("tasks").document(task.id)
                currentPath = ref.path
                val mutable = mapOf(
                    "subjectId" to task.subjectId.take(128),
                    "title" to task.title.take(200),
                    "details" to task.details.take(1000),
                    "dueDate" to task.dueDate.take(20),
                    "taskType" to TaskType.fromRaw(task.taskType).name,
                    "priority" to SubjectPriority.fromRaw(task.priority).name,
                    "completed" to task.completed,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                upsertDoc(ref, mutable + mapOf("userId" to uid, "semesterId" to task.semesterId, "createdAt" to FieldValue.serverTimestamp()), mutable)
                localDb.taskDao().upsert(task.copy(synced = true))
                count++
            }

            for (rev in localDb.revisionDao().getAllRevisions(uid)) {
                val ref = root.collection("revisions").document(rev.id)
                currentPath = ref.path
                val mutable = mapOf<String, Any?>(
                    "lectureTitle" to rev.lectureTitle.take(200),
                    "scheduledDate" to rev.scheduledDate.take(20),
                    "notes" to rev.notes.take(1000),
                    "completed" to rev.completed,
                    "completedAt" to rev.completedAt,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                upsertDoc(ref, mutable + mapOf("userId" to uid, "semesterId" to rev.semesterId, "subjectId" to rev.subjectId, "lectureId" to rev.lectureId, "createdAt" to FieldValue.serverTimestamp()), mutable)
                localDb.revisionDao().upsert(rev.copy(synced = true))
                count++
            }

            for (note in localDb.notesBookmarksDao().getAllNotes(uid)) {
                val ref = root.collection("notes").document(note.id)
                currentPath = ref.path
                val mutable = mapOf(
                    "subjectId" to note.subjectId.take(128),
                    "chapterId" to note.chapterId.take(128),
                    "lectureId" to note.lectureId.take(128),
                    "title" to note.title.take(200),
                    "content" to note.content.take(10000),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                upsertDoc(ref, mutable + mapOf("userId" to uid, "semesterId" to note.semesterId, "createdAt" to FieldValue.serverTimestamp()), mutable)
                localDb.notesBookmarksDao().upsertNote(note.copy(synced = true))
                count++
            }

            for (bm in localDb.notesBookmarksDao().getAllBookmarks(uid)) {
                val ref = root.collection("bookmarks").document(bm.id)
                currentPath = ref.path
                val mutable = mapOf(
                    "lectureTitle" to bm.lectureTitle.take(200),
                    "label" to bm.label.take(120),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                upsertDoc(ref, mutable + mapOf("userId" to uid, "semesterId" to bm.semesterId, "subjectId" to bm.subjectId, "lectureId" to bm.lectureId, "createdAt" to FieldValue.serverTimestamp()), mutable)
                localDb.notesBookmarksDao().upsertBookmark(bm.copy(synced = true))
                count++
            }

            localDb.settingsAnalyticsDao().getNotificationPrefs(uid)?.let { pref ->
                val ref = root.collection("notification_preferences").document(pref.id)
                currentPath = ref.path
                val mutable = mapOf(
                    "dailyPlanEnabled" to pref.dailyPlanEnabled,
                    "pendingLectureEnabled" to pref.pendingLectureEnabled,
                    "pendingLectureHour" to pref.pendingLectureHour.coerceIn(0, 23),
                    "pendingLectureMinute" to pref.pendingLectureMinute.coerceIn(0, 59),
                    "revisionDueEnabled" to pref.revisionDueEnabled,
                    "revisionDueHour" to pref.revisionDueHour.coerceIn(0, 23),
                    "deadlineEnabled" to pref.deadlineEnabled,
                    "dailySummaryEnabled" to pref.dailySummaryEnabled,
                    "dailySummaryHour" to pref.dailySummaryHour.coerceIn(0, 23),
                    "missedTargetEnabled" to pref.missedTargetEnabled,
                    "missedTargetFirstHour" to pref.missedTargetFirstHour.coerceIn(0, 23),
                    "missedTargetSecondHour" to pref.missedTargetSecondHour.coerceIn(0, 23),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                upsertDoc(ref, mutable + mapOf("userId" to uid, "createdAt" to FieldValue.serverTimestamp()), mutable)
                localDb.settingsAnalyticsDao().upsertNotificationPrefs(pref.copy(synced = true))
                count++
            }

            for (snap in localDb.settingsAnalyticsDao().getAllSnapshots(uid)) {
                val ref = root.collection("analytics_snapshots").document(snap.id)
                currentPath = ref.path
                val mutable = mapOf(
                    "completedLectures" to snap.completedLectures.coerceIn(0, 100000),
                    "totalLectures" to snap.totalLectures.coerceIn(0, 100000),
                    "completedRevisions" to snap.completedRevisions.coerceIn(0, 100000),
                    "progressPercent" to snap.progressPercent.coerceIn(0, 100),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                upsertDoc(ref, mutable + mapOf("userId" to uid, "semesterId" to snap.semesterId, "snapshotDate" to snap.snapshotDate.take(20), "createdAt" to FieldValue.serverTimestamp()), mutable)
                localDb.settingsAnalyticsDao().upsertSnapshot(snap.copy(synced = true))
                count++
            }

            if (label != null) {
                val backup = BackupMetadataEntity(
                    userId = uid,
                    label = label.take(160),
                    recordCount = count,
                    deviceName = "${Build.MANUFACTURER} ${Build.MODEL}".take(120),
                    backupAt = System.currentTimeMillis(),
                    synced = true
                )
                val ref = root.collection("backup_metadata").document(backup.id)
                currentPath = ref.path
                val mutable = mapOf(
                    "label" to backup.label,
                    "recordCount" to backup.recordCount,
                    "deviceName" to backup.deviceName,
                    "backupAt" to backup.backupAt,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                upsertDoc(ref, mutable + mapOf("userId" to uid, "createdAt" to FieldValue.serverTimestamp()), mutable)
                localDb.settingsAnalyticsDao().upsertBackup(backup)
            }

            Result.success(count)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, currentPath)
            Result.failure(e)
        }
    }

    suspend fun pullAllFromCloud(): Result<Int> {
        var currentPath = "users/unauthenticated"
        return try {
            val uid = requireUserId()
            val root = userDoc(uid)
            currentPath = root.path
            var restoredCount = 0

            val userSnap = root.get().await()
            if (userSnap.exists()) {
                val data = userSnap.data ?: emptyMap()
                val existing = localDb.userProfileDao().getUser(uid)
                val remoteUpdated = userSnap.timestampMillis("updatedAt")
                if (existing == null || remoteUpdated >= existing.updatedAt) {
                    localDb.userProfileDao().upsert(
                        UserProfileEntity(
                            id = uid,
                            userId = uid,
                            displayName = data["displayName"] as? String ?: existing?.displayName ?: "Student",
                            email = data["email"] as? String ?: existing?.email ?: "",
                            photoUrl = data["photoUrl"] as? String ?: existing?.photoUrl ?: "",
                            dailyLectureTarget = (data["dailyLectureTarget"] as? Number)?.toInt() ?: 4,
                            studyDaysMask = (data["studyDaysMask"] as? Number)?.toInt() ?: StudyDaysMask.DEFAULT_MON_TO_SAT,
                            themeMode = data["themeMode"] as? String ?: "MIDNIGHT",
                            streakDays = (data["streakDays"] as? Number)?.toInt() ?: 0,
                            lastStudyDate = data["lastStudyDate"] as? String ?: "",
                            examDate = data["examDate"] as? String ?: "",
                            examTitle = data["examTitle"] as? String ?: "",
                            createdAt = userSnap.timestampMillis("createdAt"),
                            updatedAt = remoteUpdated,
                            synced = true
                        )
                    )
                    restoredCount++
                }
            }

            currentPath = "${root.path}/semesters"
            val semDocs = root.collection("semesters").get().await()
            val localSems = localDb.semesterDao().getAllSemesters(uid).associateBy { it.id }
            semDocs.documents.forEach { doc ->
                val d = doc.data ?: return@forEach
                val remoteUpd = doc.timestampMillis("updatedAt")
                val local = localSems[doc.id]
                if (local == null || remoteUpd >= local.updatedAt) {
                    localDb.semesterDao().upsert(
                        SemesterEntity(
                            id = doc.id,
                            userId = uid,
                            name = d["name"] as? String ?: "Semester",
                            startDate = d["startDate"] as? String ?: "2026-01-01",
                            targetEndDate = d["targetEndDate"] as? String ?: "2026-06-01",
                            examDate = d["examDate"] as? String ?: "",
                            archived = d["archived"] as? Boolean ?: false,
                            active = d["active"] as? Boolean ?: false,
                            createdAt = doc.timestampMillis("createdAt"),
                            updatedAt = remoteUpd,
                            synced = true
                        )
                    )
                    restoredCount++
                }
            }

            currentPath = "${root.path}/subjects"
            val subDocs = root.collection("subjects").get().await()
            val localSubs = localDb.syllabusDao().getAllSubjects(uid).associateBy { it.id }
            subDocs.documents.forEach { doc ->
                val d = doc.data ?: return@forEach
                val semId = d["semesterId"] as? String ?: return@forEach
                val remoteUpd = doc.timestampMillis("updatedAt")
                val local = localSubs[doc.id]
                if (local == null || remoteUpd >= local.updatedAt) {
                    localDb.syllabusDao().upsertSubject(
                        SubjectEntity(
                            id = doc.id,
                            userId = uid,
                            semesterId = semId,
                            name = d["name"] as? String ?: "Subject",
                            code = d["code"] as? String ?: "",
                            priority = SubjectPriority.fromRaw(d["priority"] as? String).name,
                            colorHex = d["colorHex"] as? String ?: "#00A3FF",
                            sortOrder = (d["sortOrder"] as? Number)?.toInt() ?: 0,
                            examDate = d["examDate"] as? String ?: "",
                            createdAt = doc.timestampMillis("createdAt"),
                            updatedAt = remoteUpd,
                            synced = true
                        )
                    )
                    restoredCount++
                }
            }

            currentPath = "${root.path}/units"
            val unitDocs = root.collection("units").get().await()
            val localUnits = localDb.syllabusDao().getAllUnits(uid).associateBy { it.id }
            unitDocs.documents.forEach { doc ->
                val d = doc.data ?: return@forEach
                val semId = d["semesterId"] as? String ?: return@forEach
                val subId = d["subjectId"] as? String ?: return@forEach
                val remoteUpd = doc.timestampMillis("updatedAt")
                val local = localUnits[doc.id]
                if (local == null || remoteUpd >= local.updatedAt) {
                    localDb.syllabusDao().upsertUnit(
                        UnitEntity(
                            id = doc.id,
                            userId = uid,
                            semesterId = semId,
                            subjectId = subId,
                            title = d["title"] as? String ?: "Unit",
                            sortOrder = (d["sortOrder"] as? Number)?.toInt() ?: 0,
                            createdAt = doc.timestampMillis("createdAt"),
                            updatedAt = remoteUpd,
                            synced = true
                        )
                    )
                    restoredCount++
                }
            }

            currentPath = "${root.path}/chapters"
            val chapDocs = root.collection("chapters").get().await()
            val localChaps = localDb.syllabusDao().getAllChapters(uid).associateBy { it.id }
            chapDocs.documents.forEach { doc ->
                val d = doc.data ?: return@forEach
                val semId = d["semesterId"] as? String ?: return@forEach
                val subId = d["subjectId"] as? String ?: return@forEach
                val unitId = d["unitId"] as? String ?: return@forEach
                val remoteUpd = doc.timestampMillis("updatedAt")
                val local = localChaps[doc.id]
                if (local == null || remoteUpd >= local.updatedAt) {
                    localDb.syllabusDao().upsertChapter(
                        ChapterEntity(
                            id = doc.id,
                            userId = uid,
                            semesterId = semId,
                            subjectId = subId,
                            unitId = unitId,
                            title = d["title"] as? String ?: "Chapter",
                            sortOrder = (d["sortOrder"] as? Number)?.toInt() ?: 0,
                            createdAt = doc.timestampMillis("createdAt"),
                            updatedAt = remoteUpd,
                            synced = true
                        )
                    )
                    restoredCount++
                }
            }

            currentPath = "${root.path}/lectures"
            val lecDocs = root.collection("lectures").get().await()
            val localLecs = localDb.syllabusDao().getAllLectures(uid).associateBy { it.id }
            lecDocs.documents.forEach { doc ->
                val d = doc.data ?: return@forEach
                val semId = d["semesterId"] as? String ?: return@forEach
                val subId = d["subjectId"] as? String ?: return@forEach
                val unitId = d["unitId"] as? String ?: return@forEach
                val chapId = d["chapterId"] as? String ?: return@forEach
                val remoteUpd = doc.timestampMillis("updatedAt")
                val local = localLecs[doc.id]
                if (local == null || remoteUpd >= local.updatedAt) {
                    localDb.syllabusDao().upsertLecture(
                        LectureEntity(
                            id = doc.id,
                            userId = uid,
                            semesterId = semId,
                            subjectId = subId,
                            unitId = unitId,
                            chapterId = chapId,
                            title = d["title"] as? String ?: "Lecture",
                            description = d["description"] as? String ?: "",
                            durationLabel = d["durationLabel"] as? String ?: "",
                            completed = d["completed"] as? Boolean ?: false,
                            completedAt = (d["completedAt"] as? Number)?.toLong(),
                            sortOrder = (d["sortOrder"] as? Number)?.toInt() ?: 0,
                            createdAt = doc.timestampMillis("createdAt"),
                            updatedAt = remoteUpd,
                            synced = true
                        )
                    )
                    restoredCount++
                }
            }

            currentPath = "${root.path}/daily_plans"
            root.collection("daily_plans").get().await().documents.forEach { doc ->
                val d = doc.data ?: return@forEach
                val semId = d["semesterId"] as? String ?: return@forEach
                localDb.plannerDao().upsertDailyPlan(
                    DailyPlanEntity(
                        id = doc.id,
                        userId = uid,
                        semesterId = semId,
                        planDate = d["planDate"] as? String ?: "",
                        targetCount = (d["targetCount"] as? Number)?.toInt() ?: 0,
                        completedCount = (d["completedCount"] as? Number)?.toInt() ?: 0,
                        recalculated = d["recalculated"] as? Boolean ?: false,
                        timezoneId = d["timezoneId"] as? String ?: "UTC",
                        createdAt = doc.timestampMillis("createdAt"),
                        updatedAt = doc.timestampMillis("updatedAt"),
                        synced = true
                    )
                )
                restoredCount++
            }

            currentPath = "${root.path}/planned_lectures"
            root.collection("planned_lectures").get().await().documents.forEach { doc ->
                val d = doc.data ?: return@forEach
                val planId = d["dailyPlanId"] as? String ?: return@forEach
                val lecId = d["lectureId"] as? String ?: return@forEach
                val subId = d["subjectId"] as? String ?: return@forEach
                localDb.plannerDao().upsertPlannedLecture(
                    PlannedLectureEntity(
                        id = doc.id,
                        userId = uid,
                        dailyPlanId = planId,
                        lectureId = lecId,
                        subjectId = subId,
                        planDate = d["planDate"] as? String ?: "",
                        completed = d["completed"] as? Boolean ?: false,
                        carriedOver = d["carriedOver"] as? Boolean ?: false,
                        sortOrder = (d["sortOrder"] as? Number)?.toInt() ?: 0,
                        createdAt = doc.timestampMillis("createdAt"),
                        updatedAt = doc.timestampMillis("updatedAt"),
                        synced = true
                    )
                )
                restoredCount++
            }

            currentPath = "${root.path}/tasks"
            root.collection("tasks").get().await().documents.forEach { doc ->
                val d = doc.data ?: return@forEach
                val semId = d["semesterId"] as? String ?: return@forEach
                localDb.taskDao().upsert(
                    TaskEntity(
                        id = doc.id,
                        userId = uid,
                        semesterId = semId,
                        subjectId = d["subjectId"] as? String ?: "",
                        title = d["title"] as? String ?: "Task",
                        details = d["details"] as? String ?: "",
                        dueDate = d["dueDate"] as? String ?: "",
                        taskType = TaskType.fromRaw(d["taskType"] as? String).name,
                        priority = SubjectPriority.fromRaw(d["priority"] as? String).name,
                        completed = d["completed"] as? Boolean ?: false,
                        createdAt = doc.timestampMillis("createdAt"),
                        updatedAt = doc.timestampMillis("updatedAt"),
                        synced = true
                    )
                )
                restoredCount++
            }

            currentPath = "${root.path}/revisions"
            root.collection("revisions").get().await().documents.forEach { doc ->
                val d = doc.data ?: return@forEach
                val semId = d["semesterId"] as? String ?: return@forEach
                val subId = d["subjectId"] as? String ?: return@forEach
                val lecId = d["lectureId"] as? String ?: return@forEach
                localDb.revisionDao().upsert(
                    RevisionEntity(
                        id = doc.id,
                        userId = uid,
                        semesterId = semId,
                        subjectId = subId,
                        lectureId = lecId,
                        lectureTitle = d["lectureTitle"] as? String ?: "Revision",
                        scheduledDate = d["scheduledDate"] as? String ?: "",
                        notes = d["notes"] as? String ?: "",
                        completed = d["completed"] as? Boolean ?: false,
                        completedAt = (d["completedAt"] as? Number)?.toLong(),
                        createdAt = doc.timestampMillis("createdAt"),
                        updatedAt = doc.timestampMillis("updatedAt"),
                        synced = true
                    )
                )
                restoredCount++
            }

            currentPath = "${root.path}/notes"
            root.collection("notes").get().await().documents.forEach { doc ->
                val d = doc.data ?: return@forEach
                val semId = d["semesterId"] as? String ?: return@forEach
                localDb.notesBookmarksDao().upsertNote(
                    NoteEntity(
                        id = doc.id,
                        userId = uid,
                        semesterId = semId,
                        subjectId = d["subjectId"] as? String ?: "",
                        chapterId = d["chapterId"] as? String ?: "",
                        lectureId = d["lectureId"] as? String ?: "",
                        title = d["title"] as? String ?: "Note",
                        content = d["content"] as? String ?: "",
                        createdAt = doc.timestampMillis("createdAt"),
                        updatedAt = doc.timestampMillis("updatedAt"),
                        synced = true
                    )
                )
                restoredCount++
            }

            currentPath = "${root.path}/bookmarks"
            root.collection("bookmarks").get().await().documents.forEach { doc ->
                val d = doc.data ?: return@forEach
                val semId = d["semesterId"] as? String ?: return@forEach
                val subId = d["subjectId"] as? String ?: return@forEach
                val lecId = d["lectureId"] as? String ?: return@forEach
                localDb.notesBookmarksDao().upsertBookmark(
                    BookmarkEntity(
                        id = doc.id,
                        userId = uid,
                        semesterId = semId,
                        subjectId = subId,
                        lectureId = lecId,
                        lectureTitle = d["lectureTitle"] as? String ?: "Lecture",
                        label = d["label"] as? String ?: "",
                        createdAt = doc.timestampMillis("createdAt"),
                        updatedAt = doc.timestampMillis("updatedAt"),
                        synced = true
                    )
                )
                restoredCount++
            }

            currentPath = "${root.path}/notification_preferences"
            root.collection("notification_preferences").get().await().documents.firstOrNull()?.let { doc ->
                val d = doc.data ?: return@let
                localDb.settingsAnalyticsDao().upsertNotificationPrefs(
                    NotificationPreferenceEntity(
                        id = doc.id,
                        userId = uid,
                        dailyPlanEnabled = d["dailyPlanEnabled"] as? Boolean ?: true,
                        pendingLectureEnabled = d["pendingLectureEnabled"] as? Boolean ?: true,
                        pendingLectureHour = (d["pendingLectureHour"] as? Number)?.toInt() ?: 9,
                        pendingLectureMinute = (d["pendingLectureMinute"] as? Number)?.toInt() ?: 0,
                        revisionDueEnabled = d["revisionDueEnabled"] as? Boolean ?: true,
                        revisionDueHour = (d["revisionDueHour"] as? Number)?.toInt() ?: 10,
                        deadlineEnabled = d["deadlineEnabled"] as? Boolean ?: true,
                        dailySummaryEnabled = d["dailySummaryEnabled"] as? Boolean ?: true,
                        dailySummaryHour = (d["dailySummaryHour"] as? Number)?.toInt() ?: 21,
                        missedTargetEnabled = d["missedTargetEnabled"] as? Boolean ?: true,
                        missedTargetFirstHour = (d["missedTargetFirstHour"] as? Number)?.toInt() ?: 14,
                        missedTargetSecondHour = (d["missedTargetSecondHour"] as? Number)?.toInt() ?: 19,
                        createdAt = doc.timestampMillis("createdAt"),
                        updatedAt = doc.timestampMillis("updatedAt"),
                        synced = true
                    )
                )
                restoredCount++
            }

            currentPath = "${root.path}/analytics_snapshots"
            root.collection("analytics_snapshots").get().await().documents.forEach { doc ->
                val d = doc.data ?: return@forEach
                val semId = d["semesterId"] as? String ?: return@forEach
                localDb.settingsAnalyticsDao().upsertSnapshot(
                    AnalyticsSnapshotEntity(
                        id = doc.id,
                        userId = uid,
                        semesterId = semId,
                        snapshotDate = d["snapshotDate"] as? String ?: "",
                        completedLectures = (d["completedLectures"] as? Number)?.toInt() ?: 0,
                        totalLectures = (d["totalLectures"] as? Number)?.toInt() ?: 0,
                        completedRevisions = (d["completedRevisions"] as? Number)?.toInt() ?: 0,
                        progressPercent = (d["progressPercent"] as? Number)?.toInt() ?: 0,
                        createdAt = doc.timestampMillis("createdAt"),
                        updatedAt = doc.timestampMillis("updatedAt"),
                        synced = true
                    )
                )
                restoredCount++
            }

            currentPath = "${root.path}/backup_metadata"
            root.collection("backup_metadata").get().await().documents.forEach { doc ->
                val d = doc.data ?: return@forEach
                localDb.settingsAnalyticsDao().upsertBackup(
                    BackupMetadataEntity(
                        id = doc.id,
                        userId = uid,
                        label = d["label"] as? String ?: "Cloud Backup",
                        recordCount = (d["recordCount"] as? Number)?.toInt() ?: 0,
                        deviceName = d["deviceName"] as? String ?: "Android",
                        backupAt = (d["backupAt"] as? Number)?.toLong() ?: doc.timestampMillis("createdAt"),
                        createdAt = doc.timestampMillis("createdAt"),
                        updatedAt = doc.timestampMillis("updatedAt"),
                        synced = true
                    )
                )
            }

            Result.success(restoredCount)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, currentPath)
            Result.failure(e)
        }
    }

    suspend fun exportAllAsJson(userId: String): String {
        val root = JSONObject()
        root.put("app", "StudyFlow")
        root.put("exportedAt", System.currentTimeMillis())
        root.put("userId", userId)

        localDb.userProfileDao().getUser(userId)?.let { u ->
            root.put("user", JSONObject().apply {
                put("displayName", u.displayName)
                put("email", u.email)
                put("dailyLectureTarget", u.dailyLectureTarget)
                put("studyDaysMask", u.studyDaysMask)
                put("streakDays", u.streakDays)
                put("examDate", u.examDate)
                put("examTitle", u.examTitle)
            })
        }

        root.put("semesters", JSONArray().apply {
            localDb.semesterDao().getAllSemesters(userId).forEach { s ->
                put(JSONObject().apply {
                    put("id", s.id); put("name", s.name); put("startDate", s.startDate)
                    put("targetEndDate", s.targetEndDate); put("archived", s.archived); put("active", s.active)
                })
            }
        })
        root.put("subjects", JSONArray().apply {
            localDb.syllabusDao().getAllSubjects(userId).forEach { s ->
                put(JSONObject().apply {
                    put("id", s.id); put("semesterId", s.semesterId); put("name", s.name)
                    put("code", s.code); put("priority", s.priority); put("examDate", s.examDate)
                })
            }
        })
        root.put("lectures", JSONArray().apply {
            localDb.syllabusDao().getAllLectures(userId).forEach { l ->
                put(JSONObject().apply {
                    put("id", l.id); put("subjectId", l.subjectId); put("unitId", l.unitId)
                    put("chapterId", l.chapterId); put("title", l.title); put("completed", l.completed)
                    put("durationLabel", l.durationLabel)
                })
            }
        })
        root.put("tasks", JSONArray().apply {
            localDb.taskDao().getAllTasks(userId).forEach { t ->
                put(JSONObject().apply {
                    put("id", t.id); put("title", t.title); put("dueDate", t.dueDate)
                    put("taskType", t.taskType); put("completed", t.completed)
                })
            }
        })
        root.put("revisions", JSONArray().apply {
            localDb.revisionDao().getAllRevisions(userId).forEach { r ->
                put(JSONObject().apply {
                    put("id", r.id); put("lectureTitle", r.lectureTitle); put("scheduledDate", r.scheduledDate)
                    put("completed", r.completed)
                })
            }
        })
        root.put("notes", JSONArray().apply {
            localDb.notesBookmarksDao().getAllNotes(userId).forEach { n ->
                put(JSONObject().apply {
                    put("id", n.id); put("title", n.title); put("content", n.content)
                })
            }
        })
        return root.toString(2)
    }

    private fun DocumentSnapshot.timestampMillis(field: String): Long {
        return getTimestamp(field, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.toDate()?.time
            ?: System.currentTimeMillis()
    }
}
