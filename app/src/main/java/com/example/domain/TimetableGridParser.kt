package com.example.domain

import java.util.Locale
import kotlin.math.abs

data class OcrBoxPiece(
    val text: String,
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int
) {
    val centerX: Double get() = (left + right) / 2.0
    val centerY: Double get() = (top + bottom) / 2.0
    val width: Int get() = (right - left).coerceAtLeast(1)
    val height: Int get() = (bottom - top).coerceAtLeast(1)
}

data class TimetableGridParseResult(
    val success: Boolean,
    val grid: Map<String, List<String>> = emptyMap(),
    val detectedClassCount: Int = 0,
    val detectedHeaderTitle: String? = null,
    val warnings: List<String> = emptyList(),
    val errorMessage: String? = null
)

/**
 * Pure Kotlin parser for printed school weekly timetable grids (MONDAY–SATURDAY x Periods I–VIII,
 * optionally with a vertical LUNCH / RECESS column between IV and V) and pasted timetable text.
 *
 * Handles both upright landscape photos and sideways +-90° / 180° rotated photos automatically
 * via 4-way canonical orientation scoring on 2D OCR bounding boxes.
 */
object TimetableGridParser {

    private val DAY_KEY_TO_NAMES = listOf(
        1 to listOf("MONDAY", "MON"),
        2 to listOf("TUESDAY", "TUES", "TUE"),
        3 to listOf("WEDNESDAY", "WEDNES", "WED"),
        4 to listOf("THURSDAY", "THURS", "THU"),
        5 to listOf("FRIDAY", "FRI"),
        6 to listOf("SATURDAY", "SATUR", "SAT")
    )

    private val ROMAN_HEADER_MAP = mapOf(
        "I" to 0, "1" to 0, "L" to 0, "|" to 0, "PI" to 0, "P1" to 0,
        "II" to 1, "2" to 1, "LL" to 1, "11" to 1, "PII" to 1, "P2" to 1,
        "III" to 2, "3" to 2, "LLL" to 2, "111" to 2, "PIII" to 2, "P3" to 2,
        "IV" to 3, "4" to 3, "1V" to 3, "LV" to 3, "PIV" to 3, "P4" to 3,
        "V" to 4, "5" to 4, "PV" to 4, "P5" to 4,
        "VI" to 5, "6" to 5, "V1" to 5, "VL" to 5, "PVI" to 5, "P6" to 5,
        "VII" to 6, "7" to 6, "V11" to 6, "VLL" to 6, "PVII" to 6, "P7" to 6,
        "VIII" to 7, "8" to 7, "V111" to 7, "VLLL" to 7, "PVIII" to 7, "P8" to 7
    )

    private val FOOTER_NOISE_REGEX = Regex(
        "\\b(PRINCIPAL|H\\.?M\\.?|TIME\\s*TABLE|I/C|INCHARGE|SIGNATURE|HEADMASTER|VICE\\s*PRINCIPAL|VIDYALAYA|SCHOOL|W\\.E\\.F)\\b",
        RegexOption.IGNORE_CASE
    )

    private val FREE_PLACEHOLDERS = setOf("-", "--", "—", "–", "FREE", "NIL", "NONE", "N/A", "OFF", "X")

