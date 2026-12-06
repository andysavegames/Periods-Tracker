package com.example.domain

import android.content.Context
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * 100% offline on-device OCR scanner powered by bundled ML Kit Text Recognition.
 * Extracts text lines with full 2D bounding boxes (left, top, right, bottom) so tabular
 * school bell notices preserve row/column separation and auto-orient rotated photos.
 */
object BellNoticeOcrScanner {

    suspend fun scanImageUri(context: Context, uri: Uri): BellNoticeParseResult {
        val image = try {
            InputImage.fromFilePath(context, uri)
        } catch (e: Exception) {
            return BellNoticeParseResult(
                success = false,
                errorMessage = "Could not open image: ${e.message}"
            )
        }

        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        return try {
            val pieces = suspendCancellableCoroutine<Result<List<OcrTextPiece>>> { cont ->
                recognizer.process(image)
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
                onSuccess = { extracted -> BellNoticeParser.parseOcrPieces(extracted) },
                onFailure = { err ->
                    BellNoticeParseResult(
                        success = false,
                        errorMessage = "Offline text scan failed: ${err.message}"
                    )
                }
            )
        } finally {
            recognizer.close()
        }
    }
}
