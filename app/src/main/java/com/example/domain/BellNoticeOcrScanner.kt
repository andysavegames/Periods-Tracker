package com.example.domain

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * 100% offline on-device OCR scanner powered by bundled ML Kit Text Recognition.
 * Uses EXIF-aware bitmap decoding, pixel-level horizontal row border detection,
 * optional user rotation/crop, and multi-angle auto-rotation fallback.
 */
object BellNoticeOcrScanner {

    suspend fun scanImageUri(
        context: Context,
        uri: Uri,
        includeSnackBreak: Boolean = false,
        rotationDegrees: Int = 0,
        cropRect: NormalizedCropRect? = null
    ): BellNoticeParseResult {
        val baseBitmap = try {
            BitmapScanUtils.loadUprightBitmap(context, uri, maxEdgePx = 1800)
        } catch (e: Exception) {
            return BellNoticeParseResult(
                success = false,
                includeSnackBreak = includeSnackBreak,
                errorMessage = "Could not open image: ${e.message}"
            )
        } ?: return BellNoticeParseResult(
            success = false,
            includeSnackBreak = includeSnackBreak,
            errorMessage = "Could not decode image. Please pick another bell timing photo."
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
                includeSnackBreak = includeSnackBreak,
                baseRotationDegrees = BitmapScanUtils.normalizeRotationDegrees(rotationDegrees),
                allowAutoRotate = allowAutoRotate
            )
        } finally {
            workingBitmap.recycle()
        }
    }

    suspend fun scanBitmap(
        bitmap: Bitmap,
        includeSnackBreak: Boolean = false,
        baseRotationDegrees: Int = 0,
        allowAutoRotate: Boolean = false
    ): BellNoticeParseResult {
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        return try {
            if (!allowAutoRotate) {
                runSinglePass(recognizer, bitmap, includeSnackBreak, baseRotationDegrees)
            } else {
                val angles = listOf(0, 90, 270, 180)
                var bestResult: BellNoticeParseResult? = null
                var bestScore = Int.MIN_VALUE

                for (deltaDeg in angles) {
                    val rotated = if (deltaDeg == 0) {
                        bitmap
                    } else {
                        BitmapScanUtils.rotateBitmap(bitmap, deltaDeg)
                    }
                    val totalDeg = BitmapScanUtils.normalizeRotationDegrees(baseRotationDegrees + deltaDeg)
                    val res = try {
                        runSinglePass(recognizer, rotated, includeSnackBreak, totalDeg)
                    } finally {
                        if (rotated !== bitmap) rotated.recycle()
                    }
                    val score = scoreCandidate(res)
                    if (score > bestScore) {
                        bestScore = score
                        bestResult = res
                    }
                    val periodCount = res.allDetectedSlots.count { it.k != null }
                    if (res.success && periodCount >= 7) {
                        break
                    }
                }

                bestResult ?: BellNoticeParseResult(
                    success = false,
                    includeSnackBreak = includeSnackBreak,
                    errorMessage = "Could not read bell timings from image."
                )
            }
        } finally {
            recognizer.close()
        }
    }

    private suspend fun runSinglePass(
        recognizer: TextRecognizer,
        bitmap: Bitmap,
        includeSnackBreak: Boolean,
        totalRotationDegrees: Int
    ): BellNoticeParseResult {
        val enhanced = BitmapScanUtils.enhanceForOcr(bitmap)
        return try {
            val detectedGrid = TableGridDetector.detectFromBitmap(enhanced)
            val inputImage = InputImage.fromBitmap(enhanced, 0)

            val pieces = suspendCancellableCoroutine<Result<List<OcrTextPiece>>> { cont ->
                recognizer.process(inputImage)
                    .addOnSuccessListener { visionText ->
                        val collected = mutableListOf<OcrTextPiece>()
                        for (block in visionText.textBlocks) {
                            for (line in block.lines) {
                                val box = line.boundingBox
                                if (box != null) {
                                    collected.add(
                                        OcrTextPiece(
                                            text = line.text,
                                            left = box.left,
                                            top = box.top,
                                            bottom = box.bottom,
                                            right = box.right
                                        )
                                    )
                                } else {
                                    val fallbackTop = collected.size * 20
                                    collected.add(
                                        OcrTextPiece(
                                            text = line.text,
                                            left = 0,
                                            top = fallbackTop,
                                            bottom = fallbackTop + 18,
                                            right = (line.text.length * 8).coerceAtLeast(10)
                                        )
                                    )
                                }
                            }
                        }
                        if (cont.isActive) cont.resume(Result.success(collected))
                    }
                    .addOnFailureListener { err ->
                        if (cont.isActive) cont.resume(Result.failure(err))
                    }
            }

            pieces.fold(
                onSuccess = { extracted ->
                    BellNoticeParser.parseOcrPieces(
                        pieces = extracted,
                        includeSnackBreak = includeSnackBreak,
                        horizontalDividers = detectedGrid.horizontalLines
                    ).copy(
                        scanEngineLabel = "Offline OCR",
                        appliedRotationDegrees = totalRotationDegrees
                    )
                },
                onFailure = { err ->
                    BellNoticeParseResult(
                        success = false,
                        includeSnackBreak = includeSnackBreak,
                        errorMessage = "Offline text scan failed: ${err.message}",
                        scanEngineLabel = "Offline OCR",
                        appliedRotationDegrees = totalRotationDegrees
                    )
                }
            )
        } finally {
            enhanced.recycle()
        }
    }

    private fun scoreCandidate(res: BellNoticeParseResult): Int {
        if (!res.success) return -1000 + res.allDetectedSlots.size * 10
        val periodCount = res.allDetectedSlots.count { it.k != null }
        val hasP1 = if (res.allDetectedSlots.any { it.k == 0 }) 30 else 0
        return periodCount * 20 + res.allDetectedSlots.size * 6 + hasP1 - res.warnings.size * 10
    }
}
