package com.example.domain

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import kotlin.math.roundToInt

/**
 * Normalized [0f..1f] crop rectangle relative to the rotated preview bitmap.
 */
data class NormalizedCropRect(
    val left: Float = 0f,
    val top: Float = 0f,
    val right: Float = 1f,
    val bottom: Float = 1f
) {
    val isFullImage: Boolean
        get() = left <= 0.01f && top <= 0.01f && right >= 0.99f && bottom >= 0.99f

    fun normalized(): NormalizedCropRect {
        val l = left.coerceIn(0f, 0.85f)
        val t = top.coerceIn(0f, 0.85f)
        val r = right.coerceIn(l + 0.15f, 1f)
        val b = bottom.coerceIn(t + 0.15f, 1f)
        return NormalizedCropRect(l, t, r, b)
    }
}

/**
 * Memory-safe EXIF-aware bitmap loader, rotator, and cropper shared by the offline OCR scanners,
 * the interactive Crop & Rotate screen, and the optional Firebase AI Logic Vision scanner.
 */
object BitmapScanUtils {

    fun loadUprightBitmap(
        context: Context,
        uri: Uri,
        maxEdgePx: Int = 1800
    ): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, bounds)
        } ?: return null

        val srcW = bounds.outWidth
        val srcH = bounds.outHeight
        if (srcW <= 0 || srcH <= 0) return null

        var sampleSize = 1
        while (maxOf(srcW / sampleSize, srcH / sampleSize) > maxEdgePx * 2) {
            sampleSize *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOpts)
        } ?: return null

        val exifRotation = readExifRotationDegrees(context, uri)
        val oriented = if (exifRotation != 0) {
            rotateBitmap(decoded, exifRotation).also {
                if (it !== decoded) decoded.recycle()
            }
        } else {
            decoded
        }

        // Scale down precisely if still larger than maxEdgePx
        val longEdge = maxOf(oriented.width, oriented.height)
        if (longEdge <= maxEdgePx) return oriented
        val scale = maxEdgePx.toFloat() / longEdge.toFloat()
        val targetW = (oriented.width * scale).roundToInt().coerceAtLeast(1)
        val targetH = (oriented.height * scale).roundToInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(oriented, targetW, targetH, true)
        if (scaled !== oriented) oriented.recycle()
        return scaled
    }

    fun applyRotationAndCrop(
        source: Bitmap,
        rotationDegrees: Int = 0,
        cropRect: NormalizedCropRect? = null
    ): Bitmap {
        val normalizedDeg = normalizeRotationDegrees(rotationDegrees)
        val rotated = if (normalizedDeg != 0) {
            rotateBitmap(source, normalizedDeg)
        } else {
            source
        }

        if (cropRect == null || cropRect.isFullImage) {
            return rotated
        }

        val rect = cropRect.normalized()
        val x = (rect.left * rotated.width).roundToInt().coerceIn(0, (rotated.width - 2).coerceAtLeast(0))
        val y = (rect.top * rotated.height).roundToInt().coerceIn(0, (rotated.height - 2).coerceAtLeast(0))
        val w = ((rect.right - rect.left) * rotated.width).roundToInt()
            .coerceIn(1, (rotated.width - x).coerceAtLeast(1))
        val h = ((rect.bottom - rect.top) * rotated.height).roundToInt()
            .coerceIn(1, (rotated.height - y).coerceAtLeast(1))

        val cropped = Bitmap.createBitmap(rotated, x, y, w, h)
        if (rotated !== source) {
            rotated.recycle()
        }
        return cropped
    }

    fun rotateBitmap(source: Bitmap, degrees: Int): Bitmap {
        val normalized = normalizeRotationDegrees(degrees)
        if (normalized == 0) return source
        val matrix = Matrix().apply { postRotate(normalized.toFloat()) }
        return Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
    }

    fun normalizeRotationDegrees(degrees: Int): Int {
        val mod = degrees % 360
        return if (mod < 0) mod + 360 else mod
    }

    private fun readExifRotationDegrees(context: Context, uri: Uri): Int {
        return runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                when (ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270
                    else -> 0
                }
            } ?: 0
        }.getOrDefault(0)
    }
}
