package com.example.domain

import com.example.data.repository.DateUtils
import kotlin.math.abs

object MotivationalQuotes {
    private val quotes = listOf(
        "Consistency beats intensity. Finish today's planned lectures.",
        "Small daily progress compounds into extraordinary mastery.",
        "Clarity of plan eliminates hesitation at the desk.",
        "One completed chapter today removes panic before exam week.",
        "Discipline is choosing what you want most over what you want now.",
        "Master the fundamentals first; advanced topics follow naturally.",
        "Every checked lecture is concrete proof of momentum.",
        "Plan smart, execute calmly, review deliberately.",
        "Your future self is grateful for the lectures you finish today.",
        "Protect your focus window — progress thrives on uninterrupted action.",
        "A missed day is not failure; recalculating is how winners adapt.",
        "Structure turns overwhelming syllabi into manageable daily steps.",
        "Revision locks understanding into long-term recall.",
        "Focus on completing the next lecture, not worrying about the whole mountain."
    )

    fun quoteForToday(dateIso: String = DateUtils.todayIso()): String {
        val idx = abs(dateIso.hashCode()) % quotes.size
        return quotes[idx]
    }
}
