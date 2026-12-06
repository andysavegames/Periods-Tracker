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
    val errorMessage: String? = null,
    val rawOcrLines: List<String> = emptyList()
)

/**
 * Pure Kotlin parser for printed school weekly timetable grids (MONDAY–SATURDAY x Periods I–VIII),
 * supporting 0, 1, or 2+ break columns at any position (e.g., Food Break after Period II and
 * Lunch / Recess Break after Period IV) as well as pasted timetable text.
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
        "I" to 0, "1" to 0, "01" to 0, "1ST" to 0, "IST" to 0, "FIRST" to 0,
        "L" to 0, "|" to 0, "!" to 0, "PI" to 0, "P1" to 0,
        "II" to 1, "2" to 1, "02" to 1, "2ND" to 1, "IIND" to 1, "SECOND" to 1,
        "LL" to 1, "11" to 1, "PII" to 1, "P2" to 1,
        "III" to 2, "3" to 2, "03" to 2, "3RD" to 2, "IIIRD" to 2, "THIRD" to 2,
        "LLL" to 2, "111" to 2, "PIII" to 2, "P3" to 2,
        "IV" to 3, "4" to 3, "04" to 3, "4TH" to 3, "IVTH" to 3, "FOURTH" to 3,
        "1V" to 3, "LV" to 3, "PIV" to 3, "P4" to 3,
        "V" to 4, "5" to 4, "05" to 4, "5TH" to 4, "VTH" to 4, "FIFTH" to 4,
        "PV" to 4, "P5" to 4,
        "VI" to 5, "6" to 5, "06" to 5, "6TH" to 5, "VITH" to 5, "SIXTH" to 5,
        "V1" to 5, "VL" to 5, "PVI" to 5, "P6" to 5,
        "VII" to 6, "7" to 6, "07" to 6, "7TH" to 6, "VIITH" to 6, "SEVENTH" to 6,
        "V11" to 6, "VLL" to 6, "PVII" to 6, "P7" to 6,
        "VIII" to 7, "8" to 7, "08" to 7, "8TH" to 7, "VIIITH" to 7, "EIGHTH" to 7,
        "V111" to 7, "VLLL" to 7, "PVIII" to 7, "P8" to 7
    )

    private val FOOTER_NOISE_REGEX = Regex(
        "\\b(PRINCIPAL|H\\.?M\\.?|TIME\\s*TABLE|I/C|INCHARGE|SIGNATURE|HEADMASTER|VICE\\s*PRINCIPAL|VIDYALAYA|SCHOOL|W\\.E\\.F)\\b",
        RegexOption.IGNORE_CASE
    )

    private val TIME_RANGE_REGEX = Regex("""\d{1,2}\s*[:.;]\s*\d{2}""")

    private val FREE_PLACEHOLDERS = setOf("-", "--", "—", "–", "FREE", "NIL", "NONE", "N/A", "OFF", "X")

    private val EXACT_BREAK_ALPHA = setOf(
        "LUNCH", "LAUNCH", "RECESS", "BREAK", "INTERVAL", "BRK",
        "FOOD", "FOODBREAK", "FOODTIME", "LUNCHBREAK", "LAUNCHBREAK", "RECESSBREAK",
        "SHORTBREAK", "LONGBREAK", "SNACK", "SNACKS", "SNACKBREAK",
        "TIFFIN", "TIFFINBREAK", "TEABREAK", "FRUITBREAK", "WATERBREAK",
        "MILKBREAK", "MEALBREAK", "MIDDAY", "MIDDAYMEAL", "MDM", "RECES"
    )

    private val BREAK_KEYWORDS = listOf(
        "FOOD BREAK", "LUNCH BREAK", "LAUNCH BREAK", "RECESS BREAK",
        "SHORT BREAK", "LONG BREAK", "SNACK BREAK", "TIFFIN BREAK",
        "TEA BREAK", "FRUIT BREAK", "WATER BREAK", "MILK BREAK",
        "MEAL BREAK", "MID DAY", "LUNCH", "LAUNCH", "RECESS", "INTERVAL", "TIFFIN"
    )

    // Letters commonly printed vertically down a break column
    private val VERTICAL_BREAK_LETTERS = setOf(
        "L", "U", "N", "C", "H", "A", "R", "E", "S", "B", "K", "F", "O", "D", "T", "I"
    )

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
        val rawOcrLines = reconstructHorizontalLines(upright)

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
            val textFallback = parsePastedText(rawOcrLines.joinToString("\n"))
            if (textFallback.success) {
                return textFallback.copy(
                    warnings = textFallback.warnings + "Weekday column was partially obscured; parsed using line fallback — please verify cells.",
                    rawOcrLines = rawOcrLines
                )
            }
            return TimetableGridParseResult(
                success = false,
                errorMessage = "Could not locate Monday–Saturday rows in the photo. Make sure the full timetable grid is visible.",
                rawOcrLines = rawOcrLines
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

        // 2. Locate Period header row (I..VIII) above Monday — supports optional Time row between Header and Monday
        val headerBandMinY = firstDayTopY - rowStep * 2.8
        val headerBandMaxY = rowCenters[1]!! - rowStep * 0.25

        val headerCandidates = upright.filter { p ->
            p.centerY in headerBandMinY..headerBandMaxY && p.centerX > dayColCenterX
        }

        val (rawColAnchors, matchedHeaderBoxes) = extractPeriodHeaderAnchors(headerCandidates, rowStep)
        val tableRightX = upright
            .filter { it.centerY in firstDayTopY..lastDayBottomY }
            .maxOfOrNull { it.right.toDouble() }
            ?: (dayColRightX + 800.0)

        // 3. Detect ALL break columns (0, 1, or 2+: Food Break, Lunch/Launch Break, Recess, etc.)
        val breakZoneCenters = detectBreakZoneCenters(
            upright = upright,
            rawColAnchors = rawColAnchors,
            dayColRightX = dayColRightX,
            tableRightX = tableRightX,
            headerBandMinY = headerBandMinY,
            lastDayBottomY = lastDayBottomY
        )

        val colCenters = interpolateColumnCenters(
            anchors = rawColAnchors,
            dayColRightX = dayColRightX,
            breakZoneCenters = breakZoneCenters,
            tableRightX = tableRightX
        )
        val colStep = estimatePeriodColumnStep(colCenters, breakZoneCenters)

        // 4. Detect optional header title above the period header row (e.g. "COMPUTER INSTRUCTOR")
        val headerRowTopY = matchedHeaderBoxes.minOfOrNull { it.top.toDouble() } ?: firstDayTopY
        val titlePieces = upright.filter { p ->
            p.bottom < headerRowTopY - 4.0 &&
                !FOOTER_NOISE_REGEX.containsMatchIn(p.text) &&
                p.text.length >= 3 &&
                matchWeekdayToken(p.text) == null &&
                matchPeriodHeaderToken(p.text.uppercase(Locale.ROOT)) == null &&
                !isBreakWord(p.text.uppercase(Locale.ROOT))
        }.sortedWith(compareBy<OcrBoxPiece> { it.centerY }.thenBy { it.centerX })

        val detectedTitle = titlePieces
            .map { it.text }
            .joinToString(" ")
            .trim()
            .takeIf { it.length in 3..45 }

        // 5. Assign all interior content pieces to their (day, period) cell
        val usedAnchorBoxes = rawDayAnchors.values.toSet()
        val cellBuckets = Array(6) { Array(8) { mutableListOf<OcrBoxPiece>() } }

        for (p in upright) {
            if (p in usedAnchorBoxes) continue
            if (p.centerY < firstDayTopY || p.centerY > lastDayBottomY) continue
            if (p.centerX <= dayColRightX) continue
            if (FOOTER_NOISE_REGEX.containsMatchIn(p.text)) continue
            if (isBreakWord(p.text.uppercase(Locale.ROOT))) continue

            // Exclude any piece belonging to a detected break column (Food Break, Lunch, Recess, vertical letters, break timings)
            if (breakZoneCenters.isNotEmpty()) {
                val nearestBreakDist = breakZoneCenters.minOf { abs(p.centerX - it) }
                val nearestColDist = colCenters.values.minOf { abs(p.centerX - it) }
                if (nearestBreakDist < nearestColDist && nearestBreakDist < colStep * 0.54) {
                    continue
                }
            }

            // Find nearest day row (1..6)
            val bestDay = rowCenters.entries.minByOrNull { abs(p.centerY - it.value) } ?: continue
            if (abs(p.centerY - bestDay.value) > rowStep * 0.62) continue

            // Find nearest period column (0..7)
            val bestCol = colCenters.entries.minByOrNull { abs(p.centerX - it.value) } ?: continue
            if (abs(p.centerX - bestCol.value) > colStep * 0.66) continue

            cellBuckets[bestDay.key - 1][bestCol.key].add(p)
        }

        // 6. Merge stacked lines inside each cell (top-to-bottom, then left-to-right)
        val warnings = mutableListOf<String>()
        if (rawDayAnchors.size < 6) {
            warnings.add("Only ${rawDayAnchors.size}/6 weekday labels were clearly read; missing rows were estimated.")
        }
        if (rawColAnchors.size < 6) {
            warnings.add("Some period column headers (I–VIII) were estimated — check column alignment or use Shift ←/→ below.")
        }
        if (breakZoneCenters.size >= 2) {
            warnings.add("Detected ${breakZoneCenters.size} break columns and aligned Periods I–VIII around them.")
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
                errorMessage = "Found the table frame, but no class entries were readable. Try a sharper photo or Paste text.",
                rawOcrLines = rawOcrLines
            )
        }

        return TimetableGridParseResult(
            success = true,
            grid = grid,
            detectedClassCount = classCount,
            detectedHeaderTitle = detectedTitle,
            warnings = warnings,
            rawOcrLines = rawOcrLines
        )
    }

    /**
     * Parses pasted timetable text (tab-separated, pipe-separated, comma-separated, or
     * weekday-prefixed lines like "Mon: -, COMPUTER 5A, ART 2B, ...").
     * Skips any number of break columns (Food Break, Recess, Lunch, Launch, etc.).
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

        val breakColIndices = mutableSetOf<Int>()
        var daysMatched = 0
        var classCount = 0

        for (line in lines) {
            val cells = splitPastedRow(line)
            if (cells.isEmpty()) continue

            // Check if this is a header row containing period numerals + optional break columns
            val upperCells = cells.map { it.uppercase(Locale.ROOT).trim() }
            val romanHits = upperCells.count { matchPeriodHeaderToken(it) != null }
            if (romanHits >= 4) {
                upperCells.forEachIndexed { idx, cellText ->
                    if (idx >= 1 && isBreakWord(cellText)) {
                        breakColIndices.add(idx)
                    }
                }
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
                    if (rawColPos in breakColIndices || isBreakWord(up)) {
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
                errorMessage = "Could not find Monday–Saturday timetable rows. Format example:\nMon: -, COMPUTER 5A, ART 2B, COMPUTER 3A, -, COMPUTER 4A, ART 1B, LIBRARY 5A",
                rawOcrLines = lines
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
            warnings = warnings,
            rawOcrLines = lines
        )
    }

    /**
     * Groups header candidates into horizontal Y bands and picks the band with the strongest
     * monotonically left-to-right Period I..VIII sequence.
     */
    private fun extractPeriodHeaderAnchors(
        headerCandidates: List<OcrBoxPiece>,
        rowStep: Double
    ): Pair<Map<Int, Double>, List<OcrBoxPiece>> {
        val matched = headerCandidates.mapNotNull { p ->
            val norm = p.text.uppercase(Locale.ROOT).trim()
            if (norm == "DAY" || norm == "DAYS" || norm == "TIME" || norm == "TIMING" || isBreakWord(norm)) {
                null
            } else {
                matchPeriodHeaderToken(norm)?.let { colIdx -> colIdx to p }
            }
        }
        if (matched.isEmpty()) return emptyMap<Int, Double>() to emptyList()

        // Cluster matched header pieces into horizontal bands so a Time row or Title doesn't mix in
        val bandTol = (rowStep * 0.48).coerceAtLeast(22.0)
        val bands = mutableListOf<MutableList<Pair<Int, OcrBoxPiece>>>()
        for (pair in matched.sortedBy { it.second.centerY }) {
            val target = bands.firstOrNull { band ->
                val avgY = band.map { it.second.centerY }.average()
                abs(pair.second.centerY - avgY) <= bandTol
            }
            if (target != null) target.add(pair) else bands.add(mutableListOf(pair))
        }

        // Pick the band with the most distinct monotonically ordered period indices
        var bestMap = mapOf<Int, Double>()
        var bestBoxes = listOf<OcrBoxPiece>()
        var bestScore = -1.0

        for (band in bands) {
            val byX = band.sortedBy { it.second.centerX }
            val picked = linkedMapOf<Int, OcrBoxPiece>()
            var lastIdx = -1
            for ((idx, box) in byX) {
                if (idx > lastIdx && !picked.containsKey(idx)) {
                    picked[idx] = box
                    lastIdx = idx
                }
            }
            // Fallback: if strict monotonic left-to-right missed an item due to slight jitter, fill missing
            for ((idx, box) in byX) {
                if (!picked.containsKey(idx)) {
                    val leftOk = picked.filterKeys { it < idx }.values.all { it.centerX < box.centerX }
                    val rightOk = picked.filterKeys { it > idx }.values.all { it.centerX > box.centerX }
                    if (leftOk && rightOk) picked[idx] = box
                }
            }
            val score = picked.size * 10.0 + (band.map { it.second.centerY }.average() / 10000.0)
            if (score > bestScore) {
                bestScore = score
                bestMap = picked.mapValues { it.value.centerX }
                bestBoxes = picked.values.toList()
            }
        }

        return bestMap to bestBoxes
    }

    /**
     * Detects 0, 1, or 2+ break column X centers across the timetable using three complementary signals:
     * 1) Explicit break headers/cells (Food Break, Lunch, Launch, Recess, Short Break, Tiffin, Interval, etc.)
     * 2) Vertically stacked single-letter break columns (F/O/O/D, L/U/N/C/H, R/E/C/E/S/S, B/R/E/A/K)
     * 3) Anomalous wide gaps between ANY consecutive period headers (c, c+1)
     */
    private fun detectBreakZoneCenters(
        upright: List<OcrBoxPiece>,
        rawColAnchors: Map<Int, Double>,
        dayColRightX: Double,
        tableRightX: Double,
        headerBandMinY: Double,
        lastDayBottomY: Double
    ): List<Double> {
        val prelimStep = estimateBaseSingleStep(rawColAnchors, dayColRightX, tableRightX)
        val clusterTol = (prelimStep * 0.42).coerceAtLeast(24.0)

        // Collect all explicit break-word pieces inside header or grid area
        val candidateXs = mutableListOf<Double>()
        val inTable = upright.filter { p ->
            p.centerX > dayColRightX && p.centerY in headerBandMinY..lastDayBottomY
        }

        for (p in inTable) {
            if (isBreakWord(p.text.uppercase(Locale.ROOT))) {
                candidateXs.add(p.centerX)
            }
        }

        // Detect vertically stacked break-letter columns (e.g. F/O/O/D or L/U/N/C/H) clustered by X
        val singleLetterCandidates = inTable.filter { p ->
            val up = p.text.uppercase(Locale.ROOT).replace(Regex("[^A-Z]"), "")
            up.length in 1..2 && up.all { ch -> ch.toString() in VERTICAL_BREAK_LETTERS }
        }
        val letterXClusters = mutableListOf<MutableList<OcrBoxPiece>>()
        for (p in singleLetterCandidates.sortedBy { it.centerX }) {
            val cluster = letterXClusters.firstOrNull { c ->
                abs(p.centerX - c.map { it.centerX }.average()) <= clusterTol * 0.7
            }
            if (cluster != null) cluster.add(p) else letterXClusters.add(mutableListOf(p))
        }
        for (cluster in letterXClusters) {
            val distinctRows = cluster.map { (it.centerY / 20.0).toInt() }.distinct().size
            if (distinctRows >= 3) {
                val avgX = cluster.map { it.centerX }.average()
                // Make sure this vertical stack isn't sitting directly on a confirmed Period column header
                val nearConfirmedAnchor = rawColAnchors.values.any { abs(it - avgX) < prelimStep * 0.35 }
                if (!nearConfirmedAnchor) {
                    candidateXs.add(avgX)
                }
            }
        }

        // Detect anomalous wide inter-column gaps between ANY consecutive period headers (c, c+1)
        for (c in 0..6) {
            val xA = rawColAnchors[c]
            val xB = rawColAnchors[c + 1]
            if (xA != null && xB != null && xB > xA) {
                val gap = xB - xA
                if (gap > prelimStep * 1.42) {
                    candidateXs.add((xA + xB) / 2.0)
                }
            }
        }

        if (candidateXs.isEmpty()) return emptyList()

        // Merge nearby candidate X positions into distinct sorted break-zone centers
        val merged = mutableListOf<MutableList<Double>>()
        for (x in candidateXs.sorted()) {
            val existing = merged.firstOrNull { abs(x - it.average()) <= clusterTol }
            if (existing != null) existing.add(x) else merged.add(mutableListOf(x))
        }

        // Filter out any candidate that directly collides with a confirmed period anchor
        return merged.map { it.average() }
            .filter { bx -> rawColAnchors.values.none { abs(it - bx) < prelimStep * 0.30 } }
            .sorted()
    }

    /**
     * Estimates the width of a single non-break period column even when 1 or 2 break gaps exist.
     */
    private fun estimateBaseSingleStep(
        anchors: Map<Int, Double>,
        dayColRightX: Double,
        tableRightX: Double
    ): Double {
        val adjDiffs = mutableListOf<Double>()
        for (c in 0..6) {
            val xa = anchors[c]
            val xb = anchors[c + 1]
            if (xa != null && xb != null && xb > xa) {
                adjDiffs.add(xb - xa)
            }
        }
        if (adjDiffs.isNotEmpty()) {
            adjDiffs.sort()
            val minDiff = adjDiffs.first()
            // Non-break adjacent pairs cluster tightly near the minimum adjacent step
            val nonBreakDiffs = adjDiffs.filter { it <= minDiff * 1.32 }
            if (nonBreakDiffs.isNotEmpty()) {
                return nonBreakDiffs[nonBreakDiffs.size / 2]
            }
            return adjDiffs[adjDiffs.size / 2]
        }
        val sorted = anchors.entries.sortedBy { it.key }
        if (sorted.size >= 2) {
            val perCol = (0 until sorted.lastIndex).mapNotNull { i ->
                val dk = sorted[i + 1].key - sorted[i].key
                val dx = sorted[i + 1].value - sorted[i].value
                if (dk > 0 && dx > 0) dx / dk else null
            }.sorted()
            if (perCol.isNotEmpty()) return perCol.first()
        }
        return ((tableRightX - dayColRightX) / 9.0).coerceAtLeast(36.0)
    }

    /**
     * Interpolates any missing period columns (0..7) while cleanly jumping over ALL detected
     * break zones (Food Break, Lunch Break, Recess, etc.) at any position.
     */
    private fun interpolateColumnCenters(
        anchors: Map<Int, Double>,
        dayColRightX: Double,
        breakZoneCenters: List<Double>,
        tableRightX: Double
    ): Map<Int, Double> {
        val result = anchors.toMutableMap()
        val step = estimatePeriodColumnStep(anchors, breakZoneCenters).takeIf { it > 15.0 }
            ?: ((tableRightX - dayColRightX) / (8.0 + breakZoneCenters.size * 0.85)).coerceAtLeast(30.0)

        // Estimate average extra gap added by a break column
        val measuredBreakExtras = mutableListOf<Double>()
        for (c in 0..6) {
            val xa = anchors[c]
            val xb = anchors[c + 1]
            if (xa != null && xb != null && breakZoneCenters.any { it in xa..xb }) {
                val extra = (xb - xa) - step
                if (extra > step * 0.25) measuredBreakExtras.add(extra)
            }
        }
        val breakExtra = if (measuredBreakExtras.isNotEmpty()) {
            measuredBreakExtras.sorted()[measuredBreakExtras.size / 2]
        } else {
            step * 0.85
        }

        if (result.isEmpty()) {
            var cursor = dayColRightX + step * 0.55
            for (c in 0..7) {
                val hitBreak = breakZoneCenters.firstOrNull { abs(it - cursor) < step * 0.45 }
                if (hitBreak != null) {
                    cursor = maxOf(hitBreak + step * 0.72, cursor + breakExtra)
                }
                result[c] = cursor
                cursor += step
            }
            return result
        }

        // Fill any interior gaps between two known anchors first (piecewise around break zones)
        val knownIndices = result.keys.sorted()
        for (i in 0 until knownIndices.lastIndex) {
            val leftIdx = knownIndices[i]
            val rightIdx = knownIndices[i + 1]
            if (rightIdx - leftIdx <= 1) continue
            val leftX = result[leftIdx]!!
            val rightX = result[rightIdx]!!
            val breaksBetween = breakZoneCenters.filter { it > leftX + step * 0.25 && it < rightX - step * 0.25 }
            val missingCount = rightIdx - leftIdx
            val localStep = ((rightX - leftX - breaksBetween.size * breakExtra) / missingCount)
                .coerceIn(step * 0.72, step * 1.28)
            var cursor = leftX
            for (c in (leftIdx + 1) until rightIdx) {
                var nextX = cursor + localStep
                val crossedBreak = breaksBetween.firstOrNull { bx ->
                    bx > cursor + localStep * 0.2 && bx < nextX + localStep * 0.45
                }
                if (crossedBreak != null) {
                    nextX = maxOf(crossedBreak + localStep * 0.70, cursor + localStep + breakExtra)
                }
                result[c] = nextX
                cursor = nextX
            }
        }

        // Extrapolate leftward from leftmost known anchor
        val firstKnown = result.keys.min()
        for (c in (firstKnown - 1) downTo 0) {
            val rightX = result[c + 1]!!
            var prevX = rightX - step
            val crossedBreak = breakZoneCenters.lastOrNull { bx ->
                bx < rightX - step * 0.25 && bx > prevX - step * 0.45
            }
            if (crossedBreak != null) {
                prevX = minOf(crossedBreak - step * 0.70, rightX - step - breakExtra)
            }
            result[c] = prevX
        }

        // Extrapolate rightward from rightmost known anchor
        val lastKnown = result.keys.max()
        for (c in (lastKnown + 1)..7) {
            val leftX = result[c - 1]!!
            var nextX = leftX + step
            val crossedBreak = breakZoneCenters.firstOrNull { bx ->
                bx > leftX + step * 0.25 && bx < nextX + step * 0.45
            }
            if (crossedBreak != null) {
                nextX = maxOf(crossedBreak + step * 0.70, leftX + step + breakExtra)
            }
            result[c] = nextX
        }

        return result
    }

    private fun estimatePeriodColumnStep(
        anchors: Map<Int, Double>,
        breakZoneCenters: List<Double>
    ): Double {
        val cleanDiffs = mutableListOf<Double>()
        for (c in 0..6) {
            val xa = anchors[c]
            val xb = anchors[c + 1]
            if (xa != null && xb != null && xb > xa) {
                val straddlesBreak = breakZoneCenters.any { bx -> bx > xa && bx < xb }
                if (!straddlesBreak) {
                    cleanDiffs.add(xb - xa)
                }
            }
        }
        if (cleanDiffs.isNotEmpty()) {
            cleanDiffs.sort()
            return cleanDiffs[cleanDiffs.size / 2]
        }
        val allAdj = (0..6).mapNotNull { c ->
            val xa = anchors[c]
            val xb = anchors[c + 1]
            if (xa != null && xb != null && xb > xa) xb - xa else null
        }.sorted()
        if (allAdj.isNotEmpty()) return allAdj.first()
        return 80.0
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

    private fun estimateStep(sortedValues: List<Double>, fallback: Double): Double {
        if (sortedValues.size < 2) return fallback
        val diffs = (0 until sortedValues.lastIndex).mapNotNull { i ->
            (sortedValues[i + 1] - sortedValues[i]).takeIf { it > 5.0 }
        }.sorted()
        return if (diffs.isEmpty()) fallback else diffs[diffs.size / 2]
    }

    private fun formatCellPieces(bucket: List<OcrBoxPiece>): String {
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
        if (upper in FREE_PLACEHOLDERS || isBreakWord(upper)) return ""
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
        // Strip trailing time range or parenthetical note (e.g. "I (8:00-8:40)", "1st 08:00-08:40")
        var stripped = rawUpper.trim()
        val timeMatch = TIME_RANGE_REGEX.find(stripped)
        if (timeMatch != null) {
            stripped = stripped.substring(0, timeMatch.range.first).trim()
        }
        val parenIdx = stripped.indexOf('(')
        if (parenIdx > 0) {
            stripped = stripped.substring(0, parenIdx).trim()
        }
        if (stripped.isEmpty()) return null

        // Remove leading or trailing "PERIOD" / "PER" / "NO" labels
        val cleaned = stripped
            .replace(Regex("""\b(?:PERIOD|PER\.?|NO\.?)\b""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("[^A-Z0-9|!]"), "")
            .trim()
        if (cleaned.isEmpty()) return null
        return ROMAN_HEADER_MAP[cleaned]
    }

    private fun isBreakWord(upper: String): Boolean {
        val stripped = TIME_RANGE_REGEX.replace(upper, " ")
            .replace(Regex("""\([^)]*\)"""), " ")
            .trim()
        val alpha = stripped.replace(Regex("[^A-Z]"), "")
        if (alpha.isEmpty()) return false
        if (alpha in EXACT_BREAK_ALPHA) return true
        val normalizedSpace = stripped.replace(Regex("[^A-Z]+"), " ").trim()
        if (BREAK_KEYWORDS.any { normalizedSpace == it || normalizedSpace.contains(it) }) {
            // Guard against real subject names with a grade/section like "FOOD SCIENCE 9A"
            val hasClassToken = Regex("""\b\d{1,2}\s*[A-F]\b""").containsMatchIn(upper)
            if (!hasClassToken) return true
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
            row.sortedBy { it.centerX }.joinToString(" | ") { it.text }
        }
    }
}
