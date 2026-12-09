package com.example.ui.viewmodel

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.*
import com.example.data.repository.DateUtils
import com.example.data.repository.StudyFlowRepository
import com.example.domain.*
import com.example.ui.theme.StudyFlowThemeVariant
import com.example.ui.theme.SubjectPalette
import com.example.worker.StudyFlowWorkScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class StudyFlowUiState(
    val isLoading: Boolean = true,
    val isSyncing: Boolean = false,
    val isGeneratingPlan: Boolean = false,
    val userProfile: UserProfileEntity? = null,
    val semesters: List<SemesterEntity> = emptyList(),
    val activeSemester: SemesterEntity? = null,
    val viewingSemester: SemesterEntity? = null,
    val subjects: List<SubjectEntity> = emptyList(),
    val units: List<UnitEntity> = emptyList(),
    val chapters: List<ChapterEntity> = emptyList(),
    val lectures: List<LectureEntity> = emptyList(),
    val dailyPlans: List<DailyPlanEntity> = emptyList(),
    val plannedLectures: List<PlannedLectureEntity> = emptyList(),
    val tasks: List<TaskEntity> = emptyList(),
    val revisions: List<RevisionEntity> = emptyList(),
    val notes: List<NoteEntity> = emptyList(),
    val bookmarks: List<BookmarkEntity> = emptyList(),
    val notificationPrefs: NotificationPreferenceEntity? = null,
    val snapshots: List<AnalyticsSnapshotEntity> = emptyList(),
    val backups: List<BackupMetadataEntity> = emptyList(),
    val statusMessage: String? = null,
    val errorMessage: String? = null
) {
    val themeVariant: StudyFlowThemeVariant
        get() = StudyFlowThemeVariant.fromRaw(userProfile?.themeMode)

    val isViewingArchived: Boolean
        get() = viewingSemester != null && viewingSemester.archived

    val todayIso: String
        get() = DateUtils.todayIso()

    val totalSubjects: Int get() = subjects.size
    val totalUnits: Int get() = units.size
    val totalChapters: Int get() = chapters.size
    val totalLectures: Int get() = lectures.size
    val completedLectures: Int get() = lectures.count { it.completed }
    val pendingLectures: Int get() = lectures.count { !it.completed }
    val overallProgressPercent: Int
        get() = if (totalLectures == 0) 0 else ((completedLectures * 100f) / totalLectures).toInt().coerceIn(0, 100)

    val todayPlannedLectures: List<PlannedLectureEntity>
        get() = plannedLectures.filter { it.planDate == todayIso }

    val todayProgressPercent: Int
        get() {
            val todayItems = todayPlannedLectures
            if (todayItems.isEmpty()) return overallProgressPercent
            val done = todayItems.count { it.completed }
            return ((done * 100f) / todayItems.size).toInt().coerceIn(0, 100)
        }

    val pendingRevisions: List<RevisionEntity>
        get() = revisions.filter { !it.completed }

    val completedRevisions: List<RevisionEntity>
        get() = revisions.filter { it.completed }

    val todayTasks: List<TaskEntity>
        get() = tasks.filter { !it.completed && it.dueDate <= todayIso }

    val upcomingDeadlines: List<TaskEntity>
        get() = tasks.filter { !it.completed && it.taskType != TaskType.TASK.name && it.dueDate >= todayIso }
            .sortedBy { it.dueDate }

    val effectiveExamDate: String
        get() = userProfile?.examDate?.takeIf { it.isNotBlank() }
            ?: viewingSemester?.examDate?.takeIf { it.isNotBlank() }
            ?: ""

    val examCountdownDays: Int?
        get() {
            val date = effectiveExamDate
            if (date.isBlank()) return null
            return DateUtils.daysBetween(todayIso, date)
        }
}

