package com.example.domain

import com.example.model.AppData
import com.example.model.DefaultSeedData
import com.example.model.SlotType

enum class LabFreeRule(
    val id: String,
    val label: String,
    val shortLabel: String,
    val description: String
) {
    FREE_ONLY(
        id = "free_only",
        label = "Free period only",
        shortLabel = "Free only",
        description = "Lab is free only when the other teacher has a blank/free period"
    ),
    FREE_OR_NON_COMPUTER(
        id = "free_or_non_computer",
        label = "Free or non-Computer subject",
        shortLabel = "Free / non-Computer",
        description = "Lab is free when the other teacher is free or teaching a non-Computer subject"
    );

    companion object {
        fun fromId(raw: String?): LabFreeRule {
            return entries.firstOrNull { it.id.equals(raw, ignoreCase = true) }
                ?: FREE_OR_NON_COMPUTER
        }
    }
}

data class NextFreeLabSlot(
    val periodIndex: Int,
    val periodRoman: String,
    val myClassText: String,
    val startTimeFormatted: String
)

sealed interface ComputerLabLiveStatus {
    val myPeriodRoman: String
    val myClassText: String
    val otherTeacherLabel: String

    data class FreeNow(
        override val myPeriodRoman: String,
        override val myClassText: String,
        override val otherTeacherLabel: String,
        val otherSlotText: String,
        val reason: String
    ) : ComputerLabLiveStatus

    data class BusyNow(
        override val myPeriodRoman: String,
        override val myClassText: String,
        override val otherTeacherLabel: String,
        val otherSlotText: String,
        val nextFreeToday: NextFreeLabSlot?
    ) : ComputerLabLiveStatus
}

data class WeeklyLabSlotMatch(
    val dayNum: Int,
    val dayLabel: String,
    val periodIndex: Int,
    val periodRoman: String,
    val myClassText: String,
    val otherSlotText: String,
    val isLabFree: Boolean
)

data class WeeklyLabComparisonSummary(
    val totalClass3To5Periods: Int,
    val freeLabPeriods: Int,
    val busyLabPeriods: Int,
    val matches: List<WeeklyLabSlotMatch>
)

/**
 * Compares the user's timetable (any subject in Class 3–5, respecting one-day overrides)
 * against another teacher's uploaded weekly timetable to determine Computer Lab availability.
 */
object ComputerLabComparator {

    private val DAY_LABELS = mapOf(
        1 to "Mon",
        2 to "Tue",
        3 to "Wed",
        4 to "Thu",
        5 to "Fri",
        6 to "Sat"
    )

    private val FREE_TOKENS = setOf("", "-", "--", "—", "–", "FREE", "NIL", "NONE", "N/A", "OFF", "X")

    // Matches Computer/Lab subject tokens on word boundaries so Art, Library, Maths, etc. never false-match
    private val COMPUTER_SUBJECT_REGEX = Regex(
        "\\b(COMPUTER|COMPUTERS|COMP|CS|C\\.S\\.|ICT|LAB|IT|CODING|IP|INFO\\s*TECH)\\b",
        RegexOption.IGNORE_CASE
    )

    // Fallback extractor when class name appears embedded (e.g., "CLASS 4A", "5B", "3-A")
    private val EMBEDDED_GRADE_REGEX = Regex(
        "(?:\\bCLASS\\s*|\\bSTD\\s*|\\bGRADE\\s*|\\b)([1-9]|1[0-2])(?:\\s*-?\\s*[A-Za-z])?\\b",
        RegexOption.IGNORE_CASE
    )

    fun hasUploadedTimetable(grid: Map<String, List<String>>): Boolean {
        return grid.values.any { row -> row.any { it.isNotBlank() } }
    }

    /**
     * Returns true if the user's period text belongs to Class 3, Class 4, or Class 5 (any subject).
     */
    fun isTargetGradeClass3To5(rawPeriodText: String): Boolean {
        val trimmed = rawPeriodText.trim()
        if (trimmed.isEmpty() || trimmed.uppercase() in FREE_TOKENS) return false

        val parsed = ScheduleEngine.parsePeriodText(trimmed)
        if (parsed.isFree) return false

        val fromClassToken = parsed.className?.let { cls ->
            val gs = NotesHierarchyBuilder.parseGradeSection(cls)
            gs.gradeKey.toIntOrNull()
        }
        if (fromClassToken != null) {
            return fromClassToken in 3..5
        }

        val fallback = EMBEDDED_GRADE_REGEX.find(trimmed)?.groupValues?.getOrNull(1)?.toIntOrNull()
        return fallback != null && fallback in 3..5
    }

