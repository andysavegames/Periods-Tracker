package com.example.data

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.domain.ModularBackupArchiver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import java.util.concurrent.TimeUnit

/**
 * Periodic WorkManager worker that creates offline modular ZIP backups
 * according to the user's chosen duration (Daily, Weekly, or Monthly).
 */
class AutoBackupWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val store = AutoBackupStore(applicationContext)
        val config = store.getConfig()
        if (!config.enabled) {
            return Result.success()
        }

        val outcome = AutoBackupManager.runBackupNow(
            context = applicationContext,
            force = false
        )
        return if (outcome.isSuccess) {
            Result.success()
        } else if (runAttemptCount < 2) {
            Result.retry()
        } else {
            Result.failure()
        }
    }
}

/**
 * Coordinates WorkManager scheduling, atomic local ZIP storage, retention pruning,
 * and optional zero-permission SAF folder mirroring for Period Timer auto-backups.
 */
object AutoBackupManager {

    private const val WORK_NAME = "period_timer_periodic_auto_backup"
    private const val BACKUP_DIR_NAME = "auto_backups"

    fun backupDirectory(context: Context): File {
        return File(context.filesDir, BACKUP_DIR_NAME).apply { mkdirs() }
    }

    fun syncSchedule(context: Context, config: AutoBackupConfig) {
        val workManager = WorkManager.getInstance(context)
        if (!config.enabled) {
            workManager.cancelUniqueWork(WORK_NAME)
            return
        }

        val constraints = Constraints.Builder()
            .setRequiresStorageNotLow(true)
            .build()

        val initialDelayMs = AutoBackupStore.initialDelayMillis(config, System.currentTimeMillis())
        val request = PeriodicWorkRequestBuilder<AutoBackupWorker>(
            config.frequency.intervalDays,
            TimeUnit.DAYS
        )
            .setConstraints(constraints)
            .apply {
                if (initialDelayMs > 0L) {
                    setInitialDelay(initialDelayMs, TimeUnit.MILLISECONDS)
                }
            }
            .build()

        workManager.enqueueUniquePeriodicWork(
            WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            request
        )
    }

    suspend fun runBackupNow(
        context: Context,
        force: Boolean = true
    ): kotlin.Result<AutoBackupRecord> = withContext(Dispatchers.IO) {
        val store = AutoBackupStore(context)
        val config = store.getConfig()
        val nowMillis = System.currentTimeMillis()

        if (!force && !AutoBackupStore.isBackupDue(config, nowMillis)) {
            val latest = listSavedAutoBackups(context).firstOrNull()
            if (latest != null) {
                return@withContext kotlin.Result.success(latest)
            }
        }

        return@withContext runCatching {
            val repo = TimetableRepository(context)
            val snapshot = repo.getSnapshot()
            val modules = config.selectedModules
            val zipBytes = ModularBackupArchiver.createBackupZipBytes(
                data = snapshot,
                selectedModules = modules,
                exportDate = LocalDate.now()
            )

            val fileName = AutoBackupStore.autoBackupFileName(nowMillis, config.frequency)
            val dir = backupDirectory(context)
            val tempFile = File(dir, "$fileName.tmp")
            val finalFile = File(dir, fileName)
            tempFile.writeBytes(zipBytes)
            if (!tempFile.renameTo(finalFile)) {
                finalFile.writeBytes(zipBytes)
                tempFile.delete()
            }
            finalFile.setLastModified(nowMillis)

            // Prune older snapshots beyond the configured retention cap
            val allRecords = listSavedAutoBackups(context)
            AutoBackupStore.selectFilesToPrune(allRecords, config.keepCount).forEach { old ->
                runCatching { File(old.filePath).delete() }
            }

            // Optional mirror copy into user-picked SAF folder (zero storage permissions needed)
            var mirrorWarning: String? = null
            val customUriRaw = config.customFolderUri
            if (!customUriRaw.isNullOrBlank()) {
                val mirrorOutcome = writeCopyToSafTree(context, Uri.parse(customUriRaw), fileName, zipBytes)
                if (mirrorOutcome.isFailure) {
                    mirrorWarning = "Saved in app storage, but could not copy to selected folder. Re-select folder if moved."
                }
            }

            store.updateConfig { current ->
                current.copy(
                    lastBackupEpochMillis = nowMillis,
                    lastBackupFileName = fileName,
                    lastBackupError = mirrorWarning
                )
            }

            AutoBackupRecord(
                fileName = fileName,
                filePath = finalFile.absolutePath,
                createdAtMillis = nowMillis,
                sizeBytes = finalFile.length()
            )
        }.onFailure { err ->
            runCatching {
                store.updateConfig { current ->
                    current.copy(lastBackupError = err.message ?: "Auto-backup failed.")
                }
            }
        }
    }

    fun listSavedAutoBackups(context: Context): List<AutoBackupRecord> {
        val dir = backupDirectory(context)
        return dir.listFiles()
            ?.filter { it.isFile && it.name.endsWith(".zip", ignoreCase = true) }
            ?.map { file ->
                AutoBackupRecord(
                    fileName = file.name,
                    filePath = file.absolutePath,
                    createdAtMillis = file.lastModified(),
                    sizeBytes = file.length()
                )
            }
            ?.sortedByDescending { it.createdAtMillis }
            .orEmpty()
    }

    fun readAutoBackupBytes(context: Context, fileName: String): ByteArray? {
        val safeName = File(fileName).name
        val target = File(backupDirectory(context), safeName)
        return if (target.isFile) runCatching { target.readBytes() }.getOrNull() else null
    }

    fun deleteAutoBackup(context: Context, fileName: String): Boolean {
        val safeName = File(fileName).name
        val target = File(backupDirectory(context), safeName)
        return target.isFile && target.delete()
    }

    private fun writeCopyToSafTree(
        context: Context,
        treeUri: Uri,
        fileName: String,
        bytes: ByteArray
    ): kotlin.Result<Unit> = runCatching {
        val docId = DocumentsContract.getTreeDocumentId(treeUri)
        val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
        val createdUri = DocumentsContract.createDocument(
            context.contentResolver,
            parentDocUri,
            "application/zip",
            fileName
        ) ?: error("Unable to create backup file in chosen folder.")
        context.contentResolver.openOutputStream(createdUri)?.use { out ->
            out.write(bytes)
        } ?: error("Unable to write to chosen folder.")
    }
}
