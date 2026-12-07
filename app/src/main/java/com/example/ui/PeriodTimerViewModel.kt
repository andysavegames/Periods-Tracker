package com.example.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.alerts.AlertScheduler
import com.example.alerts.BellAudioAnnouncer
import com.example.alerts.BellChimeStyle
import com.example.alerts.DeepLinkActions
import com.example.alerts.NotificationHelper
import com.example.data.AutoBackupConfig
import com.example.data.AutoBackupFrequency
import com.example.data.AutoBackupManager
import com.example.data.AutoBackupRecord
import com.example.data.AutoBackupStore
import com.example.data.NotesDraftStore
import com.example.data.NotesDraftStoreState
import com.example.data.TimetableRepository
import com.example.domain.ApkInstallLaunchResult
import com.example.domain.ApkUpdateDownloader
import com.example.domain.BackupModule
import com.example.domain.BellNoticeOcrScanner
import com.example.domain.BellNoticeParseResult
import com.example.domain.BellNoticeParser
import com.example.domain.BitmapScanUtils
import com.example.domain.ComputerLabComparator
import com.example.domain.ComputerLabLiveStatus
import com.example.domain.GeminiVisionScanner
import com.example.domain.GitHubReleaseInfo
import com.example.domain.GitHubUpdateChecker
import com.example.domain.LabFreeRule
import com.example.domain.LiveSchedulePhase
import com.example.domain.LiveScheduleState
import com.example.domain.ModularBackupArchiver
import com.example.domain.NormalizedCropRect
import com.example.domain.NotesHierarchyBuilder
import com.example.domain.NotesImportMode
import com.example.domain.OnboardingGateState
import com.example.domain.OnboardingStep
import com.example.domain.OnboardingValidator
import com.example.domain.OnboardingWizardState
import com.example.domain.ParsedBackupArchive
import com.example.domain.ScheduleEngine
import com.example.domain.SpreadsheetImportResult
import com.example.domain.SpreadsheetImporter
import com.example.domain.TimetableGridOcrScanner
import com.example.domain.TimetableGridParseResult
import com.example.domain.TimetableGridParser
import com.example.domain.UpdateChannel
import com.example.domain.UpdateCheckResult
import com.example.domain.UpdateDownloadState
import com.example.model.AppData
import com.example.model.BellSlot
import com.example.model.DefaultSeedData
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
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

enum class PhotoScanTarget(val cropDialogTitle: String) {
    TIMETABLE("Crop & Rotate Timetable Photo"),
    BELL_NOTICE("Crop & Rotate Bell Notice"),
    LAB_TEACHER("Crop & Rotate Teacher Timetable")
}

data class PhotoScanSession(
    val target: PhotoScanTarget,
    val uri: Uri,
    val rotationDegrees: Int = 0,
    val cropRect: NormalizedCropRect = NormalizedCropRect()
)

data class PhotoCropRequest(
    val target: PhotoScanTarget,
    val uri: Uri,
    val initialRotationDegrees: Int = 0,
    val initialCropRect: NormalizedCropRect = NormalizedCropRect(),
    val hintMessage: String? = null
)

class PeriodTimerViewModel(application: Application) : AndroidViewModel(application) {

    private val repo = TimetableRepository(application.applicationContext)
    private val draftStore = NotesDraftStore(application.applicationContext)
    private val autoBackupStore = AutoBackupStore(application.applicationContext)

