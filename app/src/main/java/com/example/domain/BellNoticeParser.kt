package com.example.domain

import com.example.model.BellSlot
import com.example.model.DefaultSeedData
import com.example.model.SlotType
import java.util.Locale
import kotlin.math.abs

/**
 * Spatial text fragment returned by on-device OCR so multi-column notice tables
 * can be reconstructed accurately by horizontal row before parsing.
 */
data class OcrTextPiece(
    val text: String,
    val left: Int,
    val top: Int,
    val bottom: Int
) {
    val centerY: Float get() = (top + bottom) / 2f
    val height: Int get() = (bottom - top).coerceAtLeast(1)
}

data class BellNoticeParseResult(
    val success: Boolean,
    val slots: List<BellSlot> = emptyList(),
    val suggestedPresetName: String = "",
    val warnings: List<String> = emptyList(),
    val errorMessage: String? = null
)

/**
 * Pure Kotlin parser for school bell timing notices (from offline ML Kit OCR or pasted text)
 * plus fast schedule shift & auto-chain duration math helpers.
 */
object BellNoticeParser {

    // Matches times like 09:40 AM, 10:00AM, 3:20 PM, 13:20, 09.40 AM (ignoring "(40 min)")
    private val TIME_TOKEN_REGEX = Regex(
        """(?<!\d)(\d{1,2})\s*[:.]\s*(\d{2})(?:\s*([AaPp]\.?[Mm]\.?))?(?!\s*min\b)""",
        RegexOption.IGNORE_CASE
    )

    // Matches effective dates like "W.E.F. 2 DEC 2026" or "WEF 02/12/2026"
    private val WEF_REGEX = Regex(
        """W\.?\s*E\.?\s*F\.?\s*[:\-]?\s*([0-9]{1,2}\s+[A-Za-z]{3,9}(?:\s+[0-9]{2,4})?|[0-9]{1,2}[/\-][0-9]{1,2}(?:[/\-][0-9]{2,4})?)""",
        RegexOption.IGNORE_CASE
    )

    private val IGNORE_KEYWORDS = listOf(
        "teacher's arrival",
        "teachers arrival",
        "teacher arrival",
        "student's arrival",
        "students arrival",
        "student arrival",
        "staff arrival",
        "reporting time",
        "gate close",
        "dispersal"
    )

    /**
     * Reconstructs horizontal table rows from OCR bounding boxes and parses bell slots.
     */
    fun parseOcrPieces(pieces: List<OcrTextPiece>): BellNoticeParseResult {
        val cleaned = pieces
            .map { it.copy(text = it.text.trim()) }
            .filter { it.text.isNotEmpty() }
        if (cleaned.isEmpty()) {
            return BellNoticeParseResult(
                success = false,
                errorMessage = "No readable text detected in this image."
            )
        }

        // Compute median line height to set an adaptive vertical clustering tolerance
        val heights = cleaned.map { it.height }.sorted()
        val medianHeight = heights[heights.size / 2].toFloat().coerceAtLeast(10f)
        val yTolerance = medianHeight * 0.65f

        val sortedByY = cleaned.sortedBy { it.centerY }
        val rowClusters = mutableListOf<MutableList<OcrTextPiece>>()

        for (piece in sortedByY) {
            val matchingCluster = rowClusters.firstOrNull { cluster ->
                val avgY = cluster.map { it.centerY }.average().toFloat()
                abs(piece.centerY - avgY) <= yTolerance
            }
            if (matchingCluster != null) {
                matchingCluster.add(piece)
            } else {
                rowClusters.add(mutableListOf(piece))
            }
        }

        val reconstructedLines = rowClusters
            .sortedBy { cluster -> cluster.map { it.centerY }.average() }
            .map { cluster ->
                cluster.sortedBy { it.left }.joinToString(" ") { it.text }
            }

        return parseLines(reconstructedLines)
    }

    /**
     * Parses pasted notice text (e.g., copied from WhatsApp or PDF).
     */
    fun parseRawText(rawText: String): BellNoticeParseResult {
        val lines = rawText
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .split('\n')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        if (lines.isEmpty()) {
            return BellNoticeParseResult(
                success = false,
                errorMessage = "Please paste bell timings before parsing."
            )
        }
        return parseLines(lines)
    }

    private data class ParsedTimeToken(
        val hour: Int,
        val minute: Int,
        val explicitMeridiem: String?, // "AM", "PM", or null
        val startIndex: Int
    ) {
        fun resolveMinutes(minPreviousMinutes: Int?): Int? {
            if (minute !in 0..59 || hour !in 0..23) return null
            val baseHour = when (explicitMeridiem) {
                "AM" -> if (hour == 12) 0 else if (hour in 1..11) hour else return null
                "PM" -> if (hour == 12) 12 else if (hour in 1..11) hour + 12 else return null
                else -> when {
                    hour in 1..6 -> hour + 12 // Afternoon school hours without AM/PM
                    else -> hour
                }
            }
            var total = baseHour * 60 + minute
            // Monotonic afternoon safeguard when AM/PM was dropped by OCR (e.g. "01:00" after "12:30")
            if (explicitMeridiem == null && minPreviousMinutes != null && total < minPreviousMinutes && hour in 1..11 && (total + 12 * 60) < 24 * 60) {
                total += 12 * 60
            }
            return total.takeIf { it in 0..1439 }
        }
    }

