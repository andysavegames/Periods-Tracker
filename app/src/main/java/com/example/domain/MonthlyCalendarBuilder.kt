package com.example.domain

import com.example.model.AppData
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

data class CalendarDayCell(
    val date: LocalDate,
    val inCurrentMonth: Boolean,
    val isToday: Boolean,
    val isSelected: Boolean,
    val isSunday: Boolean,
    val isHoliday: Boolean,
    val isNoSchool: Boolean,
    val holidayLabel: String?,
    val customBellName: String?,
    val hasEditsOrNotes: Boolean
)

data class CalendarMonthGrid(
    val yearMonth: YearMonth,
    val monthTitle: String,
    val weeks: List<List<CalendarDayCell>>,
    val holidayDayCount: Int,
    val customBellDayCount: Int,
    val modifiedDayCount: Int
)

object MonthlyCalendarBuilder {

    private val MONTH_TITLE_FORMAT: DateTimeFormatter =
        DateTimeFormatter.ofPattern("MMMM yyyy", Locale.getDefault())

    /**
     * Builds a Monday-first calendar grid for [yearMonth], annotating every date with
     * holiday/no-school status, per-date bell schedule overrides, and period overrides/notes.
     */
    fun buildMonth(
        appData: AppData,
        yearMonth: YearMonth,
        selectedDate: LocalDate,
        today: LocalDate
    ): CalendarMonthGrid {
        val firstOfMonth = yearMonth.atDay(1)
        val lastOfMonth = yearMonth.atEndOfMonth()

        // Monday = 1 .. Sunday = 7 -> leading days needed before 1st of month
        val leadingDays = (firstOfMonth.dayOfWeek.value - DayOfWeek.MONDAY.value + 7) % 7
        val gridStart = firstOfMonth.minusDays(leadingDays.toLong())

        val trailingDays = (DayOfWeek.SUNDAY.value - lastOfMonth.dayOfWeek.value + 7) % 7
        val gridEnd = lastOfMonth.plusDays(trailingDays.toLong())

        // Precompute ISO dates that have period notes for O(1) lookup per cell
        val datesWithNotes = appData.pn.entries
            .filter { it.value.isNotBlank() }
            .mapTo(mutableSetOf()) { it.key.substringBeforeLast("-", "") }

        val allCells = mutableListOf<CalendarDayCell>()
        var holidayCount = 0
        var customBellCount = 0
        var modifiedCount = 0

        var cursor = gridStart
        while (!cursor.isAfter(gridEnd)) {
            val iso = ScheduleEngine.isoDate(cursor)
            val inMonth = YearMonth.from(cursor) == yearMonth
            val isSunday = cursor.dayOfWeek == DayOfWeek.SUNDAY
            val (noSchool, reason) = ScheduleEngine.isNoSchool(appData, cursor)
            val isHoliday = noSchool && !isSunday
            val customBell = ScheduleEngine.dateOverrideScheduleName(appData, cursor)
            val hasEdits = appData.ov[iso]?.isNotEmpty() == true
            val hasNotes = datesWithNotes.contains(iso)
            val hasEditsOrNotes = hasEdits || hasNotes

            if (inMonth) {
                if (isHoliday) holidayCount++
                if (customBell != null) customBellCount++
                if (hasEditsOrNotes) modifiedCount++
            }

            allCells.add(
                CalendarDayCell(
                    date = cursor,
                    inCurrentMonth = inMonth,
                    isToday = cursor == today,
                    isSelected = cursor == selectedDate,
                    isSunday = isSunday,
                    isHoliday = isHoliday,
                    isNoSchool = noSchool,
                    holidayLabel = reason,
                    customBellName = customBell,
                    hasEditsOrNotes = hasEditsOrNotes
                )
            )
            cursor = cursor.plusDays(1)
        }

        val weeks = allCells.chunked(7)
        return CalendarMonthGrid(
            yearMonth = yearMonth,
            monthTitle = yearMonth.format(MONTH_TITLE_FORMAT),
            weeks = weeks,
            holidayDayCount = holidayCount,
            customBellDayCount = customBellCount,
            modifiedDayCount = modifiedCount
        )
    }
}
