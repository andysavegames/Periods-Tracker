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
    val bottom: Int,
    val right: Int = left + (text.length * 8).coerceAtLeast(10)
) {
    val centerX: Float get() = (left + right) / 2f
    val centerY: Float get() = (top + bottom) / 2f
    val width: Int get() = (right - left).coerceAtLeast(1)
    val height: Int get() = (bottom - top).coerceAtLeast(1)
}

data class BellNoticeParseResult(
    val success: Boolean,
    val slots: List<BellSlot> = emptyList(),
    val suggestedPresetName: String = "",
    val warnings: List<String> = emptyList(),
    val errorMessage: String? = null,
    val rawOcrLines: List<String> = emptyList()
)

/**
 * Pure Kotlin parser for school bell timing notices (from offline ML Kit OCR or pasted text)
 * plus fast schedule shift & auto-chain duration math helpers.
 *
 * Supports all common Indian school notice formats:
 * - "Period 1", "Period I", "1st Period", "I Period", "First Period", "P-1", "1." / "I"
 * - Serial number columns ("1. Period I", "2  1st Period")
 * - Left-side OR right-side labels ("08:00 - 08:40  Period 1")
 * - Multiple breaks (Food Break / Short Break + Recess / Lunch / Launch Break)
 * - Two-column side-by-side notices and rotated photos
 */
object BellNoticeParser {

