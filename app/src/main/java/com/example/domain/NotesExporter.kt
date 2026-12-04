package com.example.domain

import com.example.model.TopicEntry
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

data class ExportableClassNotes(
    val classKey: String,
    val subject: String,
    val className: String?,
    val weekdayLabels: List<String>,
    val topics: List<TopicEntry>
)

data class ExportableDayReminder(
    val periodRoman: String,
    val periodText: String,
    val note: String
)

/**
 * Formats class teaching notes into clean, human-readable plain text for .txt export
 * and Android system sharing.
 */
object NotesExporter {

    private val DISPLAY_DATE = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.getDefault())

    fun suggestedFileName(
        exportDate: LocalDate,
        singleClassKey: String? = null
    ): String {
        val datePart = exportDate.toString()
        return if (!singleClassKey.isNullOrBlank()) {
            val slug = singleClassKey.trim()
                .replace(Regex("[^A-Za-z0-9]+"), "_")
                .trim('_')
                .ifEmpty { "Class" }
            "PeriodTimer_${slug}_Notes_$datePart.txt"
        } else {
            "PeriodTimer_Notes_$datePart.txt"
        }
    }

    fun formatFilteredLog(
        teacherName: String,
        exportDate: LocalDate,
        filterLabel: String,
        searchQuery: String,
        groups: List<ExportableClassNotes>,
        todayReminders: List<ExportableDayReminder> = emptyList()
    ): String {
        val sb = StringBuilder()
        val headerTitle = teacherName.trim().ifEmpty { "Period Timer" }
        sb.appendLine("$headerTitle — Class Teaching Notes")
        sb.appendLine("Exported: ${exportDate.format(DISPLAY_DATE)}")
        val scopeDesc = buildString {
            append("Scope: $filterLabel (${groups.size} ${if (groups.size == 1) "class" else "classes"})")
            if (searchQuery.isNotBlank()) {
                append("  •  Search: \"${searchQuery.trim()}\"")
            }
        }
        sb.appendLine(scopeDesc)
        sb.appendLine("========================================")

        if (todayReminders.isNotEmpty()) {
            sb.appendLine()
            sb.appendLine("TODAY'S PERIOD REMINDERS")
            sb.appendLine("----------------------------------------")
            todayReminders.forEach { r ->
                sb.appendLine("• Period ${r.periodRoman}  •  ${r.periodText}: ${r.note}")
            }
        }

        if (groups.isEmpty()) {
            sb.appendLine()
            sb.appendLine("No classes match the current filter.")
        } else {
            groups.forEach { group ->
                sb.appendLine()
                val titleLine = if (!group.className.isNullOrBlank()) {
                    "CLASS ${group.className}  •  ${group.subject}"
                } else {
                    group.classKey
                }
                sb.appendLine(titleLine)
                if (group.weekdayLabels.isNotEmpty()) {
                    sb.appendLine("Days: ${group.weekdayLabels.joinToString(", ")}")
                }
                sb.appendLine("----------------------------------------")
                if (group.topics.isEmpty()) {
                    sb.appendLine("  (No previous topics logged)")
                } else {
                    group.topics.forEachIndexed { idx, entry ->
                        val prefix = if (idx == 0) "[Latest] " else ""
                        sb.appendLine("  ${entry.d}  -  $prefix${entry.t}")
                    }
                }
            }
        }

        return sb.toString().trimEnd() + "\n"
    }

    fun formatSingleClassLog(
        teacherName: String,
        exportDate: LocalDate,
        group: ExportableClassNotes
    ): String {
        val sb = StringBuilder()
        val headerTitle = teacherName.trim().ifEmpty { "Period Timer" }
        val classHeading = if (!group.className.isNullOrBlank()) {
            "Class ${group.className}  •  ${group.subject}"
        } else {
            group.classKey
        }
        sb.appendLine("$classHeading — Teaching Log")
        sb.appendLine("Teacher: $headerTitle  •  Exported: ${exportDate.format(DISPLAY_DATE)}")
        if (group.weekdayLabels.isNotEmpty()) {
            sb.appendLine("Schedule days: ${group.weekdayLabels.joinToString(", ")}")
        }
        sb.appendLine("----------------------------------------")
        if (group.topics.isEmpty()) {
            sb.appendLine("No topics logged yet for this class.")
        } else {
            group.topics.forEachIndexed { idx, entry ->
                val tag = if (idx == 0) " (Last taught)" else ""
                sb.appendLine("${entry.d}  -  ${entry.t}$tag")
            }
        }
        return sb.toString().trimEnd() + "\n"
    }
}