@OptIn(ExperimentalCoroutinesApi::class)
class StudyFlowViewModel(
    private val repository: StudyFlowRepository,
    private val plannerEngine: SmartLecturePlannerEngine,
    val currentUserId: String,
    private val initialDisplayName: String,
    private val initialEmail: String,
    private val initialPhotoUrl: String
) : ViewModel() {

    private val selectedSemesterOverride = MutableStateFlow<String?>(null)
    private val transientFlags = MutableStateFlow(TransientFlags())

    private data class TransientFlags(
        val isInitializing: Boolean = true,
        val isSyncing: Boolean = false,
        val isGeneratingPlan: Boolean = false,
        val statusMessage: String? = null,
        val errorMessage: String? = null
    )

    private val userFlow = repository.observeUser(currentUserId)
    private val semestersFlow = repository.observeSemesters(currentUserId)
    private val notifPrefsFlow = repository.observeNotificationPrefs(currentUserId)
    private val backupsFlow = repository.observeBackups(currentUserId)
    private val plannedLecturesFlow = repository.observePlannedLectures(currentUserId)

    private val effectiveSemesterFlow: Flow<SemesterEntity?> = combine(
        semestersFlow,
        selectedSemesterOverride
    ) { semesters, overrideId ->
        val active = semesters.firstOrNull { it.active && !it.archived } ?: semesters.firstOrNull()
        if (overrideId != null) semesters.firstOrNull { it.id == overrideId } ?: active else active
    }

    private data class SemesterScopedData(
        val subjects: List<SubjectEntity> = emptyList(),
        val units: List<UnitEntity> = emptyList(),
        val chapters: List<ChapterEntity> = emptyList(),
        val lectures: List<LectureEntity> = emptyList(),
        val dailyPlans: List<DailyPlanEntity> = emptyList(),
        val tasks: List<TaskEntity> = emptyList(),
        val revisions: List<RevisionEntity> = emptyList(),
        val notes: List<NoteEntity> = emptyList(),
        val bookmarks: List<BookmarkEntity> = emptyList(),
        val snapshots: List<AnalyticsSnapshotEntity> = emptyList()
    )

    private val semesterDataFlow: Flow<SemesterScopedData> = effectiveSemesterFlow.flatMapLatest { sem ->
        if (sem == null) {
            flowOf(SemesterScopedData())
        } else {
            val syllabusFlow = combine(
                repository.observeSubjects(currentUserId, sem.id),
                repository.observeUnits(currentUserId, sem.id),
                repository.observeChapters(currentUserId, sem.id),
                repository.observeLectures(currentUserId, sem.id),
                repository.observeDailyPlans(currentUserId, sem.id)
            ) { subs, units, chaps, lecs, plans ->
                SemesterScopedData(
                    subjects = subs,
                    units = units,
                    chapters = chaps,
                    lectures = lecs,
                    dailyPlans = plans
                )
            }
            val secondaryFlow = combine(
                repository.observeTasks(currentUserId, sem.id),
                repository.observeRevisions(currentUserId, sem.id),
                repository.observeNotes(currentUserId, sem.id),
                repository.observeBookmarks(currentUserId, sem.id),
                repository.observeSnapshots(currentUserId, sem.id)
            ) { tasks, revs, notes, bms, snaps ->
                SemesterScopedData(
                    tasks = tasks,
                    revisions = revs,
                    notes = notes,
                    bookmarks = bms,
                    snapshots = snaps
                )
            }
            combine(syllabusFlow, secondaryFlow) { a, b ->
                a.copy(
                    tasks = b.tasks,
                    revisions = b.revisions,
                    notes = b.notes,
                    bookmarks = b.bookmarks,
                    snapshots = b.snapshots
                )
            }
        }
    }

    val uiState: StateFlow<StudyFlowUiState> = combine(
        combine(userFlow, semestersFlow, effectiveSemesterFlow, notifPrefsFlow, backupsFlow) { u, sems, viewSem, prefs, bkps ->
            Triple(u, sems, Triple(viewSem, prefs, bkps))
        },
        combine(semesterDataFlow, plannedLecturesFlow, transientFlags) { data, planned, flags ->
            Triple(data, planned, flags)
        }
    ) { left, right ->
        val (user, semesters, extra) = left
        val (viewingSem, prefs, backups) = extra
        val (data, planned, flags) = right
        val activeSem = semesters.firstOrNull { it.active && !it.archived } ?: semesters.firstOrNull()
        val activePlanIds = data.dailyPlans.map { it.id }.toSet()
        StudyFlowUiState(
            isLoading = flags.isInitializing,
            isSyncing = flags.isSyncing,
            isGeneratingPlan = flags.isGeneratingPlan,
            userProfile = user,
            semesters = semesters,
            activeSemester = activeSem,
            viewingSemester = viewingSem,
            subjects = data.subjects,
            units = data.units,
            chapters = data.chapters,
            lectures = data.lectures,
            dailyPlans = data.dailyPlans,
            plannedLectures = planned.filter { it.dailyPlanId in activePlanIds },
            tasks = data.tasks,
            revisions = data.revisions,
            notes = data.notes,
            bookmarks = data.bookmarks,
            notificationPrefs = prefs,
            snapshots = data.snapshots,
            backups = backups,
            statusMessage = flags.statusMessage,
            errorMessage = flags.errorMessage
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = StudyFlowUiState()
    )

    init {
        initializeSession()
    }

    private fun initializeSession() {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val activeSem = repository.ensureInitialized(
                    userId = currentUserId,
                    displayName = initialDisplayName,
                    email = initialEmail,
                    photoUrl = initialPhotoUrl
                )
                val user = repository.db.userProfileDao().getUser(currentUserId)
                if (user != null) {
                    // Recover missed midnight plan or rollover overdue tasks silently
                    plannerEngine.generateOrRecalculatePlan(
                        userId = currentUserId,
                        semester = activeSem,
                        userProfile = user,
                        startDateIso = DateUtils.todayIso(),
                        forceRecalculate = false
                    )
                }
                repository.recordTodayAnalyticsSnapshot(currentUserId, activeSem.id)
            }
            transientFlags.update { it.copy(isInitializing = false) }
            // Non-blocking background cloud sync attempt when online
            syncNow(silent = true)
        }
    }

    fun clearMessages() {
        transientFlags.update { it.copy(statusMessage = null, errorMessage = null) }
    }

    private fun showStatus(msg: String) {
        transientFlags.update { it.copy(statusMessage = msg, errorMessage = null) }
    }

    private fun showError(msg: String) {
        transientFlags.update { it.copy(errorMessage = msg, statusMessage = null) }
    }

    // --- SYLLABUS OPERATIONS ---

    fun addOrUpdateSubject(
        existing: SubjectEntity? = null,
        name: String,
        code: String,
        priority: SubjectPriority,
        colorHex: String,
        examDate: String
    ) {
        val sem = uiState.value.viewingSemester ?: return
        val cleanName = name.trim()
        if (cleanName.isBlank()) {
            showError("Subject name cannot be empty.")
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            val entity = existing?.copy(
                name = cleanName.take(120),
                code = code.trim().take(40),
                priority = priority.name,
                colorHex = colorHex,
                examDate = examDate.trim().take(20),
                updatedAt = now,
                synced = false
            ) ?: SubjectEntity(
                userId = currentUserId,
                semesterId = sem.id,
                name = cleanName.take(120),
                code = code.trim().take(40),
                priority = priority.name,
                colorHex = colorHex.ifBlank { SubjectPalette[uiState.value.subjects.size % SubjectPalette.size] },
                sortOrder = uiState.value.subjects.size,
                examDate = examDate.trim().take(20),
                createdAt = now,
                updatedAt = now
            )
            repository.saveSubject(entity)
            showStatus(if (existing == null) "Subject added" else "Subject updated")
        }
    }

    fun deleteSubject(subject: SubjectEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.deleteSubject(currentUserId, subject.id)
            recalculatePlanInternal(silent = true)
            showStatus("Subject deleted & plan updated")
        }
    }

    fun moveSubject(subjectId: String, direction: Int) {
        val list = uiState.value.subjects.toMutableList()
        val idx = list.indexOfFirst { it.id == subjectId }
        val target = idx + direction
        if (idx < 0 || target !in list.indices) return
        val item = list.removeAt(idx)
        list.add(target, item)
        viewModelScope.launch(Dispatchers.IO) {
            repository.reorderSubjects(list)
        }
    }

    fun addOrUpdateUnit(existing: UnitEntity? = null, subjectId: String, title: String) {
        val sem = uiState.value.viewingSemester ?: return
        val clean = title.trim()
        if (clean.isBlank()) {
            showError("Unit title cannot be empty.")
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            val siblingCount = uiState.value.units.count { it.subjectId == subjectId }
            val entity = existing?.copy(title = clean.take(160), updatedAt = now, synced = false)
                ?: UnitEntity(
                    userId = currentUserId,
                    semesterId = sem.id,
                    subjectId = subjectId,
                    title = clean.take(160),
                    sortOrder = siblingCount,
                    createdAt = now,
                    updatedAt = now
                )
            repository.saveUnit(entity)
            showStatus(if (existing == null) "Unit added" else "Unit updated")
        }
    }

    fun deleteUnit(unit: UnitEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.deleteUnit(currentUserId, unit.id)
            recalculatePlanInternal(silent = true)
            showStatus("Unit removed")
        }
    }

    fun addOrUpdateChapter(existing: ChapterEntity? = null, subjectId: String, unitId: String, title: String) {
        val sem = uiState.value.viewingSemester ?: return
        val clean = title.trim()
        if (clean.isBlank()) {
            showError("Chapter title cannot be empty.")
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            val siblingCount = uiState.value.chapters.count { it.unitId == unitId }
            val entity = existing?.copy(title = clean.take(180), updatedAt = now, synced = false)
                ?: ChapterEntity(
                    userId = currentUserId,
                    semesterId = sem.id,
                    subjectId = subjectId,
                    unitId = unitId,
                    title = clean.take(180),
                    sortOrder = siblingCount,
                    createdAt = now,
                    updatedAt = now
                )
            repository.saveChapter(entity)
            showStatus(if (existing == null) "Chapter added" else "Chapter updated")
        }
    }

    fun deleteChapter(chapter: ChapterEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.deleteChapter(currentUserId, chapter.id)
            recalculatePlanInternal(silent = true)
            showStatus("Chapter removed")
        }
    }

    fun addOrUpdateLecture(
        existing: LectureEntity? = null,
        subjectId: String,
        unitId: String,
        chapterId: String,
        title: String,
        description: String,
        durationLabel: String
    ) {
        val sem = uiState.value.viewingSemester ?: return
        val clean = title.trim()
        if (clean.isBlank()) {
            showError("Lecture title cannot be empty.")
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            val siblingCount = uiState.value.lectures.count { it.chapterId == chapterId }
            val entity = existing?.copy(
                title = clean.take(200),
                description = description.trim().take(1000),
                durationLabel = durationLabel.trim().take(40),
                updatedAt = now,
                synced = false
            ) ?: LectureEntity(
                userId = currentUserId,
                semesterId = sem.id,
                subjectId = subjectId,
                unitId = unitId,
                chapterId = chapterId,
                title = clean.take(200),
                description = description.trim().take(1000),
                durationLabel = durationLabel.trim().take(40),
                completed = false,
                sortOrder = siblingCount,
                createdAt = now,
                updatedAt = now
            )
            repository.saveLecture(entity)
            recalculatePlanInternal(silent = true)
            showStatus(if (existing == null) "Lecture added" else "Lecture updated")
        }
    }

    fun deleteLecture(lecture: LectureEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.deleteLecture(currentUserId, lecture.semesterId, lecture.id)
            recalculatePlanInternal(silent = true)
            showStatus("Lecture deleted")
        }
    }

    fun moveLecture(chapterId: String, lectureId: String, direction: Int) {
        val list = uiState.value.lectures.filter { it.chapterId == chapterId }.toMutableList()
        val idx = list.indexOfFirst { it.id == lectureId }
        val target = idx + direction
        if (idx < 0 || target !in list.indices) return
        val item = list.removeAt(idx)
        list.add(target, item)
        viewModelScope.launch(Dispatchers.IO) {
            repository.reorderLectures(list)
        }
    }

    fun toggleLectureCompleted(lecture: LectureEntity, completed: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.toggleLectureCompleted(lecture, completed)
        }
    }

    fun togglePlannedLectureCompleted(plannedLecture: PlannedLectureEntity, completed: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            val lecture = repository.db.syllabusDao().getLectureById(plannedLecture.lectureId, currentUserId)
            if (lecture != null) {
                repository.toggleLectureCompleted(lecture, completed)
            }
        }
    }

    // --- PDF SYLLABUS IMPORT ---

    suspend fun extractPdfDraft(context: Context, uri: Uri): ParsedSyllabusDraft =
        withContext(Dispatchers.IO) {
            PdfSyllabusExtractor.extractFromUri(context, uri)
        }

    fun confirmImportSyllabusDraft(
        draft: ParsedSyllabusDraft,
        priority: SubjectPriority = SubjectPriority.MEDIUM
    ) {
        val sem = uiState.value.viewingSemester ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            val subject = SubjectEntity(
                userId = currentUserId,
                semesterId = sem.id,
                name = draft.subjectName.trim().ifBlank { "Imported Subject" }.take(120),
                code = draft.subjectCode.trim().take(40),
                priority = priority.name,
                colorHex = SubjectPalette[uiState.value.subjects.size % SubjectPalette.size],
                sortOrder = uiState.value.subjects.size,
                createdAt = now,
                updatedAt = now
            )
            repository.saveSubject(subject)

            var lectureCount = 0
            draft.units.forEachIndexed { uIdx, du ->
                val unit = UnitEntity(
                    userId = currentUserId,
                    semesterId = sem.id,
                    subjectId = subject.id,
                    title = du.title.trim().ifBlank { "Unit ${uIdx + 1}" }.take(160),
                    sortOrder = uIdx,
                    createdAt = now,
                    updatedAt = now
                )
                repository.saveUnit(unit)
                du.chapters.forEachIndexed { cIdx, dc ->
                    val chap = ChapterEntity(
                        userId = currentUserId,
                        semesterId = sem.id,
                        subjectId = subject.id,
                        unitId = unit.id,
                        title = dc.title.trim().ifBlank { "Chapter ${cIdx + 1}" }.take(180),
                        sortOrder = cIdx,
                        createdAt = now,
                        updatedAt = now
                    )
                    repository.saveChapter(chap)
                    dc.lectures.forEachIndexed { lIdx, title ->
                        val cleanTitle = title.trim()
                        if (cleanTitle.isNotBlank()) {
                            repository.saveLecture(
                                LectureEntity(
                                    userId = currentUserId,
                                    semesterId = sem.id,
                                    subjectId = subject.id,
                                    unitId = unit.id,
                                    chapterId = chap.id,
                                    title = cleanTitle.take(200),
                                    sortOrder = lIdx,
                                    createdAt = now,
                                    updatedAt = now
                                )
                            )
                            lectureCount++
                        }
                    }
                }
            }
            recalculatePlanInternal(silent = true)
            showStatus("Imported ${subject.name} ($lectureCount lectures) & recalculated plan")
        }
    }

    // --- PLANNER OPERATIONS ---

    fun generateOrRecalculatePlan(forceRecalculate: Boolean = true) {
        viewModelScope.launch(Dispatchers.IO) {
            recalculatePlanInternal(silent = false, force = forceRecalculate)
        }
    }

    private suspend fun recalculatePlanInternal(silent: Boolean, force: Boolean = true) {
        val sem = uiState.value.activeSemester ?: return
        val user = repository.db.userProfileDao().getUser(currentUserId) ?: return
        if (!silent) transientFlags.update { it.copy(isGeneratingPlan = true) }
        val result = runCatching {
            plannerEngine.generateOrRecalculatePlan(
                userId = currentUserId,
                semester = sem,
                userProfile = user,
                startDateIso = DateUtils.todayIso(),
                forceRecalculate = force
            )
        }
        if (!silent) {
            transientFlags.update { it.copy(isGeneratingPlan = false) }
            result.onSuccess { res ->
                val msg = if (res.lecturesScheduled == 0) {
                    "No pending lectures left to schedule."
                } else {
                    "Scheduled ${res.lecturesScheduled} lectures across ${res.daysScheduled} study days (${res.recommendedDailyTarget}/day)"
                }
                showStatus(msg)
            }.onFailure {
                showError(it.localizedMessage ?: "Failed to generate plan")
            }
        }
    }

    fun scaffoldAndPlanSyllabus(
        subjectCount: Int,
        unitsPerSubject: Int,
        chaptersPerUnit: Int,
        lecturesPerChapter: Int,
        targetEndDate: String,
        priority: SubjectPriority
    ) {
        val sem = uiState.value.activeSemester ?: return
        viewModelScope.launch(Dispatchers.IO) {
            transientFlags.update { it.copy(isGeneratingPlan = true) }
            runCatching {
                if (targetEndDate.isNotBlank()) {
                    repository.renameSemester(sem, sem.name, targetEndDate, sem.examDate)
                }
                plannerEngine.scaffoldQuickSyllabus(
                    userId = currentUserId,
                    semesterId = sem.id,
                    subjectCount = subjectCount,
                    unitsPerSubject = unitsPerSubject,
                    chaptersPerUnit = chaptersPerUnit,
                    lecturesPerChapter = lecturesPerChapter,
                    defaultPriority = priority
                )
                val updatedSem = repository.db.semesterDao().getActiveSemester(currentUserId) ?: sem
                val user = repository.db.userProfileDao().getUser(currentUserId) ?: return@runCatching
                plannerEngine.generateOrRecalculatePlan(currentUserId, updatedSem, user, DateUtils.todayIso(), true)
            }.onSuccess {
                showStatus("Syllabus scaffolded & smart plan generated")
            }.onFailure {
                showError(it.localizedMessage ?: "Failed to scaffold syllabus")
            }
            transientFlags.update { it.copy(isGeneratingPlan = false) }
        }
    }

    fun updateDailyTarget(newTarget: Int) {
        val user = uiState.value.userProfile ?: return
        val clamped = newTarget.coerceIn(1, 50)
        viewModelScope.launch(Dispatchers.IO) {
            repository.updateUserProfile(user.copy(dailyLectureTarget = clamped))
            recalculatePlanInternal(silent = true)
            showStatus("Daily target set to $clamped lectures")
        }
    }

    fun toggleStudyDay(dayBit: Int) {
        val user = uiState.value.userProfile ?: return
        val updatedMask = StudyDaysMask.toggleDay(user.studyDaysMask, dayBit)
        if (updatedMask == user.studyDaysMask) {
            showError("At least one weekly study day must stay enabled.")
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            repository.updateUserProfile(user.copy(studyDaysMask = updatedMask))
            recalculatePlanInternal(silent = true)
        }
    }

    fun updateTargetCompletionDate(newDateIso: String) {
        val sem = uiState.value.activeSemester ?: return
        viewModelScope.launch(Dispatchers.IO) {
            repository.renameSemester(sem, sem.name, newDateIso, sem.examDate)
            recalculatePlanInternal(silent = true)
            showStatus("Target date updated to $newDateIso")
        }
    }

    fun updateExamCountdown(examTitle: String, examDateIso: String) {
        val user = uiState.value.userProfile ?: return
        viewModelScope.launch(Dispatchers.IO) {
            repository.updateUserProfile(
                user.copy(examTitle = examTitle.trim().take(120), examDate = examDateIso.trim().take(20))
            )
            showStatus(if (examDateIso.isBlank()) "Exam countdown cleared" else "Exam countdown saved")
        }
    }

    // --- TASKS & DEADLINES ---

    fun addOrUpdateTask(
        existing: TaskEntity? = null,
        title: String,
        details: String,
        dueDate: String,
        taskType: TaskType,
        priority: SubjectPriority,
        subjectId: String = ""
    ) {
        val sem = uiState.value.viewingSemester ?: return
        val clean = title.trim()
        if (clean.isBlank()) {
            showError("Task title cannot be empty.")
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            val entity = existing?.copy(
                title = clean.take(200),
                details = details.trim().take(1000),
                dueDate = dueDate.ifBlank { DateUtils.todayIso() },
                taskType = taskType.name,
                priority = priority.name,
                subjectId = subjectId,
                updatedAt = now,
                synced = false
            ) ?: TaskEntity(
                userId = currentUserId,
                semesterId = sem.id,
                subjectId = subjectId,
                title = clean.take(200),
                details = details.trim().take(1000),
                dueDate = dueDate.ifBlank { DateUtils.todayIso() },
                taskType = taskType.name,
                priority = priority.name,
                completed = false,
                createdAt = now,
                updatedAt = now
            )
            repository.saveTask(entity)
            showStatus(if (existing == null) "${taskType.label} created" else "${taskType.label} updated")
        }
    }

    fun toggleTaskCompleted(task: TaskEntity, completed: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.saveTask(task.copy(completed = completed))
        }
    }

    fun deleteTask(task: TaskEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.deleteTask(currentUserId, task.id)
            showStatus("Removed")
        }
    }

    // --- REVISION CENTER (MANUAL ONLY) ---

    fun scheduleRevision(
        existing: RevisionEntity? = null,
        lecture: LectureEntity?,
        scheduledDate: String,
        notes: String
    ) {
        val sem = uiState.value.viewingSemester ?: return
        val date = scheduledDate.ifBlank { DateUtils.addDays(DateUtils.todayIso(), 1) }
        viewModelScope.launch(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            val entity = existing?.copy(
                scheduledDate = date,
                notes = notes.trim().take(1000),
                updatedAt = now,
                synced = false
            ) ?: run {
                val targetLec = lecture ?: return@launch
                RevisionEntity(
                    userId = currentUserId,
                    semesterId = sem.id,
                    subjectId = targetLec.subjectId,
                    lectureId = targetLec.id,
                    lectureTitle = targetLec.title,
                    scheduledDate = date,
                    notes = notes.trim().take(1000),
                    completed = false,
                    createdAt = now,
                    updatedAt = now
                )
            }
            repository.saveRevision(entity)
            showStatus(if (existing == null) "Revision scheduled for $date" else "Revision updated")
        }
    }

    fun toggleRevisionCompleted(revision: RevisionEntity, completed: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.saveRevision(
                revision.copy(
                    completed = completed,
                    completedAt = if (completed) System.currentTimeMillis() else null
                )
            )
        }
    }

    fun deleteRevision(revision: RevisionEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.deleteRevision(currentUserId, revision.semesterId, revision.id)
            showStatus("Revision removed")
        }
    }

    // --- NOTES & BOOKMARKS ---

    fun saveNote(
        existing: NoteEntity? = null,
        title: String,
        content: String,
        subjectId: String,
        chapterId: String,
        lectureId: String
    ) {
        val sem = uiState.value.viewingSemester ?: return
        val cleanTitle = title.trim()
        if (cleanTitle.isBlank()) {
            showError("Note title cannot be empty.")
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            val entity = existing?.copy(
                title = cleanTitle.take(200),
                content = content.trim().take(10000),
                subjectId = subjectId,
                chapterId = chapterId,
                lectureId = lectureId,
                updatedAt = now,
                synced = false
            ) ?: NoteEntity(
                userId = currentUserId,
                semesterId = sem.id,
                subjectId = subjectId,
                chapterId = chapterId,
                lectureId = lectureId,
                title = cleanTitle.take(200),
                content = content.trim().take(10000),
                createdAt = now,
                updatedAt = now
            )
            repository.saveNote(entity)
            showStatus(if (existing == null) "Note saved" else "Note updated")
        }
    }

    fun deleteNote(note: NoteEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.deleteNote(currentUserId, note.id)
            showStatus("Note deleted")
        }
    }

    fun toggleBookmark(lecture: LectureEntity, label: String = "") {
        viewModelScope.launch(Dispatchers.IO) {
            val added = repository.toggleBookmark(
                userId = currentUserId,
                semesterId = lecture.semesterId,
                subjectId = lecture.subjectId,
                lectureId = lecture.id,
                lectureTitle = lecture.title,
                label = label
            )
            showStatus(if (added) "Lecture bookmarked" else "Bookmark removed")
        }
    }

    fun deleteBookmark(bookmark: BookmarkEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.deleteBookmark(currentUserId, bookmark.id)
            showStatus("Bookmark removed")
        }
    }

    // --- SEMESTER MANAGER ---

    fun startNewSemester(name: String, targetEndDate: String, examDate: String, archivePrevious: Boolean) {
        val clean = name.trim()
        if (clean.isBlank()) {
            showError("Semester name cannot be empty.")
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            val fresh = repository.createAndActivateSemester(
                userId = currentUserId,
                name = clean,
                startDate = DateUtils.todayIso(),
                targetEndDate = targetEndDate.ifBlank { DateUtils.addDays(DateUtils.todayIso(), 90) },
                examDate = examDate,
                archiveCurrent = archivePrevious
            )
            selectedSemesterOverride.value = fresh.id
            showStatus(if (archivePrevious) "Previous semester archived. Started ${fresh.name}" else "Created ${fresh.name}")
        }
    }

    fun inspectSemester(semesterId: String?) {
        selectedSemesterOverride.value = semesterId
    }

    fun activateSemester(semesterId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.switchActiveSemester(currentUserId, semesterId)
            selectedSemesterOverride.value = null
            showStatus("Active semester switched")
        }
    }

    fun archiveSemester(semester: SemesterEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.archiveSemester(semester)
            showStatus("${semester.name} archived safely (all records preserved)")
        }
    }

    // --- SETTINGS, NOTIFICATIONS, CLOUD SYNC, EXPORT ---

    fun updateThemeVariant(variant: StudyFlowThemeVariant) {
        val user = uiState.value.userProfile ?: return
        viewModelScope.launch(Dispatchers.IO) {
            repository.updateUserProfile(user.copy(themeMode = variant.name))
        }
    }

    fun updateNotificationPrefs(context: Context, updated: NotificationPreferenceEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.updateNotificationPrefs(updated)
            StudyFlowWorkScheduler.scheduleAll(context)
        }
    }

    fun syncNow(silent: Boolean = false) {
        viewModelScope.launch(Dispatchers.IO) {
            if (!silent) transientFlags.update { it.copy(isSyncing = true) }
            val result = repository.syncWithCloud()
            if (!silent) {
                transientFlags.update { it.copy(isSyncing = false) }
                result.onSuccess { showStatus(it) }
                    .onFailure { showError("Offline or sync failed: ${it.localizedMessage ?: "Check connection"}") }
            }
        }
    }

    fun manualCloudBackup(label: String = "Manual Backup • ${DateUtils.todayIso()}") {
        viewModelScope.launch(Dispatchers.IO) {
            transientFlags.update { it.copy(isSyncing = true) }
            val result = repository.manualBackup(label)
            transientFlags.update { it.copy(isSyncing = false) }
            result.onSuccess { count -> showStatus("Cloud backup completed ($count records secured)") }
                .onFailure { showError("Backup failed: ${it.localizedMessage ?: "Offline"}") }
        }
    }

    fun manualCloudRestore() {
        viewModelScope.launch(Dispatchers.IO) {
            transientFlags.update { it.copy(isSyncing = true) }
            val result = repository.manualRestore()
            transientFlags.update { it.copy(isSyncing = false) }
            result.onSuccess { count -> showStatus("Cloud restore completed ($count records synced)") }
                .onFailure { showError("Restore failed: ${it.localizedMessage ?: "Offline"}") }
        }
    }

    suspend fun exportAnalyticsPdf(context: Context): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val state = uiState.value
            val subjectRows = state.subjects.map { sub ->
                val lecs = state.lectures.filter { it.subjectId == sub.id }
                SubjectReportRow(
                    name = sub.name,
                    code = sub.code,
                    priority = sub.priority,
                    completed = lecs.count { it.completed },
                    total = lecs.size
                )
            }
            val payload = AnalyticsReportPayload(
                userName = state.userProfile?.displayName ?: "Student",
                semesterName = state.viewingSemester?.name ?: "Current Semester",
                generatedDate = DateUtils.todayIso(),
                totalSubjects = state.totalSubjects,
                totalUnits = state.totalUnits,
                totalChapters = state.totalChapters,
                totalLectures = state.totalLectures,
                completedLectures = state.completedLectures,
                pendingLectures = state.pendingLectures,
                completedRevisions = state.completedRevisions.size,
                pendingRevisions = state.pendingRevisions.size,
                streakDays = state.userProfile?.streakDays ?: 0,
                subjectStats = subjectRows,
                weeklySnapshots = state.snapshots
            )
            AnalyticsPdfExporter.generateReportPdf(context, payload)
        }
    }

    suspend fun exportJsonBackup(context: Context): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val json = repository.exportJson(currentUserId)
            AnalyticsPdfExporter.writeJsonExportFile(context, json)
        }
    }
}
