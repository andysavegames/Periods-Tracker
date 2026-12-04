package com.example.domain

import com.example.model.AppData
import com.example.model.TopicEntry
import java.time.LocalDate

enum class SavedNotesFilter(val label: String) {
    ALL("All saved"),
    TODAY("Today's classes")
}

data class ParsedGradeSection(
    val gradeKey: String,
    val gradeLabel: String,
    val sectionKey: String,
    val sectionLabel: String,
    val hasSectionToken: Boolean
)

data class SubjectNotesEntry(
    val classKey: String,
    val subject: String,
    val subjectKey: String,
    val className: String?,
    val gradeKey: String,
    val gradeLabel: String,
    val sectionKey: String,
    val sectionLabel: String,
    val hasSectionToken: Boolean,
    val topics: List<TopicEntry>,
    val weekdayLabels: List<String>,
    val isScheduledToday: Boolean
)

data class SectionNotesGroup(
    val gradeKey: String,
    val sectionKey: String,
    val sectionLabel: String,
    val hasSectionToken: Boolean,
    val entries: List<SubjectNotesEntry>,
    val weekdayLabels: List<String>,
    val isScheduledToday: Boolean,
    val totalNotesCount: Int
)

data class GradeNotesGroup(
    val gradeKey: String,
    val gradeLabel: String,
    val sections: List<SectionNotesGroup>,
    val isScheduledToday: Boolean,
    val totalNotesCount: Int,
    val totalSubjectsCount: Int
)

data class NotesHierarchyState(
    val gradeGroups: List<GradeNotesGroup>,
    val totalSavedEntriesCount: Int,
    val visibleSavedEntriesCount: Int,
    val visibleTodayEntriesCount: Int,
    val hiddenSavedEntriesCount: Int,
    val totalHiddenRulesCount: Int,
    val allTimetableClassKeys: List<String>
) {
    val flattenedVisibleEntries: List<SubjectNotesEntry>
        get() = gradeGroups.flatMap { grade ->
            grade.sections.flatMap { section -> section.entries }
        }
}

/**
 * Pure domain builder for the saved-only Class -> Section -> Subject Notes hierarchy
 * and non-destructive hide/unhide visibility filters.
 */
object NotesHierarchyBuilder {

    const val OTHER_GRADE_KEY = "OTHER"

    private val GRADE_SECTION_REGEX = Regex("^(\\d{1,2})\\s*[- ]?\\s*([A-Za-z]*)$")

    private val ORDERED_DAY_KEYS = listOf("1", "2", "3", "4", "5", "6")
    private val SHORT_WEEKDAYS = mapOf(
        "1" to "Mon",
        "2" to "Tue",
        "3" to "Wed",
        "4" to "Thu",
        "5" to "Fri",
        "6" to "Sat"
    )

    fun parseGradeSection(className: String?): ParsedGradeSection {
        val cleaned = className?.trim()?.uppercase().orEmpty()
        if (cleaned.isEmpty()) {
            return ParsedGradeSection(
                gradeKey = OTHER_GRADE_KEY,
                gradeLabel = "Other Notes",
                sectionKey = OTHER_GRADE_KEY,
                sectionLabel = "General",
                hasSectionToken = false
            )
        }
        val match = GRADE_SECTION_REGEX.matchEntire(cleaned)
        if (match != null) {
            val rawGrade = match.groupValues[1]
            val gradeNum = rawGrade.toIntOrNull()?.toString() ?: rawGrade
            val sectionToken = match.groupValues[2].uppercase()
            return if (sectionToken.isNotEmpty()) {
                ParsedGradeSection(
                    gradeKey = gradeNum,
                    gradeLabel = "Class $gradeNum",
                    sectionKey = "$gradeNum$sectionToken",
                    sectionLabel = "Section $sectionToken",
                    hasSectionToken = true
                )
            } else {
                ParsedGradeSection(
                    gradeKey = gradeNum,
                    gradeLabel = "Class $gradeNum",
                    sectionKey = gradeNum,
                    sectionLabel = "General",
                    hasSectionToken = false
                )
            }
        }
        return ParsedGradeSection(
            gradeKey = cleaned,
            gradeLabel = "Class $cleaned",
            sectionKey = cleaned,
            sectionLabel = "General",
            hasSectionToken = false
        )
    }

