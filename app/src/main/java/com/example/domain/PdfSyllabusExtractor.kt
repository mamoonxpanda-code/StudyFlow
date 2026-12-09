package com.example.domain

import android.content.Context
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.util.zip.Inflater

data class DraftChapter(
    val title: String,
    val lectures: List<String>
)

data class DraftUnit(
    val title: String,
    val chapters: List<DraftChapter>
)

data class ParsedSyllabusDraft(
    val subjectName: String,
    val subjectCode: String,
    val units: List<DraftUnit>,
    val rawExtractedText: String,
    val warnings: List<String> = emptyList()
)

/**
 * Pure non-AI PDF text extractor & deterministic syllabus outline organizer.
 * Reads uncompressed and FlateDecode PDF text streams and parses headings into an editable
 * draft that users must review and confirm before saving.
 */
object PdfSyllabusExtractor {

    fun extractFromUri(context: Context, uri: Uri, fallbackSubjectName: String = "Imported Syllabus"): ParsedSyllabusDraft {
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: return ParsedSyllabusDraft(
                subjectName = fallbackSubjectName,
                subjectCode = "",
                units = emptyList(),
                rawExtractedText = "",
                warnings = listOf("Unable to read selected PDF file.")
            )

        val extractedText = extractRawPdfText(bytes)
        if (extractedText.isBlank()) {
            return ParsedSyllabusDraft(
                subjectName = fallbackSubjectName,
                subjectCode = "",
                units = listOf(
                    DraftUnit(
                        title = "Unit 1",
                        chapters = listOf(DraftChapter("Chapter 1", listOf("Lecture 1")))
                    )
                ),
                rawExtractedText = "",
                warnings = listOf(
                    "No selectable text stream found (this PDF may be scanned/image-only). You can paste or edit the syllabus manually below before importing."
                )
            )
        }

        return parseTextIntoDraft(extractedText, fallbackSubjectName)
    }

    fun parseTextIntoDraft(rawText: String, fallbackSubjectName: String = "Imported Subject"): ParsedSyllabusDraft {
        val lines = rawText.lines()
            .map { it.replace(Regex("\\s+"), " ").trim() }
            .filter { it.length >= 2 }

        var subjectName = fallbackSubjectName
        var subjectCode = ""

        val unitRegex = Regex("^(unit|module|section|part)\\s*[-:.]?\\s*([0-9ivx]+)?[:.\\-\\s]*(.*)$", RegexOption.IGNORE_CASE)
        val chapterRegex = Regex("^(chapter|ch\\.?|topic)\\s*[-:.]?\\s*([0-9.]+)?[:.\\-\\s]*(.*)$", RegexOption.IGNORE_CASE)
        val codeRegex = Regex("\\b([A-Z]{2,5}[-\\s]?\\d{3,4})\\b")

        data class MutableChapter(var title: String, val lectures: MutableList<String> = mutableListOf())
        data class MutableUnit(var title: String, val chapters: MutableList<MutableChapter> = mutableListOf())

        val units = mutableListOf<MutableUnit>()
        var currentUnit: MutableUnit? = null
        var currentChapter: MutableChapter? = null

        lines.forEachIndexed { index, line ->
            if (index <= 2 && subjectCode.isBlank()) {
                codeRegex.find(line)?.let { subjectCode = it.groupValues[1] }
            }
            if (index == 0 && line.length in 3..80 && !unitRegex.matches(line) && !chapterRegex.matches(line)) {
                subjectName = line.take(80)
                return@forEachIndexed
            }

            val unitMatch = unitRegex.find(line)
            val chapMatch = chapterRegex.find(line)

            when {
                unitMatch != null -> {
                    val u = MutableUnit(line.take(120))
                    units += u
                    currentUnit = u
                    currentChapter = null
                }
                chapMatch != null -> {
                    if (currentUnit == null) {
                        val u = MutableUnit("Unit 1")
                        units += u
                        currentUnit = u
                    }
                    val c = MutableChapter(line.take(140))
                    currentUnit!!.chapters += c
                    currentChapter = c
                }
                else -> {
                    val cleaned = line.removePrefix("•").removePrefix("-").removePrefix("*").trim()
                    if (cleaned.length >= 3) {
                        if (currentUnit == null) {
                            val u = MutableUnit("Unit 1")
                            units += u
                            currentUnit = u
                        }
                        if (currentChapter == null) {
                            val c = MutableChapter("Chapter 1")
                            currentUnit!!.chapters += c
                            currentChapter = c
                        }
                        currentChapter!!.lectures += cleaned.take(160)
                    }
                }
            }
        }

        val finalUnits = units.map { u ->
            val chaps = if (u.chapters.isEmpty()) {
                listOf(DraftChapter("Overview", listOf("Lecture 1")))
            } else {
                u.chapters.map { c ->
                    DraftChapter(c.title, if (c.lectures.isEmpty()) listOf(c.title) else c.lectures.take(40))
                }
            }
            DraftUnit(u.title, chaps)
        }.ifEmpty {
            listOf(DraftUnit("Unit 1", listOf(DraftChapter("Chapter 1", listOf("Lecture 1")))))
        }

        val warnings = mutableListOf<String>()
        if (lines.size < 3) {
            warnings += "Limited text extracted. Please review and expand units/lectures before saving."
        }

        return ParsedSyllabusDraft(
            subjectName = subjectName,
            subjectCode = subjectCode,
            units = finalUnits,
            rawExtractedText = rawText.take(6000),
            warnings = warnings
        )
    }