    /**
     * Reconstructs the 6x8 weekly timetable from 2D ML Kit OCR bounding boxes.
     */
    fun parseOcrPieces(pieces: List<OcrBoxPiece>): TimetableGridParseResult {
        val cleaned = pieces
            .map { it.copy(text = it.text.trim()) }
            .filter { it.text.isNotEmpty() }

        if (cleaned.isEmpty()) {
            return TimetableGridParseResult(
                success = false,
                errorMessage = "No text was detected in the image. Try a clearer, well-lit photo."
            )
        }

        // Choose the best canonical upright orientation (0°, 90° CW, 180°, 270° CW)
        val upright = selectCanonicalOrientation(cleaned)

        // 1. Locate weekday row anchors (1..6 for Monday..Saturday)
        val rawDayAnchors = mutableMapOf<Int, OcrBoxPiece>()
        for (p in upright) {
            val dayNum = matchWeekdayToken(p.text)
            if (dayNum != null) {
                val existing = rawDayAnchors[dayNum]
                // Prefer the leftmost weekday label (in the DAY column)
                if (existing == null || p.centerX < existing.centerX) {
                    rawDayAnchors[dayNum] = p
                }
            }
        }

        if (rawDayAnchors.size < 2) {
            // Fallback: try plain text parsing on reconstructed lines
            val fallbackLines = reconstructHorizontalLines(upright)
            val textFallback = parsePastedText(fallbackLines.joinToString("\n"))
            if (textFallback.success) {
                return textFallback.copy(
                    warnings = textFallback.warnings + "Weekday column was partially obscured; parsed using line fallback — please verify cells."
                )
            }
            return TimetableGridParseResult(
                success = false,
                errorMessage = "Could not locate Monday–Saturday rows in the photo. Make sure the full timetable grid is visible."
            )
        }

        // Compute median DAY column right edge & linear interpolation for any missing day rows
        val dayAnchorXs = rawDayAnchors.values.map { it.centerX }.sorted()
        val dayColCenterX = dayAnchorXs[dayAnchorXs.size / 2]
        val dayColRightX = rawDayAnchors.values.map { it.right.toDouble() }.sorted().let { it[it.size / 2] }

        val rowCenters = interpolateRowCenters(rawDayAnchors)
        val rowStep = estimateStep(rowCenters.values.sorted(), fallback = 60.0)
        val firstDayTopY = rowCenters[1]!! - rowStep * 0.55
        val lastDayBottomY = rowCenters[6]!! + rowStep * 0.55

        // 2. Locate Period header row (I..VIII) above Monday
        val headerBandMinY = firstDayTopY - rowStep * 1.45
        val headerBandMaxY = rowCenters[1]!! - rowStep * 0.28

        val headerCandidates = upright.filter { p ->
            p.centerY in headerBandMinY..headerBandMaxY && p.centerX > dayColCenterX
        }

        val rawColAnchors = mutableMapOf<Int, Double>()
        val matchedHeaderBoxes = mutableListOf<OcrBoxPiece>()
        for (p in headerCandidates) {
            // Skip "DAY" or "LUNCH"
            val norm = p.text.uppercase(Locale.ROOT).trim()
            if (norm == "DAY" || norm == "DAYS" || isLunchWord(norm)) continue
            val colIdx = matchPeriodHeaderToken(norm)
            if (colIdx != null && !rawColAnchors.containsKey(colIdx)) {
                rawColAnchors[colIdx] = p.centerX
                matchedHeaderBoxes.add(p)
            }
        }

        // Detect optional LUNCH / RECESS vertical gap column
        val lunchPieces = upright.filter { p ->
            p.centerX > dayColRightX &&
                p.centerY >= headerBandMinY &&
                p.centerY <= lastDayBottomY &&
                isLunchMarker(p.text, upright)
        }
        val lunchCenterX: Double? = when {
            lunchPieces.isNotEmpty() -> lunchPieces.map { it.centerX }.sorted().let { it[it.size / 2] }
            rawColAnchors.containsKey(3) && rawColAnchors.containsKey(4) -> {
                val gap45 = rawColAnchors[4]!! - rawColAnchors[3]!!
                val typicalStep = estimatePeriodColumnStep(rawColAnchors)
                if (gap45 > typicalStep * 1.45) (rawColAnchors[3]!! + rawColAnchors[4]!!) / 2.0 else null
            }
            else -> null
        }

        val colCenters = interpolateColumnCenters(
            anchors = rawColAnchors,
            dayColRightX = dayColRightX,
            lunchCenterX = lunchCenterX,
            tableRightX = upright.filter { it.centerY in firstDayTopY..lastDayBottomY }.maxOfOrNull { it.right.toDouble() }
                ?: (dayColRightX + 800.0)
        )
        val colStep = estimatePeriodColumnStep(colCenters)

        // 3. Detect optional header title above the Roman-numeral header row (e.g. "COMPUTER INSTRUCTOR")
        val headerRowTopY = matchedHeaderBoxes.minOfOrNull { it.top.toDouble() } ?: firstDayTopY
        val titlePieces = upright.filter { p ->
            p.bottom < headerRowTopY - 4.0 &&
                !FOOTER_NOISE_REGEX.containsMatchIn(p.text) &&
                p.text.length >= 3 &&
                matchWeekdayToken(p.text) == null &&
                matchPeriodHeaderToken(p.text.uppercase(Locale.ROOT)) == null
        }.sortedWith(compareBy<OcrBoxPiece> { it.centerY }.thenBy { it.centerX })

        val detectedTitle = titlePieces
            .map { it.text }
            .joinToString(" ")
            .trim()
            .takeIf { it.length in 3..45 }

        // 4. Assign all interior content pieces to their (day, period) cell
        val usedAnchorBoxes = rawDayAnchors.values.toSet()
        val cellBuckets = Array(6) { Array(8) { mutableListOf<OcrBoxPiece>() } }

        for (p in upright) {
            if (p in usedAnchorBoxes) continue
            if (p.centerY < firstDayTopY || p.centerY > lastDayBottomY) continue
            if (p.centerX <= dayColRightX) continue
            if (FOOTER_NOISE_REGEX.containsMatchIn(p.text)) continue
            if (isLunchWord(p.text.uppercase(Locale.ROOT))) continue

            // Ignore single vertical letters inside the LUNCH column (L, U, N, C, H)
            if (lunchCenterX != null) {
                val distToLunch = abs(p.centerX - lunchCenterX)
                val nearestColDist = colCenters.values.minOf { abs(p.centerX - it) }
                if (distToLunch < nearestColDist && distToLunch < colStep * 0.55) {
                    val up = p.text.uppercase(Locale.ROOT).trim()
                    if (up in setOf("L", "U", "N", "C", "H", "LU", "NC", "CH", "LUNCH", "RECESS", "BREAK")) {
                        continue
                    }
                }
            }

            // Find nearest day row (1..6)
            val bestDay = rowCenters.entries.minByOrNull { abs(p.centerY - it.value) } ?: continue
            if (abs(p.centerY - bestDay.value) > rowStep * 0.62) continue

            // Find nearest period column (0..7)
            val bestCol = colCenters.entries.minByOrNull { abs(p.centerX - it.value) } ?: continue
            if (abs(p.centerX - bestCol.value) > colStep * 0.68) continue

            cellBuckets[bestDay.key - 1][bestCol.key].add(p)
        }

        // 5. Merge stacked lines inside each cell (top-to-bottom, then left-to-right)
        val warnings = mutableListOf<String>()
        if (rawDayAnchors.size < 6) {
            warnings.add("Only ${rawDayAnchors.size}/6 weekday labels were clearly read; missing rows were estimated.")
        }
        if (rawColAnchors.size < 6) {
            warnings.add("Some Roman numeral column headers (I–VIII) were estimated — check column alignment below.")
        }

        val grid = linkedMapOf<String, List<String>>()
        var classCount = 0
        for (dayIdx in 0 until 6) {
            val rowValues = MutableList(8) { colIdx ->
                val bucket = cellBuckets[dayIdx][colIdx]
                if (bucket.isEmpty()) {
                    ""
                } else {
                    val merged = formatCellPieces(bucket)
                    if (merged.isNotEmpty()) classCount++
                    merged
                }
            }
            grid[(dayIdx + 1).toString()] = rowValues
        }

        if (classCount == 0) {
            return TimetableGridParseResult(
                success = false,
                errorMessage = "Found the table frame, but no class entries were readable. Try a sharper photo or Paste text."
            )
        }

        return TimetableGridParseResult(
            success = true,
            grid = grid,
            detectedClassCount = classCount,
            detectedHeaderTitle = detectedTitle,
            warnings = warnings
        )
    }

