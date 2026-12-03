package com.example.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.alerts.AlertScheduler
import com.example.alerts.DeepLinkActions
import com.example.data.TimetableRepository
import com.example.domain.BellNoticeOcrScanner
import com.example.domain.BellNoticeParseResult
import com.example.domain.BellNoticeParser
import com.example.domain.LiveSchedulePhase
import com.example.domain.LiveScheduleState
import com.example.domain.ScheduleEngine
import com.example.domain.SpreadsheetImportResult
import com.example.domain.SpreadsheetImporter
import com.example.model.AppData
import com.example.model.BellSlot
import com.example.model.DefaultSeedData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime

enum class AppTab(val label: String) {
    NOW("Now"),
    DAY("Day"),
    WEEK("Week"),
    NOTES("Notes"),
    SETTINGS("Settings")
}

data class PeriodEditTarget(
    val date: LocalDate,
    val periodIndex: Int,
    val defaultPermanent: Boolean = false
)

class PeriodTimerViewModel(application: Application) : AndroidViewModel(application) {

    private val repo = TimetableRepository(application.applicationContext)

    val appData: StateFlow<AppData> = repo.appDataFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = DefaultSeedData.createDefaultAppData()
    )

    private val _now = MutableStateFlow(LocalDateTime.now())
    val now: StateFlow<LocalDateTime> = _now.asStateFlow()

    val liveState: StateFlow<LiveScheduleState> = combine(appData, _now) { data, currentTime ->
        ScheduleEngine.evaluateLiveState(data, currentTime)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ScheduleEngine.evaluateLiveState(DefaultSeedData.createDefaultAppData(), LocalDateTime.now())
    )

    private val _selectedTab = MutableStateFlow(AppTab.NOW)
    val selectedTab: StateFlow<AppTab> = _selectedTab.asStateFlow()

    private val _selectedDayDate = MutableStateFlow(LocalDate.now())
    val selectedDayDate: StateFlow<LocalDate> = _selectedDayDate.asStateFlow()

    private val _editTarget = MutableStateFlow<PeriodEditTarget?>(null)
    val editTarget: StateFlow<PeriodEditTarget?> = _editTarget.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    private val _showBackupNudge = MutableStateFlow(false)
    val showBackupNudge: StateFlow<Boolean> = _showBackupNudge.asStateFlow()

    private val _lastImportResult = MutableStateFlow<SpreadsheetImportResult?>(null)
    val lastImportResult: StateFlow<SpreadsheetImportResult?> = _lastImportResult.asStateFlow()

    private val _isScanningBellImage = MutableStateFlow(false)
    val isScanningBellImage: StateFlow<Boolean> = _isScanningBellImage.asStateFlow()

    private val _pendingBellParse = MutableStateFlow<BellNoticeParseResult?>(null)
    val pendingBellParse: StateFlow<BellNoticeParseResult?> = _pendingBellParse.asStateFlow()

    private var lastSyncedPhaseKey: String? = null

    init {
        // 1-second live ticker aligned to system clock
        viewModelScope.launch {
            while (isActive) {
                val tick = LocalDateTime.now()
                _now.value = tick
                val data = appData.value
                val evaluated = ScheduleEngine.evaluateLiveState(data, tick)
                val phaseKey = "${tick.toLocalDate()}|${evaluated.phase::class.simpleName}|${evaluated.nextRefreshEpochMillis}|${evaluated.isMutedToday}"
                if (lastSyncedPhaseKey != null && lastSyncedPhaseKey != phaseKey) {
                    syncSystemSurfaces(data, tick)
                }
                lastSyncedPhaseKey = phaseKey
                val millisIntoSecond = System.currentTimeMillis() % 1000L
                delay((1000L - millisIntoSecond).coerceIn(100L, 1000L))
            }
        }

        // Initial migration & sync on app start
        viewModelScope.launch {
            repo.ensureDefaultPresetsMigrated()
            val snapshot = repo.getSnapshot()
            syncSystemSurfaces(snapshot, LocalDateTime.now())
        }
    }

    fun selectTab(tab: AppTab) {
        _selectedTab.value = tab
    }

    fun stepDay(deltaDays: Long) {
        _selectedDayDate.value = _selectedDayDate.value.plusDays(deltaDays)
    }

    fun jumpToToday() {
        _selectedDayDate.value = LocalDate.now()
    }

    fun openPeriodEditor(date: LocalDate, periodIndex: Int, defaultPermanent: Boolean = false) {
        _editTarget.value = PeriodEditTarget(date, periodIndex, defaultPermanent)
    }

    fun openWeekCellEditor(weekdayNumber: Int, periodIndex: Int) {
        val today = LocalDate.now()
        val targetDow = DayOfWeek.of(weekdayNumber.coerceIn(1, 6))
        val delta = (targetDow.value - today.dayOfWeek.value).toLong()
        val dateForWeekday = today.plusDays(delta)
        _editTarget.value = PeriodEditTarget(dateForWeekday, periodIndex, defaultPermanent = true)
    }

    fun openCurrentPeriodEditor() {
        val phase = liveState.value.phase
        if (phase is LiveSchedulePhase.InSlot && phase.slot.k != null) {
            _editTarget.value = PeriodEditTarget(LocalDate.now(), phase.slot.k, defaultPermanent = false)
        } else {
            _selectedTab.value = AppTab.DAY
            _selectedDayDate.value = LocalDate.now()
            showMessage("No active period right now — opened today's schedule.")
        }
    }

    fun dismissPeriodEditor() {
        _editTarget.value = null
    }

    fun handleDeepLink(action: String?) {
        when (action) {
            DeepLinkActions.ACTION_OPEN_DAY_TODAY -> {
                _selectedDayDate.value = LocalDate.now()
                _selectedTab.value = AppTab.DAY
            }
            DeepLinkActions.ACTION_OPEN_NOTE_CURRENT -> {
                _selectedTab.value = AppTab.NOW
                viewModelScope.launch {
                    val data = repo.getSnapshot()
                    val evaluated = ScheduleEngine.evaluateLiveState(data, LocalDateTime.now())
                    val phase = evaluated.phase
                    if (phase is LiveSchedulePhase.InSlot && phase.slot.k != null) {
                        _editTarget.value = PeriodEditTarget(LocalDate.now(), phase.slot.k)
                    } else {
                        _selectedDayDate.value = LocalDate.now()
                        _selectedTab.value = AppTab.DAY
                        showMessage("No active class right now — tap any period to add a note.")
                    }
                }
            }
            DeepLinkActions.ACTION_OPEN_NOW -> {
                _selectedTab.value = AppTab.NOW
            }
        }
    }

    fun clearSnackbar() {
        _snackbarMessage.value = null
    }

    fun dismissBackupNudge() {
        _showBackupNudge.value = false
    }

    fun showMessage(msg: String) {
        _snackbarMessage.value = msg
    }

    fun savePeriodEdit(
        date: LocalDate,
        periodIndex: Int,
        newText: String,
        permanent: Boolean,
        note: String,
        newTopic: String
    ) {
        viewModelScope.launch {
            val updated = repo.savePeriodEdit(date, periodIndex, newText, permanent, note, newTopic)
            syncSystemSurfaces(updated)
            if (permanent) _showBackupNudge.value = true
            showMessage(if (permanent) "Saved permanent timetable change." else "Saved change for ${ScheduleEngine.formatDaySelectorTitle(date, LocalDate.now())}.")
        }
    }

    fun saveNoteAndTopicDone(
        date: LocalDate,
        periodIndex: Int,
        effectiveText: String,
        note: String,
        newTopic: String
    ) {
        viewModelScope.launch {
            val updated = repo.saveNoteAndTopicOnly(date, periodIndex, effectiveText, note, newTopic)
            syncSystemSurfaces(updated)
            _editTarget.value = null
            if (newTopic.isNotBlank()) {
                showMessage("Topic logged for ${ScheduleEngine.classKey(effectiveText)}.")
            }
        }
    }

    fun addClassTopic(classKey: String, topicText: String, date: LocalDate = LocalDate.now()) {
        val cleanTopic = topicText.trim()
        val cleanKey = ScheduleEngine.classKey(classKey)
        if (cleanTopic.isEmpty() || cleanKey.isEmpty()) return
        viewModelScope.launch {
            val updated = repo.addTopicForClass(cleanKey, cleanTopic, date)
            syncSystemSurfaces(updated)
            showMessage("Logged topic for $cleanKey.")
        }
    }

    fun updateClassTopic(classKey: String, index: Int, newText: String) {
        if (newText.trim().isEmpty()) return
        viewModelScope.launch {
            val updated = repo.updateTopicForClass(classKey, index, newText)
            syncSystemSurfaces(updated)
            showMessage("Updated topic.")
        }
    }

    fun deleteClassTopic(classKey: String, index: Int) {
        viewModelScope.launch {
            val updated = repo.deleteTopicForClass(classKey, index)
            syncSystemSurfaces(updated)
            showMessage("Removed topic entry.")
        }
    }

    fun swapPeriods(date: LocalDate, periodA: Int, periodB: Int, permanent: Boolean) {
        viewModelScope.launch {
            val updated = repo.swapPeriods(date, periodA, periodB, permanent)
            syncSystemSurfaces(updated)
            if (permanent) _showBackupNudge.value = true
            val pA = DefaultSeedData.ROMAN_PERIODS.getOrElse(periodA) { "${periodA + 1}" }
            val pB = DefaultSeedData.ROMAN_PERIODS.getOrElse(periodB) { "${periodB + 1}" }
            showMessage("Swapped Period $pA and Period $pB.")
        }
    }

    fun undoDayPeriodChange(date: LocalDate, periodIndex: Int) {
        viewModelScope.launch {
            val updated = repo.undoDayPeriodChange(date, periodIndex)
            syncSystemSurfaces(updated)
            showMessage("Reverted day override.")
        }
    }

    fun resetDayChanges(date: LocalDate) {
        viewModelScope.launch {
            val updated = repo.resetDayChanges(date)
            syncSystemSurfaces(updated)
            showMessage("Reset all changes for ${ScheduleEngine.formatDaySelectorSubtitle(date)}.")
        }
    }

    fun setNoSchoolDay(date: LocalDate, noSchool: Boolean) {
        viewModelScope.launch {
            val updated = repo.setNoSchoolDay(date, noSchool)
            syncSystemSurfaces(updated)
            showMessage(if (noSchool) "Marked as no school." else "Restored as school day.")
        }
    }

    fun assignBellScheduleForDate(date: LocalDate, scheduleName: String?) {
        viewModelScope.launch {
            val updated = repo.assignBellScheduleForDate(date, scheduleName)
            syncSystemSurfaces(updated)
            showMessage("Using ${scheduleName ?: "Default"} bell schedule for this date.")
        }
    }

    fun saveBellSchedule(scheduleName: String?, slots: List<BellSlot>) {
        viewModelScope.launch {
            val updated = repo.saveBellSchedule(scheduleName, slots)
            syncSystemSurfaces(updated)
            _showBackupNudge.value = true
            showMessage("Saved ${scheduleName ?: "Default"} bell timings.")
        }
    }

    fun createBellScheduleCopy(name: String, slots: List<BellSlot>) {
        viewModelScope.launch {
            val trimmed = name.trim()
            if (trimmed.isEmpty()) return@launch
            val updated = repo.createBellScheduleCopy(trimmed, slots)
            syncSystemSurfaces(updated)
            _showBackupNudge.value = true
            showMessage("Created schedule \"$trimmed\".")
        }
    }

    fun deleteBellSchedule(name: String) {
        viewModelScope.launch {
            val updated = repo.deleteBellSchedule(name)
            syncSystemSurfaces(updated)
            showMessage("Deleted schedule \"$name\".")
        }
    }

    fun setActiveBellSchedule(scheduleName: String?) {
        viewModelScope.launch {
            val updated = repo.setActiveBellSchedule(scheduleName)
            syncSystemSurfaces(updated)
            val label = scheduleName ?: "Default (7:30 AM)"
            showMessage("Now using \"$label\" for all school days.")
        }
    }

    fun scanBellNoticeImage(uri: Uri) {
        viewModelScope.launch {
            _isScanningBellImage.value = true
            try {
                val result = withContext(Dispatchers.IO) {
                    BellNoticeOcrScanner.scanImageUri(getApplication<Application>().applicationContext, uri)
                }
                if (result.success) {
                    _pendingBellParse.value = result
                } else {
                    showMessage(result.errorMessage ?: "Could not read bell timings from image.")
                }
            } finally {
                _isScanningBellImage.value = false
            }
        }
    }

    fun parseBellNoticeText(rawText: String) {
        val result = BellNoticeParser.parseRawText(rawText)
        if (result.success) {
            _pendingBellParse.value = result
        } else {
            showMessage(result.errorMessage ?: "Could not detect bell timings in pasted text.")
        }
    }

    fun dismissPendingBellParse() {
        _pendingBellParse.value = null
    }

    fun applyParsedBellSchedule(
        targetPresetName: String?,
        slots: List<BellSlot>,
        activateForAllDays: Boolean
    ) {
        viewModelScope.launch {
            val updated = repo.applyParsedBellSchedule(targetPresetName, slots, activateForAllDays)
            syncSystemSurfaces(updated)
            _pendingBellParse.value = null
            _showBackupNudge.value = true
            val nameLabel = targetPresetName?.trim().takeUnless { it.isNullOrEmpty() } ?: "Default"
            showMessage(
                if (activateForAllDays) {
                    "Saved & activated \"$nameLabel\" (${slots.size} slots) for all days."
                } else {
                    "Saved \"$nameLabel\" (${slots.size} slots) to presets."
                }
            )
        }
    }

    fun addHolidayRange(name: String, from: LocalDate, to: LocalDate) {
        viewModelScope.launch {
            val updated = repo.addHolidayRange(name, from, to)
            syncSystemSurfaces(updated)
            _showBackupNudge.value = true
            showMessage("Added holiday \"$name\".")
        }
    }

    fun removeHolidayRange(index: Int) {
        viewModelScope.launch {
            val updated = repo.removeHolidayRange(index)
            syncSystemSurfaces(updated)
            showMessage("Removed holiday range.")
        }
    }

    fun updateSettings(transform: (AppData) -> AppData) {
        viewModelScope.launch {
            val updated = repo.updateData(transform)
            syncSystemSurfaces(updated)
        }
    }

    fun toggleMuteToday() {
        viewModelScope.launch {
            val updated = repo.toggleMuteForDate(LocalDate.now())
            syncSystemSurfaces(updated)
            val muted = updated.mutedDate == ScheduleEngine.isoDate(LocalDate.now())
            showMessage(if (muted) "Today's bell alerts muted." else "Today's bell alerts unmuted.")
        }
    }

    fun importSpreadsheet(uri: Uri, displayName: String?) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                try {
                    val stream = getApplication<Application>().contentResolver.openInputStream(uri)
                    if (stream == null) {
                        SpreadsheetImportResult(false, errorMessage = "Unable to open selected file.")
                    } else {
                        stream.use { SpreadsheetImporter.importFromStream(it, displayName) }
                    }
                } catch (e: Exception) {
                    SpreadsheetImportResult(false, errorMessage = "Import failed: ${e.message}")
                }
            }
            _lastImportResult.value = result
            if (result.success) {
                val updated = repo.applySpreadsheetImport(result)
                syncSystemSurfaces(updated)
                _showBackupNudge.value = true
            }
            showMessage(result.summaryMessage())
        }
    }

    fun exportBackupJson(): String = repo.exportBackupJson(appData.value)

    fun restoreBackupFromJson(rawJson: String) {
        viewModelScope.launch {
            val parsed = repo.validateAndParseBackupJson(rawJson)
            parsed.onSuccess { restored ->
                val updated = repo.restoreBackup(restored)
                syncSystemSurfaces(updated)
                showMessage("Backup restored successfully.")
            }.onFailure { err ->
                showMessage(err.message ?: "Invalid backup JSON.")
            }
        }
    }

    fun restoreBackupFromUri(uri: Uri) {
        viewModelScope.launch {
            val raw = withContext(Dispatchers.IO) {
                runCatching {
                    getApplication<Application>().contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                }.getOrNull()
            }
            if (raw.isNullOrBlank()) {
                showMessage("Could not read selected backup file.")
            } else {
                restoreBackupFromJson(raw)
            }
        }
    }

    fun resetToOriginalTimetable() {
        viewModelScope.launch {
            val updated = repo.resetToOriginalTimetable()
            syncSystemSurfaces(updated)
            _showBackupNudge.value = false
            showMessage("Reset to original timetable.")
        }
    }

    fun refreshSystemSurfacesNow() {
        viewModelScope.launch {
            syncSystemSurfaces(appData.value, LocalDateTime.now())
        }
    }

    private fun syncSystemSurfaces(data: AppData, now: LocalDateTime = LocalDateTime.now()) {
        AlertScheduler.syncAllSystemSurfaces(getApplication<Application>().applicationContext, data, now)
    }
}
