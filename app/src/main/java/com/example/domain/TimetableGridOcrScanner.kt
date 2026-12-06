package com.example.domain

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * 100% offline on-device OCR scanner for printed weekly timetable grids (Mon–Sat x I–VIII).
 * Performs EXIF-aware bitmap loading, optional user rotation/crop, multi-angle bitmap auto-rotation
 * for sideways portrait photos, straight table-border detection, and border-aware word extraction
 * so adjacent columns never fuse together.
 */
object TimetableGridOcrScanner {

    suspend fun scanImageUri(
        context: Context,
        uri: Uri,
        rotationDegrees: Int = 0,
        cropRect: NormalizedCropRect? = null
    ): TimetableGridParseResult {
        val baseBitmap = try {
            BitmapScanUtils.loadUprightBitmap(context, uri, maxEdgePx = 1800)
        } catch (e: Exception) {
            return TimetableGridParseResult(
                success = false,
                errorMessage = "Could not open image: ${e.message}"
            )
        } ?: return TimetableGridParseResult(
            success = false,
            errorMessage = "Could not decode image. Please pick another timetable photo."
        )

        val workingBitmap = try {
            BitmapScanUtils.applyRotationAndCrop(baseBitmap, rotationDegrees, cropRect)
        } finally {
            if (rotationDegrees % 360 != 0 || (cropRect != null && !cropRect.isFullImage)) {
                baseBitmap.recycle()
            }
        }

        val allowAutoRotate = (BitmapScanUtils.normalizeRotationDegrees(rotationDegrees) == 0 &&
            (cropRect == null || cropRect.isFullImage))

        return try {
            scanBitmap(
                bitmap = workingBitmap,
                baseRotationDegrees = BitmapScanUtils.normalizeRotationDegrees(rotationDegrees),
                allowAutoRotate = allowAutoRotate
            )
        } finally {
            workingBitmap.recycle()
        }
    }

    suspend fun scanBitmap(
        bitmap: Bitmap,
        baseRotationDegrees: Int = 0,
        allowAutoRotate: Boolean = false
    ): TimetableGridParseResult {
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        return try {
            if (!allowAutoRotate) {
                runSinglePass(recognizer, bitmap, baseRotationDegrees)
            } else {
                // Portrait photos of landscape timetables are rotated 90° or 270°; try sideways first.
                val candidateAngles = if (bitmap.height > bitmap.width * 1.12) {
                    listOf(270, 90, 0, 180)
                } else {
                    listOf(0, 180, 90, 270)
                }

                var bestResult: TimetableGridParseResult? = null
                var bestScore = Int.MIN_VALUE

                for (deltaDeg in candidateAngles) {
                    val rotated = if (deltaDeg == 0) {
                        bitmap
                    } else {
                        BitmapScanUtils.rotateBitmap(bitmap, deltaDeg)
                    }
                    val totalDeg = BitmapScanUtils.normalizeRotationDegrees(baseRotationDegrees + deltaDeg)
                    val res = try {
                        runSinglePass(recognizer, rotated, totalDeg)
                    } finally {
                        if (rotated !== bitmap) rotated.recycle()
                    }

                    val score = scoreCandidate(res)
                    if (score > bestScore) {
                        bestScore = score
                        bestResult = res
                    }
                    // High-confidence early exit avoids unnecessary extra ML Kit passes
                    val populatedCols = (0 until 8).count { col ->
                        res.grid.values.any { row -> row.getOrNull(col).orEmpty().isNotBlank() }
                    }
                    if (res.success && res.detectedClassCount >= 14 && populatedCols >= 6 && res.warnings.isEmpty()) {
                        break
                    }
                }

                bestResult ?: TimetableGridParseResult(
                    success = false,
                    errorMessage = "Could not read timetable grid from image."
                )
            }
        } finally {
            recognizer.close()
        }
    }