    /**
     * Parses pasted timetable text (tab-separated, pipe-separated, comma-separated, or
     * weekday-prefixed lines like "Mon: -, COMPUTER 5A, ART 2B, ...").
     */
    fun parsePastedText(rawText: String): TimetableGridParseResult {
        val lines = rawText.lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        if (lines.isEmpty()) {
            return TimetableGridParseResult(
                success = false,
                errorMessage = "Paste your weekly timetable text first."
            )
        }

        val grid = linkedMapOf<String, MutableList<String>>().apply {
            for (d in 1..6) put(d.toString(), MutableList(8) { "" })
        }

        var lunchColIdx: Int? = null
        var daysMatched = 0
        var classCount = 0

        for (line in lines) {
            val cells = splitPastedRow(line)
            if (cells.isEmpty()) continue

            // Check if this is a header row containing Roman numerals + optional LUNCH
            val upperCells = cells.map { it.uppercase(Locale.ROOT).trim() }
            val romanHits = upperCells.count { matchPeriodHeaderToken(it) != null }
            if (romanHits >= 4) {
                val lunchIdx = upperCells.indexOfFirst { isLunchWord(it) }
                if (lunchIdx >= 1) lunchColIdx = lunchIdx
                continue
            }

            // Detect weekday in first column (or prefixed with "Monday:")
            val firstToken = cells.first()
            val colonSplit = if (firstToken.contains(":") && cells.size == 1) {
                val left = firstToken.substringBefore(":").trim()
                val right = firstToken.substringAfter(":").trim()
                val day = matchWeekdayToken(left)
                if (day != null) {
                    val rest = splitPastedRow(right)
                    day to rest
                } else null
            } else {
                val cleanFirst = firstToken.trimEnd(':', '-', '|').trim()
                val day = matchWeekdayToken(cleanFirst)
                if (day != null) day to cells.drop(1) else null
            }

            if (colonSplit != null) {
                val (dayNum, rawValues) = colonSplit
                val filteredValues = rawValues.mapIndexedNotNull { idx, value ->
                    val rawColPos = idx + 1 // accounting for day column at index 0
                    val up = value.uppercase(Locale.ROOT).trim()
                    if (lunchColIdx != null && rawColPos == lunchColIdx) {
                        null
                    } else if (isLunchWord(up)) {
                        null
                    } else {
                        value
                    }
                }
                val targetRow = grid[dayNum.toString()]!!
                for (pIdx in 0 until 8) {
                    val normalized = normalizeCellText(filteredValues.getOrNull(pIdx).orEmpty())
                    targetRow[pIdx] = normalized
                    if (normalized.isNotEmpty()) classCount++
                }
                daysMatched++
            }
        }

        if (daysMatched == 0 || classCount == 0) {
            return TimetableGridParseResult(
                success = false,
                errorMessage = "Could not find Monday–Saturday timetable rows. Format example:\nMon: -, COMPUTER 5A, ART 2B, COMPUTER 3A, -, COMPUTER 4A, ART 1B, LIBRARY 5A"
            )
        }

        val warnings = mutableListOf<String>()
        if (daysMatched < 6) {
            warnings.add("Matched $daysMatched of 6 weekdays — review or edit remaining days below.")
        }

        return TimetableGridParseResult(
            success = true,
            grid = grid.mapValues { it.value.toList() },
            detectedClassCount = classCount,
            warnings = warnings
        )
    }

