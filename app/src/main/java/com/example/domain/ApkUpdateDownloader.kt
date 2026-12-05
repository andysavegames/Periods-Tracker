package com.example.domain

import android.app.DownloadManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlin.coroutines.coroutineContext

/**
 * UI state machine for in-app APK update downloads.
 */
sealed interface UpdateDownloadState {
    data object Idle : UpdateDownloadState

    data class Downloading(
        val tagName: String,
        val fileName: String,
        val downloadedBytes: Long,
        val totalBytes: Long,
        val isMinimized: Boolean = false
    ) : UpdateDownloadState {
        val progressFraction: Float?
            get() = if (totalBytes > 0L) {
                (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
            } else {
                null
            }

        val percent: Int?
            get() = progressFraction?.let { (it * 100f).toInt().coerceIn(0, 100) }
    }

    data class Completed(
        val tagName: String,
        val fileName: String,
        val totalBytes: Long,
        val savedUriString: String?,
        val savedToPublicDownloads: Boolean,
        val displayLocation: String,
        val fallbackUrl: String,
        val isMinimized: Boolean = false
    ) : UpdateDownloadState

    data class Failed(
        val tagName: String,
        val fileName: String,
        val message: String,
        val downloadUrl: String,
        val fallbackUrl: String,
        val isMinimized: Boolean = false
    ) : UpdateDownloadState
}

data class ApkDownloadOutcome(
    val savedUriString: String?,
    val savedToPublicDownloads: Boolean,
    val displayLocation: String,
    val totalBytes: Long
)

/**
 * Streams a GitHub Release APK directly into the device's Downloads folder (zero storage
 * permissions via MediaStore.Downloads on Android 10+, or app-scoped Downloads on Android 8–9),
 * reporting live progress and supporting instant cooperative cancellation.
 */
object ApkUpdateDownloader {

    private const val MAX_REDIRECTS = 5
    private const val BUFFER_SIZE = 8 * 1024
    private const val PROGRESS_EMIT_INTERVAL_MS = 100L
    private const val APK_MIME_TYPE = "application/vnd.android.package-archive"

    /**
     * Validates that the download URL uses HTTPS and points to a safe non-blank host.
     */
    fun isValidDownloadUrl(url: String): Boolean {
        val trimmed = url.trim()
        if (!trimmed.startsWith("https://", ignoreCase = true)) return false
        return runCatching {
            val parsed = URL(trimmed)
            parsed.protocol.equals("https", ignoreCase = true) && parsed.host.isNotBlank()
        }.getOrDefault(false)
    }

    /**
     * Sanitizes a release APK file name so it is always safe for MediaStore / filesystem storage.
     */
    fun sanitizeApkFileName(rawName: String?, fallbackTag: String): String {
        val base = rawName?.trim().orEmpty().ifBlank {
            val cleanTag = fallbackTag.trim().replace(Regex("[^A-Za-z0-9._-]"), "_")
            "PeriodTimer-${cleanTag.ifBlank { "update" }}.apk"
        }
        val safe = base.replace(Regex("[^A-Za-z0-9._-]"), "_")
        return if (safe.endsWith(".apk", ignoreCase = true)) safe else "$safe.apk"
    }

    /**
     * Formats byte counts into compact human-readable strings (e.g. "12.4 MB", "840 KB").
     */
    fun formatByteSize(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val kb = bytes / 1024.0
        if (kb < 1.0) return "$bytes B"
        val mb = kb / 1024.0
        if (mb < 1.0) return String.format(Locale.US, "%.0f KB", kb)
        return String.format(Locale.US, "%.1f MB", mb)
    }

    /**
     * Downloads an APK over HTTPS on Dispatchers.IO while emitting progress callbacks.
     * Cleans up any partially written MediaStore entry or file if cancelled or if an error occurs.
     */
    suspend fun downloadApk(
        context: Context,
        downloadUrl: String,
        fileName: String,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit
    ): Result<ApkDownloadOutcome> = withContext(Dispatchers.IO) {
        if (!isValidDownloadUrl(downloadUrl)) {
            return@withContext Result.failure(
                IllegalArgumentException("Only secure HTTPS download links are supported.")
            )
        }

        val safeName = sanitizeApkFileName(fileName, "update")
        var connection: HttpURLConnection? = null
        var mediaStoreUri: Uri? = null
        var legacyFile: File? = null
        var completedCleanly = false

        try {
            connection = openFollowingRedirects(downloadUrl)
            val responseCode = connection.responseCode
            if (responseCode !in 200..299) {
                return@withContext Result.failure(
                    IllegalStateException("Download server returned HTTP $responseCode.")
                )
            }

            val totalBytes = connection.contentLengthLong.takeIf { it > 0L } ?: -1L
            onProgress(0L, totalBytes)

            val outputStream: OutputStream
            val savedToPublicDownloads: Boolean
            val displayLocation: String

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val resolver = context.contentResolver
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, safeName)
                    put(MediaStore.Downloads.MIME_TYPE, APK_MIME_TYPE)
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: return@withContext Result.failure(
                        IllegalStateException("Could not create file in Downloads folder.")
                    )
                mediaStoreUri = uri
                outputStream = resolver.openOutputStream(uri)
                    ?: return@withContext Result.failure(
                        IllegalStateException("Could not open Downloads output stream.")
                    )
                savedToPublicDownloads = true
                displayLocation = "Downloads/$safeName"
            } else {
                val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
                    ?: File(context.cacheDir, "exports").apply { mkdirs() }
                if (!dir.exists()) dir.mkdirs()
                val outFile = File(dir, safeName)
                if (outFile.exists()) outFile.delete()
                legacyFile = outFile
                outputStream = FileOutputStream(outFile)
                savedToPublicDownloads = false
                displayLocation = "App Downloads/$safeName"
            }

