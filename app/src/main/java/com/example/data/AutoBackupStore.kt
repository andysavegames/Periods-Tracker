package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.domain.BackupModule
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.TimeUnit

private val Context.autoBackupDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "period_timer_auto_backup_prefs"
)

enum class AutoBackupFrequency(
    val id: String,
    val label: String,
    val intervalDays: Long,
    val subtitle: String
) {
    DAILY(
        id = "daily",
        label = "Daily",
        intervalDays = 1L,
        subtitle = "Every 24 hours"
    ),
    WEEKLY(
        id = "weekly",
        label = "Weekly",
        intervalDays = 7L,
        subtitle = "Every 7 days"
    ),
    MONTHLY(
        id = "monthly",
        label = "Monthly",
        intervalDays = 30L,
        subtitle = "Every 30 days"
    );

    val intervalMillis: Long
        get() = TimeUnit.DAYS.toMillis(intervalDays)

    companion object {
        fun fromId(raw: String?): AutoBackupFrequency {
            return entries.firstOrNull { it.id.equals(raw, ignoreCase = true) } ?: WEEKLY
        }
    }
}

data class AutoBackupConfig(
    val enabled: Boolean = false,
    val frequencyId: String = AutoBackupFrequency.WEEKLY.id,
    val includedModuleIds: List<String> = BackupModule.entries.map { it.id },
    val keepCount: Int = DEFAULT_KEEP_COUNT,
    val lastBackupEpochMillis: Long = 0L,
    val lastBackupFileName: String = "",
    val lastBackupError: String? = null,
    val customFolderUri: String? = null,
    val customFolderLabel: String? = null
) {
    val frequency: AutoBackupFrequency
        get() = AutoBackupFrequency.fromId(frequencyId)

    val selectedModules: Set<BackupModule>
        get() {
            val resolved = includedModuleIds
                .mapNotNull { id -> BackupModule.entries.firstOrNull { it.id == id } }
                .toSet()
            return resolved.ifEmpty { BackupModule.entries.toSet() }
        }

    companion object {
        const val DEFAULT_KEEP_COUNT = 5
    }
}

data class AutoBackupRecord(
    val fileName: String,
    val filePath: String,
    val createdAtMillis: Long,
    val sizeBytes: Long
)

/**
 * Stores Auto-Backup configuration and status in an isolated DataStore so
 * background backup timestamps never perturb schedule alarms or backup diffs.
 */
class AutoBackupStore(private val context: Context) {

    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()
    private val adapter = moshi.adapter(AutoBackupConfig::class.java)

    val configFlow: Flow<AutoBackupConfig> = context.autoBackupDataStore.data.map { prefs ->
        val raw = prefs[KEY_CONFIG_JSON]
        if (raw.isNullOrBlank()) {
            AutoBackupConfig()
        } else {
            runCatching { adapter.fromJson(raw) }.getOrNull() ?: AutoBackupConfig()
        }
    }

    suspend fun getConfig(): AutoBackupConfig = configFlow.first()

    suspend fun updateConfig(transform: (AutoBackupConfig) -> AutoBackupConfig): AutoBackupConfig {
        var latest = AutoBackupConfig()
        context.autoBackupDataStore.edit { prefs ->
            val current = prefs[KEY_CONFIG_JSON]
                ?.let { runCatching { adapter.fromJson(it) }.getOrNull() }
                ?: AutoBackupConfig()
            val updated = transform(current)
            latest = updated
            prefs[KEY_CONFIG_JSON] = adapter.toJson(updated)
        }
        return latest
    }

    companion object {
        private val KEY_CONFIG_JSON = stringPreferencesKey("period_timer_auto_backup_config_v1")

        private val FILE_STAMP_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss", Locale.US)
        private val DISPLAY_12H = DateTimeFormatter.ofPattern("d MMM, h:mm a", Locale.getDefault())
        private val DISPLAY_24H = DateTimeFormatter.ofPattern("d MMM, HH:mm", Locale.getDefault())

        fun isBackupDue(config: AutoBackupConfig, nowMillis: Long): Boolean {
            if (!config.enabled) return false
            if (config.lastBackupEpochMillis <= 0L) return true
            return (nowMillis - config.lastBackupEpochMillis) >= config.frequency.intervalMillis
        }

        fun nextBackupEpochMillis(config: AutoBackupConfig, nowMillis: Long): Long {
            if (!config.enabled) return 0L
            if (config.lastBackupEpochMillis <= 0L) return nowMillis
            val candidate = config.lastBackupEpochMillis + config.frequency.intervalMillis
            return if (candidate > nowMillis) candidate else nowMillis
        }

        fun initialDelayMillis(config: AutoBackupConfig, nowMillis: Long): Long {
            if (!config.enabled || config.lastBackupEpochMillis <= 0L) return 0L
            val next = config.lastBackupEpochMillis + config.frequency.intervalMillis
            return (next - nowMillis).coerceAtLeast(0L)
        }

        fun autoBackupFileName(timestampMillis: Long, frequency: AutoBackupFrequency): String {
            val dt = Instant.ofEpochMilli(timestampMillis)
                .atZone(ZoneId.systemDefault())
                .toLocalDateTime()
            return "PeriodTimer_AutoBackup_${frequency.id}_${dt.format(FILE_STAMP_FORMAT)}.zip"
        }

        fun selectFilesToPrune(
            recordsSortedNewestFirst: List<AutoBackupRecord>,
            keepCount: Int = AutoBackupConfig.DEFAULT_KEEP_COUNT
        ): List<AutoBackupRecord> {
            val safeKeep = keepCount.coerceAtLeast(1)
            if (recordsSortedNewestFirst.size <= safeKeep) return emptyList()
            return recordsSortedNewestFirst.drop(safeKeep)
        }

        fun formatDateTime(epochMillis: Long, use24h: Boolean): String {
            if (epochMillis <= 0L) return "Never"
            val dt = Instant.ofEpochMilli(epochMillis)
                .atZone(ZoneId.systemDefault())
                .toLocalDateTime()
            return dt.format(if (use24h) DISPLAY_24H else DISPLAY_12H)
        }

        fun formatFileSize(bytes: Long): String {
            if (bytes < 1024L) return "$bytes B"
            val kb = bytes / 1024.0
            if (kb < 1024.0) return String.format(Locale.getDefault(), "%.1f KB", kb)
            val mb = kb / 1024.0
            return String.format(Locale.getDefault(), "%.2f MB", mb)
        }
    }
}