    private fun selectCanonicalOrientation(pieces: List<OcrBoxPiece>): List<OcrBoxPiece> {
        val candidates = listOf(
            pieces,
            rotatePieces90Cw(pieces),
            rotatePieces180(pieces),
            rotatePieces270Cw(pieces)
        )
        return candidates.maxByOrNull { scoreOrientation(it) } ?: pieces
    }

    private fun rotatePieces90Cw(pieces: List<OcrBoxPiece>): List<OcrBoxPiece> {
        val maxY = pieces.maxOf { it.bottom }
        return pieces.map { p ->
            OcrBoxPiece(
                text = p.text,
                left = maxY - p.bottom,
                top = p.left,
                right = maxY - p.top,
                bottom = p.right
            )
        }
    }

    private fun rotatePieces180(pieces: List<OcrBoxPiece>): List<OcrBoxPiece> {
        val maxX = pieces.maxOf { it.right }
        val maxY = pieces.maxOf { it.bottom }
        return pieces.map { p ->
            OcrBoxPiece(
                text = p.text,
                left = maxX - p.right,
                top = maxY - p.bottom,
                right = maxX - p.left,
                bottom = maxY - p.top
            )
        }
    }

    private fun rotatePieces270Cw(pieces: List<OcrBoxPiece>): List<OcrBoxPiece> {
        val maxX = pieces.maxOf { it.right }
        return pieces.map { p ->
            OcrBoxPiece(
                text = p.text,
                left = p.top,
                top = maxX - p.right,
                right = p.bottom,
                bottom = maxX - p.left
            )
        }
    }

