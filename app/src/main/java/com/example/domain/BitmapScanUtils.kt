package com.example.domain

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.annotation.RequiresApi
import java.io.File
import java.io.InputStream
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
 * Memory-safe, format-resilient EXIF-aware bitmap loader, rotator, and cropper shared by the
 * offline OCR scanners, the interactive Crop & Rotate screen, and the optional AI Vision scanner.
 *
 * Supports JPEG, PNG, WebP, HEIC/HEIF, AVIF, and virtual/cloud Photo Picker URIs by caching picked
 * images once into app-private cache and decoding via [ImageDecoder] (API 28+, software allocator)
 * with multi-stage [BitmapFactory] + EXIF fallbacks.
 */
object BitmapScanUtils {

    private const val TAG = "BitmapScanUtils"
    private const val SCAN_CACHE_DIR = "scan_cache"
    private const val MAX_CACHED_FILES = 6

    /**
     * Copies a picked `content://` photo URI once into app-private cache so repeated reads across
     * Offline OCR, Crop & Rotate preview, Rotate & Rescan, and AI Vision never suffer from
     * Photo Picker stream exhaustion or temporary URI permission expiry.
     *
     * Falls back to returning the original [uri] if caching is not needed or cannot read the stream.
     */
    fun cachePickedPhotoUri(context: Context, uri: Uri): Uri {
        if (uri.scheme.equals("file", ignoreCase = true)) {
            val existing = uri.path?.let { File(it) }
            if (existing != null && existing.exists() && existing.length() > 0L) {
                return uri
            }
        }
        return runCatching {
            val cacheDir = File(context.cacheDir, SCAN_CACHE_DIR).apply { mkdirs() }
            pruneOldCacheFiles(cacheDir)
            val destFile = File(
                cacheDir,
                "picked_${System.currentTimeMillis()}_${uri.toString().hashCode().toUInt()}.img"
            )
            val copied = copyUriToFile(context.contentResolver, uri, destFile)
            if (copied && destFile.exists() && destFile.length() > 0L) {
                Uri.fromFile(destFile)
            } else {
                destFile.delete()
                uri
            }
        }.onFailure { err ->
            Log.w(TAG, "cachePickedPhotoUri failed for $uri: ${err.message}")
        }.getOrDefault(uri)
    }

    fun loadUprightBitmap(
        context: Context,
        uri: Uri,
        maxEdgePx: Int = 1800
    ): Bitmap? {
        val rawBitmap: Bitmap? = if (uri.scheme.equals("file", ignoreCase = true)) {
            val file = uri.path?.let { File(it) }
            if (file != null && file.exists() && file.length() > 0L) {
                decodeLocalFile(file, maxEdgePx)
            } else {
                null
            }
        } else {
            decodeContentUri(context, uri, maxEdgePx)
        }

        return rawBitmap?.let { ensureSoftwareArgb8888AndScaled(it, maxEdgePx) }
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

    /**
     * Prepares a rotated/cropped timetable or bell-notice bitmap for high-accuracy offline OCR:
     * 1. Upscales small/compressed photos (e.g. WhatsApp screenshots) so small serif class codes
     *    ("5A", "3B", "1B") are large enough for ML Kit text recognition.
     * 2. Applies an adaptive paper-white / ink-black contrast stretch via Skia ColorMatrix so
     *    dim gray paper backgrounds become crisp high-contrast sheets without amplifying noise.
     *
     * Always returns a freshly allocated ARGB_8888 bitmap (caller must recycle when done).
     */
    fun enhanceForOcr(
        source: Bitmap,
        minShortEdgePx: Int = 920,
        maxLongEdgePx: Int = 2200
    ): Bitmap {
        val srcW = source.width.coerceAtLeast(1)
        val srcH = source.height.coerceAtLeast(1)
        val shortEdge = minOf(srcW, srcH)
        val longEdge = maxOf(srcW, srcH)

        val desiredScale = if (shortEdge < minShortEdgePx) {
            val up = (minShortEdgePx.toFloat() / shortEdge.toFloat()).coerceAtMost(3.0f)
            val maxAllowed = (maxLongEdgePx.toFloat() / longEdge.toFloat()).coerceAtLeast(1.0f)
            minOf(up, maxAllowed)
        } else {
            1.0f
        }

        val targetW = (srcW * desiredScale).roundToInt().coerceAtLeast(srcW)
        val targetH = (srcH * desiredScale).roundToInt().coerceAtLeast(srcH)

        // Sample luminance percentiles to adaptively whiten gray paper without clipping clean scans
        val hist = IntArray(256)
        val stepX = (srcW / 64).coerceAtLeast(1)
        val stepY = (srcH / 64).coerceAtLeast(1)
        var totalSamples = 0
        var y = 0
        while (y < srcH) {
            var x = 0
            while (x < srcW) {
                val c = source.getPixel(x, y)
                val r = (c shr 16) and 0xFF
                val g = (c shr 8) and 0xFF
                val b = c and 0xFF
                val luma = ((77 * r + 150 * g + 29 * b) shr 8).coerceIn(0, 255)
                hist[luma]++
                totalSamples++
                x += stepX
            }
            y += stepY
        }

        val lowTarget = (totalSamples * 0.06f).roundToInt().coerceAtLeast(1)
        val highTarget = (totalSamples * 0.86f).roundToInt().coerceAtLeast(lowTarget + 1)
        var acc = 0
        var pLow = 35
        var pHigh = 235
        var foundLow = false
        for (v in 0..255) {
            acc += hist[v]
            if (!foundLow && acc >= lowTarget) {
                pLow = v
                foundLow = true
            }
            if (acc >= highTarget) {
                pHigh = v
                break
            }
        }

        val span = (pHigh - pLow).coerceAtLeast(45)
        val gain = if (pHigh < 225 || span < 175) {
            (236f / span.toFloat()).coerceIn(1.08f, 2.25f)
        } else {
            1.08f
        }
        val offset = (12f - pLow * gain).coerceIn(-210f, 30f)

        val out = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val grayMatrix = ColorMatrix().apply { setSaturation(0f) }
        val contrastMatrix = ColorMatrix(
            floatArrayOf(
                gain, 0f, 0f, 0f, offset,
                0f, gain, 0f, 0f, offset,
                0f, 0f, gain, 0f, offset,
                0f, 0f, 0f, 1f, 0f
            )
        )
        grayMatrix.postConcat(contrastMatrix)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(grayMatrix)
        }
        val srcRect = android.graphics.Rect(0, 0, srcW, srcH)
        val dstRect = android.graphics.Rect(0, 0, targetW, targetH)
        canvas.drawBitmap(source, srcRect, dstRect, paint)
        return out
    }

