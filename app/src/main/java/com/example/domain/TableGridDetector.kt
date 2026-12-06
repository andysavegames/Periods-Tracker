package com.example.domain

import android.graphics.Bitmap
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Pixel-detected straight (or gently tilted) grid borders of a printed school timetable or
 * bell timing table, expressed in the coordinate system of the upright OCR bitmap.
 *
 * [tiltSlope] is `dx / dy` for vertical lines (and `-dy / dx` for horizontal lines), measured
 * relative to the image center `(width / 2, height / 2)` so slight 1°–3° camera tilt still locks
 * every cell cleanly.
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
    val columnInternalHorizontalCoverage: List<Float> = emptyList(),
    val tiltSlope: Float = 0f
) {
    val hasUsableTimetableColumns: Boolean
        get() = verticalLines.size >= 8

    val hasUsableTimetableRows: Boolean
        get() = horizontalLines.size >= 6

    val hasUsableBellRowDividers: Boolean
        get() = horizontalLines.size >= 6

    /** X position of vertical border [centerX] evaluated at row coordinate [y]. */
    fun verticalBorderXAt(centerX: Int, y: Double): Double {
        if (tiltSlope == 0f) return centerX.toDouble()
        return centerX + (y - height / 2.0) * tiltSlope
    }

    /** Y position of horizontal border [centerY] evaluated at column coordinate [x]. */
    fun horizontalBorderYAt(centerY: Int, x: Double): Double {
        if (tiltSlope == 0f) return centerY.toDouble()
        return centerY - (x - width / 2.0) * tiltSlope
    }
}

/**
 * Pure-Kotlin straight & gently-tilted table-line detector using local-contrast dark-pixel
 * longest-run projections across small candidate tilt angles (-2.5°..+2.5°).
 * Isolates real printed borders while ignoring bold text characters and uneven paper shadows.
 */
object TableGridDetector {

    private const val MAX_ANALYSIS_EDGE = 720
    private val CANDIDATE_SLOPES = floatArrayOf(0f, -0.011f, 0.011f, -0.022f, 0.022f, -0.035f, 0.035f, -0.050f, 0.050f)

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
        // Adjust slope if aspect rounding changed scaleX/scaleY slightly
        val adjustedSlope = (smallGrid.tiltSlope * (scaleX / scaleY)).toFloat()