    private data class SlotMeta(
        val name: String,
        val type: String,
        val periodIndex: Int?
    )

    internal fun parseLines(lines: List<String>): BellNoticeParseResult {
        var detectedWefDate: String? = null
        val slots = mutableListOf<BellSlot>()
        val warnings = mutableListOf<String>()
        var lastEndMinutes: Int? = null

        for (rawLine in lines) {
            val normalizedLine = rawLine
                .replace('\t', ' ')
                .replace("|", " ")
                .replace(Regex("\\s+"), " ")
                .trim()
            if (normalizedLine.isEmpty()) continue

            if (detectedWefDate == null) {
                val wefMatch = WEF_REGEX.find(normalizedLine)
                if (wefMatch != null) {
                    detectedWefDate = wefMatch.groupValues[1]
                        .trim()
                        .replace(Regex("\\s+"), " ")
                }
            }

            val lower = normalizedLine.lowercase(Locale.ROOT)
            if (IGNORE_KEYWORDS.any { lower.contains(it) }) continue

            val timeMatches = TIME_TOKEN_REGEX.findAll(normalizedLine).toList()
            if (timeMatches.size < 2) continue

            val parsedTimes = timeMatches.mapNotNull { m ->
                val h = m.groupValues[1].toIntOrNull() ?: return@mapNotNull null
                val min = m.groupValues[2].toIntOrNull() ?: return@mapNotNull null
                val mer = m.groupValues[3]
                    .replace(".", "")
                    .uppercase(Locale.ROOT)
                    .takeIf { it == "AM" || it == "PM" }
                ParsedTimeToken(h, min, mer, m.range.first)
            }
            if (parsedTimes.size < 2) continue

            val labelPrefix = normalizedLine.substring(0, parsedTimes.first().startIndex)
                .trim()
                .trimEnd(':', '-', '–', '—', '|')
                .trim()

            val meta = classifySlotLabel(labelPrefix) ?: continue

            val startMin = parsedTimes[0].resolveMinutes(lastEndMinutes) ?: continue
            var endMin = parsedTimes[1].resolveMinutes(startMin) ?: continue
            if (endMin <= startMin && parsedTimes[1].explicitMeridiem == null && endMin + 12 * 60 < 24 * 60) {
                endMin += 12 * 60
            }
            if (endMin <= startMin) {
                warnings.add("Skipped \"${meta.name}\" because end time wasn't after start time.")
                continue
            }

            // Deduplicate if the same slot was parsed twice
            val alreadyExists = slots.any {
                (meta.periodIndex != null && it.k == meta.periodIndex) ||
                    (meta.periodIndex == null && it.t == meta.type && it.s == startMin)
            }
            if (!alreadyExists) {
                slots.add(
                    BellSlot(
                        n = meta.name,
                        t = meta.type,
                        k = meta.periodIndex,
                        s = startMin,
                        e = endMin
                    )
                )
                lastEndMinutes = endMin
            }
        }

        val sorted = slots.sortedBy { it.s }
        if (sorted.size < 4) {
            return BellNoticeParseResult(
                success = false,
                slots = sorted,
                errorMessage = "Only found ${sorted.size} bell slot(s). Make sure the photo or text clearly shows period names and start/end times."
            )
        }

        val firstStartLabel = ScheduleEngine.formatMinutesClock(sorted.first().s, use24h = false)
        val suggestedName = if (!detectedWefDate.isNullOrBlank()) {
            val shortDate = detectedWefDate.split(" ").take(2).joinToString(" ")
                .lowercase(Locale.ROOT)
                .replaceFirstChar { it.titlecase(Locale.ROOT) }
            "$shortDate ($firstStartLabel)"
        } else {
            "Timings ($firstStartLabel)"
        }

        return BellNoticeParseResult(
            success = true,
            slots = sorted,
            suggestedPresetName = suggestedName,
            warnings = warnings
        )
    }