    private fun decodeLocalFile(file: File, maxEdgePx: Int): Bitmap? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            decodeWithImageDecoder(ImageDecoder.createSource(file), maxEdgePx)?.let { return it }
        }
        decodeFileWithBitmapFactory(file, maxEdgePx)?.let { return it }
        return null
    }

    private fun decodeContentUri(context: Context, uri: Uri, maxEdgePx: Int): Bitmap? {
        val resolver = context.contentResolver

        // Stage 1 (API 28+): ImageDecoder directly on ContentResolver (handles HEIC/AVIF/WebP + EXIF)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            decodeWithImageDecoder(ImageDecoder.createSource(resolver, uri), maxEdgePx)?.let { return it }
        }

        // Stage 2: Copy stream once to a seekable temp file and decode with ImageDecoder -> BitmapFactory
        val tempFile = runCatching {
            val cacheDir = File(context.cacheDir, SCAN_CACHE_DIR).apply { mkdirs() }
            File.createTempFile("decode_", ".img", cacheDir)
        }.getOrNull()

        if (tempFile != null) {
            try {
                if (copyUriToFile(resolver, uri, tempFile) && tempFile.length() > 0L) {
                    decodeLocalFile(tempFile, maxEdgePx)?.let { return it }
                }
            } finally {
                tempFile.delete()
            }
        }

        // Stage 3: Direct ParcelFileDescriptor fallback
        return decodeFileDescriptorFallback(resolver, uri, maxEdgePx)
    }

    @RequiresApi(Build.VERSION_CODES.P)
    private fun decodeWithImageDecoder(
        source: ImageDecoder.Source,
        maxEdgePx: Int
    ): Bitmap? = runCatching {
        ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.isMutableRequired = false
            val srcW = info.size.width
            val srcH = info.size.height
            val longEdge = maxOf(srcW, srcH)
            if (longEdge > maxEdgePx && srcW > 0 && srcH > 0) {
                val scale = maxEdgePx.toFloat() / longEdge.toFloat()
                val targetW = (srcW * scale).roundToInt().coerceAtLeast(1)
                val targetH = (srcH * scale).roundToInt().coerceAtLeast(1)
                decoder.setTargetSize(targetW, targetH)
            }
        }
    }.onFailure { err ->
        Log.w(TAG, "ImageDecoder stage failed: ${err.message}")
    }.getOrNull()

    private fun decodeFileWithBitmapFactory(file: File, maxEdgePx: Int): Bitmap? {
        val path = file.absolutePath
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        runCatching { BitmapFactory.decodeFile(path, bounds) }

        val decoded = if (bounds.outWidth > 0 && bounds.outHeight > 0) {
            var sampleSize = 1
            while (maxOf(bounds.outWidth / sampleSize, bounds.outHeight / sampleSize) > maxEdgePx * 2) {
                sampleSize *= 2
            }
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            runCatching { BitmapFactory.decodeFile(path, opts) }.getOrNull()
        } else {
            val opts = BitmapFactory.Options().apply {
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            runCatching { BitmapFactory.decodeFile(path, opts) }.getOrNull()
        } ?: return null

        val exifRotation = readExifRotationFromFile(path)
        return if (exifRotation != 0) {
            rotateBitmap(decoded, exifRotation).also {
                if (it !== decoded) decoded.recycle()
            }
        } else {
            decoded
        }
    }

    private fun decodeFileDescriptorFallback(
        resolver: ContentResolver,
        uri: Uri,
        maxEdgePx: Int
    ): Bitmap? = runCatching {
        resolver.openFileDescriptor(uri, "r")?.use { pfd ->
            val fd = pfd.fileDescriptor
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFileDescriptor(fd, null, bounds)
            val sampleSize = if (bounds.outWidth > 0 && bounds.outHeight > 0) {
                var s = 1
                while (maxOf(bounds.outWidth / s, bounds.outHeight / s) > maxEdgePx * 2) {
                    s *= 2
                }
                s
            } else {
                1
            }
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decoded = BitmapFactory.decodeFileDescriptor(fd, null, opts) ?: return@use null
            val exifRotation = readExifRotationFromUri(resolver, uri)
            if (exifRotation != 0) {
                rotateBitmap(decoded, exifRotation).also {
                    if (it !== decoded) decoded.recycle()
                }
            } else {
                decoded
            }
        }
    }.onFailure { err ->
        Log.w(TAG, "FileDescriptor decode failed for $uri: ${err.message}")
    }.getOrNull()

    private fun ensureSoftwareArgb8888AndScaled(source: Bitmap, maxEdgePx: Int): Bitmap {
        val softwareBitmap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            source.config == Bitmap.Config.HARDWARE
        ) {
            source.copy(Bitmap.Config.ARGB_8888, false).also { source.recycle() }
        } else {
            source
        }

        val longEdge = maxOf(softwareBitmap.width, softwareBitmap.height)
        if (longEdge <= maxEdgePx) return softwareBitmap
        val scale = maxEdgePx.toFloat() / longEdge.toFloat()
        val targetW = (softwareBitmap.width * scale).roundToInt().coerceAtLeast(1)
        val targetH = (softwareBitmap.height * scale).roundToInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(softwareBitmap, targetW, targetH, true)
        if (scaled !== softwareBitmap) softwareBitmap.recycle()
        return scaled
    }

    private fun copyUriToFile(resolver: ContentResolver, uri: Uri, destFile: File): Boolean {
        val inputStream = openResilientInputStream(resolver, uri) ?: return false
        return runCatching {
            inputStream.use { input ->
                destFile.outputStream().use { output ->
                    input.copyTo(output, bufferSize = 16 * 1024)
                }
            }
            destFile.length() > 0L
        }.onFailure { err ->
            Log.w(TAG, "copyUriToFile failed for $uri: ${err.message}")
        }.getOrDefault(false)
    }

    private fun openResilientInputStream(resolver: ContentResolver, uri: Uri): InputStream? {
        runCatching { resolver.openInputStream(uri) }.getOrNull()?.let { return it }
        runCatching {
            resolver.openTypedAssetFileDescriptor(uri, "image/*", null)?.createInputStream()
        }.getOrNull()?.let { return it }
        runCatching {
            resolver.openAssetFileDescriptor(uri, "r")?.createInputStream()
        }.getOrNull()?.let { return it }
        runCatching {
            resolver.openFileDescriptor(uri, "r")?.let { pfd ->
                ParcelFileDescriptor.AutoCloseInputStream(pfd)
            }
        }.getOrNull()?.let { return it }
        return null
    }

    private fun pruneOldCacheFiles(cacheDir: File) {
        runCatching {
            val files = cacheDir.listFiles()?.sortedByDescending { it.lastModified() }.orEmpty()
            if (files.size > MAX_CACHED_FILES) {
                files.drop(MAX_CACHED_FILES).forEach { it.delete() }
            }
        }
    }

    private fun readExifRotationFromFile(path: String): Int = runCatching {
        orientationToDegrees(
            ExifInterface(path).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        )
    }.getOrDefault(0)

    private fun readExifRotationFromUri(resolver: ContentResolver, uri: Uri): Int = runCatching {
        openResilientInputStream(resolver, uri)?.use { stream ->
            orientationToDegrees(
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            )
        } ?: 0
    }.getOrDefault(0)

    private fun orientationToDegrees(orientation: Int): Int = when (orientation) {
        ExifInterface.ORIENTATION_ROTATE_90 -> 90
        ExifInterface.ORIENTATION_ROTATE_180 -> 180
        ExifInterface.ORIENTATION_ROTATE_270 -> 270
        else -> 0
    }
}