        return DetectedTableGrid(
            width = origW,
            height = origH,
            verticalLines = smallGrid.verticalLines.map { (it * scaleX).roundToInt().coerceIn(0, origW) },
            horizontalLines = smallGrid.horizontalLines.map { (it * scaleY).roundToInt().coerceIn(0, origH) },
            columnInternalHorizontalCoverage = smallGrid.columnInternalHorizontalCoverage,
            tiltSlope = adjustedSlope
        )
    }

    /**
     * Pure JVM-testable luminance-array grid border detector supporting slight camera tilt.
     */
    internal fun detectFromLuminance(width: Int, height: Int, luma: IntArray): DetectedTableGrid {
        if (width < 30 || height < 30 || luma.size != width * height) {
            return DetectedTableGrid(width, height)
        }

        // Local-contrast thresholding via 1D sliding window background estimate so shadowed paper
        // corners don't hide faint borders or trigger false dark bands.
        val avgLuma = luma.average()
        val darkCutoff = (avgLuma - 30.0).coerceIn(85.0, 178.0).roundToInt()
        val isDark = buildLocalDarkMask(width, height, luma, darkCutoff)

        var bestVLines = emptyList<Int>()
        var bestHLines = emptyList<Int>()
        var bestSlope = 0f
        var bestCombinedScore = -1

        val vMergeDist = maxOf(4, (width * 0.018).roundToInt())
        val hMergeDist = maxOf(4, (height * 0.018).roundToInt())
        val minVerticalRun = (height * 0.38).roundToInt().coerceAtLeast(18)
        val minHorizontalRun = (width * 0.38).roundToInt().coerceAtLeast(18)

        for (slope in CANDIDATE_SLOPES) {
            val vCand = findVerticalLineCandidates(width, height, isDark, slope, minVerticalRun)
            val hCand = findHorizontalLineCandidates(width, height, isDark, slope, minHorizontalRun)
            val vLines = mergeLinePeaks(vCand, vMergeDist)
            val hLines = mergeLinePeaks(hCand, hMergeDist)

            // Favor crisp border counts + long continuous runs; slight preference for 0° on ties
            val vRunSum = vCand.sumOf { it.second } / (vCand.size.coerceAtLeast(1))
            val hRunSum = hCand.sumOf { it.second } / (hCand.size.coerceAtLeast(1))
            val score = vLines.size * 120 + hLines.size * 120 + vRunSum + hRunSum +
                if (slope == 0f) 15 else 0

            if (score > bestCombinedScore) {
                bestCombinedScore = score
                bestVLines = vLines
                bestHLines = hLines
                bestSlope = slope
            }
        }

        // Measure internal horizontal line crossing coverage inside each column interval
        val colCoverage = computeColumnInternalCoverage(
            width = width,
            height = height,
            isDark = isDark,
            vLines = bestVLines,
            hLines = bestHLines,
            slope = bestSlope
        )

        return DetectedTableGrid(
            width = width,
            height = height,
            verticalLines = bestVLines,
            horizontalLines = bestHLines,
            columnInternalHorizontalCoverage = colCoverage,
            tiltSlope = bestSlope
        )
    }

    private fun buildLocalDarkMask(
        width: Int,
        height: Int,
        luma: IntArray,
        globalDarkCutoff: Int
    ): BooleanArray {
        val radius = 14
        val rowLocalBg = IntArray(width * height)
        val prefix = IntArray(width + 1)
        for (y in 0 until height) {
            val off = y * width
            prefix[0] = 0
            for (x in 0 until width) {
                prefix[x + 1] = prefix[x] + luma[off + x]
            }
            for (x in 0 until width) {
                val l = (x - radius).coerceAtLeast(0)
                val r = (x + radius + 1).coerceAtMost(width)
                rowLocalBg[off + x] = (prefix[r] - prefix[l]) / (r - l).coerceAtLeast(1)
            }
        }

        val colLocalBg = IntArray(width * height)
        val vPrefix = IntArray(height + 1)
        for (x in 0 until width) {
            vPrefix[0] = 0
            for (y in 0 until height) {
                vPrefix[y + 1] = vPrefix[y] + luma[y * width + x]
            }
            for (y in 0 until height) {
                val t = (y - radius).coerceAtLeast(0)
                val b = (y + radius + 1).coerceAtMost(height)
                colLocalBg[y * width + x] = (vPrefix[b] - vPrefix[t]) / (b - t).coerceAtLeast(1)
            }
        }

        return BooleanArray(width * height) { idx ->
            val px = luma[idx]
            val localRef = maxOf(rowLocalBg[idx], colLocalBg[idx])
            px < localRef - 13 || (px < globalDarkCutoff && px < localRef - 8)
        }
    }

    private fun findVerticalLineCandidates(
        width: Int,
        height: Int,
        isDark: BooleanArray,
        slope: Float,
        minVerticalRun: Int
    ): List<Pair<Int, Int>> {
        val halfH = height / 2f
        val candidates = mutableListOf<Pair<Int, Int>>()
        for (x0 in 1 until width - 1) {
            var run = 0
            var gap = 0
            var bestRun = 0
            for (y in 0 until height) {
                val x = (x0 + (y - halfH) * slope).roundToInt()
                if (x !in 1 until width - 1) {
                    gap++
                    if (gap > 2) {
                        run = 0
                        gap = 0
                    }
                    continue
                }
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
                candidates.add(x0 to bestRun)
            }
        }
        return candidates
    }

    private fun findHorizontalLineCandidates(
        width: Int,
        height: Int,
        isDark: BooleanArray,
        slope: Float,
        minHorizontalRun: Int
    ): List<Pair<Int, Int>> {
        val halfW = width / 2f
        val candidates = mutableListOf<Pair<Int, Int>>()
        for (y0 in 1 until height - 1) {
            var run = 0
            var gap = 0
            var bestRun = 0
            for (x in 0 until width) {
                val y = (y0 - (x - halfW) * slope).roundToInt()
                if (y !in 1 until height - 1) {
                    gap++
                    if (gap > 2) {
                        run = 0
                        gap = 0
                    }
                    continue
                }
                val hit = isDark[y * width + x] ||
                    isDark[(y - 1) * width + x] ||
                    isDark[(y + 1) * width + x]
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
                candidates.add(y0 to bestRun)
            }
        }
        return candidates
    }

    private fun computeColumnInternalCoverage(
        width: Int,
        height: Int,
        isDark: BooleanArray,
        vLines: List<Int>,
        hLines: List<Int>,
        slope: Float
    ): List<Float> {
        val colCoverage = mutableListOf<Float>()
        if (vLines.size < 2 || hLines.size < 4) return colCoverage

        val halfW = width / 2f
        val halfH = height / 2f
        val interiorHLines = hLines.subList(2.coerceAtMost(hLines.lastIndex), hLines.lastIndex)

        for (i in 0 until vLines.lastIndex) {
            val leftCenter = vLines[i]
            val rightCenter = vLines[i + 1]
            val colW = (rightCenter - leftCenter).coerceAtLeast(1)
            if (interiorHLines.isEmpty() || colW < 6) {
                colCoverage.add(1f)
                continue
            }
            val pad = (colW * 0.18).roundToInt().coerceAtLeast(1)
            var crossedCount = 0
            for (hy0 in interiorHLines) {
                val leftAtY = (leftCenter + (hy0 - halfH) * slope).roundToInt()
                val rightAtY = (rightCenter + (hy0 - halfH) * slope).roundToInt()
                val xStart = (leftAtY + pad).coerceIn(0, width - 1)
                val xEnd = (rightAtY - pad).coerceIn(xStart + 1, width)
                val span = (xEnd - xStart).coerceAtLeast(1)

                var darkHits = 0
                for (x in xStart until xEnd) {
                    val hy = (hy0 - (x - halfW) * slope).roundToInt()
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
                if (darkHits >= span * 0.50) {
                    crossedCount++
                }
            }
            colCoverage.add(crossedCount.toFloat() / interiorHLines.size.toFloat())
        }
        return colCoverage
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