    val appData: StateFlow<AppData> = repo.appDataFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = DefaultSeedData.createDefaultAppData()
    )

    val draftState: StateFlow<NotesDraftStoreState> = draftStore.draftStateFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = NotesDraftStoreState()
    )

    val autoBackupConfig: StateFlow<AutoBackupConfig> = autoBackupStore.configFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = AutoBackupConfig()
    )

    private val _autoBackupFiles = MutableStateFlow<List<AutoBackupRecord>>(emptyList())
    val autoBackupFiles: StateFlow<List<AutoBackupRecord>> = _autoBackupFiles.asStateFlow()

    private val _isRunningAutoBackup = MutableStateFlow(false)
    val isRunningAutoBackup: StateFlow<Boolean> = _isRunningAutoBackup.asStateFlow()

    private val _now = MutableStateFlow(LocalDateTime.now())
    val now: StateFlow<LocalDateTime> = _now.asStateFlow()

    val liveState: StateFlow<LiveScheduleState> = combine(appData, _now) { data, currentTime ->
        ScheduleEngine.evaluateLiveState(data, currentTime)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ScheduleEngine.evaluateLiveState(DefaultSeedData.createDefaultAppData(), LocalDateTime.now())
    )

    val liveLabStatus: StateFlow<ComputerLabLiveStatus?> = combine(appData, liveState) { data, live ->
        ComputerLabComparator.evaluateLiveStatus(data, live)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = null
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

    private val _isScanningTimetableImage = MutableStateFlow(false)
    val isScanningTimetableImage: StateFlow<Boolean> = _isScanningTimetableImage.asStateFlow()

    private val _pendingTimetableParse = MutableStateFlow<TimetableGridParseResult?>(null)
    val pendingTimetableParse: StateFlow<TimetableGridParseResult?> = _pendingTimetableParse.asStateFlow()

    private val _isScanningLabTeacherImage = MutableStateFlow(false)
    val isScanningLabTeacherImage: StateFlow<Boolean> = _isScanningLabTeacherImage.asStateFlow()

    private val _pendingLabTeacherParse = MutableStateFlow<TimetableGridParseResult?>(null)
    val pendingLabTeacherParse: StateFlow<TimetableGridParseResult?> = _pendingLabTeacherParse.asStateFlow()

    private val _activePhotoSession = MutableStateFlow<PhotoScanSession?>(null)
    val activePhotoSession: StateFlow<PhotoScanSession?> = _activePhotoSession.asStateFlow()

    private val _pendingPhotoCrop = MutableStateFlow<PhotoCropRequest?>(null)
    val pendingPhotoCrop: StateFlow<PhotoCropRequest?> = _pendingPhotoCrop.asStateFlow()

    private val _isAiVisionScanning = MutableStateFlow(false)
    val isAiVisionScanning: StateFlow<Boolean> = _isAiVisionScanning.asStateFlow()

    private val _aiVisionErrorBanner = MutableStateFlow<String?>(null)
    val aiVisionErrorBanner: StateFlow<String?> = _aiVisionErrorBanner.asStateFlow()

    fun clearAiVisionErrorBanner() {
        _aiVisionErrorBanner.value = null
    }

    private val _pendingBackupImport = MutableStateFlow<ParsedBackupArchive?>(null)
    val pendingBackupImport: StateFlow<ParsedBackupArchive?> = _pendingBackupImport.asStateFlow()

    private val _isCheckingUpdate = MutableStateFlow(false)
    val isCheckingUpdate: StateFlow<Boolean> = _isCheckingUpdate.asStateFlow()

    private val _updateCheckResult = MutableStateFlow<UpdateCheckResult?>(null)
    val updateCheckResult: StateFlow<UpdateCheckResult?> = _updateCheckResult.asStateFlow()

    private val _pendingUpdatePrompt = MutableStateFlow<UpdateCheckResult.UpdateAvailable?>(null)
    val pendingUpdatePrompt: StateFlow<UpdateCheckResult.UpdateAvailable?> = _pendingUpdatePrompt.asStateFlow()

    private val _updateDownloadState = MutableStateFlow<UpdateDownloadState>(UpdateDownloadState.Idle)
    val updateDownloadState: StateFlow<UpdateDownloadState> = _updateDownloadState.asStateFlow()

    private val _needsInstallUnknownAppsPermission = MutableStateFlow(false)
    val needsInstallUnknownAppsPermission: StateFlow<Boolean> = _needsInstallUnknownAppsPermission.asStateFlow()

    private val _onboardingGateState = MutableStateFlow<OnboardingGateState>(OnboardingGateState.Loading)
    val onboardingGateState: StateFlow<OnboardingGateState> = _onboardingGateState.asStateFlow()

    private val _onboardingWizardState = MutableStateFlow(OnboardingWizardState())
    val onboardingWizardState: StateFlow<OnboardingWizardState> = _onboardingWizardState.asStateFlow()

    private var activeApkDownloadJob: Job? = null
    private var syncSurfaceJob: Job? = null
    private var lastDownloadNotifUpdateMs: Long = 0L

    private var lastSyncedPhaseKey: String? = null
    private val _isAppInForeground = MutableStateFlow(true)

    fun setAppInForeground(inForeground: Boolean) {
        val wasForeground = _isAppInForeground.value
        _isAppInForeground.value = inForeground
        if (inForeground && !wasForeground) {
            _now.value = LocalDateTime.now()
        }
    }

    init {
        // Battery-optimized live ticker:
        // - Completely suspended (0 wakeups/sec) while the app is in the background or screen is off.
        // - Slows to 15-second ticks during SchoolOver / NoSchool when no seconds countdown is active.
        // - Runs 1-second aligned ticks only while visible during BeforeSchool / InSlot / BetweenSlots.
        viewModelScope.launch {
            while (isActive) {
                if (!_isAppInForeground.value) {
                    _isAppInForeground.first { it }
                }
                val tick = LocalDateTime.now()
                _now.value = tick
                val data = appData.value
                val evaluated = ScheduleEngine.evaluateLiveState(data, tick)
                val phaseKey = "${tick.toLocalDate()}|${evaluated.phase::class.simpleName}|${evaluated.nextRefreshEpochMillis}|${evaluated.isMutedToday}"
                if (lastSyncedPhaseKey != null && lastSyncedPhaseKey != phaseKey) {
                    syncSystemSurfaces(data, tick)
                }
                lastSyncedPhaseKey = phaseKey
                val delayMs = when (evaluated.phase) {
                    is LiveSchedulePhase.SchoolOver,
                    is LiveSchedulePhase.NoSchool -> 15_000L
                    else -> {
                        val millisIntoSecond = System.currentTimeMillis() % 1000L
                        (1000L - millisIntoSecond).coerceIn(100L, 1000L)
                    }
                }
                delay(delayMs)
            }
        }

        // Fast startup path: resolve onboarding gate & saved data on Dispatchers.IO first so UI renders immediately
        viewModelScope.launch {
            val (showOnboarding, snapshot) = withContext(Dispatchers.IO) {
                val show = repo.resolveShouldShowOnboardingOnLaunch()
                repo.ensureDefaultPresetsMigrated()
                show to repo.getSnapshot()
            }

            if (showOnboarding) {
                _onboardingWizardState.value = OnboardingWizardState(
                    step = OnboardingStep.WELCOME,
                    isRerunMode = false,
                    timetableConfirmed = false,
                    bellsConfirmed = false
                )
                _onboardingGateState.value = OnboardingGateState.ShowWizard(isRerunMode = false)
            } else {
                _onboardingGateState.value = OnboardingGateState.Completed
            }

            // Defer non-critical background work until after the first interactive frame is drawn
            viewModelScope.launch(Dispatchers.IO) {
                delay(450L)
                AlertScheduler.syncAllSystemSurfaces(
                    context = getApplication<Application>().applicationContext,
                    data = snapshot,
                    now = LocalDateTime.now(),
                    forceRescheduleAlarms = false
                )

                delay(1_100L)
                val ctx = getApplication<Application>().applicationContext
                val cfg = autoBackupStore.getConfig()
                AutoBackupManager.syncSchedule(ctx, cfg)
                if (AutoBackupStore.isBackupDue(cfg, System.currentTimeMillis())) {
                    AutoBackupManager.runBackupNow(ctx, force = false)
                }
                _autoBackupFiles.value = AutoBackupManager.listSavedAutoBackups(ctx)

                if (!showOnboarding && snapshot.autoCheckUpdates) {
                    val repoSlug = DefaultSeedData.DEFAULT_GITHUB_REPO
                    val autoResult = runCatching {
                        GitHubUpdateChecker.checkLatestRelease(
                            rawRepoInput = repoSlug,
                            currentVersionName = BuildConfig.VERSION_NAME,
                            currentVersionCode = BuildConfig.VERSION_CODE,
                            channel = UpdateChannel.fromId(BuildConfig.UPDATE_CHANNEL)
                        )
                    }.getOrNull()
                    if (autoResult != null) {
                        if (autoResult !is UpdateCheckResult.Error) {
                            _updateCheckResult.value = autoResult
                        }
                        if (GitHubUpdateChecker.shouldShowAutomaticPopup(
                                autoCheckEnabled = snapshot.autoCheckUpdates,
                                ignoredUpdateTag = snapshot.ignoredUpdateTag,
                                result = autoResult
                            )
                        ) {
                            _pendingUpdatePrompt.value = autoResult as UpdateCheckResult.UpdateAvailable
                        }
                    }
                }
            }
        }
    }

    fun onboardingNextStep() {
        val current = _onboardingWizardState.value
        val data = appData.value
        if (!OnboardingValidator.canAdvanceFromStep(current.step, data, current)) {
            OnboardingValidator.blockingReasonForStep(current.step, data, current)?.let { showMessage(it) }
            return
        }
        val nextIndex = (current.step.index + 1).coerceAtMost(OnboardingStep.entries.lastIndex)
        _onboardingWizardState.value = current.copy(step = OnboardingStep.fromIndex(nextIndex))
    }

    fun onboardingPrevStep() {
        val current = _onboardingWizardState.value
        if (current.step.index > 0) {
            _onboardingWizardState.value = current.copy(step = OnboardingStep.fromIndex(current.step.index - 1))
        }
    }

    fun onboardingGoToStep(step: OnboardingStep) {
        val current = _onboardingWizardState.value
        if (step.index <= current.step.index) {
            _onboardingWizardState.value = current.copy(step = step)
        }
    }

    fun openOnboardingRerun() {
        val data = appData.value
        val classCount = OnboardingValidator.scheduledClassCount(data)
        val hasClasses = classCount > 0
        val hasBells = data.bells.isNotEmpty()
        val activeBellLabel = ScheduleEngine.effectiveActiveProfileName(data)
            ?: ScheduleEngine.defaultScheduleDisplayName(data)
        _onboardingWizardState.value = OnboardingWizardState(
            step = OnboardingStep.WELCOME,
            isRerunMode = true,
            timetableConfirmed = hasClasses,
            timetableSourceLabel = if (hasClasses) "Current timetable ($classCount classes)" else "",
            bellsConfirmed = hasBells,
            bellsSourceLabel = if (hasBells) "$activeBellLabel (${data.bells.size} slots)" else ""
        )
        _onboardingGateState.value = OnboardingGateState.ShowWizard(isRerunMode = true)
    }

    fun closeOnboardingRerun() {
        val gate = _onboardingGateState.value
        if (gate is OnboardingGateState.ShowWizard && gate.isRerunMode) {
            _onboardingGateState.value = OnboardingGateState.Completed
        }
    }

    fun confirmBellTimingsInOnboarding(sourceLabel: String) {
        _onboardingWizardState.value = _onboardingWizardState.value.copy(
            bellsConfirmed = true,
            bellsSourceLabel = sourceLabel
        )
    }

    fun finishOnboardingSetup() {
        val wizard = _onboardingWizardState.value
        val data = appData.value
        if (!OnboardingValidator.canFinishSetup(data, wizard)) {
            OnboardingValidator.blockingReasonForStep(OnboardingStep.LAB_AND_FINISH, data, wizard)?.let {
                showMessage(it)
            }
            return
        }
        val teacherLabel = data.teacher.trim().ifBlank { "Teacher" }
        val stages = listOf(
            "Saving teacher profile & alert preferences",
            "Organizing Mon–Sat weekly & daily timetables",
            "Syncing bell timings, exact alarms & widgets",
            "Ready for class, $teacherLabel!"
        )
        viewModelScope.launch {
            _onboardingGateState.value = OnboardingGateState.Finalizing(
                teacherName = teacherLabel,
                activeStageIndex = 0,
                progress = 0.22f,
                statusMessage = stages[0],
                completedStages = emptyList()
            )
            repo.markOnboardingCompleted()
            delay(480L)

            _onboardingGateState.value = OnboardingGateState.Finalizing(
                teacherName = teacherLabel,
                activeStageIndex = 1,
                progress = 0.54f,
                statusMessage = stages[1],
                completedStages = listOf(stages[0])
            )
            val snapshot = repo.getSnapshot()
            val today = LocalDate.now()
            withContext(Dispatchers.Default) {
                ScheduleEngine.evaluateLiveState(snapshot, LocalDateTime.now())
                (0L..5L).forEach { offset ->
                    ScheduleEngine.evaluateLiveState(snapshot, today.plusDays(offset).atTime(9, 0))
                }
            }
            delay(520L)

            _onboardingGateState.value = OnboardingGateState.Finalizing(
                teacherName = teacherLabel,
                activeStageIndex = 2,
                progress = 0.84f,
                statusMessage = stages[2],
                completedStages = listOf(stages[0], stages[1])
            )
            syncSystemSurfaces(snapshot, LocalDateTime.now())
            _selectedTab.value = AppTab.NOW
            _selectedDayDate.value = today
            delay(480L)

            _onboardingGateState.value = OnboardingGateState.Finalizing(
                teacherName = teacherLabel,
                activeStageIndex = 3,
                progress = 1f,
                statusMessage = stages[3],
                completedStages = listOf(stages[0], stages[1], stages[2])
            )
            delay(450L)

            _onboardingGateState.value = OnboardingGateState.Completed
            showMessage("Setup complete! Welcome, $teacherLabel.")
        }
    }

    fun selectTab(tab: AppTab) {
        _selectedTab.value = tab
    }

    fun stepDay(deltaDays: Long) {
        _selectedDayDate.value = _selectedDayDate.value.plusDays(deltaDays)
    }

    fun selectDayDate(date: LocalDate) {
        _selectedDayDate.value = date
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
        _editTarget.value = PeriodEditTarget(dateForWeekday, periodIndex, defaultPermanent = false)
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
            DeepLinkActions.ACTION_EXPAND_UPDATE_DOWNLOAD -> {
                expandApkDownload()
            }
            DeepLinkActions.ACTION_CANCEL_UPDATE_DOWNLOAD -> {
                cancelApkDownload()
            }
            DeepLinkActions.ACTION_INSTALL_UPDATE_APK -> {
                expandApkDownload()
                installDownloadedApk()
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
            draftStore.clearPeriodDraft(ScheduleEngine.isoDate(date), periodIndex)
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
            draftStore.clearPeriodDraft(ScheduleEngine.isoDate(date), periodIndex)
            syncSystemSurfaces(updated)
            _editTarget.value = null
            if (newTopic.isNotBlank()) {
                showMessage("Topic logged for ${ScheduleEngine.classKey(effectiveText)}.")
            }
        }
    }

    fun autoSaveAddNoteDraft(preselectedClassKey: String?, classKey: String, topicText: String) {
        viewModelScope.launch {
            draftStore.saveAddDraft(preselectedClassKey, classKey, topicText)
        }
    }

    fun clearAddNoteDraft(preselectedClassKey: String?) {
        viewModelScope.launch {
            draftStore.clearAddDraft(preselectedClassKey)
        }
    }

    fun autoSaveEditNoteDraft(classKey: String, index: Int, dateLabel: String, topicText: String) {
        viewModelScope.launch {
            draftStore.saveEditDraft(classKey, index, dateLabel, topicText)
        }
    }

    fun clearEditNoteDraft() {
        viewModelScope.launch {
            draftStore.clearEditDraft()
        }
    }

    fun autoSavePeriodSheetDraft(date: LocalDate, periodIndex: Int, noteText: String, topicText: String) {
        viewModelScope.launch {
            draftStore.savePeriodDraft(ScheduleEngine.isoDate(date), periodIndex, noteText, topicText)
        }
    }

    fun clearPeriodSheetDraft(date: LocalDate, periodIndex: Int) {
        viewModelScope.launch {
            draftStore.clearPeriodDraft(ScheduleEngine.isoDate(date), periodIndex)
        }
    }

    fun addClassTopic(classKey: String, topicText: String, date: LocalDate = LocalDate.now()) {
        val cleanTopic = topicText.trim()
        val cleanKey = ScheduleEngine.classKey(classKey)
        if (cleanTopic.isEmpty() || cleanKey.isEmpty()) return
        viewModelScope.launch {
            val updated = repo.addTopicForClass(cleanKey, cleanTopic, date)
            syncSystemSurfaces(updated)
            val parsed = ScheduleEngine.parsePeriodText(cleanKey)
            val gs = NotesHierarchyBuilder.parseGradeSection(parsed.className)
            val stillHiddenByRule =
                updated.hiddenNoteGrades.any { it.equals(gs.gradeKey, ignoreCase = true) } ||
                    updated.hiddenNoteSections.any { it.equals(gs.sectionKey, ignoreCase = true) } ||
                    updated.hiddenNoteSubjects.any { it.equals(parsed.subject.trim(), ignoreCase = true) }
            if (stillHiddenByRule) {
                showMessage("Saved note for $cleanKey (currently hidden — tap Manage hidden to show).")
            } else {
                showMessage("Logged topic for $cleanKey.")
            }
        }
    }

    fun hideNoteGrade(gradeKey: String) {
        viewModelScope.launch {
            repo.hideNoteGrade(gradeKey)
            val label = NotesHierarchyBuilder.formatGradeLabel(gradeKey)
            showMessage("Hidden $label from Notes — restore via Manage hidden.")
        }
    }

    fun unhideNoteGrade(gradeKey: String) {
        viewModelScope.launch {
            repo.unhideNoteGrade(gradeKey)
            val label = NotesHierarchyBuilder.formatGradeLabel(gradeKey)
            showMessage("Showing $label in Notes.")
        }
    }

    fun hideNoteSection(sectionKey: String) {
        viewModelScope.launch {
            repo.hideNoteSection(sectionKey)
            val label = NotesHierarchyBuilder.formatSectionLabel(sectionKey)
            showMessage("Hidden $label from Notes — restore via Manage hidden.")
        }
    }

    fun unhideNoteSection(sectionKey: String) {
        viewModelScope.launch {
            repo.unhideNoteSection(sectionKey)
            val label = NotesHierarchyBuilder.formatSectionLabel(sectionKey)
            showMessage("Showing $label in Notes.")
        }
    }

    fun hideNoteSubject(subjectKey: String) {
        viewModelScope.launch {
            repo.hideNoteSubject(subjectKey)
            showMessage("Hidden all ${subjectKey.uppercase()} notes — restore via Manage hidden.")
        }
    }

    fun unhideNoteSubject(subjectKey: String) {
        viewModelScope.launch {
            repo.unhideNoteSubject(subjectKey)
            showMessage("Showing ${subjectKey.uppercase()} notes.")
        }
    }

    fun hideNoteKey(classKey: String) {
        viewModelScope.launch {
            repo.hideNoteKey(classKey)
            showMessage("Hidden $classKey from Notes — restore via Manage hidden.")
        }
    }

    fun unhideNoteKey(classKey: String) {
        viewModelScope.launch {
            repo.unhideNoteKey(classKey)
            showMessage("Showing $classKey in Notes.")
        }
    }

    fun unhideAllNotes() {
        viewModelScope.launch {
            repo.unhideAllNotes()
            showMessage("All hidden classes and subjects are now visible.")
        }
    }

    fun updateClassTopic(classKey: String, index: Int, newText: String) {
        if (newText.trim().isEmpty()) return
        viewModelScope.launch {
            val updated = repo.updateTopicForClass(classKey, index, newText)
            draftStore.clearEditDraft()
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

    fun deleteSelectedClassTopics(selections: Map<String, Set<Int>>) {
        if (selections.isEmpty()) return
        viewModelScope.launch {
            val (updated, deletedCount) = repo.deleteSelectedTopics(selections)
            if (deletedCount > 0) {
                syncSystemSurfaces(updated)
                showMessage("Deleted $deletedCount ${if (deletedCount == 1) "note" else "notes"}.")
            }
        }
    }

    fun saveSyllabusTrack(grade: String, subject: String, sections: List<String>) {
        viewModelScope.launch {
            repo.saveSyllabusTrack(grade, subject, sections)
            showMessage("Saved syllabus track for Class ${grade.trim()} ${subject.trim().uppercase()}.")
        }
    }

    fun deleteSyllabusTrack(trackKey: String) {
        viewModelScope.launch {
            repo.deleteSyllabusTrack(trackKey)
            showMessage("Removed syllabus track.")
        }
    }

    fun addSyllabusChapters(trackKey: String, rawTitles: List<String>) {
        if (rawTitles.isEmpty()) return
        viewModelScope.launch {
            repo.addSyllabusChapters(trackKey, rawTitles)
            showMessage("Added ${rawTitles.size} chapter${if (rawTitles.size == 1) "" else "s"}.")
        }
    }

    fun toggleSyllabusChapterSection(trackKey: String, chapterId: String, section: String) {
        viewModelScope.launch {
            repo.toggleSyllabusChapterSection(trackKey, chapterId, section)
        }
    }

    fun deleteSyllabusChapter(trackKey: String, chapterId: String) {
        viewModelScope.launch {
            repo.deleteSyllabusChapter(trackKey, chapterId)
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
            val updated = repo.saveBellSchedule(scheduleName, slots, activateForAllDays = true)
            syncSystemSurfaces(updated)
            _showBackupNudge.value = true
            val label = scheduleName ?: ScheduleEngine.defaultScheduleDisplayName(updated)
            confirmBellTimingsInOnboarding("$label (${slots.size} slots)")
            showMessage("Saved & activated \"$label\" for all school days.")
        }
    }

    fun createBellScheduleCopy(name: String, slots: List<BellSlot>) {
        viewModelScope.launch {
            val trimmed = name.trim()
            if (trimmed.isEmpty()) return@launch
            val updated = repo.createBellScheduleCopy(trimmed, slots, activateForAllDays = true)
            syncSystemSurfaces(updated)
            _showBackupNudge.value = true
            confirmBellTimingsInOnboarding("$trimmed (${slots.size} slots)")
            showMessage("Created & activated \"$trimmed\" for all school days.")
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
            val label = scheduleName ?: ScheduleEngine.defaultScheduleDisplayName(updated)
            confirmBellTimingsInOnboarding(label)
            showMessage("Active bell schedule: \"$label\" for all school days.")
        }
    }

    fun setSnackBreakEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repo.updateData { current -> current.copy(snackBreakEnabled = enabled) }
            val pending = _pendingBellParse.value
            if (pending != null) {
                _pendingBellParse.value = BellNoticeParser.withSnackBreakIncluded(pending, enabled)
            }
            showMessage(
                if (enabled) {
                    "Snack / Food Break enabled for bell scans (never treated as a period)."
                } else {
                    "Snack / Food Break turned off (default — skipped during bell scans)."
                }
            )
        }
    }

    fun scanBellNoticeImage(uri: Uri) {
        viewModelScope.launch {
            _isScanningBellImage.value = true
            val ctx = getApplication<Application>().applicationContext
            val stableUri = withContext(Dispatchers.IO) {
                BitmapScanUtils.cachePickedPhotoUri(ctx, uri)
            }
            _activePhotoSession.value = PhotoScanSession(PhotoScanTarget.BELL_NOTICE, stableUri)
            val includeSnack = appData.value.snackBreakEnabled
            try {
                val result = withContext(Dispatchers.IO) {
                    BellNoticeOcrScanner.scanImageUri(
                        context = ctx,
                        uri = stableUri,
                        includeSnackBreak = includeSnack
                    )
                }
                if (result.success) {
                    _activePhotoSession.value = PhotoScanSession(
                        target = PhotoScanTarget.BELL_NOTICE,
                        uri = stableUri,
                        rotationDegrees = result.appliedRotationDegrees,
                        cropRect = NormalizedCropRect()
                    )
                    _pendingPhotoCrop.value = null
                    _pendingBellParse.value = result
                } else {
                    _pendingPhotoCrop.value = PhotoCropRequest(
                        target = PhotoScanTarget.BELL_NOTICE,
                        uri = stableUri,
                        initialRotationDegrees = 0,
                        initialCropRect = NormalizedCropRect(),
                        hintMessage = result.errorMessage
                            ?: "Auto-scan couldn't read all bell timings. Rotate or crop tightly around the table, then scan offline or with AI Vision."
                    )
                }
            } finally {
                _isScanningBellImage.value = false
            }
        }
    }

    fun parseBellNoticeText(rawText: String) {
        if (_activePhotoSession.value?.target == PhotoScanTarget.BELL_NOTICE) {
            _activePhotoSession.value = null
        }
        val result = BellNoticeParser.parseRawText(
            rawText = rawText,
            includeSnackBreak = appData.value.snackBreakEnabled
        )
        if (result.success) {
            _pendingBellParse.value = result
        } else {
            showMessage(result.errorMessage ?: "Could not detect bell timings in pasted text.")
        }
    }

    fun dismissPendingBellParse() {
        _pendingBellParse.value = null
        _aiVisionErrorBanner.value = null
        if (_activePhotoSession.value?.target == PhotoScanTarget.BELL_NOTICE &&
            _pendingPhotoCrop.value?.target != PhotoScanTarget.BELL_NOTICE
        ) {
            _activePhotoSession.value = null
        }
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
            if (_activePhotoSession.value?.target == PhotoScanTarget.BELL_NOTICE) {
                _activePhotoSession.value = null
            }
            _showBackupNudge.value = true
            val nameLabel = targetPresetName?.trim().takeUnless { it.isNullOrEmpty() } ?: "Default"
            confirmBellTimingsInOnboarding("$nameLabel (${slots.size} slots)")
            showMessage(
                if (activateForAllDays) {
                    "Saved & activated \"$nameLabel\" (${slots.size} slots) for all days."
                } else {
                    "Saved \"$nameLabel\" (${slots.size} slots) to presets."
                }
            )
        }
    }

    fun scanTimetableImage(uri: Uri) {
        viewModelScope.launch {
            _aiVisionErrorBanner.value = null
            _isScanningTimetableImage.value = true
            val ctx = getApplication<Application>().applicationContext
            val stableUri = withContext(Dispatchers.IO) {
                BitmapScanUtils.cachePickedPhotoUri(ctx, uri)
            }
            _activePhotoSession.value = PhotoScanSession(PhotoScanTarget.TIMETABLE, stableUri)
            try {
                val result = withContext(Dispatchers.IO) {
                    TimetableGridOcrScanner.scanImageUri(
                        context = ctx,
                        uri = stableUri
                    )
                }
                if (result.success) {
                    _activePhotoSession.value = PhotoScanSession(
                        target = PhotoScanTarget.TIMETABLE,
                        uri = stableUri,
                        rotationDegrees = result.appliedRotationDegrees,
                        cropRect = NormalizedCropRect()
                    )
                    _pendingPhotoCrop.value = null
                    _pendingTimetableParse.value = result
                } else {
                    _pendingPhotoCrop.value = PhotoCropRequest(
                        target = PhotoScanTarget.TIMETABLE,
                        uri = stableUri,
                        initialRotationDegrees = 0,
                        initialCropRect = NormalizedCropRect(),
                        hintMessage = result.errorMessage
                            ?: "Auto-scan couldn't read the timetable grid. Rotate upright or crop around the table, then scan offline or with AI Vision."
                    )
                }
            } finally {
                _isScanningTimetableImage.value = false
            }
        }
    }

    fun parseTimetableText(rawText: String) {
        if (_activePhotoSession.value?.target == PhotoScanTarget.TIMETABLE) {
            _activePhotoSession.value = null
        }
        val result = TimetableGridParser.parsePastedText(rawText)
        if (result.success) {
            _pendingTimetableParse.value = result
        } else {
            showMessage(result.errorMessage ?: "Could not detect timetable rows in pasted text.")
        }
    }

    fun dismissPendingTimetableParse() {
        _pendingTimetableParse.value = null
        _aiVisionErrorBanner.value = null
        if (_activePhotoSession.value?.target == PhotoScanTarget.TIMETABLE &&
            _pendingPhotoCrop.value?.target != PhotoScanTarget.TIMETABLE
        ) {
            _activePhotoSession.value = null
        }
    }

    fun applyScannedWeeklyTimetable(
        grid: Map<String, List<String>>,
        updatedTeacherName: String? = null
    ) {
        viewModelScope.launch {
            val updated = repo.replaceWeeklyTimetable(grid, updatedTeacherName)
            syncSystemSurfaces(updated)
            _pendingTimetableParse.value = null
            if (_activePhotoSession.value?.target == PhotoScanTarget.TIMETABLE) {
                _activePhotoSession.value = null
            }
            _showBackupNudge.value = true
            val count = updated.tt.values.sumOf { row -> row.count { it.isNotBlank() } }
            _onboardingWizardState.value = _onboardingWizardState.value.copy(
                timetableConfirmed = count > 0,
                timetableSourceLabel = "Scanned / pasted timetable ($count classes)"
            )
            showMessage("Updated weekly timetable ($count classes). Class notes & bells kept safe.")
        }
    }

    fun setLabFreeEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repo.updateData { current -> current.copy(labFreeEnabled = enabled) }
            showMessage(
                if (enabled) "Computer Lab free checker turned on." else "Computer Lab free checker turned off."
            )
        }
    }

    fun setLabFreeRule(rule: LabFreeRule) {
        viewModelScope.launch {
            repo.updateData { current -> current.copy(labFreeRule = rule.id) }
            showMessage("Lab comparison rule: ${rule.label}.")
        }
    }

    fun scanLabTeacherTimetablePhoto(uri: Uri) {
        viewModelScope.launch {
            _isScanningLabTeacherImage.value = true
            val ctx = getApplication<Application>().applicationContext
            val stableUri = withContext(Dispatchers.IO) {
                BitmapScanUtils.cachePickedPhotoUri(ctx, uri)
            }
            _activePhotoSession.value = PhotoScanSession(PhotoScanTarget.LAB_TEACHER, stableUri)
            try {
                val result = withContext(Dispatchers.IO) {
                    TimetableGridOcrScanner.scanImageUri(
                        context = ctx,
                        uri = stableUri
                    )
                }
                if (result.success) {
                    _activePhotoSession.value = PhotoScanSession(
                        target = PhotoScanTarget.LAB_TEACHER,
                        uri = stableUri,
                        rotationDegrees = result.appliedRotationDegrees,
                        cropRect = NormalizedCropRect()
                    )
                    _pendingPhotoCrop.value = null
                    _pendingLabTeacherParse.value = result
                } else {
                    _pendingPhotoCrop.value = PhotoCropRequest(
                        target = PhotoScanTarget.LAB_TEACHER,
                        uri = stableUri,
                        initialRotationDegrees = 0,
                        initialCropRect = NormalizedCropRect(),
                        hintMessage = result.errorMessage
                            ?: "Auto-scan couldn't read the teacher timetable. Rotate upright or crop around the table, then scan offline or with AI Vision."
                    )
                }
            } finally {
                _isScanningLabTeacherImage.value = false
            }
        }
    }

    fun parseLabTeacherTimetableText(rawText: String) {
        if (_activePhotoSession.value?.target == PhotoScanTarget.LAB_TEACHER) {
            _activePhotoSession.value = null
        }
        val result = TimetableGridParser.parsePastedText(rawText)
        if (result.success) {
            _pendingLabTeacherParse.value = result
        } else {
            showMessage(result.errorMessage ?: "Could not detect timetable rows in pasted text.")
        }
    }

    fun importLabTeacherSpreadsheet(uri: Uri, displayName: String?) {
        if (_activePhotoSession.value?.target == PhotoScanTarget.LAB_TEACHER) {
            _activePhotoSession.value = null
        }
        viewModelScope.launch {
            _isScanningLabTeacherImage.value = true
            try {
                val parseResult = withContext(Dispatchers.IO) {
                    try {
                        val stream = getApplication<Application>().contentResolver.openInputStream(uri)
                        if (stream == null) {
                            TimetableGridParseResult(
                                success = false,
                                errorMessage = "Unable to open selected Excel/CSV file.",
                                scanEngineLabel = "Excel / CSV"
                            )
                        } else {
                            val imported = stream.use { SpreadsheetImporter.importFromStream(it, displayName) }
                            ComputerLabComparator.buildTimetableParseResultFromSpreadsheet(imported, displayName)
                        }
                    } catch (e: Exception) {
                        TimetableGridParseResult(
                            success = false,
                            errorMessage = "Excel/CSV import failed: ${e.message}",
                            scanEngineLabel = "Excel / CSV"
                        )
                    }
                }
                if (parseResult.success) {
                    _pendingLabTeacherParse.value = parseResult
                } else {
                    showMessage(parseResult.errorMessage ?: "Could not detect timetable rows in this Excel/CSV file.")
                }
            } finally {
                _isScanningLabTeacherImage.value = false
            }
        }
    }

    fun openLabTeacherGridEditor() {
        if (_activePhotoSession.value?.target == PhotoScanTarget.LAB_TEACHER) {
            _activePhotoSession.value = null
        }
        val current = appData.value
        val existingGrid = (1..6).associate { dayNum ->
            val key = dayNum.toString()
            val row = current.labTeacherTt[key].orEmpty()
            key to List(8) { idx -> row.getOrNull(idx).orEmpty() }
        }
        val detectedCount = existingGrid.values.sumOf { row -> row.count { it.isNotBlank() } }
        _pendingLabTeacherParse.value = TimetableGridParseResult(
            success = true,
            grid = existingGrid,
            detectedClassCount = detectedCount,
            detectedHeaderTitle = current.labTeacherName.takeIf { it.isNotBlank() }
        )
    }

    fun dismissPendingLabTeacherParse() {
        _pendingLabTeacherParse.value = null
        if (_activePhotoSession.value?.target == PhotoScanTarget.LAB_TEACHER &&
            _pendingPhotoCrop.value?.target != PhotoScanTarget.LAB_TEACHER
        ) {
            _activePhotoSession.value = null
        }
    }

    fun rotateAndRescanActivePhoto(target: PhotoScanTarget) {
        val session = _activePhotoSession.value?.takeIf { it.target == target } ?: return
        val nextDegrees = (session.rotationDegrees + 90) % 360
        scanCroppedPhotoOffline(
            target = target,
            uri = session.uri,
            rotationDegrees = nextDegrees,
            cropRect = NormalizedCropRect()
        )
    }

    fun openCropForActivePhoto(target: PhotoScanTarget) {
        val session = _activePhotoSession.value?.takeIf { it.target == target } ?: return
        _pendingPhotoCrop.value = PhotoCropRequest(
            target = target,
            uri = session.uri,
            initialRotationDegrees = session.rotationDegrees,
            initialCropRect = session.cropRect,
            hintMessage = null
        )
    }

    fun dismissPhotoCrop() {
        _pendingPhotoCrop.value = null
    }

    fun scanCroppedPhotoOffline(
        target: PhotoScanTarget,
        uri: Uri,
        rotationDegrees: Int,
        cropRect: NormalizedCropRect
    ) {
        viewModelScope.launch {
            _aiVisionErrorBanner.value = null
            val normalizedRot = ((rotationDegrees % 360) + 360) % 360
            _activePhotoSession.value = PhotoScanSession(target, uri, normalizedRot, cropRect)
            when (target) {
                PhotoScanTarget.BELL_NOTICE -> _isScanningBellImage.value = true
                PhotoScanTarget.TIMETABLE -> _isScanningTimetableImage.value = true
                PhotoScanTarget.LAB_TEACHER -> _isScanningLabTeacherImage.value = true
            }
            val ctx = getApplication<Application>().applicationContext
            try {
                when (target) {
                    PhotoScanTarget.BELL_NOTICE -> {
                        val includeSnack = appData.value.snackBreakEnabled
                        val result = withContext(Dispatchers.IO) {
                            BellNoticeOcrScanner.scanImageUri(
                                context = ctx,
                                uri = uri,
                                includeSnackBreak = includeSnack,
                                rotationDegrees = normalizedRot,
                                cropRect = cropRect
                            )
                        }
                        if (result.success) {
                            _pendingPhotoCrop.value = null
                            _pendingBellParse.value = result
                            showMessage("Re-scanned bell timings (${result.slots.size} slots).")
                        } else {
                            val hint = result.errorMessage
                                ?: "Offline OCR couldn't read this crop. Try rotating 90°, cropping tighter, or using AI Vision."
                            _pendingPhotoCrop.value = PhotoCropRequest(
                                target = target,
                                uri = uri,
                                initialRotationDegrees = normalizedRot,
                                initialCropRect = cropRect,
                                hintMessage = hint
                            )
                            showMessage(hint)
                        }
                    }

                    PhotoScanTarget.TIMETABLE, PhotoScanTarget.LAB_TEACHER -> {
                        val result = withContext(Dispatchers.IO) {
                            TimetableGridOcrScanner.scanImageUri(
                                context = ctx,
                                uri = uri,
                                rotationDegrees = normalizedRot,
                                cropRect = cropRect
                            )
                        }
                        if (result.success) {
                            _pendingPhotoCrop.value = null
                            if (target == PhotoScanTarget.TIMETABLE) {
                                _pendingTimetableParse.value = result
                            } else {
                                _pendingLabTeacherParse.value = result
                            }
                            showMessage("Re-scanned timetable (${result.detectedClassCount} classes).")
                        } else {
                            val hint = result.errorMessage
                                ?: "Offline OCR couldn't read this crop. Try rotating 90°, cropping tighter, or using AI Vision."
                            _pendingPhotoCrop.value = PhotoCropRequest(
                                target = target,
                                uri = uri,
                                initialRotationDegrees = normalizedRot,
                                initialCropRect = cropRect,
                                hintMessage = hint
                            )
                            showMessage(hint)
                        }
                    }
                }
            } finally {
                when (target) {
                    PhotoScanTarget.BELL_NOTICE -> _isScanningBellImage.value = false
                    PhotoScanTarget.TIMETABLE -> _isScanningTimetableImage.value = false
                    PhotoScanTarget.LAB_TEACHER -> _isScanningLabTeacherImage.value = false
                }
            }
        }
    }

    fun rescanActivePhotoWithAiVision(target: PhotoScanTarget) {
        val session = _activePhotoSession.value?.takeIf { it.target == target } ?: return
        scanPhotoWithAiVision(
            target = target,
            uri = session.uri,
            rotationDegrees = session.rotationDegrees,
            cropRect = session.cropRect
        )
    }

    fun scanPhotoWithAiVision(
        target: PhotoScanTarget,
        uri: Uri,
        rotationDegrees: Int = 0,
        cropRect: NormalizedCropRect = NormalizedCropRect()
    ) {
        if (_isAiVisionScanning.value) return
        viewModelScope.launch {
            val normalizedRot = ((rotationDegrees % 360) + 360) % 360
            _aiVisionErrorBanner.value = null
            _isAiVisionScanning.value = true
            val ctx = getApplication<Application>().applicationContext
            val stableUri = withContext(Dispatchers.IO) {
                BitmapScanUtils.cachePickedPhotoUri(ctx, uri)
            }
            _activePhotoSession.value = PhotoScanSession(target, stableUri, normalizedRot, cropRect)
            try {
                when (target) {
                    PhotoScanTarget.BELL_NOTICE -> {
                        val includeSnack = appData.value.snackBreakEnabled
                        val result = withContext(Dispatchers.IO) {
                            GeminiVisionScanner.scanBellNoticeImage(
                                context = ctx,
                                uri = stableUri,
                                includeSnackBreak = includeSnack,
                                rotationDegrees = normalizedRot,
                                cropRect = cropRect
                            )
                        }
                        if (result.success) {
                            _pendingPhotoCrop.value = null
                            _aiVisionErrorBanner.value = null
                            _pendingBellParse.value = result
                            showMessage("AI Vision detected ${result.slots.size} bell slots.")
                        } else {
                            val err = result.errorMessage ?: "AI Vision could not read the bell notice."
                            _aiVisionErrorBanner.value = err
                            _pendingPhotoCrop.value = _pendingPhotoCrop.value?.copy(hintMessage = err)
                            showMessage(err)
                        }
                    }

                    PhotoScanTarget.TIMETABLE, PhotoScanTarget.LAB_TEACHER -> {
                        val result = withContext(Dispatchers.IO) {
                            GeminiVisionScanner.scanTimetableImage(
                                context = ctx,
                                uri = stableUri,
                                rotationDegrees = normalizedRot,
                                cropRect = cropRect
                            )
                        }
                        if (result.success) {
                            _pendingPhotoCrop.value = null
                            _aiVisionErrorBanner.value = null
                            if (target == PhotoScanTarget.TIMETABLE) {
                                _pendingTimetableParse.value = result
                            } else {
                                _pendingLabTeacherParse.value = result
                            }
                            showMessage("AI Vision detected ${result.detectedClassCount} classes.")
                        } else {
                            val err = result.errorMessage ?: "AI Vision could not read the timetable."
                            _aiVisionErrorBanner.value = err
                            _pendingPhotoCrop.value = _pendingPhotoCrop.value?.copy(hintMessage = err)
                            showMessage(err)
                        }
                    }
                }
            } finally {
                _isAiVisionScanning.value = false
            }
        }
    }

    fun applyLabTeacherComparison(
        grid: Map<String, List<String>>,
        teacherName: String,
        rule: LabFreeRule
    ) {
        viewModelScope.launch {
            val normalizedGrid = (1..6).associate { dayNum ->
                val key = dayNum.toString()
                val row = grid[key].orEmpty()
                key to List(8) { idx -> row.getOrNull(idx)?.trim().orEmpty() }
            }
            val updated = repo.updateData { current ->
                current.copy(
                    labFreeEnabled = true,
                    labFreeRule = rule.id,
                    labTeacherName = teacherName.trim(),
                    labTeacherTt = normalizedGrid
                )
            }
            _pendingLabTeacherParse.value = null
            val summary = ComputerLabComparator.computeWeeklyComparison(updated.tt, normalizedGrid, rule)
            showMessage(
                "Comparison saved: ${summary.freeLabPeriods} of ${summary.totalClass3To5Periods} Class 3–5 periods have a free lab."
            )
        }
    }

    fun clearLabTeacherTimetable() {
        viewModelScope.launch {
            repo.updateData { current ->
                current.copy(labTeacherName = "", labTeacherTt = emptyMap())
            }
            showMessage("Cleared compared teacher timetable.")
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

    fun setCustomBellChime(uri: String, title: String) {
        viewModelScope.launch {
            val updated = repo.updateData { current ->
                current.copy(
                    snd = true,
                    chimeStyle = BellChimeStyle.CUSTOM.id,
                    customChimeUri = uri,
                    customChimeTitle = title
                )
            }
            syncSystemSurfaces(updated)
            showMessage("Selected bell chime: ${title.ifBlank { "Phone tone" }}.")
        }
    }

    fun previewBellChime() {
        val current = appData.value
        val style = BellChimeStyle.fromId(current.chimeStyle)
        val ctx = getApplication<Application>().applicationContext
        viewModelScope.launch(Dispatchers.IO) {
            BellAudioAnnouncer.playChime(ctx, style, current.customChimeUri)
        }
    }

    fun previewSpokenAnnouncement() {
        val ctx = getApplication<Application>().applicationContext
        val script = BellAudioAnnouncer.buildSpokenScript(
            title = "Period IV: COMPUTER 5A",
            body = "11:55 AM to 12:30 PM, class 5A"
        )
        BellAudioAnnouncer.speakAnnouncement(ctx, script)
    }

    fun checkForGitHubUpdate(rawRepoInput: String = DefaultSeedData.DEFAULT_GITHUB_REPO) {
        if (_isCheckingUpdate.value) return
        viewModelScope.launch {
            _isCheckingUpdate.value = true
            try {
                val repoSlug = DefaultSeedData.DEFAULT_GITHUB_REPO
                val result = withContext(Dispatchers.IO) {
                    GitHubUpdateChecker.checkLatestRelease(
                        rawRepoInput = repoSlug,
                        currentVersionName = BuildConfig.VERSION_NAME,
                        currentVersionCode = BuildConfig.VERSION_CODE,
                        channel = UpdateChannel.fromId(BuildConfig.UPDATE_CHANNEL)
                    )
                }
                _updateCheckResult.value = result
                if (result is UpdateCheckResult.UpdateAvailable) {
                    _pendingUpdatePrompt.value = result
                }
            } finally {
                _isCheckingUpdate.value = false
            }
        }
    }

    fun dismissUpdatePromptForSession() {
        _pendingUpdatePrompt.value = null
    }

    fun ignoreUpdateVersion(tagName: String) {
        _pendingUpdatePrompt.value = null
        val cleanTag = tagName.trim()
        if (cleanTag.isEmpty()) return
        viewModelScope.launch {
            repo.updateData { it.copy(ignoredUpdateTag = cleanTag) }
            showMessage("Ignored update $cleanTag. You'll be notified again for newer releases.")
        }
    }

    fun clearIgnoredUpdateVersion() {
        viewModelScope.launch {
            repo.updateData { it.copy(ignoredUpdateTag = "") }
            showMessage("Cleared ignored version.")
        }
    }

    fun startApkDownload(release: GitHubReleaseInfo) {
        _pendingUpdatePrompt.value = null
        val apkUrl = release.apkDownloadUrl?.trim().orEmpty()
        val fileName = ApkUpdateDownloader.sanitizeApkFileName(release.apkFileName, release.tagName)
        val fallbackUrl = release.htmlUrl.ifBlank { apkUrl }
        if (!ApkUpdateDownloader.isValidDownloadUrl(apkUrl)) {
            _updateDownloadState.value = UpdateDownloadState.Failed(
                tagName = release.tagName,
                fileName = fileName,
                message = "No direct HTTPS APK link was found for ${release.tagName}. Open the GitHub release page instead.",
                downloadUrl = apkUrl,
                fallbackUrl = fallbackUrl,
                isMinimized = false
            )
            return
        }
        launchApkDownloadInternal(
            tagName = release.tagName,
            fileName = fileName,
            downloadUrl = apkUrl,
            fallbackUrl = fallbackUrl
        )
    }

    fun retryApkDownload() {
        val failed = _updateDownloadState.value as? UpdateDownloadState.Failed ?: return
        launchApkDownloadInternal(
            tagName = failed.tagName,
            fileName = failed.fileName,
            downloadUrl = failed.downloadUrl,
            fallbackUrl = failed.fallbackUrl
        )
    }

    private fun launchApkDownloadInternal(
        tagName: String,
        fileName: String,
        downloadUrl: String,
        fallbackUrl: String
    ) {
        activeApkDownloadJob?.cancel()
        lastDownloadNotifUpdateMs = 0L
        val ctx = getApplication<Application>().applicationContext
        NotificationHelper.cancelUpdateDownloadNotification(ctx)
        _updateDownloadState.value = UpdateDownloadState.Downloading(
            tagName = tagName,
            fileName = fileName,
            downloadedBytes = 0L,
            totalBytes = -1L,
            isMinimized = false
        )

        activeApkDownloadJob = viewModelScope.launch {
            try {
                val result = ApkUpdateDownloader.downloadApk(
                    context = ctx,
                    downloadUrl = downloadUrl,
                    fileName = fileName,
                    onProgress = { downloaded, total ->
                        val currentMinimized = when (val cur = _updateDownloadState.value) {
                            is UpdateDownloadState.Downloading -> cur.isMinimized
                            else -> false
                        }
                        _updateDownloadState.value = UpdateDownloadState.Downloading(
                            tagName = tagName,
                            fileName = fileName,
                            downloadedBytes = downloaded,
                            totalBytes = total,
                            isMinimized = currentMinimized
                        )
                        if (currentMinimized) {
                            val nowMs = System.currentTimeMillis()
                            if (nowMs - lastDownloadNotifUpdateMs >= 450L) {
                                lastDownloadNotifUpdateMs = nowMs
                                NotificationHelper.showUpdateDownloadProgress(
                                    context = ctx,
                                    tagName = tagName,
                                    fileName = fileName,
                                    downloadedBytes = downloaded,
                                    totalBytes = total
                                )
                            }
                        }
                    }
                )
                val wasMinimized = when (val cur = _updateDownloadState.value) {
                    is UpdateDownloadState.Downloading -> cur.isMinimized
                    else -> false
                }
                result.onSuccess { outcome ->
                    _updateDownloadState.value = UpdateDownloadState.Completed(
                        tagName = tagName,
                        fileName = fileName,
                        totalBytes = outcome.totalBytes,
                        apkFilePath = outcome.apkFilePath,
                        displayLocation = outcome.displayLocation,
                        fallbackUrl = fallbackUrl,
                        isMinimized = wasMinimized
                    )
                    if (wasMinimized) {
                        NotificationHelper.showUpdateDownloadCompleted(
                            context = ctx,
                            tagName = tagName,
                            fileName = fileName
                        )
                        showMessage("Update $tagName ready — tap Install to update directly.")
                    } else {
                        NotificationHelper.cancelUpdateDownloadNotification(ctx)
                    }
                }.onFailure { err ->
                    NotificationHelper.cancelUpdateDownloadNotification(ctx)
                    _updateDownloadState.value = UpdateDownloadState.Failed(
                        tagName = tagName,
                        fileName = fileName,
                        message = err.message ?: "Could not download the APK.",
                        downloadUrl = downloadUrl,
                        fallbackUrl = fallbackUrl,
                        isMinimized = false
                    )
                }
            } catch (_: CancellationException) {
                NotificationHelper.cancelUpdateDownloadNotification(ctx)
            }
        }
    }

    fun cancelApkDownload() {
        activeApkDownloadJob?.cancel()
        activeApkDownloadJob = null
        val ctx = getApplication<Application>().applicationContext
        NotificationHelper.cancelUpdateDownloadNotification(ctx)
        val wasDownloading = _updateDownloadState.value is UpdateDownloadState.Downloading
        _updateDownloadState.value = UpdateDownloadState.Idle
        if (wasDownloading) {
            showMessage("Update download cancelled.")
        }
    }

    fun minimizeApkDownload() {
        val ctx = getApplication<Application>().applicationContext
        val next = when (val cur = _updateDownloadState.value) {
            is UpdateDownloadState.Downloading -> cur.copy(isMinimized = true)
            is UpdateDownloadState.Completed -> cur.copy(isMinimized = true)
            is UpdateDownloadState.Failed -> cur.copy(isMinimized = true)
            UpdateDownloadState.Idle -> cur
        }
        _updateDownloadState.value = next
        when (next) {
            is UpdateDownloadState.Downloading -> {
                lastDownloadNotifUpdateMs = System.currentTimeMillis()
                NotificationHelper.showUpdateDownloadProgress(
                    context = ctx,
                    tagName = next.tagName,
                    fileName = next.fileName,
                    downloadedBytes = next.downloadedBytes,
                    totalBytes = next.totalBytes
                )
            }
            is UpdateDownloadState.Completed -> {
                NotificationHelper.showUpdateDownloadCompleted(
                    context = ctx,
                    tagName = next.tagName,
                    fileName = next.fileName
                )
            }
            else -> NotificationHelper.cancelUpdateDownloadNotification(ctx)
        }
    }

    fun expandApkDownload() {
        val ctx = getApplication<Application>().applicationContext
        NotificationHelper.cancelUpdateDownloadNotification(ctx)
        _updateDownloadState.value = when (val cur = _updateDownloadState.value) {
            is UpdateDownloadState.Downloading -> cur.copy(isMinimized = false)
            is UpdateDownloadState.Completed -> cur.copy(isMinimized = false)
            is UpdateDownloadState.Failed -> cur.copy(isMinimized = false)
            UpdateDownloadState.Idle -> cur
        }
    }

    fun dismissUpdateDownload() {
        if (_updateDownloadState.value !is UpdateDownloadState.Downloading) {
            NotificationHelper.cancelUpdateDownloadNotification(
                getApplication<Application>().applicationContext
            )
            _updateDownloadState.value = UpdateDownloadState.Idle
        }
    }

    fun consumeInstallUnknownAppsRequest() {
        _needsInstallUnknownAppsPermission.value = false
    }

    fun installDownloadedApk() {
        val completed = _updateDownloadState.value as? UpdateDownloadState.Completed ?: return
        val ctx = getApplication<Application>().applicationContext
        when (val outcome = ApkUpdateDownloader.launchApkInstaller(ctx, completed.apkFilePath)) {
            ApkInstallLaunchResult.Launched -> {
                NotificationHelper.cancelUpdateDownloadNotification(ctx)
            }
            ApkInstallLaunchResult.NeedsUnknownSourcesPermission -> {
                _needsInstallUnknownAppsPermission.value = true
                showMessage("Enable \"Allow from this source\" for Period Timer to install directly.")
            }
            is ApkInstallLaunchResult.Failed -> {
                showMessage(outcome.message)
            }
        }
    }

    fun onUnknownAppSourcesSettingsReturned() {
        val ctx = getApplication<Application>().applicationContext
        if (ApkUpdateDownloader.canRequestPackageInstalls(ctx)) {
            if (_updateDownloadState.value is UpdateDownloadState.Completed) {
                installDownloadedApk()
            }
        } else {
            showMessage("Install permission not granted yet — tap Install anytime to enable it.")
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
                val count = OnboardingValidator.scheduledClassCount(updated)
                val fileLabel = displayName?.takeIf { it.isNotBlank() } ?: "Imported spreadsheet"
                _onboardingWizardState.value = _onboardingWizardState.value.copy(
                    timetableConfirmed = count > 0,
                    timetableSourceLabel = "$fileLabel ($count classes)"
                )
            }
            showMessage(result.summaryMessage())
        }
    }

    fun exportBackupJson(): String = repo.exportBackupJson(appData.value)

    fun createModularBackupZipBytes(selectedModules: Set<BackupModule>): ByteArray {
        return ModularBackupArchiver.createBackupZipBytes(
            data = appData.value,
            selectedModules = selectedModules,
            exportDate = LocalDate.now()
        )
    }

    fun inspectBackupFromUri(uri: Uri) {
        viewModelScope.launch {
            val bytes = withContext(Dispatchers.IO) {
                runCatching {
                    getApplication<Application>().contentResolver.openInputStream(uri)?.use { it.readBytes() }
                }.getOrNull()
            }
            if (bytes == null || bytes.isEmpty()) {
                showMessage("Could not read selected backup file.")
                return@launch
            }
            ModularBackupArchiver.inspectBackupBytes(bytes)
                .onSuccess { parsed ->
                    _pendingBackupImport.value = parsed
                }
                .onFailure { err ->
                    showMessage(err.message ?: "Unsupported or corrupted backup file.")
                }
        }
    }

    fun inspectBackupFromPastedJson(rawJson: String) {
        ModularBackupArchiver.inspectLegacyJsonText(rawJson)
            .onSuccess { parsed ->
                _pendingBackupImport.value = parsed
            }
            .onFailure { err ->
                showMessage(err.message ?: "Invalid backup JSON.")
            }
    }

    fun dismissPendingBackupImport() {
        _pendingBackupImport.value = null
    }

    fun confirmSelectiveBackupImport(
        selectedModules: Set<BackupModule>,
        notesImportMode: NotesImportMode
    ) {
        val archive = _pendingBackupImport.value ?: return
        if (selectedModules.isEmpty()) {
            showMessage("Select at least one category to import.")
            return
        }
        viewModelScope.launch {
            val updated = repo.applySelectiveBackupImport(archive, selectedModules, notesImportMode)
            syncSystemSurfaces(updated)
            _pendingBackupImport.value = null
            _showBackupNudge.value = false
            val importedNames = BackupModule.entries
                .filter { it in selectedModules }
                .joinToString(", ") { it.title }
            showMessage("Imported $importedNames.")
        }
    }

    fun restoreBackupFromJson(rawJson: String) {
        inspectBackupFromPastedJson(rawJson)
    }

    fun restoreBackupFromUri(uri: Uri) {
        inspectBackupFromUri(uri)
    }

    fun resetToOriginalTimetable() {
        viewModelScope.launch {
            val updated = repo.resetToOriginalTimetable()
            syncSystemSurfaces(updated)
            _showBackupNudge.value = false
            showMessage("Reset to original timetable.")
        }
    }

    fun resetWeeklyTimetableToDefault() {
        viewModelScope.launch {
            val updated = repo.resetWeeklyTimetableToDefault()
            syncSystemSurfaces(updated)
            showMessage("Weekly timetable restored to your default schedule.")
        }
    }

    fun setAutoBackupEnabled(enabled: Boolean) {
        viewModelScope.launch {
            val ctx = getApplication<Application>().applicationContext
            val updated = autoBackupStore.updateConfig { current ->
                current.copy(enabled = enabled, lastBackupError = null)
            }
            AutoBackupManager.syncSchedule(ctx, updated)
            if (enabled) {
                showMessage("Auto-backup enabled (${updated.frequency.label}).")
                if (updated.lastBackupEpochMillis <= 0L) {
                    runAutoBackupInternal(showToast = false)
                }
            } else {
                showMessage("Auto-backup turned off.")
            }
        }
    }

    fun setAutoBackupFrequency(frequency: AutoBackupFrequency) {
        viewModelScope.launch {
            val ctx = getApplication<Application>().applicationContext
            val updated = autoBackupStore.updateConfig { current ->
                current.copy(frequencyId = frequency.id)
            }
            AutoBackupManager.syncSchedule(ctx, updated)
            showMessage("Auto-backup duration set to ${frequency.label} (${frequency.subtitle.lowercase()}).")
        }
    }

    fun toggleAutoBackupModule(module: BackupModule) {
        viewModelScope.launch {
            val currentModules = autoBackupStore.getConfig().selectedModules
            if (module in currentModules && currentModules.size <= 1) {
                showMessage("Keep at least one category selected for auto-backup.")
                return@launch
            }
            val nextModules = if (module in currentModules) {
                currentModules - module
            } else {
                currentModules + module
            }
            autoBackupStore.updateConfig { current ->
                current.copy(includedModuleIds = BackupModule.entries.filter { it in nextModules }.map { it.id })
            }
        }
    }

    fun setAutoBackupCustomFolder(uri: Uri?, label: String?) {
        viewModelScope.launch {
            autoBackupStore.updateConfig { current ->
                current.copy(
                    customFolderUri = uri?.toString(),
                    customFolderLabel = label,
                    lastBackupError = null
                )
            }
            if (uri != null) {
                showMessage("Auto-backups will also copy to ${label ?: "selected folder"}.")
            } else {
                showMessage("Cleared custom folder. Auto-backups remain in app storage.")
            }
        }
    }

    fun runAutoBackupNow() {
        viewModelScope.launch {
            runAutoBackupInternal(showToast = true)
        }
    }

    private suspend fun runAutoBackupInternal(showToast: Boolean) {
        if (_isRunningAutoBackup.value) return
        _isRunningAutoBackup.value = true
        val ctx = getApplication<Application>().applicationContext
        try {
            val outcome = AutoBackupManager.runBackupNow(ctx, force = true)
            val refreshed = withContext(Dispatchers.IO) {
                AutoBackupManager.listSavedAutoBackups(ctx)
            }
            _autoBackupFiles.value = refreshed
            if (showToast) {
                outcome.onSuccess { record ->
                    showMessage("Auto-backup saved (${AutoBackupStore.formatFileSize(record.sizeBytes)}).")
                }.onFailure { err ->
                    showMessage("Auto-backup failed: ${err.message}")
                }
            }
        } finally {
            _isRunningAutoBackup.value = false
        }
    }

    fun inspectAutoBackupForRestore(record: AutoBackupRecord) {
        viewModelScope.launch {
            val ctx = getApplication<Application>().applicationContext
            val bytes = withContext(Dispatchers.IO) {
                AutoBackupManager.readAutoBackupBytes(ctx, record.fileName)
            }
            if (bytes == null || bytes.isEmpty()) {
                showMessage("Could not read auto-backup file.")
                return@launch
            }
            ModularBackupArchiver.inspectBackupBytes(bytes)
                .onSuccess { parsed ->
                    _pendingBackupImport.value = parsed.copy(
                        sourceFormatLabel = "Auto-Backup ZIP (${record.fileName})"
                    )
                }
                .onFailure { err ->
                    showMessage(err.message ?: "Auto-backup archive could not be read.")
                }
        }
    }

    fun deleteAutoBackup(record: AutoBackupRecord) {
        viewModelScope.launch {
            val ctx = getApplication<Application>().applicationContext
            val deleted = withContext(Dispatchers.IO) {
                AutoBackupManager.deleteAutoBackup(ctx, record.fileName)
            }
            _autoBackupFiles.value = withContext(Dispatchers.IO) {
                AutoBackupManager.listSavedAutoBackups(ctx)
            }
            if (deleted) {
                showMessage("Deleted auto-backup.")
            }
        }
    }

    fun readAutoBackupBytes(record: AutoBackupRecord): ByteArray? {
        return AutoBackupManager.readAutoBackupBytes(
            getApplication<Application>().applicationContext,
            record.fileName
        )
    }

    fun refreshSystemSurfacesNow() {
        val currentData = appData.value
        syncSystemSurfaces(currentData, LocalDateTime.now())
        viewModelScope.launch(Dispatchers.IO) {
            val ctx = getApplication<Application>().applicationContext
            _autoBackupFiles.value = AutoBackupManager.listSavedAutoBackups(ctx)
        }
    }

    private fun syncSystemSurfaces(
        data: AppData,
        now: LocalDateTime = LocalDateTime.now(),
        forceRescheduleAlarms: Boolean = false
    ) {
        val ctx = getApplication<Application>().applicationContext
        syncSurfaceJob?.cancel()
        syncSurfaceJob = viewModelScope.launch(Dispatchers.IO) {
            AlertScheduler.syncAllSystemSurfaces(
                context = ctx,
                data = data,
                now = now,
                forceRescheduleAlarms = forceRescheduleAlarms
            )
        }
    }
}
