package com.example.domain

import com.example.model.AppData
import com.example.model.BellSlot
import com.example.model.SlotType
import com.example.model.TopicEntry
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

data class ParsedPeriod(
    val raw: String,
    val subject: String,
    val className: String?
) {
    val isFree: Boolean get() = raw.isBlank()
}

data class NextSchoolDayClass(
    val date: LocalDate,
    val dayLabel: String,
    val rawText: String,
    val parsed: ParsedPeriod,
    val startMinutes: Int,
    val formattedSummary: String
)

data class UpNextInfo(
    val slot: BellSlot,
    val slotDisplayName: String,
    val periodShortLabel: String,
    val parsedPeriod: ParsedPeriod?,
    val startTimeFormatted: String,
    val endTimeFormatted: String,
    val durationMinutes: Int,
    val minutesUntilStart: Int,
    val isNonClassSlot: Boolean,
    val note: String? = null,
    val lastTopic: TopicEntry? = null,
    val nextClassAfterSlot: NextClassPointer? = null
)

data class NextClassPointer(
    val slot: BellSlot,
    val slotDisplayName: String,
    val periodShortLabel: String,
    val parsed: ParsedPeriod,
    val startTimeFormatted: String,
    val minutesUntilStart: Int
)

enum class HeroStyle {
    NAVY_CLASS,
    TEAL_RELAXED
}

sealed interface LiveSchedulePhase {
    data class NoSchool(
        val reason: String?,
        val nextSchoolDay: NextSchoolDayClass?
    ) : LiveSchedulePhase

    data class BeforeSchool(
        val firstSlot: BellSlot,
        val firstSlotLabel: String,
        val firstSlotParsed: ParsedPeriod?,
        val remainingSeconds: Long,
        val targetMillis: Long
    ) : LiveSchedulePhase

    data class InSlot(
        val slot: BellSlot,
        val slotDisplayName: String,
        val parsedPeriod: ParsedPeriod?,
        val remainingSeconds: Long,
        val totalSeconds: Long,
        val progress: Float,
        val targetMillis: Long,
        val note: String?,
        val lastTopic: TopicEntry?
    ) : LiveSchedulePhase {
        val isActiveClass: Boolean
            get() = slot.t == SlotType.PERIOD && parsedPeriod != null && !parsedPeriod.isFree
    }

    data class BetweenSlots(
        val nextSlot: BellSlot,
        val remainingSeconds: Long,
        val targetMillis: Long
    ) : LiveSchedulePhase

    data class SchoolOver(
        val nextSchoolDay: NextSchoolDayClass?
    ) : LiveSchedulePhase
}

data class LiveScheduleState(
    val now: LocalDateTime,
    val phase: LiveSchedulePhase,
    val upNext: UpNextInfo?,
    val heroStyle: HeroStyle,
    val isMutedToday: Boolean,
    val nextRefreshEpochMillis: Long
)

data class ResolvedDaySlot(
    val slot: BellSlot,
    val slotTitle: String,
    val rawText: String,
    val parsed: ParsedPeriod?,
    val isEdited: Boolean,
    val note: String?,
    val lastTopic: TopicEntry?,
    val isCurrent: Boolean
)

enum class AlertKind {
    SLOT_START,
    PRE_END_WARNING
}

data class ScheduledAlertEvent(
    val id: Int,
    val triggerAtMillis: Long,
    val kind: AlertKind,
    val dateIso: String,
    val title: String,
    val body: String,
    val periodIndex: Int?
)

object ScheduleEngine {

    private val CLASS_TOKEN_REGEX = Regex("^[0-9]{1,2}[A-Za-z]?$")
    private val DATE_FORMAT_SHORT: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM", Locale.getDefault())
    private val DATE_FORMAT_HEADER: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE, d MMM", Locale.getDefault())
    private val TOPIC_DATE_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM", Locale.getDefault())

    fun isoDate(date: LocalDate): String = date.toString()

    fun topicDateStamp(date: LocalDate): String = date.format(TOPIC_DATE_FORMAT)

    fun formatHeaderDate(date: LocalDate): String = date.format(DATE_FORMAT_HEADER)

    fun classKey(raw: String): String = raw.trim().uppercase(Locale.ROOT)