    internal fun extractRawPdfText(pdfBytes: ByteArray): String {
        val rawLatin = String(pdfBytes, Charsets.ISO_8859_1)
        val out = StringBuilder()

        // Extract text directly from uncompressed content or stream blocks
        val streamMarker = "stream"
        val endStreamMarker = "endstream"
        var searchIdx = 0

        while (searchIdx < rawLatin.length) {
            val sIdx = rawLatin.indexOf(streamMarker, searchIdx)
            if (sIdx < 0) break
            var dataStart = sIdx + streamMarker.length
            if (dataStart < pdfBytes.size && pdfBytes[dataStart] == '\r'.code.toByte()) dataStart++
            if (dataStart < pdfBytes.size && pdfBytes[dataStart] == '\n'.code.toByte()) dataStart++

            val eIdx = rawLatin.indexOf(endStreamMarker, dataStart)
            if (eIdx < 0) break

            val headerSlice = rawLatin.substring(maxOf(0, sIdx - 300), sIdx)
            val streamBytes = pdfBytes.copyOfRange(dataStart, eIdx)

            val decodedStream: String = if (headerSlice.contains("/FlateDecode")) {
                inflateBytes(streamBytes)?.toString(Charsets.ISO_8859_1) ?: ""
            } else {
                String(streamBytes, Charsets.ISO_8859_1)
            }

            if (decodedStream.contains("BT") && (decodedStream.contains("Tj") || decodedStream.contains("TJ"))) {
                extractTextOperators(decodedStream, out)
            }

            searchIdx = eIdx + endStreamMarker.length
        }

        // Fallback: scan whole document if no compressed stream matched
        if (out.isBlank() && rawLatin.contains("Tj")) {
            extractTextOperators(rawLatin, out)
        }

        return out.toString().trim()
    }

    private fun inflateBytes(data: ByteArray): ByteArray? {
        return runCatching {
            val inflater = Inflater()
            inflater.setInput(data)
            val baos = ByteArrayOutputStream()
            val buffer = ByteArray(4096)
            var guard = 0
            while (!inflater.finished() && guard < 2000) {
                val count = inflater.inflate(buffer)
                if (count <= 0) break
                baos.write(buffer, 0, count)
                guard++
            }
            inflater.end()
            baos.toByteArray()
        }.getOrNull()
    }

    private fun extractTextOperators(content: String, target: StringBuilder) {
        // Parse (literal) Tj and [(a) -10 (b)] TJ sequences
        var i = 0
        val len = content.length
        while (i < len) {
            val ch = content[i]
            if (ch == '(') {
                val sb = StringBuilder()
                var depth = 1
                i++
                while (i < len && depth > 0) {
                    val c = content[i]
                    if (c == '\\' && i + 1 < len) {
                        val next = content[i + 1]
                        when (next) {
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append(' ')
                            '(', ')', '\\' -> sb.append(next)
                            else -> sb.append(next)
                        }
                        i += 2
                    } else if (c == '(') {
                        depth++
                        sb.append(c)
                        i++
                    } else if (c == ')') {
                        depth--
                        if (depth > 0) sb.append(c)
                        i++
                    } else {
                        if (c.code in 32..126) sb.append(c)
                        i++
                    }
                }
                val chunk = sb.toString()
                if (chunk.isNotBlank()) {
                    target.append(chunk)
                    if (chunk.endsWith(".") || chunk.length > 20) target.append('\n') else target.append(' ')
                }
            } else {
                if (ch == 'T' && i + 1 < len && (content[i + 1] == 'd' || content[i + 1] == 'D' || content[i + 1] == '*')) {
                    target.append('\n')
                }
                i++
            }
        }
    }
}