    // Matches times like 09:40 AM, 10:00AM, 08;00, 08.40, 08,40, 13:20.
    // Guards strictly against matching serial numbers like "1. 08:00" as "1:08"!
    private val TIME_TOKEN_REGEX = Regex(
        """(?<!\d)(\d{1,2})(?:\s*[:;]\s*|[.,])(\d{2})(?!\s*[:;])(?:\s*([AaPp]\.?[Mm]\.?))?(?!\s*min\b)""",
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

    private val EXPLICIT_SLOT_GUARD_REGEX = Regex(
        """\b(?:period|per\.?|recess|lunch|launch|food\s*break|short\s*break|1st|2nd|3rd|4th|5th|6th|7th|8th)\b""",
        RegexOption.IGNORE_CASE
    )

    private val HEADER_NOISE_REGEX = Regex(
        """\b(?:s\.?\s*no\.?|sr\.?\s*no\.?|sl\.?\s*no\.?|serial|timings?|time|from|to|duration|particulars|activity|event|bell|schedule|slot|session|details|hrs?|mins?)\b""",
        RegexOption.IGNORE_CASE
    )

    private val PERIOD_AFTER_WORD_REGEX = Regex(
        """\b(?:period|per\.?|p\.?)\s*(?:no\.?\s*)?[-:#.]?\s*([A-Za-z0-9|!]+)\b""",
        RegexOption.IGNORE_CASE
    )

    private val PERIOD_BEFORE_WORD_REGEX = Regex(
        """\b([A-Za-z0-9|!]+)\s*[-:.]?\s*(?:period|per\.?)\b""",
        RegexOption.IGNORE_CASE
    )

    private val DURATION_NOISE_REGEX = Regex(
        """\(?\s*\d{1,3}\s*(?:mins?|minutes?|m)\s*\)?""",
        RegexOption.IGNORE_CASE
    )

    /**
     * Reconstructs horizontal table rows from OCR bounding boxes (with automatic orientation
     * detection and overlap-guarded row clustering) and parses bell slots.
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

        val upright = selectCanonicalOrientation(cleaned)
        val reconstructedLines = clusterIntoHorizontalLines(upright)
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

    private fun selectCanonicalOrientation(pieces: List<OcrTextPiece>): List<OcrTextPiece> {
        val baseScore = scoreOrientation(pieces)
        val candidates = listOf(
            pieces to baseScore + 0.5, // slight bias toward upright 0° on ties
            rotate90Cw(pieces).let { it to scoreOrientation(it) },
            rotate180(pieces).let { it to scoreOrientation(it) },
            rotate270Cw(pieces).let { it to scoreOrientation(it) }
        )
        return candidates.maxByOrNull { it.second }?.first ?: pieces
    }

    private fun rotate90Cw(pieces: List<OcrTextPiece>): List<OcrTextPiece> {
        val maxY = pieces.maxOf { it.bottom }
        return pieces.map { p ->
            OcrTextPiece(
                text = p.text,
                left = maxY - p.bottom,
                top = p.left,
                bottom = p.right,
                right = maxY - p.top
            )
        }
    }

    private fun rotate180(pieces: List<OcrTextPiece>): List<OcrTextPiece> {
        val maxX = pieces.maxOf { it.right }
        val maxY = pieces.maxOf { it.bottom }
        return pieces.map { p ->
            OcrTextPiece(
                text = p.text,
                left = maxX - p.right,
                top = maxY - p.bottom,
                bottom = maxY - p.top,
                right = maxX - p.left
            )
        }
    }

    private fun rotate270Cw(pieces: List<OcrTextPiece>): List<OcrTextPiece> {
        val maxX = pieces.maxOf { it.right }
        return pieces.map { p ->
            OcrTextPiece(
                text = p.text,
                left = p.top,
                top = maxX - p.right,
                bottom = maxX - p.left,
                right = p.bottom
            )
        }
    }

    private fun scoreOrientation(pieces: List<OcrTextPiece>): Double {
        val lines = clusterIntoHorizontalLines(pieces)
        var score = 0.0
        var prevPeriodIdx = -1
        for (line in lines) {
            val times = TIME_TOKEN_REGEX.findAll(line).toList()
            if (times.size >= 2) {
                score += 6.0
                val prefix = line.substring(0, times.first().range.first).trim()
                val suffix = line.substring(times.last().range.last + 1).trim()
                val meta = classifySlotLabel(prefix) ?: classifySlotLabel(suffix)
                if (meta != null) {
                    score += 5.0
                    val pIdx = meta.periodIndex
                    if (pIdx != null) {
                        if (pIdx > prevPeriodIdx) score += 3.0
                        prevPeriodIdx = pIdx
                    }
                }
            }
        }
        // Favor orientations where multi-character text boxes are wider than they are tall
        val horizontalPieces = pieces.count { it.text.length >= 3 && it.width >= it.height }
        val verticalPieces = pieces.count { it.text.length >= 3 && it.height > it.width * 1.4 }
        score += (horizontalPieces - verticalPieces) * 0.4
        return score
    }

    /**
     * Clusters OCR boxes into horizontal lines using vertical overlap + horizontal-overlap guards
     * so stacked column headers ("S.NO", "PERIOD", "ASSEMBLY") never merge into Period 1.
     */
    private fun clusterIntoHorizontalLines(pieces: List<OcrTextPiece>): List<String> {
        val heights = pieces.map { it.height }.sorted()
        val medianHeight = heights[heights.size / 2].toFloat().coerceAtLeast(10f)

        val sortedByY = pieces.sortedWith(compareBy<OcrTextPiece> { it.centerY }.thenBy { it.left })
        val rowClusters = mutableListOf<MutableList<OcrTextPiece>>()

        for (piece in sortedByY) {
            var bestCluster: MutableList<OcrTextPiece>? = null
            var bestDist = Float.MAX_VALUE

            for (cluster in rowClusters) {
                val clusterAvgY = cluster.map { it.centerY }.average().toFloat()
                val clusterTop = cluster.minOf { it.top }
                val clusterBottom = cluster.maxOf { it.bottom }
                val clusterHeight = (clusterBottom - clusterTop).coerceAtLeast(1)

                val yOverlap = (minOf(piece.bottom, clusterBottom) - maxOf(piece.top, clusterTop)).toFloat()
                val minH = minOf(piece.height, clusterHeight).coerceAtLeast(1).toFloat()
                val yOverlapRatio = yOverlap / minH

                // Check if this piece sits directly below/above an existing piece in the SAME column
                val sharesColumnHorizontally = cluster.any { other ->
                    val xOverlap = minOf(piece.right, other.right) - maxOf(piece.left, other.left)
                    val minW = minOf(piece.width, other.width).coerceAtLeast(1)
                    xOverlap > minW * 0.35f
                }

                val centerDist = abs(piece.centerY - clusterAvgY)
                val canJoin = if (sharesColumnHorizontally) {
                    // Same column: only merge if boxes virtually coincide on the same text line
                    yOverlapRatio >= 0.65f && centerDist <= medianHeight * 0.30f
                } else {
                    // Different columns on the same row: allow overlap OR tight baseline match
                    yOverlapRatio >= 0.25f || centerDist <= medianHeight * 0.56f
                }

                if (canJoin && centerDist < bestDist) {
                    bestDist = centerDist
                    bestCluster = cluster
                }
            }

            if (bestCluster != null) {
                bestCluster.add(piece)
            } else {
                rowClusters.add(mutableListOf(piece))
            }
        }

        return rowClusters
            .sortedBy { cluster -> cluster.map { it.centerY }.average() }
            .map { cluster ->
                cluster.sortedBy { it.left }.joinToString(" ") { it.text }
            }
    }

    private data class ParsedTimeToken(
        val hour: Int,
        val minute: Int,
        val explicitMeridiem: String?, // "AM", "PM", or null
        val startIndex: Int,
        val endIndex: Int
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

    private data class UnclassifiedTimedRow(
        val startMin: Int,
        val endMin: Int,
        val rawLine: String
    )

    internal fun parseLines(lines: List<String>): BellNoticeParseResult {
        var detectedWefDate: String? = null
        val slots = mutableListOf<BellSlot>()
        val warnings = mutableListOf<String>()
        val unclassifiedRows = mutableListOf<UnclassifiedTimedRow>()
        var lastEndMinutes: Int? = null

        val expandedSegments = mutableListOf<String>()
        for (rawLine in lines) {
            val normalized = rawLine
                .replace('\t', ' ')
                .replace("|", " ")
                .replace(Regex("\\s+"), " ")
                .trim()
            if (normalized.isEmpty()) continue

            if (detectedWefDate == null) {
                val wefMatch = WEF_REGEX.find(normalized)
                if (wefMatch != null) {
                    detectedWefDate = wefMatch.groupValues[1]
                        .trim()
                        .replace(Regex("\\s+"), " ")
                }
            }

            // Support two-column bell notices where 2 slots share one horizontal line (4+ time tokens)
            val matches = TIME_TOKEN_REGEX.findAll(normalized).toList()
            if (matches.size >= 4) {
                val splitAt = matches[1].range.last + 1
                val leftPart = normalized.substring(0, splitAt).trim()
                val rightPart = normalized.substring(splitAt).trim()
                if (leftPart.isNotEmpty()) expandedSegments.add(leftPart)
                if (rightPart.isNotEmpty()) expandedSegments.add(rightPart)
            } else {
                expandedSegments.add(normalized)
            }
        }

        for (segment in expandedSegments) {
            val lower = segment.lowercase(Locale.ROOT)
            val hasExplicitSlot = EXPLICIT_SLOT_GUARD_REGEX.containsMatchIn(segment)
            if (IGNORE_KEYWORDS.any { lower.contains(it) } && !hasExplicitSlot) continue

            val timeMatches = TIME_TOKEN_REGEX.findAll(segment).toList()
            if (timeMatches.size < 2) continue

            val parsedTimes = timeMatches.mapNotNull { m ->
                val h = m.groupValues[1].toIntOrNull() ?: return@mapNotNull null
                val min = m.groupValues[2].toIntOrNull() ?: return@mapNotNull null
                val mer = m.groupValues[3]
                    .replace(".", "")
                    .uppercase(Locale.ROOT)
                    .takeIf { it == "AM" || it == "PM" }
                ParsedTimeToken(h, min, mer, m.range.first, m.range.last + 1)
            }
            if (parsedTimes.size < 2) continue

            val startMin = parsedTimes[0].resolveMinutes(lastEndMinutes) ?: continue
            var endMin = parsedTimes[1].resolveMinutes(startMin) ?: continue
            if (endMin <= startMin && parsedTimes[1].explicitMeridiem == null && endMin + 12 * 60 < 24 * 60) {
                endMin += 12 * 60
            }
            if (endMin <= startMin) {
                warnings.add("Skipped \"$segment\" because end time wasn't after start time.")
                continue
            }

            val labelPrefix = segment.substring(0, parsedTimes.first().startIndex)
                .trim()
                .trimEnd(':', '-', '–', '—', '|')
                .trim()
            val labelSuffix = segment.substring(parsedTimes[1].endIndex)
                .let { DURATION_NOISE_REGEX.replace(it, " ") }
                .trim()
                .trimStart(':', '-', '–', '—', '|')
                .trim()

            val meta = classifySlotLabel(labelPrefix) ?: classifySlotLabel(labelSuffix)
            if (meta == null) {
                unclassifiedRows.add(UnclassifiedTimedRow(startMin, endMin, segment))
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

        // Smart Period 1 & missing-period recovery from unclassified timed rows (e.g. blurred/header-merged label)
        recoverMissingPeriods(slots, unclassifiedRows, warnings)

        val sorted = slots.sortedBy { it.s }
        if (sorted.size < 4) {
            return BellNoticeParseResult(
                success = false,
                slots = sorted,
                errorMessage = "Only found ${sorted.size} bell slot(s). Make sure the photo or text clearly shows period names and start/end times.",
                rawOcrLines = lines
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
            warnings = warnings,
            rawOcrLines = lines
        )
    }

    /**
     * Recovers Period I (or any missing period slot) when an OCR row had valid start/end times
     * sitting chronologically right in the expected slot position, but its label was blurred or
     * stripped by table borders.
     */
    private fun recoverMissingPeriods(
        slots: MutableList<BellSlot>,
        unclassifiedRows: List<UnclassifiedTimedRow>,
        warnings: MutableList<String>
    ) {
        if (unclassifiedRows.isEmpty()) return
        val used = mutableSetOf<UnclassifiedTimedRow>()

        // 1) Recover missing Period I sitting right before Period II
        val hasP1 = slots.any { it.k == 0 }
        val p2 = slots.firstOrNull { it.k == 1 }
        if (!hasP1 && p2 != null) {
            val candidate = unclassifiedRows
                .filter { row ->
                    val dur = row.endMin - row.startMin
                    dur in 20..65 &&
                        row.endMin <= p2.s + 2 &&
                        row.startMin >= p2.s - 75 &&
                        slots.none { existing -> row.startMin < existing.e && row.endMin > existing.s }
                }
                .maxByOrNull { it.endMin }
            if (candidate != null) {
                slots.add(
                    BellSlot(
                        n = DefaultSeedData.ROMAN_PERIODS[0],
                        t = SlotType.PERIOD,
                        k = 0,
                        s = candidate.startMin,
                        e = candidate.endMin
                    )
                )
                used.add(candidate)
                warnings.add("Recovered Period I from an unclear row label — please verify its timing below.")
            }
        }

        // 2) Recover any interior missing period k sitting neatly between (k-1) and (k+1)
        for (k in 1..6) {
            if (slots.any { it.k == k }) continue
            val prev = slots.firstOrNull { it.k == k - 1 } ?: continue
            val next = slots.firstOrNull { it.k == k + 1 } ?: continue
            val candidate = unclassifiedRows
                .filter { row ->
                    row !in used &&
                        (row.endMin - row.startMin) in 20..65 &&
                        row.startMin >= prev.e - 2 &&
                        row.endMin <= next.s + 2 &&
                        slots.none { existing -> row.startMin < existing.e && row.endMin > existing.s }
                }
                .minByOrNull { abs(it.startMin - prev.e) }
            if (candidate != null) {
                slots.add(
                    BellSlot(
                        n = DefaultSeedData.ROMAN_PERIODS[k],
                        t = SlotType.PERIOD,
                        k = k,
                        s = candidate.startMin,
                        e = candidate.endMin
                    )
                )
                used.add(candidate)
                warnings.add("Recovered Period ${DefaultSeedData.ROMAN_PERIODS[k]} from an unclear row label — please verify below.")
            }
        }
    }

    private fun classifySlotLabel(rawLabel: String): SlotMeta? {
        if (rawLabel.isBlank()) return null
        val lower = rawLabel.lowercase(Locale.ROOT)

        when {
            lower.contains("assembly") || lower.contains("prayer") ->
                return SlotMeta("Morning assembly", SlotType.ASSEMBLY, null)
            lower.contains("zero period") || Regex("""\b0(?:th)?\s*period\b""").containsMatchIn(lower) ->
                return SlotMeta("Zero period", SlotType.READING, null)
            lower.contains("reading") ->
                return SlotMeta("Reading time", SlotType.READING, null)
            lower.contains("food") || lower.contains("short break") || lower.contains("snack") ||
                lower.contains("tiffin") || lower.contains("fruit break") || lower.contains("tea break") ->
                return SlotMeta("Food break", SlotType.RECESS, null)
            lower.contains("recess") || lower.contains("lunch") || lower.contains("launch") ||
                lower.contains("break") || lower.contains("interval") || lower.contains("mid day") ->
                return SlotMeta("Recess / Lunch", SlotType.RECESS, null)
        }

        // 1. Explicit "Period X" or "X Period" (handles "Period 1", "1st Period", "2. Period I", "I Period", "P-1")
        PERIOD_AFTER_WORD_REGEX.find(rawLabel)?.let { match ->
            matchPeriodIndex(match.groupValues[1])?.let { idx ->
                return SlotMeta(DefaultSeedData.ROMAN_PERIODS[idx], SlotType.PERIOD, idx)
            }
        }
        PERIOD_BEFORE_WORD_REGEX.find(rawLabel)?.let { match ->
            matchPeriodIndex(match.groupValues[1])?.let { idx ->
                return SlotMeta(DefaultSeedData.ROMAN_PERIODS[idx], SlotType.PERIOD, idx)
            }
        }

        // 2. Strip table header noise words (if header bled into row) & duration noise, then inspect tokens
        val withoutNoise = DURATION_NOISE_REGEX.replace(rawLabel, " ")
            .let { HEADER_NOISE_REGEX.replace(it, " ") }
            .replace(Regex("[^A-Za-z0-9|!\\s]"), " ")
            .trim()
        if (withoutNoise.isEmpty()) return null

        val tokens = withoutNoise.split(Regex("\\s+")).filter { it.isNotBlank() }
        if (tokens.isEmpty()) return null

        // Single clean token: e.g. "I", "1", "1st", "First", "01"
        if (tokens.size == 1) {
            val idx = matchPeriodIndex(tokens.first()) ?: return null
            return SlotMeta(DefaultSeedData.ROMAN_PERIODS[idx], SlotType.PERIOD, idx)
        }

        // Multiple tokens (e.g. "S.No 2  I" or "1  1st" or "2  II"): prefer the RIGHTMOST valid period token
        // so a leading serial number column never overrides the actual period column!
        for (tok in tokens.asReversed()) {
            val idx = matchPeriodIndex(tok)
            if (idx != null) {
                return SlotMeta(DefaultSeedData.ROMAN_PERIODS[idx], SlotType.PERIOD, idx)
            }
        }

        return null
    }

    private fun matchPeriodIndex(token: String): Int? {
        val cleaned = token.trim().trimEnd('.', ':', '-', ')')
        if (cleaned.isEmpty()) return null
        val upper = cleaned.uppercase(Locale.ROOT)
        // Check English ordinal words before replacing 'L' -> 'I'
        when (upper) {
            "FIRST" -> return 0
            "SECOND" -> return 1
            "THIRD" -> return 2
            "FOURTH" -> return 3
            "FIFTH" -> return 4
            "SIXTH" -> return 5
            "SEVENTH" -> return 6
            "EIGHTH" -> return 7
        }

        val normalized = upper
            .removePrefix("P")
            .replace('L', 'I') // OCR frequently reads capital I as lowercase l
            .replace('|', 'I')
            .replace('!', 'I')
            .replace("V111", "VIII")
            .replace("V11", "VII")
            .replace("V1", "VI")
            .replace("1V", "IV")

        return when (normalized) {
            "I", "1", "01", "1ST", "IST" -> 0
            "II", "2", "02", "2ND", "IIND", "11" -> 1
            "III", "3", "03", "3RD", "IIIRD", "111" -> 2
            "IV", "4", "04", "4TH", "IVTH" -> 3
            "V", "5", "05", "5TH", "VTH" -> 4
            "VI", "6", "06", "6TH", "VITH" -> 5
            "VII", "7", "07", "7TH", "VIITH" -> 6
            "VIII", "8", "08", "8TH", "VIIITH" -> 7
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