    fun parsePeriodText(raw: String): ParsedPeriod {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) {
            return ParsedPeriod(raw = "", subject = "Free period", className = null)
        }
        val tokens = trimmed.split(Regex("\\s+"))
        if (tokens.size >= 2 && CLASS_TOKEN_REGEX.matches(tokens.last())) {
            val cls = tokens.last().uppercase(Locale.ROOT)
            val subj = tokens.dropLast(1).joinToString(" ")
            return ParsedPeriod(raw = trimmed, subject = subj, className = cls)
        }
        return ParsedPeriod(raw = trimmed, subject = trimmed, className = null)
    }

    fun weekdayKey(date: LocalDate): String? = when (date.dayOfWeek) {
        DayOfWeek.MONDAY -> "1"
        DayOfWeek.TUESDAY -> "2"
        DayOfWeek.WEDNESDAY -> "3"
        DayOfWeek.THURSDAY -> "4"
        DayOfWeek.FRIDAY -> "5"
        DayOfWeek.SATURDAY -> "6"
        DayOfWeek.SUNDAY -> null
    }

    fun isNoSchool(data: AppData, date: LocalDate): Pair<Boolean, String?> {
        if (date.dayOfWeek == DayOfWeek.SUNDAY) {
            return true to "Sunday"
        }
        val iso = isoDate(date)
        if (data.hol[iso] == true) {
            return true to "Marked no school"
        }
        val range = data.hr.firstOrNull { r ->
            val start = runCatching { LocalDate.parse(r.a) }.getOrNull()
            val end = runCatching { LocalDate.parse(r.b) }.getOrNull()
            start != null && end != null && !date.isBefore(start) && !date.isAfter(end)
        }
        if (range != null) {
            return true to range.n.ifBlank { "Holiday" }
        }
        return false to null
    }

    fun isInHolidayRange(data: AppData, date: LocalDate): String? {
        val range = data.hr.firstOrNull { r ->
            val start = runCatching { LocalDate.parse(r.a) }.getOrNull()
            val end = runCatching { LocalDate.parse(r.b) }.getOrNull()
            start != null && end != null && !date.isBefore(start) && !date.isAfter(end)
        }
        return range?.n?.ifBlank { "Holiday" }
    }

    fun effectiveActiveProfileName(data: AppData): String? {
        val active = data.activeProfile ?: return null
        return if (data.prof.containsKey(active)) active else null
    }

    fun dateOverrideScheduleName(data: AppData, date: LocalDate): String? {
        val assigned = data.sched[isoDate(date)] ?: return null
        return if (data.prof.containsKey(assigned)) assigned else null
    }

    fun effectiveScheduleNameForDate(data: AppData, date: LocalDate): String? {
        return dateOverrideScheduleName(data, date) ?: effectiveActiveProfileName(data)
    }

    fun effectiveBellsForDate(data: AppData, date: LocalDate): List<BellSlot> {
        val profileName = effectiveScheduleNameForDate(data, date)
        val raw = if (profileName != null) {
            data.prof[profileName].orEmpty().ifEmpty { data.bells }
        } else {
            data.bells
        }
        return raw.sortedBy { it.s }
    }

    fun defaultScheduleDisplayName(data: AppData): String {
        val first = data.bells.minByOrNull { it.s }
        return if (first != null) {
            "Default (${formatMinutesClock(first.s, data.h24)})"
        } else {
            "Default"
        }
    }

    fun scheduleTimeSpanLabel(slots: List<BellSlot>, use24h: Boolean): String {
        if (slots.isEmpty()) return ""
        val sorted = slots.sortedBy { it.s }
        val start = formatMinutesClock(sorted.first().s, use24h)
        val end = formatMinutesClock(sorted.last().e, use24h)
        return "$start – $end"
    }

    fun weeklyPeriodText(data: AppData, date: LocalDate, periodIndex: Int): String {
        val wk = weekdayKey(date) ?: return ""
        val row = data.tt[wk] ?: return ""
        return row.getOrNull(periodIndex)?.trim().orEmpty()
    }

    fun effectivePeriodText(data: AppData, date: LocalDate, periodIndex: Int): String {
        val iso = isoDate(date)
        val dayOv = data.ov[iso]
        val key = periodIndex.toString()
        if (dayOv != null && dayOv.containsKey(key)) {
            return dayOv[key].orEmpty().trim()
        }
        return weeklyPeriodText(data, date, periodIndex)
    }

    fun isPeriodEdited(data: AppData, date: LocalDate, periodIndex: Int): Boolean {
        val dayOv = data.ov[isoDate(date)] ?: return false
        return dayOv.containsKey(periodIndex.toString())
    }

    /**
     * Resolves a cell in the Weekly Timetable grid for [weekdayNumber] (1=Mon..6=Sat).
     * For today's weekday row, reflects any temporary one-day override on [today];
     * once the calendar date moves to tomorrow, that weekday automatically shows its permanent [AppData.tt] schedule.
     */
    fun weekGridCellText(
        data: AppData,
        today: LocalDate,
        weekdayNumber: Int,
        periodIndex: Int
    ): String {
        val todayWeekday = if (today.dayOfWeek == DayOfWeek.SUNDAY) -1 else today.dayOfWeek.value
        if (weekdayNumber == todayWeekday) {
            return effectivePeriodText(data, today, periodIndex)
        }
        return data.tt[weekdayNumber.toString()]?.getOrNull(periodIndex)?.trim().orEmpty()
    }

    /**
     * Returns true when a cell in the Weekly Timetable grid is currently displaying a temporary
     * one-day modification for [today] (which will automatically revert tomorrow).
     */
    fun isWeekGridCellTodayOverride(
        data: AppData,
        today: LocalDate,
        weekdayNumber: Int,
        periodIndex: Int
    ): Boolean {
        val todayWeekday = if (today.dayOfWeek == DayOfWeek.SUNDAY) -1 else today.dayOfWeek.value
        if (weekdayNumber != todayWeekday) return false
        return isPeriodEdited(data, today, periodIndex)
    }

    data class ResolvedPeriodNote(
        val text: String,
        val isFromTopicCarryForward: Boolean,
        val sourceDateStamp: String? = null
    )

    fun periodNoteKey(date: LocalDate, periodIndex: Int): String = "${isoDate(date)}-$periodIndex"

    /**
     * Returns only an explicit one-day manual note stored in [AppData.pn] for [date] and [periodIndex].
     */
    fun manualPeriodNote(data: AppData, date: LocalDate, periodIndex: Int): String? =
        data.pn[periodNoteKey(date, periodIndex)]?.trim()?.takeIf { it.isNotEmpty() }

    /**
     * Resolves the effective "Note for this day" for a period:
     * 1. Explicit manual one-day note in [AppData.pn] takes priority when present.
     * 2. Otherwise automatically carries forward the latest saved "Topic covered today" entry
     *    for that class from [AppData.tp] so the teacher immediately sees what to teach next class.
     */
    fun effectivePeriodNoteInfo(
        data: AppData,
        date: LocalDate,
        periodIndex: Int
    ): ResolvedPeriodNote? {
        val manual = manualPeriodNote(data, date, periodIndex)
        if (manual != null) {
            return ResolvedPeriodNote(
                text = manual,
                isFromTopicCarryForward = false,
                sourceDateStamp = null
            )
        }
        val raw = effectivePeriodText(data, date, periodIndex)
        if (raw.isBlank()) return null
        val topic = latestTopic(data, raw) ?: return null
        val cleanTopic = topic.t.trim()
        if (cleanTopic.isEmpty()) return null
        return ResolvedPeriodNote(
            text = cleanTopic,
            isFromTopicCarryForward = true,
            sourceDateStamp = topic.d
        )
    }

    fun periodNote(data: AppData, date: LocalDate, periodIndex: Int): String? =
        effectivePeriodNoteInfo(data, date, periodIndex)?.text

    fun topicsForClass(data: AppData, rawText: String): List<TopicEntry> {
        val key = classKey(rawText)
        if (key.isEmpty()) return emptyList()
        return data.tp[key].orEmpty()
    }

    fun latestTopic(data: AppData, rawText: String): TopicEntry? =
        topicsForClass(data, rawText).firstOrNull()

    fun slotDisplayName(slot: BellSlot): String = when (slot.t) {
        SlotType.PERIOD -> if (slot.n.startsWith("Period", ignoreCase = true)) slot.n else "Period ${slot.n}"
        SlotType.RECESS -> slot.n.ifBlank { "Recess / Lunch" }
        SlotType.ASSEMBLY -> slot.n.ifBlank { "Morning assembly" }
        SlotType.READING -> slot.n.ifBlank { "Reading time" }
        else -> slot.n
    }

    fun slotShortBadge(slot: BellSlot): String = when (slot.t) {
        SlotType.PERIOD -> slot.n.removePrefix("Period").removePrefix("period").trim().ifEmpty {
            slot.k?.let { "${it + 1}" } ?: "P"
        }
        SlotType.RECESS -> "BREAK"
        SlotType.ASSEMBLY -> "ASM"
        SlotType.READING -> "READ"
        else -> slot.n.take(4).uppercase(Locale.ROOT)
    }

    private val ROMAN_TO_NUMBER = mapOf(
        "I" to 1, "II" to 2, "III" to 3, "IV" to 4,
        "V" to 5, "VI" to 6, "VII" to 7, "VIII" to 8,
        "IX" to 9, "X" to 10, "XI" to 11, "XII" to 12
    )

    /**
     * Compact, unmistakable notification/widget period badge ("P1", "P2", ..., "P8")
     * that fits cleanly beside Android's live countdown timer without truncating into "Per/Peri".
     */
    fun periodCodeBadge(periodIndex: Int): String = "P${periodIndex + 1}"

    fun periodCodeBadge(slot: BellSlot): String {
        if (slot.t != SlotType.PERIOD) return slotDisplayName(slot)
        slot.k?.let { return periodCodeBadge(it) }
        val suffix = slot.n.removePrefix("Period").removePrefix("period").trim()
        suffix.toIntOrNull()?.let { return "P$it" }
        ROMAN_TO_NUMBER[suffix.uppercase(Locale.ROOT)]?.let { return "P$it" }
        return if (suffix.isNotEmpty()) "P$suffix" else "P"
    }

    fun formatMinutesClock(minutes: Int, use24h: Boolean): String {
        val clamped = ((minutes % 1440) + 1440) % 1440
        val h = clamped / 60
        val m = clamped % 60
        return if (use24h) {
            String.format(Locale.US, "%02d:%02d", h, m)
        } else {
            val amPm = if (h < 12) "AM" else "PM"
            val h12 = when {
                h == 0 -> 12
                h > 12 -> h - 12
                else -> h
            }
            String.format(Locale.US, "%d:%02d %s", h12, m, amPm)
        }
    }

    fun formatCurrentClock(time: LocalTime, use24h: Boolean): String {
        return formatMinutesClock(time.hour * 60 + time.minute, use24h)
    }

    fun formatCountdown(totalSeconds: Long): String {
        val safe = totalSeconds.coerceAtLeast(0L)
        val hours = safe / 3600
        val mins = (safe % 3600) / 60
        val secs = safe % 60
        return if (hours > 0) {
            String.format(Locale.US, "%d:%02d:%02d", hours, mins, secs)
        } else {
            String.format(Locale.US, "%02d:%02d", mins, secs)
        }
    }

    fun formatDaySelectorTitle(date: LocalDate, today: LocalDate): String = when (date) {
        today -> "Today"
        today.plusDays(1) -> "Tomorrow"
        today.minusDays(1) -> "Yesterday"
        else -> date.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.getDefault())
    }

    fun formatDaySelectorSubtitle(date: LocalDate): String = date.format(DATE_FORMAT_SHORT)

    fun findNextSchoolDayFirstClass(
        data: AppData,
        afterDate: LocalDate,
        use24h: Boolean
    ): NextSchoolDayClass? {
        for (offset in 1..120) {
            val candidate = afterDate.plusDays(offset.toLong())
            val (noSchool, _) = isNoSchool(data, candidate)
            if (noSchool) continue
            val bells = effectiveBellsForDate(data, candidate)
            for (slot in bells) {
                if (slot.t == SlotType.PERIOD && slot.k != null) {
                    val raw = effectivePeriodText(data, candidate, slot.k)
                    if (raw.isNotBlank()) {
                        val parsed = parsePeriodText(raw)
                        val dayLabel = if (offset == 1) {
                            "Tomorrow"
                        } else {
                            candidate.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.getDefault())
                        }
                        val timeStr = formatMinutesClock(slot.s, use24h)
                        return NextSchoolDayClass(
                            date = candidate,
                            dayLabel = dayLabel,
                            rawText = raw,
                            parsed = parsed,
                            startMinutes = slot.s,
                            formattedSummary = "$dayLabel: $raw at $timeStr"
                        )
                    }
                }
            }
        }
        return null
    }

    fun buildDaySlots(
        data: AppData,
        date: LocalDate,
        now: LocalDateTime
    ): List<ResolvedDaySlot> {
        val bells = effectiveBellsForDate(data, date)
        val (noSchool, _) = isNoSchool(data, date)
        val isToday = date == now.toLocalDate()
        val nowSeconds = now.hour * 3600 + now.minute * 60 + now.second

        return bells.map { slot ->
            val isCurrent = !noSchool && isToday && nowSeconds >= slot.s * 60 && nowSeconds < slot.e * 60
            if (slot.t == SlotType.PERIOD && slot.k != null) {
                val raw = effectivePeriodText(data, date, slot.k)
                val parsed = parsePeriodText(raw)
                val edited = isPeriodEdited(data, date, slot.k)
                val note = periodNote(data, date, slot.k)
                val topic = if (!parsed.isFree) latestTopic(data, raw) else null
                ResolvedDaySlot(
                    slot = slot,
                    slotTitle = slotDisplayName(slot),
                    rawText = raw,
                    parsed = parsed,
                    isEdited = edited,
                    note = note,
                    lastTopic = topic,
                    isCurrent = isCurrent
                )
            } else {
                ResolvedDaySlot(
                    slot = slot,
                    slotTitle = slotDisplayName(slot),
                    rawText = "",
                    parsed = null,
                    isEdited = false,
                    note = null,
                    lastTopic = null,
                    isCurrent = isCurrent
                )
            }
        }
    }

    private fun buildUpNext(
        data: AppData,
        date: LocalDate,
        bells: List<BellSlot>,
        nextIndex: Int,
        nowSeconds: Long
    ): UpNextInfo? {
        if (nextIndex !in bells.indices) return null
        val slot = bells[nextIndex]
        val parsed = if (slot.t == SlotType.PERIOD && slot.k != null) {
            parsePeriodText(effectivePeriodText(data, date, slot.k))
        } else {
            null
        }
        val isNonClass = slot.t != SlotType.PERIOD || parsed == null || parsed.isFree
        val note = if (slot.t == SlotType.PERIOD && slot.k != null) periodNote(data, date, slot.k) else null
        val topic = if (parsed != null && !parsed.isFree) latestTopic(data, parsed.raw) else null
        val minsUntil = (((slot.s * 60L - nowSeconds) + 59L) / 60L).toInt().coerceAtLeast(0)

        var nextClassPointer: NextClassPointer? = null
        if (isNonClass) {
            for (i in (nextIndex + 1) until bells.size) {
                val s = bells[i]
                if (s.t == SlotType.PERIOD && s.k != null) {
                    val raw = effectivePeriodText(data, date, s.k)
                    if (raw.isNotBlank()) {
                        val classMinsUntil = (((s.s * 60L - nowSeconds) + 59L) / 60L).toInt().coerceAtLeast(0)
                        nextClassPointer = NextClassPointer(
                            slot = s,
                            slotDisplayName = slotDisplayName(s),
                            periodShortLabel = slotShortBadge(s),
                            parsed = parsePeriodText(raw),
                            startTimeFormatted = formatMinutesClock(s.s, data.h24),
                            minutesUntilStart = classMinsUntil
                        )
                        break
                    }
                }
            }
        }

        return UpNextInfo(
            slot = slot,
            slotDisplayName = slotDisplayName(slot),
            periodShortLabel = slotShortBadge(slot),
            parsedPeriod = parsed,
            startTimeFormatted = formatMinutesClock(slot.s, data.h24),
            endTimeFormatted = formatMinutesClock(slot.e, data.h24),
            durationMinutes = (slot.e - slot.s).coerceAtLeast(1),
            minutesUntilStart = minsUntil,
            isNonClassSlot = isNonClass,
            note = note,
            lastTopic = topic,
            nextClassAfterSlot = nextClassPointer
        )
    }

    private fun toEpochMillis(date: LocalDate, minutesSinceMidnight: Int, zone: ZoneId = ZoneId.systemDefault()): Long {
        val safeMin = minutesSinceMidnight.coerceIn(0, 1439)
        val dt = LocalDateTime.of(date, LocalTime.of(safeMin / 60, safeMin % 60, 0))
        return dt.atZone(zone).toInstant().toEpochMilli()
    }

    private fun midnightNextDayMillis(date: LocalDate, zone: ZoneId = ZoneId.systemDefault()): Long {
        return date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
    }

    fun evaluateLiveState(
        data: AppData,
        now: LocalDateTime,
        zone: ZoneId = ZoneId.systemDefault()
    ): LiveScheduleState {
        val today = now.toLocalDate()
        val isoToday = isoDate(today)
        val isMutedToday = data.mutedDate == isoToday
        val (noSchool, reason) = isNoSchool(data, today)

        // 1. No school
        if (noSchool) {
            val nextClass = findNextSchoolDayFirstClass(data, today, data.h24)
            return LiveScheduleState(
                now = now,
                phase = LiveSchedulePhase.NoSchool(reason = reason, nextSchoolDay = nextClass),
                upNext = null,
                heroStyle = HeroStyle.TEAL_RELAXED,
                isMutedToday = isMutedToday,
                nextRefreshEpochMillis = midnightNextDayMillis(today, zone)
            )
        }

        val bells = effectiveBellsForDate(data, today)
        if (bells.isEmpty()) {
            val nextClass = findNextSchoolDayFirstClass(data, today, data.h24)
            return LiveScheduleState(
                now = now,
                phase = LiveSchedulePhase.SchoolOver(nextSchoolDay = nextClass),
                upNext = null,
                heroStyle = HeroStyle.TEAL_RELAXED,
                isMutedToday = isMutedToday,
                nextRefreshEpochMillis = midnightNextDayMillis(today, zone)
            )
        }

        val nowSeconds = now.hour * 3600L + now.minute * 60L + now.second
        val firstSlot = bells.first()
        val lastSlot = bells.last()

        // 2. Before first slot
        if (nowSeconds < firstSlot.s * 60L) {
            val rem = (firstSlot.s * 60L - nowSeconds).coerceAtLeast(0L)
            val targetMs = toEpochMillis(today, firstSlot.s, zone)
            val parsedFirst = if (firstSlot.t == SlotType.PERIOD && firstSlot.k != null) {
                parsePeriodText(effectivePeriodText(data, today, firstSlot.k))
            } else {
                null
            }
            val upNext = buildUpNext(data, today, bells, 0, nowSeconds)
            return LiveScheduleState(
                now = now,
                phase = LiveSchedulePhase.BeforeSchool(
                    firstSlot = firstSlot,
                    firstSlotLabel = slotDisplayName(firstSlot),
                    firstSlotParsed = parsedFirst,
                    remainingSeconds = rem,
                    targetMillis = targetMs
                ),
                upNext = upNext,
                heroStyle = HeroStyle.NAVY_CLASS,
                isMutedToday = isMutedToday,
                nextRefreshEpochMillis = targetMs
            )
        }

        // 3. Inside a slot (start inclusive, end exclusive)
        for (i in bells.indices) {
            val slot = bells[i]
            val startSec = slot.s * 60L
            val endSec = slot.e * 60L
            if (nowSeconds in startSec until endSec) {
                val total = (endSec - startSec).coerceAtLeast(1L)
                val rem = (endSec - nowSeconds).coerceAtLeast(0L)
                val progress = ((nowSeconds - startSec).toFloat() / total.toFloat()).coerceIn(0f, 1f)
                val targetMs = toEpochMillis(today, slot.e, zone)

                val parsed = if (slot.t == SlotType.PERIOD && slot.k != null) {
                    parsePeriodText(effectivePeriodText(data, today, slot.k))
                } else {
                    null
                }
                val note = if (slot.t == SlotType.PERIOD && slot.k != null) periodNote(data, today, slot.k) else null
                val topic = if (parsed != null && !parsed.isFree) latestTopic(data, parsed.raw) else null
                val isClass = slot.t == SlotType.PERIOD && parsed != null && !parsed.isFree
                val upNext = buildUpNext(data, today, bells, i + 1, nowSeconds)

                return LiveScheduleState(
                    now = now,
                    phase = LiveSchedulePhase.InSlot(
                        slot = slot,
                        slotDisplayName = slotDisplayName(slot),
                        parsedPeriod = parsed,
                        remainingSeconds = rem,
                        totalSeconds = total,
                        progress = progress,
                        targetMillis = targetMs,
                        note = note,
                        lastTopic = topic
                    ),
                    upNext = upNext,
                    heroStyle = if (isClass) HeroStyle.NAVY_CLASS else HeroStyle.TEAL_RELAXED,
                    isMutedToday = isMutedToday,
                    nextRefreshEpochMillis = targetMs
                )
            }
        }

        // 4. Gap between slots
        val nextSlotIndex = bells.indexOfFirst { it.s * 60L > nowSeconds }
        if (nextSlotIndex != -1) {
            val nextSlot = bells[nextSlotIndex]
            val rem = (nextSlot.s * 60L - nowSeconds).coerceAtLeast(0L)
            val targetMs = toEpochMillis(today, nextSlot.s, zone)
            val upNext = buildUpNext(data, today, bells, nextSlotIndex, nowSeconds)
            return LiveScheduleState(
                now = now,
                phase = LiveSchedulePhase.BetweenSlots(
                    nextSlot = nextSlot,
                    remainingSeconds = rem,
                    targetMillis = targetMs
                ),
                upNext = upNext,
                heroStyle = HeroStyle.TEAL_RELAXED,
                isMutedToday = isMutedToday,
                nextRefreshEpochMillis = targetMs
            )
        }

        // 5. After last slot
        val nextSchoolDay = findNextSchoolDayFirstClass(data, today, data.h24)
        return LiveScheduleState(
            now = now,
            phase = LiveSchedulePhase.SchoolOver(nextSchoolDay = nextSchoolDay),
            upNext = null,
            heroStyle = HeroStyle.TEAL_RELAXED,
            isMutedToday = isMutedToday,
            nextRefreshEpochMillis = midnightNextDayMillis(today, zone)
        )
    }

    /**
     * Returns true ONLY while school is actively in session (from the first bell slot start
     * until the last bell slot ends on a school day). Returns false before school starts,
     * after school ends, and on Sundays or holidays.
     */
    fun isWithinSchoolHours(liveState: LiveScheduleState): Boolean = when (liveState.phase) {
        is LiveSchedulePhase.InSlot,
        is LiveSchedulePhase.BetweenSlots -> true
        is LiveSchedulePhase.BeforeSchool,
        is LiveSchedulePhase.SchoolOver,
        is LiveSchedulePhase.NoSchool -> false
    }

    /**
     * Finds the exact epoch millisecond timestamp when the next school day starts (first bell slot
     * of today if currently before school, otherwise the first bell slot of the next non-holiday
     * school day up to 120 days ahead). Used by battery optimization to skip midnight/overnight
     * CPU wakeups when no home-screen widgets are pinned.
     */
    fun nextSchoolStartEpochMillis(
        data: AppData,
        now: LocalDateTime,
        zone: ZoneId = ZoneId.systemDefault()
    ): Long? {
        val today = now.toLocalDate()
        val nowMs = now.atZone(zone).toInstant().toEpochMilli()
        for (offset in 0..120) {
            val candidate = today.plusDays(offset.toLong())
            val (noSchool, _) = isNoSchool(data, candidate)
            if (noSchool) continue
            val firstSlot = effectiveBellsForDate(data, candidate).firstOrNull() ?: continue
            val startMs = toEpochMillis(candidate, firstSlot.s, zone)
            if (startMs > nowMs) {
                return startMs
            }
        }
        return null
    }

    /**
     * Computes all scheduled alert events for the next [days] days starting from [startDate].
     * Respects holidays, no-school toggles, special bell schedules, overrides, notes, topics,
     * pre-end warning lead time, and today's one-tap mute toggle.
     */
    fun computeScheduledAlerts(
        data: AppData,
        startDate: LocalDate,
        days: Int = 7,
        now: LocalDateTime,
        zone: ZoneId = ZoneId.systemDefault()
    ): List<ScheduledAlertEvent> {
        if (!data.notif) return emptyList()
        val nowMs = now.atZone(zone).toInstant().toEpochMilli()
        val events = mutableListOf<ScheduledAlertEvent>()

        for (dayOffset in 0 until days) {
            val date = startDate.plusDays(dayOffset.toLong())
            val iso = isoDate(date)
            if (data.mutedDate == iso) continue
            val (noSchool, _) = isNoSchool(data, date)
            if (noSchool) continue

            val bells = effectiveBellsForDate(data, date)
            bells.forEachIndexed { idx, slot ->
                val startMs = toEpochMillis(date, slot.s, zone)
                val endMs = toEpochMillis(date, slot.e, zone)
                val timeRange = "${formatMinutesClock(slot.s, data.h24)} to ${formatMinutesClock(slot.e, data.h24)}"

                // Start-of-slot alert
                if (startMs > nowMs) {
                    val title: String
                    val bodyParts = mutableListOf<String>()
                    if (slot.t == SlotType.PERIOD && slot.k != null) {
                        val raw = effectivePeriodText(data, date, slot.k)
                        val parsed = parsePeriodText(raw)
                        val badge = periodCodeBadge(slot)
                        if (parsed.isFree) {
                            title = "$badge: Free period"
                            bodyParts.add(timeRange)
                            manualPeriodNote(data, date, slot.k)?.let { bodyParts.add("Note: $it") }
                        } else {
                            title = "$badge: ${parsed.raw}"
                            val classPart = parsed.className?.let { ", class $it" }.orEmpty()
                            bodyParts.add("$timeRange$classPart")
                            val lastTopic = latestTopic(data, raw)
                            val resolvedNote = effectivePeriodNoteInfo(data, date, slot.k)
                            if (resolvedNote != null && resolvedNote.isFromTopicCarryForward) {
                                bodyParts.add("Note: ${resolvedNote.text}")
                            } else {
                                lastTopic?.let { bodyParts.add("Last topic: ${it.t}") }
                                resolvedNote?.let { bodyParts.add("Note: ${it.text}") }
                            }
                        }
                    } else {
                        title = slotDisplayName(slot)
                        bodyParts.add(timeRange)
                    }
                    events.add(
                        ScheduledAlertEvent(
                            id = stableAlarmId(iso, idx, AlertKind.SLOT_START),
                            triggerAtMillis = startMs,
                            kind = AlertKind.SLOT_START,
                            dateIso = iso,
                            title = title,
                            body = bodyParts.joinToString("  •  "),
                            periodIndex = slot.k
                        )
                    )
                }

                // N-minute pre-end warning (skip if slot duration <= lead)
                val durationMin = slot.e - slot.s
                if (data.lead > 0 && slot.t == SlotType.PERIOD && durationMin > data.lead) {
                    val warnMin = slot.e - data.lead
                    val warnMs = toEpochMillis(date, warnMin, zone)
                    if (warnMs > nowMs && warnMs < endMs) {
                        val upNext = buildUpNext(data, date, bells, idx + 1, warnMin * 60L)
                        val nextSummary = when {
                            upNext == null -> "School over after this period"
                            upNext.parsedPeriod != null && !upNext.parsedPeriod.isFree -> {
                                val cls = upNext.parsedPeriod.className?.let { "  →  Class $it" }.orEmpty()
                                "GO TO: ${periodCodeBadge(upNext.slot)}  •  ${upNext.parsedPeriod.subject}$cls  (${upNext.startTimeFormatted})"
                            }
                            upNext.nextClassAfterSlot != null -> {
                                val nc = upNext.nextClassAfterSlot
                                val cls = nc.parsed.className?.let { "  →  Class $it" }.orEmpty()
                                val nextBadge = if (upNext.parsedPeriod?.isFree == true) "${periodCodeBadge(upNext.slot)} (Free)" else upNext.slotDisplayName
                                "Next: $nextBadge (${upNext.startTimeFormatted})  |  Next class: ${periodCodeBadge(nc.slot)}  •  ${nc.parsed.subject}$cls  (${nc.startTimeFormatted})"
                            }
                            else -> {
                                val nextBadge = if (upNext.parsedPeriod?.isFree == true) "${periodCodeBadge(upNext.slot)} (Free)" else upNext.slotDisplayName
                                "Next: $nextBadge at ${upNext.startTimeFormatted}"
                            }
                        }
                        events.add(
                            ScheduledAlertEvent(
                                id = stableAlarmId(iso, idx, AlertKind.PRE_END_WARNING),
                                triggerAtMillis = warnMs,
                                kind = AlertKind.PRE_END_WARNING,
                                dateIso = iso,
                                title = "${data.lead} min left in ${periodCodeBadge(slot)}",
                                body = nextSummary,
                                periodIndex = slot.k
                            )
                        )
                    }
                }
            }
        }
        return events.sortedBy { it.triggerAtMillis }
    }

    private fun stableAlarmId(dateIso: String, slotIndex: Int, kind: AlertKind): Int {
        val raw = "$dateIso:$slotIndex:${kind.name}".hashCode()
        return (raw and 0x7FFFFFFF) % 900_000 + 10_000
    }
}
