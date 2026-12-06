package com.example.domain

import android.graphics.Bitmap
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Pixel-detected straight grid borders of a printed school timetable or bell timing table,
 * expressed in the coordinate system of the upright OCR bitmap.
 */
data class DetectedTableGrid(
    val width: Int,
    val height: Int,
    val verticalLines: List<Int> = emptyList(),
    val horizontalLines: List<Int> = emptyList(),
    /**
     * For each column interval [verticalLines[i], verticalLines[i+1]], fraction (0f..1f)
     * of interior horizontal lines that cleanly cross this column. A vertically merged
     * break column (such as vertical "L U N C H") has a much lower score than normal day columns.
     */
    val columnInternalHorizontalCoverage: List<Float> = emptyList()
) {
    val hasUsableTimetableColumns: Boolean
        get() = verticalLines.size >= 8

    val hasUsableTimetableRows: Boolean
        get() = horizontalLines.size >= 6

    val hasUsableBellRowDividers: Boolean
        get() = horizontalLines.size >= 6
}

/**
 * Pure-Kotlin straight table-line detector using adaptive dark-pixel longest-run projections.
 * Isolates real printed borders while ignoring bold text characters (which never form
 * continuous straight runs across 40%+ of a table's width or height).
 */
object TableGridDetector {

    private const val MAX_ANALYSIS_EDGE = 560

    fun detectFromBitmap(bitmap: Bitmap): DetectedTableGrid {
        val origW = bitmap.width
        val origH = bitmap.height
        if (origW < 60 || origH < 60) {
            return DetectedTableGrid(origW, origH)
        }

        val scale = (MAX_ANALYSIS_EDGE.toFloat() / maxOf(origW, origH).toFloat()).coerceAtMost(1f)
        val w = (origW * scale).roundToInt().coerceAtLeast(40)
        val h = (origH * scale).roundToInt().coerceAtLeast(40)

        val workBitmap = if (w != origW || h != origH) {
            Bitmap.createScaledBitmap(bitmap, w, h, true)
        } else {
            bitmap
        }

        val pixels = IntArray(w * h)
        workBitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        if (workBitmap !== bitmap) {
            workBitmap.recycle()
        }

        val luma = IntArray(w * h) { idx ->
            val c = pixels[idx]
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF
            (77 * r + 150 * g + 29 * b) shr 8
        }

        val smallGrid = detectFromLuminance(w, h, luma)
        val scaleX = origW.toDouble() / w.toDouble()
        val scaleY = origH.toDouble() / h.toDouble()

        return DetectedTableGrid(
            width = origW,
            height = origH,
            verticalLines = smallGrid.verticalLines.map { (it * scaleX).roundToInt().coerceIn(0, origW) },
            horizontalLines = smallGrid.horizontalLines.map { (it * scaleY).roundToInt().coerceIn(0, origH) },
            columnInternalHorizontalCoverage = smallGrid.columnInternalHorizontalCoverage
        )
    }

