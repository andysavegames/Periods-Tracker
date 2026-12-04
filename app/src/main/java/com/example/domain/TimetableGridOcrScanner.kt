package com.example.domain

import android.content.Context
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * 100% offline on-device OCR scanner for printed weekly timetable grids (Mon–Sat x I–VIII).
 * Uses bundled ML Kit Text Recognition and splits wide multi-column lines into individual
 * column tokens using bounding-box gap detection before passing boxes to [TimetableGridParser].
 */
object TimetableGridOcrScanner {

    suspend fun scanImageUri(context: Context, uri: Uri): TimetableGridParseResult {
        val image = try {
            InputImage.fromFilePath(context, uri)
        } catch (e: Exception) {
            return TimetableGridParseResult(
                success = false,
                errorMessage = "Could not open image: ${e.message}"
            )
        }

        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        return try {
            val extracted = suspendCancellableCoroutine<Result<List<OcrBoxPiece>>> { cont ->
                recognizer.process(image)
                    .addOnSuccessListener { visionText ->
                        val pieces = extractBoxPieces(visionText)
                        if (cont.isActive) cont.resume(Result.success(pieces))
                    }
                    .addOnFailureListener { err ->
                        if (cont.isActive) cont.resume(Result.failure(err))
                    }
            }
            extracted.fold(
                onSuccess = { pieces -> TimetableGridParser.parseOcrPieces(pieces) },
                onFailure = { err ->
                    TimetableGridParseResult(
                        success = false,
                        errorMessage = "Offline timetable scan failed: ${err.message}"
                    )
                }
            )
        } finally {
            recognizer.close()
        }
    }

    /**
     * Converts ML Kit text blocks into 2D [OcrBoxPiece]s, automatically splitting lines that
     * span across table column boundaries (detected by horizontal gaps between word elements).
     */
    private fun extractBoxPieces(visionText: Text): List<OcrBoxPiece> {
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

                // Estimate average character width in this line to spot inter-column whitespace gaps
                val avgCharWidth = elements.map { elem ->
                    val b = elem.boundingBox!!
                    val len = elem.text.length.coerceAtLeast(1)
                    val span = maxOf(b.width(), b.height()).toDouble()
                    (span / len).coerceAtLeast(4.0)
                }.average()

                // Determine primary reading axis of this line (horizontal vs vertical if rotated 90°)
                val lineBox = line.boundingBox
                val isVerticalLine = lineBox != null && lineBox.height() > lineBox.width() * 1.4

                val sortedElems = if (isVerticalLine) {
                    elements.sortedBy { it.boundingBox!!.top }
                } else {
                    elements.sortedBy { it.boundingBox!!.left }
                }

                // Group consecutive elements that belong to the same cell; split on wide column gaps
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

                    if (prevGroup != null && gap < avgCharWidth * 1.65) {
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