    private suspend fun runSinglePass(
        recognizer: TextRecognizer,
        bitmap: Bitmap,
        totalRotationDegrees: Int
    ): TimetableGridParseResult {
        val enhanced = BitmapScanUtils.enhanceForOcr(bitmap)
        return try {
            val detectedGrid = TableGridDetector.detectFromBitmap(enhanced)
            val inputImage = InputImage.fromBitmap(enhanced, 0)

            val extracted = suspendCancellableCoroutine<Result<List<OcrBoxPiece>>> { cont ->
                recognizer.process(inputImage)
                    .addOnSuccessListener { visionText ->
                        val pieces = extractBoxPieces(visionText, detectedGrid)
                        if (cont.isActive) cont.resume(Result.success(pieces))
                    }
                    .addOnFailureListener { err ->
                        if (cont.isActive) cont.resume(Result.failure(err))
                    }
            }

            extracted.fold(
                onSuccess = { pieces ->
                    TimetableGridParser.parseOcrPieces(pieces, detectedGrid).copy(
                        scanEngineLabel = "Offline OCR",
                        appliedRotationDegrees = totalRotationDegrees
                    )
                },
                onFailure = { err ->
                    TimetableGridParseResult(
                        success = false,
                        errorMessage = "Offline timetable scan failed: ${err.message}",
                        scanEngineLabel = "Offline OCR",
                        appliedRotationDegrees = totalRotationDegrees
                    )
                }
            )
        } finally {
            enhanced.recycle()
        }
    }

    private fun scoreCandidate(res: TimetableGridParseResult): Int {
        if (!res.success) return -1000 + res.rawOcrLines.size
        var score = TimetableGridParser.scoreParseResult(res)
        if (res.detectedHeaderTitle != null) score += 10
        return score
    }

    /**
     * Converts ML Kit text blocks into word-level [OcrBoxPiece]s, strictly refusing to merge
     * adjacent tokens across table column borders or wide inter-column gaps.
     */
    private fun extractBoxPieces(visionText: Text, detectedGrid: DetectedTableGrid): List<OcrBoxPiece> {
        val vLines = detectedGrid.verticalLines
        val result = mutableListOf<OcrBoxPiece>()

        for (block in visionText.textBlocks) {
            for (line in block.lines) {
                val elements = line.elements.filter { it.boundingBox != null && it.text.isNotBlank() }
                if (elements.size <= 1) {
                    val box = line.boundingBox
                    if (box != null && line.text.isNotBlank()) {
                        result.add(OcrBoxPiece(line.text.trim(), box.left, box.top, box.right, box.bottom))
                    }
                    continue
                }

                val avgCharWidth = elements.map { elem ->
                    val b = elem.boundingBox!!
                    val len = elem.text.length.coerceAtLeast(1)
                    val span = maxOf(b.width(), b.height()).toDouble()
                    (span / len).coerceAtLeast(4.0)
                }.average()

                val lineBox = line.boundingBox
                val isVerticalLine = lineBox != null && lineBox.height() > lineBox.width() * 1.4

                val sortedElems = if (isVerticalLine) {
                    elements.sortedBy { it.boundingBox!!.top }
                } else {
                    elements.sortedBy { it.boundingBox!!.left }
                }

                val groups = mutableListOf<MutableList<Text.Element>>()
                for (elem in sortedElems) {
                    val prevGroup = groups.lastOrNull()
                    val prevBox = prevGroup?.lastOrNull()?.boundingBox
                    val curBox = elem.boundingBox!!
                    val gap = if (prevBox == null) {
                        0.0
                    } else if (isVerticalLine) {
                        (curBox.top - prevBox.bottom).toDouble()
                    } else {
                        (curBox.left - prevBox.right).toDouble()
                    }

                    val midY = ((prevBox?.centerY() ?: curBox.centerY()) + curBox.centerY()) / 2.0
                    val crossesVerticalBorder = !isVerticalLine && prevBox != null && vLines.any { vx ->
                        val borderX = detectedGrid.verticalBorderXAt(vx, midY)
                        borderX > prevBox.right - 2.0 && borderX < curBox.left + 2.0
                    }

                    // Tight threshold (0.72 * avgCharWidth) prevents adjacent cell words like
                    // "COMPUTER" (Period I) + "COMPUTER" (Period II) from fusing into one box.
                    if (prevGroup != null && !crossesVerticalBorder && gap < avgCharWidth * 0.72) {
                        prevGroup.add(elem)
                    } else {
                        groups.add(mutableListOf(elem))
                    }
                }

                for (group in groups) {
                    val text = group.joinToString(" ") { it.text.trim() }.trim()
                    if (text.isEmpty()) continue
                    val left = group.minOf { it.boundingBox!!.left }
                    val top = group.minOf { it.boundingBox!!.top }
                    val right = group.maxOf { it.boundingBox!!.right }
                    val bottom = group.maxOf { it.boundingBox!!.bottom }
                    result.add(OcrBoxPiece(text, left, top, right, bottom))
                }
            }
        }
        return result
    }
}