    private fun scoreOrientation(pieces: List<OcrBoxPiece>): Double {
        val dayPairs = pieces.mapNotNull { p ->
            matchWeekdayToken(p.text)?.let { dayNum -> dayNum to p }
        }.groupBy { it.first }
            .mapValues { (_, list) -> list.minBy { it.second.centerX }.second }

        val periodPairs = pieces.mapNotNull { p ->
            val norm = p.text.uppercase(Locale.ROOT).trim()
            matchPeriodHeaderToken(norm)?.let { colIdx -> colIdx to p }
        }

        var score = 0.0
        if (dayPairs.size >= 2) {
            val orderedDays = dayPairs.entries.sortedBy { it.key }
            val xs = orderedDays.map { it.value.centerX }
            val ys = orderedDays.map { it.value.centerY }
            val xSpread = (xs.maxOrNull() ?: 0.0) - (xs.minOrNull() ?: 0.0)
            val ySpread = (ys.maxOrNull() ?: 0.0) - (ys.minOrNull() ?: 0.0)

            // Days should be stacked vertically (ySpread > xSpread)
            if (ySpread > xSpread) score += 10.0 else score -= 10.0

            // Days should increase monotonically top -> bottom (Mon < Tue < ... < Sat)
            var increasing = 0
            for (i in 0 until orderedDays.lastIndex) {
                if (orderedDays[i + 1].value.centerY > orderedDays[i].value.centerY) increasing++
            }
            score += increasing * 4.0

            val avgDayX = xs.average()
            val avgDayY = ys.average()
            val avgAllX = pieces.map { it.centerX }.average()

            // Weekday column should sit on the left side of the table
            if (avgDayX < avgAllX) score += 8.0 else score -= 8.0

            // Period header numerals should sit above Monday and to the right of Day column
            val plausibleHeaders = periodPairs.filter { (_, p) ->
                p.centerX > avgDayX && p.centerY < avgDayY
            }
            if (plausibleHeaders.size >= 2) {
                val byIdx = plausibleHeaders.groupBy { it.first }
                    .mapValues { (_, list) -> list.minBy { it.second.centerY }.second }
                val orderedPeriods = byIdx.entries.sortedBy { it.key }
                val pxs = orderedPeriods.map { it.value.centerX }
                val pys = orderedPeriods.map { it.value.centerY }
                val pxSpread = (pxs.maxOrNull() ?: 0.0) - (pxs.minOrNull() ?: 0.0)
                val pySpread = (pys.maxOrNull() ?: 0.0) - (pys.minOrNull() ?: 0.0)
                if (pxSpread > pySpread) score += 8.0
                var pInc = 0
                for (i in 0 until orderedPeriods.lastIndex) {
                    if (orderedPeriods[i + 1].value.centerX > orderedPeriods[i].value.centerX) pInc++
                }
                score += pInc * 2.5
            }
        }
        return score
    }

