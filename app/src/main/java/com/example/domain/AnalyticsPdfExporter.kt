package com.example.domain

import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.core.content.FileProvider
import com.example.data.local.*
import com.example.data.repository.DateUtils
import java.io.File
import java.io.FileOutputStream

data class AnalyticsReportPayload(
    val userName: String,
    val semesterName: String,
    val generatedDate: String,
    val totalSubjects: Int,
    val totalUnits: Int,
    val totalChapters: Int,
    val totalLectures: Int,
    val completedLectures: Int,
    val pendingLectures: Int,
    val completedRevisions: Int,
    val pendingRevisions: Int,
    val streakDays: Int,
    val subjectStats: List<SubjectReportRow>,
    val weeklySnapshots: List<AnalyticsSnapshotEntity>
)

data class SubjectReportRow(
    val name: String,
    val code: String,
    val priority: String,
    val completed: Int,
    val total: Int
) {
    val percent: Int get() = if (total == 0) 0 else ((completed * 100f) / total).toInt().coerceIn(0, 100)
}

object AnalyticsPdfExporter {

    fun generateReportPdf(context: Context, payload: AnalyticsReportPayload): File {
        val doc = PdfDocument()
        val pageInfo = PdfDocument.PageInfo.Builder(595, 842, 1).create()
        val page = doc.startPage(pageInfo)
        val canvas = page.canvas

        // Midnight Header Banner
        val headerBg = Paint().apply { color = Color.rgb(6, 9, 18) }
        canvas.drawRect(0f, 0f, 595f, 125f, headerBg)

        val accentPaint = Paint().apply { color = Color.rgb(0, 163, 255) }
        canvas.drawRect(0f, 121f, 595f, 125f, accentPaint)

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 24f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val subtitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(148, 168, 201)
            textSize = 12f
        }

        canvas.drawText("STUDYFLOW ANALYTICS REPORT", 36f, 54f, titlePaint)
        canvas.drawText("Plan Smart. Study Better.  •  ${payload.semesterName}", 36f, 78f, subtitlePaint)
        canvas.drawText("Student: ${payload.userName}   |   Generated: ${payload.generatedDate}", 36f, 100f, subtitlePaint)

        var y = 160f

        val sectionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(13, 22, 43)
            textSize = 15f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(30, 41, 59)
            textSize = 12f
        }
        val mutedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(100, 116, 139)
            textSize = 11f
        }

        val overallPct = if (payload.totalLectures == 0) 0 else ((payload.completedLectures * 100f) / payload.totalLectures).toInt()

        canvas.drawText("Overall Semester Progress", 36f, y, sectionPaint)
        y += 22f

        // Summary KPI cards
        val cardBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(241, 245, 249) }
        val kpiValuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(0, 120, 212)
            textSize = 18f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }

        val kpis = listOf(
            "Syllabus Progress" to "$overallPct%",
            "Completed" to "${payload.completedLectures}/${payload.totalLectures}",
            "Pending" to "${payload.pendingLectures}",
            "Study Streak" to "${payload.streakDays}d"
        )
        kpis.forEachIndexed { idx, (label, value) ->
            val left = 36f + idx * 134f
            canvas.drawRoundRect(RectF(left, y, left + 124f, y + 60f), 10f, 10f, cardBg)
            canvas.drawText(value, left + 12f, y + 28f, kpiValuePaint)
            canvas.drawText(label, left + 12f, y + 48f, mutedPaint)
        }

        y += 86f
        canvas.drawText(
            "Hierarchy: ${payload.totalSubjects} Subjects  •  ${payload.totalUnits} Units  •  ${payload.totalChapters} Chapters  •  Revisions: ${payload.completedRevisions} done / ${payload.pendingRevisions} pending",
            36f,
            y,
            bodyPaint
        )

        y += 32f
        canvas.drawText("Subject-Wise Completion Performance", 36f, y, sectionPaint)
        y += 20f

        val barTrack = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(226, 232, 240) }
        val barFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(0, 163, 255) }

        if (payload.subjectStats.isEmpty()) {
            canvas.drawText("No subjects recorded yet for this semester.", 36f, y + 10f, mutedPaint)
            y += 30f
        } else {
            payload.subjectStats.take(12).forEach { row ->
                val titleLine = if (row.code.isNotBlank()) "${row.name} (${row.code})" else row.name
                canvas.drawText(titleLine.take(40), 36f, y, bodyPaint)
                canvas.drawText("${row.completed}/${row.total} lectures (${row.percent}%) • ${row.priority}", 340f, y, mutedPaint)
                y += 8f
                canvas.drawRoundRect(RectF(36f, y, 559f, y + 8f), 4f, 4f, barTrack)
                val fillW = 36f + (523f * (row.percent / 100f))
                if (row.percent > 0) {
                    canvas.drawRoundRect(RectF(36f, y, fillW, y + 8f), 4f, 4f, barFill)
                }
                y += 24f
            }
        }

        y += 14f
        canvas.drawText("Recent Daily Snapshots (Lecture Completion Trend)", 36f, y, sectionPaint)
        y += 20f
        if (payload.weeklySnapshots.isEmpty()) {
            canvas.drawText("Complete lectures daily to build your historical trend.", 36f, y, mutedPaint)
        } else {
            payload.weeklySnapshots.takeLast(7).forEach { snap ->
                canvas.drawText(
                    "${snap.snapshotDate}   —   ${snap.completedLectures}/${snap.totalLectures} lectures (${snap.progressPercent}%)   •   ${snap.completedRevisions} revisions completed",
                    36f,
                    y,
                    bodyPaint
                )
                y += 18f
            }
        }

        // Footer
        canvas.drawText(
            "Generated offline by StudyFlow on ${DateUtils.todayIso()} • Lecture-count based progress analytics (non-time-tracked).",
            36f,
            812f,
            mutedPaint
        )

        doc.finishPage(page)

        val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(exportDir, "StudyFlow_Report_${payload.generatedDate}.pdf")
        FileOutputStream(file).use { out ->
            doc.writeTo(out)
        }
        doc.close()
        return file
    }

    fun getShareUri(context: Context, file: File): Uri {
        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }

    fun writeJsonExportFile(context: Context, jsonContent: String): File {
        val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(exportDir, "StudyFlow_Backup_${DateUtils.todayIso()}.json")
        file.writeText(jsonContent)
        return file
    }
}
