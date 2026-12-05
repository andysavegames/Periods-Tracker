package com.example.domain

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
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
        val apkFilePath: String,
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
    val apkFilePath: String,
    val displayLocation: String,
    val totalBytes: Long
)

sealed interface ApkInstallLaunchResult {
    data object Launched : ApkInstallLaunchResult
    data object NeedsUnknownSourcesPermission : ApkInstallLaunchResult
    data class Failed(val message: String) : ApkInstallLaunchResult
}

/**
 * Streams a GitHub Release APK directly into an app-private FileProvider-backed `updates/`
 * cache directory, reporting live progress, supporting instant cancellation, and handing off
 * directly to Android's native Package Installer (prompting for "Install unknown apps"
 * permission when needed).
 */
object ApkUpdateDownloader {

    private const val MAX_REDIRECTS = 5
    private const val BUFFER_SIZE = 8 * 1024
    private const val PROGRESS_EMIT_INTERVAL_MS = 100L
    private const val APK_MIME_TYPE = "application/vnd.android.package-archive"
    private const val UPDATES_DIR_NAME = "updates"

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
     * Sanitizes a release APK file name so it is always safe for filesystem storage.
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
     * Returns true if the user has already allowed Period Timer to install APKs via
     * Android's "Install unknown apps" setting.
     */
    fun canRequestPackageInstalls(context: Context): Boolean {
        return runCatching {
            context.packageManager.canRequestPackageInstalls()
        }.getOrDefault(false)
    }

    /**
     * Builds the system settings Intent for enabling "Allow from this source" for Period Timer.
     */
    fun createUnknownAppSourcesSettingsIntent(context: Context): Intent {
        return Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}")
        )
    }

    /**
     * Downloads an APK over HTTPS on Dispatchers.IO into `cacheDir/updates/` (exposed cleanly
     * via FileProvider) while emitting live progress callbacks. Deletes any incomplete file if
     * cancelled or if an error occurs.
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
        val updatesDir = File(context.cacheDir, UPDATES_DIR_NAME).apply { mkdirs() }
        // Clean out older cached APKs so storage never grows across releases
        updatesDir.listFiles()?.forEach { existing ->
            if (existing.isFile && existing.name.endsWith(".apk", ignoreCase = true)) {
                runCatching { existing.delete() }
            }
        }

        val targetFile = File(updatesDir, safeName)
        var connection: HttpURLConnection? = null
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

            var downloaded = 0L
            var lastEmitTime = 0L

            connection.inputStream.use { input ->
                FileOutputStream(targetFile).use { out ->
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

            if (!targetFile.exists() || targetFile.length() <= 0L) {
                return@withContext Result.failure(
                    IllegalStateException("Downloaded APK file was empty.")
                )
            }

            val finalTotal = if (totalBytes > 0L) totalBytes else downloaded
            onProgress(downloaded, finalTotal)
            completedCleanly = true

            Result.success(
                ApkDownloadOutcome(
                    apkFilePath = targetFile.absolutePath,
                    displayLocation = "Ready for direct install",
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
                runCatching { if (targetFile.exists()) targetFile.delete() }
            }
        }
    }

    /**
     * Launches Android's native Package Installer directly for the downloaded APK file.
     * Returns [ApkInstallLaunchResult.NeedsUnknownSourcesPermission] if the user first needs
     * to grant "Install unknown apps" permission for Period Timer.
     */
    fun launchApkInstaller(
        context: Context,
        apkFilePath: String
    ): ApkInstallLaunchResult {
        val apkFile = File(apkFilePath)
        if (!apkFile.exists() || apkFile.length() <= 0L) {
            return ApkInstallLaunchResult.Failed("Downloaded APK file could not be found. Please download again.")
        }

        if (!canRequestPackageInstalls(context)) {
            return ApkInstallLaunchResult.NeedsUnknownSourcesPermission
        }

        return runCatching {
            val contentUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile
            )
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(contentUri, APK_MIME_TYPE)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(installIntent)
            ApkInstallLaunchResult.Launched
        }.getOrElse { err ->
            ApkInstallLaunchResult.Failed("Could not open Android installer: ${err.message}")
        }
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