    private fun interpolateRowCenters(anchors: Map<Int, OcrBoxPiece>): Map<Int, Double> {
        val sorted = anchors.entries.sortedBy { it.key }
        val result = anchors.mapValues { it.value.centerY }.toMutableMap()

        // Linear fit across available weekday indices (1..6) for rock-solid interpolation
        val meanK = sorted.map { it.key.toDouble() }.average()
        val meanY = sorted.map { it.value.centerY }.average()
        var num = 0.0
        var den = 0.0
        for ((k, p) in sorted) {
            val dk = k - meanK
            num += dk * (p.centerY - meanY)
            den += dk * dk
        }
        val slope = if (den > 1e-6) num / den else 60.0
        val intercept = meanY - slope * meanK

        for (dayNum in 1..6) {
            if (!result.containsKey(dayNum)) {
                result[dayNum] = intercept + slope * dayNum
            }
        }
        return result
    }

    private fun interpolateColumnCenters(
        anchors: Map<Int, Double>,
        dayColRightX: Double,
        lunchCenterX: Double?,
        tableRightX: Double
    ): Map<Int, Double> {
        val result = anchors.toMutableMap()

        // Estimate uniform step within morning block (0..3) and afternoon block (4..7)
        val morningAnchors = anchors.filterKeys { it in 0..3 }
        val afternoonAnchors = anchors.filterKeys { it in 4..7 }
        val step = estimatePeriodColumnStep(anchors).takeIf { it > 15.0 }
            ?: ((tableRightX - dayColRightX) / if (lunchCenterX != null) 9.0 else 8.0).coerceAtLeast(30.0)

        // Fill morning columns (0..3)
        if (morningAnchors.isNotEmpty()) {
            val (refIdx, refX) = morningAnchors.entries.sortedBy { it.key }.first()
            for (c in 0..3) {
                if (!result.containsKey(c)) {
                    result[c] = refX + (c - refIdx) * step
                }
            }
        } else {
            val startX = dayColRightX + step * 0.55
            for (c in 0..3) result[c] = startX + c * step
        }

        // Fill afternoon columns (4..7), accounting for LUNCH column gap if present
        if (afternoonAnchors.isNotEmpty()) {
            val (refIdx, refX) = afternoonAnchors.entries.sortedBy { it.key }.first()
            for (c in 4..7) {
                if (!result.containsKey(c)) {
                    result[c] = refX + (c - refIdx) * step
                }
            }
        } else {
            val p4X = result[3]!!
            val p5Start = if (lunchCenterX != null && lunchCenterX > p4X) {
                lunchCenterX + (lunchCenterX - p4X).coerceIn(step * 0.6, step * 1.4)
            } else {
                p4X + step * 1.7
            }
            for (c in 4..7) {
                result[c] = p5Start + (c - 4) * step
            }
        }

        return result
    }

    private fun estimatePeriodColumnStep(anchors: Map<Int, Double>): Double {
        val diffs = mutableListOf<Double>()
        // Only adjacent columns within the same half (0-1, 1-2, 2-3, 4-5, 5-6, 6-7) to exclude LUNCH gap
        val pairs = listOf(0 to 1, 1 to 2, 2 to 3, 4 to 5, 5 to 6, 6 to 7)
        for ((a, b) in pairs) {
            val xa = anchors[a]
            val xb = anchors[b]
            if (xa != null && xb != null && xb > xa) {
                diffs.add(xb - xa)
            }
        }
        if (diffs.isEmpty()) {
            val sorted = anchors.entries.sortedBy { it.key }
            for (i in 0 until sorted.lastIndex) {
                val kDiff = sorted[i + 1].key - sorted[i].key
                val xDiff = sorted[i + 1].value - sorted[i].value
                if (kDiff > 0 && xDiff > 0) diffs.add(xDiff / kDiff)
            }
        }
        if (diffs.isEmpty()) return 80.0
        diffs.sort()
        return diffs[diffs.size / 2]
    }

    private fun estimateStep(sortedValues: List<Double>, fallback: Double): Double {
        if (sortedValues.size < 2) return fallback
        val diffs = (0 until sortedValues.lastIndex).mapNotNull { i ->
            (sortedValues[i + 1] - sortedValues[i]).takeIf { it > 5.0 }
        }.sorted()
        return if (diffs.isEmpty()) fallback else diffs[diffs.size / 2]
    }