    private fun classifySlotLabel(rawLabel: String): SlotMeta? {
        if (rawLabel.isBlank()) return null
        val lower = rawLabel.lowercase(Locale.ROOT)

        when {
            lower.contains("assembly") -> return SlotMeta("Morning assembly", SlotType.ASSEMBLY, null)
            lower.contains("recess") || lower.contains("lunch") || lower.contains("break") || lower.contains("interval") ->
                return SlotMeta("Recess / Lunch", SlotType.RECESS, null)
            lower.contains("reading") -> return SlotMeta("Reading time", SlotType.READING, null)
        }

        // Normalize common OCR quirks on Roman numerals (e.g. "l" -> "I", "ll" -> "II", "Vll" -> "VII", "V1" -> "VI")
        val cleaned = rawLabel
            .replace(Regex("^(?:period|per\\.?|p\\.?)\\s*", RegexOption.IGNORE_CASE), "")
            .trim()
            .trimEnd('.', ':', '-', ')')
            .trim()
        if (cleaned.isEmpty()) return null

        val periodIdx = matchPeriodIndex(cleaned) ?: return null
        return SlotMeta(
            name = DefaultSeedData.ROMAN_PERIODS[periodIdx],
            type = SlotType.PERIOD,
            periodIndex = periodIdx
        )
    }

    private fun matchPeriodIndex(token: String): Int? {
        val upper = token.uppercase(Locale.ROOT)
            .replace('L', 'I') // OCR frequently reads capital I as lowercase l
            .replace('|', 'I')
            .replace('!', 'I')
            .replace("V111", "VIII")
            .replace("V11", "VII")
            .replace("V1", "VI")
            .replace("1V", "IV")

        return when (upper) {
            "I", "1", "1ST" -> 0
            "II", "2", "2ND" -> 1
            "III", "3", "3RD" -> 2
            "IV", "4", "4TH" -> 3
            "V", "5", "5TH" -> 4
            "VI", "6", "6TH" -> 5
            "VII", "7", "7TH" -> 6
            "VIII", "8", "8TH" -> 7
            else -> null
        }
    }

    // -------------------------------------------------------------------------
    // Fast Manual Bell-Timing Helpers (Shift All & Auto-Chain Durations)
    // -------------------------------------------------------------------------

    fun shiftAllSlots(slots: List<BellSlot>, deltaMinutes: Int): Result<List<BellSlot>> {
        if (slots.isEmpty()) return Result.failure(IllegalArgumentException("No slots to shift."))
        val shifted = slots.map { slot ->
            slot.copy(s = slot.s + deltaMinutes, e = slot.e + deltaMinutes)
        }
        if (shifted.any { it.s < 0 || it.e > 23 * 60 + 59 }) {
            return Result.failure(IllegalArgumentException("Shift moves a slot outside the 00:00–23:59 day range."))
        }
        return Result.success(shifted.sortedBy { it.s })
    }

    fun shiftToFirstStart(slots: List<BellSlot>, newFirstStartMinutes: Int): Result<List<BellSlot>> {
        val sorted = slots.sortedBy { it.s }
        if (sorted.isEmpty()) return Result.failure(IllegalArgumentException("No slots to shift."))
        val delta = newFirstStartMinutes - sorted.first().s
        return shiftAllSlots(sorted, delta)
    }

    /**
     * Updates a slot's start/end time. When [autoChain] is true, every subsequent slot ripples
     * smoothly from the updated slot's end time while keeping each slot's individual duration.
     */
    fun updateSlotTimes(
        slots: List<BellSlot>,
        index: Int,
        newStart: Int,
        newEnd: Int,
        autoChain: Boolean
    ): Result<List<BellSlot>> {
        if (index !in slots.indices) return Result.failure(IllegalArgumentException("Invalid slot index."))
        if (newEnd <= newStart) return Result.failure(IllegalArgumentException("End time must be after start time."))
        if (newStart < 0 || newEnd > 23 * 60 + 59) {
            return Result.failure(IllegalArgumentException("Time must be within 00:00–23:59."))
        }

        val updated = slots.toMutableList()
        updated[index] = updated[index].copy(s = newStart, e = newEnd)

        if (autoChain) {
            var cursor = newEnd
            for (i in (index + 1) until updated.size) {
                val dur = (updated[i].e - updated[i].s).coerceAtLeast(1)
                val nextEnd = cursor + dur
                if (nextEnd > 23 * 60 + 59) {
                    return Result.failure(IllegalArgumentException("Auto-chained schedule extends past midnight."))
                }
                updated[i] = updated[i].copy(s = cursor, e = nextEnd)
                cursor = nextEnd
            }
        }
        return Result.success(updated.sortedBy { it.s })
    }

    fun updateSlotDuration(
        slots: List<BellSlot>,
        index: Int,
        durationMinutes: Int,
        autoChain: Boolean
    ): Result<List<BellSlot>> {
        if (index !in slots.indices) return Result.failure(IllegalArgumentException("Invalid slot index."))
        if (durationMinutes !in 5..240) {
            return Result.failure(IllegalArgumentException("Duration must be between 5 and 240 minutes."))
        }
        val slot = slots[index]
        return updateSlotTimes(slots, index, slot.s, slot.s + durationMinutes, autoChain)
    }
}
