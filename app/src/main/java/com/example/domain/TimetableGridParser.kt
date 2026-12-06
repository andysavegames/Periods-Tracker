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
    val rawOcrLines: List<String> = emptyList(),
    val scanEngineLabel: String = "Offline OCR",
    val appliedRotationDegrees: Int = 0
)

/**
 * Pure Kotlin parser for printed school weekly timetable grids (MONDAY–SATURDAY x Periods I–VIII),
 * supporting pixel-detected table borders as well as borderless anchor interpolation,
 * 0/1/2+ break columns (Food Break, Snack, Breakfast, Lunch/Launch, Recess), and pasted text.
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

    // Note: Uppercase "L" is intentionally excluded here so vertical "L U N C H" never anchors Period I.
    // Lowercase "l" (common ML Kit misread of serif "I") is normalized before lookup in matchPeriodHeaderToken.
    private val ROMAN_HEADER_MAP = mapOf(
        "I" to 0, "1" to 0, "01" to 0, "1ST" to 0, "IST" to 0, "FIRST" to 0,
        "|" to 0, "!" to 0, "PI" to 0, "P1" to 0,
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
        "LUNCH", "LAUNCH", "LUNCHTIME", "RECESS", "BREAK", "INTERVAL", "BRK",
        "FOOD", "FOODBREAK", "FOODTIME", "LUNCHBREAK", "LAUNCHBREAK", "RECESSBREAK",
        "SHORTBREAK", "LONGBREAK", "SNACK", "SNACKS", "SNACKBREAK", "SNACKTIME",
        "MORNINGSNACK", "BREAKFAST", "BREAKFASTBREAK", "SNACKBREAKFAST", "BREAKFASTTIME",
        "TIFFIN", "TIFFINBREAK", "TEABREAK", "FRUITBREAK", "WATERBREAK",
        "MILKBREAK", "MEALBREAK", "MIDDAY", "MIDDAYMEAL", "MDM", "RECES"
    )

    private val BREAK_KEYWORDS = listOf(
        "FOOD BREAK", "LUNCH BREAK", "LAUNCH BREAK", "RECESS BREAK",
        "SHORT BREAK", "LONG BREAK", "SNACK BREAK", "SNACK TIME", "MORNING SNACK",
        "BREAKFAST BREAK", "SNACK BREAKFAST", "BREAKFAST", "TIFFIN BREAK",
        "TEA BREAK", "FRUIT BREAK", "WATER BREAK", "MILK BREAK",
        "MEAL BREAK", "MID DAY", "LUNCH", "LAUNCH", "RECESS", "INTERVAL", "TIFFIN", "SNACK"
    )

    // Letters commonly printed vertically down a break column (LUNCH, FOOD, SNACK, BREAKFAST, RECESS)
    private val VERTICAL_BREAK_LETTERS = setOf(
        "L", "U", "N", "C", "H", "A", "R", "E", "S", "B", "K", "F", "O", "D", "T", "I"
    )

    /**
     * Reconstructs the 6x8 weekly timetable from 2D ML Kit OCR bounding boxes and optional
     * pixel-detected straight grid borders.
     */
    fun parseOcrPieces(
        pieces: List<OcrBoxPiece>,
        detectedGrid: DetectedTableGrid? = null
    ): TimetableGridParseResult {
        val cleaned = pieces
            .map { it.copy(text = it.text.trim()) }
            .filter { it.text.isNotEmpty() }

        if (cleaned.isEmpty()) {
            return TimetableGridParseResult(
                success = false,
                errorMessage = "No text was detected in the image. Try a clearer, well-lit photo."
            )
        }

        // Run both border-locked reconstruction (when straight/tilted borders exist) and the
        // upgraded header + interior cell-X-cluster solver, then choose the higher-scoring grid.
        val borderCandidate = if (detectedGrid != null &&
            detectedGrid.hasUsableTimetableColumns &&
            detectedGrid.hasUsableTimetableRows
        ) {
            parseWithDetectedGrid(cleaned, detectedGrid)
        } else {
            null
        }

        val anchorCandidate = parseWithAnchorsAndCellClusters(cleaned)

        return when {
            borderCandidate != null && borderCandidate.success && anchorCandidate.success -> {
                val borderScore = scoreParseResult(borderCandidate) + 8
                val anchorScore = scoreParseResult(anchorCandidate)
                if (borderScore >= anchorScore) borderCandidate else anchorCandidate
            }
            borderCandidate != null && borderCandidate.success -> borderCandidate
            else -> anchorCandidate
        }
    }

    internal fun scoreParseResult(res: TimetableGridParseResult): Int {
        if (!res.success) return -1000
        val populatedDays = res.grid.values.count { row -> row.any { it.isNotBlank() } }
        val populatedCols = (0 until 8).count { col ->
            res.grid.values.any { row -> row.getOrNull(col).orEmpty().isNotBlank() }
        }
        val evenOnlyAnomaly = populatedCols in 1..4 &&
            res.detectedClassCount >= 6 &&
            (0 until 8 step 2).all { oddPeriodIdx ->
                res.grid.values.all { row -> row.getOrNull(oddPeriodIdx).orEmpty().isBlank() }
            }
        var score = res.detectedClassCount * 14 + populatedDays * 28 + populatedCols * 36 - res.warnings.size * 12
        if (evenOnlyAnomaly) {
            score -= 220
        }
        return score
    }

    private fun parseWithAnchorsAndCellClusters(cleaned: List<OcrBoxPiece>): TimetableGridParseResult {
        // Choose the best canonical upright orientation (0°, 90° CW, 180°, 270° CW)
        val upright = selectCanonicalOrientation(cleaned)
        val rawOcrLines = reconstructHorizontalLines(upright)

        // 1. Locate weekday row anchors (1..6 for Monday..Saturday)
        val rawDayAnchors = mutableMapOf<Int, OcrBoxPiece>()
        for (p in upright) {
            val dayNum = matchWeekdayToken(p.text)
            if (dayNum != null) {
                val existing = rawDayAnchors[dayNum]
                if (existing == null || p.centerX < existing.centerX) {
                    rawDayAnchors[dayNum] = p
                }
            }
        }

        if (rawDayAnchors.size < 2) {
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

        // 3. Detect ALL break columns (0, 1, or 2+: Food Break, Snack, Breakfast, Lunch/Launch Break, Recess)
        val breakZoneCenters = detectBreakZoneCenters(
            upright = upright,
            rawColAnchors = rawColAnchors,
            dayColRightX = dayColRightX,
            tableRightX = tableRightX,
            headerBandMinY = headerBandMinY,
            lastDayBottomY = lastDayBottomY
        )

        val initialColCenters = interpolateColumnCenters(
            anchors = rawColAnchors,
            dayColRightX = dayColRightX,
            breakZoneCenters = breakZoneCenters,
            tableRightX = tableRightX
        )
        val colStep = estimatePeriodColumnStep(
            anchors = rawColAnchors,
            breakZoneCenters = breakZoneCenters,
            dayColRightX = dayColRightX,
            tableRightX = tableRightX
        )

        val usedAnchorBoxes = rawDayAnchors.values.toSet()
        val interiorCandidates = upright.filter { p ->
            p !in usedAnchorBoxes &&
                p.centerY in firstDayTopY..lastDayBottomY &&
                p.centerX > dayColRightX &&
                !FOOTER_NOISE_REGEX.containsMatchIn(p.text) &&
                !isBreakWord(p.text.uppercase(Locale.ROOT))
        }

        // Refine interpolated column centers against actual vertical stacks of class entries
        val colCenters = refineColumnCentersFromCellClusters(
            initialCenters = initialColCenters,
            anchoredIndices = rawColAnchors.keys,
            interiorPieces = interiorCandidates,
            breakZoneCenters = breakZoneCenters,
            colStep = colStep
        )

        // 4. Detect optional header title above the period header row (e.g. "COMPUTER INSTRUCTOR")
        val headerRowTopY = matchedHeaderBoxes.minOfOrNull { it.top.toDouble() } ?: firstDayTopY
        val detectedTitle = extractHeaderTitle(upright, headerRowTopY)

        // 5. Assign all interior content pieces to their (day, period) cell
        val cellBuckets = Array(6) { Array(8) { mutableListOf<OcrBoxPiece>() } }

        for (p in interiorCandidates) {
            if (breakZoneCenters.isNotEmpty()) {
                val nearestBreakDist = breakZoneCenters.minOf { abs(p.centerX - it) }
                val nearestColDist = colCenters.values.minOf { abs(p.centerX - it) }
                if (nearestBreakDist < nearestColDist && nearestBreakDist < colStep * 0.50) {
                    continue
                }
            }

            val bestDay = rowCenters.entries.minByOrNull { abs(p.centerY - it.value) } ?: continue
            if (abs(p.centerY - bestDay.value) > rowStep * 0.65) continue

            val bestCol = colCenters.entries.minByOrNull { abs(p.centerX - it.value) } ?: continue
            if (abs(p.centerX - bestCol.value) > colStep * 0.80) continue

            cellBuckets[bestDay.key - 1][bestCol.key].add(p)
        }

        val warnings = mutableListOf<String>()
        if (rawDayAnchors.size < 6) {
            warnings.add("Only ${rawDayAnchors.size}/6 weekday labels were clearly read; missing rows were estimated.")
        }
        if (rawColAnchors.size < 5) {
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
                errorMessage = "Found the table frame, but no class entries were readable. Try Rotate, Crop, or AI Vision scan.",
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
     * Nudges unanchored period column centers toward dense vertical stacks of actual detected
     * class entries while strictly preserving monotonic left-to-right column order.
     */
    private fun refineColumnCentersFromCellClusters(
        initialCenters: Map<Int, Double>,
        anchoredIndices: Set<Int>,
        interiorPieces: List<OcrBoxPiece>,
        breakZoneCenters: List<Double>,
        colStep: Double
    ): Map<Int, Double> {
        if (interiorPieces.size < 6 || colStep < 20.0) return initialCenters

        val nonBreakPieces = interiorPieces.filter { p ->
            breakZoneCenters.none { bx -> abs(p.centerX - bx) < colStep * 0.40 }
        }
        if (nonBreakPieces.size < 6) return initialCenters

        // Cluster interior piece X centers into vertical column stacks
        val clusterTol = colStep * 0.34
        val clusters = mutableListOf<MutableList<Double>>()
        for (x in nonBreakPieces.map { it.centerX }.sorted()) {
            val existing = clusters.firstOrNull { c -> abs(x - c.average()) <= clusterTol }
            if (existing != null) existing.add(x) else clusters.add(mutableListOf(x))
        }
        val strongClusterXs = clusters.filter { it.size >= 2 }.map { it.average() }
        if (strongClusterXs.isEmpty()) return initialCenters

        val refined = initialCenters.toMutableMap()
        val maxPull = colStep * 0.34
        val minSpacing = colStep * 0.62

        for (colIdx in 0..7) {
            if (colIdx in anchoredIndices) continue
            val currentX = refined[colIdx] ?: continue
            val nearestCluster = strongClusterXs.minByOrNull { abs(it - currentX) } ?: continue
            if (abs(nearestCluster - currentX) > maxPull) continue

            val leftBound = refined[colIdx - 1]?.let { it + minSpacing } ?: Double.NEGATIVE_INFINITY
            val rightBound = refined[colIdx + 1]?.let { it - minSpacing } ?: Double.POSITIVE_INFINITY
            if (nearestCluster in leftBound..rightBound) {
                refined[colIdx] = nearestCluster
            }
        }
        return refined
    }

    /**
     * Exact grid-locked timetable reconstruction using pixel-detected vertical and horizontal
     * table borders. Prevents cross-column drift and cleanly isolates narrow or vertically merged
     * LUNCH / FOOD / SNACK / BREAKFAST break columns.
     */
    private fun parseWithDetectedGrid(
        pieces: List<OcrBoxPiece>,
        detectedGrid: DetectedTableGrid
    ): TimetableGridParseResult? {
        val rawVLines = detectedGrid.verticalLines.sorted()
        val hLines = detectedGrid.horizontalLines.sorted()
        if (rawVLines.size < 7 || hLines.size < 6) return null

        val rawColSpans = (0 until rawVLines.lastIndex).map { i -> rawVLines[i + 1] - rawVLines[i] }
        val sortedSpans = rawColSpans.sorted()
        val medianSpan = sortedSpans[sortedSpans.size / 2].toDouble().coerceAtLeast(24.0)

        // Build column intervals, adding virtual outer edge columns when outer borders sit off-frame
        val expandedCols = mutableListOf<Triple<Int, Int, Float>>() // (left, right, internalCoverage)
        val leftOutsideCount = pieces.count { p ->
            p.centerX < detectedGrid.verticalBorderXAt(rawVLines.first(), p.centerY) - 4.0 &&
                p.centerY >= hLines.first() - 20.0 && p.centerY <= hLines.last() + 20.0
        }
        if (rawVLines.first() > medianSpan * 0.42 && leftOutsideCount >= 2) {
            expandedCols.add(Triple(0, rawVLines.first(), 1f))
        }

        for (i in 0 until rawVLines.lastIndex) {
            val l = rawVLines[i]
            val r = rawVLines[i + 1]
            val cov = detectedGrid.columnInternalHorizontalCoverage.getOrNull(i) ?: 1f
            val ratio = (r - l).toDouble() / medianSpan
            val isLeftmostWithWeekdayAndContent = i == 0 && ratio in 1.65..2.55 && run {
                val midX = (l + r) / 2.0
                val leftWeekdays = pieces.count { p ->
                    p.centerX in l.toDouble()..midX && matchWeekdayToken(p.text) != null
                }
                val rightNonWeekdays = pieces.count { p ->
                    p.centerX in midX..r.toDouble() &&
                        p.centerY >= hLines.first() - 20.0 &&
                        matchWeekdayToken(p.text) == null
                }
                leftWeekdays >= 2 && rightNonWeekdays >= 2
            }
            when {
                isLeftmostWithWeekdayAndContent -> {
                    val mid = (l + r) / 2
                    expandedCols.add(Triple(l, mid, cov))
                    expandedCols.add(Triple(mid, r, cov))
                }
                i > 0 && ratio in 1.68..2.48 -> {
                    val mid = (l + r) / 2
                    expandedCols.add(Triple(l, mid, cov))
                    expandedCols.add(Triple(mid, r, cov))
                }
                i > 0 && ratio in 2.49..3.45 -> {
                    val t1 = l + (r - l) / 3
                    val t2 = l + (2 * (r - l)) / 3
                    expandedCols.add(Triple(l, t1, cov))
                    expandedCols.add(Triple(t1, t2, cov))
                    expandedCols.add(Triple(t2, r, cov))
                }
                else -> expandedCols.add(Triple(l, r, cov))
            }
        }

        val rightOutsideCount = pieces.count { p ->
            p.centerX > detectedGrid.verticalBorderXAt(rawVLines.last(), p.centerY) + 4.0 &&
                p.centerY >= hLines.first() - 20.0 && p.centerY <= hLines.last() + 20.0
        }
        if (detectedGrid.width - rawVLines.last() > medianSpan * 0.42 && rightOutsideCount >= 2) {
            expandedCols.add(Triple(rawVLines.last(), detectedGrid.width, 1f))
        }

        val mutableCols = expandedCols.toMutableList()
        val rowIntervals = (0 until hLines.lastIndex).map { i -> hLines[i] to hLines[i + 1] }
        val avgRowH = rowIntervals.map { it.second - it.first }.average().coerceAtLeast(24.0)

        fun findColIdx(cx: Double, cy: Double): Int =
            mutableCols.indexOfFirst { (l, r, _) ->
                cx >= detectedGrid.verticalBorderXAt(l, cy) && cx <= detectedGrid.verticalBorderXAt(r, cy)
            }

        fun findRowIdx(cx: Double, cy: Double): Int =
            rowIntervals.indexOfFirst { (t, b) ->
                cy >= detectedGrid.horizontalBorderYAt(t, cx) && cy <= detectedGrid.horizontalBorderYAt(b, cx)
            }

        // 1. Identify DAY column & weekday row intervals
        val dayHitsByCol = mutableMapOf<Int, MutableList<Pair<Int, Int>>>() // colIdx -> list of (dayNum, rowIdx)
        for (p in pieces) {
            val dayNum = matchWeekdayToken(p.text) ?: continue
            val cIdx = findColIdx(p.centerX, p.centerY)
            val rIdx = findRowIdx(p.centerX, p.centerY)
            if (cIdx >= 0 && rIdx >= 0) {
                dayHitsByCol.getOrPut(cIdx) { mutableListOf() }.add(dayNum to rIdx)
            }
        }

        val bestDayEntry = dayHitsByCol.entries.maxByOrNull { (_, hits) ->
            hits.map { it.first }.distinct().size
        } ?: return null

        val dayColIdx = bestDayEntry.key
        val matchedDayRows = mutableMapOf<Int, Int>() // dayNum (1..6) -> rowIdx
        for ((dayNum, rIdx) in bestDayEntry.value) {
            matchedDayRows.putIfAbsent(dayNum, rIdx)
        }
        if (matchedDayRows.size < 2) return null

        // Verify rows run top-to-bottom (Mon < ... < Sat); if not upright, let orientation fallback handle it
        val orderedMatched = matchedDayRows.entries.sortedBy { it.key }
        for (i in 0 until orderedMatched.lastIndex) {
            if (orderedMatched[i + 1].value <= orderedMatched[i].value) return null
        }

        // Fill any missing day rows sequentially along the contiguous grid row intervals
        val firstDayPair = orderedMatched.first()
        val monRowIdx = firstDayPair.value - (firstDayPair.key - 1)
        val dayRowMap = mutableMapOf<Int, Int>()
        for (dayNum in 1..6) {
            val rowIdx = matchedDayRows[dayNum] ?: (monRowIdx + (dayNum - 1))
            if (rowIdx in rowIntervals.indices) {
                dayRowMap[dayNum] = rowIdx
            }
        }
        if (dayRowMap.size < 4) return null

        val minDayRowIdx = dayRowMap.values.min()
        val maxDayRowIdx = dayRowMap.values.max()

        // Guard against DAY swallowing Period I when the vertical line between DAY and I is missing:
        // if non-weekday class entries sit cleanly to the right of the weekday labels inside dayColIdx, split it!
        val dayPiecesInCol = pieces.filter { p ->
            findColIdx(p.centerX, p.centerY) == dayColIdx &&
                findRowIdx(p.centerX, p.centerY) in minDayRowIdx..maxDayRowIdx &&
                matchWeekdayToken(p.text) != null
        }
        if (dayPiecesInCol.size >= 2) {
            val dayRights = dayPiecesInCol.map { it.right.toDouble() }.sorted()
            val medianDayRight = dayRights[dayRights.size / 2]
            val swallowedPeriodPieces = pieces.filter { p ->
                val rIdx = findRowIdx(p.centerX, p.centerY)
                findColIdx(p.centerX, p.centerY) == dayColIdx &&
                    rIdx in minDayRowIdx..maxDayRowIdx &&
                    matchWeekdayToken(p.text) == null &&
                    p.left.toDouble() > medianDayRight + 4.0 &&
                    !FOOTER_NOISE_REGEX.containsMatchIn(p.text)
            }
            val swallowedDistinctRows = swallowedPeriodPieces.map { findRowIdx(it.centerX, it.centerY) }.distinct().size
            if (swallowedDistinctRows >= 2) {
                val minSwallowedLeft = swallowedPeriodPieces.minOf { it.left.toDouble() }
                val (origL, origR, origCov) = mutableCols[dayColIdx]
                val splitX = ((medianDayRight + minSwallowedLeft) / 2.0).toInt().coerceIn(origL + 10, origR - 10)
                mutableCols[dayColIdx] = Triple(origL, splitX, origCov)
                mutableCols.add(dayColIdx + 1, Triple(splitX, origR, origCov))
            }
        }

        val colIntervals = mutableCols.map { it.first to it.second }
        val colCoverages = mutableCols.map { it.third }

        // 2. Locate period header row above Monday — supporting a virtual header band above hLines[0]
        // when the topmost outer border of the timetable was missed or cropped off!
        val bestGridHeaderRow = (0 until minDayRowIdx).maxByOrNull { rIdx ->
            pieces.count { p ->
                findRowIdx(p.centerX, p.centerY) == rIdx &&
                    findColIdx(p.centerX, p.centerY) > dayColIdx &&
                    matchPeriodHeaderToken(p.text) != null
            }
        }
        val bestGridHeaderHits = if (bestGridHeaderRow != null) {
            pieces.count { p ->
                findRowIdx(p.centerX, p.centerY) == bestGridHeaderRow &&
                    findColIdx(p.centerX, p.centerY) > dayColIdx &&
                    matchPeriodHeaderToken(p.text) != null
            }
        } else {
            0
        }

        val topGridY = hLines.first().toDouble()
        val virtualHeaderMinY = topGridY - avgRowH * 1.65
        val virtualHeaderPiecesAll = pieces.filter { p ->
            val borderY = detectedGrid.horizontalBorderYAt(hLines.first(), p.centerX)
            p.centerY in (borderY - avgRowH * 1.65)..borderY &&
                findColIdx(p.centerX, p.centerY) > dayColIdx
        }
        val virtualHeaderHits = virtualHeaderPiecesAll.count { matchPeriodHeaderToken(it.text) != null }
        val useVirtualHeaderBand = bestGridHeaderRow == null ||
            (bestGridHeaderHits == 0 && virtualHeaderHits > 0) ||
            (minDayRowIdx == 0 && virtualHeaderHits > 0)

        // 3. Classify every column to the right of DAY as Break vs Period
        val rightCols = (dayColIdx + 1) until colIntervals.size
        if (rightCols.count() < 6) return null

        val colWidths = rightCols.map { colIntervals[it].second - colIntervals[it].first }.sorted()
        val medianColWidth = colWidths[colWidths.size / 2].toDouble().coerceAtLeast(20.0)

        val headerPeriodByCol = mutableMapOf<Int, Int>() // colIdx -> periodIndex (0..7)
        val breakCols = mutableSetOf<Int>()

        for (cIdx in rightCols) {
            val (colL, colR) = colIntervals[cIdx]
            val colW = (colR - colL).toDouble()
            val headerPieces = if (useVirtualHeaderBand) {
                virtualHeaderPiecesAll.filter { p -> findColIdx(p.centerX, p.centerY) == cIdx }
            } else {
                pieces.filter { p ->
                    findColIdx(p.centerX, p.centerY) == cIdx &&
                        findRowIdx(p.centerX, p.centerY) == bestGridHeaderRow
                }
            }
            val headerCombined = headerPieces.sortedBy { it.centerX }.joinToString(" ") { it.text }.trim()
            val headerPeriod = matchPeriodHeaderToken(headerCombined)
                ?: headerPieces.firstNotNullOfOrNull { matchPeriodHeaderToken(it.text) }

            val interiorPieces = pieces.filter { p ->
                val r = findRowIdx(p.centerX, p.centerY)
                findColIdx(p.centerX, p.centerY) == cIdx && r in minDayRowIdx..maxDayRowIdx
            }

            val hasBreakHeader = headerCombined.isNotEmpty() && isBreakWord(headerCombined.uppercase(Locale.ROOT))
            val hasBreakWordInside = interiorPieces.any { isBreakWord(it.text.uppercase(Locale.ROOT)) }
            val hasClassCode = interiorPieces.any { p ->
                Regex("""\b\d{1,2}\s*[A-F]\b""", RegexOption.IGNORE_CASE).containsMatchIn(p.text)
            }
            val hasNormalSubjectWords = interiorPieces.any { p ->
                val up = p.text.uppercase(Locale.ROOT)
                val alpha = up.replace(Regex("[^A-Z]"), "")
                alpha.length >= 3 && !isBreakWord(up) && matchPeriodHeaderToken(p.text) == null
            }
            val pureVerticalBreakTokens = interiorPieces.mapNotNull { p ->
                val trimmed = p.text.trim()
                if (trimmed.any { it.isDigit() }) return@mapNotNull null
                val alpha = trimmed.uppercase(Locale.ROOT).replace(Regex("[^A-Z]"), "")
                if (alpha.length in 1..2 && alpha.all { ch -> ch.toString() in VERTICAL_BREAK_LETTERS }) alpha else null
            }
            val distinctVerticalChars = pureVerticalBreakTokens.joinToString("").toSet().size
            val looksVerticalBreak = pureVerticalBreakTokens.size >= 3 &&
                distinctVerticalChars >= 2 &&
                !hasClassCode &&
                !hasNormalSubjectWords
            val internalCov = colCoverages.getOrNull(cIdx) ?: 1f
            val isVerticallyMergedBreak = internalCov < 0.35f &&
                headerPeriod == null &&
                !hasClassCode &&
                !hasNormalSubjectWords
            val isVeryNarrowUnlabeled = colW < medianColWidth * 0.65 &&
                headerPeriod == null &&
                !hasClassCode &&
                !hasNormalSubjectWords

            if (hasBreakHeader || hasBreakWordInside || looksVerticalBreak || isVerticallyMergedBreak || isVeryNarrowUnlabeled) {
                breakCols.add(cIdx)
            } else if (headerPeriod != null) {
                headerPeriodByCol[cIdx] = headerPeriod
            }
        }

        val periodColCandidates = rightCols.filter { it !in breakCols }
        if (periodColCandidates.size < 6) return null

        // 4. Map periodColCandidates -> period index (0..7)
        val colToPeriod = linkedMapOf<Int, Int>()
        if (periodColCandidates.size == 8) {
            periodColCandidates.forEachIndexed { periodIdx, cIdx ->
                colToPeriod[cIdx] = periodIdx
            }
        } else {
            // Use monotonic period header anchors when count != 8
            var lastP = -1
            for (cIdx in periodColCandidates) {
                val p = headerPeriodByCol[cIdx]
                if (p != null && p > lastP && p in 0..7) {
                    colToPeriod[cIdx] = p
                    lastP = p
                }
            }
            // Fill unlabeled candidate columns relative to neighbors
            if (colToPeriod.isNotEmpty()) {
                for (i in periodColCandidates.indices) {
                    val cIdx = periodColCandidates[i]
                    if (cIdx in colToPeriod) continue
                    val prevMapped = (i - 1 downTo 0).firstNotNullOfOrNull { prevI ->
                        colToPeriod[periodColCandidates[prevI]]?.let { p -> prevI to p }
                    }
                    val nextMapped = ((i + 1) until periodColCandidates.size).firstNotNullOfOrNull { nextI ->
                        colToPeriod[periodColCandidates[nextI]]?.let { p -> nextI to p }
                    }
                    val inferred = when {
                        prevMapped != null -> prevMapped.second + (i - prevMapped.first)
                        nextMapped != null -> nextMapped.second - (nextMapped.first - i)
                        else -> i
                    }
                    if (inferred in 0..7 && inferred !in colToPeriod.values) {
                        colToPeriod[cIdx] = inferred
                    }
                }
            } else {
                periodColCandidates.take(8).forEachIndexed { idx, cIdx ->
                    colToPeriod[cIdx] = idx
                }
            }
        }

        if (colToPeriod.size < 6) return null

        // 5. Assign interior pieces directly by physical cell boundaries
        val rowToDay = dayRowMap.entries.associate { (day, rIdx) -> rIdx to day }
        val cellBuckets = Array(6) { Array(8) { mutableListOf<OcrBoxPiece>() } }

        for (p in pieces) {
            if (FOOTER_NOISE_REGEX.containsMatchIn(p.text)) continue
            if (isBreakWord(p.text.uppercase(Locale.ROOT))) continue
            val rIdx = findRowIdx(p.centerX, p.centerY)
            val cIdx = findColIdx(p.centerX, p.centerY)
            val dayNum = rowToDay[rIdx] ?: continue
            val periodIdx = colToPeriod[cIdx] ?: continue
            if (matchWeekdayToken(p.text) != null && cIdx == dayColIdx) continue
            cellBuckets[dayNum - 1][periodIdx].add(p)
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

        if (classCount == 0) return null

        val warnings = mutableListOf<String>()
        if (matchedDayRows.size < 6) {
            warnings.add("Only ${matchedDayRows.size}/6 weekday labels were clearly read; remaining rows were aligned by table borders.")
        }
        if (breakCols.size >= 2) {
            warnings.add("Ignored ${breakCols.size} break columns (Food/Snack/Lunch) and aligned Periods I–VIII using table borders.")
        }

        val headerRowTopY = if (useVirtualHeaderBand) {
            virtualHeaderPiecesAll
                .filter { matchPeriodHeaderToken(it.text) != null }
                .minOfOrNull { it.top.toDouble() }
                ?: virtualHeaderMinY
        } else {
            rowIntervals[bestGridHeaderRow!!].first.toDouble()
        }
        val detectedTitle = extractHeaderTitle(pieces, headerRowTopY)
        val rawOcrLines = reconstructHorizontalLines(pieces)

        return TimetableGridParseResult(
            success = true,
            grid = grid,
            detectedClassCount = classCount,
            detectedHeaderTitle = detectedTitle,
            warnings = warnings,
            rawOcrLines = rawOcrLines
        )
    }

    private fun extractHeaderTitle(pieces: List<OcrBoxPiece>, headerRowTopY: Double): String? {
        val titlePieces = pieces.filter { p ->
            p.bottom < headerRowTopY - 4.0 &&
                !FOOTER_NOISE_REGEX.containsMatchIn(p.text) &&
                p.text.length >= 3 &&
                matchWeekdayToken(p.text) == null &&
                matchPeriodHeaderToken(p.text) == null &&
                !isBreakWord(p.text.uppercase(Locale.ROOT))
        }
        if (titlePieces.isEmpty()) return null

        // Group into horizontal lines before sorting left-to-right so slight photo tilt never
        // reverses words on the same line (e.g. "COMPUTER INSTRUCTOR" -> "INSTRUCTOR COMPUTER").
        val avgH = titlePieces.map { it.height }.average().coerceAtLeast(12.0)
        val lines = mutableListOf<MutableList<OcrBoxPiece>>()
        for (p in titlePieces.sortedBy { it.centerY }) {
            val existing = lines.lastOrNull()
            if (existing != null && abs(p.centerY - existing.map { it.centerY }.average()) <= avgH * 0.75) {
                existing.add(p)
            } else {
                lines.add(mutableListOf(p))
            }
        }

        return lines
            .sortedBy { line -> line.map { it.centerY }.average() }
            .joinToString(" ") { line ->
                line.sortedBy { it.centerX }.joinToString(" ") { it.text }
            }
            .replace(Regex("\\s+"), " ")
            .trim()
            .takeIf { it.length in 3..45 }
    }

    /**
     * Parses pasted timetable text (tab-separated, pipe-separated, comma-separated, or
     * weekday-prefixed lines like "Mon: -, COMPUTER 5A, ART 2B, ...").
     * Skips any number of break columns (Food Break, Snack, Breakfast, Recess, Lunch, Launch, etc.).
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

            val upperCells = cells.map { it.uppercase(Locale.ROOT).trim() }
            val romanHits = cells.count { matchPeriodHeaderToken(it) != null }
            if (romanHits >= 4) {
                upperCells.forEachIndexed { idx, cellText ->
                    if (idx >= 1 && isBreakWord(cellText)) {
                        breakColIndices.add(idx)
                    }
                }
                continue
            }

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
                    val rawColPos = idx + 1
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
            rawOcrLines = lines,
            scanEngineLabel = "Pasted Text"
        )
    }

    private fun extractPeriodHeaderAnchors(
        headerCandidates: List<OcrBoxPiece>,
        rowStep: Double
    ): Pair<Map<Int, Double>, List<OcrBoxPiece>> {
        val matched = headerCandidates.mapNotNull { p ->
            val norm = p.text.uppercase(Locale.ROOT).trim()
            if (norm == "DAY" || norm == "DAYS" || norm == "TIME" || norm == "TIMING" || isBreakWord(norm)) {
                null
            } else {
                matchPeriodHeaderToken(p.text)?.let { colIdx -> colIdx to p }
            }
        }
        if (matched.isEmpty()) return emptyMap<Int, Double>() to emptyList()

        val bandTol = (rowStep * 0.48).coerceAtLeast(22.0)
        val bands = mutableListOf<MutableList<Pair<Int, OcrBoxPiece>>>()
        for (pair in matched.sortedBy { it.second.centerY }) {
            val target = bands.firstOrNull { band ->
                val avgY = band.map { it.second.centerY }.average()
                abs(pair.second.centerY - avgY) <= bandTol
            }
            if (target != null) target.add(pair) else bands.add(mutableListOf(pair))
        }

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

        val candidateXs = mutableListOf<Double>()
        val inTable = upright.filter { p ->
            p.centerX > dayColRightX && p.centerY in headerBandMinY..lastDayBottomY
        }

        for (p in inTable) {
            if (isBreakWord(p.text.uppercase(Locale.ROOT))) {
                candidateXs.add(p.centerX)
            }
        }

        // Vertical break-column letters (e.g. L / U / N / C / H): MUST contain zero digits
        // so class sections like "5A", "3B", "1B" are NEVER mistaken for vertical break letters!
        val singleLetterCandidates = inTable.filter { p ->
            val trimmed = p.text.trim()
            if (trimmed.any { it.isDigit() }) return@filter false
            val up = trimmed.uppercase(Locale.ROOT).replace(Regex("[^A-Z]"), "")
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
            val distinctLetters = cluster
                .joinToString("") { it.text.uppercase(Locale.ROOT).replace(Regex("[^A-Z]"), "") }
                .toSet()
                .size
            if (distinctRows >= 3 && distinctLetters >= 2) {
                val avgX = cluster.map { it.centerX }.average()
                val nearConfirmedAnchor = rawColAnchors.values.any { abs(it - avgX) < prelimStep * 0.35 }
                // Reject any vertical strip that also contains normal subject words or class codes
                val stripPieces = inTable.filter { abs(it.centerX - avgX) <= clusterTol * 0.85 }
                val stripHasClassOrSubject = stripPieces.any { p ->
                    val up = p.text.uppercase(Locale.ROOT)
                    val alpha = up.replace(Regex("[^A-Z]"), "")
                    Regex("""\b\d{1,2}\s*[A-F]\b""").containsMatchIn(up) ||
                        (alpha.length >= 3 && !isBreakWord(up) && matchPeriodHeaderToken(p.text) == null)
                }
                if (!nearConfirmedAnchor && !stripHasClassOrSubject) {
                    candidateXs.add(avgX)
                }
            }
        }

        for (c in 0..6) {
            val xA = rawColAnchors[c]
            val xB = rawColAnchors[c + 1]
            if (xA != null && xB != null && xB > xA) {
                val gap = xB - xA
                if (gap > prelimStep * 1.38) {
                    candidateXs.add((xA + xB) / 2.0)
                }
            }
        }

        if (candidateXs.isEmpty()) return emptyList()

        val merged = mutableListOf<MutableList<Double>>()
        for (x in candidateXs.sorted()) {
            val existing = merged.firstOrNull { abs(x - it.average()) <= clusterTol }
            if (existing != null) existing.add(x) else merged.add(mutableListOf(x))
        }

        return merged.map { it.average() }
            .filter { bx -> rawColAnchors.values.none { abs(it - bx) < prelimStep * 0.30 } }
            .sorted()
    }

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
        return ((tableRightX - dayColRightX) / 8.65).coerceAtLeast(36.0)
    }

    private fun interpolateColumnCenters(
        anchors: Map<Int, Double>,
        dayColRightX: Double,
        breakZoneCenters: List<Double>,
        tableRightX: Double
    ): Map<Int, Double> {
        val result = anchors.toMutableMap()
        val step = estimatePeriodColumnStep(
            anchors = anchors,
            breakZoneCenters = breakZoneCenters,
            dayColRightX = dayColRightX,
            tableRightX = tableRightX
        )

        val measuredBreakExtras = mutableListOf<Double>()
        val sortedKeys = anchors.keys.sorted()
        for (i in 0 until sortedKeys.lastIndex) {
            val a = sortedKeys[i]
            val b = sortedKeys[i + 1]
            val xa = anchors[a]!!
            val xb = anchors[b]!!
            val breaksBetween = breakZoneCenters.count { it > xa + step * 0.25 && it < xb - step * 0.25 }
            if (breaksBetween > 0 && xb > xa) {
                val extraPerBreak = ((xb - xa) - (b - a) * step) / breaksBetween.toDouble()
                if (extraPerBreak > step * 0.25 && extraPerBreak < step * 1.45) {
                    measuredBreakExtras.add(extraPerBreak)
                }
            }
        }
        val breakExtra = if (measuredBreakExtras.isNotEmpty()) {
            measuredBreakExtras.sorted()[measuredBreakExtras.size / 2]
        } else {
            step * 0.62
        }

        if (result.isEmpty()) {
            var cursor = dayColRightX + step * 0.55
            for (c in 0..7) {
                val hitBreak = breakZoneCenters.firstOrNull { abs(it - cursor) < step * 0.45 }
                if (hitBreak != null) {
                    cursor = maxOf(hitBreak + step * 0.65, cursor + breakExtra)
                }
                result[c] = cursor
                cursor += step
            }
            return result
        }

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
                    nextX = maxOf(crossedBreak + localStep * 0.65, cursor + localStep + breakExtra)
                }
                result[c] = nextX
                cursor = nextX
            }
        }

        val firstKnown = result.keys.min()
        for (c in (firstKnown - 1) downTo 0) {
            val rightX = result[c + 1]!!
            var prevX = rightX - step
            val crossedBreak = breakZoneCenters.lastOrNull { bx ->
                bx < rightX - step * 0.25 && bx > prevX - step * 0.45
            }
            if (crossedBreak != null) {
                prevX = minOf(crossedBreak - step * 0.65, rightX - step - breakExtra)
            }
            result[c] = prevX
        }

        val lastKnown = result.keys.max()
        for (c in (lastKnown + 1)..7) {
            val leftX = result[c - 1]!!
            var nextX = leftX + step
            val crossedBreak = breakZoneCenters.firstOrNull { bx ->
                bx > leftX + step * 0.25 && bx < nextX + step * 0.45
            }
            if (crossedBreak != null) {
                nextX = maxOf(crossedBreak + step * 0.65, leftX + step + breakExtra)
            }
            result[c] = nextX
        }

        return result
    }

    private fun estimatePeriodColumnStep(
        anchors: Map<Int, Double>,
        breakZoneCenters: List<Double>,
        dayColRightX: Double,
        tableRightX: Double
    ): Double {
        val spanFallback = ((tableRightX - dayColRightX) / (8.0 + breakZoneCenters.size * 0.65))
            .coerceAtLeast(36.0)

        // 1. Highest priority: adjacent anchor pairs (c, c+1) that don't straddle a break column
        val cleanAdjDiffs = mutableListOf<Double>()
        for (c in 0..6) {
            val xa = anchors[c]
            val xb = anchors[c + 1]
            if (xa != null && xb != null && xb > xa) {
                val straddlesBreak = breakZoneCenters.any { bx -> bx > xa && bx < xb }
                if (!straddlesBreak) {
                    cleanAdjDiffs.add(xb - xa)
                }
            }
        }
        if (cleanAdjDiffs.isNotEmpty()) {
            cleanAdjDiffs.sort()
            return cleanAdjDiffs[cleanAdjDiffs.size / 2]
        }

        // 2. Non-adjacent anchor pairs (a, b) that don't straddle a break column (fixes II/IV/VI/VIII-only headers!)
        val sortedKeys = anchors.keys.sorted()
        val cleanPairSteps = mutableListOf<Double>()
        val breakAdjustedSteps = mutableListOf<Double>()
        for (i in 0 until sortedKeys.lastIndex) {
            for (j in (i + 1) until sortedKeys.size) {
                val a = sortedKeys[i]
                val b = sortedKeys[j]
                val xa = anchors[a]!!
                val xb = anchors[b]!!
                val dk = (b - a).toDouble()
                if (dk <= 0.0 || xb <= xa) continue
                val breaksBetween = breakZoneCenters.count { bx -> bx > xa && bx < xb }
                if (breaksBetween == 0) {
                    cleanPairSteps.add((xb - xa) / dk)
                } else {
                    val est = (xb - xa) / (dk + breaksBetween * 0.65)
                    if (est > 20.0) breakAdjustedSteps.add(est)
                }
            }
        }
        if (cleanPairSteps.isNotEmpty()) {
            cleanPairSteps.sort()
            return cleanPairSteps[cleanPairSteps.size / 2]
        }
        if (breakAdjustedSteps.isNotEmpty()) {
            breakAdjustedSteps.sort()
            return breakAdjustedSteps[breakAdjustedSteps.size / 2]
        }

        return spanFallback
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
            matchPeriodHeaderToken(p.text)?.let { colIdx -> colIdx to p }
        }

        var score = 0.0
        if (dayPairs.size >= 2) {
            val orderedDays = dayPairs.entries.sortedBy { it.key }
            val xs = orderedDays.map { it.value.centerX }
            val ys = orderedDays.map { it.value.centerY }
            val xSpread = (xs.maxOrNull() ?: 0.0) - (xs.minOrNull() ?: 0.0)
            val ySpread = (ys.maxOrNull() ?: 0.0) - (ys.minOrNull() ?: 0.0)

            if (ySpread > xSpread) score += 10.0 else score -= 10.0

            var increasing = 0
            for (i in 0 until orderedDays.lastIndex) {
                if (orderedDays[i + 1].value.centerY > orderedDays[i].value.centerY) increasing++
            }
            score += increasing * 4.0

            val avgDayX = xs.average()
            val avgDayY = ys.average()
            val avgAllX = pieces.map { it.centerX }.average()

            if (avgDayX < avgAllX) score += 8.0 else score -= 8.0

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

    private val TRAILING_CLASS_CODE_FIXES = mapOf(
        "SA" to "5A", "SB" to "5B", "SC" to "5C", "SD" to "5D",
        "IA" to "1A", "IB" to "1B", "IC" to "1C", "ID" to "1D",
        "LA" to "1A", "LB" to "1B",
        "ZA" to "2A", "ZB" to "2B", "ZC" to "2C",
        "JA" to "3A", "JB" to "3B",
        "14" to "1A", "24" to "2A", "34" to "3A", "44" to "4A", "54" to "5A", "64" to "6A",
        "18" to "1B", "28" to "2B", "38" to "3B", "48" to "4B", "58" to "5B", "68" to "6B"
    )

    private val SUBJECT_OCR_TYPO_FIXES = mapOf(
        "BRARY" to "LIBRARY",
        "LBRARY" to "LIBRARY",
        "UBRARY" to "LIBRARY",
        "LIBRAR" to "LIBRARY",
        "COMPUTFR" to "COMPUTER",
        "COMPUTR" to "COMPUTER",
        "JART" to "ART",
        "LART" to "ART"
    )

    private val LONE_BREAK_BLEED_CHARS = setOf("L", "U", "N", "C", "H")

    internal fun normalizeCellText(raw: String): String {
        val cleaned = raw
            .replace("|", " ")
            .replace("'", "")
            .replace("`", "")
            .replace(Regex("\\s+"), " ")
            .trim()
            .trim(',', ';', '.', ':', '-', '—', '–', '[', ']')
            .trim()
        if (cleaned.isEmpty()) return ""
        val upper = cleaned.uppercase(Locale.ROOT)
        if (upper in FREE_PLACEHOLDERS || upper in LONE_BREAK_BLEED_CHARS || isBreakWord(upper)) return ""

        val tokens = upper.split(" ").filter { it.isNotBlank() }.toMutableList()
        if (tokens.isEmpty()) return ""

        // Clean unambiguous subject OCR clips/typos on leading word
        val firstFixed = SUBJECT_OCR_TYPO_FIXES[tokens[0]]
        if (firstFixed != null) {
            tokens[0] = firstFixed
        }

        // Clean common small-text OCR confusions on trailing class section token (e.g. SB -> 5B, IB -> 1B, ZB -> 2B, 34 -> 3A)
        if (tokens.size >= 2) {
            val prevAlpha = tokens[tokens.lastIndex - 1].replace(Regex("[^A-Z]"), "")
            val lastTok = tokens.last()
            val fixedClass = TRAILING_CLASS_CODE_FIXES[lastTok]
            if (prevAlpha.length >= 2 && fixedClass != null) {
                tokens[tokens.lastIndex] = fixedClass
            }
        }

        return tokens.joinToString(" ")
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

    private fun matchPeriodHeaderToken(raw: String): Int? {
        val trimmedOrig = raw.trim()
        if (trimmedOrig.isEmpty()) return null
        // Lowercase "l" alone is a classic serif-"I" OCR misread, whereas uppercase "L" is part of "L U N C H".
        if (trimmedOrig == "l") return 0
        if (trimmedOrig == "L") return null

        var stripped = trimmedOrig
        val timeMatch = TIME_RANGE_REGEX.find(stripped)
        if (timeMatch != null) {
            stripped = stripped.substring(0, timeMatch.range.first).trim()
        }
        val parenIdx = stripped.indexOf('(')
        if (parenIdx > 0) {
            stripped = stripped.substring(0, parenIdx).trim()
        }
        stripped = stripped
            .replace(Regex("""\b(?:PERIOD|PER\.?|NO\.?)\b""", RegexOption.IGNORE_CASE), "")
            .trim()
        if (stripped.isEmpty() || stripped == "L") return null

        // Normalize mixed serif OCR confusions (e.g. "IIl", "Ill", "VIl", "VI1", "VIIl", "lV")
        // into canonical Roman numerals BEFORE lookup, without ever matching standalone uppercase "L".
        val romanCharsOnly = stripped.replace(Regex("""[^IVivlL1|!\[\]]"""), "")
        if (romanCharsOnly.length == stripped.replace(" ", "").length &&
            romanCharsOnly.length in 1..4 &&
            romanCharsOnly != "L"
        ) {
            val normalizedRoman = romanCharsOnly
                .replace('l', 'I')
                .replace('L', 'I')
                .replace('1', 'I')
                .replace('|', 'I')
                .replace('!', 'I')
                .replace('[', 'I')
                .replace(']', 'I')
                .uppercase(Locale.ROOT)
            ROMAN_HEADER_MAP[normalizedRoman]?.let { return it }
        }

        val cleaned = stripped
            .uppercase(Locale.ROOT)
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