    /**
     * Pure JVM-testable luminance-array grid border detector.
     */
    internal fun detectFromLuminance(width: Int, height: Int, luma: IntArray): DetectedTableGrid {
        if (width < 30 || height < 30 || luma.size != width * height) {
            return DetectedTableGrid(width, height)
        }

        // Compute adaptive global-and-row contrast threshold so gray/dim paper photos work too
        val avgLuma = luma.average()
        val darkCutoff = (avgLuma - 28.0).coerceIn(95.0, 178.0).roundToInt()

        val rowMeans = IntArray(height)
        for (y in 0 until height) {
            var sum = 0
            val offset = y * width
            for (x in 0 until width) sum += luma[offset + x]
            rowMeans[y] = sum / width
        }

        val colMeans = IntArray(width)
        for (x in 0 until width) {
            var sum = 0
            for (y in 0 until height) sum += luma[y * width + x]
            colMeans[x] = sum / height
        }

        // Mark pixels significantly darker than their local row/column background (paper)
        val isDark = BooleanArray(width * height)
        for (y in 0 until height) {
            val rowOff = y * width
            val rm = rowMeans[y]
            for (x in 0 until width) {
                val px = luma[rowOff + x]
                val localRef = maxOf(rm, colMeans[x])
                if (px < darkCutoff || px < localRef - 24) {
                    isDark[rowOff + x] = true
                }
            }
        }

        // 1. Score each X column by longest vertical dark run (allowing <= 2px anti-alias gaps and +-1px skew)
        val minVerticalRun = (height * 0.40).roundToInt().coerceAtLeast(18)
        val verticalCandidates = mutableListOf<Pair<Int, Int>>() // (x, bestRun)
        for (x in 1 until width - 1) {
            var run = 0
            var gap = 0
            var bestRun = 0
            for (y in 0 until height) {
                val off = y * width
                val hit = isDark[off + x] || isDark[off + x - 1] || isDark[off + x + 1]
                if (hit) {
                    run++
                    gap = 0
                    if (run > bestRun) bestRun = run
                } else {
                    gap++
                    if (gap > 2) {
                        run = 0
                        gap = 0
                    }
                }
            }
            if (bestRun >= minVerticalRun) {
                verticalCandidates.add(x to bestRun)
            }
        }

        // 2. Score each Y row by longest horizontal dark run (allowing <= 2px gap and +-1px skew)
        val minHorizontalRun = (width * 0.40).roundToInt().coerceAtLeast(18)
        val horizontalCandidates = mutableListOf<Pair<Int, Int>>() // (y, bestRun)
        for (y in 1 until height - 1) {
            var run = 0
            var gap = 0
            var bestRun = 0
            val offPrev = (y - 1) * width
            val offCur = y * width
            val offNext = (y + 1) * width
            for (x in 0 until width) {
                val hit = isDark[offCur + x] || isDark[offPrev + x] || isDark[offNext + x]
                if (hit) {
                    run++
                    gap = 0
                    if (run > bestRun) bestRun = run
                } else {
                    gap++
                    if (gap > 2) {
                        run = 0
                        gap = 0
                    }
                }
            }
            if (bestRun >= minHorizontalRun) {
                horizontalCandidates.add(y to bestRun)
            }
        }

        val vMergeDist = maxOf(4, (width * 0.018).roundToInt())
        val hMergeDist = maxOf(4, (height * 0.018).roundToInt())
        val vLines = mergeLinePeaks(verticalCandidates, vMergeDist)
        val hLines = mergeLinePeaks(horizontalCandidates, hMergeDist)

        // 3. Measure internal horizontal line crossing coverage inside each column interval
        val colCoverage = mutableListOf<Float>()
        if (vLines.size >= 2 && hLines.size >= 4) {
            // Skip outer top/bottom borders and first header divider -> check interior day dividers
            val interiorHLines = hLines.subList(2.coerceAtMost(hLines.lastIndex), hLines.lastIndex)
            for (i in 0 until vLines.lastIndex) {
                val left = vLines[i]
                val right = vLines[i + 1]
                val colW = (right - left).coerceAtLeast(1)
                if (interiorHLines.isEmpty() || colW < 6) {
                    colCoverage.add(1f)
                    continue
                }
                val pad = (colW * 0.18).roundToInt().coerceAtLeast(1)
                val xStart = (left + pad).coerceAtMost(right - 1)
                val xEnd = (right - pad).coerceAtLeast(xStart + 1)
                val span = (xEnd - xStart).coerceAtLeast(1)

                var crossedCount = 0
                for (hy in interiorHLines) {
                    var darkHits = 0
                    for (x in xStart until xEnd) {
                        var found = false
                        for (dy in -2..2) {
                            val yy = (hy + dy).coerceIn(0, height - 1)
                            if (isDark[yy * width + x]) {
                                found = true
                                break
                            }
                        }
                        if (found) darkHits++
                    }
                    if (darkHits >= span * 0.55) {
                        crossedCount++
                    }
                }
                colCoverage.add(crossedCount.toFloat() / interiorHLines.size.toFloat())
            }
        }

        return DetectedTableGrid(
            width = width,
            height = height,
            verticalLines = vLines,
            horizontalLines = hLines,
            columnInternalHorizontalCoverage = colCoverage
        )
    }

    private fun mergeLinePeaks(candidates: List<Pair<Int, Int>>, mergeDist: Int): List<Int> {
        if (candidates.isEmpty()) return emptyList()
        val sorted = candidates.sortedBy { it.first }
        val clusters = mutableListOf<MutableList<Pair<Int, Int>>>()
        for (item in sorted) {
            val last = clusters.lastOrNull()
            if (last != null && abs(item.first - last.last().first) <= mergeDist) {
                last.add(item)
            } else {
                clusters.add(mutableListOf(item))
            }
        }
        return clusters.map { cluster ->
            val maxScore = cluster.maxOf { it.second }
            val topCoords = cluster.filter { it.second >= maxScore * 0.92 }.map { it.first }
            topCoords.average().roundToInt()
        }
    }
}