    /**
     * Returns true if the other teacher's slot is a Computer / Lab class.
     */
    fun isComputerLabSubject(rawPeriodText: String): Boolean {
        val trimmed = rawPeriodText.trim()
        if (trimmed.isEmpty() || trimmed.uppercase() in FREE_TOKENS) return false
        return COMPUTER_SUBJECT_REGEX.containsMatchIn(trimmed)
    }

    /**
     * Determines whether the Computer Lab is free during [otherSlotText] under [rule].
     */
    fun isOtherSlotLabFree(otherSlotText: String, rule: LabFreeRule): Boolean {
        val trimmed = otherSlotText.trim()
        if (trimmed.isEmpty() || trimmed.uppercase() in FREE_TOKENS) return true
        return when (rule) {
            LabFreeRule.FREE_ONLY -> false
            LabFreeRule.FREE_OR_NON_COMPUTER -> !isComputerLabSubject(trimmed)
        }
    }

    /**
     * Evaluates live Computer Lab status for the Now screen.
     * Returns null when the feature is off, no comparison timetable is saved, or the user is not
     * currently in a Class 3–5 period.
     */
    fun evaluateLiveStatus(
        appData: AppData,
        liveState: LiveScheduleState
    ): ComputerLabLiveStatus? {
        if (!appData.labFreeEnabled) return null
        if (!hasUploadedTimetable(appData.labTeacherTt)) return null

        val inSlot = liveState.phase as? LiveSchedulePhase.InSlot ?: return null
        val periodIdx = inSlot.slot.k ?: return null
        if (inSlot.slot.t != SlotType.PERIOD) return null
        val myParsed = inSlot.parsedPeriod ?: return null
        if (myParsed.isFree) return null
        if (!isTargetGradeClass3To5(myParsed.raw)) return null

        val today = liveState.now.toLocalDate()
        val wkKey = ScheduleEngine.weekdayKey(today) ?: return null
        val rule = LabFreeRule.fromId(appData.labFreeRule)
        val otherSlotText = appData.labTeacherTt[wkKey]?.getOrNull(periodIdx)?.trim().orEmpty()
        val teacherLabel = appData.labTeacherName.trim().ifEmpty { "Other teacher" }
        val periodRoman = DefaultSeedData.ROMAN_PERIODS.getOrElse(periodIdx) { "${periodIdx + 1}" }

        return if (isOtherSlotLabFree(otherSlotText, rule)) {
            val isBlank = otherSlotText.isEmpty() || otherSlotText.uppercase() in FREE_TOKENS
            val reason = if (isBlank) {
                "$teacherLabel has a free period in Period $periodRoman"
            } else {
                "$teacherLabel has $otherSlotText (non-Computer)"
            }
            ComputerLabLiveStatus.FreeNow(
                myPeriodRoman = periodRoman,
                myClassText = myParsed.raw,
                otherTeacherLabel = teacherLabel,
                otherSlotText = otherSlotText,
                reason = reason
            )
        } else {
            val nextFree = findNextFreeLabSlotToday(
                appData = appData,
                today = today,
                afterStartMinutes = inSlot.slot.s,
                wkKey = wkKey,
                rule = rule
            )
            ComputerLabLiveStatus.BusyNow(
                myPeriodRoman = periodRoman,
                myClassText = myParsed.raw,
                otherTeacherLabel = teacherLabel,
                otherSlotText = otherSlotText,
                nextFreeToday = nextFree
            )
        }
    }

    /**
     * Finds the next free Computer Lab slot later today (for Class 3–5), or null if none remain
     * or if Computer Lab comparison is disabled / not uploaded.
     */
    fun findNextFreeLabToday(
        appData: AppData,
        now: java.time.LocalDateTime
    ): NextFreeLabSlot? {
        if (!appData.labFreeEnabled || !hasUploadedTimetable(appData.labTeacherTt)) return null
        val today = now.toLocalDate()
        if (ScheduleEngine.isNoSchool(appData, today).first) return null
        val wkKey = ScheduleEngine.weekdayKey(today) ?: return null
        val nowMinutes = now.hour * 60 + now.minute
        return findNextFreeLabSlotToday(
            appData = appData,
            today = today,
            afterStartMinutes = nowMinutes,
            wkKey = wkKey,
            rule = LabFreeRule.fromId(appData.labFreeRule)
        )
    }

