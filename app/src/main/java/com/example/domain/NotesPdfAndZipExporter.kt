package com.example.domain

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

enum class NotesExportFormat(
    val label: String,
    val mimeType: String,
    val extension: String
) {
    PDF("Single PDF (.pdf)", "application/pdf", "pdf"),
    TXT("Single Text (.txt)", "text/plain", "txt"),
    ZIP("ZIP Bundle (.zip)", "application/zip", "zip")
}

/**
 * Generates printable A4 PDFs and ZIP archives (per-class .txt files + one combined .pdf)
 * for selected teaching notes, 100% offline with zero third-party dependencies.
 */
object NotesPdfAndZipExporter {

    private val DISPLAY_DATE = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.getDefault())

    private const val PAGE_WIDTH = 595   // A4 portrait at 72 dpi
    private const val PAGE_HEIGHT = 842
    private const val MARGIN_X = 40f
    private const val CONTENT_WIDTH = PAGE_WIDTH - (MARGIN_X * 2f)
    private const val BOTTOM_LIMIT = PAGE_HEIGHT - 54f

    fun suggestedFileName(exportDate: LocalDate, format: NotesExportFormat): String {
        return "PeriodTimer_Notes_${exportDate}.${format.extension}"
    }

    /**
     * Packages selected notes into a single ZIP containing:
     *  - One clean .txt file per class under `classes/<class_slug>.txt`
     *  - One combined printable `Combined_Teaching_Notes.pdf`
     */
    fun buildNotesZipBytes(
        teacherName: String,
        exportDate: LocalDate,
        scopeLabel: String,
        groups: List<ExportableClassNotes>,
        todayReminders: List<ExportableDayReminder> = emptyList(),
        pdfBytesProvider: () -> ByteArray = {
            generateNotesPdfBytes(
                teacherName = teacherName,
                exportDate = exportDate,
                scopeLabel = scopeLabel,
                groups = groups,
                todayReminders = todayReminders
            )
        }
    ): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            val usedNames = mutableSetOf<String>()

            // 1. Per-class readable .txt files
            groups.forEach { group ->
                val baseSlug = group.classKey.trim()
                    .replace(Regex("[^A-Za-z0-9]+"), "_")
                    .trim('_')
                    .ifEmpty { "Class" }
                var entryName = "classes/${baseSlug}.txt"
                var suffix = 2
                while (!usedNames.add(entryName)) {
                    entryName = "classes/${baseSlug}_${suffix}.txt"
                    suffix++
                }
                val txtContent = NotesExporter.formatSingleClassLog(
                    teacherName = teacherName,
                    exportDate = exportDate,
                    group = group
                )
                zos.putNextEntry(ZipEntry(entryName))
                zos.write(txtContent.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }

            // 2. Combined printable PDF of all selected notes
            val pdfBytes = pdfBytesProvider()
            zos.putNextEntry(ZipEntry("Combined_Teaching_Notes.pdf"))
            zos.write(pdfBytes)
            zos.closeEntry()
        }
        return baos.toByteArray()
    }

    /**
     * Renders a crisp, multi-page A4 PDF using Android's native PdfDocument Canvas API.
     */
    fun generateNotesPdfBytes(
        teacherName: String,
        exportDate: LocalDate,
        scopeLabel: String,
        groups: List<ExportableClassNotes>,
        todayReminders: List<ExportableDayReminder> = emptyList()
    ): ByteArray {
        val document = PdfDocument()

        val navyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#12263A") }
        val yellowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#F5C518") }
        val sectionBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#EEF3F8") }
        val pillBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#DDE7F2") }
        val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#CBD5E1")
            strokeWidth = 0.8f
        }

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 18f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val subtitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#D8E2EC")
            textSize = 10.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val groupHeaderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#12263A")
            textSize = 12.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val groupSubPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#52606D")
            textSize = 9.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val datePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#12263A")
            textSize = 9.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#1F2933")
            textSize = 10.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#64748B")
            textSize = 9f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }

        val headerTitle = teacherName.trim().ifEmpty { "Period Timer" }
        val totalTopics = groups.sumOf { it.topics.size }
        val dateStr = exportDate.format(DISPLAY_DATE)

        var pageNumber = 0
        var currentPage: PdfDocument.Page? = null
        var canvas: Canvas? = null
        var cursorY = 0f

        fun finishCurrentPage() {
            val page = currentPage ?: return
            val c = canvas ?: return
            c.drawLine(MARGIN_X, PAGE_HEIGHT - 38f, PAGE_WIDTH - MARGIN_X, PAGE_HEIGHT - 38f, dividerPaint)
            c.drawText("$headerTitle  •  Class Teaching Notes", MARGIN_X, PAGE_HEIGHT - 22f, footerPaint)
            val pageTag = "Page $pageNumber"
            val tagWidth = footerPaint.measureText(pageTag)
            c.drawText(pageTag, PAGE_WIDTH - MARGIN_X - tagWidth, PAGE_HEIGHT - 22f, footerPaint)
            document.finishPage(page)
            currentPage = null
            canvas = null
        }

        fun startNewPage(isFirst: Boolean) {
            finishCurrentPage()
            pageNumber++
            val pageInfo = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create()
            val page = document.startPage(pageInfo)
            val c = page.canvas
            currentPage = page
            canvas = c

            if (isFirst) {
                // Full navy hero banner + yellow accent strip
                c.drawRect(0f, 0f, PAGE_WIDTH.toFloat(), 86f, navyPaint)
                c.drawRect(0f, 86f, PAGE_WIDTH.toFloat(), 91f, yellowPaint)
                c.drawText("$headerTitle — Class Teaching Notes", MARGIN_X, 36f, titlePaint)
                c.drawText(
                    "Exported: $dateStr   •   $scopeLabel   •   $totalTopics ${if (totalTopics == 1) "note" else "notes"} across ${groups.size} ${if (groups.size == 1) "class" else "classes"}",
                    MARGIN_X,
                    60f,
                    subtitlePaint
                )
                cursorY = 112f
            } else {
                // Compact continuation header
                c.drawRect(0f, 0f, PAGE_WIDTH.toFloat(), 36f, navyPaint)
                c.drawRect(0f, 36f, PAGE_WIDTH.toFloat(), 39f, yellowPaint)
                c.drawText("$headerTitle — Class Teaching Notes (cont.)", MARGIN_X, 23f, subtitlePaint)
                cursorY = 58f
            }
        }

        fun ensureSpace(neededHeight: Float) {
            if (canvas == null || cursorY + neededHeight > BOTTOM_LIMIT) {
                startNewPage(isFirst = pageNumber == 0)
            }
        }

        startNewPage(isFirst = true)

        // Optional Today's Period Reminders section
        if (todayReminders.isNotEmpty()) {
            ensureSpace(50f)
            val c = canvas!!
            c.drawRoundRect(
                RectF(MARGIN_X, cursorY, PAGE_WIDTH - MARGIN_X, cursorY + 24f),
                6f, 6f, sectionBgPaint
            )
            c.drawText("TODAY'S PERIOD REMINDERS", MARGIN_X + 10f, cursorY + 16f, groupHeaderPaint)
            cursorY += 32f
            todayReminders.forEach { r ->
                val lines = wrapText("• Per ${r.periodRoman} (${r.periodText}): ${r.note}", bodyPaint, CONTENT_WIDTH - 12f)
                ensureSpace(lines.size * 15f + 6f)
                lines.forEach { line ->
                    canvas!!.drawText(line, MARGIN_X + 6f, cursorY, bodyPaint)
                    cursorY += 15f
                }
                cursorY += 4f
            }
            cursorY += 10f
        }

        if (groups.isEmpty()) {
            ensureSpace(30f)
            canvas!!.drawText("No class notes selected for export.", MARGIN_X, cursorY, bodyPaint)
        } else {
            groups.forEach { group ->
                val parsedGs = NotesHierarchyBuilder.parseGradeSection(group.className)
                val heading = if (!group.className.isNullOrBlank()) {
                    if (parsedGs.hasSectionToken) {
                        "${parsedGs.gradeLabel}  •  ${parsedGs.sectionLabel}  —  ${group.subject}"
                    } else {
                        "${parsedGs.gradeLabel}  —  ${group.subject}"
                    }
                } else {
                    group.classKey
                }
                val daysText = if (group.weekdayLabels.isNotEmpty()) {
                    group.weekdayLabels.joinToString(" · ")
                } else {
                    ""
                }

                // Ensure heading + at least first note fit together on same page
                ensureSpace(64f)
                val headerCanvas = canvas!!
                val bannerHeight = if (daysText.isNotEmpty()) 36f else 26f
                headerCanvas.drawRoundRect(
                    RectF(MARGIN_X, cursorY, PAGE_WIDTH - MARGIN_X, cursorY + bannerHeight),
                    6f, 6f, sectionBgPaint
                )
                headerCanvas.drawRect(MARGIN_X, cursorY, MARGIN_X + 4f, cursorY + bannerHeight, yellowPaint)
                headerCanvas.drawText(heading, MARGIN_X + 12f, cursorY + 17f, groupHeaderPaint)
                if (daysText.isNotEmpty()) {
                    headerCanvas.drawText("Days: $daysText", MARGIN_X + 12f, cursorY + 30f, groupSubPaint)
                }
                cursorY += bannerHeight + 10f

                group.topics.forEachIndexed { idx, entry ->
                    val prefix = if (idx == 0) "[Latest] " else ""
                    val dateColWidth = 56f
                    val textX = MARGIN_X + dateColWidth + 10f
                    val maxTextWidth = CONTENT_WIDTH - dateColWidth - 14f
                    val wrappedLines = wrapText("$prefix${entry.t}", bodyPaint, maxTextWidth)
                    val rowHeight = (wrappedLines.size * 15f).coerceAtLeast(18f) + 8f

                    ensureSpace(rowHeight)
                    val rowCanvas = canvas!!

                    // Date pill
                    rowCanvas.drawRoundRect(
                        RectF(MARGIN_X + 2f, cursorY - 11f, MARGIN_X + dateColWidth, cursorY + 5f),
                        4f, 4f, pillBgPaint
                    )
                    rowCanvas.drawText(entry.d, MARGIN_X + 9f, cursorY, datePaint)

                    // Wrapped topic lines
                    var lineY = cursorY
                    wrappedLines.forEach { line ->
                        rowCanvas.drawText(line, textX, lineY, bodyPaint)
                        lineY += 15f
                    }
                    cursorY = lineY + 4f
                    rowCanvas.drawLine(MARGIN_X + 4f, cursorY - 2f, PAGE_WIDTH - MARGIN_X, cursorY - 2f, dividerPaint)
                    cursorY += 8f
                }
                cursorY += 8f
            }
        }

        finishCurrentPage()
        val out = ByteArrayOutputStream()
        document.writeTo(out)
        document.close()
        return out.toByteArray()
    }

    private fun wrapText(text: String, paint: Paint, maxWidth: Float): List<String> {
        val result = mutableListOf<String>()
        val paragraphs = text.split("\n")
        for (paragraph in paragraphs) {
            val words = paragraph.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
            if (words.isEmpty()) {
                result.add("")
                continue
            }
            var currentLine = words.first()
            for (i in 1 until words.size) {
                val candidate = "$currentLine ${words[i]}"
                if (paint.measureText(candidate) <= maxWidth) {
                    currentLine = candidate
                } else {
                    result.add(currentLine)
                    currentLine = words[i]
                }
            }
            result.add(currentLine)
        }
        return result.ifEmpty { listOf("") }
    }
}