    private fun formatCellPieces(bucket: List<OcrBoxPiece>): String {
        // Cluster into horizontal sub-lines by centerY, sort lines top->bottom and pieces left->right
        val avgH = bucket.map { it.height }.average().coerceAtLeast(10.0)
        val sortedByY = bucket.sortedBy { it.centerY }
        val lines = mutableListOf<MutableList<OcrBoxPiece>>()
        for (p in sortedByY) {
            val lastLine = lines.lastOrNull()
            if (lastLine != null && abs(p.centerY - lastLine.map { it.centerY }.average()) < avgH * 0.55) {
                lastLine.add(p)
            } else {
                lines.add(mutableListOf(p))
            }
        }
        val joined = lines.joinToString(" ") { line ->
            line.sortedBy { it.centerX }.joinToString(" ") { it.text }
        }
        return normalizeCellText(joined)
    }

    private fun normalizeCellText(raw: String): String {
        val cleaned = raw
            .replace("|", " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .trim(',', ';', '.', ':', '-', '—', '–')
            .trim()
        if (cleaned.isEmpty()) return ""
        val upper = cleaned.uppercase(Locale.ROOT)
        if (upper in FREE_PLACEHOLDERS || isLunchWord(upper)) return ""
        return upper
    }

    private fun splitPastedRow(line: String): List<String> {
        return when {
            line.contains('\t') -> line.split('\t').map { it.trim() }
            line.contains('|') -> line.trim('|').split('|').map { it.trim() }
            line.contains(',') -> line.split(',').map { it.trim() }
            else -> line.split(Regex("\\s{2,}")).map { it.trim() }
        }
    }

    private fun matchWeekdayToken(raw: String): Int? {
        val token = raw.uppercase(Locale.ROOT)
            .replace(Regex("[^A-Z]"), "")
        if (token.length < 3) return null
        for ((dayNum, aliases) in DAY_KEY_TO_NAMES) {
            if (aliases.any { alias -> token == alias || (token.length >= 4 && alias.startsWith(token)) || token.startsWith(alias) }) {
                return dayNum
            }
        }
        return null
    }

    private fun matchPeriodHeaderToken(rawUpper: String): Int? {
        val cleaned = rawUpper
            .removePrefix("PERIOD")
            .removePrefix("PER")
            .replace(Regex("[^A-Z0-9|]"), "")
            .trim()
        if (cleaned.isEmpty()) return null
        return ROMAN_HEADER_MAP[cleaned]
    }

    private fun isLunchWord(upper: String): Boolean {
        val alpha = upper.replace(Regex("[^A-Z]"), "")
        return alpha == "LUNCH" || alpha == "RECESS" || alpha == "BREAK" || alpha == "INTERVAL"
    }

    private fun isLunchMarker(raw: String, allPieces: List<OcrBoxPiece>): Boolean {
        val up = raw.uppercase(Locale.ROOT).trim()
        if (isLunchWord(up)) return true
        // Vertical stacked L / U / N / C / H letters
        if (up == "L" || up == "U" || up == "N" || up == "C" || up == "H") {
            val sameColSingleLetters = allPieces.count { other ->
                other.text.trim().length == 1 &&
                    other.text.uppercase(Locale.ROOT).trim() in setOf("L", "U", "N", "C", "H")
            }
            return sameColSingleLetters >= 3
        }
        return false
    }

    private fun reconstructHorizontalLines(pieces: List<OcrBoxPiece>): List<String> {
        val avgH = pieces.map { it.height }.average().coerceAtLeast(12.0)
        val sorted = pieces.sortedBy { it.centerY }
        val rows = mutableListOf<MutableList<OcrBoxPiece>>()
        for (p in sorted) {
            val last = rows.lastOrNull()
            if (last != null && abs(p.centerY - last.map { it.centerY }.average()) < avgH * 0.65) {
                last.add(p)
            } else {
                rows.add(mutableListOf(p))
            }
        }
        return rows.map { row ->
            row.sortedBy { it.centerX }.joinToString("\t") { it.text }
        }
    }
}
