package com.example

import com.example.data.local.StudyDaysMask
import com.example.data.repository.DateUtils
import com.example.domain.MotivationalQuotes
import com.example.domain.PdfSyllabusExtractor
import org.junit.Assert.*
import org.junit.Test

class StudyFlowLogicTest {

    @Test
    fun studyDaysMask_defaultsMonToSatWithSundayRest() {
        val mask = StudyDaysMask.DEFAULT_MON_TO_SAT
        for (day in 1..6) {
            assertTrue("Day $day should be enabled", StudyDaysMask.isDayEnabled(mask, day))
        }
        assertFalse("Sunday should be default rest day", StudyDaysMask.isDayEnabled(mask, 7))
    }

    @Test
    fun studyDaysMask_neverDisablesLastRemainingDay() {
        val onlyMonday = StudyDaysMask.MON
        val toggled = StudyDaysMask.toggleDay(onlyMonday, StudyDaysMask.MON)
        assertEquals(StudyDaysMask.MON, toggled)
    }

    @Test
    fun dateUtils_computesDaysBetweenAndAdditions() {
        assertEquals("2026-12-15", DateUtils.addDays("2026-12-08", 7))
        assertEquals(7, DateUtils.daysBetween("2026-12-08", "2026-12-15"))
    }

    @Test
    fun pdfSyllabusParser_extractsHierarchyDeterministically() {
        val sample = """
            Algorithms CS301
            Unit 1: Graph Theory
            Chapter 1: Shortest Paths
            - Dijkstra Algorithm
            - Bellman Ford Algorithm
            Unit 2: Dynamic Programming
            Chapter 1: Knapsack
            - 0/1 Knapsack
        """.trimIndent()

        val draft = PdfSyllabusExtractor.parseTextIntoDraft(sample)
        assertEquals("Algorithms CS301", draft.subjectName)
        assertEquals("CS301", draft.subjectCode)
        assertEquals(2, draft.units.size)
        assertEquals(2, draft.units[0].chapters[0].lectures.size)
        assertEquals("Dijkstra Algorithm", draft.units[0].chapters[0].lectures[0])
    }

    @Test
    fun motivationalQuotes_returnsDeterministicQuoteForDate() {
        val q1 = MotivationalQuotes.quoteForToday("2026-12-08")
        val q2 = MotivationalQuotes.quoteForToday("2026-12-08")
        assertTrue(q1.isNotBlank())
        assertEquals(q1, q2)
    }
}