            var downloaded = 0L
            var lastEmitTime = 0L

            connection.inputStream.use { input ->
                outputStream.use { out ->
                    val buffer = ByteArray(BUFFER_SIZE)
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = input.read(buffer)
                        if (read == -1) break
                        out.write(buffer, 0, read)
                        downloaded += read
                        val now = System.currentTimeMillis()
                        if (now - lastEmitTime >= PROGRESS_EMIT_INTERVAL_MS) {
                            lastEmitTime = now
                            onProgress(downloaded, totalBytes)
                        }
                    }
                    out.flush()
                }
            }

            coroutineContext.ensureActive()

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && mediaStoreUri != null) {
                val doneValues = ContentValues().apply {
                    put(MediaStore.Downloads.IS_PENDING, 0)
                }
                context.contentResolver.update(mediaStoreUri, doneValues, null, null)
            }

            val finalTotal = if (totalBytes > 0L) totalBytes else downloaded
            onProgress(downloaded, finalTotal)
            completedCleanly = true

            Result.success(
                ApkDownloadOutcome(
                    savedUriString = mediaStoreUri?.toString() ?: legacyFile?.toURI()?.toString(),
                    savedToPublicDownloads = savedToPublicDownloads,
                    displayLocation = displayLocation,
                    totalBytes = downloaded
                )
            )
        } catch (t: Throwable) {
            if (t is kotlinx.coroutines.CancellationException) {
                throw t
            }
            Result.failure(t)
        } finally {
            connection?.disconnect()
            if (!completedCleanly) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && mediaStoreUri != null) {
                    runCatching { context.contentResolver.delete(mediaStoreUri, null, null) }
                }
                legacyFile?.let { file ->
                    runCatching { if (file.exists()) file.delete() }
                }
            }
        }
    }

    /**
     * Opens the device's system Downloads viewer (zero restricted permissions) so the user can
     * tap the downloaded APK to install cleanly, falling back to the browser URL on older devices.
     */
    fun openDownloadedApkLocation(
        context: Context,
        savedToPublicDownloads: Boolean,
        fallbackUrl: String
    ): Result<String> {
        if (savedToPublicDownloads) {
            val downloadsIntent = Intent(DownloadManager.ACTION_VIEW_DOWNLOADS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val openedDownloads = runCatching {
                context.startActivity(downloadsIntent)
            }.isSuccess
            if (openedDownloads) {
                return Result.success("Opened Downloads folder — tap the APK to install.")
            }
        }

        if (isValidDownloadUrl(fallbackUrl)) {
            val browserIntent = Intent(Intent.ACTION_VIEW, Uri.parse(fallbackUrl)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val openedBrowser = runCatching {
                context.startActivity(browserIntent)
            }.isSuccess
            if (openedBrowser) {
                return Result.success("Opened download link in browser.")
            }
        }

        return Result.failure(
            IllegalStateException("Could not open Downloads folder or browser on this device.")
        )
    }

    private fun openFollowingRedirects(initialUrl: String): HttpURLConnection {
        var currentUrl = initialUrl
        repeat(MAX_REDIRECTS) {
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 15_000
                readTimeout = 30_000
                instanceFollowRedirects = false
                setRequestProperty("User-Agent", "PeriodTimer-Android")
                setRequestProperty("Accept", "*/*")
            }
            val code = conn.responseCode
            if (code in listOf(301, 302, 303, 307, 308)) {
                val location = conn.getHeaderField("Location")?.trim().orEmpty()
                conn.disconnect()
                if (location.isBlank()) {
                    throw IllegalStateException("Redirect location missing while downloading APK.")
                }
                val resolved = URL(URL(currentUrl), location).toString()
                if (!isValidDownloadUrl(resolved)) {
                    throw IllegalStateException("Blocked non-HTTPS redirect during APK download.")
                }
                currentUrl = resolved
            } else {
                return conn
            }
        }
        throw IllegalStateException("Too many redirects while downloading APK.")
    }
}