    fun formatGradeLabel(gradeKey: String): String {
        val norm = gradeKey.trim().uppercase()
        return if (norm.isEmpty() || norm == OTHER_GRADE_KEY) "Other Notes" else "Class $norm"
    }

    fun formatSectionLabel(sectionKey: String): String {
        val parsed = parseGradeSection(sectionKey)
        return if (parsed.hasSectionToken) {
            "${parsed.gradeLabel}  •  ${parsed.sectionLabel}"
        } else {
            parsed.gradeLabel
        }
    }

    fun build(
        appData: AppData,
        today: LocalDate,
        filter: SavedNotesFilter = SavedNotesFilter.ALL,
        searchQuery: String = ""
    ): NotesHierarchyState {
        val todayWeekdayKey = ScheduleEngine.weekdayKey(today)

        // 1. Collect schedule weekdays & today's active classes for metadata and the "+ Add note" picker
        val weekdaysByKey = linkedMapOf<String, MutableSet<String>>()
        ORDERED_DAY_KEYS.forEach { dayKey ->
            appData.tt[dayKey].orEmpty().forEach { raw ->
                val norm = ScheduleEngine.classKey(raw)
                if (norm.isNotEmpty()) {
                    weekdaysByKey.getOrPut(norm) { linkedSetOf() }.add(dayKey)
                }
            }
        }

        val todayClassKeys = mutableSetOf<String>()
        for (pIdx in 0 until 8) {
            val rawToday = ScheduleEngine.effectivePeriodText(appData, today, pIdx)
            val norm = ScheduleEngine.classKey(rawToday)
            if (norm.isNotEmpty()) {
                todayClassKeys.add(norm)
                weekdaysByKey.getOrPut(norm) { linkedSetOf() }
            }
        }

        // Normalize saved topics by canonical classKey and include only keys with >= 1 saved note
        val savedTopicsByKey = linkedMapOf<String, List<TopicEntry>>()
        appData.tp.forEach { (rawKey, topics) ->
            val norm = ScheduleEngine.classKey(rawKey)
            if (norm.isNotEmpty() && topics.isNotEmpty()) {
                val existing = savedTopicsByKey[norm]
                savedTopicsByKey[norm] = if (existing == null) topics else existing + topics
                weekdaysByKey.getOrPut(norm) { linkedSetOf() }
            }
        }

        val allTimetableClassKeys = weekdaysByKey.keys.sortedWith(
            compareBy<String> { naturalSortKey(ScheduleEngine.parsePeriodText(it).className ?: it) }
                .thenBy { ScheduleEngine.parsePeriodText(it).subject }
        )

        val hiddenGrades = appData.hiddenNoteGrades.map { it.trim().uppercase() }.toSet()
        val hiddenSections = appData.hiddenNoteSections.map { it.trim().uppercase() }.toSet()
        val hiddenSubjects = appData.hiddenNoteSubjects.map { it.trim().uppercase() }.toSet()
        val hiddenKeys = appData.hiddenNoteKeys.map { ScheduleEngine.classKey(it) }.toSet()

        val allSavedEntries = savedTopicsByKey.entries.map { (classKey, topics) ->
            val parsed = ScheduleEngine.parsePeriodText(classKey)
            val gradeSection = parseGradeSection(parsed.className)
            val dayKeys = weekdaysByKey[classKey].orEmpty()
            val orderedLabels = ORDERED_DAY_KEYS.filter { it in dayKeys }.mapNotNull { SHORT_WEEKDAYS[it] }
            val scheduledToday = classKey in todayClassKeys || (todayWeekdayKey != null && todayWeekdayKey in dayKeys)
            SubjectNotesEntry(
                classKey = classKey,
                subject = parsed.subject,
                subjectKey = parsed.subject.trim().uppercase(),
                className = parsed.className,
                gradeKey = gradeSection.gradeKey,
                gradeLabel = gradeSection.gradeLabel,
                sectionKey = gradeSection.sectionKey,
                sectionLabel = gradeSection.sectionLabel,
                hasSectionToken = gradeSection.hasSectionToken,
                topics = topics,
                weekdayLabels = orderedLabels,
                isScheduledToday = scheduledToday
            )
        }

        val unhiddenEntries = allSavedEntries.filterNot { entry ->
            entry.gradeKey in hiddenGrades ||
                entry.sectionKey in hiddenSections ||
                entry.subjectKey in hiddenSubjects ||
                entry.classKey in hiddenKeys
        }

        val hiddenSavedCount = allSavedEntries.size - unhiddenEntries.size
        val visibleTodayCount = unhiddenEntries.count { it.isScheduledToday }

        val query = searchQuery.trim().lowercase()
        val matchingEntries = unhiddenEntries.filter { entry ->
            val passesFilter = when (filter) {
                SavedNotesFilter.ALL -> true
                SavedNotesFilter.TODAY -> entry.isScheduledToday
            }
            if (!passesFilter) return@filter false
            if (query.isEmpty()) return@filter true
            entry.classKey.lowercase().contains(query) ||
                entry.subject.lowercase().contains(query) ||
                (entry.className?.lowercase()?.contains(query) == true) ||
                entry.gradeLabel.lowercase().contains(query) ||
                entry.sectionLabel.lowercase().contains(query) ||
                "${entry.gradeLabel} ${entry.sectionLabel}".lowercase().contains(query) ||
                entry.topics.any { it.t.lowercase().contains(query) || it.d.lowercase().contains(query) }
        }

        // Group into Grade -> Section -> Subject entries
        val gradeGroups = matchingEntries
            .groupBy { it.gradeKey }
            .entries
            .map { (gradeKey, gradeEntries) ->
                val gradeLabel = gradeEntries.first().gradeLabel
                val sections = gradeEntries
                    .groupBy { it.sectionKey }
                    .entries
                    .map { (sectionKey, sectionEntries) ->
                        val sortedEntries = sectionEntries.sortedWith(
                            compareByDescending<SubjectNotesEntry> { it.isScheduledToday }
                                .thenBy { it.subject }
                        )
                        val unionDays = ORDERED_DAY_KEYS
                            .mapNotNull { SHORT_WEEKDAYS[it] }
                            .filter { dayLabel -> sortedEntries.any { dayLabel in it.weekdayLabels } }
                        SectionNotesGroup(
                            gradeKey = gradeKey,
                            sectionKey = sectionKey,
                            sectionLabel = sortedEntries.first().sectionLabel,
                            hasSectionToken = sortedEntries.first().hasSectionToken,
                            entries = sortedEntries,
                            weekdayLabels = unionDays,
                            isScheduledToday = sortedEntries.any { it.isScheduledToday },
                            totalNotesCount = sortedEntries.sumOf { it.topics.size }
                        )
                    }
                    .sortedWith(
                        compareBy<SectionNotesGroup> { !it.hasSectionToken }
                            .thenBy { naturalSortKey(it.sectionLabel) }
                    )

                GradeNotesGroup(
                    gradeKey = gradeKey,
                    gradeLabel = gradeLabel,
                    sections = sections,
                    isScheduledToday = sections.any { it.isScheduledToday },
                    totalNotesCount = sections.sumOf { it.totalNotesCount },
                    totalSubjectsCount = sections.sumOf { it.entries.size }
                )
            }
            .sortedWith(
                compareBy<GradeNotesGroup> { it.gradeKey == OTHER_GRADE_KEY }
                    .thenBy { gradeSortOrder(it.gradeKey) }
            )

        val totalHiddenRules = hiddenGrades.size + hiddenSections.size + hiddenSubjects.size + hiddenKeys.size

        return NotesHierarchyState(
            gradeGroups = gradeGroups,
            totalSavedEntriesCount = allSavedEntries.size,
            visibleSavedEntriesCount = unhiddenEntries.size,
            visibleTodayEntriesCount = visibleTodayCount,
            hiddenSavedEntriesCount = hiddenSavedCount,
            totalHiddenRulesCount = totalHiddenRules,
            allTimetableClassKeys = allTimetableClassKeys
        )
    }

    private fun gradeSortOrder(gradeKey: String): String {
        val asInt = gradeKey.toIntOrNull()
        return if (asInt != null) {
            "0_${asInt.toString().padStart(3, '0')}"
        } else {
            "1_${naturalSortKey(gradeKey)}"
        }
    }

    fun naturalSortKey(input: String): String {
        return input.replace(Regex("\\d+")) { match ->
            match.value.padStart(3, '0')
        }
    }
}