    private fun findNextFreeLabSlotToday(
        appData: AppData,
        today: java.time.LocalDate,
        afterStartMinutes: Int,
        wkKey: String,
        rule: LabFreeRule
    ): NextFreeLabSlot? {
        val bells = ScheduleEngine.effectiveBellsForDate(appData, today)
        for (slot in bells) {
            if (slot.t != SlotType.PERIOD || slot.k == null) continue
            if (slot.s <= afterStartMinutes) continue
            val myText = ScheduleEngine.effectivePeriodText(appData, today, slot.k)
            if (!isTargetGradeClass3To5(myText)) continue
            val otherText = appData.labTeacherTt[wkKey]?.getOrNull(slot.k)?.trim().orEmpty()
            if (isOtherSlotLabFree(otherText, rule)) {
                return NextFreeLabSlot(
                    periodIndex = slot.k,
                    periodRoman = DefaultSeedData.ROMAN_PERIODS.getOrElse(slot.k) { "${slot.k + 1}" },
                    myClassText = myText,
                    startTimeFormatted = ScheduleEngine.formatMinutesClock(slot.s, appData.h24)
                )
            }
        }
        return null
    }

    /**
     * Computes a complete Mon–Sat comparison summary of all Class 3–5 periods in [myTimetable]
     * against [otherTimetable] under [rule].
     */
    fun computeWeeklyComparison(
        myTimetable: Map<String, List<String>>,
        otherTimetable: Map<String, List<String>>,
        rule: LabFreeRule
    ): WeeklyLabComparisonSummary {
        val matches = mutableListOf<WeeklyLabSlotMatch>()
        for (dayNum in 1..6) {
            val dayKey = dayNum.toString()
            val dayLabel = DAY_LABELS[dayNum] ?: "Day $dayNum"
            val myRow = myTimetable[dayKey].orEmpty()
            val otherRow = otherTimetable[dayKey].orEmpty()
            for (pIdx in 0 until 8) {
                val myCell = myRow.getOrNull(pIdx)?.trim().orEmpty()
                if (!isTargetGradeClass3To5(myCell)) continue
                val otherCell = otherRow.getOrNull(pIdx)?.trim().orEmpty()
                val isFree = isOtherSlotLabFree(otherCell, rule)
                matches.add(
                    WeeklyLabSlotMatch(
                        dayNum = dayNum,
                        dayLabel = dayLabel,
                        periodIndex = pIdx,
                        periodRoman = DefaultSeedData.ROMAN_PERIODS.getOrElse(pIdx) { "${pIdx + 1}" },
                        myClassText = myCell,
                        otherSlotText = otherCell,
                        isLabFree = isFree
                    )
                )
            }
        }
        val freeCount = matches.count { it.isLabFree }
        return WeeklyLabComparisonSummary(
            totalClass3To5Periods = matches.size,
            freeLabPeriods = freeCount,
            busyLabPeriods = matches.size - freeCount,
            matches = matches
        )
    }

    /**
     * Converts a parsed Excel (.xlsx) or CSV [SpreadsheetImportResult] into a
     * [TimetableGridParseResult] ready for the Computer Lab Review & Compare dialog.
     * Normalizes each cell through the Indian Class 1–12 subject catalog.
     */
    fun buildTimetableParseResultFromSpreadsheet(
        result: SpreadsheetImportResult,
        displayName: String? = null
    ): TimetableGridParseResult {
        if (!result.success || result.timetable.isNullOrEmpty()) {
            return TimetableGridParseResult(
                success = false,
                errorMessage = result.errorMessage
                    ?: "No Mon–Sat weekly timetable rows found in this Excel/CSV file.",
                scanEngineLabel = "Excel / CSV"
            )
        }

        val normalizedGrid = linkedMapOf<String, List<String>>()
        var classCount = 0
        for (dayNum in 1..6) {
            val key = dayNum.toString()
            val srcRow = result.timetable[key].orEmpty()
            val cleanedRow = List(8) { idx ->
                val raw = srcRow.getOrNull(idx)?.trim().orEmpty()
                val normalized = TimetableGridParser.normalizeCellText(raw)
                if (normalized.isNotEmpty()) classCount++
                normalized
            }
            normalizedGrid[key] = cleanedRow
        }

        if (classCount == 0) {
            return TimetableGridParseResult(
                success = false,
                errorMessage = "The selected Excel/CSV file had no classes in Periods I–VIII.",
                scanEngineLabel = "Excel / CSV"
            )
        }

        val cleanFileTitle = displayName
            ?.substringBeforeLast('.')
            ?.replace('_', ' ')
            ?.replace('-', ' ')
            ?.trim()
            ?.takeIf { it.length in 2..40 }

        val detectedTitle = result.teacherName
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: cleanFileTitle

        return TimetableGridParseResult(
            success = true,
            grid = normalizedGrid,
            detectedClassCount = classCount,
            detectedHeaderTitle = detectedTitle,
            scanEngineLabel = "Excel / CSV"
        )
    }
}
