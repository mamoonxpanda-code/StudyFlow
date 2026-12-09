package com.example.domain

import com.example.data.local.*
import com.example.data.repository.DateUtils
import com.example.data.repository.StudyFlowRepository
import java.util.TimeZone
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

data class PlanGenerationResult(
    val daysScheduled: Int,
    val lecturesScheduled: Int,
    val recommendedDailyTarget: Int,
    val carriedOverCount: Int,
    val todayPlanDate: String
)

class SmartLecturePlannerEngine(
    private val repository: StudyFlowRepository
) {
    /**
     * Deterministically generates or recalculates the lecture plan starting from [startDateIso]
     * up to the active semester's target completion date, respecting selected weekly study days,
     * subject priorities, subject exam dates, and missed-target carry-over without ever marking
     * lectures completed automatically.
     */
    suspend fun generateOrRecalculatePlan(
        userId: String,
        semester: SemesterEntity,
        userProfile: UserProfileEntity,
        startDateIso: String = DateUtils.todayIso(),
        forceRecalculate: Boolean = false
    ): PlanGenerationResult {
        val db = repository.db
        val now = System.currentTimeMillis()
        val tzId = TimeZone.getDefault().id

        // Roll over any incomplete past custom tasks into today
        repository.rollOverIncompletePastTasks(userId, semester.id)

        // Check existing plan for today to avoid duplicates when not forced
        val existingToday = db.plannerDao().getDailyPlan(userId, semester.id, startDateIso)
        if (existingToday != null && !forceRecalculate && existingToday.timezoneId == tzId) {
            val existingItems = db.plannerDao().getPlannedLecturesForDate(userId, startDateIso)
            return PlanGenerationResult(
                daysScheduled = 1,
                lecturesScheduled = existingItems.size,
                recommendedDailyTarget = existingToday.targetCount,
                carriedOverCount = existingItems.count { it.carriedOver },
                todayPlanDate = startDateIso
            )
        }

        // Identify previously missed lectures from past plans (never auto-complete)
        val pastPlanned = db.plannerDao().getAllPlannedLectures(userId)
            .filter { it.planDate < startDateIso && !it.completed }
            .map { it.lectureId }
            .toSet()

        val subjects = db.syllabusDao().getSubjectsForSemester(userId, semester.id)
        val subjectMap = subjects.associateBy { it.id }
        val allLectures = db.syllabusDao().getLecturesForSemester(userId, semester.id)
        val pendingLectures = allLectures.filter { !it.completed }

        // Clear future/today plans for this semester before writing the recalculated schedule
        db.plannerDao().deletePlansFromDate(userId, semester.id, startDateIso)

        if (pendingLectures.isEmpty()) {
            val emptyPlanId = deterministicPlanId(semester.id, startDateIso)
            db.plannerDao().upsertDailyPlan(
                DailyPlanEntity(
                    id = emptyPlanId,
                    userId = userId,
                    semesterId = semester.id,
                    planDate = startDateIso,
                    targetCount = 0,
                    completedCount = 0,
                    recalculated = forceRecalculate,
                    timezoneId = tzId,
                    createdAt = now,
                    updatedAt = now,
                    synced = false
                )
            )
            return PlanGenerationResult(0, 0, 0, 0, startDateIso)
        }

        // Compute available study days from startDateIso through targetEndDate
        val effectiveEndDate = if (semester.targetEndDate >= startDateIso) {
            semester.targetEndDate
        } else {
            DateUtils.addDays(startDateIso, 30)
        }

        val studyDates = collectStudyDates(
            startIso = startDateIso,
            endIso = effectiveEndDate,
            studyDaysMask = userProfile.studyDaysMask
        ).ifEmpty { listOf(startDateIso) }

        // Order pending lectures: carried-over first, then highest priority, earliest subject exam, natural order
        val prioritized = pendingLectures.sortedWith(
            compareByDescending<LectureEntity> { it.id in pastPlanned }
                .thenByDescending { SubjectPriority.fromRaw(subjectMap[it.subjectId]?.priority).weight }
                .thenBy { subjectMap[it.subjectId]?.examDate?.ifBlank { "9999-12-31" } ?: "9999-12-31" }
                .thenBy { subjectMap[it.subjectId]?.sortOrder ?: Int.MAX_VALUE }
                .thenBy { it.sortOrder }
                .thenBy { it.createdAt }
        )

        // Balanced round-robin across priority tiers so a single day isn't overloaded or monotonous
        val requiredPerDay = ceil(prioritized.size.toDouble() / studyDates.size.toDouble()).toInt().coerceAtLeast(1)
        val userTarget = userProfile.dailyLectureTarget.coerceIn(1, 50)
        // Respect deadline while avoiding extreme overloading on a single day
        val safeCap = max(userTarget + 2, requiredPerDay).coerceAtMost(12)
        val effectiveDailyQuota = if (requiredPerDay > userTarget) min(requiredPerDay, safeCap) else userTarget

        val plansToInsert = mutableListOf<DailyPlanEntity>()
        val plannedLecturesToInsert = mutableListOf<PlannedLectureEntity>()

        var cursor = 0
        var dayIndex = 0
        var carriedCount = 0
        val maxHorizonDays = min(studyDates.size, 60)

        while (cursor < prioritized.size && dayIndex < maxHorizonDays) {
            val dateIso = studyDates[dayIndex]
            val remainingDays = max(1, maxHorizonDays - dayIndex)
            val remainingLectures = prioritized.size - cursor
            val dynamicQuota = if (dayIndex == maxHorizonDays - 1) {
                min(remainingLectures, safeCap)
            } else {
                val balanced = ceil(remainingLectures.toDouble() / remainingDays.toDouble()).toInt()
                min(remainingLectures, max(effectiveDailyQuota, balanced).coerceAtMost(safeCap))
            }

            val planId = deterministicPlanId(semester.id, dateIso)
            val slice = prioritized.subList(cursor, min(cursor + dynamicQuota, prioritized.size))

            plansToInsert += DailyPlanEntity(
                id = planId,
                userId = userId,
                semesterId = semester.id,
                planDate = dateIso,
                targetCount = slice.size,
                completedCount = 0,
                recalculated = forceRecalculate || pastPlanned.isNotEmpty(),
                timezoneId = tzId,
                createdAt = now,
                updatedAt = now,
                synced = false
            )

            slice.forEachIndexed { idx, lec ->
                val isCarried = lec.id in pastPlanned
                if (isCarried && dayIndex == 0) carriedCount++
                plannedLecturesToInsert += PlannedLectureEntity(
                    id = deterministicPlannedLectureId(planId, lec.id),
                    userId = userId,
                    dailyPlanId = planId,
                    lectureId = lec.id,
                    subjectId = lec.subjectId,
                    planDate = dateIso,
                    completed = false,
                    carriedOver = isCarried,
                    sortOrder = idx,
                    createdAt = now,
                    updatedAt = now,
                    synced = false
                )
            }

            cursor += slice.size
            dayIndex++
        }

        db.plannerDao().upsertDailyPlans(plansToInsert)
        db.plannerDao().upsertPlannedLectures(plannedLecturesToInsert)

        return PlanGenerationResult(
            daysScheduled = plansToInsert.size,
            lecturesScheduled = plannedLecturesToInsert.size,
            recommendedDailyTarget = effectiveDailyQuota,
            carriedOverCount = carriedCount,
            todayPlanDate = startDateIso
        )
    }

    /**
     * Quick blueprint generator allowing users to enter desired totals (subjects, units, chapters,
     * lectures) directly from the Planner wizard and scaffold clean syllabus placeholders.
     */
    suspend fun scaffoldQuickSyllabus(
        userId: String,
        semesterId: String,
        subjectCount: Int,
        unitsPerSubject: Int,
        chaptersPerUnit: Int,
        lecturesPerChapter: Int,
        defaultPriority: SubjectPriority
    ) {
        val now = System.currentTimeMillis()
        val safeSubjects = subjectCount.coerceIn(1, 15)
        val safeUnits = unitsPerSubject.coerceIn(1, 10)
        val safeChapters = chaptersPerUnit.coerceIn(1, 10)
        val safeLectures = lecturesPerChapter.coerceIn(1, 20)
        val palette = com.example.ui.theme.SubjectPalette

        val existingSubjects = repository.db.syllabusDao().getSubjectsForSemester(userId, semesterId)
        val baseOrder = existingSubjects.size

        for (s in 1..safeSubjects) {
            val subject = SubjectEntity(
                userId = userId,
                semesterId = semesterId,
                name = "Subject ${baseOrder + s}",
                code = "SUB-${100 + baseOrder + s}",
                priority = defaultPriority.name,
                colorHex = palette[(baseOrder + s - 1) % palette.size],
                sortOrder = baseOrder + s - 1,
                createdAt = now,
                updatedAt = now
            )
            repository.saveSubject(subject)

            for (u in 1..safeUnits) {
                val unit = UnitEntity(
                    userId = userId,
                    semesterId = semesterId,
                    subjectId = subject.id,
                    title = "Unit $u",
                    sortOrder = u - 1,
                    createdAt = now,
                    updatedAt = now
                )
                repository.saveUnit(unit)

                for (c in 1..safeChapters) {
                    val chapter = ChapterEntity(
                        userId = userId,
                        semesterId = semesterId,
                        subjectId = subject.id,
                        unitId = unit.id,
                        title = "Chapter $c",
                        sortOrder = c - 1,
                        createdAt = now,
                        updatedAt = now
                    )
                    repository.saveChapter(chapter)

                    for (l in 1..safeLectures) {
                        val lecture = LectureEntity(
                            userId = userId,
                            semesterId = semesterId,
                            subjectId = subject.id,
                            unitId = unit.id,
                            chapterId = chapter.id,
                            title = "Lecture $l",
                            sortOrder = l - 1,
                            createdAt = now,
                            updatedAt = now
                        )
                        repository.saveLecture(lecture)
                    }
                }
            }
        }
        repository.recordTodayAnalyticsSnapshot(userId, semesterId)
    }

    fun collectStudyDates(startIso: String, endIso: String, studyDaysMask: Int): List<String> {
        val totalSpan = DateUtils.daysBetween(startIso, endIso).coerceIn(0, 365)
        val dates = mutableListOf<String>()
        for (offset in 0..totalSpan) {
            val candidate = DateUtils.addDays(startIso, offset)
            val dow = DateUtils.dayOfWeekIso1To7(candidate)
            if (StudyDaysMask.isDayEnabled(studyDaysMask, dow)) {
                dates += candidate
            }
        }
        return dates
    }

    private fun deterministicPlanId(semesterId: String, planDate: String): String {
        val cleanSem = semesterId.replace(Regex("[^a-zA-Z0-9_-]"), "").take(14)
        val cleanDate = planDate.replace("-", "_")
        return "plan_${cleanSem}_$cleanDate"
    }

    private fun deterministicPlannedLectureId(planId: String, lectureId: String): String {
        val cleanLec = lectureId.replace(Regex("[^a-zA-Z0-9_-]"), "").take(18)
        return "pl_${planId.take(28)}_$cleanLec"
    }
}
